package com.sonance.player.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.sonance.player.data.AutoMixMode
import com.sonance.player.data.ManualSwitchFadeMode
import com.sonance.player.data.Prefs
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

internal interface TransitionConfig {
    val crossfadeEnabled: Boolean
    val crossfadeSec: Int
    val gaplessEnabled: Boolean

    val autoMixMode: AutoMixMode
        get() = if (crossfadeEnabled) AutoMixMode.FIXED else AutoMixMode.OFF

    val manualSwitchFadeMode: ManualSwitchFadeMode
        get() = if (crossfadeEnabled) ManualSwitchFadeMode.SMOOTH else ManualSwitchFadeMode.OFF

    val manualSwitchFadeMs: Int
        get() = (crossfadeSec * 160).coerceIn(320, 650)

    val playPauseFadeEnabled: Boolean get() = false
    val playFadeInMs: Int get() = 260
    val pauseFadeOutMs: Int get() = 240

    val seekFadeEnabled: Boolean get() = false
    val seekFadeMs: Int get() = 120
}

internal interface TransitionScheduler {
    fun uptimeMillis(): Long
    fun postDelayed(runnable: Runnable, delayMs: Long)
    fun removeCallbacks(runnable: Runnable)
}

internal data class BeatAnalysis(
    /** 估算出的单拍周期（ms，300..1000 对应 60..200 BPM）；0 表示当前信号无法稳定对拍 */
    val periodMs: Long = 0L,
    /** 当前采样帧是否处于节拍起音峰值附近 */
    val isOnsetPeak: Boolean = false
)

internal interface LiveAudioTelemetry {
    /** 实时输出音量 RMS（0..1）；音频管线无有效 PCM 时返回 -1f */
    fun sampleRms(): Float

    /** 记录能量包络并尝试估算节拍周期与起音切点 */
    fun analyzeBeat(rms: Float, nowMs: Long): BeatAnalysis

    fun reset()
}

/**
 * 基于 [PcmBus] 的零分配实时响度与轻量化节拍分析器（供「自动交叉淡入淡出」与「智能混音」使用）。
 */
internal class PcmBusAudioTelemetry : LiveAudioTelemetry {
    private val pcmScratch = FloatArray(512)
    private val fluxRing = FloatArray(64)
    private val timeRing = LongArray(64)
    private var ringCount = 0
    private var ringCursor = 0
    private var prevRms = 0f
    private var emaFlux = 0f

    override fun sampleRms(): Float {
        if (!PcmBus.ready) return -1f
        val n = PcmBus.ring.readLatest(pcmScratch, pcmScratch.size)
        if (n <= 0) return -1f
        var sumSq = 0.0
        for (i in 0 until n) {
            val v = pcmScratch[i].toDouble()
            sumSq += v * v
        }
        return sqrt(sumSq / n).toFloat().coerceIn(0f, 1f)
    }

