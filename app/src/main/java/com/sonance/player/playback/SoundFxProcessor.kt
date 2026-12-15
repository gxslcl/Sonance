package com.sonance.player.playback

import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * 合并式音效处理器。
 *
 * EQ 和虚拟低音 / 双耳交叉馈送 / 外放保护高通 / 混响 / 声场 / 峰值保护
 * 在同一条浮点链路中完成，支持 16 / 24 / 32 位整型与 32 位浮点 PCM（16 位输出启用 TPDF 抖动）。
 *
 * 算法全部是公开数学原理（64 位 RBJ biquad、BS2B 双耳串扰、互质抽头 Freeverb、
 * 零直流动态包络虚拟低音、低音锁相 M/S 声场、峰值包络软限幅），零第三方库或外部 IR 文件。
 */
class SoundFxProcessor : BaseAudioProcessor() {

    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var dsp: SoundChainDsp? = null
    private var appliedFxRevision = -1L
    private var appliedEqRevision = -1L

    private var floatScratch = FloatArray(0)
    private var shortScratch = ShortArray(0)
    private var intScratch = IntArray(0)
    private var ditherSeed = 0x517CC1B7

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        val ch = inputAudioFormat.channelCount
        if (!PcmCodec.isSupportedEncoding(enc) || ch !in 1..32 ||
            inputAudioFormat.sampleRate <= 0
        ) {
            sampleRate = 0
            channels = 0
            encoding = C.ENCODING_INVALID
            dsp = null
            Log.w(TAG, "音效：不支持的编码 $enc / ${ch}ch，直接旁路")
            return inputAudioFormat
        }
        sampleRate = inputAudioFormat.sampleRate
        channels = ch
        encoding = enc
        dsp = SoundChainDsp(sampleRate, ch)
        appliedFxRevision = -1L
        appliedEqRevision = -1L
        Log.i(TAG, "音效处理器已就绪：${sampleRate}Hz ${ch}ch enc=$enc")
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        syncSettings()
        val out = replaceOutputBuffer(remaining)
        val engine = dsp
        if (engine == null || !engine.needsProcessing) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frameBytes = inputAudioFormat.bytesPerFrame
        val frames = if (frameBytes > 0) remaining / frameBytes else 0
        val samples = frames * channels
        if (frames <= 0 || samples <= 0 || remaining % frameBytes != 0) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (floatScratch.size < samples) floatScratch = FloatArray(samples)
        if (encoding == C.ENCODING_PCM_32BIT && intScratch.size < samples) intScratch = IntArray(samples)

        PcmCodec.readToFloat(inputBuffer, floatScratch, samples, encoding)
        engine.process(floatScratch, frames)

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

    /** 切歌 / seek 必须清掉混响延迟线，否则上一首的尾巴会拖进下一首 */
    override fun onFlush() {
        dsp?.reset()
        ditherSeed = 0x517CC1B7
        // reset 清除了目标参数；即使总线版本没变，下一块也必须重新同步。
        appliedFxRevision = -1L
        appliedEqRevision = -1L
    }

    override fun onReset() {
        dsp?.reset()
        dsp = null
        sampleRate = 0
        channels = 0
        encoding = C.ENCODING_INVALID
        appliedFxRevision = -1L
        appliedEqRevision = -1L
    }

    private fun syncSettings() {
        val fxRev = SoundFxBus.revision
        val eqRev = EqBus.revision
        if (fxRev == appliedFxRevision && eqRev == appliedEqRevision) return
        appliedFxRevision = fxRev
        appliedEqRevision = eqRev
        val bypass = SoundFxBus.bypass
        dsp?.setTarget(
            eqEnabled = EqBus.enabled && !bypass,
            gainsDb = EqBus.gainsDb,
            fx = if (SoundFxBus.enabled && !bypass) SoundFxBus.params else SoundFxParams.NEUTRAL
        )
    }

    private companion object {
        const val TAG = "SoundFx"
    }
}

/** 整条链共用浮点缓冲；只在最终输出前量化。 */
@VisibleForTesting
internal class SoundChainDsp(private val sampleRate: Int, private val channels: Int) {
    private val rampFrames = (sampleRate * 0.03f).toInt().coerceAtLeast(1)
    private val eq = SmoothedEqualizer(sampleRate, channels, rampFrames)
    private val fx = SoundFxDsp(sampleRate, channels)
    private val preamp = LinearRamp(1f)
    private val activeMix = LinearRamp(0f)
    private val safety = SoftLimiter(sampleRate)
    private var dryScratch = FloatArray(0)
    private var lastGains: FloatArray? = null
    private var lastBassShelf = 0f
    private var lastTrebleShelf = 0f
    private var lastPeqBands: List<PeqBand> = emptyList()
    private var eqBoostDb = 0f

    val needsProcessing: Boolean
        get() = !eq.isNeutral || !fx.isNeutral || !preamp.isSettledAt(1f) || !activeMix.isSettledAt(0f)

    fun setTarget(eqEnabled: Boolean, gainsDb: FloatArray, fx: SoundFxParams) {
        val gains = FloatArray(EQ_BAND_COUNT) { i ->
            val value = gainsDb.getOrElse(i) { 0f }
            if (eqEnabled && value.isFinite()) value.coerceIn(EQ_MIN_DB, EQ_MAX_DB) else 0f
        }
        val params = fx.clamp()
        activeMix.setTarget(if (gains.any { it != 0f } || !params.isNeutral) 1f else 0f, rampFrames)
        eq.setTarget(gains, params.bassBoostDb, params.trebleBoostDb, params.peqBands)
        // 前置增益、Tone 宽搁架与 PEQ 校准层在进入后级效果前已融入前端滤波与电平，避免重复计数。
        this.fx.setTarget(params.copy(preampDb = 0f, bassBoostDb = 0f, trebleBoostDb = 0f, peqBands = emptyList()))
        if (lastGains?.contentEquals(gains) != true ||
            lastBassShelf != params.bassBoostDb ||
            lastTrebleShelf != params.trebleBoostDb ||
            lastPeqBands != params.peqBands
        ) {
            eqBoostDb = EqResponse(gains, sampleRate, params.bassBoostDb, params.trebleBoostDb, params.peqBands).maxBoostDb()
            lastGains = gains.copyOf()
            lastBassShelf = params.bassBoostDb
            lastTrebleShelf = params.trebleBoostDb
            lastPeqBands = params.peqBands
        }
        val effectBudget = effectPreampBudgetDb(params, channels)
        val boost = eqBoostDb + effectBudget
        // 见 eqAutoPreampDb：日常曲线只留轻量净空，切换预设时响度稳定不塌陷。
        val automaticDb = eqAutoPreampDb(boost)
        val gainDb = min(params.preampDb, automaticDb)
        preamp.setTarget(10f.pow(gainDb / 20f), rampFrames)
    }

    fun process(buf: FloatArray, frames: Int) {
        val samples = frames * channels
        val steadyWet = activeMix.isSettledAt(1f)
        if (!steadyWet) {
            if (dryScratch.size < samples) dryScratch = FloatArray(samples)
            buf.copyInto(dryScratch, endIndex = samples)
        }
        val steadyPreamp = preamp.isSettled
        if (steadyPreamp && eq.isSteady) {
            val gain = preamp.next()
            var i = 0
            while (i < samples) {
                val sample = buf[i]
                val sanitized = if (sample.isFinite()) sample.coerceIn(-8f, 8f) else 0f
                buf[i] = if (gain == 1f) sanitized else sanitized * gain
                i++
            }
            eq.processSteady(buf, frames)
        } else {
            var index = 0
            repeat(frames) {
                val gain = preamp.next()
                for (ch in 0 until channels) {
                    val sample = buf[index + ch]
                    buf[index + ch] = (if (sample.isFinite()) sample.coerceIn(-8f, 8f) else 0f) * gain
                }
                eq.processFrame(buf, index)
                index += channels
            }
        }
        if (!fx.isNeutral) {
            fx.process(buf, frames)
        }
        // 无论用户是否启用更早介入的峰值保护，最终 PCM 都不应发生硬削顶。
        safety.process(buf, frames, channels, -0.1f)
        // 旁通或渐入淡出过渡期间混合原始 PCM；稳态湿声跳过无意义的干湿缓冲复制与 lerp
        if (!steadyWet) {
            var index = 0
            repeat(frames) {
                val mix = activeMix.next()
                for (ch in 0 until channels) {
                    val dry = dryScratch[index + ch].let { if (it.isFinite()) it else 0f }
                    buf[index + ch] = dry + (buf[index + ch] - dry) * mix
                }
                index += channels
            }
        }
        // 完全旁通后不会继续驱动释放包络；清掉旧状态，避免隔很久再开启时突然变小声。
        if (!needsProcessing) safety.reset()
    }

    fun reset() {
        eq.reset()
        fx.reset()
        preamp.reset(1f)
        activeMix.reset(0f)
        safety.reset()
        lastGains = null
        lastBassShelf = 0f
        lastTrebleShelf = 0f
        lastPeqBands = emptyList()
        eqBoostDb = 0f
    }
}

