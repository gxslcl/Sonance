package com.sonance.player.playback

import android.os.SystemClock
import android.util.Log
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 真实音频可视化数据源。
 *
 * 数据来自 [PcmTapProcessor]：直接取自家播放链路上的 PCM，自己做 FFT。
 * 不再使用 `android.media.audiofx.Visualizer` —— 它在 realme/ColorOS（Android 16）上
 * 连应用自己的会话都建不起来（`Cannot initialize Visualizer engine, error: -3`），
 * 而 Android 10+ 又禁止普通应用抓全局输出。
 *
 * 性能约定（重要）：
 * - 本类**不做线程切换**，调用方负责在后台线程调 [poll]（UI 侧用 Dispatchers.Default）。
 * - [poll] 内部有"新数据门控"：PCM 缓冲没更新就直接返回，不跑 FFT。
 *   音频缓冲实际只有 20~40 次/秒更新，这样 FFT 次数从"每帧一次"降到"每个缓冲一次"。
 * - 所有工作区（FFT 数组、窗函数、频段表）构造时分配一次，[poll] 里零分配。
 */
class AudioVisualizer(barCount: Int) {

    val bars = barCount.coerceIn(16, 128)

    /** 已平滑的柱高 0..1，绘制线程直接读；Float 写入是原子的，无需加锁 */
    val levels = FloatArray(bars)

    /** 归一化前的原始柱高，[applyAutoGain] 的输入 */
    private val rawBands = FloatArray(bars)

    /**
     * EMA 平滑后的频段能量。
     *
     * 放在 AGC **之前**：AGC 会做逐频段归一化，先滤掉噪声再归一化，
     * 峰值追踪才不会被单个毛刺顶高 —— 那会让后面几帧整根柱子集体变矮，
     * 看起来像"抽了一下"。
     */
    private val emaBands = FloatArray(bars)

    /**
     * EMA 系数 0..1：越小越平滑、但越迟钝。
     *
     * 0.55 只滤掉 FFT 的逐帧抖动，不会明显拖慢打击感。
     * 低于 0.3 时上升会肉眼可见地变钝（打击感丢失）。
     */
    var emaAlpha: Float = 0.55f

    /**
     * 相对「硬件音频播放时钟」的固定同步偏移（ms，-500..+1000）：
     * - 0 = 严格锁定当前出声采样；
     * - 负值 = 律动柱向前推进（提前，用于抵消 EMA/物理惯性滞后）；
     * - 正值 = 律动柱向后延迟（延后）。
     * 平时保持完全固定，仅在用户主动点击「检测校准」完成单次检测或手动 ± 微调时更新。
     */
    @Volatile
    var syncOffsetMs: Long = 0L

    /** 单次点击校准状态快照（平时为 IDLE，零后台检测开销）。 */
    @Volatile
    var syncState: VizSyncState = VizSyncState()
        private set

    private val spectralSync = SpectralSyncEngine()
    private val displayedLevels = FloatArray(bars)
    @Volatile
    private var hasDisplayedLevels = false
    @Volatile
    private var calibrationActive = false
    @Volatile
    private var calibBaseOffsetMs = 0L

    /**
     * 每根柱子自己的历史峰值，缓慢衰减。
     *
     * 音乐的能量天然集中在低频，所以左边几根柱子总是跳得最凶、右边几乎不动 ——
     * 看起来"重心偏左、不平衡"。用它做**逐频段归一化**，每根柱子的动态范围就被拉平了。
     */
    private val bandPeak = FloatArray(bars)

    /** 是否有真实数据源（PCM 取样器已拿到格式并收到数据） */
    val available: Boolean
        get() = PcmBus.ready

    // ===== FFT 工作区：构造时分配一次 =====
    // 1024 点对 48~96 根柱子足够（512 个 bin），比 2048 点省一半以上运算
    private val fftN = 1024
    private val re = FloatArray(fftN)
    private val im = FloatArray(fftN)
    private val refRe = FloatArray(fftN)
    private val refIm = FloatArray(fftN)
    private val refBands = FloatArray(SpectralSyncEngine.BAND_COUNT)
    private val vizBands = FloatArray(SpectralSyncEngine.BAND_COUNT)
    private val hann = FloatArray(fftN)
    private val twRe = FloatArray(fftN / 2)
    private val twIm = FloatArray(fftN / 2)

    /** 参与映射的 bin 数：高频区基本是空的，砍掉 1/4 */
    private val usable = (fftN / 2 * 3) / 4

    /** 对数压缩的归一化分母，构造时算一次 */
    private val maxLog = ln(1f + usable.toFloat())

    /**
     * 每根柱子对应的 bin 区间起点（长度 bars+1，最后一个是哨兵）。
     * 原来是在 computeBands 里逐帧调 logIndex()，内含 exp/ln，每帧 96 次超越函数；
     * 它只依赖 (bars, usable)，是常量，这里预计算。
     */
    private val bandEdges = buildBandEdges(bars, fftN, sampleRate = 44_100)
    private var activeBandSampleRate = 0
    private var activeBandEdges = bandEdges