    override fun analyzeBeat(rms: Float, nowMs: Long): BeatAnalysis {
        if (rms < 0f) return BeatAnalysis()
        val flux = (rms - prevRms).coerceAtLeast(0f)
        prevRms = rms
        emaFlux = if (ringCount == 0) flux else emaFlux * 0.86f + flux * 0.14f
        val isPeak = flux > (emaFlux * 1.45f).coerceAtLeast(0.018f)

        fluxRing[ringCursor] = flux
        timeRing[ringCursor] = nowMs
        ringCursor = (ringCursor + 1) % fluxRing.size
        if (ringCount < fluxRing.size) ringCount++

        if (ringCount < 24) return BeatAnalysis(periodMs = 0L, isOnsetPeak = isPeak)

        // 按实际采样步长（约 50ms）计算自相关，在 300ms..1000ms（60..200 BPM）区间寻找最稳定周期
        val newestIdx = (ringCursor - 1 + fluxRing.size) % fluxRing.size
        val oldestIdx = (ringCursor - ringCount + fluxRing.size) % fluxRing.size
        val spanMs = (timeRing[newestIdx] - timeRing[oldestIdx]).coerceAtLeast(1L)
        val stepMs = (spanMs.toFloat() / (ringCount - 1).coerceAtLeast(1)).coerceIn(25f, 120f)
        val minLag = (300f / stepMs).toInt().coerceAtLeast(3)
        val maxLag = (1000f / stepMs).toInt().coerceAtMost(ringCount / 2)
        if (maxLag <= minLag) return BeatAnalysis(periodMs = 0L, isOnsetPeak = isPeak)

        var zeroLagEnergy = 0f
        for (k in 0 until ringCount) {
            val idx = (oldestIdx + k) % fluxRing.size
            val v = fluxRing[idx]
            zeroLagEnergy += v * v
        }
        if (zeroLagEnergy < 1e-4f) return BeatAnalysis(periodMs = 0L, isOnsetPeak = isPeak)

        var bestLag = -1
        var bestScore = 0f
        for (lag in minLag..maxLag) {
            var corr = 0f
            val limit = ringCount - lag
            for (k in 0 until limit) {
                val a = fluxRing[(oldestIdx + k) % fluxRing.size]
                val b = fluxRing[(oldestIdx + k + lag) % fluxRing.size]
                corr += a * b
            }
            val norm = corr / zeroLagEnergy
            if (norm > bestScore) {
                bestScore = norm
                bestLag = lag
            }
        }
        // 置信度阈值：不够稳定时判定为「无法对拍」，交由上层按合适切点柔和交接
        val periodMs = if (bestLag > 0 && bestScore >= 0.32f) {
            (bestLag * stepMs).toLong().coerceIn(300L, 1000L)
        } else {
            0L
        }
        return BeatAnalysis(periodMs = periodMs, isOnsetPeak = isPeak)
    }

    override fun reset() {
        ringCount = 0
        ringCursor = 0
        prevRms = 0f
        emaFlux = 0f
    }
}

private class PrefsTransitionConfig(private val prefs: Prefs) : TransitionConfig {
    override val crossfadeEnabled: Boolean get() = prefs.crossfadeEnabled
    override val crossfadeSec: Int get() = prefs.crossfadeSec
    override val gaplessEnabled: Boolean get() = prefs.gaplessEnabled
    override val autoMixMode: AutoMixMode get() = prefs.autoMixMode
    override val manualSwitchFadeMode: ManualSwitchFadeMode get() = prefs.manualSwitchFadeMode
    override val manualSwitchFadeMs: Int get() = prefs.manualSwitchFadeMs
    override val playPauseFadeEnabled: Boolean get() = prefs.playPauseFadeEnabled
    override val playFadeInMs: Int get() = prefs.playFadeInMs
    override val pauseFadeOutMs: Int get() = prefs.pauseFadeOutMs
    override val seekFadeEnabled: Boolean get() = prefs.seekFadeEnabled
    override val seekFadeMs: Int get() = prefs.seekFadeMs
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
 * 曲目衔接与专业淡入淡出引擎：
 * 1. **自动混音（自然切歌）**：关闭 / 自动交叉淡入淡出（歌词尾句 + 实时响度）/ 固定时长（0~12秒）/ 智能混音（节拍对拍与切点兜底）；
 * 2. **手动改变音轨**：关闭 / 平滑淡出切换 / 快速淡出切换；
 * 3. **播放、暂停与停止**：起播平滑淡入、暂停/停止平滑淡出后再停机（紧急失焦/拔耳机仍瞬时暂停）；
 * 4. **调整进度淡入淡出**：拖动进度条时极短瞬时归零切点，消除旧缓冲爆音与电流声；
 * 5. **无缝播放**：关闭无缝时在自动续播插入短暂停顿。
 */
internal class TransitionEffects internal constructor(
    private val player: Player,
    private val config: TransitionConfig,
    private val scheduler: TransitionScheduler,
    private val telemetry: LiveAudioTelemetry = PcmBusAudioTelemetry()
) : Player.Listener {

    constructor(player: Player, context: Context) : this(
        player = player,
        config = PrefsTransitionConfig(Prefs(context.applicationContext)),
        scheduler = MainHandlerScheduler(),
        telemetry = PcmBusAudioTelemetry()
    )

    private var userVolume = 1f
    private var focusDuckMultiplier = 1f
    private var lastLogicalVolume = 1f
    private var lastWrittenVolume = Float.NaN
    private var writingVolumeDepth = 0
    private val pendingSelfVolumeEvents = ArrayDeque<Float>()

    // 自动混音 / 淡入淡出状态
    private var fading = false
    private var fadeOut = false
    private var fadeStart = 0L
    private var fadeDur = 1L
    private var fadeFrom = 0f
    private var fadeTo = 0f
    private var autoAdvanceOnFadeComplete = false
    private var nextPlannedFadeInMs = 0L

    /** 淡出已到 0、正等着换曲：期间不再采样音量，也不再起新的淡出 */
    private var awaitingTransition = false

    // 手动切歌前短淡出 / 暂停淡出 / 拖动进度防爆音淡出（共用原子 commit 机制，绝不污染 userVolume）
    private enum class CommitFadeKind { NONE, MANUAL_SWITCH, PAUSE_TRANSPORT, SEEK_ANTIPOP }
    private var switchFading = false
    private var commitFadeKind = CommitFadeKind.NONE
    private var switchFadeStart = 0L
    private var switchFadeDur = 1L
    private var switchFadeFrom = 0f
    private var switchCommit: (() -> Unit)? = null
    private var committingSwitchSeek = false
    private var committingTransportPause = false

    // 自动混音实时分析上下文
    private var activeLyricMediaId: String? = null
    private var activeLyricLastLineMs: Long = 0L
    private var quietStreakStartMs: Long = 0L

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
        telemetry.reset()
        quietStreakStartMs = 0L
        scheduleNextTick()
    }

