package com.sonance.player.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundFxViperBassTest {

    @Test
    fun `SoundFxParams serializes 15 fields and keeps 11 and 14 field backward compatibility`() {
        val params = SoundFxParams(
            virtualBass = 0.25f,
            stereoWidth = 1.2f,
            bassBoostDb = 2.5f,
            viperBass = 0.78f,
            viperBassFreqHz = 48f,
            viperBassMode = 2,
            clarity = 0.64f
        )
        val stored = SoundFxParams.toStore(params)
        val restored = SoundFxParams.fromStore(stored)
        assertEquals(0.78f, restored.viperBass, 0.001f)
        assertEquals(48f, restored.viperBassFreqHz, 0.001f)
        assertEquals(2, restored.viperBassMode)
        assertEquals(0.64f, restored.clarity, 0.001f)

        val legacy11 = "0.5,0.1,0.5,1.1,-1.0,1,-0.5,0.2,0.0,1.5,1.0"
        val fromLegacy11 = SoundFxParams.fromStore(legacy11)
        assertEquals(0.5f, fromLegacy11.virtualBass, 0.001f)
        assertEquals(0f, fromLegacy11.viperBass, 0.001f)
        assertEquals(52f, fromLegacy11.viperBassFreqHz, 0.001f)
        assertEquals(0, fromLegacy11.viperBassMode)
        assertEquals(0f, fromLegacy11.clarity, 0.001f)

        val legacy14 = "0.2,0.0,0.5,1.1,0.0,0,-1.0,0.1,0.0,1.0,1.0,0.55,48.0,1"
        val fromLegacy14 = SoundFxParams.fromStore(legacy14)
        assertEquals(0.55f, fromLegacy14.viperBass, 0.001f)
        assertEquals(48f, fromLegacy14.viperBassFreqHz, 0.001f)
        assertEquals(1, fromLegacy14.viperBassMode)
        assertEquals(0f, fromLegacy14.clarity, 0.001f)
    }

    @Test
    fun `UltraBass modes amplify bass energy cleanly without clipping or NaN`() {
        val sr = 48_000
        val frames = sr / 2
        val dry = FloatArray(frames * 2) { i ->
            val t = (i / 2).toDouble() / sr
            (0.28 * sin(2.0 * PI * 55.0 * t) + 0.14 * sin(2.0 * PI * 1200.0 * t)).toFloat()
        }
        val dryRms = rms(dry)

        for (mode in 0..2) {
            val out = dry.copyOf()
            val dsp = SoundChainDsp(sr, 2)
            dsp.setTarget(
                eqEnabled = false,
                gainsDb = FloatArray(EQ_BAND_COUNT),
                fx = SoundFxParams(viperBass = 0.85f, viperBassFreqHz = 52f, viperBassMode = mode)
            )
            dsp.process(out, frames)
            assertTrue("mode=$mode must stay finite and non-clipping", out.all { it.isFinite() && abs(it) <= 1.0f })
            val wetRms = rms(out.copyOfRange(frames, out.size))
            assertTrue("mode=$mode must boost signal energy ($wetRms <= $dryRms)", wetRms > dryRms * 1.1)
        }
    }

    @Test
    fun `IEM_MASTER preset enforces IEM voicing invariants and processes cleanly`() {
        val preset = SoundPresets.IEM_MASTER
        assertEquals(SoundPresetCategory.HEADPHONE, preset.category)
        assertEquals(0f, preset.fx.reverbWet, 0f)
        assertTrue(!preset.fx.limiter)
        assertTrue(preset.fx.crossfeed in 0.10f..0.22f)
        assertTrue(preset.fx.stereoWidth > 1.2f)
        assertTrue(preset.eqDb[3] <= -2.5f) // 250 Hz 去浊
        assertTrue(preset.eqDb[8] < 0f)     // 8 kHz 去齿音刺峰
        assertTrue(preset.eqDb[9] >= 2.0f)  // 16 kHz 空气延展

        val sr = 48_000
        val frames = sr / 2
        val base = FloatArray(frames * 2) { i ->
            val t = (i / 2).toDouble() / sr
            val mid = 0.22 * sin(2.0 * PI * 55.0 * t) +
                0.22 * sin(2.0 * PI * 1000.0 * t) +
                0.15 * sin(2.0 * PI * 4000.0 * t)
            val side = 0.10 * sin(2.0 * PI * 3200.0 * t)
            (mid + if (i % 2 == 0) side else -side).toFloat()
        }
        for (intensity in listOf(PresetIntensity.MEDIUM, PresetIntensity.HIGH)) {
            val (eq, fx) = preset.scaled(intensity)
            val buf = base.copyOf()
            SoundChainDsp(sr, 2).apply {
                setTarget(true, eq, fx)
                process(buf, frames)
            }
            assertTrue(
                "IEM_MASTER $intensity must stay finite and <= 1.0f",
                buf.all { it.isFinite() && abs(it) <= 1.0f }
            )
        }
    }

    @Test
    fun `ClarityExciter enhances high detail while leaving mid intact and avoiding clipping`() {
        val sr = 48_000
        val frames = sr / 2
        val detailInput = FloatArray(frames * 2) { i ->
            val t = (i / 2).toDouble() / sr
            (0.24 * sin(2.0 * PI * 4_500.0 * t) + 0.14 * sin(2.0 * PI * 11_000.0 * t)).toFloat()
        }
        val midInput = FloatArray(frames * 2) { i ->
            val t = (i / 2).toDouble() / sr
            (0.26 * sin(2.0 * PI * 420.0 * t)).toFloat()
        }
        val detailDryRms = rms(detailInput.copyOfRange(frames, detailInput.size))
        val midDryRms = rms(midInput.copyOfRange(frames, midInput.size))

        val dspDetail = SoundChainDsp(sr, 2).apply {
            setTarget(false, FloatArray(EQ_BAND_COUNT), SoundFxParams(clarity = 0.75f))
            process(detailInput, frames)
        }
        assertTrue(dspDetail.needsProcessing)
        assertTrue(detailInput.all { it.isFinite() && abs(it) <= 1.0f })
        val detailWetRms = rms(detailInput.copyOfRange(frames, detailInput.size))
        assertTrue("Clarity must enhance HF detail ($detailWetRms <= $detailDryRms)", detailWetRms > detailDryRms * 1.1)

        SoundChainDsp(sr, 2).apply {
            setTarget(false, FloatArray(EQ_BAND_COUNT), SoundFxParams(clarity = 0.75f))
            process(midInput, frames)
        }
        val midWetRms = rms(midInput.copyOfRange(frames, midInput.size))
        assertTrue("Clarity must preserve 420 Hz midrange ($midWetRms vs $midDryRms)", abs(midWetRms - midDryRms) < 0.02)
    }

    @Test
    fun `LR4 UltraBass prevents crossover phase cancellation and vocal pumping under heavy kick`() {
        val sr = 48_000
        val frames = sr / 2
        // 1) 分频点 112 Hz 零相位抵消验证（旧版 4 阶并行叠加会在此处严重反相塌陷）
        val xoverTone = FloatArray(frames * 2) { i ->
            val t = (i / 2).toDouble() / sr
            (0.32 * sin(2.0 * PI * 112.0 * t)).toFloat()
        }
        val xoverDry = toneAmp(xoverTone, sr, 112.0, frames / 2)
        SoundChainDsp(sr, 2).apply {
            setTarget(false, FloatArray(EQ_BAND_COUNT), SoundFxParams(viperBass = 0.80f, viperBassFreqHz = 50f, viperBassMode = 1))
            process(xoverTone, frames)
        }
        val xoverWet = toneAmp(xoverTone, sr, 112.0, frames / 2)
        assertTrue(
            "LR4 分频点 112 Hz 不应出现反相抵消塌陷 ($xoverWet vs $xoverDry)",
            xoverWet >= xoverDry * 0.85
        )

        // 2) 人声零抽吸（Zero-Pumping）验证：强 50 Hz 底鼓下，1 kHz 人声幅度稳如泰山
        val kickPlusVocal = FloatArray(frames * 2) { i ->
            val t = (i / 2).toDouble() / sr
            (0.50 * sin(2.0 * PI * 50.0 * t) + 0.18 * sin(2.0 * PI * 1000.0 * t)).toFloat()
        }
        val vocalDry = toneAmp(kickPlusVocal, sr, 1000.0, frames / 2)
        SoundChainDsp(sr, 2).apply {
            setTarget(false, FloatArray(EQ_BAND_COUNT), SoundFxParams(viperBass = 0.85f, viperBassFreqHz = 50f, viperBassMode = 1))
            process(kickPlusVocal, frames)
        }
        val vocalWet = toneAmp(kickPlusVocal, sr, 1000.0, frames / 2)
        assertTrue(
            "强底鼓下 1 kHz 人声不应被压瘪抽吸 ($vocalWet vs $vocalDry)",
            vocalWet >= vocalDry * 0.90
        )
    }

    @Test
    fun `ClarityExciter dynamic de-esser tames 7500Hz sibilance spike compared to 4500Hz detail`() {
        val sr = 48_000
        val frames = sr / 2
        val detail = FloatArray(frames * 2) { i ->
            (0.25 * sin(2.0 * PI * 4500.0 * (i / 2) / sr)).toFloat()
        }
        val sibilance = FloatArray(frames * 2) { i ->
            (0.25 * sin(2.0 * PI * 7500.0 * (i / 2) / sr)).toFloat()
        }
        SoundChainDsp(sr, 2).apply {
            setTarget(false, FloatArray(EQ_BAND_COUNT), SoundFxParams(clarity = 0.80f))
            process(detail, frames)
        }
        SoundChainDsp(sr, 2).apply {
            setTarget(false, FloatArray(EQ_BAND_COUNT), SoundFxParams(clarity = 0.80f))
            process(sibilance, frames)
        }
        val amp4500 = toneAmp(detail, sr, 4500.0, frames / 2)
        val amp7500 = toneAmp(sibilance, sr, 7500.0, frames / 2)
        assertTrue(
            "动态去齿音应使 7.5 kHz 尖峰增益明显低于 4.5 kHz 细节 ($amp7500 vs $amp4500)",
            amp7500 < amp4500 * 0.85
        )
    }

    @Test
    fun `TubeAmpEngine 300B generates H2-dominant warmth while KT88 generates H3-dominant push-pull density with zero DC`() {
        val sr = 48_000
        val frames = sr / 2
        val base = FloatArray(frames * 2) { i ->
            (0.45 * sin(2.0 * PI * 500.0 * (i / 2) / sr)).toFloat()
        }

        // 1) 300B 单端甲类：2 次偶次谐波 (1000 Hz) 主导，且直流偏置被 18 Hz 高通彻底清除
        val out300B = base.copyOf()
        SoundChainDsp(sr, 2).apply {
            setTarget(false, FloatArray(EQ_BAND_COUNT), SoundFxParams(tubeDrive = 0.75f, tubeMode = 0))
            process(out300B, frames)
        }
        val h2_300B = toneAmp(out300B, sr, 1000.0, frames / 2)
        val h3_300B = toneAmp(out300B, sr, 1500.0, frames / 2)
        val dc300B = abs((frames / 2 until frames).sumOf { out300B[it * 2].toDouble() } / (frames / 2))
        assertTrue("300B 必须产生显著 2 次偶次谐波 ($h2_300B)", h2_300B > 0.008)
        assertTrue("300B 单端甲类应以偶次谐波 H2 为主 ($h2_300B vs $h3_300B)", h2_300B > h3_300B)
        assertTrue("300B 去直流后残留偏置必须极低 ($dc300B)", dc300B < 0.003)
        assertTrue(out300B.all { it.isFinite() && abs(it) <= 1.0f })

        // 2) KT88 经典推挽：3 次谐波 (1500 Hz) 主导，与 300B 形成鲜明物理声学差异
        val outKt88 = base.copyOf()
        SoundChainDsp(sr, 2).apply {
            setTarget(false, FloatArray(EQ_BAND_COUNT), SoundFxParams(tubeDrive = 0.75f, tubeMode = 1))
            process(outKt88, frames)
        }
        val h2_Kt88 = toneAmp(outKt88, sr, 1000.0, frames / 2)
        val h3_Kt88 = toneAmp(outKt88, sr, 1500.0, frames / 2)
        assertTrue("KT88 推挽必须产生柔和 3 次骨架谐波 ($h3_Kt88)", h3_Kt88 > 0.005)
        assertTrue("KT88 推挽应以 3 次谐波 H3 为主 ($h3_Kt88 vs $h2_Kt88)", h3_Kt88 > h2_Kt88)
        assertTrue(outKt88.all { it.isFinite() && abs(it) <= 1.0f })
    }

    @Test
    fun `Tube presets belong to TUBE category, scale across LOW-MEDIUM-HIGH, and serialize 17 fields`() {
        val p = SoundFxParams(tubeDrive = 0.62f, tubeMode = 1)
        val roundTrip = SoundFxParams.fromStore(SoundFxParams.toStore(p))
        assertEquals(0.62f, roundTrip.tubeDrive, 0.001f)
        assertEquals(1, roundTrip.tubeMode)

        // 旧版 15 字段兼容
        val legacy15 = SoundFxParams.fromStore("0,0,0.5,1,0,0,-1,0,0,0,0,0.5,50,1,0.4")
        assertEquals(0f, legacy15.tubeDrive, 0.001f)
        assertEquals(0, legacy15.tubeMode)

        listOf(SoundPresets.TUBE_300B, SoundPresets.TUBE_KT88).forEach { preset ->
            assertEquals(SoundPresetCategory.TUBE, preset.category)
            val lowDrive = preset.scaled(PresetIntensity.LOW).second.tubeDrive
            val midDrive = preset.scaled(PresetIntensity.MEDIUM).second.tubeDrive
            val highDrive = preset.scaled(PresetIntensity.HIGH).second.tubeDrive
            assertTrue("${preset.id} 强度梯度应严格递增: $lowDrive < $midDrive < $highDrive", lowDrive < midDrive && midDrive < highDrive)
        }
    }

    private fun toneAmp(stereo: FloatArray, sr: Int, freqHz: Double, skipFrames: Int): Double {
        val totalFrames = stereo.size / 2
        var re = 0.0
        var im = 0.0
        val count = totalFrames - skipFrames
        val w = 2.0 * PI * freqHz / sr
        for (f in skipFrames until totalFrames) {
            val v = stereo[f * 2].toDouble()
            re += v * kotlin.math.cos(w * f)
            im += v * sin(w * f)
        }
        return 2.0 * sqrt(re * re + im * im) / count
    }

    private fun rms(samples: FloatArray): Double =
        sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
}