    private var acquiredConsumer = false
    private var lastSeenBuffers = -1L
    private var lastDataAtMs = 0L
    private var lastReadDelaySamples = -1
    private var lastTimelineEpoch = -1L
    private var lastSyncEvalAtMs = 0L
    private var lastLogAtMs = 0L

    /** 累计真正跑过的 FFT 次数，用来确认门控是否生效 */
    @Volatile
    var fftCount: Long = 0L
        private set

    init {
        var k = 0
        while (k < fftN / 2) {
            val a = -2.0 * PI * k / fftN
            twRe[k] = cos(a).toFloat()
            twIm[k] = sin(a).toFloat()
            k++
        }
        var i = 0
        while (i < fftN) {
            hann[i] = (0.5 - 0.5 * cos(2.0 * PI * i / (fftN - 1))).toFloat()
            i++
        }
    }

    /**
     * 按采样率构建严格递增的频段 bin 边界：
     * - 44.1 / 48 kHz 下界映射到 1..384（与单测基线一致）；
     * - 96 / 192 kHz Hi-Res 音频下按 ~18 kHz 上限缩放终点 bin，避免音乐能量全挤在最左侧几根柱子。
     */
    @androidx.annotation.VisibleForTesting
    internal fun buildBandEdges(bars: Int, fftN: Int, sampleRate: Int): IntArray {
        val defaultMaxBin = (fftN / 2 * 3) / 4
        val maxBin = if (sampleRate <= 48_000) {
            defaultMaxBin
        } else {
            ((18_000.0 * fftN / sampleRate).toInt()).coerceIn(bars + 1, defaultMaxBin)
        }
        val edges = IntArray(bars + 1)
        var prev = 0
        var i = 0
        while (i <= bars) {
            val raw = logIndex(i, bars, maxBin)
            val v = maxOf(raw, prev + 1).coerceAtMost(maxBin)
            edges[i] = v
            prev = v
            i++
        }
        edges[bars] = maxBin
        return edges
    }

    /**
     * 频段边界的只读快照，**只给单元测试用**。
     *
     * 它必须满足「严格递增」：一旦相邻两根柱子落在同一个 bin 上，
     * 它们的高度就完全一样，视觉上会糊成一块（表现就是"左边的柱子比右边少"）。
     */
    @androidx.annotation.VisibleForTesting
    internal fun bandEdgesSnapshot(): IntArray = bandEdges.copyOf()

    /**
     * 保留旧签名以免改动 UI —— 新数据源和 audio session 无关，[sessionId] 被忽略。
     * 主动登记消费者计数，消除进入页面后等待 DisposableEffect 登记导致的“未取到实时频谱”竞态。
     *
     * @return 当前是否已能拿到真实数据
     */
    fun start(sessionId: Int): Boolean {
        if (!acquiredConsumer) {
            PcmBus.acquireConsumer()
            acquiredConsumer = true
        }
        Log.i(
            TAG,
            "PCM 数据源: ready=${PcmBus.ready} sampleRate=${PcmBus.sampleRate} " +
                "channels=${PcmBus.channels} fftN=$fftN bars=$bars"
        )
        return PcmBus.ready
    }

    fun stop() {
        levels.fill(0f)
        displayedLevels.fill(0f)
        hasDisplayedLevels = false
        calibrationActive = false
        lastSeenBuffers = -1L
        lastReadDelaySamples = -1
        lastTimelineEpoch = -1L
        lastSyncEvalAtMs = 0L
        spectralSync.resetAll()
        if (syncState.phase == VizCalibrationPhase.CALIBRATING) {
            syncState = VizSyncState(
                phase = VizCalibrationPhase.IDLE,
                fixedOffsetMs = syncOffsetMs.toInt()
            )
        }
        if (acquiredConsumer) {
            PcmBus.releaseConsumer()
            acquiredConsumer = false
        }
    }

    /**
     * 由渲染层在 `physics.step(...)` 之后提交当前真正画在屏幕上的柱高，
     * 仅在单次点击校准期间参与频率与相位比对。
     */
    fun submitDisplayedLevels(pos: FloatArray) {
        if (!calibrationActive) return
        val n = minOf(pos.size, displayedLevels.size)
        if (n <= 0) return
        System.arraycopy(pos, 0, displayedLevels, 0, n)
        hasDisplayedLevels = true
    }

