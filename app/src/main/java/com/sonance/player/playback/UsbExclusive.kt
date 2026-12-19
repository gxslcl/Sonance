package com.sonance.player.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.sonance.player.data.Prefs
import com.sonance.player.playback.uac.UsbDacController

/**
 * USB 独占输出（bit-perfect 直通），参考海贝音乐的实现思路。
 *
 * Android 14（API 34）起系统提供 [AudioManager.setPreferredMixerAttributes]：
 * 为「本应用的媒体流 + 指定 USB 输出设备」声明 [AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT]
 * 后，系统混音器对这条流让路 —— 不做重采样、不与其他应用的声音混音，
 * PCM 按原始采样率/位深直达 USB DAC。这正是海贝「USB 独占」的底层机制。
 *
 * 两个前提：
 * - 播放流的 AudioAttributes 必须与这里声明的一致（USAGE_MEDIA + CONTENT_TYPE_MUSIC，
 *   见 PlaybackService 里 ExoPlayer 的设定），否则系统匹配不到这条规则；
 * - 规则只在声明它的进程存活期间有效，所以播放服务每次启动都按偏好补一次
 *   （[syncWithPrefs]），设备拔出时自动收掉（[watchDevices]）。
 *
 * 注意：应用内的 EQ / 音效仍作用在 PCM 上（那是解码后、送 DAC 前的处理）；
 * 要完全原汁原味，把均衡器与音效关掉即可。
 */
enum class UsbExclusiveMode {
    NONE,
    /** 用户态 UAC 1.0 / 2.0 硬件独占直驱（海贝/UAPP 同款，彻底绕过安卓系统混音器与 ALSA） */
    UAC_DIRECT,
    /** 系统原生 bit-perfect 独占（绕过系统混音器，Pixel / Sony / AOSP 等 HAL 开放该能力时命中） */
    BIT_PERFECT,
    /** 系统 Hi-Res 直通协商（ColorOS / HyperOS / OriginOS 等未开放 bit-perfect 时，走 hifi_playback 协商原生采样率与位深 + 锁定 USB 路由 + 独占焦点） */
    HIRES_DIRECT,
    /** USB 硬件路由锁定 + 独占音频焦点保护（系统混音器接口全部拒绝时的稳健兜底） */
    USB_LOCKED
}

object UsbExclusive {

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var deviceCallback: AudioDeviceCallback? = null
    private var pendingUnplugCheck: Runnable? = null
    private var pendingFormatSync: Runnable? = null
    private var appliedDeviceId = -1
    private var appliedSampleRate = 0
    private var appliedEncoding = AudioFormat.ENCODING_INVALID
    private var appliedChannels = 0

    /** 当前实际生效的独占层级，供 UI 与提示精准反馈。 */
    @Volatile
    var activeMode: UsbExclusiveMode = UsbExclusiveMode.NONE
        private set

    @Volatile
    var onStateChanged: ((Boolean) -> Unit)? = null

    /** USB 音频设备物理接入/拔出变化回调（供播放页待命印章与独占设置页刷新状态）。 */
    @Volatile
    var onDevicePresenceChanged: ((Boolean) -> Unit)? = null

    /** 判断当前是否已连接 USB 音频设备（包括用户态 UAC DAC 或系统识别的 USB 耳机/声卡）。 */
    fun isUsbDeviceConnected(context: Context): Boolean {
        val app = context.applicationContext
        if (UsbDacController.isAttached || UsbDacController.findUacDevice(app) != null) return true
        val am = app.getSystemService(AudioManager::class.java) ?: return false
        return usbOutput(am) != null
    }

    /** 主动开始监听 USB 设备插拔（即使用户当前未开启独占，也能在播放页及时呈现待命印章与自动授权）。 */
    fun ensureDeviceWatch(context: Context) = synchronized(lock) {
        watchDevicesLocked(context.applicationContext)
    }

    /** 当前最近一次协商到的音轨参数（供诊断报告展示）。 */
    fun currentTrackSpec(): Triple<Int, Int, Int> =
        Triple(lastTrackSampleRate, lastTrackEncoding, lastTrackChannels)

    /** 刷新运行时偏好（音量模式 / 安全上限 / 保活等）。 */
    fun refreshRuntimePrefs(context: Context) {
        UsbDacController.refreshRuntimePrefs(context.applicationContext)
    }

