package com.sonance.player.playback.uac

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UacDescriptorParserTest {

    @Test
    fun `parses standard UAC 2_0 descriptor with clock source, feature unit, 32bit PCM alt and async feedback EP`() {
        // Synthetic UAC 2.0 descriptor matching Meizu lifeme HD2 / CS43131 layout
        val raw = byteArrayOf(
            // AudioControl Interface (iface=1, alt=0, class=1, sub=1, proto=0x20 UAC2)
            9, 0x04, 1, 0, 0, 0x01, 0x01, 0x20, 0,
            // CS_INTERFACE: CLOCK_SOURCE (subtype=0x0A, clockId=0x29)
            8, 0x24, 0x0A, 0x29, 0x03, 0x07, 0x00, 0x00,
            // CS_INTERFACE: FEATURE_UNIT (subtype=0x06, unitId=0x0A)
            18, 0x24, 0x06, 0x0A, 0x01, 0x0F, 0x00, 0x00, 0x00, 0x0F, 0x00, 0x00, 0x00, 0x0F, 0x00, 0x00, 0x00, 0x00,
            // AudioStreaming Interface (iface=2, alt=0, idle)
            9, 0x04, 2, 0, 0, 0x01, 0x02, 0x20, 0,
            // AudioStreaming Interface (iface=2, alt=1, 24bit/32bit slot, 2ch, ISO OUT + FB IN)
            9, 0x04, 2, 1, 2, 0x01, 0x02, 0x20, 0,
            // CS_INTERFACE: AS_GENERAL (UAC2: fmtType=1, bmFormats=0x01 PCM, ch=2)
            16, 0x24, 0x01, 0x01, 0x00, 0x01, 0x01, 0x00, 0x00, 0x00, 0x02, 0x03, 0x00, 0x00, 0x00, 0x00,
            // CS_INTERFACE: FORMAT_TYPE (fmtType=1, bSubslotSize=4, bBitResolution=32)
            6, 0x24, 0x02, 0x01, 0x04, 0x20,
            // ENDPOINT: ISO OUT 0x01, Async (bmAttr=0x05), maxPkt=392 (0x0188), bInterval=1
            7, 0x05, 0x01, 0x05, 0x88.toByte(), 0x01, 0x01,
            // ENDPOINT: ISO IN Feedback 0x81, Feedback (bmAttr=0x11), maxPkt=4, bInterval=4
            7, 0x05, 0x81.toByte(), 0x11, 0x04, 0x00, 0x04
        )

        val parsed = UacDescriptorParser.parse(raw)
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.isUac2)
        assertEquals(1, parsed.acInterfaceNumber)
        assertEquals(0x29, parsed.clockSourceId)
        assertEquals(0x0A, parsed.featureUnitId)
        assertEquals(1, parsed.altSettings.size)

        val alt = parsed.altSettings.first()
        assertEquals(2, alt.interfaceNumber)
        assertEquals(1, alt.alternateSetting)
        assertEquals(2, alt.channels)
        assertEquals(4, alt.slotBytes)
        assertEquals(32, alt.bitResolution)
        assertEquals(0x01, alt.epOutAddress)
        assertEquals(392, alt.maxPacketSize)
        assertEquals(1, alt.bInterval)
        assertEquals(0x81, alt.epFeedbackAddress)
    }

    @Test
    fun `parses UAC 2_0 clock source RANGE response accurately`() {
        // 3 discrete sub-ranges: 44100, 96000, 384000
        fun le32Bytes(v: Int): ByteArray = byteArrayOf(
            (v and 0xFF).toByte(),
            ((v ushr 8) and 0xFF).toByte(),
            ((v ushr 16) and 0xFF).toByte(),
            ((v ushr 24) and 0xFF).toByte()
        )
        val buf = byteArrayOf(3, 0) +
            le32Bytes(44_100) + le32Bytes(44_100) + le32Bytes(0) +
            le32Bytes(96_000) + le32Bytes(96_000) + le32Bytes(0) +
            le32Bytes(384_000) + le32Bytes(384_000) + le32Bytes(0)

        val rates = UacDescriptorParser.parseUac2ClockRanges(buf, buf.size)
        assertEquals(listOf(44_100, 96_000, 384_000), rates)
    }
}