    /** 由服务端歌词加载器回传当前曲目最后一句歌词的时间戳（ms），供「自动交叉淡入淡出 / 智能混音」判断人声结束点。 */
    internal fun updateActiveTrackLyricTail(mediaId: String?, lastLyricMs: Long) {
        if (mediaId.isNullOrBlank()) return
        activeLyricMediaId = mediaId
        activeLyricLastLineMs = lastLyricMs.coerceAtLeast(0L)
    }

    private fun isAutoMixActive(): Boolean = when (config.autoMixMode) {
        AutoMixMode.OFF -> false
        AutoMixMode.FIXED -> config.crossfadeSec > 0
        AutoMixMode.AUTO_CROSSFADE, AutoMixMode.SMART_MIX -> true
    }

    private fun isManualFadeActive(): Boolean =
        config.manualSwitchFadeMode != ManualSwitchFadeMode.OFF

    private fun autoMixMonitorWindowMs(): Long = when (config.autoMixMode) {
        AutoMixMode.OFF -> 0L
        AutoMixMode.FIXED -> config.crossfadeSec * 1000L
        AutoMixMode.AUTO_CROSSFADE -> AUTO_MIX_WINDOW_MS
        AutoMixMode.SMART_MIX -> SMART_MIX_WINDOW_MS
    }

    /** 根据当前是否需要淡化以及距曲尾监测窗口的剩余时间安排下一次唤醒；无需淡化时保持 0 定时器。 */
    private fun scheduleNextTick() {
        scheduler.removeCallbacks(tick)
        if (switchFading) return
        if (fading) {
            if (player.isPlaying) {
                scheduler.postDelayed(tick, TICK_MS)
            }
            return
        }
        if (!player.isPlaying || awaitingTransition || !isAutoMixActive()) return
        val dur = player.duration
        val windowMs = autoMixMonitorWindowMs()
        if (dur <= 0L || windowMs <= 0L || player.repeatMode == Player.REPEAT_MODE_ONE || !player.hasNextMediaItem()) return
        val remaining = dur - player.currentPosition
        val delayMs = if (remaining <= windowMs + 200L) {
            TICK_MS
        } else {
            ((remaining - windowMs - 150L) / 3L).coerceIn(TICK_MS, IDLE_MONITOR_MAX_MS)
        }
        scheduler.postDelayed(tick, delayMs)
    }

