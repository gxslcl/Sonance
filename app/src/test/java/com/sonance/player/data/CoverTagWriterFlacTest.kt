package com.sonance.player.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class CoverTagWriterFlacTest {

    private fun fakeJpeg(): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4
    )

    private fun buildMinimalFlac(
        withOldPicture: Boolean = false,
        withLeadingId3: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        if (withLeadingId3) {
            out.write(Id3Writer.buildTag("Title", "Artist", "Album"))
        }
        out.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))
        // STREAMINFO block (type = 0, len = 34)
        val streamInfoLast = if (withOldPicture) 0x00 else 0x80
        out.write(byteArrayOf(streamInfoLast.toByte(), 0, 0, 34))
        out.write(ByteArray(34) { 0x11 })
        if (withOldPicture) {
            val oldPic = RestoreTagWriter.flacPictureBlock(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 9), "image/jpeg", isLast = true)
            out.write(oldPic)
        }
        // Dummy audio frames
        out.write(byteArrayOf(0xFF.toByte(), 0xF8.toByte(), 0x55, 0x66, 0x77, 0x88.toByte()))
        return out.toByteArray()
    }

    private fun parseBlockTypesAndTail(flac: ByteArray): Pair<List<Int>, ByteArray> {
        assertEquals('f'.code.toByte(), flac[0])
        assertEquals('L'.code.toByte(), flac[1])
        assertEquals('a'.code.toByte(), flac[2])
        assertEquals('C'.code.toByte(), flac[3])
        var pos = 4
        val types = mutableListOf<Int>()
        while (true) {
            val head = flac[pos].toInt() and 0xFF
            val isLast = (head and 0x80) != 0
            val type = head and 0x7F
            val len = ((flac[pos + 1].toInt() and 0xFF) shl 16) or
                ((flac[pos + 2].toInt() and 0xFF) shl 8) or
                (flac[pos + 3].toInt() and 0xFF)
            types += type
            pos += 4 + len
            if (isLast) break
        }
        return types to flac.copyOfRange(pos, flac.size)
    }

    @Test
    fun `writeFlacWithCover writes PICTURE block after STREAMINFO and preserves audio frames`() {
        val src = buildMinimalFlac(withOldPicture = false)
        val dst = ByteArrayOutputStream()
        assertTrue(CoverTagWriter.writeFlacWithCover(ByteArrayInputStream(src), dst, fakeJpeg()))
        val (types, tail) = parseBlockTypesAndTail(dst.toByteArray())
        assertEquals(listOf(0, 6), types)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xF8.toByte(), 0x55, 0x66, 0x77, 0x88.toByte()), tail)
    }

    @Test
    fun `writeFlacWithCover replaces existing PICTURE block without duplicating`() {
        val src = buildMinimalFlac(withOldPicture = true)
        val dst = ByteArrayOutputStream()
        assertTrue(CoverTagWriter.writeFlacWithCover(ByteArrayInputStream(src), dst, fakeJpeg()))
        val (types, tail) = parseBlockTypesAndTail(dst.toByteArray())
        assertEquals(listOf(0, 6), types)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xF8.toByte(), 0x55, 0x66, 0x77, 0x88.toByte()), tail)
    }

    @Test
    fun `writeFlacWithCover skips leading ID3v2 header before fLaC`() {
        val src = buildMinimalFlac(withOldPicture = false, withLeadingId3 = true)
        val dst = ByteArrayOutputStream()
        assertTrue(CoverTagWriter.writeFlacWithCover(ByteArrayInputStream(src), dst, fakeJpeg()))
        val (types, tail) = parseBlockTypesAndTail(dst.toByteArray())
        assertEquals(listOf(0, 6), types)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xF8.toByte(), 0x55, 0x66, 0x77, 0x88.toByte()), tail)
    }
}
