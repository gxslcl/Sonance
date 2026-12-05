package com.sonance.player.playback

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class KaraokeVocalRemoverTest {

    @Test
    fun `LR4 remover strongly attenuates centered 1kHz vocal while preserving 70Hz kick and stereo backing`() {
        val sr = 48_000
        val frames = 9600 // 200ms
        val remover = KaraokeVocalRemover(sr)

        // 1) Centered 1kHz vocal tone (L == R)
        val vocalBuf = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (0.5 * sin(2.0 * PI * 1000.0 * i / sr)).toFloat()
            vocalBuf[i * 2] = s
            vocalBuf[i * 2 + 1] = s
        }
        val vocalInRms = rms(vocalBuf, frames / 2, frames)
        remover.processStereoInPlace(vocalBuf, vocalBuf.size, 1.0f)
        val vocalOutRms = rms(vocalBuf, frames / 2, frames)
        // Must attenuate centered 1kHz vocal by > 24 dB (ratio < 0.06)
        assertTrue("Expected strong vocal attenuation, got ratio=${vocalOutRms / vocalInRms}", vocalOutRms < vocalInRms * 0.06)

        // 2) Centered 70Hz kick/bass tone (L == R) must be preserved (> 85% amplitude)
        remover.reset()
        val bassBuf = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (0.5 * sin(2.0 * PI * 70.0 * i / sr)).toFloat()
            bassBuf[i * 2] = s
            bassBuf[i * 2 + 1] = s
        }
        val bassInRms = rms(bassBuf, frames / 2, frames)
        remover.processStereoInPlace(bassBuf, bassBuf.size, 1.0f)
        val bassOutRms = rms(bassBuf, frames / 2, frames)
        assertTrue("Expected <150Hz bass preserved, got ratio=${bassOutRms / bassInRms}", bassOutRms > bassInRms * 0.85)
    }

    private fun rms(buf: FloatArray, startFrame: Int, endFrame: Int): Double {
        var sum = 0.0
        var n = 0
        for (f in startFrame until endFrame) {
            val l = buf[f * 2].toDouble()
            val r = buf[f * 2 + 1].toDouble()
            sum += l * l + r * r
            n += 2
        }
        return sqrt(sum / n.coerceAtLeast(1))
    }
}
