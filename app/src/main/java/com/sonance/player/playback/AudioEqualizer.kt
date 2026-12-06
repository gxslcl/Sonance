package com.sonance.player.playback

import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * 均衡器：**纯软件实现**，挂在 ExoPlayer 的音频链路上做 biquad 滤波。
 *
 * ## 为什么不用 `android.media.audiofx.Equalizer`
 *
 * 系统均衡器和 `Visualizer` 走同一套 `AudioEffect` 机制。这台 realme/ColorOS
 * 的 AudioFlinger 已经明确拒绝给应用会话创建 `Visualizer`（`status: -1`），
 * `Equalizer` 同样会被拒 —— 那样 UI 只能显示"本机不支持"，功能等于没有。
 *
 * 软件实现走我们已经有的 `AudioProcessor` 链路（`PcmTapProcessor` 就是这么接的），
 * 不依赖任何系统音效服务，**全机型可用**，而且频段由我们自己定，换机不会变形。
 *
 * ## 结构
 *
 * - [EqProcessor]：透传 + 级联 biquad。挂在 `PcmTapProcessor` **之前**，
 *   于是可视化读到的是"用户实际听到的声音"（调了低音增强，柱子也跟着动）。
 * - [EqBus]：音频线程 ↔ UI 线程的共享设置。UI 只写这里，处理器在音频线程读。
 * - [EqPreset]：预设曲线（单位 dB，段数 = [EQ_CENTER_FREQS].size）。
 */

/** 10 段中心频率（Hz），31Hz–16kHz，与常见硬件均衡器的分段一致 */
val EQ_CENTER_FREQS: IntArray = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

/** 频段数（滑杆条数） */
val EQ_BAND_COUNT: Int get() = EQ_CENTER_FREQS.size

/** 频段标签，给 UI 用：1000 以上折成 "1k" 这种短写法，否则一行放不下 */
fun eqBandLabel(hz: Int): String = if (hz >= 1000) "${hz / 1000}k" else "$hz"

/** 单段 Q 值。10 段按倍频程排布，Q≈1.3 时相邻段重叠适中，不会叠出一片隆起 */
internal const val EQ_Q = 1.3f

/**
 * 每段的 Q 值。
 *
 * 10 段 graphic EQ 最容易犯的错是全场一个 Q：31 Hz 和 16 kHz 用 1.3 会在两端
 * 叠出一个又窄又尖的鼓包（低端听起来"轰"，高端听起来"齿音刺"）。
 * 两端放宽到 0.75~0.85，形状上接近模拟母带均衡器的宽搁架曲线，听感温润自然；
 * 中频保持 1.25~1.35 以便精确雕刻 250 Hz 的浑浊与 2 kHz 的人声质感，同时相邻段衔接顺滑。
 */
internal val EQ_BAND_Q: FloatArray =
    floatArrayOf(0.80f, 1.00f, 1.20f, 1.35f, 1.30f, 1.30f, 1.35f, 1.20f, 1.00f, 0.78f)

internal fun eqBandQ(index: Int): Float = EQ_BAND_Q.getOrElse(index) { EQ_Q }

/**
 * 自动前置增益（dB，≤0）。
 *
 * 旧实现按「最高单点提升量 × 35%」起步扣减，导致日常预设刚把 62 Hz 或 4 kHz 抬起 3~4 dB，
 * 整首歌的基准响度就被压低 1.4~2 dB —— 人声和中频反而变小了，切换时感觉"效果不明显甚至变闷"。
 *
 * 现在的母带级等响度策略：
 * - 5.2 dB 以内的日常调音曲线只预留 18% 的轻量净空（提升量 82% 直接呈现给耳朵，切换一耳朵明显），
 *   偶发瞬态峰值由链路末端 -0.1 dBFS 的透明软限幅器无感兜底；
 * - 超过 5.2 dB 的手拖大增益曲线平滑过渡到全额补偿，确保用户拉满 +12 dB 时 16 位 PCM 依然零削波。
 */
internal fun eqAutoPreampDb(maxBoostDb: Float): Float {
    if (!maxBoostDb.isFinite() || maxBoostDb <= 0.05f) return 0f
    val t = ((maxBoostDb - 5.2f) / 5.2f).coerceIn(0f, 1f)
    val smooth = t * t * (3f - 2f * t)
    return -(maxBoostDb * (0.18f + 0.82f * smooth))
}