/** 两组滤波器交叉渐变，切预设或拖动滑杆/Tone 搁架时不在一个采样上突变系数。 */
private class SmoothedEqualizer(
    private val sampleRate: Int,
    private val channels: Int,
    private val rampFrames: Int
) {
    private var current = EqCascade(EQ_BAND_COUNT, channels)
    private var incoming = EqCascade(EQ_BAND_COUNT, channels)
    private var currentGains = FloatArray(EQ_BAND_COUNT)
    private var incomingGains = currentGains.copyOf()
    private var desiredGains = currentGains.copyOf()
    private var currentBassShelf = 0f
    private var currentTrebleShelf = 0f
    private var incomingBassShelf = 0f
    private var incomingTrebleShelf = 0f
    private var desiredBassShelf = 0f
    private var desiredTrebleShelf = 0f
    private var currentPeq: List<PeqBand> = emptyList()
    private var incomingPeq: List<PeqBand> = emptyList()
    private var desiredPeq: List<PeqBand> = emptyList()
    private var currentFlat = true
    private var incomingFlat = true
    private var remaining = 0

    init {
        current.design(EQ_CENTER_FREQS, currentGains, sampleRate, 0f, 0f, emptyList())
        incoming.design(EQ_CENTER_FREQS, incomingGains, sampleRate, 0f, 0f, emptyList())
    }

    val isNeutral: Boolean
        get() = remaining == 0 && currentFlat &&
            desiredGains.all { it == 0f } &&
            desiredBassShelf == 0f && desiredTrebleShelf == 0f &&
            desiredPeq.none { abs(it.gainDb) >= 1e-3f }

    val isSteady: Boolean
        get() = remaining == 0

    fun processSteady(buf: FloatArray, frames: Int) {
        if (!currentFlat) current.process(buf, frames)
    }

    fun setTarget(
        gains: FloatArray,
        bassShelfDb: Float = 0f,
        trebleShelfDb: Float = 0f,
        peqBands: List<PeqBand> = emptyList()
    ) {
        if (desiredGains.contentEquals(gains) &&
            desiredBassShelf == bassShelfDb &&
            desiredTrebleShelf == trebleShelfDb &&
            desiredPeq == peqBands
        ) return
        desiredGains = gains.copyOf()
        desiredBassShelf = bassShelfDb
        desiredTrebleShelf = trebleShelfDb
        desiredPeq = peqBands
        // 按住/松开 A-B 时允许正在进行的渐变原路返回，而不是先走到终点再折返。
        if (remaining > 0 &&
            desiredGains.contentEquals(currentGains) &&
            desiredBassShelf == currentBassShelf &&
            desiredTrebleShelf == currentTrebleShelf &&
            desiredPeq == currentPeq
        ) {
            if (remaining == rampFrames) {
                remaining = 0
            } else {
                val old = current
                current = incoming
                incoming = old
                val oldGains = currentGains
                currentGains = incomingGains
                incomingGains = oldGains
                val oldBass = currentBassShelf
                currentBassShelf = incomingBassShelf
                incomingBassShelf = oldBass
                val oldTreble = currentTrebleShelf
                currentTrebleShelf = incomingTrebleShelf
                incomingTrebleShelf = oldTreble
                val oldPeq = currentPeq
                currentPeq = incomingPeq
                incomingPeq = oldPeq
                val oldFlat = currentFlat
                currentFlat = incomingFlat
                incomingFlat = oldFlat
                remaining = rampFrames - remaining
            }
        }
        if (remaining == 0) startIfNeeded()
    }

    private fun startIfNeeded() {
        if (currentGains.contentEquals(desiredGains) &&
            currentBassShelf == desiredBassShelf &&
            currentTrebleShelf == desiredTrebleShelf &&
            currentPeq == desiredPeq
        ) return
        incomingGains = desiredGains.copyOf()
        incomingBassShelf = desiredBassShelf
        incomingTrebleShelf = desiredTrebleShelf
        incomingPeq = desiredPeq
        incomingFlat = incomingGains.all { it == 0f } &&
            incomingBassShelf == 0f && incomingTrebleShelf == 0f &&
            incomingPeq.none { abs(it.gainDb) >= 1e-3f }
        incoming.reset()
        incoming.design(EQ_CENTER_FREQS, incomingGains, sampleRate, incomingBassShelf, incomingTrebleShelf, incomingPeq)
        remaining = rampFrames
    }

    fun processFrame(buf: FloatArray, index: Int) {
        if (remaining == 0) {
            if (!currentFlat) {
                for (ch in 0 until channels) buf[index + ch] = current.processSample(buf[index + ch], ch)
            }
            return
        }
        val mix = (rampFrames - remaining + 1).toFloat() / rampFrames
        for (ch in 0 until channels) {
            val input = buf[index + ch]
            val a = if (currentFlat) input else current.processSample(input, ch)
            val b = if (incomingFlat) input else incoming.processSample(input, ch)
            buf[index + ch] = a + (b - a) * mix
        }
        remaining--
        if (remaining == 0) {
            val old = current
            current = incoming
            incoming = old
            currentGains = incomingGains
            currentBassShelf = incomingBassShelf
            currentTrebleShelf = incomingTrebleShelf
            currentPeq = incomingPeq
            currentFlat = incomingFlat
            startIfNeeded() // 拖动期间只追最新目标，不堆积过期曲线
        }
    }

    fun reset() {
        current.reset()
        incoming.reset()
        currentGains = FloatArray(EQ_BAND_COUNT)
        incomingGains = currentGains.copyOf()
        desiredGains = currentGains.copyOf()
        currentBassShelf = 0f
        currentTrebleShelf = 0f
        incomingBassShelf = 0f
        incomingTrebleShelf = 0f
        desiredBassShelf = 0f
        desiredTrebleShelf = 0f
        currentPeq = emptyList()
        incomingPeq = emptyList()
        desiredPeq = emptyList()
        currentFlat = true
        incomingFlat = true
        current.design(EQ_CENTER_FREQS, currentGains, sampleRate, 0f, 0f)
        incoming.design(EQ_CENTER_FREQS, incomingGains, sampleRate, 0f, 0f)
        remaining = 0
    }
}

/** 逐采样线性渐变，不依赖 Media3 一次交来多少帧。 */
private class LinearRamp(initial: Float) {
    private var value = initial
    private var target = initial
    private var step = 0f
    private var remaining = 0

    fun setTarget(next: Float, frames: Int) {
        if (next == target) return
        target = next
        remaining = frames.coerceAtLeast(1)
        step = (target - value) / remaining
    }

    fun next(): Float {
        if (remaining > 0) {
            value += step
            remaining--
            if (remaining == 0) value = target
        }
        return value
    }

    val isSettled: Boolean get() = remaining == 0

    fun isSettledAt(expected: Float): Boolean = remaining == 0 && value == expected

    fun reset(initial: Float) {
        value = initial
        target = initial
        step = 0f
        remaining = 0
    }
}

/** 纯 Kotlin 效果链，供合并处理器与 JVM 信号测试共用。 */
@VisibleForTesting
internal class SoundFxDsp(private val sampleRate: Int, private val channels: Int) {
    private val bass = VirtualBass(sampleRate)
    private val ultraBass = UltraBassEngine(sampleRate, min(channels, 2))
    private val clarityExciter = ClarityExciter(sampleRate, min(channels, 2))
    private val tubeAmp = TubeAmpEngine(sampleRate, min(channels, 2))
    private val speakerHpf = DoubleBiquad(min(channels, 2))
    private val crossfeed = BinauralCrossfeed(sampleRate)
    private val imager = StereoImager(sampleRate)
    private val reverb = Freeverb(sampleRate, min(channels, 2))
    private val limiter = SoftLimiter(sampleRate)
    private val rampFrames = (sampleRate * 0.03f).toInt().coerceAtLeast(1)
    private val bassAmount = LinearRamp(0f)
    private val viperAmount = LinearRamp(0f)
    private val clarityAmount = LinearRamp(0f)
    private val tubeAmount = LinearRamp(0f)
    private val speakerHpfMix = LinearRamp(0f)
    private val crossfeedMix = LinearRamp(0f)
    private val wet = LinearRamp(0f)
    private val decay = LinearRamp(0.5f)
    private val width = LinearRamp(1f)
    private val gain = LinearRamp(1f)
    private val limiterMix = LinearRamp(0f)
    private val limiterThreshold = LinearRamp(10f.pow(-1f / 20f))
    private var target = SoundFxParams.NEUTRAL
    private var appliedHpfHz = -1f
    private var appliedViperFreq = -1f
    private var bassRunning = false
    private var viperRunning = false
    private var clarityRunning = false
    private var tubeRunning = false
    private var hpfRunning = false
    private var crossfeedRunning = false
    private var imagerRunning = false
    private var reverbRunning = false
    private var limiterRunning = false

    val isNeutral: Boolean
        get() = target.isNeutral &&
            bassAmount.isSettledAt(0f) &&
            viperAmount.isSettledAt(0f) &&
            clarityAmount.isSettledAt(0f) &&
            tubeAmount.isSettledAt(0f) &&
            speakerHpfMix.isSettledAt(0f) &&
            crossfeedMix.isSettledAt(0f) &&
            wet.isSettledAt(0f) &&
            width.isSettledAt(1f) &&
            gain.isSettledAt(1f) &&
            limiterMix.isSettledAt(0f)

    fun setTarget(p: SoundFxParams) {
        target = p.clamp()
        bassAmount.setTarget(target.virtualBass, rampFrames)
        viperAmount.setTarget(target.viperBass, rampFrames)
        clarityAmount.setTarget(target.clarity, rampFrames)
        tubeAmount.setTarget(target.tubeDrive, rampFrames)
        if (target.viperBass > 0f && target.viperBassFreqHz != appliedViperFreq) {
            appliedViperFreq = target.viperBassFreqHz
            ultraBass.configure(appliedViperFreq.toDouble())
        }
        val hpfHz = target.speakerHpfHz
        speakerHpfMix.setTarget(if (hpfHz >= 20f) 1f else 0f, rampFrames)
        if (hpfHz >= 20f && hpfHz != appliedHpfHz) {
            appliedHpfHz = hpfHz
            speakerHpf.setCoeffs(BiquadDesign.highPass(hpfHz.toDouble(), sampleRate))
        }
        crossfeedMix.setTarget(target.crossfeed, rampFrames)
        wet.setTarget(target.reverbWet, rampFrames)
        decay.setTarget(target.reverbDecay, rampFrames)
        width.setTarget(target.stereoWidth, rampFrames)
        gain.setTarget(10f.pow(target.preampDb / 20f), rampFrames)
        limiterMix.setTarget(if (target.limiter) 1f else 0f, rampFrames)
        limiterThreshold.setTarget(10f.pow(target.limiterThresholdDb / 20f), rampFrames)
    }