    /**
     * 用户主动点击「检测校准」时触发一次约 1.8 秒的单次频谱检测：
     * 检测期间保持读取偏移恒定以获得最清晰的互相关峰，算出需要前进或后退的毫秒数后立刻锁定并停止检测。
     */
    fun startOneShotCalibration(currentOffsetMs: Long) {
        val clamped = currentOffsetMs.coerceIn(MIN_MANUAL_OFFSET_MS, MAX_MANUAL_OFFSET_MS)
        syncOffsetMs = clamped
        calibBaseOffsetMs = clamped
        spectralSync.resetAll()
        lastSyncEvalAtMs = 0L
        calibrationActive = true
        syncState = VizSyncState(
            phase = VizCalibrationPhase.CALIBRATING,
            progressPercent = 0,
            fixedOffsetMs = clamped.toInt()
        )
    }

    /** 取消正在进行的单次检测，或手动微调后立刻固定到指定偏移值。 */
    fun cancelCalibration(fixedOffsetMs: Long = syncOffsetMs) {
        val clamped = fixedOffsetMs.coerceIn(MIN_MANUAL_OFFSET_MS, MAX_MANUAL_OFFSET_MS)
        calibrationActive = false
        syncOffsetMs = clamped
        spectralSync.resetAll()
        lastSyncEvalAtMs = 0L
        syncState = VizSyncState(
            phase = VizCalibrationPhase.IDLE,
            fixedOffsetMs = clamped.toInt()
        )
    }

    /**
     * 拉取一帧并更新 [levels]。**必须在后台线程调用。**
     *
     * @param level 律动幅度 0.5..1.0（在整套映射之后相乘，等比缩放柱高）
     * @param active 播放中才输出能量；暂停时直接返回 false 走休眠衰减
     * @return true 表示当前有有效实时频谱数据，false 表示暂停或已超时断流
     */
    fun poll(level: Float, active: Boolean): Boolean {
        if (!active || !PcmBus.ready) {
            if (!active && calibrationActive) {
                calibrationActive = false
                spectralSync.resetAll()
                syncState = VizSyncState(
                    phase = VizCalibrationPhase.FAILED,
                    fixedOffsetMs = syncOffsetMs.toInt(),
                    resultMessage = "播放已暂停，请播放歌曲后再点击校准"
                )
            }
            return false
        }

        val seen = PcmBus.buffersSeen
        val now = SystemClock.elapsedRealtime()
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        val sr = PcmBus.sampleRate.coerceIn(8_000, 384_000)

        val epoch = PcmBus.timelineEpoch
        if (epoch != lastTimelineEpoch) {
            lastTimelineEpoch = epoch
            lastReadDelaySamples = -1
            if (calibrationActive) {
                // 检测中途切歌/拖动进度时清空旧片段样本重新采集，避免跨段误判
                spectralSync.resetAll()
                lastSyncEvalAtMs = 0L
            }
        }

        val clockDelaySamples = PcmBus.computeClockDelaySamples(nowNanos, sr)
        val hasClock = clockDelaySamples >= 0
        val baseDelaySamples = if (hasClock) {
            clockDelaySamples
        } else {
            val lastWrite = PcmBus.lastWriteAtMs
            val elapsedSinceWriteMs = if (lastWrite > 0L) (now - lastWrite).coerceIn(0L, STALE_GRACE_MS) else 0L
            val fallbackMs = (FALLBACK_PIPELINE_MS - elapsedSinceWriteMs).coerceAtLeast(0L)
            ((sr.toLong() * fallbackMs) / 1000L).toInt()
        }

        val activeOffsetMs = (if (calibrationActive) calibBaseOffsetMs else syncOffsetMs)
            .coerceIn(MIN_MANUAL_OFFSET_MS, MAX_MANUAL_OFFSET_MS)
        val offsetSamples = ((sr.toDouble() * activeOffsetMs) / 1000.0).roundToInt()
        val maxAvailDelay = (PcmBus.ring.writePos.coerceAtMost(PcmBus.ring.capacity.toLong()).toInt() - fftN)
            .coerceAtLeast(0)
        val delaySamples = (baseDelaySamples + offsetSamples).coerceIn(0, maxAvailDelay)

        if (seen == lastSeenBuffers) {
            val staleGrace = if (hasClock && baseDelaySamples > fftN) STALE_GRACE_WITH_CLOCK_MS else STALE_GRACE_MS
            if (now - lastDataAtMs > staleGrace) return false
            // 大缓冲间歇送数期间，随着真实播放进度推进滑动延迟读取位置；seek 刚 flush 尚未攒够 1 帧时暂沿用上帧防闪断
            if ((fftCount > 0L && PcmBus.ring.writePos < fftN) ||
                lastReadDelaySamples < 0 ||
                abs(delaySamples - lastReadDelaySamples) < fftN / 8
            ) {
                if (calibrationActive && now - lastSyncEvalAtMs >= SpectralSyncEngine.TICK_MS) {
                    stepOneShotCalibration(now, sr, baseDelaySamples)
                }
                return true
            }
        } else {
            lastSeenBuffers = seen
            lastDataAtMs = now
        }
        lastReadDelaySamples = delaySamples

        if (PcmBus.ring.readDelayed(re, fftN, delaySamples) < fftN) return false

        var i = 0
        while (i < fftN) {
            re[i] *= hann[i]
            im[i] = 0f
            i++
        }
        fft(re, im)
        computeBands(level, active)
        fftCount++

        if (calibrationActive && now - lastSyncEvalAtMs >= SpectralSyncEngine.TICK_MS) {
            stepOneShotCalibration(now, sr, baseDelaySamples)
        }

        // 每 ~3 秒打一条，便于确认门控与固定偏移状态
        if (now - lastLogAtMs > 3000L) {
            lastLogAtMs = now
            var mx = 0f
            for (v in levels) if (v > mx) mx = v
            Log.i(
                TAG,
                "levels max=$mx fftCount=$fftCount sr=$sr offset=${syncOffsetMs}ms calib=$calibrationActive"
            )
        }
        return true
    }

