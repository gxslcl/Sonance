package com.sonance.player.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player

/**
 * 系统音频焦点网关抽象，便于在 JVM 单元测试中用纯内存假实现验证焦点状态机。
 */
internal interface AudioFocusGateway {
    fun requestGain(listener: (Int) -> Unit): Boolean
    fun abandon()
}

/**
 * 音频焦点管理器与底层 ExoPlayer 的协作契约：
 * 暂停或空闲超时收尾时只释放焦点与音频管线，不清空会话媒体项或通知进度。
 */
internal interface AudioFocusPlayerHost {
    val playWhenReady: Boolean
    val playbackState: Int
    val isPlaying: Boolean
    val mediaItemCount: Int
    val isGapHolding: Boolean
    fun pausePlayer()
    fun playPlayer()
    fun stopPlayerForIdle()
    fun setDuckMultiplier(multiplier: Float)
}

internal class AndroidAudioFocusGateway(
    context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) : AudioFocusGateway {

    private val audioManager: AudioManager? =
        context.applicationContext.getSystemService(AudioManager::class.java)

    private var focusRequest: AudioFocusRequest? = null

    @Volatile
    private var currentListener: ((Int) -> Unit)? = null

    private val platformListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val cb = currentListener ?: return@OnAudioFocusChangeListener
        if (Looper.myLooper() == mainHandler.looper) {
            cb(focusChange)
        } else {
            mainHandler.post { currentListener?.invoke(focusChange) }
        }
    }

    override fun requestGain(listener: (Int) -> Unit): Boolean {
        val am = audioManager ?: return false
        currentListener = listener
        val granted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(platformListener, mainHandler)
                    .build()
                    .also { focusRequest = it }
                am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    platformListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        }.getOrDefault(false)
        if (!granted) {
            // 未拿到焦点也保留引用仅在需要时释放；不立即清 currentListener 以免竞态丢回调
        }
        return granted
    }

    override fun abandon() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(platformListener)
            }
        }
    }
}

/**
 * 安卓规范的媒体播放音频焦点与空闲资源释放控制器：
 *
 * 1. **仅在活跃起播时持有 `AUDIOFOCUS_GAIN`**：开启播放且未允许混音时申请焦点，拒绝则立刻暂停。
 * 2. **暂停 / 结束 / 停止立即归还音频焦点**：不在系统音频层残留长期未释放的 `GAIN`。
 * 3. **区分瞬时失焦与主动暂停**：来电/导航等 `AUDIOFOCUS_LOSS_TRANSIENT` 期间暂停并保留恢复标记，
 *    等系统发回 `AUDIOFOCUS_GAIN` 自动续播；若用户主动点暂停或发生永久失焦 `AUDIOFOCUS_LOSS`，
 *    立即取消自动续播并归还焦点。
 * 4. **连续暂停空闲超时后释放底层 `AudioTrack`**：避免已暂停播放器长期在 `AudioFlinger` 中挂着
 *    音轨记录；调用 `stop()` 转入 `STATE_IDLE` 时保留队列与当前进度，下次点播放一键无缝续播。
 */