/** Poweramp 式双二阶宽搁架滤波点（Hz / Q / ±dB 范围） */
internal const val TONE_BASS_FREQ = 90.0
internal const val TONE_TREBLE_FREQ = 9500.0
internal const val TONE_SHELF_Q = 0.68
const val TONE_MAX_DB = 9f

/** 解析持久化的 10 段自定义曲线；长度不对或含脏数据都返回 null。 */
internal fun parseEqBandsCsv(raw: String): FloatArray? {
    if (raw.isBlank()) return null
    val parts = raw.split(',')
    if (parts.size != EQ_BAND_COUNT) return null
    val out = FloatArray(EQ_BAND_COUNT)
    var i = 0
    while (i < EQ_BAND_COUNT) {
        val v = parts[i].trim().toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
        out[i] = v.coerceIn(EQ_MIN_DB, EQ_MAX_DB)
        i++
    }
    return out
}

/** 增益上下限（dB），滑杆范围和预设曲线都受它约束 */
const val EQ_MIN_DB = -12f
const val EQ_MAX_DB = 12f

/** SonanceSlider 输出的是 0..1，EQ 实际使用的是以 dB 为单位的双向范围。 */
internal fun eqDbFromSlider(fraction: Float, minDb: Float = EQ_MIN_DB, maxDb: Float = EQ_MAX_DB): Float =
    minDb + fraction.coerceIn(0f, 1f) * (maxDb - minDb)

/**
 * 音频线程 ↔ UI 线程之间的均衡器设置总线。
 *
 * 用 [revision] 单调递增来传递"设置变了"：音频线程只在版本号变化时重算一次系数，
 * 不必每块都做浮点幂运算。
 */
object EqBus {

    /** 总开关。"关闭"预设就是 `enabled = false`，整条滤波链直接旁路，不浪费 CPU */
    @Volatile
    var enabled: Boolean = false
        private set

    /** 各段增益（dB），长度恒为 [EQ_BAND_COUNT] */
    @Volatile
    var gainsDb: FloatArray = FloatArray(EQ_BAND_COUNT)
        private set

    @Volatile
    var revision: Long = 0L
        private set

    fun update(enabled: Boolean, gainsDb: FloatArray) {
        val toggled = this.enabled != enabled
        this.enabled = enabled
        this.gainsDb = FloatArray(EQ_BAND_COUNT) {
            val value = gainsDb.getOrElse(it) { 0f }
            if (value.isFinite()) value.coerceIn(EQ_MIN_DB, EQ_MAX_DB) else 0f
        }
        revision++
        if (toggled) PcmBus.notifyPolicyChanged(immediateDisableOffload = enabled)
    }

    /** 单测用：把总线复位，避免用例之间互相污染 */
    @VisibleForTesting
    internal fun reset() {
        enabled = false
        gainsDb = FloatArray(EQ_BAND_COUNT)
        revision = 0L
    }
}

/**
 * 级联 peaking biquad 滤波器组。
 *
 * 单独抽出来是为了**可测**：`BaseAudioProcessor` 的 `configure`/`queueInput`
 * 都是框架回调、`outputBuffer` 还是 protected，在 JVM 单测里根本驱动不起来。
 * 把纯 DSP 放到这里之后，测试可以直接喂一段正弦波进去、量输出幅度，
 * 真的验证"1kHz 抬 6dB 之后 1kHz 的能量确实变大、20Hz 基本不变"。
 *
 * 无锁：系数在音频线程重算，状态也只被音频线程读写。
 */
@VisibleForTesting
internal class EqCascade(val bandCount: Int, val channels: Int) {

    private val b0 = DoubleArray(bandCount)
    private val b1 = DoubleArray(bandCount)
    private val b2 = DoubleArray(bandCount)
    private val a1 = DoubleArray(bandCount)
    private val a2 = DoubleArray(bandCount)
    private val activeBands = IntArray(bandCount)
    private var activeBandCount = 0

    /** 每声道、每段的 DF2T 状态（64 位双精度消除 96/192 kHz 低频极点精度漂移） */
    private val z1 = Array(channels) { DoubleArray(bandCount) }
    private val z2 = Array(channels) { DoubleArray(bandCount) }

