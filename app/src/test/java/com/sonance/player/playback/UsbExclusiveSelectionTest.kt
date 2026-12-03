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
}
