package com.sonance.player.playback

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer

/**
 * 人声/伴奏（卡拉OK）模式：**频带限制中置人声消除**。
 *
 * ## 声学原理升级
 *
 * 旧版整段直接做 `side = L - R` 并反相输出 `(side, -side)`，会连同正中央的低音底鼓、贝斯一起砍空，
 * 遇到部分真单声道外放手机反相求和还会完全静音。
 * 现在改为先提取中置通道 `mid = (L + R) * 0.5`，再用二阶 160 Hz 高通 + 4.8 kHz 低通锁定主唱人声核心频段，
 * 从左右声道同相位等量抵消 `0.92 * band(mid)`：
 * - `<160 Hz` 底鼓与贝斯保持丰满有力；
 * - `>4.8 kHz` 鼓镲与高频细节自然保留；
 * - 立体声伴奏乐器保持原有左右声像，单声道扬声器求和也不会抵消变静音。
 */
object KaraokeBus {

    /** true = 伴奏模式（LR4 三频相位对齐 + 自适应中置人声消除），false = 原唱直通 */
    @Volatile
    var enabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            PcmBus.notifyPolicyChanged(immediateDisableOffload = value)
        }

    /** 人声消除强度：0.0 = 原唱，0.5 = 导唱/轻消，0.88 = 标准伴奏，1.0 = 深度纯伴奏 */
    @Volatile
    var strength: Float = 0.88f
        set(value) {
            field = value.coerceIn(0f, 1f)
        }

    /** 升降调（半音）：-6 .. +6，0 = 原调 */
    @Volatile
    var pitchSemitones: Int = 0
        set(value) {
            field = value.coerceIn(-6, 6)
        }
}

/**
 * 录音室级 LR4（四阶 Linkwitz-Riley 相位对齐）三频自适应中置人声消除器：
 *
 * 解决传统二阶 HPF+LPF 直接相减因 180° 相移导致的「金属空洞回声 & 残留大量人声」问题：
 * 1. 对 `Mid = (L + R) * 0.5` 做真正的 LR4 四阶相位对齐三分频：
 *    - `< 150 Hz`：底鼓与贝斯完整保留；
 *    - `150 Hz .. 5.5 kHz`：主唱人声核心频段，按 `strength` 与中置置信度精准抵消；
 *    - `> 5.5 kHz`：鼓镲空气感与高频伴奏细节自然保留；
 * 2. 自适应中置置信度门控（Mid/Side 能量比）：人声正中开唱时全效消除，间奏立体声乐器主导时自动柔顺放松，伴奏更丰满；
 * 3. 伴奏立体声微补偿（`Side` 随强度轻微抬升 + 软限幅防削波）。
 */
internal class KaraokeVocalRemover(sampleRate: Int) {
    private val sr = sampleRate.coerceAtLeast(8000)

