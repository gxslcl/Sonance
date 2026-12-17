package com.sonance.player.data.webdav

import androidx.compose.runtime.Immutable

/**
 * WebDAV 曲目播放与缓存策略。
 */
enum class WebDavPlayMode(val id: String, val label: String, val desc: String) {
    /** 边下边播并写入在线流 LRU 分片缓存（切歌秒开，已播区间本地随机寻址） */
    STREAM_CACHE("stream", "边下边播并缓存", "推荐 · 切歌秒开省等待"),

    /** 完整下载到本机 WebDAV 音频缓存后再开始播放（适合弱网或大体积无损母带） */
    CACHE_BEFORE_PLAY("full_cache", "完整缓存后播放", "适合弱网大体积无损");

    companion object {
        fun fromId(raw: String?): WebDavPlayMode =
            entries.firstOrNull { it.id == raw } ?: STREAM_CACHE
    }
}

/**
 * 一个 WebDAV 云盘 / NAS 服务器配置。
 * 密码等敏感字段不会以明文落盘，由 [WebDavCredentialStore] 使用 Keystore AES-GCM 加密持久化。
 */
@Immutable
data class WebDavServer(
    val id: String,
    val name: String,
    val serverUrl: String,
    val rootPath: String = "/",
    val username: String = "",
    val password: String = "",
    val allowInsecureHttp: Boolean = false,
    val playMode: WebDavPlayMode = WebDavPlayMode.STREAM_CACHE
) {
    val isHttps: Boolean
        get() = serverUrl.trim().lowercase().startsWith("https://")

    val normalizedRootPath: String
        get() = normalizeWebDavPath(rootPath)
}

sealed interface WebDavEntry {
    val path: String
    val name: String
    val lastModifiedMs: Long
}

@Immutable
data class WebDavFolder(
    val href: String,
    override val path: String,
    override val name: String,
    override val lastModifiedMs: Long = 0L
) : WebDavEntry

@Immutable
data class WebDavAudioFile(
    val href: String,
    override val path: String,
    override val name: String,
    val title: String,
    val artist: String,
    val ext: String,
    val sizeBytes: Long = 0L,
    override val lastModifiedMs: Long = 0L,
    val resourceUrl: String,
    val mimeType: String = "audio/*"
) : WebDavEntry {
    val isHiResCandidate: Boolean
        get() = ext in HI_RES_EXTS

    companion object {
        private val HI_RES_EXTS = setOf("FLAC", "WAV", "ALAC", "AIFF", "AIF", "DSF", "DFF", "WV", "APE")
    }
}

@Immutable
data class WebDavBreadcrumb(
    val path: String,
    val label: String
)

@Immutable
data class WebDavBrowseResult(
    val currentPath: String,
    val folders: List<WebDavFolder>,
    val audios: List<WebDavAudioFile>,
    val siblingLrcByStem: Map<String, String> = emptyMap(),
    val folderCoverUrl: String? = null
)

@Immutable
data class WebDavTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val folderCount: Int = 0,
    val audioCount: Int = 0,
    val message: String
)

fun normalizeWebDavPath(raw: String?): String {
    val trimmed = raw?.trim().orEmpty().replace('\\', '/')
    if (trimmed.isEmpty() || trimmed == "/") return "/"
    val collapsed = trimmed.replace(Regex("/+"), "/")
    val withLeading = if (collapsed.startsWith("/")) collapsed else "/$collapsed"
    return withLeading.trimEnd('/').ifEmpty { "/" }
}
