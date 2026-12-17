package com.sonance.player.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.sonance.player.data.Prefs
import kotlin.math.abs

internal interface TransitionConfig {
    val crossfadeEnabled: Boolean
    val crossfadeSec: Int
    val gaplessEnabled: Boolean
}

internal interface TransitionScheduler {
    fun uptimeMillis(): Long
    fun postDelayed(runnable: Runnable, delayMs: Long)
    fun removeCallbacks(runnable: Runnable)
}

private class PrefsTransitionConfig(private val prefs: Prefs) : TransitionConfig {
    override val crossfadeEnabled: Boolean get() = prefs.crossfadeEnabled
    override val crossfadeSec: Int get() = prefs.crossfadeSec
    override val gaplessEnabled: Boolean get() = prefs.gaplessEnabled
}

internal class MainHandlerScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper())
) : TransitionScheduler {
    override fun uptimeMillis(): Long = SystemClock.uptimeMillis()
    override fun postDelayed(runnable: Runnable, delayMs: Long) {
        handler.postDelayed(runnable, delayMs)
    }
    override fun removeCallbacks(runnable: Runnable) {
        handler.removeCallbacks(runnable)
    }
}

/**
 * 曲目衔接效果：无缝播放开关 + 淡入淡出，挂在播放服务的 ExoPlayer 上。
 *
 * ## 无缝播放
 * ExoPlayer 对带编码器延迟/填充信息的格式（MP3/AAC 等）本来就是样本级无缝的，
 * 所以「开启」= 保持原生行为，什么都不做；「关闭」= 在**自动续播**发生时
 * 先把下一首暂停 [GAP_MS] 毫秒再放行，人为制造一个可感知的曲间停顿。
 * 手动切歌不受影响（用户主动操作不该被插停顿）。
 *
 * ## 淡入淡出（单播放器实现）
 * 真交叉淡化需要两个播放器重叠出声；这里用「结尾渐弱 + 开头渐强」近似：
 * - 当前曲剩余时长 ≤ 设定时长时，把音量在剩余时间内线性降到 0；
 * - 换曲瞬间把音量置 0，再在设定时长内线性升回用户音量。
 * 听感上就是两首歌之间柔和的音量过渡，且与无缝播放互不冲突。
 *
 * ## 音量基准与手动切歌淡出（单一职责）
 * 音量基准 [userVolume] 只在用户显式设音量或检测到非本类写入的外部音量变动时更新；
 * 无论交叉淡化还是黑胶模式等手动切歌前的短淡出，均统一在本类内通过 [writeVolume] 驱动，
 * 避免跨组件瞬时降音把 [userVolume] 永久污染成 0。
 */