    internal fun onConfigChanged() {
        if (!isAutoMixActive() && (fading || awaitingTransition)) {
            fading = false
            awaitingTransition = false
            autoAdvanceOnFadeComplete = false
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
        autoAdvanceOnFadeComplete = false
        nextPlannedFadeInMs = 0L
        switchFading = false
        commitFadeKind = CommitFadeKind.NONE
        switchCommit = null
        focusDuckMultiplier = 1f
        pendingSelfVolumeEvents.clear()
        telemetry.reset()
        quietStreakStartMs = 0L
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
            autoAdvanceOnFadeComplete = false
            writeVolume(v)
            scheduleNextTick()
        } else if (!awaitingTransition) {
            writeVolume(v)
        }
    }

    /**
     * 用户触发播放/恢复：开启「播放、暂停与停止」淡入淡出时，从 0 平滑爬升至 [userVolume]。
     */
    fun playWithFade(onPlay: () -> Unit) {
        if (switchFading && commitFadeKind == CommitFadeKind.PAUSE_TRANSPORT) {
            // 正在暂停淡出半途用户又点回播放：直接取消暂停淡出并从当前音量丝滑升回 userVolume
            val resumeFrom = lastLogicalVolume
            scheduler.removeCallbacks(switchTick)
            switchFading = false
            commitFadeKind = CommitFadeKind.NONE
            switchCommit = null
            onPlay()
            if (config.playPauseFadeEnabled && config.playFadeInMs > 0) {
                beginFade(resumeFrom, userVolume, config.playFadeInMs.toLong(), out = false)
            } else {
                writeVolume(userVolume)
            }
            scheduleNextTick()
            return
        }
        cancelSwitchFade(restoreVolume = true)
        cancelGap()
        if (!config.playPauseFadeEnabled || config.playFadeInMs <= 0) {
            ensureActiveVolume()
            onPlay()
            return
        }
        val wasPlaying = player.isPlaying
        if (wasPlaying) {
            onPlay()
            return
        }
        absorbExternalVolumeIfIdle()
        fading = false
        awaitingTransition = false
        autoAdvanceOnFadeComplete = false
        writeVolume(0f)
        // 必须先进入淡入态再触发 onPlay()：避免 ExoPlayer 同步回吐 onPlayWhenReadyChanged(true)
        // 时误判为「非淡化期意外静音」并把音量瞬间拉回 userVolume。
        beginFade(0f, userVolume, config.playFadeInMs.toLong(), out = false)
        onPlay()
        scheduleNextTick()
    }

    /**
     * 用户触发暂停/停止：开启「播放、暂停与停止」淡入淡出时，先平滑淡出至 0 再提交暂停并归还 [userVolume]。
     */
    fun pauseWithFade(onPause: () -> Unit) {
        cancelGap()
        if (!config.playPauseFadeEnabled || config.pauseFadeOutMs <= 0 || !player.isPlaying) {
            cancelSwitchFade(restoreVolume = true)
            onPause()
            return
        }
        beginCommitFade(
            kind = CommitFadeKind.PAUSE_TRANSPORT,
            durMs = config.pauseFadeOutMs.toLong(),
            onCommit = onPause
        )
    }

    /**
     * 用户拖动进度条：开启「调整进度淡入淡出」时，先极短归零消除旧缓冲爆音/电流声，提交 seek 后再平滑回升。
     */
    fun seekWithFade(onSeek: () -> Unit) {
        if (!config.seekFadeEnabled || config.seekFadeMs <= 0 || !player.isPlaying) {
            onSeek()
            return
        }
        val halfMs = (config.seekFadeMs / 2L).coerceIn(30L, 150L)
        beginCommitFade(
            kind = CommitFadeKind.SEEK_ANTIPOP,
            durMs = halfMs,
            onCommit = onSeek
        )
    }

    /**
     * 先把当前曲目音量在 [durMs] 内渐降到 0，完成后执行 [onCommitSwitch]。
     * 整个淡出期间锁住 [userVolume]，杜绝 50ms 轮询把 0 误采样为用户音量。
     */
    fun beginSwitchFade(durMs: Long, onCommitSwitch: () -> Unit) {
        beginCommitFade(
            kind = CommitFadeKind.MANUAL_SWITCH,
            durMs = durMs,
            onCommit = onCommitSwitch
        )
    }