    private val isSteady: Boolean
        get() = bassAmount.isSettled &&
            viperAmount.isSettled &&
            clarityAmount.isSettled &&
            tubeAmount.isSettled &&
            speakerHpfMix.isSettled &&
            crossfeedMix.isSettled &&
            wet.isSettled &&
            decay.isSettled &&
            width.isSettled &&
            gain.isSettled &&
            limiterMix.isSettled &&
            limiterThreshold.isSettled

    fun process(buf: FloatArray, frames: Int) {
        if (isSteady) {
            processSteady(buf, frames)
            return
        }
        var index = 0
        val vMode = target.viperBassMode
        val tMode = target.tubeMode
        repeat(frames) {
            val g = gain.next()
            val bassValue = bassAmount.next()
            val viperValue = viperAmount.next()
            val clarityValue = clarityAmount.next()
            val tubeValue = tubeAmount.next()
            val hpfMix = speakerHpfMix.next()
            val cfValue = crossfeedMix.next()
            val widthValue = width.next()
            val wetValue = wet.next()
            val decayValue = decay.next()
            val limitMix = limiterMix.next()
            val threshold = limiterThreshold.next()
            for (ch in 0 until channels) buf[index + ch] *= g

            // 空间与谐波效果只处理单/双声道；多声道仍保留 EQ 与峰值保护。
            if (channels <= 2) {
                val preHpfMono = if (channels == 2) (buf[index] + buf[index + 1]) * 0.5f else buf[index]
                if (viperValue > 0f) {
                    ultraBass.processFrame(buf, index, channels, viperValue, vMode)
                    viperRunning = true
                } else if (viperRunning) {
                    ultraBass.reset()
                    appliedViperFreq = -1f
                    viperRunning = false
                }
                if (hpfMix > 0f) {
                    for (ch in 0 until channels) {
                        val dry = buf[index + ch]
                        val filtered = speakerHpf.processSample(dry.toDouble(), ch).toFloat()
                        buf[index + ch] = dry + (filtered - dry) * hpfMix
                    }
                    hpfRunning = true
                } else if (hpfRunning) {
                    speakerHpf.reset()
                    appliedHpfHz = -1f
                    hpfRunning = false
                }
                if (bassValue > 0f) {
                    val add = bass.processMonoSample(preHpfMono, bassValue)
                    buf[index] += add
                    if (channels == 2) buf[index + 1] += add
                    bassRunning = true
                } else if (bassRunning) {
                    bass.reset()
                    bassRunning = false
                }
                if (clarityValue > 0f) {
                    clarityExciter.processFrame(buf, index, channels, clarityValue)
                    clarityRunning = true
                } else if (clarityRunning) {
                    clarityExciter.reset()
                    clarityRunning = false
                }
                if (tubeValue > 0f) {
                    tubeAmp.processFrame(buf, index, channels, tubeValue, tMode)
                    tubeRunning = true
                } else if (tubeRunning) {
                    tubeAmp.reset()
                    tubeRunning = false
                }
                if (channels == 2) {
                    if (cfValue > 0f) {
                        crossfeed.processFrame(buf, index, cfValue)
                        crossfeedRunning = true
                    } else if (crossfeedRunning) {
                        crossfeed.reset()
                        crossfeedRunning = false
                    }
                    if (abs(widthValue - 1f) > 1e-4f) {
                        imager.processFrame(buf, index, widthValue)
                        imagerRunning = true
                    } else if (imagerRunning) {
                        imager.reset()
                        imagerRunning = false
                    }
                }
                if (wetValue > 0f) {
                    reverb.processFrame(buf, index, channels, wetValue, decayValue)
                    reverbRunning = true
                } else if (reverbRunning) {
                    reverb.reset()
                    reverbRunning = false
                }
            }
            if (limitMix > 0f) {
                limiter.processFrame(buf, index, channels, threshold, limitMix)
                limiterRunning = true
            } else if (limiterRunning) {
                limiter.reset()
                limiterRunning = false
            }
            index += channels
        }
    }

    /**
     * 稳态分块快路径（所有 11 路平滑参数已收敛，听歌期间 >99.9% 的音频块走这里）：
     * - 将参数提到采样循环外，彻底消除逐采样 11 次 LinearRamp.next() 与 8 路功能分支；
     * - 按与逐采样路径完全一致的处理顺序仅执行当前开启的模块，音质 100% 比特级一致。
     */
    private fun processSteady(buf: FloatArray, frames: Int) {
        if (frames <= 0) return
        val g = gain.next()
        val bassValue = bassAmount.next()
        val viperValue = viperAmount.next()
        val clarityValue = clarityAmount.next()
        val tubeValue = tubeAmount.next()
        val hpfMix = speakerHpfMix.next()
        val cfValue = crossfeedMix.next()
        val widthValue = width.next()
        val wetValue = wet.next()
        val decayValue = decay.next()
        val limitMix = limiterMix.next()
        val threshold = limiterThreshold.next()
        val vMode = target.viperBassMode
        val tMode = target.tubeMode
        val samples = frames * channels

        // 1) 前置增益（1.0 时直接跳过）
        if (g != 1f) {
            var i = 0
            while (i < samples) {
                buf[i] *= g
                i++
            }
        }

        // 2) 单/双声道空间与谐波模块：未开启模块零循环开销，仅按需清一次状态
        if (channels <= 2) {
            // 当 UltraBass 与 VirtualBass/HPF 同时开启时，与逐采样路径保持严格一致：
            // VirtualBass 必须采集进入 UltraBass 与 HPF 之前的干净原始单声道信号，避免二次互调失真。
            if (viperValue > 0f && (hpfMix > 0f || bassValue > 0f)) {
                val fullHpf = hpfMix >= 1f - 1e-6f
                var idx = 0
                repeat(frames) {
                    val preMono = if (channels == 2) (buf[idx] + buf[idx + 1]) * 0.5f else buf[idx]
                    ultraBass.processFrame(buf, idx, channels, viperValue, vMode)
                    if (hpfMix > 0f) {
                        for (ch in 0 until channels) {
                            val dry = buf[idx + ch]
                            val filtered = speakerHpf.processSample(dry.toDouble(), ch).toFloat()
                            buf[idx + ch] = if (fullHpf) filtered else dry + (filtered - dry) * hpfMix
                        }
                    }
                    if (bassValue > 0f) {
                        val add = bass.processMonoSample(preMono, bassValue)
                        buf[idx] += add
                        if (channels == 2) buf[idx + 1] += add
                    }
                    idx += channels
                }
                viperRunning = true
                if (hpfMix > 0f) {
                    hpfRunning = true
                } else if (hpfRunning) {
                    speakerHpf.reset()
                    appliedHpfHz = -1f
                    hpfRunning = false
                }
                if (bassValue > 0f) {
                    bassRunning = true
                } else if (bassRunning) {
                    bass.reset()
                    bassRunning = false
                }
            } else {
                if (viperValue > 0f) {
                    var idx = 0
                    repeat(frames) {
                        ultraBass.processFrame(buf, idx, channels, viperValue, vMode)
                        idx += channels
                    }
                    viperRunning = true
                } else if (viperRunning) {
                    ultraBass.reset()
                    appliedViperFreq = -1f
                    viperRunning = false
                }

                if (hpfMix > 0f && bassValue > 0f) {
                    // 保持与逐采样路径完全一致：高通前采样 preHpfMono → 高通滤波 → 叠加虚拟低音谐波
                    val fullHpf = hpfMix >= 1f - 1e-6f
                    var idx = 0
                    if (channels == 2) {
                        repeat(frames) {
                            val dryL = buf[idx]
                            val dryR = buf[idx + 1]
                            val preHpfMono = (dryL + dryR) * 0.5f
                            val fL = speakerHpf.processSample(dryL.toDouble(), 0).toFloat()
                            val fR = speakerHpf.processSample(dryR.toDouble(), 1).toFloat()
                            val add = bass.processMonoSample(preHpfMono, bassValue)
                            buf[idx] = (if (fullHpf) fL else dryL + (fL - dryL) * hpfMix) + add
                            buf[idx + 1] = (if (fullHpf) fR else dryR + (fR - dryR) * hpfMix) + add
                            idx += 2
                        }
                    } else {
                        repeat(frames) {
                            val dry = buf[idx]
                            val f = speakerHpf.processSample(dry.toDouble(), 0).toFloat()
                            val add = bass.processMonoSample(dry, bassValue)
                            buf[idx] = (if (fullHpf) f else dry + (f - dry) * hpfMix) + add
                            idx++
                        }
                    }
                    hpfRunning = true
                    bassRunning = true
                } else {
                    if (hpfMix > 0f) {
                        val fullHpf = hpfMix >= 1f - 1e-6f
                        var idx = 0
                        repeat(frames) {
                            for (ch in 0 until channels) {
                                val dry = buf[idx + ch]
                                val filtered = speakerHpf.processSample(dry.toDouble(), ch).toFloat()
                                buf[idx + ch] = if (fullHpf) filtered else dry + (filtered - dry) * hpfMix
                            }
                            idx += channels
                        }
                        hpfRunning = true
                    } else if (hpfRunning) {
                        speakerHpf.reset()
                        appliedHpfHz = -1f
                        hpfRunning = false
                    }
                    if (bassValue > 0f) {
                        var idx = 0
                        if (channels == 2) {
                            repeat(frames) {
                                val add = bass.processMonoSample((buf[idx] + buf[idx + 1]) * 0.5f, bassValue)
                                buf[idx] += add
                                buf[idx + 1] += add
                                idx += 2
                            }
                        } else {
                            repeat(frames) {
                                buf[idx] += bass.processMonoSample(buf[idx], bassValue)
                                idx++
                            }
                        }
                        bassRunning = true
                    } else if (bassRunning) {
                        bass.reset()
                        bassRunning = false
                    }
                }
            }

            if (clarityValue > 0f) {
                var idx = 0
                repeat(frames) {
                    clarityExciter.processFrame(buf, idx, channels, clarityValue)
                    idx += channels
                }
                clarityRunning = true
            } else if (clarityRunning) {
                clarityExciter.reset()
                clarityRunning = false
            }

            if (tubeValue > 0f) {
                var idx = 0
                repeat(frames) {
                    tubeAmp.processFrame(buf, idx, channels, tubeValue, tMode)
                    idx += channels
                }
                tubeRunning = true
            } else if (tubeRunning) {
                tubeAmp.reset()
                tubeRunning = false
            }

            if (channels == 2) {
                if (cfValue > 0f) {
                    var idx = 0
                    repeat(frames) {
                        crossfeed.processFrame(buf, idx, cfValue)
                        idx += 2
                    }
                    crossfeedRunning = true
                } else if (crossfeedRunning) {
                    crossfeed.reset()
                    crossfeedRunning = false
                }
                if (abs(widthValue - 1f) > 1e-4f) {
                    var idx = 0
                    repeat(frames) {
                        imager.processFrame(buf, idx, widthValue)
                        idx += 2
                    }
                    imagerRunning = true
                } else if (imagerRunning) {
                    imager.reset()
                    imagerRunning = false
                }
            }

            if (wetValue > 0f) {
                reverb.process(buf, frames, channels, wetValue, decayValue)
                reverbRunning = true
            } else if (reverbRunning) {
                reverb.reset()
                reverbRunning = false
            }
        }

        // 3) 内置峰值保护限幅器
        if (limitMix > 0f) {
            var idx = 0
            repeat(frames) {
                limiter.processFrame(buf, idx, channels, threshold, limitMix)
                idx += channels
            }
            limiterRunning = true
        } else if (limiterRunning) {
            limiter.reset()
            limiterRunning = false
        }
    }

