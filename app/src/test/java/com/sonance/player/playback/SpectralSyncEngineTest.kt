package com.sonance.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

class SpectralSyncEngineTest {

    @Before
    fun setUp() {
        PcmBus.ring.reset()
        PcmBus.resetTimeline()
    }

    @Test
    fun `PcmBus 音频时钟锚点精确计算环形缓冲相对真实出声位置的采样提前量`() {
        val sr = 48_000
        val block = FloatArray(48_000) { 0.1f }
        PcmBus.ring.write(block, block.size)
        PcmBus.publishWriteAnchor(ringPos = PcmBus.ring.writePos, mediaTimeUs = 10_000_000L, speed = 1.0f)

        val playedAtNanos = 1_000_000_000L
        PcmBus.publishPlayedPosition(mediaTimeUs = 9_650_000L, elapsedNanos = playedAtNanos, playing = true)

        val delaySamples = PcmBus.computeClockDelaySamples(
            nowNanos = playedAtNanos + 10_000_000L,
            sr = sr
        )
        assertEquals(16_320, delaySamples)

        PcmBus.resetTimeline()
        assertEquals(-1, PcmBus.computeClockDelaySamples(playedAtNanos + 20_000_000L, sr))
    }

    @Test
    fun `单次检测在律动柱与歌曲同相时返回高匹配度且零相位差`() {
        val engine = SpectralSyncEngine()
        val song = FloatArray(SpectralSyncEngine.BAND_COUNT)
        val viz = FloatArray(SpectralSyncEngine.BAND_COUNT)

        for (t in 0..SpectralSyncEngine.ONE_SHOT_SAMPLES) {
            fillSyntheticSongFrame(t, song)
            for (b in song.indices) viz[b] = song[b] * 0.85f
            engine.recordOneShotSample(song, viz)
        }

        val res = engine.finalizeOneShot()
        assertTrue("同相检测应高置信度", res.confident)
        assertTrue("同相匹配度应 >= 85%，实际 ${res.matchPercent}%", res.matchPercent >= 85)
        assertTrue("同相相位差应在 ±10ms 内，实际 ${res.measuredLagMs}ms", abs(res.measuredLagMs) <= 10)
    }

    @Test
    fun `单次检测识别律动柱滞后约 64ms 以便一次前进对齐后固定`() {
        val engine = SpectralSyncEngine()
        val lagTicks = 2 // +64ms
        val history = Array(100) { t -> FloatArray(SpectralSyncEngine.BAND_COUNT).also { fillSyntheticSongFrame(t, it) } }
        val zero = FloatArray(SpectralSyncEngine.BAND_COUNT)

        for (t in 0..SpectralSyncEngine.ONE_SHOT_SAMPLES) {
            val song = history[t]
            val viz = if (t >= lagTicks) history[t - lagTicks] else zero
            engine.recordOneShotSample(song, viz)
        }

        val res = engine.finalizeOneShot()
        assertTrue("应检测成功", res.confident)
        assertTrue("滞后 64ms 时 measuredLagMs 应在 45..85ms，实际 ${res.measuredLagMs}", res.measuredLagMs in 45..85)
    }

    @Test
    fun `单次检测识别律动柱超前约 64ms 以便一次后退对齐后固定`() {
        val engine = SpectralSyncEngine()
        val leadTicks = 2 // -64ms
        val history = Array(110) { t -> FloatArray(SpectralSyncEngine.BAND_COUNT).also { fillSyntheticSongFrame(t, it) } }

        for (t in 0..SpectralSyncEngine.ONE_SHOT_SAMPLES) {
            val song = history[t]
            val viz = history[t + leadTicks]
            engine.recordOneShotSample(song, viz)
        }

        val res = engine.finalizeOneShot()
        assertTrue("应检测成功", res.confident)
        assertTrue("超前 64ms 时 measuredLagMs 应在 -85..-45ms，实际 ${res.measuredLagMs}", res.measuredLagMs in -85..-45)
    }

    @Test
    fun `静音段单次检测返回不置信从而保持原有固定偏移不变`() {
        val engine = SpectralSyncEngine()
        val silent = FloatArray(SpectralSyncEngine.BAND_COUNT) { 0f }

        for (t in 0..SpectralSyncEngine.ONE_SHOT_SAMPLES) {
            engine.recordOneShotSample(silent, silent)
        }

        val res = engine.finalizeOneShot()
        assertFalse("静音段不应误判", res.confident)
    }

    private fun fillSyntheticSongFrame(t: Int, out: FloatArray) {
        val kick = if (t % 11 == 0) 0.95f else if (t % 11 == 1) 0.55f else 0.12f
        val snare = if ((t + 4) % 13 == 0) 0.88f else if ((t + 4) % 13 == 1) 0.42f else 0.10f
        val vocal = if ((t + 2) % 7 == 0) 0.76f else if ((t + 2) % 7 == 1) 0.48f else 0.18f
        val hihat = if (t % 5 == 0) 0.72f else 0.09f
        out[0] = kick
        out[1] = kick * 0.85f + 0.08f
        out[2] = vocal * 0.65f + snare * 0.35f
        out[3] = vocal
        out[4] = snare * 0.8f + vocal * 0.25f
        out[5] = snare * 0.65f + hihat * 0.35f
        out[6] = hihat * 0.9f
        out[7] = hihat * 0.75f
    }
}
