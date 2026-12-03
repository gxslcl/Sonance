package com.sonance.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MojibakeRepairTest {

    @Test
    fun `repairs UTF-8 bytes misdecoded as ISO-8859-1 Japanese title and album`() {
        val originalTitle = "好きなように踊りたいの"
        val mojibakeTitle = String(originalTitle.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
        assertEquals(originalTitle, ExternalAudioResolver.repairMojibake(mojibakeTitle))

        val originalAlbum = "ZARD Best Request ～35th Anniversary～"
        val mojibakeAlbum = String(originalAlbum.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
        assertEquals(originalAlbum, ExternalAudioResolver.repairMojibake(mojibakeAlbum))
    }

    @Test
    fun `preserves normal ASCII, CJK, and accented Latin strings untouched`() {
        assertEquals("In The End (压迫感小曲)", ExternalAudioResolver.repairMojibake("In The End (压迫感小曲)"))
        assertEquals("不思議ね...", ExternalAudioResolver.repairMojibake("不思議ね..."))
        assertEquals("Café del Mar - Édith Piaf", ExternalAudioResolver.repairMojibake("Café del Mar - Édith Piaf"))
        assertEquals("ZARD", ExternalAudioResolver.repairMojibake("ZARD"))
    }
}