    fun reset() {
        bass.reset()
        ultraBass.reset()
        clarityExciter.reset()
        tubeAmp.reset()
        speakerHpf.reset()
        crossfeed.reset()
        imager.reset()
        reverb.reset()
        limiter.reset()
        bassAmount.reset(0f)
        viperAmount.reset(0f)
        clarityAmount.reset(0f)
        tubeAmount.reset(0f)
        speakerHpfMix.reset(0f)
        crossfeedMix.reset(0f)
        wet.reset(0f)
        decay.reset(0.5f)
        width.reset(1f)
        gain.reset(1f)
        limiterMix.reset(0f)
        limiterThreshold.reset(10f.pow(-1f / 20f))
        target = SoundFxParams.NEUTRAL
        appliedHpfHz = -1f
        appliedViperFreq = -1f
        bassRunning = false
        viperRunning = false
        clarityRunning = false
        tubeRunning = false
        hpfRunning = false
        crossfeedRunning = false
        imagerRunning = false
        reverbRunning = false
        limiterRunning = false
    }
}

/**
 * 旗舰级超重低音引擎（LR4 4 阶相位对齐分频 + 低频独立动态压缩与瞬态塑形 + 施密特滞回锁相次谐波）：
 *
 * 彻底解决传统“并行低通叠加”的三大通病（相位抵消掏空鼓点、低频巨峰踩死全局限幅导致人声抽吸、轰头拖尾）：
 * 1. **Linkwitz-Riley 4 阶（LR4）精确分频**：把信号拆分为严格同相的 `Low` 与 `MidHigh` 两路，
 *    分频点重合幅度严格为 0 dB，彻底消除 90~130 Hz 胸口鼓点区的反相抵消；
 * 2. **仅在 `Low` 支路执行增强 + 专属动态限幅**：中高频人声 `MidHigh` 100% 隔离不受低频峰值拖累，
 *    底鼓再猛也绝不把人声压小；
 * 3. **平滑瞬态弹性塑形（Transient Shaper）**：4 ms 柔顺起音包络 vs 210 ms 慢包络强化鼓点弹性、
 *    避免过冲尖刺冲顶限幅器，做到“拳拳到肉、收放干脆”；
 * 4. **三种专业低音风味（4 阶带限谐波，杜绝高频毛刺与互调失真）**：
 *    - 0 自然醇厚：纯 2 次偶次谐波（无奇次毛刺，4 阶 68~195 Hz 严格带限）+ 柔和弹性下潜；
 *    - 1 蝰蛇动感：Pultec 式宽润中心聚焦 + 紧致鼓点弹性 + 4 阶带限纯偶次与微饱和轮廓，澎湃不刺耳；
 *    - 2 深潜低音炮：施密特滞回锁相二分频（f/2）+ 2.5 ms 边沿柔化 + 4 阶 58~82 Hz 深度低通，纯正影院级正弦次低频；
 * 5. **轻柔 230 Hz 清浊微调（仅 -0.8 dB）**：疏通上沿微浊的同时完整保留男声与原声乐器胸腔暖度，杜绝干冷 V 型听感。
 */
@VisibleForTesting
internal class UltraBassEngine(private val sampleRate: Int, channels: Int) {
    private val chCount = channels.coerceIn(1, 2)

    // LR4 4 阶相位对齐分频器（两级 Butterworth Q=0.7071 串联，Low + MidHigh 严格同相且幅度平坦）
    private val xoverLp1 = DoubleBiquad(chCount)
    private val xoverLp2 = DoubleBiquad(chCount)
    private val xoverHp1 = DoubleBiquad(chCount)
    private val xoverHp2 = DoubleBiquad(chCount)

    // Low 支路专用线性滤波：24 Hz 超次声安全高通 + Pultec 式宽润音乐性聚焦（+3.6 dB, Q=0.90）
    private val subsonicHpf = DoubleBiquad(1).apply {
        setCoeffs(BiquadDesign.highPass(24.0, sampleRate, BUTTERWORTH_Q))
    }
    private val subFocusPeak = DoubleBiquad(1)

    // 4 阶心理声学谐波带通（68~195 Hz，-24 dB/oct 陡峭滚降，确保所有非线性谐波绝不泄漏到中高频产生刺耳毛刺）
    private val harmHpf = DoubleBiquad(1).apply {
        setCoeffs(BiquadDesign.highPass(68.0, sampleRate, BUTTERWORTH_Q))
    }
    private val harmLpf1 = DoubleBiquad(1).apply {
        setCoeffs(BiquadDesign.lowPass(195.0, sampleRate, BUTTERWORTH_Q))
    }
    private val harmLpf2 = DoubleBiquad(1).apply {
        setCoeffs(BiquadDesign.lowPass(195.0, sampleRate, BUTTERWORTH_Q))
    }

    // Mode 2 深潜低音炮：窄带基频提取 + 4 阶陡峭次谐波纯化低通（消除方波 3f/5f 杂音）
    private val octDriverHpf = DoubleBiquad(1).apply {
        setCoeffs(BiquadDesign.highPass(52.0, sampleRate, BUTTERWORTH_Q))
    }
    private val octDriverLpf = DoubleBiquad(1).apply {
        setCoeffs(BiquadDesign.lowPass(115.0, sampleRate, BUTTERWORTH_Q))
    }
    private val subOctLpf1 = DoubleBiquad(1)
    private val subOctLpf2 = DoubleBiquad(1)
    private val subOctHpf = DoubleBiquad(1).apply {
        setCoeffs(BiquadDesign.highPass(26.0, sampleRate, BUTTERWORTH_Q))
    }