internal class TransitionEffects internal constructor(
    private val player: Player,
    private val config: TransitionConfig,
    private val scheduler: TransitionScheduler
) : Player.Listener {

    constructor(player: Player, context: Context) : this(
        player = player,
        config = PrefsTransitionConfig(Prefs(context.applicationContext)),
        scheduler = MainHandlerScheduler()
    )

    private var userVolume = 1f
    private var focusDuckMultiplier = 1f
    private var lastLogicalVolume = 1f

    /**
     * 最近一次由本效果写入的实际播放器音量。淡化进行中或空闲期若发现播放器音量与它不同，
     * 说明外部（如音量条/MediaController）改过音量 —— 按当前闪避倍率折算回逻辑基准并采纳。
     */
    private var lastWrittenVolume = Float.NaN

    /** 正在同步执行 `player.volume = v` 的重入深度（ExoPlayer 会同步回吐 `onVolumeChanged`）。 */
    private var writingVolumeDepth = 0

    /** 已发出但尚未消费的自身 `onVolumeChanged` 回声队列（含 `ListenerSet` 延迟 FIFO 排空）。 */
    private val pendingSelfVolumeEvents = ArrayDeque<Float>()

    private var fading = false
    private var fadeOut = false
    private var fadeStart = 0L
    private var fadeDur = 1L
    private var fadeFrom = 0f
    private var fadeTo = 0f

    /** 淡出已到 0、正等着换曲：期间不再采样音量，也不再起新的淡出 */
    private var awaitingTransition = false

    // 手动切歌前短淡出（如黑胶模式 150ms 淡出后再 seek+play）
    private var switchFading = false
    private var switchFadeStart = 0L
    private var switchFadeDur = 1L
    private var switchFadeFrom = 0f
    private var switchCommit: (() -> Unit)? = null
    private var committingSwitchSeek = false

    private var gapPending = false
    private var pausingForGap = false
    private var expectingGapPause = false
    private var gapRunnable: Runnable? = null

    private val tick = object : Runnable {
        override fun run() {
            step()
            scheduleNextTick()
        }
    }

    private val switchTick = object : Runnable {
        override fun run() {
            stepSwitchFade()
        }
    }

    fun start() {
        pendingSelfVolumeEvents.clear()
        focusDuckMultiplier = 1f
        userVolume = player.volume.coerceIn(0f, 1f)
        lastLogicalVolume = userVolume
        lastWrittenVolume = userVolume
        scheduleNextTick()
    }

    /** 根据当前是否需要淡化以及距曲尾淡出的剩余时间安排下一次唤醒；无需淡化时保持 0 定时器。 */
    private fun scheduleNextTick() {
        scheduler.removeCallbacks(tick)
        if (switchFading) return
        if (fading) {
            if (player.isPlaying) {
                scheduler.postDelayed(tick, TICK_MS)
            }
            return
        }
        if (!player.isPlaying || awaitingTransition || !config.crossfadeEnabled) return
        val dur = player.duration
        val fadeMs = config.crossfadeSec * 1000L
        if (dur <= 0L || fadeMs <= 0L || player.repeatMode == Player.REPEAT_MODE_ONE || !player.hasNextMediaItem()) return
        val remaining = dur - player.currentPosition
        val delayMs = if (remaining <= fadeMs + 200L) {
            TICK_MS
        } else {
            ((remaining - fadeMs - 150L) / 3L).coerceIn(TICK_MS, IDLE_MONITOR_MAX_MS)
        }
        scheduler.postDelayed(tick, delayMs)
    }

    internal fun onConfigChanged() {
        if (!config.crossfadeEnabled && (fading || awaitingTransition)) {
            fading = false
            awaitingTransition = false
            writeVolume(userVolume)
        }
        scheduleNextTick()
    }

    fun release() {
        scheduler.removeCallbacks(tick)
        scheduler.removeCallbacks(switchTick)
        cancelGap()
        val hadActiveState = fading || awaitingTransition || switchFading || focusDuckMultiplier != 1f
        fading = false
        awaitingTransition = false
        switchFading = false
        switchCommit = null
        focusDuckMultiplier = 1f
        pendingSelfVolumeEvents.clear()
        if (hadActiveState) {
            writeVolume(userVolume)
        }
    }

    /** 由音频焦点控制器下发临时压低音量（duck），保留 [userVolume] 与淡化逻辑基准不变。 */
    internal fun setFocusDuckMultiplier(multiplier: Float) {
        val clamped = multiplier.coerceIn(0f, 1f)
        if (abs(clamped - focusDuckMultiplier) <= 1e-5f) return
        focusDuckMultiplier = clamped
        if (!switchFading) {
            writeVolume(lastLogicalVolume)
        }
    }

    /** 由播控层在用户明确调音量时同步写入基准，避免与异步 binder 调音或淡出冲突。 */
    fun setUserVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        userVolume = v
        if (switchFading) {
            cancelSwitchFade(restoreVolume = true)
            return
        }
        if (fading) {
            fading = false
            writeVolume(v)
            scheduleNextTick()
        } else if (!awaitingTransition) {
            writeVolume(v)
        }
    }

    /**
     * 先把当前曲目音量在 [durMs] 内渐降到 0，完成后恢复 [userVolume] 再执行 [onCommitSwitch]。
     * 整个淡出期间锁住 [userVolume]，杜绝 50ms 轮询把 0 误采样为用户音量。
     */
    fun beginSwitchFade(durMs: Long, onCommitSwitch: () -> Unit) {
        scheduler.removeCallbacks(switchTick)
        scheduler.removeCallbacks(tick)
        cancelGap()
        // 非淡化期间若有外部改动（例如未走 setUserVolume 的 MediaController 调音），先吸收
        if (!switchFading && !fading && !awaitingTransition &&
            !lastWrittenVolume.isNaN() && abs(player.volume - lastWrittenVolume) > 1e-5f
        ) {
            userVolume = toLogicalVolume(player.volume)
            lastLogicalVolume = userVolume
            lastWrittenVolume = (userVolume * focusDuckMultiplier).coerceIn(0f, 1f)
        }
        fading = false
        awaitingTransition = false
        switchFading = false
        switchCommit = null

        val clampedDur = durMs.coerceAtLeast(0L)
        if (clampedDur == 0L) {
            writeVolume(userVolume)
            commitSwitch(onCommitSwitch)
            scheduleNextTick()
            return
        }

        switchFadeFrom = lastLogicalVolume
        switchFadeDur = clampedDur
        switchFadeStart = scheduler.uptimeMillis()
        switchCommit = onCommitSwitch
        switchFading = true
        lastWrittenVolume = (switchFadeFrom * focusDuckMultiplier).coerceIn(0f, 1f)
        scheduler.postDelayed(switchTick, SWITCH_TICK_MS)
    }

    fun cancelSwitchFade(restoreVolume: Boolean = true) {
        if (!switchFading) return
        scheduler.removeCallbacks(switchTick)
        switchFading = false
        switchCommit = null
        if (restoreVolume) {
            writeVolume(userVolume)
        }
        scheduleNextTick()
    }

    private fun toLogicalVolume(effective: Float): Float {
        val clamped = effective.coerceIn(0f, 1f)
        return if (focusDuckMultiplier > 1e-4f) {
            (clamped / focusDuckMultiplier).coerceIn(0f, 1f)
        } else {
            lastLogicalVolume
        }
    }

    private fun writeVolume(logicalV: Float) {
        val logical = logicalV.coerceIn(0f, 1f)
        lastLogicalVolume = logical
        val clamped = (logical * focusDuckMultiplier).coerceIn(0f, 1f)
        // 先更新 lastWrittenVolume 并登记回声：ExoPlayerImpl.setVolume 会同步回调 onVolumeChanged，
        // 若先写 player.volume 再改 lastWrittenVolume，淡入首帧的微小音量会被误采纳为 userVolume。
        lastWrittenVolume = clamped
        val current = player.volume
        if (abs(current - clamped) <= 1e-6f && current == clamped) return
        if (pendingSelfVolumeEvents.size >= 16) {
            pendingSelfVolumeEvents.removeFirst()
        }
        pendingSelfVolumeEvents.addLast(clamped)
        writingVolumeDepth++
        try {
            player.volume = clamped
        } finally {
            writingVolumeDepth--
        }
    }

    private fun retargetCrossfade(currentVolume: Float) {
        val now = scheduler.uptimeMillis()
        fadeDur = (fadeStart + fadeDur - now).coerceAtLeast(1L)
        fadeStart = now
        fadeFrom = currentVolume
        fadeTo = if (fadeOut) 0f else userVolume
    }

    private fun stepSwitchFade() {
        if (!switchFading) return
        val elapsed = scheduler.uptimeMillis() - switchFadeStart
        val t = (elapsed.toFloat() / switchFadeDur).coerceIn(0f, 1f)
        if (t >= 1f) {
            val commit = switchCommit
            switchCommit = null
            switchFading = false
            // 淡入淡出开启时保持音量在 0 直接切轨，避免在切歌前瞬间回拉到 userVolume 导致旧歌尾音爆一下；
            // 若切轨后未进入淡入（如关闭了淡入淡出、或目标与当前同曲），再立即归还 userVolume。
            if (config.crossfadeEnabled && player.playWhenReady) {
                writeVolume(0f)
                commitSwitch(commit)
                if (!fading && !switchFading) {
                    writeVolume(userVolume)
                }
            } else {
                writeVolume(userVolume)
                commitSwitch(commit)
            }
            scheduleNextTick()
            return
        }
        writeVolume(switchFadeFrom * (1f - t))
        scheduler.postDelayed(switchTick, SWITCH_TICK_MS)
    }

    private fun commitSwitch(commit: (() -> Unit)?) {
        if (commit == null) return
        committingSwitchSeek = true
        try {
            commit()
        } finally {
            committingSwitchSeek = false
        }
    }

    private fun step() {
        if (switchFading) return
        if (fading) {
            if (lastWrittenVolume.isNaN() || abs(player.volume - lastWrittenVolume) > 1e-5f) {
                // 淡化进行中用户拖了音量条：按闪避倍率折算回逻辑基准，剩余时长按新目标重新定向
                val extLogical = toLogicalVolume(player.volume)
                userVolume = extLogical
                retargetCrossfade(extLogical)
                lastLogicalVolume = extLogical
                lastWrittenVolume = player.volume.coerceIn(0f, 1f)
            }
            if (!player.isPlaying) return
            val t = ((scheduler.uptimeMillis() - fadeStart).toFloat() / fadeDur).coerceIn(0f, 1f)
            writeVolume(fadeFrom + (fadeTo - fadeFrom) * t)
            if (t >= 1f) {
                fading = false
                if (fadeOut) awaitingTransition = true
            }
            return
        }
        if (!player.isPlaying || awaitingTransition) return
        // 只在播放器音量与上次本类写入值不一致时才采纳，避免无意义的跨状态重写
        if (lastWrittenVolume.isNaN() || abs(player.volume - lastWrittenVolume) > 1e-5f) {
            userVolume = toLogicalVolume(player.volume)
            lastLogicalVolume = userVolume
            lastWrittenVolume = player.volume.coerceIn(0f, 1f)
        }
        if (!config.crossfadeEnabled) return
        val dur = player.duration
        if (dur <= 0L) return
        val fadeMs = config.crossfadeSec * 1000L
        val remaining = dur - player.currentPosition
        // 比淡化时长还短的歌不做结尾淡出（否则整首都在渐弱）；单曲循环或末首无下一曲也不淡出
        if (player.repeatMode != Player.REPEAT_MODE_ONE &&
            remaining in 1..fadeMs &&
            player.currentPosition >= fadeMs &&
            player.hasNextMediaItem()
        ) {
            beginFade(lastLogicalVolume, 0f, remaining, out = true)
        }
    }

    private fun beginFade(from: Float, to: Float, durMs: Long, out: Boolean) {
        fadeFrom = from
        fadeTo = to
        fadeDur = durMs.coerceAtLeast(1L)
        fadeStart = scheduler.uptimeMillis()
        fadeOut = out
        fading = true
        lastLogicalVolume = from
        lastWrittenVolume = (from * focusDuckMultiplier).coerceIn(0f, 1f)
        scheduleNextTick()
    }

    override fun onVolumeChanged(volume: Float) {
        val matchedIdx = pendingSelfVolumeEvents.indexOfFirst { abs(it - volume) <= 1e-6f }
        if (matchedIdx >= 0) {
            repeat(matchedIdx + 1) { pendingSelfVolumeEvents.removeFirst() }
            return
        }
        if (writingVolumeDepth > 0) return
        if (switchFading || awaitingTransition) return
        val rawV = volume.coerceIn(0f, 1f)
        if (lastWrittenVolume.isNaN() || abs(rawV - lastWrittenVolume) > 1e-5f) {
            val logical = toLogicalVolume(rawV)
            userVolume = logical
            if (fading) {
                retargetCrossfade(logical)
            }
            lastLogicalVolume = logical
            lastWrittenVolume = rawV
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (switchFading && !committingSwitchSeek) {
            // 若旧曲刚好在 150ms 手动切歌淡出窗口内自然播完自动换曲：保留本次手动切歌目标，
            // 不让过渡曲目的交叉淡化/停顿打断正在进行的淡出。
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                cancelGap()
                return
            }
            cancelSwitchFade(restoreVolume = true)
        }
        val wasAwaiting = awaitingTransition
        awaitingTransition = false
        // 同曲单曲循环重头再来时不做交叉淡入，避免循环瞬间音量骤降
        val willCrossfadeIn = reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
            config.crossfadeEnabled &&
            player.playWhenReady
        if (fading || wasAwaiting) {
            fading = false
            if (!willCrossfadeIn) {
                writeVolume(userVolume)
            }
        } else if (!willCrossfadeIn && !switchFading) {
            ensureActiveVolume()
        }
        cancelGap()
        // 关闭无缝：只在自动续播且新曲已就绪时插停顿；若仍在 BUFFERING，缓冲本身已形成停顿，
        // 绝不再额外 pause() 以免把播放卡在暂停态。
        if (!config.gaplessEnabled &&
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
            player.playWhenReady &&
            player.playbackState == Player.STATE_READY
        ) {
            gapPending = true
            expectingGapPause = true
            pausingForGap = true
            try {
                player.pause()
            } finally {
                pausingForGap = false
            }
            // 若内部 pause 未发出状态变化（极少见），避免悬挂标记误吞后续真实暂停
            if (!player.playWhenReady.not()) {
                expectingGapPause = false
            }
            val r = Runnable {
                gapPending = false
                expectingGapPause = false
                gapRunnable = null
                if (!player.playWhenReady &&
                    player.playbackState != Player.STATE_ENDED &&
                    player.mediaItemCount > 0
                ) {
                    if (player.playbackState == Player.STATE_IDLE) {
                        player.prepare()
                    }
                    player.play()
                }
            }
            gapRunnable = r
            scheduler.postDelayed(r, GAP_MS)
        }
        if (willCrossfadeIn) {
            writeVolume(0f)
            beginFade(0f, userVolume, config.crossfadeSec * 1000L, out = false)
        }
        scheduleNextTick()
    }

    internal fun isSwitchFadingNow(): Boolean = switchFading

    /** 手动切歌（上/下一曲、点歌、滑切）在「淡入淡出」开启时的旧曲淡出时长；关闭时返回 0。 */
    internal fun manualSwitchFadeMs(): Long {
        if (!config.crossfadeEnabled) return 0L
        return if (switchFading) {
            // 连续快切时缩短残留淡出，保持手势/连点响应利落
            120L
        } else {
            (config.crossfadeSec * 160L).coerceIn(320L, 650L)
        }
    }

    internal fun isGapHoldingNow(): Boolean = gapPending

    internal fun cancelGapIfPending() {
        cancelGap()
    }

    internal fun ensureActiveVolume() {
        if (!fading && !switchFading && !awaitingTransition &&
            userVolume > 0f && (player.volume <= 0.001f || lastLogicalVolume <= 0.001f)
        ) {
            writeVolume(userVolume)
        }
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        if (repeatMode == Player.REPEAT_MODE_ONE && ((fading && fadeOut) || awaitingTransition)) {
            fading = false
            awaitingTransition = false
            writeVolume(userVolume)
        }
        scheduleNextTick()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        scheduleNextTick()
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        scheduleNextTick()
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        scheduleNextTick()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady && switchFading) {
            // 淡出期间被暂停（如耳机按键/通知栏）：放弃延迟切歌并恢复用户音量
            cancelSwitchFade(restoreVolume = true)
        }
        if (!playWhenReady && ((fading && fadeOut) || awaitingTransition)) {
            // 蓝牙断连/暂停打断曲尾淡出时，防止定时步进把音量彻底写到 0 或残留在 0
            fading = false
            awaitingTransition = false
            writeVolume(userVolume)
        }
        if (playWhenReady) {
            ensureActiveVolume()
        }
        // 插停顿引起的 pause 在真实 ExoPlayer ListenerSet 中常延迟于 pause() 返回之后派发：
        // 消费一次预期回声（pausingForGap || expectingGapPause），绝不误 cancelGap() 导致下一曲永久卡死暂停；
        // 其余任何 play/pause 变更按真实外部/用户操作收尾。
        if (!playWhenReady) {
            if (pausingForGap || expectingGapPause) {
                expectingGapPause = false
            } else {
                cancelGap()
            }
        } else if (!pausingForGap) {
            cancelGap()
        }
        scheduleNextTick()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK) {
            scheduleNextTick()
            return
        }
        if (switchFading && !committingSwitchSeek) {
            cancelSwitchFade(restoreVolume = true)
        }
        cancelGap()
        val wasAwaiting = awaitingTransition
        awaitingTransition = false
        if (fading || wasAwaiting) {
            fading = false
            writeVolume(userVolume)
        } else if (!switchFading) {
            ensureActiveVolume()
        }
        scheduleNextTick()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_IDLE && switchFading && player.playerError == null) {
            // 外部显式 stop() / 清空队列，而非旧曲自身播放报错：取消延迟切歌并恢复音量
            cancelSwitchFade(restoreVolume = true)
        }
        if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) {
            cancelGap()
            if (fading || awaitingTransition) {
                fading = false
                awaitingTransition = false
                writeVolume(userVolume)
            }
        }
        scheduleNextTick()
    }

    private fun cancelGap() {
        gapRunnable?.let { scheduler.removeCallbacks(it) }
        gapRunnable = null
        gapPending = false
        expectingGapPause = false
    }

    companion object {
        internal const val TICK_MS = 50L
        internal const val SWITCH_TICK_MS = 15L
        internal const val IDLE_MONITOR_MAX_MS = 2_000L

        /** 关闭无缝时的曲间停顿 */
        internal const val GAP_MS = 500L
    }
}