    /** Poweramp 式宽搁架级（index 0 = Low-Shelf 90Hz，index 1 = High-Shelf 9.5kHz） */
    private val shelfActive = BooleanArray(2)
    private val shelfB0 = DoubleArray(2)
    private val shelfB1 = DoubleArray(2)
    private val shelfB2 = DoubleArray(2)
    private val shelfA1 = DoubleArray(2)
    private val shelfA2 = DoubleArray(2)
    private val shelfZ1 = Array(channels) { DoubleArray(2) }
    private val shelfZ2 = Array(channels) { DoubleArray(2) }

    /** 可选 64-bit 参量校准级（最多 MAX_PEQ_BANDS 段，无 PEQ 时 peqActiveCount == 0 零开销旁路） */
    private val peqB0 = DoubleArray(MAX_PEQ_BANDS)
    private val peqB1 = DoubleArray(MAX_PEQ_BANDS)
    private val peqB2 = DoubleArray(MAX_PEQ_BANDS)
    private val peqA1 = DoubleArray(MAX_PEQ_BANDS)
    private val peqA2 = DoubleArray(MAX_PEQ_BANDS)
    private val peqZ1 = Array(channels) { DoubleArray(MAX_PEQ_BANDS) }
    private val peqZ2 = Array(channels) { DoubleArray(MAX_PEQ_BANDS) }
    private var peqActiveCount = 0

    /** 按当前采样率把 [gainsDb]、可选高低音宽搁架与可选参量校准段设计成系数 */
    fun design(
        freqs: IntArray,
        gainsDb: FloatArray,
        sampleRate: Int,
        bassShelfDb: Float = 0f,
        trebleShelfDb: Float = 0f,
        peqBands: List<PeqBand> = emptyList()
    ) {
        var activeCount = 0
        var b = 0
        while (b < bandCount) {
            val c = BiquadDesign.peaking(
                f0 = freqs.getOrElse(b) { 0 }.toDouble(),
                gainDb = gainsDb.getOrElse(b) { 0f }.toDouble(),
                sampleRate = sampleRate,
                q = eqBandQ(b).toDouble()
            )
            b0[b] = c[0]; b1[b] = c[1]; b2[b] = c[2]; a1[b] = c[3]; a2[b] = c[4]
            if (c[0] == 1.0 && c[1] == 0.0 && c[2] == 0.0 && c[3] == 0.0 && c[4] == 0.0) {
                // 单位冲激旁路段清零历史状态，防止切回该段时残留瞬态
                var ch = 0
                while (ch < channels) {
                    z1[ch][b] = 0.0
                    z2[ch][b] = 0.0
                    ch++
                }
            } else {
                activeBands[activeCount++] = b
            }
            b++
        }
        activeBandCount = activeCount
        designShelfStage(0, TONE_BASS_FREQ, bassShelfDb, sampleRate, high = false)
        designShelfStage(1, TONE_TREBLE_FREQ, trebleShelfDb, sampleRate, high = true)
        designPeqStages(peqBands, sampleRate)
    }

    private fun designPeqStages(peqBands: List<PeqBand>, sampleRate: Int) {
        var count = 0
        if (sampleRate > 0 && peqBands.isNotEmpty()) {
            for (rawBand in peqBands) {
                if (count >= MAX_PEQ_BANDS) break
                val band = rawBand.clamp()
                if (abs(band.gainDb) < 1e-3f) continue
                val c = when (band.type) {
                    PeqType.PEAKING -> BiquadDesign.peaking(
                        f0 = band.freqHz.toDouble(),
                        gainDb = band.gainDb.toDouble(),
                        sampleRate = sampleRate,
                        q = band.q.toDouble()
                    )
                    PeqType.LOW_SHELF -> BiquadDesign.lowShelf(
                        f0 = band.freqHz.toDouble(),
                        gainDb = band.gainDb.toDouble(),
                        sampleRate = sampleRate,
                        q = band.q.toDouble()
                    )
                    PeqType.HIGH_SHELF -> BiquadDesign.highShelf(
                        f0 = band.freqHz.toDouble(),
                        gainDb = band.gainDb.toDouble(),
                        sampleRate = sampleRate,
                        q = band.q.toDouble()
                    )
                }
                if (c[0] == 1.0 && c[1] == 0.0 && c[2] == 0.0 && c[3] == 0.0 && c[4] == 0.0) continue
                peqB0[count] = c[0]; peqB1[count] = c[1]; peqB2[count] = c[2]
                peqA1[count] = c[3]; peqA2[count] = c[4]
                count++
            }
        }
        if (count < peqActiveCount) {
            var ch = 0
            while (ch < channels) {
                var s = count
                while (s < peqActiveCount) {
                    peqZ1[ch][s] = 0.0
                    peqZ2[ch][s] = 0.0
                    s++
                }
                ch++
            }
        }
        peqActiveCount = count
    }

