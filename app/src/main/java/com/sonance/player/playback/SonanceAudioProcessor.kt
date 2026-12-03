package com.sonance.player.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.sqrt

/**
 * 合并式单节点音频链路处理器（卡拉OK → EQ/音效 DSP → PCM 可视化/呼吸采样）。
 *
 * 将原先串联的三级 `BaseAudioProcessor` 合并为单一处理器，保持原有声学处理顺序与
 * [KaraokeBus] / [EqBus] / [SoundFxBus] / [PcmBus] 总线语义完全一致：
 * - 无卡拉OK/音效且无可视化/呼吸消费者时：从 3 次整块内存拷贝降为 1 次零变换透传；
 * - 仅开启可视化/呼吸时：直接在字节流上采样，省去两次中间浮点量化与回写；
 * - 同时开启 DSP 与可视化时：仅执行 1 次解码转浮点和 1 次回写，Tap 直接复用已变换浮点缓冲，
 *   且不中途切换 AudioProcessor 激活状态，切效果全程 0 爆音。
 */
class SonanceAudioProcessor : BaseAudioProcessor() {

    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID

    private var vocalHpf: DoubleBiquad? = null
    private var vocalLpf: DoubleBiquad? = null

    private var dsp: SoundChainDsp? = null
    private var appliedFxRevision = -1L
    private var appliedEqRevision = -1L

    private var floatScratch = FloatArray(0)
    private var monoScratch = FloatArray(0)
    private var shortScratch = ShortArray(0)
    private var intScratch = IntArray(0)
    private var ditherSeed = 0x517CC1B7
    private var wasTapping = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        val ch = inputAudioFormat.channelCount
        val sr = inputAudioFormat.sampleRate
        if (!PcmCodec.isTapSupportedEncoding(enc) || ch !in 1..32 || sr <= 0) {
            sampleRate = 0
            channels = 0
            encoding = C.ENCODING_INVALID
            vocalHpf = null
            vocalLpf = null
            dsp = null
            monoScratch = FloatArray(0)
            resetTapBus()
            Log.w(TAG, "统一音频链路：不支持的编码 $enc / ${ch}ch @ ${sr}Hz，直接旁路")
            return inputAudioFormat
        }

        sampleRate = sr
        channels = ch
        encoding = enc