    /**
     * 仅在用户点击「检测校准」后的 ~1.8 秒内运行：采集歌曲当前出声频谱与屏幕律动柱高度，
     * 采满后一次性计算需要前进或后退的偏移量，立即锁定并彻底停止检测。
     */
    private fun stepOneShotCalibration(nowMs: Long, sr: Int, baseDelaySamples: Int) {
        lastSyncEvalAtMs = nowMs
        if (PcmBus.ring.readDelayed(refRe, fftN, baseDelaySamples) < fftN) return

        var i = 0
        while (i < fftN) {
            refRe[i] *= hann[i]
            refIm[i] = 0f
            i++
        }
        fft(refRe, refIm)

        if (sr > 0 && sr != activeBandSampleRate) {
            activeBandSampleRate = sr
            activeBandEdges = buildBandEdges(levels.size, fftN, sr)
        }
        val edges = activeBandEdges
        val bins = fftN / 2
        val nBars = levels.size
        val groups = SpectralSyncEngine.BAND_COUNT
        val vizSource = if (hasDisplayedLevels) displayedLevels else levels

        var g = 0
        while (g < groups) {
            val barStart = (g * nBars) / groups
            val barEnd = (((g + 1) * nBars) / groups).coerceAtLeast(barStart + 1).coerceAtMost(nBars)
            val binLo = edges[barStart]
            val binHi = edges[barEnd]

            var sumSq = 0f
            var binCount = 0
            var k = binLo
            while (k < binHi && k < bins) {
                val rr = refRe[k]
                val ii = refIm[k]
                sumSq += rr * rr + ii * ii
                binCount++
                k++
            }
            val avg = if (binCount > 0) sqrt(sumSq / binCount) * FFT_SCALE else 0f
            refBands[g] = (ln(1f + avg) / maxLog * BAND_GAIN).coerceIn(0f, 1.5f)

            var vizSum = 0f
            var b = barStart
            while (b < barEnd) {
                vizSum += vizSource[b].coerceIn(0f, 1.2f)
                b++
            }
            vizBands[g] = vizSum / (barEnd - barStart).coerceAtLeast(1)
            g++
        }

        val recorded = spectralSync.recordOneShotSample(refBands, vizBands)
        val pct = ((recorded * 100) / SpectralSyncEngine.ONE_SHOT_SAMPLES).coerceIn(0, 99)
        if (recorded < SpectralSyncEngine.ONE_SHOT_SAMPLES) {
            syncState = VizSyncState(
                phase = VizCalibrationPhase.CALIBRATING,
                progressPercent = pct,
                fixedOffsetMs = calibBaseOffsetMs.toInt()
            )
            return
        }

        // 采满单次窗口 → 一次性结算前进/后退调整量并立即固定停止检测
        val res = spectralSync.finalizeOneShot()
        calibrationActive = false
        spectralSync.resetAll()

        if (!res.confident) {
            syncState = VizSyncState(
                phase = VizCalibrationPhase.FAILED,
                progressPercent = 0,
                matchPercent = res.matchPercent,
                fixedOffsetMs = calibBaseOffsetMs.toInt(),
                resultMessage = "当前片段过安静或节奏不明显，请播放有节奏段落后重试"
            )
            return
        }

        // measuredLagMs > 0 表示律动柱慢了（滞后），需要前进（偏移减小）；< 0 表示律动柱快了，需要后退（偏移增大）
        val rawShiftMs = if (abs(res.measuredLagMs) <= 10) 0 else -res.measuredLagMs
        val snappedShiftMs = ((rawShiftMs / 5.0).roundToInt() * 5)
        val newFixed = (calibBaseOffsetMs + snappedShiftMs)
            .coerceIn(MIN_MANUAL_OFFSET_MS, MAX_MANUAL_OFFSET_MS)
        val actualShift = (newFixed - calibBaseOffsetMs).toInt()
        syncOffsetMs = newFixed

        val msg = when {
            actualShift < 0 -> "检测完成：已自动前进 ${abs(actualShift)}ms 并固定（频率匹配 ${res.matchPercent}%）"
            actualShift > 0 -> "检测完成：已自动后退 ${actualShift}ms 并固定（频率匹配 ${res.matchPercent}%）"
            else -> "检测完成：频率已对齐（匹配 ${res.matchPercent}%），当前进度已固定"
        }
        syncState = VizSyncState(
            phase = VizCalibrationPhase.LOCKED,
            progressPercent = 100,
            matchPercent = res.matchPercent,
            detectedShiftMs = actualShift,
            fixedOffsetMs = newFixed.toInt(),
            resultMessage = msg
        )
    }

