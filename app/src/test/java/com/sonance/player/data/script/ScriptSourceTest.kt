package com.sonance.player.data.script

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 脚本返回值 → 宿主模型 的解析约定。
 *
 * 重点覆盖跨源兜底与展示相关字段：默认平台前缀、`hasMaster` 母带标记、
 * 封面只认 http(s)、时长单位换算、歌单条目缺省值，以及缩略图 URL 变换。
 */
class ScriptSourceTest {

    // ===== 曲目解析 =====

    @Test
    fun `最简曲目补全默认值`() {
        val t = ScriptSource.parseScriptTrack(JSONObject("""{"id":"186016","title":"晴天"}"""))!!
        assertEquals("186016", t.remoteId)
        assertEquals("晴天", t.title)
        assertEquals("", t.artist)
        assertEquals("", t.album)
        assertEquals(0L, t.durationMs)
        assertNull(t.coverUrl)
        assertTrue(t.playable)
        assertFalse(t.vip)
        assertNull(t.unavailableReason)
        assertFalse(t.hasMaster)
    }

    @Test
    fun `缺 id 时退回 remoteId 且 0 视为无效`() {
        val t = ScriptSource.parseScriptTrack(JSONObject("""{"remoteId":"abc","name":"歌名"}"""))!!
        assertEquals("abc", t.remoteId)
        assertEquals("歌名", t.title)

        assertNull(ScriptSource.parseScriptTrack(JSONObject("""{"id":"0","title":"x"}""")))
        assertNull(ScriptSource.parseScriptTrack(JSONObject("""{"id":"","title":"x"}""")))
        assertNull(ScriptSource.parseScriptTrack(JSONObject("""{"id":"1"}""")))
    }

    @Test
    fun `无冒号 id 按默认平台补前缀`() {
        val wy = ScriptSource.parseScriptTrack(JSONObject("""{"id":"123","title":"t"}"""), "wy")!!
        assertEquals("wy:123", wy.remoteId)

        val kw = ScriptSource.parseScriptTrack(JSONObject("""{"id":"123","title":"t"}"""), "kw")!!
        assertEquals("kw:123", kw.remoteId)

        // 已带平台前缀的不重复补
        val tx = ScriptSource.parseScriptTrack(JSONObject("""{"id":"tx:9","title":"t"}"""), "wy")!!
        assertEquals("tx:9", tx.remoteId)

        // 未指定默认平台时保持原样
        val raw = ScriptSource.parseScriptTrack(JSONObject("""{"id":"123","title":"t"}"""))!!
        assertEquals("123", raw.remoteId)
    }

    @Test
    fun `字段别名与时长单位换算`() {
        val t = ScriptSource.parseScriptTrack(
            JSONObject(
                """{"id":"1","title":"","name":"别名歌名","artist":"","singer":"别名歌手","album":"专辑","duration":215,"cover":"https://img.example/a.jpg","playable":false,"vip":true,"unavailableReason":"无版权","hasMaster":true}"""
            )
        )!!
        assertEquals("别名歌名", t.title)
        assertEquals("别名歌手", t.artist)
        assertEquals("专辑", t.album)
        assertEquals(215_000L, t.durationMs)
        assertEquals("https://img.example/a.jpg", t.coverUrl)
        assertFalse(t.playable)
        assertTrue(t.vip)
        assertEquals("无版权", t.unavailableReason)
        assertTrue(t.hasMaster)
    }

    @Test
    fun `durationMs 优先于秒数且封面只接受 http`() {
        val t = ScriptSource.parseScriptTrack(
            JSONObject("""{"id":"1","title":"t","durationMs":12345,"duration":99,"cover":"javascript:alert(1)"}""")
        )!!
        assertEquals(12345L, t.durationMs)
        assertNull(t.coverUrl)

        val httpCover = ScriptSource.parseScriptTrack(
            JSONObject("""{"id":"1","title":"t","cover":"http://img.example/b.jpg"}""")
        )!!
        assertEquals("http://img.example/b.jpg", httpCover.coverUrl)
    }

    // ===== 歌单解析 =====

    @Test
    fun `歌单解析别名与默认平台`() {
        val p = ScriptSource.parseScriptPlaylist(
            JSONObject("""{"id":"42","title":"歌单名","creatorName":"作者","total":18,"cover":"https://img.example/p.jpg"}""")
        )!!
        assertEquals("wy:42", p.remoteId)
        assertEquals("歌单名", p.name)
        assertEquals("https://img.example/p.jpg", p.coverUrl)
        assertEquals(18, p.trackCount)
        assertEquals("作者", p.creatorName)

        val p2 = ScriptSource.parseScriptPlaylist(
            JSONObject("""{"id":"kw:7","name":"酷我歌单","trackCount":5,"creator":"c"}""")
        )!!
        assertEquals("kw:7", p2.remoteId)
        assertEquals(5, p2.trackCount)
        assertEquals("c", p2.creatorName)

        assertNull(ScriptSource.parseScriptPlaylist(JSONObject("""{"id":"0","name":"x"}""")))
        assertNull(ScriptSource.parseScriptPlaylist(JSONObject("""{"id":"1"}""")))
    }