    // MidHigh 支路极温和清浊（-0.8 dB @ 230 Hz，避免与前台 250 Hz EQ 双重挖空导致声音单薄发刺）
    private val antiMudEq = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.peaking(230.0, -0.8, sampleRate, 1.15))
    }

    // 瞬态塑形、低频专属动态压缩与方波边沿柔化系数
    private val fastAttack = 1.0 - exp(-1.0 / (sampleRate * 0.0040).coerceAtLeast(1.0))
    private val fastRelease = 1.0 - exp(-1.0 / (sampleRate * 0.060).coerceAtLeast(1.0))
    private val slowRelease = 1.0 - exp(-1.0 / (sampleRate * 0.210).coerceAtLeast(1.0))
    private val compAttack = 1.0 - exp(-1.0 / (sampleRate * 0.0035).coerceAtLeast(1.0))
    private val compRelease = 1.0 - exp(-1.0 / (sampleRate * 0.105).coerceAtLeast(1.0))
    private val octAttack = 1.0 - exp(-1.0 / (sampleRate * 0.0045).coerceAtLeast(1.0))
    private val octRelease = 1.0 - exp(-1.0 / (sampleRate * 0.085).coerceAtLeast(1.0))
    private val octSlew = 1.0 - exp(-1.0 / (sampleRate * 0.0025).coerceAtLeast(1.0))
    private val dcAlpha = 1.0 - exp(-2.0 * PI * 18.0 / sampleRate.coerceAtLeast(1))

    private var envFast = 0.0
    private var envSlow = 0.0
    private var lowCompEnv = 0.0
    private var harmSqDc = 0.0

    // Mode 2 施密特滞回锁相与边沿柔化状态
    private var octEnv = 0.0
    private var octSchmittHigh = false
    private var octSign = 1.0
    private var octSignSmooth = 1.0

    init {
        configure(52.0)
    }

    fun configure(freqHz: Double) {
        val f = freqHz.coerceIn(35.0, 95.0)
        val xover = (f * 2.25).coerceIn(105.0, 165.0)
        val lpCoeffs = BiquadDesign.lowPass(xover, sampleRate, BUTTERWORTH_Q)
        val hpCoeffs = BiquadDesign.highPass(xover, sampleRate, BUTTERWORTH_Q)
        xoverLp1.setCoeffs(lpCoeffs)
        xoverLp2.setCoeffs(lpCoeffs)
        xoverHp1.setCoeffs(hpCoeffs)
        xoverHp2.setCoeffs(hpCoeffs)
        // +3.6 dB 宽润音乐性聚焦（Q=0.90）：浑厚深沉且不发嗡，给动态和人声留足余量
        subFocusPeak.setCoeffs(BiquadDesign.peaking(f, 3.6, sampleRate, 0.90))
        // Mode 2 4 阶次谐波低通跟随中心频点（58~82 Hz），把方波翻转彻底纯化为圆润正弦潜震
        val subCutoff = (f * 1.48).coerceIn(58.0, 82.0)
        val subLpCoeffs = BiquadDesign.lowPass(subCutoff, sampleRate, BUTTERWORTH_Q)
        subOctLpf1.setCoeffs(subLpCoeffs)
        subOctLpf2.setCoeffs(subLpCoeffs)
    }

    fun processFrame(buf: FloatArray, index: Int, frameChannels: Int, amount: Float, mode: Int) {
        val amt = amount.coerceIn(0f, 1f).toDouble()
        if (amt <= 0.0) return
        val nCh = min(frameChannels, chCount)

        // 1) LR4 4 阶相位对齐分频：左右声道独立拆分，完美保留原始声像且 0 dB 平坦重构
        val dry0 = buf[index].toDouble()
        val low0 = xoverLp2.processSample(xoverLp1.processSample(dry0, 0), 0)
        val hi0 = xoverHp2.processSample(xoverHp1.processSample(dry0, 0), 0)

        val low1: Double
        val hi1: Double
        if (nCh == 2) {
            val dry1 = buf[index + 1].toDouble()
            low1 = xoverLp2.processSample(xoverLp1.processSample(dry1, 1), 1)
            hi1 = xoverHp2.processSample(xoverHp1.processSample(dry1, 1), 1)
        } else {
            low1 = low0
            hi1 = hi0
        }

        // 2) 提取单声道低频基干（低音锚定中心不发飘，同时保留立体声 Low 侧向差值）
        val lowMono = if (nCh == 2) (low0 + low1) * 0.5 else low0
        val lowSide = if (nCh == 2) (low0 - low1) * 0.5 else 0.0

        val cleanSub = subsonicHpf.processSample(lowMono, 0)
        val focused = subFocusPeak.processSample(cleanSub, 0)

        // 3) 平滑双包络瞬态塑形：强化底鼓弹性与下潜体感，不产生尖锐调制边带
        val mag = abs(focused)
        envFast += (mag - envFast) * (if (mag > envFast) fastAttack else fastRelease)
        envSlow += (mag - envSlow) * (if (mag > envSlow) fastAttack else slowRelease)
        val transientPunch = (envFast - envSlow).coerceIn(0.0, 0.32)

        // 4) 三种风味并行架构：线性基频（保持 LR4 相位连贯、零失真）+ 4 阶严格带限谐波/次谐波（零中高频毛刺泄漏）
        val linearLow: Double
        var bandLimitedHarm = 0.0
        when (mode) {
            // 1: 蝰蛇动感 — 扎实下潜 + 紧致鼓点弹性 + 4 阶带限纯 2 次偶次谐波与丝滑微饱和
            1 -> {
                val boost = 1.0 + amt * (0.40 + transientPunch * 1.40)
                linearLow = focused * boost
                val norm = envFast + 0.05
                val xn = (cleanSub / norm).coerceIn(-1.25, 1.25)
                val xnSq = xn * xn
                harmSqDc += dcAlpha * (xnSq - harmSqDc)
                val pureH2 = (xnSq - harmSqDc) * envFast * 0.28
                val warmSatDelta = (tanh(cleanSub * (1.15 + amt * 0.35)) - cleanSub) * 0.32
                val rawHarm = pureH2 + warmSatDelta
                val hpHarm = harmHpf.processSample(rawHarm, 0)
                bandLimitedHarm = harmLpf2.processSample(harmLpf1.processSample(hpHarm, 0), 0) * amt
            }
            // 2: 深潜低音炮 — 施密特滞回锁相二分频（f/2）+ 边沿柔化 + 4 阶深度低通纯化
            2 -> {
                val driver = octDriverLpf.processSample(octDriverHpf.processSample(cleanSub, 0), 0)
                val dMag = abs(driver)
                octEnv += (dMag - octEnv) * (if (dMag > octEnv) octAttack else octRelease)
                val hyst = max(0.012, octEnv * 0.18)
                if (!octSchmittHigh && driver > hyst) {
                    octSchmittHigh = true
                    octSign = -octSign
                } else if (octSchmittHigh && driver < -hyst) {
                    octSchmittHigh = false
                }
                octSignSmooth += (octSign - octSignSmooth) * octSlew
                val gate = (octEnv / (octEnv + 0.015)).let { it * it }
                val rawSub = octSignSmooth * octEnv * gate * 0.96
                val subLp = subOctLpf2.processSample(subOctLpf1.processSample(rawSub, 0), 0)
                bandLimitedHarm = subOctHpf.processSample(subLp, 0) * (0.98 * amt)
                val boost = 1.0 + amt * (0.28 + transientPunch * 1.05)
                linearLow = focused * boost
            }
            // 0: 自然醇厚 — 纯 2 次偶次谐波润泽（4 阶 68~195 Hz 严格带限）+ 柔和弹性下潜
            else -> {
                val boost = 1.0 + amt * (0.30 + transientPunch * 0.95)
                linearLow = focused * boost
                val norm = envFast + 0.05
                val xn = (cleanSub / norm).coerceIn(-1.25, 1.25)
                val xnSq = xn * xn
                harmSqDc += dcAlpha * (xnSq - harmSqDc)
                val pureH2 = (xnSq - harmSqDc) * envFast * 0.24
                val hpHarm = harmHpf.processSample(pureH2, 0)
                bandLimitedHarm = harmLpf2.processSample(harmLpf1.processSample(hpHarm, 0), 0) * amt
            }
        }

        // 5) 低频支路专属软拐点动态压缩：确保低音能量充沛饱满的同时绝不顶死全局 SoftLimiter 产生高频互调失真
        val shapedMag = abs(linearLow)
        lowCompEnv += (shapedMag - lowCompEnv) * (if (shapedMag > lowCompEnv) compAttack else compRelease)
        val compGain = if (lowCompEnv > LOW_COMP_THRESH) {
            val over = lowCompEnv / LOW_COMP_THRESH
            over.pow(-0.62)
        } else {
            1.0
        }
        val controlledLinear = linearLow * compGain
        val controlledLow = softCeiling(controlledLinear + bandLimitedHarm, LOW_SOFT_CEIL)

        // 干湿按 amt 平滑混合（amt 趋近 0 时严格回归 LR4 原生低频，零跳变）
        val finalLowMono = lowMono + (controlledLow - lowMono) * amt

        // 6) MidHigh 支路轻柔 230 Hz 清浊，随后与相位对齐的 Low 支路无缝合并
        val mudMix = (amt * 0.75).coerceIn(0.0, 1.0)
        val hiClean0 = antiMudEq.processSample(hi0, 0)
        val finalHi0 = hi0 + (hiClean0 - hi0) * mudMix
        buf[index] = (finalHi0 + finalLowMono + lowSide).toFloat()

        if (nCh == 2) {
            val hiClean1 = antiMudEq.processSample(hi1, 1)
            val finalHi1 = hi1 + (hiClean1 - hi1) * mudMix
            buf[index + 1] = (finalHi1 + finalLowMono - lowSide).toFloat()
        }
    }

    private fun softCeiling(x: Double, ceil: Double): Double {
        val ax = abs(x)
        val knee = ceil * 0.84
        if (ax <= knee) return x
        val room = ceil - knee
        val mag = knee + room * tanh((ax - knee) / room)
        return if (x >= 0.0) mag else -mag
    }

    fun reset() {
        xoverLp1.reset()
        xoverLp2.reset()
        xoverHp1.reset()
        xoverHp2.reset()
        subsonicHpf.reset()
        subFocusPeak.reset()
        harmHpf.reset()
        harmLpf1.reset()
        harmLpf2.reset()
        octDriverHpf.reset()
        octDriverLpf.reset()
        subOctLpf1.reset()
        subOctLpf2.reset()
        subOctHpf.reset()
        antiMudEq.reset()
        envFast = 0.0
        envSlow = 0.0
        lowCompEnv = 0.0
        harmSqDc = 0.0
        octEnv = 0.0
        octSchmittHigh = false
        octSign = 1.0
        octSignSmooth = 1.0
    }

    private companion object {
        const val BUTTERWORTH_Q = 0.7071067811865476
        const val LOW_COMP_THRESH = 0.42
        const val LOW_SOFT_CEIL = 0.76
    }
}

/**
 * 旗舰级高频明晰度与动态去齿音引擎（LR4 相位对齐分频 + 零混叠偶次空气泛音 + Dynamic De-Esser）：
 *
 * 彻底告别传统高频裸 `tanh` 导致的数码混叠毛刺与并行高通相位涂抹：
 * 1. **LR4 3.6 kHz 相位对齐分频**：将输入无损拆分为 `Body`（<3.6 kHz 人声主干与 2~3.5 kHz 听觉敏感区 100% 原样透传）
 *    与 `Air`（>3.6 kHz 乐器质感与极高频空气泛音），合并时零相位抵消；
 * 2. **瞬态微动态清晰度（Micro-Transient Clarity）**：1.2 ms 快起瞬态追踪，温和托起被淹没的
 *    吉他拨弦、钢琴触键与镲片空气细节，宛如“揭开一层薄纱”；
 * 3. **零混叠高空偶次空气映射**：仅从 3.6 kHz 安全频带提取极轻量的平方偶次泛音并高通至 6.8 kHz 以上
 *    （严格避开 4 kHz 人耳刺耳区，远低于奈奎斯特频率，100% 零混叠），丝滑透亮无滋滋毛刺；
 * 4. **7.2 kHz 宽带动态去齿音（Dynamic De-Esser）**：覆盖 5.5~9.5 kHz 人声齿音与亮镲尖峰，
 *    平时 0 dB 无损透亮，仅在齿音或刺耳尖峰爆发瞬间自动柔化衰减，高解析且久听不累。
 */
@VisibleForTesting
internal class ClarityExciter(sampleRate: Int, channels: Int) {
    private val chCount = channels.coerceIn(1, 2)