    /**
     * 没有真实数据时把**目标值**拉向 0。
     *
     * 注意它现在只影响目标值 —— 柱子实际怎么落由 `VizPhysics` 按 dt 积分决定，
     * 所以暂停时柱子会走一次自然的自由落体，而不是这里硬压下去。
     * 这里的系数只决定"目标多快归零"，0.86 在 250Hz 轮询下约 30ms 归零，
     * 快到不参与观感，所以保持按次衰减、不改成按时间。
     */
    fun decayToZero() {
        var i = 0
        while (i < levels.size) {
            levels[i] *= 0.86f
            emaBands[i] *= 0.86f
            i++
        }
    }

    /**
     * FFT -> 柱高（**原始目标值，不做平滑**）。
     *
     * 平滑挪到绘制阶段做了：FFT 只有 20~40Hz（跟着音频缓冲走），而绘制是
     * 60~120Hz，如果在这里平滑，两次 FFT 之间画面就是完全静止的、看起来一格一格跳。
     * 交给绘制侧按帧插值，才能把 30Hz 的数据画成连续运动。
     */
    private fun computeBands(level: Float, active: Boolean) {
        val sr = PcmBus.sampleRate
        if (sr > 0 && sr != activeBandSampleRate) {
            activeBandSampleRate = sr
            activeBandEdges = buildBandEdges(levels.size, fftN, sr)
        }
        val edges = activeBandEdges
        val bins = fftN / 2
        val n = levels.size

        var b = 0
        while (b < n) {
            val lo = edges[b]
            val hi = edges[b + 1]
            var sumSq = 0f
            var count = 0
            var k = lo
            while (k < hi && k < bins) {
                val rr = re[k]
                val ii = im[k]
                sumSq += rr * rr + ii * ii
                count++
                k++
            }
            val avg = if (count > 0) sqrt(sumSq / count) * FFT_SCALE else 0f
            // 这里**不再截断**到 1：真实幅度要留给 AGC 区分"刚好到顶"和"远超满格"。
            // 之前在 AGC 前裁剪，任何超过 1 的频段都变成同一个 1.0 → 顶部整片平头。
            var v = ln(1f + avg) / maxLog * BAND_GAIN
            if (!active) v = 0f

            // ★ EMA 平滑：消掉 FFT 逐帧的抖动噪点。
            // 它只影响"目标值"的平滑度；柱子本身的运动由 VizPhysics 负责，
            // 那里是按 dt 积分的，所以这一步不会引入帧率依赖
            // （poll 的调用频率跟着音频缓冲走，与屏幕刷新率无关）。
            val a = emaAlpha
            emaBands[b] += (v - emaBands[b]) * a
            rawBands[b] = emaBands[b]
            b++
        }
        applyAutoGain(rawBands, bandPeak, levels, level)
    }

    /**
     * 逐频段自动增益 + 顶部余量。
     *
     * 旧实现是 `0.88 × (v / 本柱峰值) + 0.12 × v` —— 每根柱子都拿自己的近期峰值当 100%，
     * 于是**每根柱子都会顶到接近 1.0**：随便一首歌就是一片冲顶的平墙。
     *
     * 现在分三件事：
     *
     * 1. **混合参考**：`0.65 × 本柱峰值 + 0.35 × 全频段峰值`。顶端重新变成"事件"：
     *    只有真正最响的频段能到满格，其余按自己相对全频段的能量落到中段。
     * 2. **幂次 1.30**：只压中段、不动峰值，把"接近自己的峰值"从 0.9 压到 0.6 附近。
     * 3. **软顶**：低于 0.52 线性，高于它按 tanh 压向 0.82。满格不再贴着顶栏，
     *    同时 0.82 附近仍有区分度，不会出现一排等高的平头柱。
     *
     * - 峰值**快起慢落**（`0.992` 每帧，约 3 秒半衰），安静之后该频段能重新顶满
     * - 峰值太小时（刚起播 / 该频段一直没声）直接用原始值，避免除零放大噪声
     *
     * 抽成独立函数是为了能单测：它只依赖输入数组，不需要真的跑一遍 FFT。
     *
     * @param level 律动幅度 0.5..1.0，在整套映射之后等比缩放
     */
    @androidx.annotation.VisibleForTesting
    internal fun applyAutoGain(raw: FloatArray, peaks: FloatArray, out: FloatArray, level: Float = 1f) {
        val n = minOf(raw.size, peaks.size, out.size)
        if (n == 0) return

        // 第一遍：推进峰值，同时拿到全频段参考（本轮最大的那个峰值）
        var globalPeak = 0f
        var i = 0
        while (i < n) {
            val v = raw[i]
            val p = peaks[i]
            val peak = if (v > p) v else p * PEAK_DECAY
            peaks[i] = peak
            if (peak > globalPeak) globalPeak = peak
            i++
        }
        val globalValid = globalPeak > MIN_PEAK
        val gain = level.coerceIn(0f, MAX_LEVEL)

        // 第二遍：归一化 → 混合参考 → 压中段 → 软顶
        i = 0
        while (i < n) {
            val v = raw[i].coerceAtLeast(0f)
            val peak = peaks[i]
            val normLocal = if (peak > MIN_PEAK) (v / peak).coerceIn(0f, 1f) else v.coerceAtMost(1f)
            val normGlobal = if (globalValid) (v / globalPeak).coerceIn(0f, 1f) else v.coerceAtMost(1f)
            val norm = LOCAL_PEAK_WEIGHT * normLocal + (1f - LOCAL_PEAK_WEIGHT) * normGlobal
            val shaped = norm.pow(NORM_GAMMA)
            val mixed = NORM_WEIGHT * shaped + (1f - NORM_WEIGHT) * v.coerceAtMost(1f)
            out[i] = displayHeight(mixed) * gain
            i++
        }
    }

