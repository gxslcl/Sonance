package com.sonance.player.playback

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 覆盖本次修复的三类问题底层关键逻辑：
 * 1. 无损 / OEM 硬件易静音编码优先路由到 FFmpeg，而 MP3 / AAC 保持低功耗硬解；
 * 2. Big-Endian 与 8-bit PCM 的频谱无损采集（不破坏调用方 ByteBuffer position/limit）；
 * 3. PcmRing 延迟窗口读取（用于对齐 AudioTrack 出声延迟与 Hi-Res 采样率频段映射）。
 */
class AudioCodecAndTapFixesTest {

    @Test
    fun `特殊多声道与无硬件支持编码优先 FFmpeg，主力格式保持硬件原生低功耗`() {
        val preferFfmpeg = listOf(
            MimeTypes.AUDIO_ALAC,
            MimeTypes.AUDIO_AC3,
            MimeTypes.AUDIO_E_AC3,
            MimeTypes.AUDIO_DTS,
            MimeTypes.AUDIO_AMR_NB,
            MimeTypes.AUDIO_AMR_WB
        )
        for (mime in preferFfmpeg) {
            assertTrue("应当优先使用 FFmpeg 解码: $mime", shouldPreferFfmpegAudioDecoder(mime))
        }

        assertFalse("MP3 应保留给硬件 DSP 解码", shouldPreferFfmpegAudioDecoder(MimeTypes.AUDIO_MPEG))
        assertFalse("AAC 应保留给硬件 DSP 解码", shouldPreferFfmpegAudioDecoder(MimeTypes.AUDIO_AAC))
        assertFalse("FLAC 应优先系统低功耗解码并允许异常回退 FFmpeg", shouldPreferFfmpegAudioDecoder(MimeTypes.AUDIO_FLAC))
        assertFalse("Vorbis 应优先系统低功耗解码", shouldPreferFfmpegAudioDecoder(MimeTypes.AUDIO_VORBIS))
        assertFalse("Opus 应优先系统低功耗解码", shouldPreferFfmpegAudioDecoder(MimeTypes.AUDIO_OPUS))
        assertFalse("null mimeType 不应误匹配", shouldPreferFfmpegAudioDecoder(null))
    }

    @Test
    fun `PcmCodec 支持 8 位与大端序 PCM 采样式转换且不破坏缓冲游标`() {
        assertTrue(PcmCodec.isTapSupportedEncoding(C.ENCODING_PCM_8BIT))
        assertTrue(PcmCodec.isTapSupportedEncoding(C.ENCODING_PCM_16BIT_BIG_ENDIAN))
        assertTrue(PcmCodec.isTapSupportedEncoding(C.ENCODING_PCM_24BIT_BIG_ENDIAN))
        assertTrue(PcmCodec.isTapSupportedEncoding(C.ENCODING_PCM_32BIT_BIG_ENDIAN))

        // 无符号 8-bit：0 -> -1.0, 128 -> 0.0, 255 -> ~+0.992
        val pcm8 = ByteBuffer.wrap(byteArrayOf(0x00.toByte(), 0x80.toByte(), 0xFF.toByte()))
        pcm8.position(0)
        val out8 = FloatArray(3)
        PcmCodec.readToMonoFloat(pcm8, out8, frames = 3, channels = 1, encoding = C.ENCODING_PCM_8BIT)
        assertEquals("原始 ByteBuffer position 不得被推进", 0, pcm8.position())
        assertEquals(-1f, out8[0], 1e-4f)
        assertEquals(0f, out8[1], 1e-4f)
        assertEquals(127f / 128f, out8[2], 1e-4f)

        // 16-bit Big-Endian 双声道 (0x4000, -0x4000 -> avg 0; 0x4000, 0x4000 -> +0.5)
        val pcm16Be = ByteBuffer.wrap(
            byteArrayOf(
                0x40, 0x00, 0xC0.toByte(), 0x00,
                0x40, 0x00, 0x40, 0x00
            )
        ).order(ByteOrder.LITTLE_ENDIAN) // 即使宿主声明小端，BE 编码仍应按大端字节序解
        val out16Be = FloatArray(2)
        PcmCodec.readToMonoFloat(
            pcm16Be,
            out16Be,
            frames = 2,
            channels = 2,
            encoding = C.ENCODING_PCM_16BIT_BIG_ENDIAN
        )
        assertEquals(0, pcm16Be.position())
        assertEquals(0f, out16Be[0], 1e-4f)
        assertEquals(0.5f, out16Be[1], 1e-4f)
    }

    @Test
    fun `PcmRing readDelayed 可准确读取历史延迟窗口并安全跨圈回绕`() {
        val ring = PcmRing(16)
        // 写入 22 个样本（1..22），触发环形覆写：ring 内保留 7..22
        val chunk1 = FloatArray(10) { (it + 1).toFloat() }
        val chunk2 = FloatArray(12) { (it + 11).toFloat() }
        ring.write(chunk1, chunk1.size)
        ring.write(chunk2, chunk2.size)

        val latest = FloatArray(4)
        assertEquals(4, ring.readLatest(latest, 4))
        assertArrayEquals(floatArrayOf(19f, 20f, 21f, 22f), latest, 0f)

        val delayed = FloatArray(4)
        assertEquals(4, ring.readDelayed(delayed, 4, delaySamples = 5))
        assertArrayEquals(floatArrayOf(14f, 15f, 16f, 17f), delayed, 0f)

        // 超出可用历史样本时钳制到最老有效起点，不越界不返回脏数据
        val clamped = FloatArray(4)
        assertEquals(4, ring.readDelayed(clamped, 4, delaySamples = 99))
        assertArrayEquals(floatArrayOf(7f, 8f, 9f, 10f), clamped, 0f)

        // 可用样本不足 count 时返回 0 并清零
        val tooLong = FloatArray(20) { 99f }
        assertEquals(0, ring.readDelayed(tooLong, 20, delaySamples = 0))
        for (v in tooLong) assertEquals(0f, v, 0f)
    }

    @Test
    fun `AudioVisualizer 按采样率缩放 Hi-Res 频段边界且严格递增`() {
        val v = AudioVisualizer(48)
        val edges48 = v.buildBandEdges(48, 1024, 48_000)
        val edges96 = v.buildBandEdges(48, 1024, 96_000)
        val edges192 = v.buildBandEdges(48, 1024, 192_000)

        assertEquals(384, edges48.last())
        assertTrue("96kHz 下界应按 18kHz 缩放（actual=${edges96.last()}）", edges96.last() in 150..210)
        assertTrue("192kHz 下界应继续收缩但不低于 bars+1（actual=${edges192.last()}）", edges192.last() in 49..120)

        for (edges in listOf(edges48, edges96, edges192)) {
            assertEquals(1, edges.first())
            for (i in 1 until edges.size) {
                assertTrue("频段边界必须严格递增: $i", edges[i] > edges[i - 1])
            }
        }
    }
}