    private fun designShelfStage(
        slot: Int,
        freq: Double,
        gainDb: Float,
        sampleRate: Int,
        high: Boolean
    ) {
        if (!gainDb.isFinite() || abs(gainDb) < 1e-3f || sampleRate <= 0) {
            shelfActive[slot] = false
            shelfB0[slot] = 1.0
            shelfB1[slot] = 0.0
            shelfB2[slot] = 0.0
            shelfA1[slot] = 0.0
            shelfA2[slot] = 0.0
            return
        }
        val clamped = gainDb.coerceIn(-TONE_MAX_DB, TONE_MAX_DB).toDouble()
        val c = if (high) {
            BiquadDesign.highShelf(freq, clamped, sampleRate, TONE_SHELF_Q)
        } else {
            BiquadDesign.lowShelf(freq, clamped, sampleRate, TONE_SHELF_Q)
        }
        shelfActive[slot] = true
        shelfB0[slot] = c[0]; shelfB1[slot] = c[1]; shelfB2[slot] = c[2]
        shelfA1[slot] = c[3]; shelfA2[slot] = c[4]
    }

    /** 清滤波器状态（seek / 暂停后必须做，否则会带出一声残留的"爆音"） */
    fun reset() {
        var ch = 0
        while (ch < channels) {
            z1[ch].fill(0.0)
            z2[ch].fill(0.0)
            shelfZ1[ch].fill(0.0)
            shelfZ2[ch].fill(0.0)
            peqZ1[ch].fill(0.0)
            peqZ2[ch].fill(0.0)
            ch++
        }
    }

    /** 单帧处理供平滑切换曲线使用；每个声道仍保有独立状态。 */
    fun processSample(input: Float, channel: Int): Float {
        val count = activeBandCount
        val bassOn = shelfActive[0]
        val trebleOn = shelfActive[1]
        val peqCount = peqActiveCount
        if (count == 0 && !bassOn && !trebleOn && peqCount == 0) return input
        val s1 = z1[channel]
        val s2 = z2[channel]
        var x = input.toDouble()
        if (peqCount > 0) {
            val pz1 = peqZ1[channel]
            val pz2 = peqZ2[channel]
            var p = 0
            while (p < peqCount) {
                val y = peqB0[p] * x + pz1[p]
                pz1[p] = peqB1[p] * x - peqA1[p] * y + pz2[p]
                pz2[p] = peqB2[p] * x - peqA2[p] * y
                x = y
                p++
            }
        }
        var k = 0
        while (k < count) {
            val b = activeBands[k]
            val y = b0[b] * x + s1[b]
            s1[b] = b1[b] * x - a1[b] * y + s2[b]
            s2[b] = b2[b] * x - a2[b] * y
            x = y
            k++
        }
        if (bassOn) x = processShelf(0, x, channel)
        if (trebleOn) x = processShelf(1, x, channel)
        return x.toFloat()
    }

    private fun processShelf(slot: Int, input: Double, channel: Int): Double {
        val sz1 = shelfZ1[channel]
        val sz2 = shelfZ2[channel]
        val y = shelfB0[slot] * input + sz1[slot]
        sz1[slot] = shelfB1[slot] * input - shelfA1[slot] * y + sz2[slot]
        sz2[slot] = shelfB2[slot] * input - shelfA2[slot] * y
        return y
    }