    /** 软顶：低于拐点线性，高于拐点用 tanh 收敛到 [CEILING]，保留区分度而不是硬切平。 */
    private fun displayHeight(value: Float): Float {
        val v = value.coerceIn(0f, 1f)
        val soft = if (v <= SOFT_KNEE) {
            v
        } else {
            val t = (v - SOFT_KNEE) / (1f - SOFT_KNEE)
            SOFT_KNEE + (1f - SOFT_KNEE) * tanh(t * KNEE_CURVE) / tanh(KNEE_CURVE)
        }
        return (CEILING * soft).coerceIn(0f, CEILING)
    }

    /** 第 i 根柱子在频率 bin 上的对数起点（只在构造时调用） */
    private fun logIndex(i: Int, total: Int, usable: Int): Int {
        val t = i.toFloat() / total.toFloat()
        val v = 1f + (usable - 1f) * (exp(ln(usable.toFloat()) * t) - 1f) /
            (usable.toFloat() - 1f)
        return v.toInt().coerceIn(1, usable - 1)
    }

    /**
     * 迭代式 radix-2 Cooley-Tukey FFT（原位运算）。
     * 输入实数放在 [re]、虚部清零；输出为复数频谱。旋转因子查表，避免逐级累乘误差。
     */
    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size

        // 位反转置换
        var j = 0
        var i = 1
        while (i < n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
            i++
        }

        // 蝶形运算
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val step = n / len
            var start = 0
            while (start < n) {
                var k = 0
                while (k < half) {
                    val w = k * step
                    val even = start + k
                    val odd = even + half
                    val tRe = re[odd] * twRe[w] - im[odd] * twIm[w]
                    val tIm = re[odd] * twIm[w] + im[odd] * twRe[w]
                    re[odd] = re[even] - tRe
                    im[odd] = im[even] - tIm
                    re[even] += tRe
                    im[even] += tIm
                    k++
                }
                start += len
            }
            len = len shl 1
        }
    }

    companion object {
        private const val TAG = "SonanceViz"

        /**
         * 归一化系数：满幅正弦的峰值 bin ≈ N/2，乘上它之后量级稳定在 ~256，
         * 与旧 Visualizer 字节 FFT（满幅 ≈128）的对数压缩曲线手感一致。
         * 随 [fftN] 变化：1024 点时取 0.5。
         */
        private const val FFT_SCALE = 0.5f

        /** 历史峰值的每帧衰减；0.986 在 30~60Hz 下保留瞬态响应又快速跟随段落强弱变化 */
        private const val PEAK_DECAY = 0.986f

        /** 无音频时钟锚点时的兜底管线提前量（仅单测或起播首帧兜底） */
        private const val FALLBACK_PIPELINE_MS = 120L

        /** 手动相对偏移范围（ms） */
        const val MIN_MANUAL_OFFSET_MS = -500L
        const val MAX_MANUAL_OFFSET_MS = 1000L

        /** 蓝牙 A2DP / 大缓冲突发解码时的保活容限，避免播放中误切回退动画 */
        private const val STALE_GRACE_MS = 900L

        /** 有有效音频时钟且环形缓冲仍有未播音频时，允许更长解码块间隔避免误判断流 */
        private const val STALE_GRACE_WITH_CLOCK_MS = 1800L

        /** 低于这个峰值就不做归一化，避免除零把噪声放大 */
        private const val MIN_PEAK = 0.06f

        /**
         * 频段能量 → 对数高度的固定增益。
         *
         * 2.4 时 `ln(1+avg)/ln(385)×2.4 = 1` 只对应 avg ≈ 10.9（约 -21 dBFS），
         * 普通音乐的中低频段全都在这条线之上 → 整片柱子直接饱和。
         * 1.6 把饱和点推到 avg ≈ 40（约 -11 dBFS），只有真正的强拍才会接近顶部。
         */
        private const val BAND_GAIN = 1.6f

        /**
         * 归一化里「本柱峰值」的权重，剩下 0.35 交给「全频段峰值」。
         *
         * 纯本柱峰值会让每根柱子都在自己的巅峰时顶到 100%，也就是"一片满"；
         * 纯全频段峰值又会回到左重右轻。这个比例让顶端重新变得稀缺，
         * 同时保留大部分跨频段的平衡。
         */
        private const val LOCAL_PEAK_WEIGHT = 0.65f

        /** 归一化项在最终混合里的权重；其余留给原始幅度，保留"这段整体很轻"的层次感 */
        private const val NORM_WEIGHT = 0.70f

        /** 归一化项的幂次：压中段、不动峰值（1.0 = 原样，越大中段越低） */
        private const val NORM_GAMMA = 1.30f

        /** 软拐点：低于它保持线性，高于它按 tanh 收敛，避免顶部出现一排平头柱 */
        private const val SOFT_KNEE = 0.52f

        /** 满格映射到的最终高度。0.82 让柱顶与顶栏之间留出一条可见的余量 */
        private const val CEILING = 0.82f

        /** 软顶的弯曲程度；越大越快贴到 ceiling */
        private const val KNEE_CURVE = 2f

        /** 律动幅度上限（Prefs 里限制在 0.5..1.0，这里只是兜底） */
        private const val MAX_LEVEL = 1.5f
    }
}

