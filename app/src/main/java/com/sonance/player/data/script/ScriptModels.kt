package com.sonance.player.data.script

import androidx.compose.runtime.Immutable

/**
 * 脚本通过 `sonance.register(meta, handlers)` 上报的清单。
 */
data class ScriptManifest(
    val id: String,
    val name: String,
    val actions: List<String>
)

/**
 * 容器里携带的授权/身份信息（解密前即可读到，用于有效期与次数判断）。
 */
data class ScriptContainerInfo(
    val id: String,
    val name: String,
    /** `master` = 作者主文件；`ticket` = 按次授权文件 */
    val kind: String,
    val parent: String,
    /** 过期时间戳（ms）；0 表示永不过期 */
    val expMs: Long,
    /** 剩余可用次数；仅 [kind] == `ticket` 时有意义 */
    val uses: Int
) {
    val isTicket: Boolean get() = kind == "ticket"
}

/**
 * 已导入并校验通过的脚本音源记录。
 */
data class ScriptRecord(
    val id: String,
    val name: String,
    val fileName: String,
    val kind: String,
    val expMs: Long,
    val uses: Int,
    val addedAtMs: Long,
    val actions: List<String>
) {
    val isTicket: Boolean get() = kind == "ticket"
}

/**
 * 脚本音源支持的音质档位。
 *
 * 只列明文可播的档位：母带（`master`）/全景声（`panorama`）在部分平台返回的是加密
 * 容器（`encrypted=true`），本机没有对应的解密代理，放出来只会播不出声。
 */
enum class ScriptTier(
    val id: String,
    val title: String,
    val badge: String
) {
    STANDARD("mp3_128", "标准 128K", "128K"),
    HIGH("mp3_320", "高品 320K", "320K"),
    LOSSLESS("lossless", "无损 FLAC", "无损"),
    HIRES("hires", "Hi-Res 无损", "Hi-Res");

    companion object {
        val DEFAULT: ScriptTier = HIGH

        fun byId(id: String?): ScriptTier =
            entries.firstOrNull { it.id == id?.trim() } ?: DEFAULT
    }
}

/** 曲目元数据提示：脚本取流 / 跨源兜底需要歌名、歌手、专辑、时长 */
data class ScriptTrackHint(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long
)

/** 一次取流的脚本返回结果 */
data class ScriptStreamResult(
    val url: String? = null,
    val qualityLabel: String? = null,
    val format: String? = null,
    val encrypted: Boolean = false,
    val error: String? = null
)
