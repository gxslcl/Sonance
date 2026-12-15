package com.sonance.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistMatchingTest {

    @Test
    fun `splits chinese duet with 和 与 及 without breaking single names`() {
        assertEquals(
            listOf("张杰", "张碧晨"),
            MediaRepository.splitArtistNames("张杰和张碧晨")
        )
        assertEquals(
            listOf("周杰伦", "费玉清"),
            MediaRepository.splitArtistNames("周杰伦与费玉清")
        )
        assertEquals(
            listOf("杨和苏"),
            MediaRepository.splitArtistNames("杨和苏")
        )
    }

    @Test
    fun `splits feat brackets and common delimiters`() {
        assertEquals(
            listOf("周杰伦", "费玉清"),
            MediaRepository.splitArtistNames("周杰伦 (feat. 费玉清)")
        )
        assertEquals(
            listOf("陈奕迅", "王菲"),
            MediaRepository.splitArtistNames("陈奕迅 / 王菲")
        )
        assertEquals(
            listOf("Taylor Swift", "Ed Sheeran"),
            MediaRepository.splitArtistNames("Taylor Swift & Ed Sheeran")
        )
    }

    @Test
    fun `normalizes case and extra whitespace for artist merging`() {
        assertEquals(
            MediaRepository.normalizeArtistKey("Taylor Swift"),
            MediaRepository.normalizeArtistKey("  taylor   swift ")
        )
    }
}