    // ===== 音源 id =====

    @Test
    fun `脚本音源 id 往返解析`() {
        assertEquals("scr:demo", ScriptSource.sourceIdFor("demo"))
        assertEquals("demo", ScriptSource.scriptIdFromSource("scr:demo"))
        assertNull(ScriptSource.scriptIdFromSource("netease"))
        assertNull(ScriptSource.scriptIdFromSource("scr:"))
        assertNull(ScriptSource.scriptIdFromSource(null))
    }

    // ===== 音质与格式 =====

    @Test
    fun `音质档位查找与默认值`() {
        assertEquals(ScriptTier.HIGH, ScriptTier.byId(null))
        assertEquals(ScriptTier.HIGH, ScriptTier.byId("unknown"))
        assertEquals(ScriptTier.LOSSLESS, ScriptTier.byId("lossless"))
        // 只保留明文可播档位，不含母带 / 全景声
        assertEquals(
            listOf("mp3_128", "mp3_320", "lossless", "hires"),
            ScriptTier.entries.map { it.id }
        )
    }

    @Test
    fun `音频格式归一化`() {
        assertEquals("flac", ScriptSource.normalizeScriptFormat("flac", "https://x/a"))
        assertEquals("flac", ScriptSource.normalizeScriptFormat("", "https://x/a.flac?sign=1"))
        assertEquals("flac", ScriptSource.normalizeScriptFormat("FLAC 24bit", "https://x/a"))
        assertEquals("mp3", ScriptSource.normalizeScriptFormat("mpeg", "https://x/a"))
        assertEquals("mp3", ScriptSource.normalizeScriptFormat("", "https://x/a.mp3"))
        assertEquals("m4a", ScriptSource.normalizeScriptFormat("aac", "https://x/a"))
        assertEquals("m4a", ScriptSource.normalizeScriptFormat("", "https://x/a.m4a"))
        assertEquals("ogg", ScriptSource.normalizeScriptFormat("oga", "https://x/a"))
        assertEquals("wav", ScriptSource.normalizeScriptFormat("wav", "https://x/a"))
    }

    // ===== 封面缩略图 =====

    @Test
    fun `网易云封面追加或替换 param`() {
        assertEquals(
            "https://p1.music.126.net/a.jpg?param=200y200",
            ScriptSource.scriptThumbUrl("https://p1.music.126.net/a.jpg", 200)
        )
        assertEquals(
            "https://p1.music.126.net/a.jpg?x=1&param=300y300",
            ScriptSource.scriptThumbUrl("https://p1.music.126.net/a.jpg?x=1&param=100y100", 300)
        )
    }

    @Test
    fun `QQ 封面替换尺寸段`() {
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R200x200M000abc.jpg",
            ScriptSource.scriptThumbUrl("https://y.gtimg.cn/music/photo_new/T002R800x800M000abc.jpg", 200)
        )
    }

    @Test
    fun `酷我封面按档位替换`() {
        assertEquals(
            "https://img1.kuwo.cn/star/albumcover/200/aa.jpg",
            ScriptSource.scriptThumbUrl("https://img1.kuwo.cn/star/albumcover/500/aa.jpg", 200)
        )
        // pic_music 只取固定档位里刚好不小于目标的第一档
        assertEquals(
            "https://img1.kuwo.cn/pic_music/300/bb.jpg",
            ScriptSource.scriptThumbUrl("https://img1.kuwo.cn/pic_music/120/bb.jpg", 200)
        )
        assertEquals(
            "https://img1.kuwo.cn/pic_music/700/bb.jpg",
            ScriptSource.scriptThumbUrl("https://img1.kuwo.cn/pic_music/120/bb.jpg", 640)
        )
    }

    @Test
    fun `未知域名或空地址原样返回`() {
        assertEquals("", ScriptSource.scriptThumbUrl("", 200))
        assertEquals("https://example.com/a.jpg", ScriptSource.scriptThumbUrl("https://example.com/a.jpg", 200))
        // 尺寸被夹紧到 [40, 640]
        assertTrue(ScriptSource.scriptThumbUrl("https://p1.music.126.net/a.jpg", 9999).endsWith("param=640y640"))
    }
}