    /**
     * 就地处理交错（interleaved）的 float PCM。
     *
     * @param buf    交错采样，长度 = frames * channels
     * @param frames 帧数
     */
    fun process(buf: FloatArray, frames: Int) {
        val count = activeBandCount
        val bassOn = shelfActive[0]
        val trebleOn = shelfActive[1]
        val peqCount = peqActiveCount
        if (count == 0 && !bassOn && !trebleOn && peqCount == 0) return
        var ch = 0
        while (ch < channels) {
            val s1 = z1[ch]
            val s2 = z2[ch]
            val pz1 = peqZ1[ch]
            val pz2 = peqZ2[ch]
            var i = 0
            while (i < frames) {
                val idx = i * channels + ch
                var x = buf[idx].toDouble()
                if (peqCount > 0) {
                    var p = 0
                    while (p < peqCount) {
                        val y = peqB0[p] * x + pz1[p]
                        pz1[p] = peqB1[p] * x - peqA1[p] * y + pz2[p]
                        pz2[p] = peqB2[p] * x - peqA2[p] * y
                        x = y
                        p++
                    }
                }
                var k = 0
                while (k < count) {
                    val b = activeBands[k]
                    // DF2T：状态更新必须用**输入** x，先算 y 再更新，不能把 x 覆盖掉
                    val y = b0[b] * x + s1[b]
                    s1[b] = b1[b] * x - a1[b] * y + s2[b]
                    s2[b] = b2[b] * x - a2[b] * y
                    x = y
                    k++
                }
                if (bassOn) x = processShelf(0, x, ch)
                if (trebleOn) x = processShelf(1, x, ch)
                buf[idx] = x.toFloat()
                i++
            }
            ch++
        }
    }
}

/**
 * 均衡处理器：把输入原样交给下游，中间串一串 peaking biquad。
 * 支持 16 / 24 / 32 位整型及 32 位浮点 PCM（16 位输出开启 TPDF 抖动）。
 */
class EqProcessor : BaseAudioProcessor() {

    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID

    private var cascade: EqCascade? = null

    private var appliedRevision = -1L
    private var appliedEnabled = false

    private var floatScratch = FloatArray(0)
    private var shortScratch = ShortArray(0)
    private var intScratch = IntArray(0)
    private var ditherSeed = 0x13579BDF

    /** 当前是否真的在滤波（`enabled == false` 时整条链旁路） */
    private var filtering: Boolean = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (!PcmCodec.isSupportedEncoding(enc)) {
            sampleRate = 0
            channels = 0
            encoding = C.ENCODING_INVALID
            cascade = null
            Log.w(TAG, "均衡器：暂不支持的编码 $enc，将直接旁路")
            return inputAudioFormat
        }
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        encoding = enc
        cascade = EqCascade(EQ_BAND_COUNT, channels)
        // 采样率变了，系数必须重算
        appliedRevision = -1L
        Log.i(TAG, "均衡器已就绪：${sampleRate}Hz ${channels}ch enc=$enc")
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        syncSettings()
        val out = replaceOutputBuffer(remaining)
        val cas = cascade

        if (!filtering || cas == null) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frameBytes = inputAudioFormat.bytesPerFrame
        val frames = if (frameBytes > 0) remaining / frameBytes else 0
        val samples = frames * channels
        if (frames <= 0 || samples <= 0) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (floatScratch.size < samples) floatScratch = FloatArray(samples)
        if (encoding == C.ENCODING_PCM_32BIT && intScratch.size < samples) intScratch = IntArray(samples)

        PcmCodec.readToFloat(inputBuffer, floatScratch, samples, encoding)
        cas.process(floatScratch, frames)

