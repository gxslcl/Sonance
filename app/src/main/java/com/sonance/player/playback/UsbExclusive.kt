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
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
        }.getOrNull()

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

            val bestSupported = supportedBitPerfect.maxByOrNull { attr ->
                val f = attr.format
                var score = 0
                // 跟随源策略不给「更高采样率」加分：宁可回落到 44.1/48k 也不升频
                score += when {
                    f.sampleRate == desiredRate -> 10_000
                    !followSource && f.sampleRate == desiredRate * 2 -> 3_000
                    f.sampleRate == 48_000 || f.sampleRate == 44_100 -> 1_000
                    !followSource && f.sampleRate > desiredRate -> 500
                    else -> 0
                }
                score += if (f.encoding == desiredEnc) 500 else encodingRank(f.encoding) * 80
                if (f.channelMask == desiredChannelMask) score += 200
                score
            }

            val chosenFormat = if (bestSupported != null) {
                val f = bestSupported.format
                val targetRate = if (f.sampleRate == AudioFormat.SAMPLE_RATE_UNSPECIFIED) desiredRate else f.sampleRate
                val targetEnc = if (f.encoding == AudioFormat.ENCODING_INVALID) desiredEnc else f.encoding
                val targetMask = if (f.channelMask == AudioFormat.CHANNEL_INVALID) desiredChannelMask else f.channelMask
                if (device.id == appliedDeviceId &&
                    targetRate == appliedSampleRate &&
                    targetEnc == appliedEncoding &&
                    lastTrackChannels == appliedChannels
                ) {
                    return@runCatching
                }
                AudioFormat.Builder()
                    .setEncoding(targetEnc)
                    .setSampleRate(targetRate)
                    .setChannelMask(targetMask)
                    .build()
            } else {
                val rates = runCatching { device.sampleRates }.getOrDefault(intArrayOf())
                val rate = when {
                    rates.contains(desiredRate) -> desiredRate
                    rates.contains(44100) -> 44100
                    rates.contains(48000) -> 48000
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
                AudioFormat.Builder()
                    .setEncoding(enc)
                    .setSampleRate(rate)
                    .setChannelMask(desiredChannelMask)
                    .build()
            }

            if (appliedDeviceId != -1 && appliedDeviceId != device.id) {
                runCatching {
                    val prev = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                        .firstOrNull { it.id == appliedDeviceId }
                    if (prev != null) am.clearPreferredMixerAttributes(streamAttributes(), prev)
                }
            }

            val mixer = AudioMixerAttributes.Builder(chosenFormat)
                .setMixerBehavior(AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT)
                .build()
            val accepted = am.setPreferredMixerAttributes(streamAttributes(), device, mixer)
            if (!accepted) {
                throw IllegalStateException("系统或当前 USB 设备拒绝了 bit-perfect 独占模式")
            }
            appliedDeviceId = device.id
            appliedSampleRate = chosenFormat.sampleRate
            appliedEncoding = chosenFormat.encoding
            appliedChannels = lastTrackChannels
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