    // LR4 3.6 kHz 相位对齐分频：保护 200~3500 Hz 人声主干与中高频敏感区不被过度刺激
    private val splitLp1 = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.lowPass(3600.0, sampleRate, BUTTERWORTH_Q))
    }
    private val splitLp2 = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.lowPass(3600.0, sampleRate, BUTTERWORTH_Q))
    }
    private val splitHp1 = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.highPass(3600.0, sampleRate, BUTTERWORTH_Q))
    }
    private val splitHp2 = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.highPass(3600.0, sampleRate, BUTTERWORTH_Q))
    }

    // 零混叠高空偶次空气映射（3.6 kHz 带通 → 平方 → 6.8 kHz 高通，严格避开 3.5~6.5 kHz 刺耳咬字区）
    private val harmonicSourceBp = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.bandPass(3600.0, sampleRate, 1.35))
    }
    private val harmonicAirHpf = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.highPass(6800.0, sampleRate, BUTTERWORTH_Q))
    }

    // 动态去齿音与高频柔化侧链（7.2 kHz Q=1.6 覆盖 5.5~9.5 kHz 齿音与尖刺镲片区）
    private val sibBandBp = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.bandPass(7200.0, sampleRate, 1.6))
    }

    private val fastAttack = 1.0 - exp(-1.0 / (sampleRate * 0.0012).coerceAtLeast(1.0))
    private val fastRelease = 1.0 - exp(-1.0 / (sampleRate * 0.025).coerceAtLeast(1.0))
    private val slowRelease = 1.0 - exp(-1.0 / (sampleRate * 0.075).coerceAtLeast(1.0))
    private val deEssAttack = 1.0 - exp(-1.0 / (sampleRate * 0.0015).coerceAtLeast(1.0))
    private val deEssRelease = 1.0 - exp(-1.0 / (sampleRate * 0.038).coerceAtLeast(1.0))
    private val dcAlpha = 1.0 - exp(-2.0 * PI * 30.0 / sampleRate.coerceAtLeast(1))

    private val envFast = DoubleArray(chCount)
    private val envSlow = DoubleArray(chCount)
    private val sibEnv = DoubleArray(chCount)
    private val airEnv = DoubleArray(chCount)
    private val harmDc = DoubleArray(chCount)

    fun processFrame(buf: FloatArray, index: Int, frameChannels: Int, amount: Float) {
        val amt = amount.coerceIn(0f, 1f).toDouble()
        if (amt <= 0.0) return
        val nCh = min(frameChannels, chCount)

        for (ch in 0 until nCh) {
            val dry = buf[index + ch].toDouble()

            // 1) LR4 3.6 kHz 分频：Body 100% 保持原味，仅精致雕琢高空 Air 频段
            val body = splitLp2.processSample(splitLp1.processSample(dry, ch), ch)
            val air = splitHp2.processSample(splitHp1.processSample(dry, ch), ch)

            // 2) 高频微瞬态清晰度追踪
            val airMag = abs(air)
            envFast[ch] += (airMag - envFast[ch]) * (if (airMag > envFast[ch]) fastAttack else fastRelease)
            envSlow[ch] += (airMag - envSlow[ch]) * (if (airMag > envSlow[ch]) fastAttack else slowRelease)
            val microTransient = (envFast[ch] - envSlow[ch]).coerceIn(0.0, 0.26)

            // 3) 动态去齿音（Dynamic De-Esser）：5.5~9.5 kHz 尖峰冒头时平滑柔化压低，最大约 -5.5 dB
            val sib = sibBandBp.processSample(air, ch)
            val sibMag = abs(sib)
            sibEnv[ch] += (sibMag - sibEnv[ch]) * (if (sibMag > sibEnv[ch]) deEssAttack else deEssRelease)
            airEnv[ch] += (airMag - airEnv[ch]) * (if (airMag > airEnv[ch]) deEssAttack else deEssRelease)
            val sibRatio = sibEnv[ch] / (airEnv[ch] + 0.015)
            val excessSib = (sibRatio - 0.36).coerceAtLeast(0.0)
            val sibCut = (excessSib * 1.18).coerceIn(0.0, 0.48) * amt
            val smoothAir = air - sib * sibCut

            // 4) 零混叠高空偶次空气泛音（>6.8 kHz 极轻量润泽空气感，绝不堆叠 4 kHz 刺耳泛音）
            val midSrc = harmonicSourceBp.processSample(dry, ch)
            val sq = midSrc * midSrc
            harmDc[ch] += dcAlpha * (sq - harmDc[ch])
            val evenHarm = harmonicAirHpf.processSample((sq - harmDc[ch]) * 0.42, ch)

            // 5) 克制丝滑合成：柔和解析微提 + 微瞬态边缘清晰 + 极高频空气光泽
            val airGain = 1.0 + amt * (0.28 + microTransient * 0.85)
            val finalAir = smoothAir * airGain + evenHarm * (0.14 * amt)
            buf[index + ch] = (body + finalAir).toFloat()
        }
    }

    fun reset() {
        splitLp1.reset()
        splitLp2.reset()
        splitHp1.reset()
        splitHp2.reset()
        harmonicSourceBp.reset()
        harmonicAirHpf.reset()
        sibBandBp.reset()
        envFast.fill(0.0)
        envSlow.fill(0.0)
        sibEnv.fill(0.0)
        airEnv.fill(0.0)
        harmDc.fill(0.0)
    }

    private companion object {
        const val BUTTERWORTH_Q = 0.7071067811865476
    }
}

/**
 * 旗舰级电子管胆机物理建模引擎（64 位双精度 + 2× 抗混叠过采样 + 输出牛铁芯饱和 + 动态 Sag 呼吸感）：
 *
 * 1. **2× 抗混叠过采样（Oversampling）**：非线性 Waveshaper 运行在 2× 采样率下，经 2 阶 Butterworth
 *    抗混叠低通抽取回原采样率，彻底消除高频非线性折叠产生的数码毛刺；
 * 2. **双模式发烧电子管拓扑**：
 *    - Mode 0（300B 单端甲类直热三极管 SET）：非对称偏置软饱和（H2 偶次谐波主导）+ 柔和电源 Sag
 *      呼吸感 + 丝滑高频磨圆，外置 DAC 接耳塞时立去冷硬数码味、人声油润甜美；
 *    - Mode 1（KT88 经典大功率推挽胆机 Push-Pull）：对称推挽软饱和（柔和 H3 骨架密度 + 微量配对
 *      管偶次暖度）+ 输出牛深沉低频铁芯预加重，宏阔大气、动态威猛；
 * 3. **18 Hz 精确去直流高通（DC Blocker）**：100% 清除非对称波形的直流偏置，保护振膜与动态净空；
 * 4. **严格响度守恒**：驱动浓度变化时不靠放大音量骗耳朵，纯粹呈现模拟谐波光泽与空气厚度。
 */
@VisibleForTesting
internal class TubeAmpEngine(sampleRate: Int, channels: Int) {
    private val chCount = channels.coerceIn(1, 2)
    private val osRate = (sampleRate * 2).coerceAtLeast(16_000)

    // 2× 过采样抗混叠低通（截止频率 0.42 * sampleRate，保护 20 kHz 听觉带并强力抑制混叠）
    private val osDecimLpf = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.lowPass(sampleRate * 0.42, osRate, BUTTERWORTH_Q))
    }

    // 输出牛低频铁芯预加重（让低频自然更早进入温和磁饱和，增加厚润弹性而不污染人声）
    private val corePreShelf300B = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.lowShelf(145.0, 1.4, sampleRate, 0.70))
    }
    private val corePreShelfKt88 = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.lowShelf(130.0, 2.2, sampleRate, 0.72))
    }

    // 输出牛去直流高通（18 Hz 2 阶，彻底清除非对称饱和后的直流偏置）
    private val dcBlocker = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.highPass(18.0, sampleRate, BUTTERWORTH_Q))
    }

    // 输出牛极高频丝滑柔化（300B 磨圆数码锋芒；KT88 保持通透延伸）
    private val airSoften300B = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.highShelf(10_800.0, -1.8, sampleRate, 0.65))
    }
    private val airSoftenKt88 = DoubleBiquad(chCount).apply {
        setCoeffs(BiquadDesign.highShelf(13_500.0, -0.7, sampleRate, 0.65))
    }

    // 电子管电源 Sag 动态下垂包络（4 ms 快起 / 120 ms 宽松回弹）
    private val sagAttack = 1.0 - exp(-1.0 / (sampleRate * 0.004).coerceAtLeast(1.0))
    private val sagRelease = 1.0 - exp(-1.0 / (sampleRate * 0.120).coerceAtLeast(1.0))

    private val prevIn = DoubleArray(chCount)
    private var sagEnv = 0.0

    fun processFrame(buf: FloatArray, index: Int, frameChannels: Int, drive: Float, mode: Int) {
        val drv = drive.coerceIn(0f, 1f).toDouble()
        if (drv <= 0.0) return
        val nCh = min(frameChannels, chCount)

        // 1) 双声道联动供电 Sag 包络（真实胆机左右声道共用主电源牛，联动下垂更自然）
        var frameMag = 0.0
        for (ch in 0 until nCh) {
            val a = abs(buf[index + ch].toDouble())
            if (a > frameMag) frameMag = a
        }
        sagEnv += (frameMag - sagEnv) * (if (frameMag > sagEnv) sagAttack else sagRelease)
        val sagDepth = if (mode == 1) 0.15 * drv else 0.24 * drv
        val sagScale = 1.0 / (1.0 + sagEnv * sagDepth)

        // 2) 各声道 2× 过采样电子管物理建模
        for (ch in 0 until nCh) {
            val dry = buf[index + ch].toDouble()
            // 输出牛铁芯低频轻度预加重
            val preCore = if (mode == 1) {
                corePreShelfKt88.processSample(dry, ch)
            } else {
                corePreShelf300B.processSample(dry, ch)
            }
            val drivenIn = (dry + (preCore - dry) * (0.65 * drv)) * sagScale

            // 2× 线性插值上采样 → 非线性电子管 Waveshaper → 2× 抗混叠低通抽取
            val s0 = 0.5 * (prevIn[ch] + drivenIn)
            val s1 = drivenIn
            prevIn[ch] = drivenIn

            val w0 = shapeTube(s0, drv, mode)
            val w1 = shapeTube(s1, drv, mode)
            osDecimLpf.processSample(w0, ch)
            val decimated = osDecimLpf.processSample(w1, ch)

            // 18 Hz 去直流 + 输出牛高频丝滑柔化
            val dcClean = dcBlocker.processSample(decimated, ch)
            val softened = if (mode == 1) {
                airSoftenKt88.processSample(dcClean, ch)
            } else {
                airSoften300B.processSample(dcClean, ch)
            }
            val wet = dcClean + (softened - dcClean) * drv

            // 按 drv 平滑干湿融合（小值细腻 Hi-Fi 润色，中值浓郁复古，大值强力醇厚）
            val mix = (0.35 + 0.65 * drv).coerceIn(0.0, 1.0)
            buf[index + ch] = (dry + (wet - dry) * mix).toFloat()
        }
    }

    /**
     * 电子管转移函数（严格在 x=0 处小信号斜率为 1.0，保证响度守恒）：
     * - Mode 0 (300B SET): 非对称偏置 tanh(g*x + b)，产生丰富协和的 2 次偶次谐波 (H2)；
     * - Mode 1 (KT88 PP): 对称推挽软饱和 + 极轻配对管偶次暖度，产生高密度 3 次谐波 (H3) 与厚实骨架。
     */
    private fun shapeTube(x: Double, drv: Double, mode: Int): Double {
        return if (mode == 1) {
            // KT88 推挽：柔和对称软饱和 + 微量 5% 偶次暖润
            val g = 1.0 + drv * 1.15
            val asym = 0.06 * drv
            val gx = x * g
            val sym = tanh(gx) / g
            val even = asym * x * x
            (sym + even) * (1.0 + drv * 0.10)
        } else {
            // 300B 单端甲类：非对称栅极偏置曲线，H2 偶次谐波显著且顺滑无硬拐点
            val g = 1.0 + drv * 1.05
            val bias = 0.28 * drv
            val tb = tanh(bias)
            val slope = (1.0 - tb * tb) * g
            val y = (tanh(x * g + bias) - tb) / slope
            // 极温和偶次微补，保证低电平细节也带暖意
            y * (1.0 + drv * 0.06)
        }
    }

    fun reset() {
        osDecimLpf.reset()
        corePreShelf300B.reset()
        corePreShelfKt88.reset()
        dcBlocker.reset()
        airSoften300B.reset()
        airSoftenKt88.reset()
        prevIn.fill(0.0)
        sagEnv = 0.0
    }

    private companion object {
        const val BUTTERWORTH_Q = 0.7071067811865476
    }
}

