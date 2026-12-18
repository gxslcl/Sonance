package com.sonance.player.data.script

import com.sonance.player.data.OnlineSource
import com.sonance.player.data.Prefs
import com.sonance.player.data.RemotePlaylist
import com.sonance.player.data.RemotePlaylistPage
import com.sonance.player.data.RemoteSearchPage
import com.sonance.player.data.RemoteTrack
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 把 `sonance-script` 容器里的统一音源脚本适配为 [OnlineSource]。
 *
 * 脚本负责跨平台聚合（酷我 + 网易云 + QQ）、取流降档与跨源兜底，本类只做：
 * - 调用脚本处理器（`search / streamUrl / playlistDetail / searchPlaylists /
 *   recommendedPlaylists / recommendedTracks / lyric`）
 * - 解析返回结构、补全 id 前缀与字段默认值（与脚本作者的宿主约定一致）
 * - 缓存已解析的播放地址与元信息，供同步的 `streamUrl` / 播放层查询
 */
class ScriptSource(
    private val repo: ScriptRepository,
    private val runtime: ScriptRuntime,
    val record: ScriptRecord
) : OnlineSource {

    override val id: String = sourceIdFor(record.id)
    override val label: String = record.name.ifBlank { "音源脚本" }

    private val prefs = Prefs(repo.appContext)

    private data class CachedStream(
        val tierId: String,
        val url: String,
        val qualityLabel: String?,
        val format: String?,
        val expiresAtMs: Long
    )

    private data class LastMeta(
        val url: String? = null,
        val qualityLabel: String? = null,
        val format: String? = null,
        val error: String? = null,
        val updatedAtMs: Long = 0L,
        val expiresAtMs: Long = 0L
    )

    private val streamCache = ConcurrentHashMap<String, CachedStream>()
    private val lastMeta = ConcurrentHashMap<String, LastMeta>()

    // ==================== 搜索 ====================

    override suspend fun search(query: String, limit: Int, offset: Int): RemoteSearchPage? {
        val args = JSONObject().apply {
            put("q", query)
            put("limit", limit.coerceIn(1, 50))
            put("offset", offset.coerceAtLeast(0))
        }
        val text = invokeRaw("search", args) ?: return null
        if (text.isBlank() || text == "null") return RemoteSearchPage(emptyList(), 0)
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (o.has("error") && !o.has("tracks")) return null
        val arr = o.optJSONArray("tracks") ?: return RemoteSearchPage(emptyList(), 0)
        val tracks = parseTrackArray(arr, defaultPlatform = null)
        if (tracks.isNotEmpty()) repo.rememberTrackHints(tracks)
        return RemoteSearchPage(tracks = tracks, total = o.optInt("total", -1))
    }

    override suspend fun searchPlaylists(query: String, limit: Int, offset: Int): RemotePlaylistPage? {
        val args = JSONObject().apply {
            put("q", query)
            put("limit", limit.coerceIn(1, 50))
            put("offset", offset.coerceAtLeast(0))
        }
        val text = invokeRaw("searchPlaylists", args) ?: return null
        if (text.isBlank() || text == "null") return null
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (o.has("error") && !o.has("playlists")) return null
        val arr = o.optJSONArray("playlists") ?: return RemotePlaylistPage(emptyList(), 0)
        val playlists = parsePlaylistArray(arr)
        return RemotePlaylistPage(playlists = playlists, total = o.optInt("total", -1))
    }

    override suspend fun recommendedPlaylists(limit: Int): List<RemotePlaylist>? {
        val args = JSONObject().apply { put("limit", limit.coerceIn(1, 50)) }
        val text = invokeRaw("recommendedPlaylists", args) ?: return null
        if (text.isBlank() || text == "null") return null
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (o.has("error") && !o.has("playlists")) return null
        val arr = o.optJSONArray("playlists") ?: return emptyList()
        return parsePlaylistArray(arr)
    }

    /** 首页推荐单曲（脚本扩展能力，非 [OnlineSource] 标准接口） */
    suspend fun recommendedTracks(limit: Int): List<RemoteTrack>? {
        val args = JSONObject().apply { put("limit", limit.coerceIn(1, 50)) }
        val text = invokeRaw("recommendedTracks", args) ?: return null
        if (text.isBlank() || text == "null") return null
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (o.has("error") && !o.has("tracks")) return null
        val arr = o.optJSONArray("tracks") ?: return emptyList()
        val tracks = parseTrackArray(arr, defaultPlatform = "wy")
        if (tracks.isNotEmpty()) repo.rememberTrackHints(tracks)
        return tracks
    }

    override suspend fun playlistTracks(playlistId: String): List<RemoteTrack>? {
        val raw = playlistId.trim()
        if (raw.isEmpty()) return null
        val hasPrefix = raw.contains(":")
        val platform = if (hasPrefix) raw.substringBefore(":").lowercase(Locale.ROOT) else "wy"
        val rid = if (hasPrefix) raw.substringAfter(":") else raw
        val action = when (platform) {
            "kw" -> "playlistDetailKw"
            "tx" -> "playlistDetailTx"
            else -> "playlistDetail"
        }
        val args = JSONObject().apply { put("id", rid) }
        val text = invokeRaw(action, args) ?: return null
        if (text.isBlank() || text == "null") return null
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (o.has("error") && !o.has("tracks")) return null
        val arr = o.optJSONArray("tracks") ?: return emptyList()
        val defaultPlatform = when (platform) {
            "kw" -> "kw"
            "tx" -> "tx"
            else -> "wy"
        }
        val tracks = parseTrackArray(arr, defaultPlatform = defaultPlatform)
        if (tracks.isNotEmpty()) repo.rememberTrackHints(tracks)
        return tracks
    }

    // ==================== 取流 ====================

    override fun streamUrl(remoteId: String): String {
        val meta = lastMeta[remoteId] ?: return ""
        val url = meta.url.orEmpty()
        if (url.isBlank()) return ""
        val now = System.currentTimeMillis()
        val exp = if (meta.expiresAtMs > 0L) meta.expiresAtMs else meta.updatedAtMs + STREAM_TTL_MS
        return if (now < exp) url else ""
    }

    override fun hasFreshStream(remoteId: String): Boolean = streamUrl(remoteId).isNotBlank()

    override fun invalidateStream(remoteId: String) {
        streamCache.remove(remoteId)
        lastMeta.remove(remoteId)
    }

    override suspend fun resolveStream(remoteId: String): String? =
        resolveStreamInternal(remoteId, expectedDurationMs = 0L)

    override suspend fun resolveStream(remoteId: String, expectedDurationMs: Long): String? =
        resolveStreamInternal(remoteId, expectedDurationMs)

    override suspend fun resolveDownloadStream(remoteId: String, expectedDurationMs: Long): String? =
        resolveStreamInternal(remoteId, expectedDurationMs)

    private suspend fun resolveStreamInternal(remoteId: String, expectedDurationMs: Long): String? {
        val tier = ScriptTier.byId(prefs.scriptQuality)
        val now = System.currentTimeMillis()
        streamCache[remoteId]?.let { cached ->
            if (cached.url.isNotBlank() && cached.tierId == tier.id && cached.expiresAtMs > now) {
                return cached.url
            }
            if (cached.tierId != tier.id) streamCache.remove(remoteId)
        }

        val hint = repo.getTrackHint(remoteId)
        val title = hint?.title.orEmpty()
        val artist = hint?.artist.orEmpty()
        val album = hint?.album.orEmpty()
        val durationMs = hint?.durationMs?.takeIf { it > 0L } ?: expectedDurationMs

        val args = JSONObject().apply {
            put("id", remoteId)
            put("tier", tier.id)
            if (title.isNotBlank()) put("title", title)
            if (artist.isNotBlank()) put("artist", artist)
            if (album.isNotBlank()) put("album", album)
            put("durationMs", durationMs)
        }
        val text = invokeRaw("streamUrl", args)
        if (text.isNullOrBlank() || text == "null") {
            val err = "音源脚本未返回播放地址"
            lastMeta[remoteId] = LastMeta(error = err, updatedAtMs = now)
            return null
        }
        val o = runCatching { JSONObject(text) }.getOrNull()
        if (o == null) {
            lastMeta[remoteId] = LastMeta(error = "音源脚本返回数据异常", updatedAtMs = now)
            return null
        }
        val errText = o.optString("error", "").trim()
        if (errText.isNotEmpty()) {
            lastMeta[remoteId] = LastMeta(error = errText, updatedAtMs = now)
            return null
        }
        val url = o.optString("url", "").trim()
        if (url.isBlank() ||
            !(url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))
        ) {
            lastMeta[remoteId] = LastMeta(error = "音源返回了无效的音频地址", updatedAtMs = now)
            return null
        }
        if (o.optBoolean("encrypted", false)) {
            val err = "该曲目的${tier.title}为加密容器，本机暂不支持，请切换较低音质"
            lastMeta[remoteId] = LastMeta(error = err, updatedAtMs = now)
            return null
        }
        val format = normalizeScriptFormat(o.optString("format", ""), url)
        val qualityLabel = o.optString("quality", "").trim().ifEmpty { tier.badge }
        val expiresAt = now + STREAM_TTL_MS
        streamCache[remoteId] = CachedStream(
            tierId = tier.id,
            url = url,
            qualityLabel = qualityLabel,
            format = format,
            expiresAtMs = expiresAt
        )
        lastMeta[remoteId] = LastMeta(
            url = url,
            qualityLabel = qualityLabel,
            format = format,
            error = null,
            updatedAtMs = now,
            expiresAtMs = expiresAt
        )
        return url
    }

    override fun lastStreamError(remoteId: String): String? = lastMeta[remoteId]?.error

    override fun streamQualityLabel(remoteId: String): String? =
        lastMeta[remoteId]?.takeIf { it.url != null }?.qualityLabel

    override fun streamFormat(remoteId: String): String? =
        lastMeta[remoteId]?.takeIf { it.url != null }?.format

    override fun thumbUrl(url: String, px: Int): String = scriptThumbUrl(url, px)

    // ==================== 内部 ====================

    /**
     * 调用脚本处理器并把原始结果文本带回来。
     * @return 脚本返回值 JSON 文本；调用失败（初始化失败 / 超时 / 异常）时为 null
     */
    private suspend fun invokeRaw(action: String, args: JSONObject): String? {
        val js = repo.plaintext() ?: return null
        return runCatching {
            runtime.invoke(record.id, js, action, args.toString())
        }.getOrNull()
    }

    private fun parseTrackArray(
        arr: org.json.JSONArray,
        defaultPlatform: String?
    ): List<RemoteTrack> {
        val out = ArrayList<RemoteTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val track = parseScriptTrack(o, defaultPlatform) ?: continue
            out.add(track)
        }
        return out
    }

    private fun parsePlaylistArray(arr: org.json.JSONArray): List<RemotePlaylist> {
        val out = ArrayList<RemotePlaylist>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val p = parseScriptPlaylist(o) ?: continue
            out.add(p)
        }
        return out
    }

    companion object {
        const val SOURCE_PREFIX = "scr:"

        /** 取流地址缓存时长（脚本自身缓存 45s，宿主侧缓存更久以复用签名地址） */
        private const val STREAM_TTL_MS = 240_000L

        fun sourceIdFor(scriptId: String): String = "$SOURCE_PREFIX$scriptId"

        fun scriptIdFromSource(sourceId: String?): String? {
            if (sourceId == null || !sourceId.startsWith(SOURCE_PREFIX)) return null
            return sourceId.removePrefix(SOURCE_PREFIX).trim().takeIf { it.isNotEmpty() }
        }

        /** 单条曲目解析（按脚本作者宿主约定补默认值），无效条目返回 null */
        internal fun parseScriptTrack(o: JSONObject, defaultPlatform: String? = null): RemoteTrack? {
            var id = o.optString("id", "").trim()
            if (id.isEmpty()) id = o.optString("remoteId", "").trim()
            if (id.isEmpty() || id == "0") return null
            if (defaultPlatform != null && !id.contains(":")) id = "$defaultPlatform:$id"

            var title = o.optString("title", "").trim()
            if (title.isEmpty()) title = o.optString("name", "").trim()
            if (title.isEmpty()) return null

            var artist = o.optString("artist", "").trim()
            if (artist.isEmpty()) artist = o.optString("singer", "").trim()
            val album = o.optString("album", "").trim()

            var durationMs = o.optLong("durationMs", 0L)
            if (durationMs <= 0L) {
                val sec = o.optLong("duration", 0L)
                if (sec > 0L) durationMs = sec * 1000L
            }
            val cover = o.optString("cover", "").trim()
                .takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            val playable = if (o.has("playable")) o.optBoolean("playable", true) else true
            val vip = if (o.has("vip")) o.optBoolean("vip", false) else false
            val unavailableReason = o.optString("unavailableReason", "").trim().ifEmpty { null }
            val hasMaster = if (o.has("hasMaster")) o.optBoolean("hasMaster", false) else false

            return RemoteTrack(
                remoteId = id,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                coverUrl = cover,
                playable = playable,
                vip = vip,
                unavailableReason = unavailableReason,
                hasMaster = hasMaster
            )
        }

        internal fun parseScriptPlaylist(o: JSONObject): RemotePlaylist? {
            var id = o.optString("id", "").trim()
            if (id.isEmpty()) id = o.optString("remoteId", "").trim()
            if (id.isEmpty() || id == "0") return null
            if (!id.contains(":")) id = "wy:$id"

            var name = o.optString("name", "").trim()
            if (name.isEmpty()) name = o.optString("title", "").trim()
            if (name.isEmpty()) return null

            val cover = o.optString("cover", "").trim()
                .takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            var count = o.optInt("trackCount", 0)
            if (count <= 0) count = o.optInt("total", 0)
            var creator = o.optString("creator", "").trim()
            if (creator.isEmpty()) creator = o.optString("creatorName", "").trim()

            return RemotePlaylist(
                remoteId = id,
                name = name,
                coverUrl = cover,
                trackCount = count.coerceAtLeast(0),
                creatorName = creator
            )
        }

        internal fun normalizeScriptFormat(rawFormat: String, url: String): String {
            val f = rawFormat.trim().lowercase(Locale.ROOT)
            return when {
                f == "flac" || f.contains("flac") -> "flac"
                f == "mp3" || f == "mpeg" -> "mp3"
                f == "m4a" || f == "mp4" || f == "aac" -> "m4a"
                f == "ogg" || f == "oga" -> "ogg"
                f == "wav" -> "wav"
                f.isNotEmpty() -> f
                url.contains(".flac", ignoreCase = true) -> "flac"
                url.contains(".m4a", ignoreCase = true) || url.contains(".mp4", ignoreCase = true) -> "m4a"
                url.contains(".ogg", ignoreCase = true) -> "ogg"
                else -> "mp3"
            }
        }

        /**
         * 封面缩略图地址变换（与脚本 `uniThumb` 等价，纯 Kotlin 实现避免组合期跨线程调 JS）。
         * - 网易云：追加/替换 `?param={px}y{px}`
         * - QQ：`T002R800x800M000` → `T002R{px}x{px}M000`
         * - 酷我：`albumcover|starheads/{n}/`、`pic_music/{n}/` 换成目标档位
         */
        internal fun scriptThumbUrl(url: String, px: Int): String {
            val u = url.trim()
            if (u.isEmpty()) return url
            val size = px.coerceIn(40, 640)
            if (u.contains("music.126.net") || u.contains("music.163.com")) {
                val regex = Regex("([?&])param=[^&]*")
                if (regex.containsMatchIn(u)) {
                    return regex.replace(u) { m -> m.groupValues[1] + "param=${size}y$size" }
                }
                return u + (if (u.contains("?")) "&" else "?") + "param=${size}y$size"
            }
            if (u.contains("gtimg.cn") || u.contains("qqmusic.qq.com")) {
                val regex = Regex("T002R\\d+x\\d+M000")
                if (regex.containsMatchIn(u)) return regex.replace(u, "T002R${size}x${size}M000")
                return u
            }
            if (u.contains("kuwo.cn")) {
                val coverRegex = Regex("(/(?:albumcover|starheads)/)\\d+/")
                if (coverRegex.containsMatchIn(u)) {
                    return coverRegex.replace(u) { m -> m.groupValues[1] + "$size/" }
                }
                val picRegex = Regex("(/pic_music/)\\d+/")
                if (picRegex.containsMatchIn(u)) {
                    val steps = intArrayOf(120, 300, 500, 700)
                    val pick = steps.firstOrNull { it >= size } ?: steps.last()
                    return picRegex.replace(u) { m -> m.groupValues[1] + "$pick/" }
                }
                return u
            }
            return u
        }
    }
}