        val dspSupported = PcmCodec.isSupportedEncoding(enc)
        if (dspSupported && ch == 2) {
            vocalHpf = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.highPass(160.0, sr)) }
            vocalLpf = DoubleBiquad(1).apply { setCoeffs(BiquadDesign.lowPass(4800.0, sr)) }
        } else {
            vocalHpf = null
            vocalLpf = null
        }

        dsp = if (dspSupported) SoundChainDsp(sr, ch) else null
        appliedFxRevision = -1L
        appliedEqRevision = -1L

        val tapFrames = (sr / 2).coerceAtLeast(1024)
        monoScratch = FloatArray(tapFrames)
        PcmBus.sampleRate = sr
        PcmBus.channels = ch
        Log.i(TAG, "统一音频链路就绪: ${sr}Hz ${ch}ch enc=$enc dsp=$dspSupported")
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        syncSettings()

        val hpf = vocalHpf
        val lpf = vocalLpf
        val karaokeActive = KaraokeBus.enabled && channels == 2 && hpf != null && lpf != null
        val engine = dsp
        val dspActive = engine != null && engine.needsProcessing
        val tapActive = PcmBus.hasConsumers

        val frameBytes = inputAudioFormat.bytesPerFrame
        val frames = if (frameBytes > 0) remaining / frameBytes else 0
        val samples = frames * channels

        // 快路径：无卡拉OK且无 EQ/音效，仅在有消费者时做单次字节采样并 1:1 透传
        if ((!karaokeActive && !dspActive) || frames <= 0 || samples <= 0 || remaining % frameBytes != 0) {
            if (tapActive) {
                val start = inputBuffer.position()
                runCatching { tapByteBuffer(inputBuffer, frames) }
                inputBuffer.position(start)
                wasTapping = true
            } else {
                clearTapIfNeeded()
            }
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining)
        if (floatScratch.size < samples) floatScratch = FloatArray(samples)
        if (encoding == C.ENCODING_PCM_32BIT && intScratch.size < samples) intScratch = IntArray(samples)

        PcmCodec.readToFloat(inputBuffer, floatScratch, samples, encoding)

        if (karaokeActive) {
            var i = 0
            while (i < samples) {
                val l = floatScratch[i]
                val r = floatScratch[i + 1]
                val mid = (l + r) * 0.5
                val band = lpf!!.processSample(hpf!!.processSample(mid, 0), 0).toFloat() * 0.92f
                floatScratch[i] = l - band
                floatScratch[i + 1] = r - band
                i += 2
            }
        }

        if (dspActive) {
            engine!!.process(floatScratch, frames)
        }

        if (tapActive) {
            runCatching { tapProcessedFloat(floatScratch, frames, channels) }
            wasTapping = true
        } else {
            clearTapIfNeeded()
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
        dsp?.reset()
        ditherSeed = 0x517CC1B7
        appliedFxRevision = -1L
        appliedEqRevision = -1L
        // seek / 切歌时会 flush 缓冲：只清环形区，保留 ready 状态避免频谱闪断或误报“未取到实时频谱”
        PcmBus.ring.reset()
        PcmBus.rms = 0f
        PcmBus.lastWriteAtMs = 0L
    }

    override fun onReset() {
        vocalHpf?.reset()
        vocalLpf?.reset()
        vocalHpf = null
        vocalLpf = null
        dsp?.reset()
        dsp = null
        sampleRate = 0
        channels = 0
        encoding = C.ENCODING_INVALID
        monoScratch = FloatArray(0)
        appliedFxRevision = -1L
        appliedEqRevision = -1L
        wasTapping = false
        resetTapBus()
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

    private fun clearTapIfNeeded() {
        if (!wasTapping) return
        wasTapping = false
        resetTapBus()
    }

    private fun resetTapBus() {
        PcmBus.ring.reset()
        PcmBus.ready = false
        PcmBus.buffersSeen = 0L
        PcmBus.rms = 0f
        PcmBus.lastWriteAtMs = 0L
    }

    private fun tapByteBuffer(buffer: ByteBuffer, frames: Int) {
        val ch = channels
        if (ch <= 0 || frames <= 0 || monoScratch.isEmpty()) return
        var done = 0
        var sumSq = 0f
        var counted = 0
        while (done < frames) {
            val n = minOf(monoScratch.size, frames - done)
            sumSq += PcmCodec.readChunkToMonoAndSumSq(buffer, monoScratch, n, ch, encoding)
            PcmBus.ring.write(monoScratch, n)
            counted += n
            done += n
        }
        publishTapMetrics(sumSq, counted)
    }

    private fun tapProcessedFloat(src: FloatArray, frames: Int, ch: Int) {
        if (ch <= 0 || frames <= 0 || monoScratch.isEmpty()) return
        val invCh = 1f / ch
        var done = 0
        var sumSq = 0f
        var counted = 0
        var srcIdx = 0
        while (done < frames) {
            val n = minOf(monoScratch.size, frames - done)
            var i = 0
            while (i < n) {
                var chSum = 0f
                var c = 0
                while (c < ch) {
                    chSum += src[srcIdx++]
                    c++
                }
                val mono = chSum * invCh
                monoScratch[i] = mono
                sumSq += mono * mono
                i++
            }
            PcmBus.ring.write(monoScratch, n)
            counted += n
            done += n
        }
        publishTapMetrics(sumSq, counted)
    }

    private fun publishTapMetrics(sumSq: Float, counted: Int) {
        if (counted > 0) PcmBus.rms = sqrt(sumSq / counted)
        PcmBus.lastWriteAtMs = SystemClock.elapsedRealtime()
        PcmBus.buffersSeen++
        if (!PcmBus.ready) {
            PcmBus.ready = true
        }
    }

    private companion object {
        const val TAG = "SonanceAudio"
    }
}
