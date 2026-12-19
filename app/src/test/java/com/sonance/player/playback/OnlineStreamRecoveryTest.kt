package com.sonance.player.playback

import androidx.media3.common.PlaybackException
import com.sonance.player.data.lx.LxRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineStreamRecoveryTest {

    @Test
    fun `parseMusicUrlResult handles plain url and structured url with headers`() {
        val plain = LxRuntime.parseMusicUrlResult("  https://cdn.example.com/a.flac?sign=123  ")
        assertEquals("https://cdn.example.com/a.flac?sign=123", plain.first)
        assertTrue(plain.second.isEmpty())

        val structured = LxRuntime.parseMusicUrlResult(
            """{"__sonanceStructured":true,"url":"https://cdn.example.com/b.mp3","headers":{"Referer":"https://y.qq.com/","User-Agent":"CustomUA/1.0"}}"""
        )
        assertEquals("https://cdn.example.com/b.mp3", structured.first)
        assertEquals("https://y.qq.com/", structured.second["Referer"])
        assertEquals("CustomUA/1.0", structured.second["User-Agent"])
    }

    @Test
    fun `computeStreamExpiresAtMs clamps short-lived explicit expiry timestamps`() {
        val now = 1_750_000_000_000L
        // 60 秒后过期的 exp=（Unix 秒），扣 20s 安全余量后应为 now + 40s
        val shortSec = (now / 1000L) + 60L
        val shortUrl = "https://cdn.example.com/track.mp3?exp=$shortSec&sig=abc"
        assertEquals(now + 40_000L, LxRuntime.computeStreamExpiresAtMs(shortUrl, now))

        // 16 进制 wsTime（90 秒后过期）
        val wsHex = ((now / 1000L) + 90L).toString(16)
        val wsUrl = "https://cdn.example.com/track.flac?wsTime=$wsHex"
        assertEquals(now + 70_000L, LxRuntime.computeStreamExpiresAtMs(wsUrl, now))

        // 远超默认 4 分钟寿命（如 1 小时后）仍受默认 TTL 封顶
        val longSec = (now / 1000L) + 3600L
        val longUrl = "https://cdn.example.com/track.mp3?expires=$longSec"
        assertEquals(now + LxRuntime.STREAM_CACHE_TTL_MS, LxRuntime.computeStreamExpiresAtMs(longUrl, now))

        // 无过期参数时回落默认 4 分钟
        assertEquals(
            now + LxRuntime.STREAM_CACHE_TTL_MS,
            LxRuntime.computeStreamExpiresAtMs("https://cdn.example.com/plain.mp3", now)
        )
    }

    @Test
    fun `cacheKeyFor only keys online sources and excludes local and dlna`() {
        assertEquals("sonance_stream:lx:kw:12345", OnlineStreamCache.cacheKeyFor("lx:kw", "12345"))
        assertEquals("sonance_stream:netease:9988", OnlineStreamCache.cacheKeyFor("netease", "9988"))
        assertNull(OnlineStreamCache.cacheKeyFor("local", "123"))
        assertNull(OnlineStreamCache.cacheKeyFor("dlna", "123"))
        assertNull(OnlineStreamCache.cacheKeyFor("", "123"))
        assertNull(OnlineStreamCache.cacheKeyFor("lx:tx", ""))
    }

    @Test
    fun `error classification distinguishes recoverable expired ticket vs local hardware failures`() {
        assertTrue(PlaybackService.isRecoverableStreamError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertTrue(PlaybackService.isRecoverableStreamError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(PlaybackService.isRecoverableStreamError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(PlaybackService.isRecoverableStreamError(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertFalse(PlaybackService.isRecoverableStreamError(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))

        // 403/410/HTML 错页需要清掉可能污染的缓存；单纯网络超时保留已下好的本地分片
        assertTrue(PlaybackService.shouldEvictCacheOnError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertTrue(PlaybackService.shouldEvictCacheOnError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertFalse(PlaybackService.shouldEvictCacheOnError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
    }

    @Test
    fun `kuwo cover normalization and fallback chain handle protocol-relative and playlist relative paths`() {
        assertEquals(
            "https://img1.kuwo.cn/star/userpl2015/10/13/cover.jpg",
            com.sonance.player.data.lx.normalizeKuwoCoverUrl("//img1.kuwo.cn/star/userpl2015/10/13/cover.jpg")
        )
        assertEquals(
            "https://img1.kuwo.cn/star/userpl2015/10/13/cover.jpg",
            com.sonance.player.data.lx.normalizeKuwoCoverUrl("userpl2015/10/13/cover.jpg")
        )
        assertEquals(
            "https://img1.kuwo.cn/star/userpl2015/10/13/cover.jpg",
            com.sonance.player.data.lx.normalizeKuwoCoverUrl("/star/userpl2015/10/13/cover.jpg")
        )
        assertEquals(
            "https://img1.kuwo.cn/star/albumcover/500/s4s3/28/2866314083.jpg",
            com.sonance.player.data.lx.normalizeKuwoCoverUrl("http://img1.kwcdn.kuwo.cn/star/albumcover/500/s4s3/28/2866314083.jpg")
        )
        assertNull(com.sonance.player.data.lx.normalizeKuwoCoverUrl("undefined"))

        val fallbacks = com.sonance.player.data.OnlineCover.coverFallbackUrls(
            "https://img4.kuwo.cn/star/albumcover/500/12/34/56.jpg"
        )
        assertTrue(fallbacks.contains("https://img4.kuwo.cn/star/albumcover/500/12/34/56.jpg"))
        assertTrue(fallbacks.contains("https://img4.kuwo.cn/star/albumcover/240/12/34/56.jpg"))
        assertTrue(fallbacks.contains("https://img4.kuwo.cn/star/albumcover/120/12/34/56.jpg"))
        assertTrue(fallbacks.contains("http://img4.kuwo.cn/star/albumcover/500/12/34/56.jpg"))
    }
}
