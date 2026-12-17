package com.sonance.player.data.webdav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavClientTest {

    @Test
    fun `validateServerUrl enforces HTTPS unless allowInsecureHttp is enabled`() {
        val httpsOk = WebDavServer(
            id = "1",
            name = "坚果云",
            serverUrl = "https://dav.jianguoyun.com/dav",
            allowInsecureHttp = false
        )
        assertNull(WebDavClient.validateServerUrl(httpsOk))

        val httpBlocked = httpsOk.copy(serverUrl = "http://192.168.1.10:5244/dav", allowInsecureHttp = false)
        assertNotNull(WebDavClient.validateServerUrl(httpBlocked))

        val httpAllowed = httpBlocked.copy(allowInsecureHttp = true)
        assertNull(WebDavClient.validateServerUrl(httpAllowed))
    }

    @Test
    fun `buildTargetUrl encodes CJK and spaces cleanly without double slashes`() {
        val url = WebDavClient.buildTargetUrl(
            serverUrl = "https://music.example.com/dav/",
            relativeOrFullPath = "/无损音乐/周杰伦 合集",
            ensureTrailingSlash = true
        )
        assertEquals(
            "https://music.example.com/dav/%E6%97%A0%E6%8D%9F%E9%9F%B3%E4%B9%90/%E5%91%A8%E6%9D%B0%E4%BC%A6%20%E5%90%88%E9%9B%86/",
            url
        )
    }

    @Test
    fun `parsePropfindXml extracts folders audios sibling lrc and folder cover while skipping self`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/dav/%E9%9F%B3%E4%B9%90/</D:href>
                <D:propstat>
                  <D:prop>
                    <D:resourcetype><D:collection/></D:resourcetype>
                    <D:displayname>音乐</D:displayname>
                  </D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/%E9%9F%B3%E4%B9%90/%E5%8D%8E%E8%AF%AD/</D:href>
                <D:propstat>
                  <D:prop>
                    <D:resourcetype><D:collection/></D:resourcetype>
                    <D:displayname>华语</D:displayname>
                  </D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/%E9%9F%B3%E4%B9%90/01.%20%E5%91%A8%E6%9D%B0%E4%BC%A6%20-%20%E6%99%B4%E5%A4%A9.flac</D:href>
                <D:propstat>
                  <D:prop>
                    <D:resourcetype/>
                    <D:displayname>01. 周杰伦 - 晴天.flac</D:displayname>
                    <D:getcontentlength>42800123</D:getcontentlength>
                    <D:getcontenttype>audio/flac</D:getcontenttype>
                  </D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/%E9%9F%B3%E4%B9%90/01.%20%E5%91%A8%E6%9D%B0%E4%BC%A6%20-%20%E6%99%B4%E5%A4%A9.lrc</D:href>
                <D:propstat>
                  <D:prop><D:resourcetype/></D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/%E9%9F%B3%E4%B9%90/cover.jpg</D:href>
                <D:propstat>
                  <D:prop><D:resourcetype/></D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val result = WebDavClient.parsePropfindXml(
            xml = xml,
            serverUrl = "https://nas.example.com/dav",
            requestedDirPath = "/音乐"
        )

        assertEquals(1, result.folders.size)
        assertEquals("华语", result.folders.first().name)
        assertEquals("/音乐/华语", result.folders.first().path)

        assertEquals(1, result.audios.size)
        val audio = result.audios.first()
        assertEquals("周杰伦", audio.artist)
        assertEquals("晴天", audio.title)
        assertEquals("FLAC", audio.ext)
        assertEquals(42800123L, audio.sizeBytes)
        assertTrue(audio.isHiResCandidate)

        assertTrue(result.siblingLrcByStem.containsKey("01. 周杰伦 - 晴天"))
        assertNotNull(result.folderCoverUrl)
    }

    @Test
    fun `credential json roundtrip preserves all server fields`() {
        val original = listOf(
            WebDavServer(
                id = "srv-1",
                name = "群晖无损",
                serverUrl = "https://nas.test:5006",
                rootPath = "/music",
                username = "alice",
                password = "s3cr3t!@#",
                allowInsecureHttp = false,
                playMode = WebDavPlayMode.CACHE_BEFORE_PLAY
            )
        )
        val encoded = WebDavCredentialStore.encodeServersJson(original)
        val decoded = WebDavCredentialStore.parseServersJson(encoded)
        assertEquals(original, decoded)
    }
}