    /** 重新协商当前输出格式（如刚切完位深/采样率/驱动模式）。 */
    fun renegotiate(context: Context, onComplete: (enabled: Boolean, message: String) -> Unit) {
        val app = context.applicationContext
        if (!Prefs(app).usbExclusiveEnabled) {
            onComplete(false, "USB 独占尚未开启")
            return
        }
        val uac = UsbDacController.isAttached
        if (uac) {
            val desiredBits = when (lastTrackEncoding) {
                androidx.media3.common.C.ENCODING_PCM_24BIT -> 24
                androidx.media3.common.C.ENCODING_PCM_32BIT,
                androidx.media3.common.C.ENCODING_PCM_FLOAT -> 32
                else -> 16
            }
            val followSource = Prefs(app).usbExclusiveRatePolicy == "source"
            val rate = UsbDacController.configureAndStart(
                desiredSampleRate = lastTrackSampleRate.coerceAtLeast(44_100),
                desiredChannels = lastTrackChannels.coerceIn(1, 2),
                desiredBitDepth = desiredBits,
                followSource = followSource
            )
            if (rate > 0) {
                outputFormatLabel = UsbDacController.activeFormatLabel
                onFormatChanged?.invoke(outputFormatLabel)
                notifyRuntimeChanged(active = true, device = null, forceRebuildTrack = true)
                onComplete(true, "已重新协商 · ${outputFormatLabel ?: "${rate}Hz"}")
            } else {
                onComplete(true, "重新协商未更改格式，将在下一曲播放时生效")
            }
            return
        }
        val am = app.getSystemService(AudioManager::class.java)
        val dev = am?.let { usbOutput(it) }
        if (am != null && dev != null) {
            val err = synchronized(lock) { applyLocked(app, am, dev) }
            if (err == null) {
                notifyRuntimeChanged(active = true, device = dev, forceRebuildTrack = true)
                onComplete(true, "已重新协商 · ${outputFormatLabel ?: activeMode.name}")
            } else {
                onComplete(false, err)
            }
        } else {
            onComplete(false, "未检测到已连接的 USB 音频设备")
        }
    }

    /** 释放当前 USB 会话并重新发起授权与连接（用于解决部分小尾巴枚举异常）。 */
    fun resetSession(context: Context, onComplete: (enabled: Boolean, message: String) -> Unit) {
        val app = context.applicationContext
        UsbDacController.detach(app)
        synchronized(lock) {
            clearLocked(app)
        }
        toggleWithUacDirect(app, true, onComplete)
    }

    /** 生成可一键复制的 USB 描述符与运行诊断文本。 */
    fun buildDiagnosticReport(context: Context): String {
        val app = context.applicationContext
        val prefs = Prefs(app)
        val diag = UsbDacController.snapshotDiagnostic()
        return buildString {
            appendLine("=== 山水有清音 · USB 独占诊断报告 ===")
            appendLine("Android API: ${Build.VERSION.SDK_INT} (${Build.MANUFACTURER} ${Build.MODEL})")
            appendLine("开关状态: ${prefs.usbExclusiveEnabled} · 当前模式: $activeMode")
            appendLine("驱动偏好: ${prefs.usbExclusiveDriverMode} · 采样率策略: ${prefs.usbExclusiveRatePolicy} · 位深策略: ${prefs.usbExclusiveBitDepthPolicy}")
            appendLine("音量模式: ${prefs.usbExclusiveVolumeMode} · 安全上限: ${prefs.usbExclusiveSafeVolumePct}%")
            appendLine("缓冲档位: ${prefs.usbExclusiveBufferProfile} · 切率静音保护: ${prefs.usbExclusiveRateSwitchMuteMs}ms · 保活: ${prefs.usbExclusiveKeepAlive}")
            appendLine("当前输出标签: ${outputFormatLabel ?: "无"}")
            appendLine("最近音轨: ${lastTrackSampleRate}Hz / enc=$lastTrackEncoding / ${lastTrackChannels}ch")
            if (diag != null) {
                appendLine("--- UAC 硬件描述符 ---")
                appendLine("设备: ${diag.productName ?: "Unknown"} (VID 0x${diag.vendorId.toString(16).uppercase()} / PID 0x${diag.productId.toString(16).uppercase()})")
                appendLine("协议: ${if (diag.isUac2) "UAC 2.0" else "UAC 1.0"} (AC IF #${diag.acInterfaceNumber})")
                appendLine("Clock ID: 0x${diag.clockSourceId.toString(16).uppercase()} · Feature Unit: 0x${diag.featureUnitId.toString(16).uppercase()}")
                val syncStr = when (diag.syncType) {
                    1 -> "Asynchronous"
                    2 -> "Adaptive"
                    3 -> "Synchronous"
                    else -> "Unknown(${diag.syncType})"
                }
                appendLine("同步模式: $syncStr · EP OUT 0x${diag.epOutAddress.toString(16).uppercase()} · FB 0x${diag.epFeedbackAddress.toString(16).uppercase()}")
                appendLine("当前 Alt: IF #${diag.activeInterfaceNum} Alt #${diag.activeAltSetting} (${diag.activeChannels}ch / ${diag.activeSlotBytes}B / ${diag.activeBitResolution}bit)")
                appendLine("硬件音量: ${if (diag.hwVolSupported) "支持 (${diag.hwVolMinDb}dB ~ ${diag.hwVolMaxDb}dB)" else "不支持/已回落软件"} · 实际模式: ${diag.activeVolumeMode}")
                appendLine("支持采样率: ${diag.supportedSampleRates.joinToString { "${it}Hz" }}")
                appendLine("传输状态: running=${diag.running} · lost=${diag.deviceLost} · buffered=${diag.bufferedFrames} · played=${diag.framesPlayed}")
            } else {
                appendLine("UAC 硬件直驱: 未挂载 (connected=${isUsbDeviceConnected(app)})")
            }
        }
    }