enum class VizCalibrationPhase {
    IDLE,
    CALIBRATING,
    LOCKED,
    FAILED
}

/**
 * 单次点击频谱检测校准状态快照（平时 IDLE，点击校准后采集 ~1.8s 算出前进/后退并立即固定）。
 */
data class VizSyncState(
    val phase: VizCalibrationPhase = VizCalibrationPhase.IDLE,
    val progressPercent: Int = 0,
    val matchPercent: Int = 0,
    val detectedShiftMs: Int = 0,
    val fixedOffsetMs: Int = 0,
    val resultMessage: String = ""
)

/**
 * 单次点击多频段频谱相位校准引擎（零堆分配）：
 * - 用户点击「检测校准」后按 32ms 节拍连续采样 [ONE_SHOT_SAMPLES] 帧（约 1.8 秒）；
 * - 采样期间保持读取指针完全稳定，对 8 频段正向频谱通量（Spectral Flux）做全窗口归一化互相关
 *   （含 3 点抛物线亚帧插值），一次性求出律动柱相对当前歌曲节奏的准确相位差（前进 / 后退毫秒数）；
 * - 结算后即刻固定偏移并彻底停止检测，后台零开销、不反复漂移。
 */
internal class SpectralSyncEngine {
    data class OneShotResult(
        val confident: Boolean,
        val measuredLagMs: Int,
        val matchPercent: Int
    )

    private val songFlux = FloatArray(BAND_COUNT * ONE_SHOT_SAMPLES)
    private val vizFlux = FloatArray(BAND_COUNT * ONE_SHOT_SAMPLES)
    private val prevSong = FloatArray(BAND_COUNT)
    private val prevViz = FloatArray(BAND_COUNT)
    private val corrByLag = FloatArray(MAX_LAG * 2 + 1)

    private var samplesRecorded = 0
    private var hasPrev = false
    private var cosineSum = 0f
    private var cosineCount = 0

    fun resetAll() {
        samplesRecorded = 0
        hasPrev = false
        cosineSum = 0f
        cosineCount = 0
        prevSong.fill(0f)
        prevViz.fill(0f)
        songFlux.fill(0f)
        vizFlux.fill(0f)
    }

    /** 记录单帧 8 频段对比样本，返回已累计的有效通量帧数。 */
    fun recordOneShotSample(songBands: FloatArray, vizBands: FloatArray): Int {
        if (songBands.size < BAND_COUNT || vizBands.size < BAND_COUNT) return samplesRecorded

        var dot = 0f
        var normS = 0f
        var normV = 0f
        var b = 0
        while (b < BAND_COUNT) {
            val s = songBands[b].coerceAtLeast(0f)
            val v = vizBands[b].coerceAtLeast(0f)
            dot += s * v
            normS += s * s
            normV += v * v
            b++
        }
        val magS = sqrt(normS)
        val magV = sqrt(normV)
        if (magS > 0.045f && magV > 0.020f) {
            cosineSum += (dot / (magS * magV)).coerceIn(0f, 1f)
            cosineCount++
        }

        if (!hasPrev) {
            b = 0
            while (b < BAND_COUNT) {
                prevSong[b] = songBands[b]
                prevViz[b] = vizBands[b]
                b++
            }
            hasPrev = true
            return samplesRecorded
        }

        if (samplesRecorded < ONE_SHOT_SAMPLES) {
            val slot = samplesRecorded
            b = 0
            while (b < BAND_COUNT) {
                songFlux[b * ONE_SHOT_SAMPLES + slot] = (songBands[b] - prevSong[b]).coerceAtLeast(0f)
                vizFlux[b * ONE_SHOT_SAMPLES + slot] = (vizBands[b] - prevViz[b]).coerceAtLeast(0f)
                prevSong[b] = songBands[b]
                prevViz[b] = vizBands[b]
                b++
            }
            samplesRecorded++
        }
        return samplesRecorded
    }