        val (nextSeed, updatedShorts) = PcmCodec.writeFromFloat(
            src = floatScratch,
            outBuffer = out,
            remainingBytes = remaining,
            samples = samples,
            encoding = encoding,
            shortScratch = shortScratch,
            intScratch = intScratch,
            applyDither = true,
            ditherSeed = ditherSeed
        )
        ditherSeed = nextSeed
        shortScratch = updatedShorts
    }

    override fun onFlush() {
        cascade?.reset()
        ditherSeed = 0x13579BDF
    }

    override fun onReset() {
        cascade?.reset()
        cascade = null
        sampleRate = 0
        channels = 0
        encoding = C.ENCODING_INVALID
        appliedRevision = -1L
    }

    /**
     * 把 [EqBus] 里的设置同步到本地：只在版本号或开关变化时重算系数。
     *
     * 注意 [filtering] 在 `enabled == false` 时为 false —— 旁路是零成本的，
     * 不会为了"设成全 0dB"还跑一遍 10 段乘加。
     */
    private fun syncSettings() {
        val rev = EqBus.revision
        val en = EqBus.enabled
        if (rev == appliedRevision && en == appliedEnabled) return
        appliedRevision = rev
        appliedEnabled = en

        val cas = cascade
        filtering = cas != null && en && sampleRate > 0
        if (!filtering || cas == null) return
        cas.design(EQ_CENTER_FREQS, EqBus.gainsDb, sampleRate)
    }

    private companion object {
        const val TAG = "SonanceEq"
    }
}

/**
 * 设计一个 peaking（钟形）biquad，返回 `[b0, b1, b2, a1, a2]`（已按 a0 归一化）。
 *
 * 用 RBJ Audio EQ Cookbook 的标准公式：
 * ```
 * A     = 10^(gainDb / 40)
 * w0    = 2π·f0/Fs
 * alpha = sin(w0) / (2Q)
 * b0 = (1 + alpha·A)/a0   b1 = -2cos(w0)/a0   b2 = (1 - alpha·A)/a0
 * a1 = -2cos(w0)/a0       a2 = (1 - alpha/A)/a0    a0 = 1 + alpha/A
 * ```
 * 差分方程 `y = b0·x + b1·x₁ + b2·x₂ - a1·y₁ - a2·y₂`，正好对上 DF2T 的写法。
 *
 * 频率超过 Nyquist 或增益为 0 时返回单位增益（直通），避免高采样率设备上
 * 16kHz 段在 32kHz 采样时被算成一段乱滤波。
 */
@VisibleForTesting
internal fun designPeakingCoeffs(
    f0: Float,
    gainDb: Float,
    sampleRate: Int,
    q: Float = EQ_Q
): FloatArray {
    val c = BiquadDesign.peaking(
        f0 = f0.toDouble(),
        gainDb = gainDb.toDouble(),
        sampleRate = sampleRate,
        q = q.toDouble()
    )
    return FloatArray(5) { c[it].toFloat() }
}

