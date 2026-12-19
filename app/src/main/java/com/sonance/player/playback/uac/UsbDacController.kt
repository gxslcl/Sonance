package com.sonance.player.playback.uac

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.util.Log
import androidx.media3.common.C
import com.sonance.player.data.Prefs
import java.nio.ByteBuffer
import kotlin.math.pow

/**
 * USB DAC 实时硬件描述符与传输遥测快照（供「USB 独占输出」设置页与诊断抽屉展示）。
 */
data class UsbDiagnosticSnapshot(
    val attached: Boolean,
    val running: Boolean,
    val deviceLost: Boolean,
    val productName: String?,
    val vendorId: Int,
    val productId: Int,
    val isUac2: Boolean,
    val acInterfaceNumber: Int,
    val clockSourceId: Int,
    val featureUnitId: Int,
    val hwVolSupported: Boolean,
    val hwVolMinDb: Float,
    val hwVolMaxDb: Float,
    val activeInterfaceNum: Int,
    val activeAltSetting: Int,
    val activeChannels: Int,
    val activeSlotBytes: Int,
    val activeBitResolution: Int,
    val syncType: Int,
    val epOutAddress: Int,
    val epFeedbackAddress: Int,
    val activeSampleRate: Int,
    val supportedSampleRates: List<Int>,
    val bufferedFrames: Int,
    val framesPlayed: Long,
    val activeVolumeMode: String,
    val formatLabel: String?
)

/**
 * 用户态 UAC 1.0 / 2.0 硬件独占 USB DAC 控制器（海贝 / UAPP 同款机制）。
 *
 * 流程：
 * 1. 通过标准 Android [UsbManager.requestPermission] 获取 USB 设备访问权限（无需 Root / Shizuku）；
 * 2. 调用 [UsbDeviceConnection.claimInterface](iface, force = true) 卸载内核 `snd-usb-audio`，
 *    彻底将外置 DAC 从安卓系统混音器（AudioFlinger）中物理隔离；
 * 3. 解析 UAC 描述符，通过控制传输切换硬件采样率（UAC2 Clock Source / UAC1 EP SET_CUR）与音量；
 * 4. 启动纯 C 同步传输引擎 [UacNative]，直接向 `/dev/bus/usb` 发送 ISO 数据包。
 */
object UsbDacController {

    private const val TAG = "UsbDacController"
    private const val ACTION_USB_PERMISSION = "com.sonance.player.action.USB_DAC_PERMISSION"

    private val lock = Any()

    private var connection: UsbDeviceConnection? = null
    private var claimedDevice: UsbDevice? = null
    private val claimedInterfaces = mutableListOf<UsbInterface>()
    private var descriptor: UacDeviceDescriptor? = null
    private var supportedRates: List<Int> = emptyList()

    private var nativeHandle: Long = 0L
    private var activeAlt: UacAltSetting? = null
    private var activeSampleRate: Int = 0
    private var activeChannels: Int = 0
    private var lastFollowSource: Boolean = true
    private var lastDesiredBitDepth: Int = 24
    private var lastPausedState: Boolean = false

    // Hardware volume (in 1/256 dB units per UAC spec)
    private var hwVolSupported = false
    private var hwVolMin = 0
    private var hwVolMax = 0
    private var currentVolume = 1.0f
    private var lastAppliedHwVolQ8: Int? = null

    private var detachReceiver: BroadcastReceiver? = null
    private var permReceiver: BroadcastReceiver? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var watchdogTask: Runnable? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var perfHintSession: PerformanceHintManager.Session? = null
    private var perfHintTids: IntArray = intArrayOf()
    private var callerAudioTid: Int = 0
    private var appContext: Context? = null

    @Volatile
    var isAttached: Boolean = false
        private set

    @Volatile
    var deviceProductName: String? = null
        private set

    @Volatile
    var activeFormatLabel: String? = null
        private set

    @Volatile
    var onDetachedUnexpectedly: (() -> Unit)? = null

    @Volatile
    var onFormatChanged: ((String?) -> Unit)? = null