/**
 * 虚拟低音（missing fundamental + 零直流漂移动态包络谐波合成）。
 *
 * 在消除多项式负向直流抽吸的前提下兼顾饱满下潜与小单元投影力：
 * 1. **64 位二阶 Butterworth 138 Hz 低通提取**：通带平坦（<100 Hz 零无谓衰减），
 *    同时把 1 kHz 人声干净隔离在低音激励链路之外；
 * 2. **归一化全波偶次 + Chebyshev 三次谐波合成**：按瞬时包络归一化基波，再用去均值的全波整流
 *    `abs(xn) - 2/π` 生成丰润 2f 温暖谐波、用 Chebyshev T3 `(4*xn² - 3)*xn` 生成 3f 弹性锤感（零基波残留），
 *    放宽峰值压缩系数 `0.18` 让鼓点瞬态力度直接透出；
 * 3. **64 位 74 Hz 二阶高通 + 295 Hz 二阶低通**：既严格切断直流与 50 Hz 以下无用共振，又完整保留
 *    75~115 Hz 决定"厚实感"的关键二次泛音，高通以上直到 295 Hz 的 3 次谐波也能帮外放清脆立住低音轮廓。
 */
@VisibleForTesting
internal class VirtualBass(sampleRate: Int) {
    private val inputLpf = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(138.0, sampleRate)) }
    private val outputHpf = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.highPass(74.0, sampleRate)) }
    private val outputLpf = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(295.0, sampleRate)) }
    private val envRelease = 1f - exp(-1f / (sampleRate * 0.025f).coerceAtLeast(1f))
    private var envelope = 0f

    fun process(buf: FloatArray, frames: Int, channels: Int, amount: Float) {
        if (amount <= 0f) return
        var i = 0
        repeat(frames) {
            processFrame(buf, i, channels, amount)
            i += channels
        }
    }

    fun processFrame(buf: FloatArray, i: Int, channels: Int, amount: Float) {
        val mono = if (channels == 2) (buf[i] + buf[i + 1]) * 0.5f else buf[i]
        val add = processMonoSample(mono, amount)
        buf[i] += add
        if (channels == 2) buf[i + 1] += add
    }

    internal fun processMonoSample(mono: Float, amount: Float): Float {
        val x = inputLpf.processSample(mono.toDouble(), 0).toFloat()
        val magnitude = abs(x)
        envelope = if (magnitude > envelope) {
            magnitude
        } else {
            envelope + (magnitude - envelope) * envRelease
        }
        val gate = (envelope / (envelope + 0.005f)).let { it * it }
        val norm = envelope.coerceAtLeast(1e-4f)
        val xn = (x / norm).coerceIn(-1.5f, 1.5f)
        val even = (abs(xn) - TWO_OVER_PI) * 0.50f
        val odd = ((4f * xn * xn - 3f) * xn) * 0.125f
        val envScale = (envelope / (1f + envelope * 0.22f)) * gate
        val harmonic = (even + odd) * envScale
        val cleaned = outputLpf.processSample(outputHpf.processSample(harmonic.toDouble(), 0), 0)
        return cleaned.toFloat() * amount
    }

    fun reset() {
        inputLpf.reset()
        outputHpf.reset()
        outputLpf.reset()
        envelope = 0f
    }

    private companion object {
        const val TWO_OVER_PI = 0.63661977f
    }
}

/**
 * 双耳交叉馈送（BS2B 物理头影串扰建模）：
 * 在模拟扬声器 30° 摆位的前提下，把对侧声道经过约 280 微秒声学时延与 700 Hz 头影低通后
 * 轻度馈入同侧耳朵，减轻耳机直灌导致的「头中效应」，同时保证居中单声道与高频空气感无损。
 */
@VisibleForTesting
internal class BinauralCrossfeed(sampleRate: Int) {
    private val delaySamples = (sampleRate * 0.00028f).roundToInt().coerceIn(1, 64)
    private val lpAlpha = 1f - exp(-2f * PI.toFloat() * 700f / sampleRate.coerceAtLeast(1))
    private val ringL = FloatArray(delaySamples)
    private val ringR = FloatArray(delaySamples)
    private var ringIdx = 0
    private var lpL = 0f
    private var lpR = 0f

    fun processFrame(buf: FloatArray, index: Int, amount: Float) {
        val dryL = buf[index]
        val dryR = buf[index + 1]
        val delayedL = ringL[ringIdx]
        val delayedR = ringR[ringIdx]
        ringL[ringIdx] = dryL
        ringR[ringIdx] = dryR
        ringIdx = if (ringIdx + 1 >= delaySamples) 0 else ringIdx + 1

        lpL += lpAlpha * (delayedL - lpL)
        lpR += lpAlpha * (delayedR - lpR)

        // 对正中人声（lpL == lpR）整体仅 +0.05*amount 极微变化，高频 (>1.5 kHz) 保持全透传
        val feed = 0.50f * amount.coerceIn(0f, 1f)
        buf[index] = dryL - 0.45f * feed * lpL + 0.55f * feed * lpR
        buf[index + 1] = dryR - 0.45f * feed * lpR + 0.55f * feed * lpL
    }

    fun reset() {
        ringL.fill(0f)
        ringR.fill(0f)
        ringIdx = 0
        lpL = 0f
        lpR = 0f
    }
}

/**
 * 双频段 M/S 立体声声像器。
 *
 * - 展宽（`width > 1`）时：采用二阶 Butterworth 210 Hz 低通锁定低频重心（50 Hz 鼓点与贝斯
 *   不再向两侧泄露而失去冲击力），高频泛音按适度比例舒展，中置人声能量保持 100% 守恒；
 * - 收窄（`width < 1`）时：线性收拢侧翼声像，`width == 0` 时完全合并为单声道。
 */
@VisibleForTesting
internal class StereoImager(sampleRate: Int) {
    private val sideLowpass = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(210.0, sampleRate)) }
    private val airLowpass = 1f - exp(-2f * PI.toFloat() * 2200f / sampleRate.coerceAtLeast(1))
    private var midHighSide = 0f

    fun processFrame(buf: FloatArray, index: Int, width: Float) {
        val left = buf[index]
        val right = buf[index + 1]
        val mid = (left + right) * 0.5f
        val side = (left - right) * 0.5f
        val lowSide = sideLowpass.processSample(side.toDouble(), 0).toFloat()
        val highSide = side - lowSide
        midHighSide += airLowpass * (highSide - midHighSide)
        val airSide = highSide - midHighSide
        val adjusted = if (width >= 1f) {
            val extra = width - 1f
            val expanded = side + extra * highSide + extra * 0.06f * airSide
            // 仅在极大展宽突发过冲时柔化侧翼防削波，正常幅值保持全线性
            if (abs(expanded) > 0.85f) {
                0.85f * (expanded / abs(expanded)) + 0.25f * tanh((expanded - 0.85f * (expanded / abs(expanded))) / 0.25f)
            } else {
                expanded
            }
        } else {
            side * width
        }
        buf[index] = mid + adjusted
        buf[index + 1] = mid - adjusted
    }

    fun reset() {
        sideLowpass.reset()
        midHighSide = 0f
    }
}