/** 与实际 64 位 biquad + 高低音宽搁架使用同一组系数，用于自动留余量和均衡器的频响示意图。 */
internal class EqResponse(
    gainsDb: FloatArray,
    private val sampleRate: Int,
    bassBoostDb: Float = 0f,
    trebleBoostDb: Float = 0f,
    peqBands: List<PeqBand> = emptyList()
) {
    // 仅保留非 0 dB 的活跃滤波器，避免对单位冲激旁路段重复做复数幅频与 log10 运算
    private val coefficients = ArrayList<DoubleArray>(EQ_BAND_COUNT + 2 + peqBands.size).apply {
        for (rawBand in peqBands.take(MAX_PEQ_BANDS)) {
            val band = rawBand.clamp()
            if (abs(band.gainDb) >= 1e-3f) {
                add(
                    when (band.type) {
                        PeqType.PEAKING -> BiquadDesign.peaking(band.freqHz.toDouble(), band.gainDb.toDouble(), sampleRate, band.q.toDouble())
                        PeqType.LOW_SHELF -> BiquadDesign.lowShelf(band.freqHz.toDouble(), band.gainDb.toDouble(), sampleRate, band.q.toDouble())
                        PeqType.HIGH_SHELF -> BiquadDesign.highShelf(band.freqHz.toDouble(), band.gainDb.toDouble(), sampleRate, band.q.toDouble())
                    }
                )
            }
        }
        for (i in 0 until EQ_BAND_COUNT) {
            val gain = gainsDb.getOrElse(i) { 0f }.let { if (it.isFinite()) it else 0f }
            if (abs(gain) >= 1e-3f) {
                add(
                    BiquadDesign.peaking(
                        f0 = EQ_CENTER_FREQS[i].toDouble(),
                        gainDb = gain.toDouble(),
                        sampleRate = sampleRate,
                        q = eqBandQ(i).toDouble()
                    )
                )
            }
        }
        if (bassBoostDb.isFinite() && abs(bassBoostDb) >= 1e-3f) {
            add(BiquadDesign.lowShelf(TONE_BASS_FREQ, bassBoostDb.coerceIn(-TONE_MAX_DB, TONE_MAX_DB).toDouble(), sampleRate, TONE_SHELF_Q))
        }
        if (trebleBoostDb.isFinite() && abs(trebleBoostDb) >= 1e-3f) {
            add(BiquadDesign.highShelf(TONE_TREBLE_FREQ, trebleBoostDb.coerceIn(-TONE_MAX_DB, TONE_MAX_DB).toDouble(), sampleRate, TONE_SHELF_Q))
        }
    }

    fun dbAt(frequencyHz: Double): Float {
        if (sampleRate <= 0) return 0f
        val frequency = frequencyHz.coerceIn(1.0, sampleRate * 0.499)
        val w = 2.0 * PI * frequency / sampleRate
        val c1 = cos(w)
        val s1 = sin(w)
        val c2 = cos(2.0 * w)
        val s2 = sin(2.0 * w)
        var db = 0.0
        for (c in coefficients) {
            val nr = c[0] + c[1] * c1 + c[2] * c2
            val ni = -c[1] * s1 - c[2] * s2
            val dr = 1.0 + c[3] * c1 + c[4] * c2
            val di = -c[3] * s1 - c[4] * s2
            val numerator = nr * nr + ni * ni
            val denominator = dr * dr + di * di
            if (numerator > 1e-20 && denominator > 1e-20) {
                db += 10.0 * log10(numerator / denominator)
            }
        }
        return db.toFloat()
    }

    /** 对数频率扫描，计入相邻频段相互叠加，不能只取单根滑杆的最大值（48 点对数采样，误差 <0.05 dB，音频线程耗时 <0.15ms）。 */
    fun maxBoostDb(): Float {
        if (sampleRate <= 0 || coefficients.isEmpty()) return 0f
        val top = minOf(20_000.0, sampleRate * 0.49)
        if (top <= 20.0) return 0f
        var peak = 0f
        val steps = 48
        val ratio = top / 20.0
        for (i in 0..steps) {
            val frequency = 20.0 * ratio.pow(i.toDouble() / steps)
            peak = max(peak, dbAt(frequency))
        }
        return peak
    }
}

/**
 * 一次算好整条曲线给 UI 画图用：31 Hz–16 kHz 对数扫 [points] 个点。
 *
 * 与运行时 [SoundChainDsp] 共用 [effectPreampBudgetDb] 与 Tone 搁架，保证画面与实际听到的电平一致。
 */
fun presetNetCurve(
    preset: SoundPreset,
    points: Int,
    sampleRate: Int = 48_000,
    intensity: PresetIntensity = PresetIntensity.MEDIUM
): FloatArray {
    val (eqDb, fx) = preset.scaled(intensity)
    val response = EqResponse(eqDb, sampleRate, fx.bassBoostDb, fx.trebleBoostDb, fx.peqBands)
    val trim = eqAutoPreampDb(response.maxBoostDb() + effectPreampBudgetDb(fx, channels = 2))
    val safePoints = points.coerceAtLeast(2)
    return FloatArray(safePoints) { i ->
        val hz = 31.0 * (16_000.0 / 31.0).pow(i.toDouble() / (safePoints - 1))
        response.dbAt(hz) + trim
    }
}

/**
 * 低频 / 中频 / 高频的整体倾向（dB，已计入自动余量、Tone 搁架与效果预算），给用户看的"这套预设改了什么"。
 * 三段的取值区间按听感划分，不是技术上的倍频程。
 */
fun presetToneBands(
    preset: SoundPreset,
    sampleRate: Int = 48_000,
    intensity: PresetIntensity = PresetIntensity.MEDIUM
): FloatArray {
    val (eqDb, fx) = preset.scaled(intensity)
    val response = EqResponse(eqDb, sampleRate, fx.bassBoostDb, fx.trebleBoostDb, fx.peqBands)
    val trim = eqAutoPreampDb(response.maxBoostDb() + effectPreampBudgetDb(fx, channels = 2))
    fun avg(vararg hz: Double): Float {
        var sum = 0.0
        for (frequency in hz) sum += response.dbAt(frequency)
        return (sum / hz.size).toFloat() + trim
    }
    return floatArrayOf(
        avg(62.0, 125.0),
        avg(250.0, 500.0, 1000.0, 2000.0),
        avg(4000.0, 8000.0, 16000.0)
    )
}