    /** 查找当前已连接的支持 USB Audio Class 的外置 DAC / 小尾巴。 */
    fun findUacDevice(context: Context): UsbDevice? {
        val um = context.applicationContext.getSystemService(UsbManager::class.java) ?: return null
        return um.deviceList.values.firstOrNull { dev ->
            var hasAudio = false
            for (i in 0 until dev.interfaceCount) {
                val iface = dev.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO) {
                    hasAudio = true
                    break
                }
            }
            hasAudio
        }
    }

    /**
     * 检查是否已有 USB 权限；若已有则立刻接管并返回 true，否则弹出系统 USB 授权框并在回调中通知结果。
     */
    fun attachOrRequestPermission(
        context: Context,
        onResult: (attached: Boolean, message: String?) -> Unit
    ) {
        if (!UacNative.isLoaded) {
            onResult(false, "原生 UAC 驱动库未加载")
            return
        }
        val app = context.applicationContext
        val um = app.getSystemService(UsbManager::class.java)
        if (um == null) {
            onResult(false, "无法访问 USB 服务")
            return
        }
        val device = findUacDevice(app)
        if (device == null) {
            onResult(false, "未检测到支持 UAC 协议的 USB DAC")
            return
        }
        if (isAttached && claimedDevice?.deviceId == device.deviceId) {
            onResult(true, null)
            return
        }
        if (um.hasPermission(device)) {
            val err = attachLocked(app, um, device)
            onResult(err == null, err)
            return
        }

        // 发起标准系统 USB 权限申请弹窗
        synchronized(lock) {
            permReceiver?.let { runCatching { app.unregisterReceiver(it) } }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    if (intent.action != ACTION_USB_PERMISSION) return
                    runCatching { app.unregisterReceiver(this) }
                    synchronized(lock) { if (permReceiver === this) permReceiver = null }
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val dev = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    } ?: device
                    if (!granted) {
                        onResult(false, "未授予 USB 设备访问权限")
                        return
                    }
                    val err = attachLocked(app, um, dev)
                    onResult(err == null, err)
                }
            }
            permReceiver = receiver
            val filter = IntentFilter(ACTION_USB_PERMISSION)
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                app.registerReceiver(receiver, filter)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(
                app,
                0,
                Intent(ACTION_USB_PERMISSION).setPackage(app.packageName),
                flags
            )
            um.requestPermission(device, pi)
        }
    }

    private fun attachLocked(app: Context, um: UsbManager, device: UsbDevice): String? = synchronized(lock) {
        detachLocked(app)
        val conn = um.openDevice(device) ?: return@synchronized "无法打开 USB 设备连接"
        val raw = conn.rawDescriptors
        val parsed = if (raw != null) UacDescriptorParser.parse(raw) else null
        if (parsed == null) {
            conn.close()
            return@synchronized "该 USB 设备不包含有效的 PCM 音频流描述符"
        }

        // 强行接管 AudioControl 与所有 AudioStreaming 接口（内核自动卸载 snd-usb-audio）
        val targetIfaceNums = buildSet {
            add(parsed.acInterfaceNumber)
            parsed.altSettings.forEach { add(it.interfaceNumber) }
        }
        val claimed = mutableListOf<UsbInterface>()
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.id in targetIfaceNums && claimed.none { it.id == iface.id }) {
                if (!conn.claimInterface(iface, true)) {
                    claimed.forEach { conn.releaseInterface(it) }
                    conn.close()
                    return@synchronized "无法独占声明 USB 音频接口 #${iface.id}"
                }
                claimed += iface
            }
        }

        // 查询支持的采样率
        val rates = if (parsed.isUac2 && parsed.clockSourceId > 0) {
            queryUac2Rates(conn, parsed.acInterfaceNumber, parsed.clockSourceId)
                .ifEmpty { listOf(44_100, 48_000, 96_000, 192_000) }
        } else {
            parsed.altSettings.flatMap { it.discreteRates }.distinct().sorted()
                .ifEmpty { listOf(44_100, 48_000) }
        }

        // 探测硬件音量范围并解除静音
        hwVolSupported = false
        lastAppliedHwVolQ8 = null
        if (parsed.featureUnitId > 0) {
            probeFeatureUnitVolume(conn, parsed)
        }

        val handle = UacNative.nativeCreate()
        if (handle == 0L) {
            claimed.forEach { conn.releaseInterface(it) }
            conn.close()
            return@synchronized "原生 UAC 引擎初始化失败"
        }

        connection = conn
        claimedDevice = device
        claimedInterfaces.clear()
        claimedInterfaces.addAll(claimed)
        descriptor = parsed
        supportedRates = rates
        nativeHandle = handle
        appContext = app
        deviceProductName = device.productName?.takeIf { it.isNotBlank() } ?: "USB DAC"
        isAttached = true
        registerDetachReceiverLocked(app)
        startWatchdogLocked(app)

        Log.i(
            TAG,
            "Attached UAC${if (parsed.isUac2) "2" else "1"} DAC: ${deviceProductName} " +
                "altSettings=${parsed.altSettings.size} rates=$rates hwVol=$hwVolSupported"
        )
        return@synchronized null
    }

    /**
     * 按音轨参数选择最优 AltSetting 与采样率并启动原生 ISO 传输线程。
     * 返回实际协商的采样率（供 AudioSink 确认），失败返回 0。
     */
    fun configureAndStart(
        desiredSampleRate: Int,
        desiredChannels: Int,
        desiredBitDepth: Int,
        followSource: Boolean
    ): Int = synchronized(lock) {
        val conn = connection ?: return@synchronized 0
        val desc = descriptor ?: return@synchronized 0
        val handle = nativeHandle
        if (handle == 0L || !isAttached) return@synchronized 0

        val targetCh = desiredChannels.coerceIn(1, 2)
        // 2. 选择最优 AltSetting：按位深策略（跟随源 / 24-bit 兼容 / 32-bit 原生）与声道匹配
        val bitPolicy = appContext?.let { Prefs(it).usbExclusiveBitDepthPolicy } ?: "source"
        val effectiveDesiredBits = when (bitPolicy) {
            "24" -> desiredBitDepth.coerceAtMost(24)
            "32" -> 32
            else -> desiredBitDepth
        }
        val alt = when (bitPolicy) {
            "24" -> desc.altSettings.sortedWith(
                compareByDescending<UacAltSetting> { it.channels == targetCh }
                    .thenByDescending { it.bitResolution == 24 }
                    .thenByDescending { it.bitResolution in 16..24 }
                    .thenByDescending { it.bitResolution }
                    .thenByDescending { it.slotBytes }
            )
            else -> desc.altSettings.sortedWith(
                compareByDescending<UacAltSetting> { it.channels == targetCh }
                    .thenByDescending { it.bitResolution >= effectiveDesiredBits }
                    .thenByDescending { it.bitResolution }
                    .thenByDescending { it.slotBytes }
            )
        }.firstOrNull() ?: return@synchronized 0

        // 选择目标采样率
        val availRates = if (!desc.isUac2 && alt.discreteRates.isNotEmpty()) alt.discreteRates else supportedRates
        val chosenRate = when {
            availRates.contains(desiredSampleRate) -> desiredSampleRate
            !followSource && availRates.contains(desiredSampleRate * 2) -> desiredSampleRate * 2
            availRates.contains(48_000) -> 48_000
            availRates.contains(44_100) -> 44_100
            availRates.isNotEmpty() -> availRates.first()
            else -> desiredSampleRate
        }

        // 若配置与当前正在运行的流完全一致，直接复用不重启
        if (activeAlt == alt && activeSampleRate == chosenRate && activeChannels == alt.channels &&
            UacNative.nativeIsRunning(handle)
        ) {
            return@synchronized chosenRate
        }

        val switchingFromActive = activeSampleRate > 0 && (activeSampleRate != chosenRate || activeAlt != alt)
        UacNative.nativeStop(handle)
        val muteMs = appContext?.let { Prefs(it).usbExclusiveRateSwitchMuteMs } ?: 0
        if (switchingFromActive && muteMs > 0) {
            runCatching { Thread.sleep(muteMs.toLong().coerceIn(0L, 300L)) }
        }

        // 1. 先切回 alt 0 复位流接口（通过 USBDEVFS_SETINTERFACE 真正通知内核更新端点表）
        setInterfaceAlt(conn, alt.interfaceNumber, 0)
        // 2. 先设置一次采样率（部分 UAC2 DAC 要求在 alt 0 下切时钟）
        if (desc.isUac2 && desc.clockSourceId > 0) {
            setUac2SampleRate(conn, desc.acInterfaceNumber, desc.clockSourceId, chosenRate)
        }
        // 3. 激活目标 AltSetting（USBDEVFS_SETINTERFACE 同时更新 Linux 内核 ep_out/ep_in 端点表！）
        val setAltRc = setInterfaceAlt(conn, alt.interfaceNumber, alt.alternateSetting)
        if (setAltRc < 0) {
            Log.e(TAG, "USBDEVFS_SETINTERFACE iface=${alt.interfaceNumber} alt=${alt.alternateSetting} failed: $setAltRc")
            return@synchronized 0
        }
        // 4. 激活 AltSetting 后再确认一次硬件采样率（防止部分固件切换 alt 时复位时钟）
        if (desc.isUac2 && desc.clockSourceId > 0) {
            setUac2SampleRate(conn, desc.acInterfaceNumber, desc.clockSourceId, chosenRate)
        } else {
            setUac1SampleRate(conn, alt.epOutAddress, chosenRate)
        }
        // 5. 解除所有 Feature Unit 静音，确保 DAC 模拟输出打开
        if (desc.allFeatureUnitIds.isNotEmpty()) {
            unmuteAllFeatureUnits(conn, desc)
        }

        // 4. 计算发包频率（High-Speed UAC2: 8000 >> (bInterval-1); Full-Speed: 1000）
        val isHighSpeed = desc.isUac2 || alt.maxPacketSize > 1023
        val pktsPerSec = if (isHighSpeed) {
            (8000 shr (alt.bInterval - 1).coerceIn(0, 6)).coerceAtLeast(125)
        } else {
            (1000 shr (alt.bInterval - 1).coerceIn(0, 4)).coerceAtLeast(125)
        }

        lastAppliedHwVolQ8 = null
        applyVolumeLocked(currentVolume)

        val rc = UacNative.nativeStart(
            handle = handle,
            fd = conn.fileDescriptor,
            epOut = alt.epOutAddress,
            maxPacketSize = alt.maxPacketSize,
            packetsPerSec = pktsPerSec,
            sampleRate = chosenRate,
            channels = alt.channels,
            slotBytes = alt.slotBytes,
            bitDepth = alt.bitResolution,
            epFeedback = alt.epFeedbackAddress,
            isHighSpeed = isHighSpeed
        )
        if (rc != 0) {
            Log.e(TAG, "UacNative.nativeStart failed: rc=$rc")
            return@synchronized 0
        }

        activeAlt = alt
        activeSampleRate = chosenRate
        activeChannels = alt.channels
        lastFollowSource = followSource
        lastDesiredBitDepth = effectiveDesiredBits
        appContext?.let {
            val keepAlive = Prefs(it).usbExclusiveKeepAlive
            updateWakeLockLocked(it, acquire = keepAlive)
            updatePerfHintLocked(it, active = keepAlive)
        }
        updateLabelLocked()
        return@synchronized chosenRate
    }

    /** 刷新音量模式、安全上限与保活开关等运行时偏好，无需重启整个 USB 会话。 */
    fun refreshRuntimePrefs(context: Context) = synchronized(lock) {
        appContext = context.applicationContext
        if (!isAttached) return@synchronized
        lastAppliedHwVolQ8 = null
        applyVolumeLocked(currentVolume)
        val keepAlive = Prefs(context.applicationContext).usbExclusiveKeepAlive
        val running = nativeHandle != 0L && UacNative.nativeIsRunning(nativeHandle)
        updateWakeLockLocked(context.applicationContext, acquire = keepAlive && running)
        updatePerfHintLocked(context.applicationContext, active = keepAlive && running)
        updateLabelLocked()
    }

    /** 返回当前已连接 USB DAC 的实时描述符与传输遥测快照。 */
    fun snapshotDiagnostic(): UsbDiagnosticSnapshot? = synchronized(lock) {
        val dev = claimedDevice
        val desc = descriptor
        if (!isAttached || dev == null || desc == null) return@synchronized null
        val alt = activeAlt ?: desc.altSettings.firstOrNull()
        val handle = nativeHandle
        val volMode = appContext?.let { Prefs(it).usbExclusiveVolumeMode } ?: "auto"
        val effectiveVolMode = when {
            volMode == "fixed" -> "fixed"
            volMode == "software" -> "software"
            hwVolSupported -> "hardware"
            else -> "software"
        }
        UsbDiagnosticSnapshot(
            attached = isAttached,
            running = handle != 0L && UacNative.nativeIsRunning(handle),
            deviceLost = handle != 0L && UacNative.nativeIsDeviceLost(handle),
            productName = deviceProductName,
            vendorId = dev.vendorId,
            productId = dev.productId,
            isUac2 = desc.isUac2,
            acInterfaceNumber = desc.acInterfaceNumber,
            clockSourceId = desc.clockSourceId,
            featureUnitId = desc.featureUnitId,
            hwVolSupported = hwVolSupported,
            hwVolMinDb = hwVolMin / 256f,
            hwVolMaxDb = hwVolMax / 256f,
            activeInterfaceNum = alt?.interfaceNumber ?: -1,
            activeAltSetting = alt?.alternateSetting ?: -1,
            activeChannels = activeChannels.takeIf { it > 0 } ?: (alt?.channels ?: 0),
            activeSlotBytes = alt?.slotBytes ?: 0,
            activeBitResolution = alt?.bitResolution ?: 0,
            syncType = alt?.syncType ?: 0,
            epOutAddress = alt?.epOutAddress ?: 0,
            epFeedbackAddress = alt?.epFeedbackAddress ?: 0,
            activeSampleRate = activeSampleRate,
            supportedSampleRates = supportedRates.toList(),
            bufferedFrames = if (handle != 0L) UacNative.nativeGetBufferedFrames(handle) else 0,
            framesPlayed = if (handle != 0L) UacNative.nativeGetFramesPlayed(handle) else 0L,
            activeVolumeMode = effectiveVolMode,
            formatLabel = activeFormatLabel
        )
    }

    fun write(directBuf: ByteBuffer, offset: Int, length: Int, media3Encoding: Int): Int {
        val handle = nativeHandle
        if (handle == 0L || !isAttached) return -1
        val srcEnc = when (media3Encoding) {
            C.ENCODING_PCM_16BIT -> UacNative.SRC_ENC_PCM_16
            C.ENCODING_PCM_24BIT -> UacNative.SRC_ENC_PCM_24
            C.ENCODING_PCM_32BIT -> UacNative.SRC_ENC_PCM_32
            C.ENCODING_PCM_FLOAT -> UacNative.SRC_ENC_PCM_FLOAT
            else -> UacNative.SRC_ENC_PCM_16
        }
        return UacNative.nativeWrite(handle, directBuf, offset, length, srcEnc)
    }

    fun setPaused(paused: Boolean) {
        val handle = nativeHandle
        if (handle != 0L) UacNative.nativePause(handle, paused)
        synchronized(lock) {
            lastPausedState = paused
            val active = isAttached && !paused
            appContext?.let {
                updateWakeLockLocked(it, acquire = active)
                updatePerfHintLocked(it, active = active)
            }
        }
    }

    /** 将上游 ExoPlayer 音频写入线程 TID 也纳入 ADPF 调度保护，避免操作手机或熄屏时解码喂流被抢占/限频。 */
    fun registerCallerThread(tid: Int) {
        if (tid <= 0) return
        synchronized(lock) {
            if (callerAudioTid == tid) return
            callerAudioTid = tid
            if (isAttached && !lastPausedState) {
                appContext?.let { updatePerfHintLocked(it, active = true) }
            }
        }
    }

    /**
     * 当流意外停止或报 deviceLost 时，先核查 USB 设备是否仍在系统设备列表中。
     * 若设备并未物理拔出（常见于熄屏电源切换或操作手机高负载瞬态抖动），在原地重建/重启 UAC 流，
     * 避免误判为拔出而强行关闭 USB 独占。
     */
    fun recoverStreamIfPresent(context: Context): Boolean {
        val app = context.applicationContext
        synchronized(lock) {
            if (!isAttached) return false
            val dev = claimedDevice ?: return false
            val um = app.getSystemService(UsbManager::class.java) ?: return false
            val present = um.deviceList.values.firstOrNull { it.deviceId == dev.deviceId }
                ?: return false
            if (activeSampleRate <= 0 || activeChannels <= 0) return false

            val savedRate = activeSampleRate
            val savedCh = activeChannels
            val savedBits = lastDesiredBitDepth
            val savedFollow = lastFollowSource
            val savedPaused = lastPausedState

            Log.w(TAG, "UAC stream interrupted while DAC still attached; attempting seamless recovery (${savedRate}Hz)")

            // 1) 先尝试在现有 connection 上重启 native 流
            activeAlt = null
            val restartedRate = configureAndStart(savedRate, savedCh, savedBits, savedFollow)
            if (restartedRate > 0) {
                val h = nativeHandle
                if (h != 0L) UacNative.nativePause(h, savedPaused)
                return true
            }

            // 2) 若内核复位导致旧 fd/interface 失效，重新 openDevice + claimInterface + start
            if (!um.hasPermission(present)) return false
            val err = attachLocked(app, um, present)
            if (err != null) {
                Log.w(TAG, "UAC full re-attach failed: $err")
                return false
            }
            val reattachedRate = configureAndStart(savedRate, savedCh, savedBits, savedFollow)
            if (reattachedRate > 0) {
                val h = nativeHandle
                if (h != 0L) UacNative.nativePause(h, savedPaused)
                Log.i(TAG, "UAC seamless recovery succeeded after re-attach (${reattachedRate}Hz)")
                return true
            }
            return false
        }
    }

    fun flush() {
        val handle = nativeHandle
        if (handle != 0L) UacNative.nativeFlush(handle)
    }

    fun setVolume(volume: Float) = synchronized(lock) {
        currentVolume = volume.coerceIn(0f, 1f)
        lastAppliedHwVolQ8 = null
        applyVolumeLocked(currentVolume)
    }

    fun getFramesPlayed(): Long {
        val handle = nativeHandle
        return if (handle != 0L) UacNative.nativeGetFramesPlayed(handle) else 0L
    }

    fun getBufferedFrames(): Int {
        val handle = nativeHandle
        return if (handle != 0L) UacNative.nativeGetBufferedFrames(handle) else 0
    }

    fun isStreamRunning(): Boolean {
        val handle = nativeHandle
        return isAttached && handle != 0L && UacNative.nativeIsRunning(handle)
    }

    fun isDeviceLost(): Boolean {
        val handle = nativeHandle
        return handle != 0L && UacNative.nativeIsDeviceLost(handle)
    }

    /**
     * 当底层 ISO 线程报 ENODEV / POLLHUP 或看门狗检测到设备已物理拔出时调用：
     * 立即释放句柄与接口，并触发 [onDetachedUnexpectedly] 自动关闭 USB 独占与暂停播放。
     */
    fun handleUnexpectedDisconnect(context: Context) {
        val app = context.applicationContext
        val wasAttached = synchronized(lock) {
            if (isAttached || claimedDevice != null) {
                detachLocked(app)
                true
            } else {
                false
            }
        }
        if (wasAttached) {
            Log.i(TAG, "USB DAC disconnected unexpectedly; auto-disabling exclusive mode")
            onDetachedUnexpectedly?.invoke()
        }
    }

    fun getActiveSampleRate(): Int = activeSampleRate

    fun detach(context: Context) = synchronized(lock) {
        detachLocked(context.applicationContext)
    }

    private fun detachLocked(app: Context) {
        stopWatchdogLocked()
        updatePerfHintLocked(app, active = false)
        updateWakeLockLocked(app, acquire = false)
        detachReceiver?.let { runCatching { app.unregisterReceiver(it) } }
        detachReceiver = null
        val handle = nativeHandle
        nativeHandle = 0L
        if (handle != 0L) {
            UacNative.nativeDestroy(handle)
        }
        val conn = connection
        val alt = activeAlt
        if (conn != null && alt != null) {
            runCatching { setInterfaceAlt(conn, alt.interfaceNumber, 0) }
        }
        if (conn != null) {
            claimedInterfaces.forEach { iface ->
                runCatching { conn.releaseInterface(iface) }
            }
            runCatching { conn.close() }
        }
        claimedInterfaces.clear()
        connection = null
        claimedDevice = null
        descriptor = null
        supportedRates = emptyList()
        activeAlt = null
        activeSampleRate = 0
        activeChannels = 0
        hwVolSupported = false
        lastAppliedHwVolQ8 = null
        isAttached = false
        deviceProductName = null
        if (activeFormatLabel != null) {
            activeFormatLabel = null
            onFormatChanged?.invoke(null)
        }
    }

    private fun startWatchdogLocked(app: Context) {
        stopWatchdogLocked()
        val task = object : Runnable {
            override fun run() {
                var needDisconnect = false
                var needRecover = false
                synchronized(lock) {
                    if (!isAttached) return
                    val dev = claimedDevice ?: return
                    val um = app.getSystemService(UsbManager::class.java)
                    val stillPresent = um != null && um.deviceList.values.any { it.deviceId == dev.deviceId }
                    if (!stillPresent) {
                        needDisconnect = true
                    } else if (activeSampleRate > 0 && !lastPausedState) {
                        val handle = nativeHandle
                        val lostOrStopped = handle == 0L ||
                            UacNative.nativeIsDeviceLost(handle) ||
                            !UacNative.nativeIsRunning(handle)
                        if (lostOrStopped) {
                            needRecover = true
                        }
                    }
                }
                if (needDisconnect) {
                    handleUnexpectedDisconnect(app)
                } else {
                    if (needRecover && !recoverStreamIfPresent(app)) {
                        handleUnexpectedDisconnect(app)
                        return
                    }
                    if (isAttached) {
                        mainHandler.postDelayed(this, 1_200L)
                    }
                }
            }
        }
        watchdogTask = task
        mainHandler.postDelayed(task, 1_200L)
    }

    private fun stopWatchdogLocked() {
        watchdogTask?.let { mainHandler.removeCallbacks(it) }
        watchdogTask = null
    }

    private fun updatePerfHintLocked(app: Context, active: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (!active) {
            runCatching { perfHintSession?.close() }
            perfHintSession = null
            perfHintTids = intArrayOf()
            return
        }
        val handle = nativeHandle
        val ioTid = if (handle != 0L) UacNative.nativeGetIoThreadId(handle) else 0
        val tids = buildList {
            if (ioTid > 0) add(ioTid)
            if (callerAudioTid > 0 && callerAudioTid != ioTid) add(callerAudioTid)
        }.toIntArray()
        if (tids.isEmpty()) return
        if (perfHintSession != null && perfHintTids.contentEquals(tids)) return
        runCatching { perfHintSession?.close() }
        perfHintSession = null
        perfHintTids = intArrayOf()
        runCatching {
            val mgr = app.getSystemService(PerformanceHintManager::class.java) ?: return
            // 目标 16ms 周期（与 128-packet HS URB 对齐），通知内核 EAS 调度器同时保护 UAC IO 与音频写入线程
            val session = mgr.createHintSession(tids, 16_000_000L)
            if (session != null) {
                perfHintSession = session
                perfHintTids = tids
                Log.i(TAG, "ADPF PerformanceHintSession active for UAC tids=${tids.joinToString()}")
            }
        }
    }

    private fun updateWakeLockLocked(app: Context, acquire: Boolean) {
        if (acquire) {
            val wl = wakeLock ?: runCatching {
                app.getSystemService(PowerManager::class.java)
                    ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Sonance:UsbDacDirect")
                    ?.apply { setReferenceCounted(false) }
            }.getOrNull().also { wakeLock = it }
            if (wl != null && !wl.isHeld) {
                runCatching { wl.acquire() }
            }
        } else {
            wakeLock?.let { wl ->
                if (wl.isHeld) runCatching { wl.release() }
            }
        }
    }

    private fun registerDetachReceiverLocked(app: Context) {
        if (detachReceiver != null) return
        val rx = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != UsbManager.ACTION_USB_DEVICE_DETACHED) return
                val dev = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                val wasOurs = synchronized(lock) {
                    if (claimedDevice != null && (dev == null || dev.deviceId == claimedDevice?.deviceId)) {
                        detachLocked(app)
                        true
                    } else {
                        false
                    }
                }
                if (wasOurs) {
                    Log.i(TAG, "USB DAC detached by user")
                    onDetachedUnexpectedly?.invoke()
                }
            }
        }
        detachReceiver = rx
        val filter = IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED)
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            app.registerReceiver(rx, filter)
        }
    }

    private fun setInterfaceAlt(conn: UsbDeviceConnection, ifaceNum: Int, altSetting: Int): Int {
        // 必须使用 Linux USBDEVFS_SETINTERFACE ioctl，不能用 controlTransfer(0x0B)！
        // 否则 Linux usbcore 不会更新内核的 ep_out/ep_in 端点表，导致后续 ISO URB 全部 -ENOENT 无声。
        val rc = UacNative.nativeSetInterface(conn.fileDescriptor, ifaceNum, altSetting)
        if (rc == 0) return 0
        // 兜底尝试 Android SDK UsbDeviceConnection.setInterface
        val dev = claimedDevice
        if (dev != null) {
            for (i in 0 until dev.interfaceCount) {
                val iface = dev.getInterface(i)
                if (iface.id == ifaceNum && iface.alternateSetting == altSetting) {
                    if (conn.setInterface(iface)) return 0
                }
            }
        }
        return rc
    }

    private fun unmuteAllFeatureUnits(conn: UsbDeviceConnection, desc: UacDeviceDescriptor) {
        val unmute = byteArrayOf(0)
        for (fuId in desc.allFeatureUnitIds) {
            val wIndex = (fuId shl 8) or desc.acInterfaceNumber
            for (ch in 0..2) {
                conn.controlTransfer(0x21, 0x01, (0x01 shl 8) or ch, wIndex, unmute, 1, 150)
            }
        }
    }

    private fun queryUac2Rates(conn: UsbDeviceConnection, acIface: Int, clockId: Int): List<Int> {
        val buf = ByteArray(256)
        // UAC2 GET RANGE (0x02) on CS_SAM_FREQ_CONTROL (0x0100)
        val n = conn.controlTransfer(0xA1, 0x02, 0x0100, (clockId shl 8) or acIface, buf, buf.size, 500)
        return if (n > 2) UacDescriptorParser.parseUac2ClockRanges(buf, n) else emptyList()
    }

    private fun setUac2SampleRate(conn: UsbDeviceConnection, acIface: Int, clockId: Int, rate: Int) {
        val buf = byteArrayOf(
            (rate and 0xFF).toByte(),
            ((rate ushr 8) and 0xFF).toByte(),
            ((rate ushr 16) and 0xFF).toByte(),
            ((rate ushr 24) and 0xFF).toByte()
        )
        // UAC2 SET CUR (0x01) on CS_SAM_FREQ_CONTROL (0x0100)
        val rc = conn.controlTransfer(0x21, 0x01, 0x0100, (clockId shl 8) or acIface, buf, 4, 500)
        Log.i(TAG, "UAC2 set sample rate $rate Hz -> rc=$rc")
    }

    private fun setUac1SampleRate(conn: UsbDeviceConnection, epOut: Int, rate: Int) {
        val buf = byteArrayOf(
            (rate and 0xFF).toByte(),
            ((rate ushr 8) and 0xFF).toByte(),
            ((rate ushr 16) and 0xFF).toByte()
        )
        // UAC1 Endpoint SET_CUR (0x01) on SAMPLING_FREQ_CONTROL (0x0100)
        val rc = conn.controlTransfer(0x22, 0x01, 0x0100, epOut, buf, 3, 500)
        Log.i(TAG, "UAC1 set sample rate $rate Hz -> rc=$rc")
    }

    private fun probeFeatureUnitVolume(conn: UsbDeviceConnection, desc: UacDeviceDescriptor) {
        hwVolSupported = false
        hwVolMin = 0
        hwVolMax = 0
        lastAppliedHwVolQ8 = null
        if (desc.featureUnitId <= 0) return

        val wIndex = (desc.featureUnitId shl 8) or desc.acInterfaceNumber
        // Unmute master channel (ch=0) and L/R (ch=1,2)
        val unmute = byteArrayOf(0)
        for (ch in 0..2) {
            conn.controlTransfer(0x21, 0x01, (0x01 shl 8) or ch, wIndex, unmute, 1, 200)
        }
        if (desc.isUac2) {
            val buf = ByteArray(16)
            // UAC2 RANGE (0x02) on FU_VOLUME_CONTROL (0x02xx), 依次尝试 ch=0 (Master) 及 ch=1,2 (L/R)
            for (ch in 0..2) {
                val n = conn.controlTransfer(0xA1, 0x02, (0x02 shl 8) or ch, wIndex, buf, buf.size, 250)
                if (n >= 8) {
                    val min = (buf[2].toInt() and 0xFF) or (buf[3].toInt() shl 8)
                    val max = (buf[4].toInt() and 0xFF) or (buf[5].toInt() shl 8)
                    if (max > min) {
                        hwVolMin = min
                        hwVolMax = max
                        hwVolSupported = true
                        return
                    }
                }
            }
        } else {
            val minBuf = ByteArray(2)
            val maxBuf = ByteArray(2)
            // UAC1 GET_MIN (0x82) / GET_MAX (0x83) on FU_VOLUME_CONTROL (0x02xx)
            for (ch in 0..2) {
                val wValue = (0x02 shl 8) or ch
                val nMin = conn.controlTransfer(0xA1, 0x82, wValue, wIndex, minBuf, 2, 200)
                val nMax = conn.controlTransfer(0xA1, 0x83, wValue, wIndex, maxBuf, 2, 200)
                if (nMin == 2 && nMax == 2) {
                    val min = (minBuf[0].toInt() and 0xFF) or (minBuf[1].toInt() shl 8)
                    val max = (maxBuf[0].toInt() and 0xFF) or (maxBuf[1].toInt() shl 8)
                    if (max > min) {
                        hwVolMin = min
                        hwVolMax = max
                        hwVolSupported = true
                        return
                    }
                }
            }
        }
    }

    private fun applyVolumeLocked(vol: Float) {
        val conn = connection
        val desc = descriptor
        val handle = nativeHandle
        val volMode = appContext?.let { Prefs(it).usbExclusiveVolumeMode } ?: "auto"
        val safeCap = ((appContext?.let { Prefs(it).usbExclusiveSafeVolumePct } ?: 100) / 100f).coerceIn(0.2f, 1f)

        // 固定 0 dB 模式（Line Out 接外置耳放）：强制硬件满电平且软件增益 1.0，保持 Bit-Exact
        if (volMode == "fixed") {
            if (hwVolSupported && conn != null && desc != null && desc.featureUnitId > 0) {
                val wIndex = (desc.featureUnitId shl 8) or desc.acInterfaceNumber
                if (lastAppliedHwVolQ8 != hwVolMax) {
                    val buf = byteArrayOf((hwVolMax and 0xFF).toByte(), ((hwVolMax ushr 8) and 0xFF).toByte())
                    for (ch in 0..2) {
                        conn.controlTransfer(0x21, 0x01, (0x02 shl 8) or ch, wIndex, buf, 2, 150)
                    }
                    lastAppliedHwVolQ8 = hwVolMax
                }
            }
            if (handle != 0L) UacNative.nativeSetSoftwareGain(handle, 1.0f)
            return
        }

        val clampedVol = vol.coerceIn(0f, safeCap)
        // 采用感知均匀的 dB 步进曲线（满格 0 dB 保持 Bit-exact，每格音量键约 3.6 dB）
        val db = if (clampedVol >= 0.999f) 0.0 else (-54.0 * (1.0 - clampedVol.toDouble())).coerceIn(-60.0, 0.0)

        val tryHardware = volMode != "software"
        if (tryHardware && hwVolSupported && conn != null && desc != null && desc.featureUnitId > 0) {
            val wIndex = (desc.featureUnitId shl 8) or desc.acInterfaceNumber
            val targetQ8 = when {
                clampedVol <= 0.001f -> hwVolMin
                clampedVol >= 0.999f -> hwVolMax
                else -> (hwVolMax + (db * 256.0).toInt()).coerceIn(hwVolMin, hwVolMax)
            }
            var hwWriteOk = (lastAppliedHwVolQ8 == targetQ8)
            if (!hwWriteOk) {
                val buf = byteArrayOf((targetQ8 and 0xFF).toByte(), ((targetQ8 ushr 8) and 0xFF).toByte())
                var anyChannelOk = false
                for (ch in 0..2) {
                    val written = conn.controlTransfer(0x21, 0x01, (0x02 shl 8) or ch, wIndex, buf, 2, 150)
                    if (written >= 2) anyChannelOk = true
                }
                if (anyChannelOk) {
                    lastAppliedHwVolQ8 = targetQ8
                    hwWriteOk = true
                } else {
                    // 硬件音量写入失败（如固定电平 Line Out 或固件拒绝 SET_CUR），自动降级为软件增益
                    Log.w(TAG, "Hardware volume SET_CUR failed for FU=${desc.featureUnitId}; falling back to software gain")
                    hwVolSupported = false
                    lastAppliedHwVolQ8 = null
                }
            }
            if (hwWriteOk) {
                // Keep native software gain at 1.0 (bit-exact!) when hardware DAC volume is active
                if (handle != 0L) UacNative.nativeSetSoftwareGain(handle, 1.0f)
                return
            }
        }

        if (handle != 0L) {
            val swGain = when {
                clampedVol <= 0.001f -> 0.0f
                clampedVol >= 0.999f -> 1.0f
                else -> 10.0.pow(db / 20.0).toFloat().coerceIn(0f, 1f)
            }
            UacNative.nativeSetSoftwareGain(handle, swGain)
        }
    }

    private fun updateLabelLocked() {
        val alt = activeAlt
        val desc = descriptor
        val label = if (!isAttached || alt == null || desc == null || activeSampleRate <= 0) {
            null
        } else {
            val rate = if (activeSampleRate % 1000 == 0) {
                "${activeSampleRate / 1000}kHz"
            } else {
                String.format(java.util.Locale.US, "%.1fkHz", activeSampleRate / 1000f)
            }
            val proto = if (desc.isUac2) "UAC2" else "UAC1"
            val name = deviceProductName?.take(14)?.let { " ($it)" } ?: ""
            "$rate / ${alt.bitResolution}bit · $proto 硬件独占$name"
        }
        if (label != activeFormatLabel) {
            activeFormatLabel = label
            onFormatChanged?.invoke(label)
        }
    }
}