    /**
     * 通知 PlaybackService 同步真全局独占运行态：
     * - active: 是否处于 USB 独占生效状态；
     * - device: 当前锁定的 USB DAC 设备（用于 ExoPlayer.setPreferredAudioDevice）；
     * - forceRebuildTrack: 开关切换或格式重协商后重建 AudioTrack，确保系统 AudioFlinger 立刻切入 BIT_PERFECT 独占通道。
     */
    @Volatile
    var onExclusiveRuntimeChanged: ((active: Boolean, device: AudioDeviceInfo?, forceRebuildTrack: Boolean) -> Unit)? = null

    /** USB DAC 物理拔出时的回调（先暂停播放再切回默认音频管线，防止拔线瞬间手机外放爆音）。 */
    @Volatile
    var onUnexpectedUnplug: (() -> Unit)? = null

    fun isActive(): Boolean = synchronized(lock) { appliedDeviceId != -1 || UsbDacController.isAttached }

    fun activeDevice(context: Context): AudioDeviceInfo? = synchronized(lock) {
        if (appliedDeviceId == -1) return@synchronized null
        val am = context.applicationContext.getSystemService(AudioManager::class.java) ?: return@synchronized null
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == appliedDeviceId } ?: usbOutput(am)
    }

    /** 当前实际协商出的输出格式（如 "96kHz / 24bit"）；未生效时为 null。供设置页实时显示。 */
    @Volatile
    var outputFormatLabel: String? = null
        private set

    @Volatile
    var onFormatChanged: ((String?) -> Unit)? = null

    @Volatile
    private var lastTrackSampleRate = 44_100

    @Volatile
    private var lastTrackEncoding = androidx.media3.common.C.ENCODING_PCM_16BIT

    @Volatile
    private var lastTrackChannels = 2

    private fun streamAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private fun usbOutput(am: AudioManager): AudioDeviceInfo? =
        runCatching {
            val usbDevices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            if (usbDevices.size <= 1) return@runCatching usbDevices.firstOrNull()
            usbDevices.maxByOrNull { dev ->
                val hasBitPerfect = Build.VERSION.SDK_INT >= 34 && runCatching {
                    am.getSupportedMixerAttributes(dev).any {
                        it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
                    }
                }.getOrDefault(false)
                scoreUsbDevice(
                    isUsbDevice = dev.type == AudioDeviceInfo.TYPE_USB_DEVICE,
                    hasBitPerfect = hasBitPerfect
                )
            }
        }.getOrNull()

    internal fun scoreUsbDevice(isUsbDevice: Boolean, hasBitPerfect: Boolean): Int =
        (if (hasBitPerfect) 100 else 0) + (if (isUsbDevice) 10 else 0)

    /**
     * 优先尝试用户态 UAC 1.0/2.0 硬件独占直驱（海贝/UAPP 同款，无需 Root/Shizuku，彻底绕过 ColorOS 等系统限制）；
     * 若未检测到 UAC 设备或用户拒绝 USB 授权，则自动回落至系统三阶独占（Bit-Perfect / Hi-Res 直通 / 路由锁定）。
     */
    fun toggleWithUacDirect(
        context: Context,
        on: Boolean,
        onComplete: (enabled: Boolean, message: String) -> Unit
    ) {
        val app = context.applicationContext
        if (!on) {
            UsbDacController.detach(app)
            val err = setEnabled(app, false)
            onComplete(false, err ?: "USB 独占已关闭")
            return
        }

        val driverMode = Prefs(app).usbExclusiveDriverMode
        val tryUacDirect = driverMode != "system_only"
        val uacDevice = if (tryUacDirect) UsbDacController.findUacDevice(app) else null
        if (uacDevice != null) {
            UsbDacController.onFormatChanged = { label ->
                mainHandler.post {
                    if (UsbDacController.isAttached) {
                        outputFormatLabel = label
                        onFormatChanged?.invoke(label)
                    }
                }
            }
            UsbDacController.onDetachedUnexpectedly = {
                mainHandler.post {
                    synchronized(lock) {
                        if (activeMode == UsbExclusiveMode.UAC_DIRECT || Prefs(app).usbExclusiveEnabled) {
                            activeMode = UsbExclusiveMode.NONE
                            Prefs(app).usbExclusiveEnabled = false
                            outputFormatLabel = null
                            notifyStateChanged(false)
                            onDevicePresenceChanged?.invoke(false)
                            onFormatChanged?.invoke(null)
                            onUnexpectedUnplug?.invoke()
                            notifyRuntimeChanged(active = false, device = null, forceRebuildTrack = true)
                        }
                    }
                }
            }
            UsbDacController.attachOrRequestPermission(app) { attached, _ ->
                mainHandler.post {
                    if (attached) {
                        synchronized(lock) {
                            clearLocked(app)
                            activeMode = UsbExclusiveMode.UAC_DIRECT
                            Prefs(app).usbExclusiveEnabled = true
                            val devName = UsbDacController.deviceProductName ?: "USB DAC"
                            outputFormatLabel = UsbDacController.activeFormatLabel ?: "UAC 硬件独占 ($devName)"
                            onFormatChanged?.invoke(outputFormatLabel)
                            onDevicePresenceChanged?.invoke(true)
                            notifyStateChanged(true)
                            notifyRuntimeChanged(active = true, device = null, forceRebuildTrack = true)
                            onComplete(true, "USB 硬件独占已开启 · UAC 直驱 ($devName)")
                        }
                    } else if (driverMode == "uac_only") {
                        Prefs(app).usbExclusiveEnabled = false
                        notifyStateChanged(false)
                        onComplete(false, "UAC 直驱授权未通过或设备不兼容（当前锁定「仅 UAC 直驱」）")
                    } else {
                        // 用户拒绝 USB 授权或该设备不兼容 UAC，平滑回落到系统三阶独占
                        val err = setEnabled(app, true)
                        if (err != null) {
                            onComplete(false, err)
                        } else {
                            val modeDesc = when (activeMode) {
                                UsbExclusiveMode.BIT_PERFECT -> "USB 独占已开启 · Bit-Perfect 直通"
                                UsbExclusiveMode.HIRES_DIRECT -> "USB 独占已开启 · Hi-Res 直通"
                                UsbExclusiveMode.USB_LOCKED -> "USB 独占已开启 · 硬件路由与焦点锁定"
                                else -> "USB 独占已开启"
                            }
                            onComplete(true, modeDesc)
                        }
                    }
                }
            }
            return
        }

        if (driverMode == "uac_only") {
            onComplete(false, "未检测到兼容 UAC 直驱的 USB DAC（可切换为「自动阶梯」）")
            return
        }

        val err = setEnabled(app, true)
        if (err != null) {
            onComplete(false, err)
        } else {
            val modeDesc = when (activeMode) {
                UsbExclusiveMode.BIT_PERFECT -> "USB 独占已开启 · Bit-Perfect 直通"
                UsbExclusiveMode.HIRES_DIRECT -> "USB 独占已开启 · Hi-Res 直通"
                UsbExclusiveMode.USB_LOCKED -> "USB 独占已开启 · 硬件路由与焦点锁定"
                else -> "USB 独占已开启"
            }
            onComplete(true, modeDesc)
        }
    }

    /**
     * 设置开关入口。成功返回 null；失败返回原因（UI 拿去 toast），
     * 失败时不写偏好，开关保持关闭，不会出现「显示开了但实际没生效」。
     */
    fun setEnabled(context: Context, on: Boolean): String? = synchronized(lock) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        pendingUnplugCheck?.let { mainHandler.removeCallbacks(it) }
        pendingUnplugCheck = null
        pendingFormatSync?.let { mainHandler.removeCallbacks(it) }
        pendingFormatSync = null

        if (!on) {
            clearLocked(app)
            prefs.usbExclusiveEnabled = false
            notifyStateChanged(false)
            notifyRuntimeChanged(active = false, device = null, forceRebuildTrack = true)
            return@synchronized null
        }
        if (Build.VERSION.SDK_INT < 34) return@synchronized "USB 独占需要 Android 14 及以上系统"
        val am = app.getSystemService(AudioManager::class.java)
            ?: return@synchronized "无法访问系统音频服务"
        val device = usbOutput(am)
            ?: return@synchronized "未检测到 USB 音频设备，请先连接 USB DAC / 耳机再开启"
        val err = applyLocked(app, am, device)
        if (err != null) {
            prefs.usbExclusiveEnabled = false
            notifyStateChanged(false)
            notifyRuntimeChanged(active = false, device = null, forceRebuildTrack = false)
            return@synchronized err
        }
        prefs.usbExclusiveEnabled = true
        notifyStateChanged(true)
        notifyRuntimeChanged(active = true, device = device, forceRebuildTrack = true)
        watchDevicesLocked(app)
        return@synchronized null
    }

    /** 播放服务启动时按偏好补一次：进程重建后系统侧的规则已经没了。 */
    fun syncWithPrefs(context: Context) = synchronized(lock) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        if (!prefs.usbExclusiveEnabled) return@synchronized
        if (Build.VERSION.SDK_INT < 34) {
            prefs.usbExclusiveEnabled = false
            notifyStateChanged(false)
            return@synchronized
        }
        val am = app.getSystemService(AudioManager::class.java) ?: return@synchronized
        watchDevicesLocked(app)
        val device = usbOutput(am)
        if (device != null) {
            // 若设备刚完成上电枚举期间偶发报错，不立刻粗暴关闭偏好，等待后续音轨或设备回调重协商
            val err = applyLocked(app, am, device)
            if (err == null) {
                notifyRuntimeChanged(active = true, device = device, forceRebuildTrack = false)
            }
        }
    }

    /**
     * 当正在播放的音轨格式变化时调用：按设备支持的位深与采样率动态重协商 USB 独占属性
     * （例如从 44.1kHz/16bit 切到 96kHz/24bit 时，不再被锁死在 44.1k/16bit 重采样）。
     *
     * 切到主线程防抖执行，避免在 ExoPlayer 音频解码线程同步修改系统混音器规则引发死锁或 AudioTrack 异常。
     */
    fun syncTrackFormat(context: Context, sampleRateHz: Int, pcmEncoding: Int, channelCount: Int) {
        if (sampleRateHz <= 0) return
        lastTrackSampleRate = sampleRateHz
        lastTrackEncoding = pcmEncoding
        lastTrackChannels = channelCount.coerceIn(1, 2)
        val app = context.applicationContext
        if (UsbDacController.isAttached) return
        if (Build.VERSION.SDK_INT < 34 || !Prefs(app).usbExclusiveEnabled) return
        synchronized(lock) {
            pendingFormatSync?.let { mainHandler.removeCallbacks(it) }
            val task = Runnable {
                synchronized(lock) {
                    pendingFormatSync = null
                    if (!Prefs(app).usbExclusiveEnabled) return@synchronized
                    val am = app.getSystemService(AudioManager::class.java) ?: return@synchronized
                    val device = usbOutput(am) ?: return@synchronized
                    applyLocked(app, am, device)
                }
            }
            pendingFormatSync = task
            mainHandler.postDelayed(task, 80L)
        }
    }

    private fun toAndroidEncoding(pcmEncoding: Int): Int = when (pcmEncoding) {
        androidx.media3.common.C.ENCODING_PCM_24BIT -> AudioFormat.ENCODING_PCM_24BIT_PACKED
        androidx.media3.common.C.ENCODING_PCM_32BIT -> AudioFormat.ENCODING_PCM_32BIT
        androidx.media3.common.C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        else -> AudioFormat.ENCODING_PCM_16BIT
    }

    private fun encodingRank(enc: Int): Int = when (enc) {
        AudioFormat.ENCODING_PCM_FLOAT -> 4
        AudioFormat.ENCODING_PCM_32BIT -> 3
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 2
        AudioFormat.ENCODING_PCM_16BIT -> 1
        else -> 0
    }

    /**
     * 切换采样率策略（"auto" 自动最优 / "source" 跟随源）并立即重协商。
     * 写入偏好后只在独占已开启且设备在线时生效，其余情况等下次开启/音轨变化时自然应用。
     */
    fun setRatePolicy(context: Context, policy: String) = synchronized(lock) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        prefs.usbExclusiveRatePolicy = policy
        if (Build.VERSION.SDK_INT < 34 || !prefs.usbExclusiveEnabled) return@synchronized
        val am = app.getSystemService(AudioManager::class.java) ?: return@synchronized
        val device = usbOutput(am) ?: return@synchronized
        applyLocked(app, am, device)
    }

    internal fun scoreBitPerfectCandidate(
        sampleRate: Int,
        desiredRate: Int,
        followSource: Boolean,
        encodingMatchesDesired: Boolean,
        encodingRank: Int,
        channelMatchesDesired: Boolean
    ): Int {
        var score = when {
            sampleRate == desiredRate -> 10_000
            !followSource && sampleRate == desiredRate * 2 -> 3_000
            sampleRate == 48_000 || sampleRate == 44_100 -> 1_000
            !followSource && sampleRate > desiredRate -> 500
            else -> 0
        }
        score += if (encodingMatchesDesired) 500 else encodingRank * 80
        if (channelMatchesDesired) score += 200
        return score
    }

    private fun applyLocked(context: Context, am: AudioManager, device: AudioDeviceInfo): String? {
        if (Build.VERSION.SDK_INT < 34) return "USB 独占需要 Android 14 及以上系统"
        return runCatching {
            val desiredRate = lastTrackSampleRate.coerceAtLeast(8000)
            val desiredEnc = toAndroidEncoding(lastTrackEncoding)
            val followSource = Prefs(context).usbExclusiveRatePolicy == "source"
            val desiredChannelMask = if (lastTrackChannels == 1) {
                AudioFormat.CHANNEL_OUT_MONO
            } else {
                AudioFormat.CHANNEL_OUT_STEREO
            }

            val allSupported = runCatching {
                am.getSupportedMixerAttributes(device)
            }.getOrDefault(emptyList())

            val supportedBitPerfect = allSupported
                .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            val supportedDefault = allSupported
                .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT }

            if (appliedDeviceId != -1 && appliedDeviceId != device.id) {
                runCatching {
                    val prev = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                        .firstOrNull { it.id == appliedDeviceId }
                    if (prev != null) am.clearPreferredMixerAttributes(streamAttributes(), prev)
                }
            }

            fun rankCandidates(list: List<AudioMixerAttributes>): List<AudioMixerAttributes> =
                list.sortedByDescending { attr ->
                    val f = attr.format
                    scoreBitPerfectCandidate(
                        sampleRate = f.sampleRate,
                        desiredRate = desiredRate,
                        followSource = followSource,
                        encodingMatchesDesired = f.encoding == desiredEnc,
                        encodingRank = encodingRank(f.encoding),
                        channelMatchesDesired = f.channelMask == desiredChannelMask
                    )
                }

            fun tryApplyCandidates(
                candidates: List<AudioMixerAttributes>,
                behavior: Int,
                targetMode: UsbExclusiveMode
            ): Pair<AudioFormat, Boolean>? {
                if (candidates.isEmpty()) return null
                val ranked = rankCandidates(candidates)
                val top = ranked.first()
                val topFormat = top.format
                val topRate = if (topFormat.sampleRate == AudioFormat.SAMPLE_RATE_UNSPECIFIED) desiredRate else topFormat.sampleRate
                val topEnc = if (topFormat.encoding == AudioFormat.ENCODING_INVALID) desiredEnc else topFormat.encoding
                if (device.id == appliedDeviceId &&
                    topRate == appliedSampleRate &&
                    topEnc == appliedEncoding &&
                    lastTrackChannels == appliedChannels &&
                    activeMode == targetMode
                ) {
                    val unchangedFormat = AudioFormat.Builder()
                        .setEncoding(topEnc)
                        .setSampleRate(topRate)
                        .setChannelMask(desiredChannelMask)
                        .build()
                    return unchangedFormat to true
                }
                for (candidate in ranked.take(4)) {
                    val f = candidate.format
                    val hasCompleteFormat =
                        f.sampleRate != AudioFormat.SAMPLE_RATE_UNSPECIFIED &&
                            f.encoding != AudioFormat.ENCODING_INVALID &&
                            f.channelMask != AudioFormat.CHANNEL_INVALID
                    val targetFormat = if (hasCompleteFormat) {
                        f
                    } else {
                        AudioFormat.Builder()
                            .setEncoding(if (f.encoding == AudioFormat.ENCODING_INVALID) desiredEnc else f.encoding)
                            .setSampleRate(if (f.sampleRate == AudioFormat.SAMPLE_RATE_UNSPECIFIED) desiredRate else f.sampleRate)
                            .setChannelMask(if (f.channelMask == AudioFormat.CHANNEL_INVALID) desiredChannelMask else f.channelMask)
                            .build()
                    }
                    val mixer = if (hasCompleteFormat) {
                        candidate
                    } else {
                        AudioMixerAttributes.Builder(targetFormat)
                            .setMixerBehavior(behavior)
                            .build()
                    }
                    if (runCatching { am.setPreferredMixerAttributes(streamAttributes(), device, mixer) }.getOrDefault(false)) {
                        return targetFormat to false
                    }
                }
                return null
            }

            fun pickDeviceBestFormat(): AudioFormat {
                val rates = runCatching { device.sampleRates }.getOrDefault(intArrayOf())
                val rate = when {
                    rates.contains(desiredRate) -> desiredRate
                    !followSource && rates.contains(desiredRate * 2) -> desiredRate * 2
                    rates.contains(48000) -> 48000
                    rates.contains(44100) -> 44100
                    rates.isNotEmpty() -> rates.maxOrNull() ?: desiredRate
                    else -> desiredRate
                }
                val encodings = runCatching { device.encodings }.getOrDefault(intArrayOf())
                val enc = when {
                    encodings.contains(desiredEnc) -> desiredEnc
                    encodings.contains(AudioFormat.ENCODING_PCM_24BIT_PACKED) -> AudioFormat.ENCODING_PCM_24BIT_PACKED
                    encodings.contains(AudioFormat.ENCODING_PCM_32BIT) -> AudioFormat.ENCODING_PCM_32BIT
                    encodings.contains(AudioFormat.ENCODING_PCM_FLOAT) -> AudioFormat.ENCODING_PCM_FLOAT
                    else -> AudioFormat.ENCODING_PCM_16BIT
                }
                return AudioFormat.Builder()
                    .setEncoding(enc)
                    .setSampleRate(rate)
                    .setChannelMask(desiredChannelMask)
                    .build()
            }

            // 1. 优先尝试系统原生 BIT_PERFECT 独占（Pixel / Sony / 开放该能力的 HAL）
            val bpResult = tryApplyCandidates(
                supportedBitPerfect,
                AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT,
                UsbExclusiveMode.BIT_PERFECT
            )
            if (bpResult != null) {
                val (fmt, unchanged) = bpResult
                if (unchanged) return@runCatching
                appliedDeviceId = device.id
                appliedSampleRate = fmt.sampleRate
                appliedEncoding = fmt.encoding
                appliedChannels = lastTrackChannels
                activeMode = UsbExclusiveMode.BIT_PERFECT
                updateOutputLabelLocked()
                return@runCatching
            }

            val bestManualFormat = pickDeviceBestFormat()
            if (supportedBitPerfect.isEmpty()) {
                val manualBp = AudioMixerAttributes.Builder(bestManualFormat)
                    .setMixerBehavior(AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT)
                    .build()
                if (runCatching { am.setPreferredMixerAttributes(streamAttributes(), device, manualBp) }.getOrDefault(false)) {
                    appliedDeviceId = device.id
                    appliedSampleRate = bestManualFormat.sampleRate
                    appliedEncoding = bestManualFormat.encoding
                    appliedChannels = lastTrackChannels
                    activeMode = UsbExclusiveMode.BIT_PERFECT
                    updateOutputLabelLocked()
                    return@runCatching
                }
            }

            // 2. 系统 HAL 未开放 bit-perfect（如 ColorOS / HyperOS / OriginOS 的 hifi_playback mixerBehaviors=0）：
            //    自动降级到系统 Hi-Res 直通协商（MIXER_BEHAVIOR_DEFAULT + 原生采样率/位深）
            val hiResResult = tryApplyCandidates(
                supportedDefault,
                AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT,
                UsbExclusiveMode.HIRES_DIRECT
            )
            if (hiResResult != null) {
                val (fmt, unchanged) = hiResResult
                if (unchanged) return@runCatching
                appliedDeviceId = device.id
                appliedSampleRate = fmt.sampleRate
                appliedEncoding = fmt.encoding
                appliedChannels = lastTrackChannels
                activeMode = UsbExclusiveMode.HIRES_DIRECT
                updateOutputLabelLocked()
                return@runCatching
            }

            val manualDefault = AudioMixerAttributes.Builder(bestManualFormat)
                .setMixerBehavior(AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT)
                .build()
            if (runCatching { am.setPreferredMixerAttributes(streamAttributes(), device, manualDefault) }.getOrDefault(false)) {
                appliedDeviceId = device.id
                appliedSampleRate = bestManualFormat.sampleRate
                appliedEncoding = bestManualFormat.encoding
                appliedChannels = lastTrackChannels
                activeMode = UsbExclusiveMode.HIRES_DIRECT
                updateOutputLabelLocked()
                return@runCatching
            }

            // 3. 若 ROM 混音器接口完全锁定，仍保留 USB 硬件路由锁定 + 独占焦点保护 + 禁用硬件 Offload
            if (device.id == appliedDeviceId &&
                bestManualFormat.sampleRate == appliedSampleRate &&
                bestManualFormat.encoding == appliedEncoding &&
                lastTrackChannels == appliedChannels &&
                activeMode == UsbExclusiveMode.USB_LOCKED
            ) {
                return@runCatching
            }
            appliedDeviceId = device.id
            appliedSampleRate = bestManualFormat.sampleRate
            appliedEncoding = bestManualFormat.encoding
            appliedChannels = lastTrackChannels
            activeMode = UsbExclusiveMode.USB_LOCKED
            updateOutputLabelLocked()
        }.exceptionOrNull()?.let { "USB 独占开启失败：${it.message ?: "设备不支持"}" }
    }

    private fun clearLocked(context: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        val am = context.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            val device = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.id == appliedDeviceId } ?: usbOutput(am)
            if (device != null) am.clearPreferredMixerAttributes(streamAttributes(), device)
        }
        appliedDeviceId = -1
        appliedSampleRate = 0
        appliedEncoding = AudioFormat.ENCODING_INVALID
        appliedChannels = 0
        activeMode = UsbExclusiveMode.NONE
        updateOutputLabelLocked()
    }

    /** USB 设备拔出后系统规则随之失效：延迟 500ms 复核，避免 DAC 切换采样率瞬断重枚举误关开关。 */
    private fun watchDevicesLocked(context: Context) {
        if (deviceCallback != null) return
        val app = context.applicationContext
        val am = app.getSystemService(AudioManager::class.java) ?: return
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
                val hasUsb = addedDevices.any {
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (!hasUsb) return
                synchronized(lock) {
                    pendingUnplugCheck?.let { mainHandler.removeCallbacks(it) }
                    pendingUnplugCheck = null
                    onDevicePresenceChanged?.invoke(true)
                    if (Prefs(app).usbExclusiveEnabled) {
                        val dev = usbOutput(am)
                        if (dev != null && applyLocked(app, am, dev) == null) {
                            notifyRuntimeChanged(active = true, device = dev, forceRebuildTrack = true)
                        }
                    } else if (Prefs(app).usbExclusiveAutoAttach) {
                        mainHandler.postDelayed({
                            if (!Prefs(app).usbExclusiveEnabled && isUsbDeviceConnected(app)) {
                                toggleWithUacDirect(app, true) { _, _ -> }
                            }
                        }, 300L)
                    }
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
                val relevant = removedDevices.any {
                    it.id == appliedDeviceId ||
                        it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (!relevant) return
                synchronized(lock) {
                    if (removedDevices.any { it.id == appliedDeviceId }) {
                        appliedDeviceId = -1
                        appliedSampleRate = 0
                        appliedEncoding = AudioFormat.ENCODING_INVALID
                        appliedChannels = 0
                        activeMode = UsbExclusiveMode.NONE
                        updateOutputLabelLocked()
                    }
                    pendingUnplugCheck?.let { mainHandler.removeCallbacks(it) }
                    val check = Runnable {
                        synchronized(lock) {
                            pendingUnplugCheck = null
                            val stillConnected = usbOutput(am) != null || UsbDacController.findUacDevice(app) != null
                            onDevicePresenceChanged?.invoke(stillConnected)
                            if (!Prefs(app).usbExclusiveEnabled) return@synchronized
                            val dev = usbOutput(am)
                            if (dev != null) {
                                // DAC 只是重枚举（如切采样率），自动恢复独占
                                if (applyLocked(app, am, dev) == null) {
                                    notifyRuntimeChanged(active = true, device = dev, forceRebuildTrack = false)
                                }
                            } else {
                                Prefs(app).usbExclusiveEnabled = false
                                notifyStateChanged(false)
                                onUnexpectedUnplug?.invoke()
                                notifyRuntimeChanged(active = false, device = null, forceRebuildTrack = true)
                            }
                        }
                    }
                    pendingUnplugCheck = check
                    mainHandler.postDelayed(check, 500L)
                }
            }
        }
        runCatching {
            am.registerAudioDeviceCallback(cb, mainHandler)
            deviceCallback = cb
        }
    }

    private fun notifyStateChanged(enabled: Boolean) {
        val listener = onStateChanged ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            listener(enabled)
        } else {
            mainHandler.post { listener(enabled) }
        }
    }

    private fun notifyRuntimeChanged(
        active: Boolean,
        device: AudioDeviceInfo?,
        forceRebuildTrack: Boolean
    ) {
        val listener = onExclusiveRuntimeChanged ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            listener(active, device, forceRebuildTrack)
        } else {
            mainHandler.post { listener(active, device, forceRebuildTrack) }
        }
    }

    internal fun formatOutputLabel(sampleRate: Int, encoding: Int, mode: UsbExclusiveMode): String? {
        if (sampleRate <= 0 || mode == UsbExclusiveMode.NONE) return null
        val rate = if (sampleRate % 1000 == 0) {
            "${sampleRate / 1000}kHz"
        } else {
            String.format(java.util.Locale.US, "%.1fkHz", sampleRate / 1000f)
        }
        val bits = when (encoding) {
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24bit"
            AudioFormat.ENCODING_PCM_32BIT -> "32bit"
            AudioFormat.ENCODING_PCM_FLOAT -> "32bit float"
            else -> "16bit"
        }
        val suffix = when (mode) {
            UsbExclusiveMode.UAC_DIRECT -> "UAC 硬件独占"
            UsbExclusiveMode.BIT_PERFECT -> "Bit-Perfect 直通"
            UsbExclusiveMode.HIRES_DIRECT -> "Hi-Res 直通"
            UsbExclusiveMode.USB_LOCKED -> "USB 路由锁定"
            UsbExclusiveMode.NONE -> return null
        }
        return "$rate / $bits · $suffix"
    }

    private fun updateOutputLabelLocked() {
        val label = if (appliedDeviceId == -1) null else formatOutputLabel(appliedSampleRate, appliedEncoding, activeMode)
        if (label != outputFormatLabel) {
            outputFormatLabel = label
            val listener = onFormatChanged
            if (listener != null) {
                if (Looper.myLooper() == Looper.getMainLooper()) listener(label)
                else mainHandler.post { listener(label) }
            }
        }
    }
}