    private fun absorbExternalVolumeIfIdle() {
        if (!switchFading && !fading && !awaitingTransition &&
            !lastWrittenVolume.isNaN() && abs(player.volume - lastWrittenVolume) > 1e-5f
        ) {
            userVolume = toLogicalVolume(player.volume)
            lastLogicalVolume = userVolume
            lastWrittenVolume = (userVolume * focusDuckMultiplier).coerceIn(0f, 1f)
        }
    }

    private fun beginCommitFade(kind: CommitFadeKind, durMs: Long, onCommit: () -> Unit) {
        scheduler.removeCallbacks(switchTick)
        scheduler.removeCallbacks(tick)
        cancelGap()
        absorbExternalVolumeIfIdle()
        fading = false
        awaitingTransition = false
        autoAdvanceOnFadeComplete = false
        switchFading = false
        commitFadeKind = CommitFadeKind.NONE
        switchCommit = null

        val clampedDur = durMs.coerceAtLeast(0L)
        if (clampedDur == 0L) {
            writeVolume(userVolume)
            commitSwitch(onCommit)
            scheduleNextTick()
            return
        }

        switchFadeFrom = lastLogicalVolume
        switchFadeDur = clampedDur
        switchFadeStart = scheduler.uptimeMillis()
        switchCommit = onCommit
        commitFadeKind = kind
        switchFading = true
        lastWrittenVolume = (switchFadeFrom * focusDuckMultiplier).coerceIn(0f, 1f)
        scheduler.postDelayed(switchTick, SWITCH_TICK_MS)
    }

    fun cancelSwitchFade(restoreVolume: Boolean = true) {
        if (!switchFading) return
        scheduler.removeCallbacks(switchTick)
        switchFading = false
        commitFadeKind = CommitFadeKind.NONE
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

    /** 柔和 S 混合曲线：起止斜率平缓无突兀台阶，同时保持前段响应清晰自然。 */
    private fun shapedProgress(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        val cosine = ((1.0 - cos(x * PI)) * 0.5).toFloat()
        return x * 0.65f + cosine * 0.35f
    }

    private fun stepSwitchFade() {
        if (!switchFading) return
        val elapsed = scheduler.uptimeMillis() - switchFadeStart
        val t = (elapsed.toFloat() / switchFadeDur).coerceIn(0f, 1f)
        if (t >= 1f) {
            val kind = commitFadeKind
            val commit = switchCommit
            switchCommit = null
            switchFading = false
            commitFadeKind = CommitFadeKind.NONE

            when (kind) {
                CommitFadeKind.PAUSE_TRANSPORT -> {
                    writeVolume(0f)
                    committingTransportPause = true
                    try {
                        commit?.invoke()
                    } finally {
                        committingTransportPause = false
                    }
                    // 暂停生效后立即归还 userVolume，避免下次起播或外部读取到 0 音量
                    writeVolume(userVolume)
                }

                CommitFadeKind.SEEK_ANTIPOP -> {
                    val halfMs = (config.seekFadeMs / 2L).coerceIn(30L, 150L)
                    writeVolume(0f)
                    commitSwitch(commit)
                    if (player.playWhenReady) {
                        beginFade(0f, userVolume, halfMs, out = false)
                    } else {
                        writeVolume(userVolume)
                    }
                }

                CommitFadeKind.MANUAL_SWITCH, CommitFadeKind.NONE -> {
                    val keepZeroForIncomingFade = (isAutoMixActive() || isManualFadeActive()) && player.playWhenReady
                    if (keepZeroForIncomingFade) {
                        writeVolume(0f)
                        commitSwitch(commit)
                        if (!fading && !switchFading) {
                            writeVolume(userVolume)
                        }
                    } else {
                        writeVolume(userVolume)
                        commitSwitch(commit)
                    }
                }
            }
            scheduleNextTick()
            return
        }
        val shaped = shapedProgress(t)
        writeVolume(switchFadeFrom * (1f - shaped))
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
                val extLogical = toLogicalVolume(player.volume)
                userVolume = extLogical
                retargetCrossfade(extLogical)
                lastLogicalVolume = extLogical
                lastWrittenVolume = player.volume.coerceIn(0f, 1f)
            }
            if (!player.isPlaying) return
            val rawT = ((scheduler.uptimeMillis() - fadeStart).toFloat() / fadeDur).coerceIn(0f, 1f)
            val shapedT = shapedProgress(rawT)
            writeVolume(fadeFrom + (fadeTo - fadeFrom) * shapedT)
            if (rawT >= 1f) {
                val shouldAdvance = fadeOut && autoAdvanceOnFadeComplete
                fading = false
                autoAdvanceOnFadeComplete = false
                if (fadeOut) {
                    if (shouldAdvance && player.repeatMode != Player.REPEAT_MODE_ONE && player.hasNextMediaItem()) {
                        awaitingTransition = false
                        // 自动混音 / 智能混音提前在合适切点淡出完毕：跳过尾段静音直接切入下一首
                        commitSwitch {
                            player.seekToNextMediaItem()
                            if (player.playbackState == Player.STATE_IDLE) player.prepare()
                            if (player.playWhenReady) player.play()
                        }
                    } else {
                        awaitingTransition = true
                    }
                }
            }
            return
        }
        if (!player.isPlaying || awaitingTransition) return
        if (lastWrittenVolume.isNaN() || abs(player.volume - lastWrittenVolume) > 1e-5f) {
            userVolume = toLogicalVolume(player.volume)
            lastLogicalVolume = userVolume
            lastWrittenVolume = player.volume.coerceIn(0f, 1f)
        }
        if (!isAutoMixActive()) return
        val dur = player.duration
        if (dur <= 0L) return
        val pos = player.currentPosition
        val remaining = dur - pos
        if (player.repeatMode == Player.REPEAT_MODE_ONE || !player.hasNextMediaItem()) return

