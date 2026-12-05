package com.sonance.player.playback

import org.junit.Assert.assertTrue
import org.junit.Test

class UsbExclusiveSelectionTest {

    @Test
    fun `scoreUsbDevice prioritizes bit-perfect capability over device type`() {
        val headsetWithBitPerfect = UsbExclusive.scoreUsbDevice(
            isUsbDevice = false,
            hasBitPerfect = true
        )
        val dacWithoutBitPerfect = UsbExclusive.scoreUsbDevice(
            isUsbDevice = true,
            hasBitPerfect = false
        )
        val dacWithBitPerfect = UsbExclusive.scoreUsbDevice(
            isUsbDevice = true,
            hasBitPerfect = true
        )
        assertTrue(headsetWithBitPerfect > dacWithoutBitPerfect)
        assertTrue(dacWithBitPerfect > headsetWithBitPerfect)
    }

    @Test
    fun `scoreBitPerfectCandidate respects followSource policy and prefers exact match`() {
        val exact = UsbExclusive.scoreBitPerfectCandidate(
            sampleRate = 44_100,
            desiredRate = 44_100,
            followSource = true,
            encodingMatchesDesired = true,
            encodingRank = 2,
            channelMatchesDesired = true
        )
        val upsampledFollowSource = UsbExclusive.scoreBitPerfectCandidate(
            sampleRate = 88_200,
            desiredRate = 44_100,
            followSource = true,
            encodingMatchesDesired = true,
            encodingRank = 2,
            channelMatchesDesired = true
        )
        val standardFallbackFollowSource = UsbExclusive.scoreBitPerfectCandidate(
            sampleRate = 48_000,
            desiredRate = 44_100,
            followSource = true,
            encodingMatchesDesired = true,
            encodingRank = 2,
            channelMatchesDesired = true
        )
        val upsampledAuto = UsbExclusive.scoreBitPerfectCandidate(
            sampleRate = 88_200,
            desiredRate = 44_100,
            followSource = false,
            encodingMatchesDesired = true,
            encodingRank = 2,
            channelMatchesDesired = true
        )

        assertTrue(exact > upsampledAuto)
        assertTrue(standardFallbackFollowSource > upsampledFollowSource)
        assertTrue(upsampledAuto > standardFallbackFollowSource)
    }

    @Test
    fun `formatOutputLabel reflects active exclusive tier accurately`() {
        val bp = UsbExclusive.formatOutputLabel(96_000, android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED, UsbExclusiveMode.BIT_PERFECT)
        val hiRes = UsbExclusive.formatOutputLabel(44_100, android.media.AudioFormat.ENCODING_PCM_32BIT, UsbExclusiveMode.HIRES_DIRECT)
        val locked = UsbExclusive.formatOutputLabel(48_000, android.media.AudioFormat.ENCODING_PCM_16BIT, UsbExclusiveMode.USB_LOCKED)
        val none = UsbExclusive.formatOutputLabel(48_000, android.media.AudioFormat.ENCODING_PCM_16BIT, UsbExclusiveMode.NONE)

        org.junit.Assert.assertEquals("96kHz / 24bit · Bit-Perfect 直通", bp)
        org.junit.Assert.assertEquals("44.1kHz / 32bit · Hi-Res 直通", hiRes)
        org.junit.Assert.assertEquals("48kHz / 16bit · USB 路由锁定", locked)
        org.junit.Assert.assertNull(none)
    }
}