/**
 * 互质抽头早期反射 + 交叉立体声尾韵房间混响；直达声保持 100%。
 *
 * 改进点：
 * - 保持 >20 ms 纯净预延迟窗口（主混响抽头 22 ms），人声永远清晰居中不糊团；
 * - 缩放各采样率后自动规避 3/5/7 倍公因子（互质错开），消除 48k/96k 下的周期性金属颤音；
 * - 尾声左右声道 86%/14% 轻微立体声交叉融合，空间包裹度更浑然；
 * - 阻尼系数随采样率归一化，高采样率歌曲混响尾音不再偏闷。
 */
@VisibleForTesting
internal class Freeverb(private val sampleRate: Int, channels: Int) {
    private val sendHighpass = exp(-2f * PI.toFloat() * 220f / sampleRate)
    private val sendLowpass = 1f - exp(-2f * PI.toFloat() * 6200f / sampleRate)
    private val dampRateCompensation = (44100f / sampleRate.coerceAtLeast(8000)).coerceIn(0.25f, 2f)
    private val hpState = FloatArray(channels)
    private val hpPrevInput = FloatArray(channels)
    private val lpState = FloatArray(channels)
    private val tailScratch = FloatArray(channels)
    private val preDelayTap = (sampleRate * 0.022f).toInt().coerceIn(1, sampleRate)
    private val earlyTap1 = (sampleRate * 0.026f).toInt().coerceIn(1, sampleRate)
    private val earlyTap2 = (sampleRate * 0.034f).toInt().coerceIn(1, sampleRate)
    private val ringSize = (earlyTap2 + 8).coerceAtLeast(preDelayTap + 1)
    private val preDelay = Array(channels) { FloatArray(ringSize) }
    private var writeIndex = 0
    private val combs = Array(channels) { ch ->
        Array(COMB_TAPS.size) { k ->
            Comb(scaleCoprime(COMB_TAPS[k] + if (ch == 1) STEREO_SPREAD else 0, sampleRate))
        }
    }
    private val allpass = Array(channels) { ch ->
        Array(ALLPASS_TAPS.size) { k ->
            Allpass(scaleCoprime(ALLPASS_TAPS[k] + if (ch == 1) STEREO_SPREAD else 0, sampleRate))
        }
    }

    private fun scaleCoprime(base: Int, sr: Int): Int {
        var n = (base * sr / 44100f).toInt().coerceAtLeast(11)
        if (n % 2 == 0) n += 1
        while (n % 3 == 0 || n % 5 == 0 || n % 7 == 0) n += 2
        return n
    }

    fun process(buf: FloatArray, frames: Int, channels: Int, wet: Float, decay: Float) {
        var i = 0
        repeat(frames) {
            processFrame(buf, i, channels, wet, decay)
            i += channels
        }
    }

    fun processFrame(buf: FloatArray, i: Int, channels: Int, wet: Float, decay: Float) {
        val d = decay.coerceIn(0f, 1f)
        val baseFeedback = 0.50f + d * 0.38f
        val feedback = baseFeedback.pow(dampRateCompensation)
        val rawDamp = (0.22f + d * 0.34f).coerceIn(0.05f, 0.85f)
        val damp = 1f - (1f - rawDamp).pow(dampRateCompensation)
        val left = buf[i]
        val right = if (channels == 2) buf[i + 1] else left
        val idxMain = (writeIndex - preDelayTap + ringSize) % ringSize
        val idxE1 = (writeIndex - earlyTap1 + ringSize) % ringSize
        val idxE2 = (writeIndex - earlyTap2 + ringSize) % ringSize

        for (ch in 0 until channels) {
            val direct = if (ch == 0) left else right
            val other = if (ch == 0) right else left
            val input = direct * 0.82f + other * 0.18f
            hpState[ch] = sendHighpass * (hpState[ch] + input - hpPrevInput[ch])
            hpPrevInput[ch] = input
            lpState[ch] += sendLowpass * (hpState[ch] - lpState[ch])
            preDelay[ch][writeIndex] = lpState[ch]
        }

        for (ch in 0 until channels) {
            val send = preDelay[ch][idxMain]
            var y = 0f
            for (k in combs[ch].indices) y += combs[ch][k].process(send, feedback, damp)
            y *= 0.145f
            for (k in allpass[ch].indices) y = allpass[ch][k].process(y)
            tailScratch[ch] = y
        }

        for (ch in 0 until channels) {
            val direct = if (ch == 0) left else right
            val opp = if (channels == 2) 1 - ch else 0
            val early = preDelay[ch][idxE1] * 0.34f - preDelay[opp][idxE2] * 0.24f
            val tail = if (channels == 2) {
                tailScratch[ch] * 0.86f + tailScratch[opp] * 0.14f
            } else {
                tailScratch[0]
            }
            buf[i + ch] = direct + (early + tail) * wet
        }
        writeIndex = if (++writeIndex >= ringSize) 0 else writeIndex
    }

    fun reset() {
        combs.forEach { ch -> ch.forEach { it.reset() } }
        allpass.forEach { ch -> ch.forEach { it.reset() } }
        preDelay.forEach { it.fill(0f) }
        writeIndex = 0
        hpState.fill(0f)
        hpPrevInput.fill(0f)
        lpState.fill(0f)
        tailScratch.fill(0f)
    }

    private class Comb(size: Int) {
        private val buf = FloatArray(size)
        private var idx = 0
        private var store = 0f

        fun process(input: Float, feedback: Float, damp: Float): Float {
            val out = buf[idx]
            store = out * (1f - damp) + store * damp
            buf[idx] = input + store * feedback
            idx = if (++idx >= buf.size) 0 else idx
            return out
        }

        fun reset() {
            buf.fill(0f)
            idx = 0
            store = 0f
        }
    }

    private class Allpass(size: Int) {
        private val buf = FloatArray(size)
        private var idx = 0

        fun process(input: Float): Float {
            val bufOut = buf[idx]
            val out = bufOut - input * 0.5f
            buf[idx] = input + bufOut * 0.5f
            idx = if (++idx >= buf.size) 0 else idx
            return out
        }

        fun reset() {
            buf.fill(0f)
            idx = 0
        }
    }

    private companion object {
        val COMB_TAPS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val ALLPASS_TAPS = intArrayOf(556, 441, 341, 225)
        const val STEREO_SPREAD = 23
    }
}

/**
 * 声道联动的采样峰值保护：零额外采样延迟、超阈值不抽吸，同时留出自然鼓点瞬态冲击力。
 *
 * 1. **1.4 ms 音乐性起控 + 95 ms 快速释放**：让底鼓与军鼓最前面的 1 ms 瞬态锐度透出，
 *    持续大动态仍平滑介入不泵音（瞬态越界由 [softCeil] 同步圆滑兜底，严格不破音）；
 * 2. **正确追踪目标增益 `want`**：释放分支平滑逼近 `want`，杜绝高电平调幅颤振；
 * 3. **圆滑天花板按 `mix` 同步交叉渐入渐出**，开关瞬间零咔哒。
 */
@VisibleForTesting
internal class SoftLimiter(sampleRate: Int) {
    private var gain = 1f
    private var envelope = 0f
    private val envelopeRelease =
        1f - exp(-1f / (sampleRate * 0.035f).coerceAtLeast(1f))
    private val attackCoef =
        1f - exp(-1f / (sampleRate * 0.0014f).coerceAtLeast(1f))
    private val releaseCoef =
        1f - exp(-1f / (sampleRate * 0.095f).coerceAtLeast(1f))

    fun process(buf: FloatArray, frames: Int, channels: Int, thresholdDb: Float) {
        val th = 10f.pow(thresholdDb.coerceIn(-12f, 0f) / 20f)
        // 数学等价快路径：当包络未超起控点、增益为 1 且整块峰值均低于起控点（TARGET 与 KNEE）时，
        // SoftLimiter 严格为恒等变换（不改任何采样，同时 100% 保留超阈值防削顶保护）。
        val safeLimit = min(th * TARGET, th * KNEE)
        if (envelope <= safeLimit && abs(gain - 1f) <= 1e-6f) {
            val samples = frames * channels
            var maxAbs = 0f
            var k = 0
            while (k < samples) {
                val a = abs(buf[k])
                if (a > maxAbs) maxAbs = a
                k++
            }
            if (maxAbs <= safeLimit) {
                envelope = maxOf(maxAbs, envelope * 0.5f)
                return
            }
        }
        var i = 0
        repeat(frames) {
            processFrame(buf, i, channels, th, 1f)
            i += channels
        }
    }

    fun processFrame(buf: FloatArray, index: Int, channels: Int, threshold: Float, mix: Float) {
        var peak = 0f
        for (ch in 0 until channels) peak = max(peak, abs(buf[index + ch]))
        envelope = if (peak > envelope) peak else envelope + (peak - envelope) * envelopeRelease
        val target = threshold * TARGET
        val want = if (envelope > target) target / envelope else 1f
        gain = if (want < gain) {
            gain + (want - gain) * attackCoef
        } else {
            gain + (want - gain) * releaseCoef
        }
        val m = mix.coerceIn(0f, 1f)
        val scale = 1f + (gain - 1f) * m
        var scaledPeak = 0f
        for (ch in 0 until channels) {
            buf[index + ch] *= scale
            scaledPeak = max(scaledPeak, abs(buf[index + ch]))
        }
        if (scaledPeak > threshold * KNEE && m > 0f) {
            val k = softCeil(scaledPeak, threshold) / scaledPeak
            val blendK = 1f + (k - 1f) * m
            for (ch in 0 until channels) buf[index + ch] *= blendK
        }
    }

    /** 阈值 95% 之前完全透明；之后用双曲正切圆滑收口，输出严格不超过 [th]。 */
    private fun softCeil(peak: Float, th: Float): Float {
        val knee = th * KNEE
        val room = th - knee
        return knee + room * tanh((peak - knee) / room)
    }

    fun reset() {
        gain = 1f
        envelope = 0f
    }

    private companion object {
        const val KNEE = 0.95f

        /** 稳态目标比阈值低 7%（约 0.6 dB），留出天花板不参与工作的空间 */
        const val TARGET = 0.93f
    }
}