        when (config.autoMixMode) {
            AutoMixMode.OFF -> Unit

            AutoMixMode.FIXED -> {
                val fadeMs = config.crossfadeSec * 1000L
                if (fadeMs > 0L && remaining in 1..fadeMs && pos >= fadeMs) {
                    autoAdvanceOnFadeComplete = false
                    nextPlannedFadeInMs = fadeMs
                    beginFade(lastLogicalVolume, 0f, remaining, out = true)
                }
            }

            AutoMixMode.AUTO_CROSSFADE -> {
                evaluateAutoCrossfade(dur, pos, remaining)
            }

            AutoMixMode.SMART_MIX -> {
                evaluateSmartMix(dur, pos, remaining)
            }
        }
    }

    /**
     * 自动交叉淡入淡出：结合歌词最后一句结束点与实时音频响度判断交接时机。
     */
    private fun evaluateAutoCrossfade(dur: Long, pos: Long, remaining: Long) {
        if (remaining > AUTO_MIX_WINDOW_MS || pos < AUTO_MIX_MIN_PLAYED_MS || dur < 15_000L) return
        val now = scheduler.uptimeMillis()
        val rms = telemetry.sampleRms()
        if (rms in 0f..QUIET_RMS_THRESHOLD) {
            if (quietStreakStartMs == 0L) quietStreakStartMs = now
        } else {
            quietStreakStartMs = 0L
        }
        val quietStreakMs = if (quietStreakStartMs > 0L) now - quietStreakStartMs else 0L
        val currentId = player.currentMediaItem?.mediaId
        val lyricTailMs = if (!currentId.isNullOrBlank() && currentId == activeLyricMediaId) activeLyricLastLineMs else 0L
        val pastLyrics = lyricTailMs <= 0L || pos >= lyricTailMs + LYRIC_TAIL_BREATH_MS

        if (pastLyrics && quietStreakMs >= AUTO_QUIET_HOLD_MS && remaining <= 12_000L) {
            val outMs = remaining.coerceIn(1_600L, 4_000L)
            autoAdvanceOnFadeComplete = remaining > outMs + 400L
            nextPlannedFadeInMs = (outMs * 0.75f).toLong().coerceIn(1_400L, 3_200L)
            beginFade(lastLogicalVolume, 0f, outMs, out = true)
        } else if (remaining in 1..AUTO_FALLBACK_TAIL_MS) {
            autoAdvanceOnFadeComplete = false
            nextPlannedFadeInMs = remaining.coerceIn(1_500L, 3_200L)
            beginFade(lastLogicalVolume, 0f, remaining, out = true)
        }
    }

    /**
     * 智能混音：分析相邻歌曲节拍（BPM / 起音峰值）与歌词尾段切点；
     * 无法稳定对拍时，自动回落为合适切点交接或柔和交叉淡出。
     */
    private fun evaluateSmartMix(dur: Long, pos: Long, remaining: Long) {
        if (remaining > SMART_MIX_WINDOW_MS || pos < AUTO_MIX_MIN_PLAYED_MS || dur < 15_000L) return
        val now = scheduler.uptimeMillis()
        val rms = telemetry.sampleRms()
        val beat = telemetry.analyzeBeat(rms, now)

        if (rms in 0f..QUIET_RMS_THRESHOLD) {
            if (quietStreakStartMs == 0L) quietStreakStartMs = now
        } else {
            quietStreakStartMs = 0L
        }
        val quietStreakMs = if (quietStreakStartMs > 0L) now - quietStreakStartMs else 0L
        val currentId = player.currentMediaItem?.mediaId
        val lyricTailMs = if (!currentId.isNullOrBlank() && currentId == activeLyricMediaId) activeLyricLastLineMs else 0L
        val pastLyrics = lyricTailMs <= 0L || pos >= lyricTailMs + LYRIC_TAIL_BREATH_MS

        if (beat.periodMs > 0L && remaining <= 12_000L && (pastLyrics || remaining <= 7_500L)) {
            // 对拍成功：按 4 拍作为平滑混出区间，并在节拍起音峰值或窗口临界点精准起淡
            val beatFadeOutMs = (beat.periodMs * 4L).coerceIn(2_000L, 5_800L)
            val readyToCut = (beat.isOnsetPeak && remaining <= beatFadeOutMs + beat.periodMs * 2L) ||
                remaining <= beatFadeOutMs + 220L
            if (readyToCut) {
                val actualOut = remaining.coerceAtMost(beatFadeOutMs).coerceAtLeast(1_200L)
                autoAdvanceOnFadeComplete = remaining > actualOut + 350L
                nextPlannedFadeInMs = (beat.periodMs * 2L).coerceIn(1_200L, 3_000L)
                beginFade(lastLogicalVolume, 0f, actualOut, out = true)
                return
            }
        }

        // 无法对拍时的兜底：优先在人声结束 + 尾段静音切点交接，否则在末段平滑交叉淡出
        if (pastLyrics && quietStreakMs >= 350L && remaining <= 10_000L) {
            val outMs = remaining.coerceIn(1_600L, 3_800L)
            autoAdvanceOnFadeComplete = remaining > outMs + 400L
            nextPlannedFadeInMs = (outMs * 0.72f).toLong().coerceIn(1_300L, 2_800L)
            beginFade(lastLogicalVolume, 0f, outMs, out = true)
        } else if (remaining in 1..SMART_FALLBACK_TAIL_MS) {
            autoAdvanceOnFadeComplete = false
            nextPlannedFadeInMs = remaining.coerceIn(1_600L, 3_200L)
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
        telemetry.reset()
        quietStreakStartMs = 0L
        if (activeLyricMediaId != null && mediaItem?.mediaId != activeLyricMediaId) {
            activeLyricMediaId = null
            activeLyricLastLineMs = 0L
        }

        if (switchFading && !committingSwitchSeek) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                cancelGap()
                return
            }
            cancelSwitchFade(restoreVolume = true)
        }
        val wasAwaiting = awaitingTransition
        awaitingTransition = false
        autoAdvanceOnFadeComplete = false

        val isAutoTransition = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
        val plannedInMs = nextPlannedFadeInMs
        nextPlannedFadeInMs = 0L

        val fadeInDurMs: Long = when {
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> 0L
            !player.playWhenReady -> 0L
            isAutoTransition && isAutoMixActive() -> {
                if (plannedInMs > 0L) plannedInMs
                else when (config.autoMixMode) {
                    AutoMixMode.FIXED -> config.crossfadeSec * 1000L
                    AutoMixMode.AUTO_CROSSFADE -> 2_200L
                    AutoMixMode.SMART_MIX -> 2_000L
                    AutoMixMode.OFF -> 0L
                }
            }
            !isAutoTransition && isAutoMixActive() -> {
                if (plannedInMs > 0L) plannedInMs
                else when (config.autoMixMode) {
                    AutoMixMode.FIXED -> config.crossfadeSec * 1000L
                    AutoMixMode.AUTO_CROSSFADE, AutoMixMode.SMART_MIX -> 1_600L
                    AutoMixMode.OFF -> 0L
                }
            }
            !isAutoTransition && isManualFadeActive() -> {
                when (config.manualSwitchFadeMode) {
                    ManualSwitchFadeMode.QUICK -> 180L
                    ManualSwitchFadeMode.SMOOTH -> (config.manualSwitchFadeMs * 0.75f).toLong().coerceIn(180L, 650L)
                    ManualSwitchFadeMode.OFF -> 0L
                }
            }
            else -> 0L
        }

        val willCrossfadeIn = fadeInDurMs > 0L
        if (fading || wasAwaiting) {
            fading = false
            if (!willCrossfadeIn) {
                writeVolume(userVolume)
            }
        } else if (!willCrossfadeIn && !switchFading) {
            ensureActiveVolume()
        }
        cancelGap()

        if (!config.gaplessEnabled &&
            isAutoTransition &&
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
            beginFade(0f, userVolume, fadeInDurMs, out = false)
        }
        scheduleNextTick()
    }

    internal fun isSwitchFadingNow(): Boolean = switchFading

    /** 手动切歌（上/下一曲、点歌、滑切）在「手动改变音轨」开启时的旧曲淡出时长；关闭时返回 0。 */
    internal fun manualSwitchFadeMs(): Long = when (config.manualSwitchFadeMode) {
        ManualSwitchFadeMode.OFF -> 0L
        ManualSwitchFadeMode.QUICK -> if (switchFading) 90L else 180L
        ManualSwitchFadeMode.SMOOTH -> if (switchFading) {
            120L
        } else {
            config.manualSwitchFadeMs.toLong().coerceIn(150L, 1200L)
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
            autoAdvanceOnFadeComplete = false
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
        if (!playWhenReady && switchFading && !committingTransportPause) {
            cancelSwitchFade(restoreVolume = true)
        }
        if (!playWhenReady && ((fading && fadeOut) || awaitingTransition)) {
            fading = false
            awaitingTransition = false
            autoAdvanceOnFadeComplete = false
            writeVolume(userVolume)
        }
        if (playWhenReady) {
            ensureActiveVolume()
        }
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
        quietStreakStartMs = 0L
        val wasAwaiting = awaitingTransition
        awaitingTransition = false
        autoAdvanceOnFadeComplete = false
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
            cancelSwitchFade(restoreVolume = true)
        }
        if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) {
            cancelGap()
            if (fading || awaitingTransition) {
                fading = false
                awaitingTransition = false
                autoAdvanceOnFadeComplete = false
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

        internal const val AUTO_MIX_WINDOW_MS = 16_000L
        internal const val SMART_MIX_WINDOW_MS = 18_000L
        internal const val AUTO_MIX_MIN_PLAYED_MS = 10_000L
        internal const val QUIET_RMS_THRESHOLD = 0.045f
        internal const val AUTO_QUIET_HOLD_MS = 400L
        internal const val LYRIC_TAIL_BREATH_MS = 1_500L
        internal const val AUTO_FALLBACK_TAIL_MS = 3_500L
        internal const val SMART_FALLBACK_TAIL_MS = 3_600L
    }
}
