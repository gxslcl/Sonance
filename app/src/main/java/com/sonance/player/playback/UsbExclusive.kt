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

    @Volatile
    var onStateChanged: ((Boolean) -> Unit)? = null

    /**
     * 通知 PlaybackService 同步真全局独占运行态：
     * - active: 是否处于 USB 独占生效状态；
     * - device: 当前锁定的 USB DAC 设备（用于 ExoPlayer.setPreferredAudioDevice）；
     * - forceRebuildTrack: 开关切换或格式重协商后重建 AudioTrack，确保系统 AudioFlinger 立刻切入 BIT_PERFECT 独占通道。
     */
    @Volatile
    var onExclusiveRuntimeChanged: ((active: Boolean, device: AudioDeviceInfo?, forceRebuildTrack: Boolean) -> Unit)? = null

    fun isActive(): Boolean = synchronized(lock) { appliedDeviceId != -1 }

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

            val supportedBitPerfect = runCatching {
                am.getSupportedMixerAttributes(device)
                    .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            }.getOrDefault(emptyList())

            val rankedSupported = supportedBitPerfect.sortedByDescending { attr ->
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

            if (appliedDeviceId != -1 && appliedDeviceId != device.id) {
                runCatching {
                    val prev = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                        .firstOrNull { it.id == appliedDeviceId }
                    if (prev != null) am.clearPreferredMixerAttributes(streamAttributes(), prev)
                }
            }

            if (rankedSupported.isNotEmpty()) {
                val top = rankedSupported.first()
                val topFormat = top.format
                val topRate = if (topFormat.sampleRate == AudioFormat.SAMPLE_RATE_UNSPECIFIED) desiredRate else topFormat.sampleRate
                val topEnc = if (topFormat.encoding == AudioFormat.ENCODING_INVALID) desiredEnc else topFormat.encoding
                if (device.id == appliedDeviceId &&
                    topRate == appliedSampleRate &&
                    topEnc == appliedEncoding &&
                    lastTrackChannels == appliedChannels
                ) {
                    return@runCatching
                }

                var appliedFormat: AudioFormat? = null
                for (candidate in rankedSupported.take(3)) {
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
                    // 参数完整时直接复用系统白名单返回的 AudioMixerAttributes，避免二次构建失配
                    val mixer = if (hasCompleteFormat) {
                        candidate
                    } else {
                        AudioMixerAttributes.Builder(targetFormat)
                            .setMixerBehavior(AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT)
                            .build()
                    }
                    if (am.setPreferredMixerAttributes(streamAttributes(), device, mixer)) {
                        appliedFormat = targetFormat
                        break
                    }
                }

                val finalFormat = appliedFormat
                    ?: throw IllegalStateException("系统混音器拒绝了 bit-perfect 请求（${topRate}Hz），请暂停其他音频应用或重插 USB 设备重试")

                appliedDeviceId = device.id
                appliedSampleRate = finalFormat.sampleRate
                appliedEncoding = finalFormat.encoding
                appliedChannels = lastTrackChannels
                updateOutputLabelLocked()
            } else {
                val rates = runCatching { device.sampleRates }.getOrDefault(intArrayOf())
                val rate = when {
                    rates.contains(desiredRate) -> desiredRate
                    rates.contains(48000) -> 48000
                    rates.contains(44100) -> 44100
                    rates.isNotEmpty() -> rates[0]
                    else -> desiredRate
                }
                val encodings = runCatching { device.encodings }.getOrDefault(intArrayOf())
                val enc = when {
                    encodings.contains(desiredEnc) -> desiredEnc
                    encodings.contains(AudioFormat.ENCODING_PCM_24BIT_PACKED) -> AudioFormat.ENCODING_PCM_24BIT_PACKED
                    encodings.contains(AudioFormat.ENCODING_PCM_32BIT) -> AudioFormat.ENCODING_PCM_32BIT
                    else -> AudioFormat.ENCODING_PCM_16BIT
                }
                if (device.id == appliedDeviceId &&
                    rate == appliedSampleRate &&
                    enc == appliedEncoding &&
                    lastTrackChannels == appliedChannels
                ) {
                    return@runCatching
                }
                val chosenFormat = AudioFormat.Builder()
                    .setEncoding(enc)
                    .setSampleRate(rate)
                    .setChannelMask(desiredChannelMask)
                    .build()
                val mixer = AudioMixerAttributes.Builder(chosenFormat)
                    .setMixerBehavior(AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT)
                    .build()
                val accepted = am.setPreferredMixerAttributes(streamAttributes(), device, mixer)
                if (!accepted) {
                    throw IllegalStateException("当前手机系统或该 USB 设备未开放 bit-perfect 直通支持")
                }
                appliedDeviceId = device.id
                appliedSampleRate = chosenFormat.sampleRate
                appliedEncoding = chosenFormat.encoding
                appliedChannels = lastTrackChannels
                updateOutputLabelLocked()
            }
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
                    if (Prefs(app).usbExclusiveEnabled) {
                        val dev = usbOutput(am)
                        if (dev != null && applyLocked(app, am, dev) == null) {
                            notifyRuntimeChanged(active = true, device = dev, forceRebuildTrack = true)
                        }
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
                        updateOutputLabelLocked()
                    }
                    pendingUnplugCheck?.let { mainHandler.removeCallbacks(it) }
                    val check = Runnable {
                        synchronized(lock) {
                            pendingUnplugCheck = null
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
                                notifyRuntimeChanged(active = false, device = null, forceRebuildTrack = false)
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

    private fun updateOutputLabelLocked() {
        val label = if (appliedDeviceId == -1 || appliedSampleRate <= 0) {
            null
        } else {
            val rate = if (appliedSampleRate % 1000 == 0) {
                "${appliedSampleRate / 1000}kHz"
            } else {
                String.format(java.util.Locale.US, "%.1fkHz", appliedSampleRate / 1000f)
            }
            val bits = when (appliedEncoding) {
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24bit"
                AudioFormat.ENCODING_PCM_32BIT -> "32bit"
                AudioFormat.ENCODING_PCM_FLOAT -> "32bit float"
                else -> "16bit"
            }
            "$rate / $bits"
        }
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