/**
 * 均衡器预设（借鉴 Poweramp 经典分频调音：推下潜/空气感的同时精确清理 250 Hz 低中频浊度）。
 *
 * 每个预设直接给 **10 段增益（dB）**，与 [EQ_CENTER_FREQS] 一一对应 ——
 * 不再做"归一化 → 按设备段数映射"，因为软件均衡器的段数由我们自己决定，
 * 所有设备完全一致。
 */
enum class EqPreset(val label: String, val curve: FloatArray) {

    /** 关闭：整条滤波链旁路 */
    OFF("关闭", floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),

    /** 流行：丰润底鼓 + 250Hz 去糊 + 人声明朗上扬，活力鲜明 */
    POP("流行", floatArrayOf(2.8f, 3.6f, 1.4f, -1.6f, -0.6f, 1.4f, 2.8f, 3.2f, 2.8f, 2.4f)),

    /** 人声：留住喉音厚度、清理伴奏掩蔽并贴耳托起唇齿呼吸感 */
    VOCAL("人声", floatArrayOf(-2.0f, -0.8f, 1.2f, -2.2f, 1.4f, 3.6f, 4.6f, 3.4f, 1.8f, 0.8f)),

    /** 摇滚：紧凑双低频脉冲 + 清爽中音留白 + 镲片失真吉他清脆张力 */
    ROCK("摇滚", floatArrayOf(4.2f, 4.8f, 2.2f, -2.0f, -1.2f, 0.8f, 2.8f, 4.0f, 4.4f, 4.0f)),

    /** 爵士：低频弹跳温暖、管乐丝滑通透、空气细节丰富 */
    JAZZ("爵士", floatArrayOf(2.8f, 3.4f, 2.0f, -0.8f, -0.6f, 0.8f, 1.8f, 2.4f, 3.0f, 3.2f)),

    /** 古典：大厅宽松极低频与琴弦泛音两端顺滑延伸，中频顺平 */
    CLASSICAL("古典", floatArrayOf(3.2f, 2.8f, 1.0f, -1.0f, -0.6f, 0.4f, 1.6f, 2.6f, 3.4f, 3.8f)),

    /** 舞曲：拳拳到肉 62Hz 重拍 + 250Hz 干脆去泥 + 合成器闪耀高频 */
    DANCE("舞曲", floatArrayOf(5.4f, 6.0f, 2.6f, -2.4f, -0.6f, 1.2f, 2.6f, 3.8f, 4.2f, 3.6f)),

    /** 低音增强：重低音双峰轰鸣而不糊中频人声 */
    BASS("低音增强", floatArrayOf(6.5f, 7.2f, 3.8f, -1.6f, -0.4f, 0.4f, 0.8f, 0.6f, 0.2f, 0.0f)),

    /** 高音增强：提亮人声空气感、吉他擦弦与细节，收稳底盘不噪 */
    TREBLE("高音增强", floatArrayOf(-0.8f, -0.4f, -0.8f, -1.8f, 0.0f, 1.6f, 3.4f, 5.0f, 6.2f, 6.8f)),

    /** 柔和：小音量等响度轮廓，低频温厚、削去 2~8kHz 刺耳倦怠感 */
    SOFT("柔和", floatArrayOf(2.2f, 2.6f, 1.6f, 0.4f, 0.0f, -0.6f, -1.6f, -2.4f, -2.0f, -1.2f));

    companion object {
        /** 按名字取预设（持久化用），找不到就回落到 [OFF] */
        fun fromName(name: String?): EqPreset =
            entries.firstOrNull { it.name == name } ?: OFF

        /** 预设曲线，长度保证等于 [EQ_BAND_COUNT]，并且夹在 [EQ_MIN_DB]..[EQ_MAX_DB] 内 */
        fun curveOf(preset: EqPreset): FloatArray =
            FloatArray(EQ_BAND_COUNT) {
                preset.curve.getOrElse(it) { 0f }.coerceIn(EQ_MIN_DB, EQ_MAX_DB)
            }
    }
}