    /** 对完整单次采集窗口执行一次性多频段互相关结算。 */
    fun finalizeOneShot(): OneShotResult {
        val count = samplesRecorded.coerceAtMost(ONE_SHOT_SAMPLES)
        val avgCosine = if (cosineCount > 0) (cosineSum / cosineCount).coerceIn(0f, 1f) else 0f
        if (count < MIN_EVAL_SAMPLES) {
            return OneShotResult(
                confident = false,
                measuredLagMs = 0,
                matchPercent = (avgCosine * 100f).roundToInt().coerceIn(0, 100)
            )
        }

        var bestIdx = MAX_LAG
        var bestCorr = -1f
        var activeBandsAtBest = 0

        var lag = -MAX_LAG
        while (lag <= MAX_LAG) {
            val overlap = count - abs(lag)
            if (overlap < 12) {
                corrByLag[lag + MAX_LAG] = 0f
                lag++
                continue
            }
            val sStart = if (lag >= 0) 0 else -lag
            val vStart = if (lag >= 0) lag else 0

            var corrSum = 0f
            var activeBands = 0
            var b = 0
            while (b < BAND_COUNT) {
                val base = b * ONE_SHOT_SAMPLES
                var meanS = 0f
                var meanV = 0f
                var k = 0
                while (k < overlap) {
                    meanS += songFlux[base + sStart + k]
                    meanV += vizFlux[base + vStart + k]
                    k++
                }
                meanS /= overlap
                meanV /= overlap

                var cov = 0f
                var varS = 0f
                var varV = 0f
                k = 0
                while (k < overlap) {
                    val ds = songFlux[base + sStart + k] - meanS
                    val dv = vizFlux[base + vStart + k] - meanV
                    cov += ds * dv
                    varS += ds * ds
                    varV += dv * dv
                    k++
                }
                if (varS > MIN_FLUX_VARIANCE && varV > MIN_FLUX_VARIANCE) {
                    corrSum += cov / sqrt(varS * varV)
                    activeBands++
                }
                b++
            }

            val avgCorr = if (activeBands > 0) corrSum / activeBands else 0f
            val idx = lag + MAX_LAG
            corrByLag[idx] = avgCorr
            if (activeBands > 0 && avgCorr > bestCorr) {
                bestCorr = avgCorr
                bestIdx = idx
                activeBandsAtBest = activeBands
            }
            lag++
        }

        if (activeBandsAtBest == 0 || bestCorr < MIN_CONFIDENCE) {
            return OneShotResult(
                confident = false,
                measuredLagMs = 0,
                matchPercent = (avgCosine * 100f).roundToInt().coerceIn(0, 100)
            )
        }

        var refinedLagTicks = (bestIdx - MAX_LAG).toFloat()
        if (bestIdx in 1 until (corrByLag.size - 1)) {
            val yL = corrByLag[bestIdx - 1]
            val yC = corrByLag[bestIdx]
            val yR = corrByLag[bestIdx + 1]
            val denom = (yL - 2f * yC + yR)
            if (abs(denom) > 1e-5f) {
                val delta = (0.5f * (yL - yR) / denom).coerceIn(-0.5f, 0.5f)
                refinedLagTicks += delta
            }
        }

        val measuredLagMs = (refinedLagTicks * TICK_MS).roundToInt()
        val combined = if (avgCosine > 0.01f) {
            0.50f * avgCosine + 0.50f * bestCorr.coerceIn(0f, 1f)
        } else {
            bestCorr.coerceIn(0f, 1f)
        }
        return OneShotResult(
            confident = true,
            measuredLagMs = measuredLagMs,
            matchPercent = (combined * 100f).roundToInt().coerceIn(0, 100)
        )
    }

    companion object {
        const val BAND_COUNT = 8
        const val TICK_MS = 32L
        const val ONE_SHOT_SAMPLES = 56 // ~1.8 秒单次检测窗口
        private const val MAX_LAG = 10  // ±320ms 搜索范围
        private const val MIN_EVAL_SAMPLES = 26
        private const val MIN_FLUX_VARIANCE = 1e-5f
        private const val MIN_CONFIDENCE = 0.28f
    }
}
