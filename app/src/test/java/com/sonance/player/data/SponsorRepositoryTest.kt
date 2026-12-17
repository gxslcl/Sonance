package com.sonance.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SponsorRepositoryTest {

    @Test
    fun parseSponsorsJson_parsesArrayAndObjectFormats() {
        val arrayJson = """
            [
              { "name": "  林间听雨 ", "vip": true, "times": 3, "date": "2026.08", "msg": "加油" },
              { "name": "晚风微凉" },
              { "name": "   " },
              "纯字符串昵称"
            ]
        """.trimIndent()

        val parsed = SponsorRepository.parseSponsorsJson(arrayJson)
        assertEquals(3, parsed.size)
        assertEquals("林间听雨", parsed[0].name)
        assertTrue(parsed[0].vip)
        assertEquals(3, parsed[0].times)
        assertEquals("2026.08", parsed[0].date)
        assertEquals("加油", parsed[0].msg)

        assertEquals("晚风微凉", parsed[1].name)
        assertFalse(parsed[1].vip)
        assertEquals(1, parsed[1].times)
        assertEquals("", parsed[1].msg)

        assertEquals("纯字符串昵称", parsed[2].name)

        val wrappedJson = """{ "sponsors": [ { "name": "陈墨", "vip": true } ] }"""
        val wrapped = SponsorRepository.parseSponsorsJson(wrappedJson)
        assertEquals(1, wrapped.size)
        assertEquals("陈墨", wrapped[0].name)
        assertTrue(wrapped[0].vip)
    }

    @Test
    fun parseSponsorsJson_ignoresInvalidOrEmptyPayloads() {
        assertTrue(SponsorRepository.parseSponsorsJson("").isEmpty())
        assertTrue(SponsorRepository.parseSponsorsJson("{broken json").isEmpty())
        assertTrue(SponsorRepository.parseSponsorsJson("""{"other":[]}""").isEmpty())
    }

    @Test
    fun soundwaveForName_isDeterministicAndBounded() {
        val w1 = SponsorRepository.soundwaveForName("林间听雨")
        val w2 = SponsorRepository.soundwaveForName("林间听雨")
        val w3 = SponsorRepository.soundwaveForName("晚风微凉")
        assertEquals(21, w1.size)
        assertEquals(w1, w2)
        assertTrue(w1 != w3)
        assertTrue(w1.all { it in 0.24f..1.0f })
    }

    @Test
    fun repoRootSponsorsJson_matchesBuiltinSponsors() {
        val candidates = listOf(File("sponsors.json"), File("../sponsors.json"))
        val file = candidates.firstOrNull { it.exists() }
        if (file != null) {
            val parsed = SponsorRepository.parseSponsorsJson(file.readText(Charsets.UTF_8))
            assertEquals("sponsors.json should match BUILTIN_SPONSORS", SponsorRepository.BUILTIN_SPONSORS, parsed)
        }
    }
}