internal class PlaybackAudioFocusManager(
    private val host: AudioFocusPlayerHost,
    private val gateway: AudioFocusGateway,
    private val scheduler: TransitionScheduler,
    initialAllowMixWithOthers: Boolean,
    private val idleReleaseDelayMs: Long = IDLE_RELEASE_DELAY_MS
) : Player.Listener {

    private var allowMixWithOthers: Boolean = initialAllowMixWithOthers
    private var usbExclusiveActive: Boolean = false
    private var hasFocus: Boolean = false
    private var resumeOnFocusGain: Boolean = false
    private var isDucked: Boolean = false
    private var internalPauseDepth: Int = 0
    private var released: Boolean = false
    private var idleReleaseRunnable: Runnable? = null

    private val focusChangeCallback: (Int) -> Unit = ::handleAudioFocusChange

    fun setAllowMixWithOthers(allow: Boolean) {
        if (allowMixWithOthers == allow) return
        allowMixWithOthers = allow
        if (usbExclusiveActive) return
        if (allow) {
            resumeOnFocusGain = false
            clearDuck()
            abandonFocusIfHeld()
        } else if (!released &&
            host.playWhenReady &&
            host.playbackState != Player.STATE_IDLE &&
            host.playbackState != Player.STATE_ENDED &&
            !host.isGapHolding
        ) {
            cancelIdleRelease()
            ensureFocusForPlayback()
        }
    }

    /**
     * USB 真全局独占（海贝模式）：
     * 开启后持续锁定 USB DAC 独占输出，忽略外部应用抢占音频焦点（AUDIOFOCUS_LOSS / TRANSIENT / CAN_DUCK），
     * 打开其他应用播放音视频既不暂停当前音乐也不压低音量，由底层 BIT_PERFECT 独占通道锁定 USB DAC。
     */
    fun setUsbExclusiveActive(active: Boolean) {
        if (usbExclusiveActive == active) return
        usbExclusiveActive = active
        if (active) {
            resumeOnFocusGain = false
            clearDuck()
            cancelIdleRelease()
            if (!released &&
                host.playWhenReady &&
                host.playbackState != Player.STATE_IDLE &&
                host.playbackState != Player.STATE_ENDED &&
                !host.isGapHolding
            ) {
                ensureFocusForPlayback()
            }
        } else {
            if (allowMixWithOthers) {
                resumeOnFocusGain = false
                clearDuck()
                abandonFocusIfHeld()
            } else if (!released &&
                host.playWhenReady &&
                host.playbackState != Player.STATE_IDLE &&
                host.playbackState != Player.STATE_ENDED &&
                !host.isGapHolding
            ) {
                ensureFocusForPlayback()
            }
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (released) return
        if (playWhenReady) {
            cancelIdleRelease()
            resumeOnFocusGain = false
            if ((usbExclusiveActive || !allowMixWithOthers) &&
                host.playbackState != Player.STATE_IDLE &&
                host.playbackState != Player.STATE_ENDED
            ) {
                ensureFocusForPlayback()
            }
            return
        }

        if (internalPauseDepth > 0) return
        if (host.isGapHolding) return

        // 用户主动暂停 / 拔耳机嘈杂暂停 / 蓝牙断开：立刻释放音频焦点，并启动空闲释放倒计时
        resumeOnFocusGain = false
        clearDuck()
        abandonFocusIfHeld()
        scheduleIdleRelease()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (released) return
        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            cancelIdleRelease()
            resumeOnFocusGain = false
            clearDuck()
            abandonFocusIfHeld()
            return
        }
        if (host.playWhenReady && (usbExclusiveActive || !allowMixWithOthers)) {
            cancelIdleRelease()
            ensureFocusForPlayback()
        } else if (!host.playWhenReady && !resumeOnFocusGain && !host.isGapHolding) {
            scheduleIdleRelease()
        }
    }

    /**
     * 当用户或外部明确触发暂停/停止（包括在 `LOSS_TRANSIENT` 挂起等待恢复期间）：
     * 取消自动续播意图、立刻释放焦点，并按需调度空闲管线释放。
     */
    fun onExplicitPauseOrStop() {
        if (released) return
        resumeOnFocusGain = false
        clearDuck()
        abandonFocusIfHeld()
        if (!host.playWhenReady &&
            !host.isGapHolding &&
            host.playbackState != Player.STATE_IDLE &&
            host.playbackState != Player.STATE_ENDED
        ) {
            scheduleIdleRelease()
        }
    }

    fun handleAudioFocusChange(focusChange: Int) {
        if (released || allowMixWithOthers) return
        // USB 真全局独占：外部应用（视频/短视频/浏览器等）抢占音频焦点时，
        // 绝不暂停、绝不压低音量，保持 BIT_PERFECT AudioTrack 持续占用 USB DAC。
        if (usbExclusiveActive) {
            clearDuck()
            if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                hasFocus = false
            } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                hasFocus = true
            }
            return
        }
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                clearDuck()
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    cancelIdleRelease()
                    if (!host.playWhenReady && host.mediaItemCount > 0) {
                        host.playPlayer()
                    }
                }
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
                resumeOnFocusGain = false
                clearDuck()
                gateway.abandon()
                if (host.playWhenReady) {
                    pauseFromFocusSystem()
                }
                scheduleIdleRelease()
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                clearDuck()
                cancelIdleRelease()
                if (host.playWhenReady || host.isGapHolding) {
                    resumeOnFocusGain = true
                    if (host.playWhenReady) {
                        pauseFromFocusSystem()
                    }
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                isDucked = true
                host.setDuckMultiplier(DUCK_VOLUME_MULTIPLIER)
            }
        }
    }

    fun release() {
        if (released) return
        released = true
        cancelIdleRelease()
        resumeOnFocusGain = false
        clearDuck()
        abandonFocusIfHeld()
    }

    private fun ensureFocusForPlayback() {
        if (hasFocus) return
        if (gateway.requestGain(focusChangeCallback)) {
            hasFocus = true
            clearDuck()
        } else if (usbExclusiveActive) {
            // USB 全局独占下即使系统暂时拒绝焦点也不暂停，保持独占音轨持续输出
            hasFocus = false
            clearDuck()
        } else {
            hasFocus = false
            pauseFromFocusSystem()
        }
    }

    private fun abandonFocusIfHeld() {
        if (!hasFocus) return
        hasFocus = false
        gateway.abandon()
    }

    private fun clearDuck() {
        if (!isDucked) return
        isDucked = false
        host.setDuckMultiplier(1f)
    }

    private fun pauseFromFocusSystem() {
        internalPauseDepth++
        try {
            host.pausePlayer()
        } finally {
            internalPauseDepth--
        }
    }

    private fun scheduleIdleRelease() {
        cancelIdleRelease()
        if (released ||
            idleReleaseDelayMs <= 0L ||
            host.playWhenReady ||
            host.isPlaying ||
            resumeOnFocusGain ||
            host.isGapHolding ||
            host.playbackState == Player.STATE_IDLE ||
            host.mediaItemCount == 0
        ) {
            return
        }
        val task = Runnable {
            idleReleaseRunnable = null
            if (released ||
                host.playWhenReady ||
                host.isPlaying ||
                resumeOnFocusGain ||
                host.isGapHolding ||
                host.playbackState == Player.STATE_IDLE ||
                host.mediaItemCount == 0
            ) {
                return@Runnable
            }
            abandonFocusIfHeld()
            clearDuck()
            host.stopPlayerForIdle()
        }
        idleReleaseRunnable = task
        scheduler.postDelayed(task, idleReleaseDelayMs)
    }

    private fun cancelIdleRelease() {
        idleReleaseRunnable?.let { scheduler.removeCallbacks(it) }
        idleReleaseRunnable = null
    }

    companion object {
        internal const val IDLE_RELEASE_DELAY_MS = 25_000L
        internal const val DUCK_VOLUME_MULTIPLIER = 0.2f
    }
}