    // 150 Hz LR4 (two cascaded 2nd-order Butterworth Q=0.7071)
    private val lpLow1 = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(150.0, sr, 0.70710678)) }
    private val lpLow2 = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(150.0, sr, 0.70710678)) }
    private val hpLow1 = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.highPass(150.0, sr, 0.70710678)) }
    private val hpLow2 = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.highPass(150.0, sr, 0.70710678)) }

    // 5500 Hz LR4 split on the >150 Hz branch
    private val lpHigh1 = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(5500.0, sr, 0.70710678)) }
    private val lpHigh2 = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(5500.0, sr, 0.70710678)) }
    private val hpHigh1 = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.highPass(5500.0, sr, 0.70710678)) }
    private val hpHigh2 = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.highPass(5500.0, sr, 0.70710678)) }

    // Fast/smooth RMS envelope followers for adaptive center-confidence gating
    private val envCoeff = 1.0 - kotlin.math.exp(-1.0 / (sr * 0.025))
    private var midEnvSq = 1e-6
    private var sideEnvSq = 1e-6

    fun reset() {
        lpLow1.reset(); lpLow2.reset()
        hpLow1.reset(); hpLow2.reset()
        lpHigh1.reset(); lpHigh2.reset()
        hpHigh1.reset(); hpHigh2.reset()
        midEnvSq = 1e-6
        sideEnvSq = 1e-6
    }

    fun processStereoInPlace(buf: FloatArray, samples: Int, strength: Float) {
        val s = strength.coerceIn(0f, 1f).toDouble()
        if (s <= 0.001) return
        val sideBoost = 1.0 + 0.16 * s

        var i = 0
        while (i + 1 < samples) {
            val l = buf[i].toDouble()
            val r = buf[i + 1].toDouble()
            val mid = (l + r) * 0.5
            val side = (l - r) * 0.5

            // Phase-aligned LR4 3-band split of Mid (midLow + midVocal + midAir == allpass(Mid))
            val midLow = lpLow2.processSample(lpLow1.processSample(mid, 0), 0)
            val midAboveLow = hpLow2.processSample(hpLow1.processSample(mid, 0), 0)
            val midVocal = lpHigh2.processSample(lpHigh1.processSample(midAboveLow, 0), 0)
            val midAir = hpHigh2.processSample(hpHigh1.processSample(midAboveLow, 0), 0)

            // Adaptive center-confidence ratio (0..1): high when vocal sits dead-center
            midEnvSq += (midVocal * midVocal - midEnvSq) * envCoeff
            sideEnvSq += (side * side - sideEnvSq) * envCoeff
            val centerConfidence = (midEnvSq / (midEnvSq + sideEnvSq * 0.65 + 1e-9)).coerceIn(0.0, 1.0)

            // Smooth adaptive attenuation: full removal on centered vocals, slightly gentler on wide stereo breaks
            val adaptiveStrength = s * (0.76 + 0.24 * centerConfidence)
            val keptVocal = midVocal * (1.0 - adaptiveStrength)
            val newMid = midLow + keptVocal + midAir
            val newSide = side * sideBoost

            buf[i] = (newMid + newSide).coerceIn(-1.0, 1.0).toFloat()
            buf[i + 1] = (newMid - newSide).coerceIn(-1.0, 1.0).toFloat()
            i += 2
        }
    }
}

/**
 * 卡拉OK 处理器：立体声频带限制中置消除（支持 16 / 24 / 32 位整型与 32 位浮点 PCM）。
 */
class KaraokeProcessor : BaseAudioProcessor() {

    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var vocalHpf: DoubleBiquad? = null
    private var vocalLpf: DoubleBiquad? = null

    private var floatScratch = FloatArray(0)
    private var shortScratch = ShortArray(0)
    private var intScratch = IntArray(0)
    private var ditherSeed = 0x2468ACE1

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        val sr = inputAudioFormat.sampleRate
        if (PcmCodec.isSupportedEncoding(enc) && inputAudioFormat.channelCount == 2 && sr > 0) {
            channels = 2
            encoding = enc
            vocalHpf = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.highPass(160.0, sr)) }
            vocalLpf = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(4800.0, sr)) }
            Log.i(TAG, "卡拉OK处理器就绪：${sr}Hz 2ch enc=$enc")
        } else {
            channels = 0
            encoding = C.ENCODING_INVALID
            vocalHpf = null
            vocalLpf = null
            Log.w(TAG, "卡拉OK：$enc ${inputAudioFormat.channelCount}ch 不支持中置消除，将直接旁路")
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val out = replaceOutputBuffer(remaining)
        val hpf = vocalHpf
        val lpf = vocalLpf
        if (!KaraokeBus.enabled || channels != 2 || hpf == null || lpf == null) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frameBytes = inputAudioFormat.bytesPerFrame
        val frames = if (frameBytes > 0) remaining / frameBytes else 0
        if (frames <= 0) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val samples = frames * 2
        if (floatScratch.size < samples) floatScratch = FloatArray(samples)
        if (encoding == C.ENCODING_PCM_32BIT && intScratch.size < samples) intScratch = IntArray(samples)

        PcmCodec.readToFloat(inputBuffer, floatScratch, samples, encoding)

        // 只抵消 160 Hz..4.8 kHz 的居中主唱频段，保留低频贝斯底鼓与立体声高频伴奏
        var i = 0
        while (i < samples) {
            val l = floatScratch[i]
            val r = floatScratch[i + 1]
            val mid = (l + r) * 0.5
            val band = lpf.processSample(hpf.processSample(mid, 0), 0).toFloat() * 0.92f
            floatScratch[i] = l - band
            floatScratch[i + 1] = r - band
            i += 2
        }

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
        vocalHpf?.reset()
        vocalLpf?.reset()
        ditherSeed = 0x2468ACE1
    }

    override fun onReset() {
        vocalHpf?.reset()
        vocalLpf?.reset()
        vocalHpf = null
        vocalLpf = null
        channels = 0
        encoding = C.ENCODING_INVALID
    }

    private companion object {
        const val TAG = "SonanceKaraoke"
    }
}
