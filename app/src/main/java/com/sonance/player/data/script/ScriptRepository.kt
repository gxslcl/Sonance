package com.sonance.player.data.script

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import com.sonance.player.data.OnlineSources
import com.sonance.player.data.Prefs
import com.sonance.player.data.RemoteTrack
import com.sonance.player.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 脚本音源（`sonance-script` 加密容器）仓库。
 *
 * 职责：
 * - 解密 / 校验导入的 `.jsx` 容器，按次授权（ticket）在导入时扣减一次并重新打包落盘；
 * - 把容器原文持久化到 `filesDir/script_sources/persisted.jsx`，冷启动自动恢复；
 * - 通过 [ScriptRuntime] 初始化并注册为 `OnlineSources` 里的 `scr:<id>` 音源；
 * - 维护曲目元数据缓存 [trackHints]，供取流时传给脚本做跨源兜底；
 * - 提供歌词抓取（脚本 `lyric` 处理器）。
 */
class ScriptRepository private constructor(context: Context) {

    val appContext: Context = context.applicationContext
    val runtime: ScriptRuntime = ScriptRuntime(appContext)
    private val prefs = Prefs(appContext)

    private val rootDir = File(appContext.filesDir, "script_sources").apply { mkdirs() }
    private val persistedFile = File(rootDir, "persisted.jsx")
    private val metaFile = File(rootDir, "script_meta.json")
    private val fileLock = Any()

    private val trackHints = ConcurrentHashMap<String, ScriptTrackHint>()

    private val _active = MutableStateFlow<ScriptRecord?>(null)
    val active: StateFlow<ScriptRecord?> = _active.asStateFlow()

    @Volatile
    private var plaintext: String? = null

    /** 最近一次启动自动恢复失败的原因（过期 / 次数用尽 / 文件损坏），供设置页展示 */
    @Volatile
    var restoreError: String? = null
        private set

    init {
        restorePersisted()
    }

    /** 把当前激活脚本注册进 [OnlineSources]（`sonance.player.data.OnlineMusic` 的解析映射） */
    fun refreshOnlineSources() {
        val rec = _active.value
        val sources = if (rec != null) {
            listOf(ScriptSource(repo = this, runtime = runtime, record = rec))
        } else {
            emptyList()
        }
        OnlineSources.replaceScriptSources(sources)
    }

    fun plaintext(): String? = plaintext

    /**
     * 从系统文件选择器导入一份容器文件。
     */
    suspend fun importFromUri(uri: Uri): Result<ScriptRecord> = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: "script.jsx"
        val bytes = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return@withContext Result.failure(
            IllegalStateException("无法读取所选音源文件，请授予文件访问权限后重试")
        )
        if (bytes.size > MAX_CONTAINER_BYTES) {
            return@withContext Result.failure(IllegalStateException("音源文件过大（超过 2 MB）"))
        }
        val raw = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
        importContainer(raw, displayName)
    }

    /**
     * 直接读取本机文件导入（需已授予文件访问权限）。
     */
    suspend fun importFromFile(file: File): Result<ScriptRecord> = withContext(Dispatchers.IO) {
        if (!file.isFile) {
            return@withContext Result.failure(IllegalStateException("找不到脚本文件：${file.name}"))
        }
        if (file.length() > MAX_CONTAINER_BYTES) {
            return@withContext Result.failure(IllegalStateException("音源文件过大（超过 2 MB）"))
        }
        val bytes = runCatching { file.readBytes() }.getOrNull()
            ?: return@withContext Result.failure(
                IllegalStateException("无法读取本机脚本文件，请授予「所有文件访问权限」后重试")
            )
        val raw = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
        importContainer(raw, file.name)
    }

    /**
     * 扫描本机常见目录（Download / Documents / 音乐 / 根目录等）下的 `.jsx` 脚本文件。
     * 没有文件访问权限时 listFiles 返回空，结果为空列表。
     */
    fun findLocalScriptFiles(): List<File> {
        @Suppress("DEPRECATION")
        val ext = Environment.getExternalStorageDirectory()
        val roots = buildList {
            if (ext != null) {
                add(File(ext, Environment.DIRECTORY_DOWNLOADS) to 2)
                add(File(ext, Environment.DIRECTORY_DOCUMENTS) to 2)
                add(File(ext, Environment.DIRECTORY_MUSIC) to 1)
                add(ext to 0)
            }
            appContext.getExternalFilesDir(null)?.let { add(it to 2) }
        }
        val found = LinkedHashMap<String, File>()
        var visited = 0
        fun walk(dir: File, depth: Int) {
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (f in children) {
                if (visited >= MAX_SCAN_ENTRIES) return
                visited++
                if (f.isDirectory) {
                    if (depth > 0 && !f.name.startsWith(".") && f.name != "Android") {
                        walk(f, depth - 1)
                    }
                } else if (
                    f.isFile &&
                    f.name.endsWith(".jsx", ignoreCase = true) &&
                    f.length() in 1..MAX_CONTAINER_BYTES.toLong()
                ) {
                    found[f.absolutePath] = f
                }
            }
        }
        roots.forEach { (root, depth) ->
            if (root.isDirectory && root.canRead()) walk(root, depth)
        }
        return found.values.sortedByDescending { it.lastModified() }
    }

    /**
     * 校验并导入一份容器文本：解密 → 握手脚本 → （ticket）扣次数重打包 → 持久化 → 注册音源。
     */
    suspend fun importContainer(rawInput: String, fileName: String): Result<ScriptRecord> =
        withContext(Dispatchers.IO) {
            val raw = rawInput.removePrefix("\uFEFF").trim()
            if (raw.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("音源文件为空"))
            }
            if (!ScriptContainer.looksLikeContainer(raw)) {
                return@withContext Result.failure(
                    IllegalStateException("不是有效的音源脚本容器（.jsx），请确认文件来自作者最新的导出版本")
                )
            }
            val dec = try {
                ScriptContainer.decrypt(raw)
            } catch (e: ScriptContainerException) {
                return@withContext Result.failure(IllegalStateException(e.message ?: "音源文件校验失败"))
            }

            val oldId = _active.value?.id
            val id = sanitizeScriptId(dec.info.id.ifBlank { "all" })
            val init = runtime.ensureInitialized(id, dec.plaintext, forceReload = true)
            val manifest = init.manifest
            if (!init.ok || manifest == null) {
                return@withContext Result.failure(
                    IllegalStateException(init.error ?: "音源脚本初始化失败")
                )
            }

            // ticket：导入即消耗一次，之后用全新 salt/iv 重打包落盘，不再保留原密文
            var storedRaw = raw
            var finalUses = dec.info.uses
            if (dec.info.isTicket) {
                val repacked = try {
                    ScriptContainer.consumeTicketUse(raw)
                } catch (e: Exception) {
                    null
                }
                if (repacked != null) {
                    storedRaw = repacked
                    finalUses = (dec.info.uses - 1).coerceAtLeast(0)
                }
            }

            val record = ScriptRecord(
                id = id,
                name = manifest.name.ifBlank { dec.info.name.ifBlank { fileName } },
                fileName = fileName,
                kind = dec.info.kind,
                expMs = dec.info.expMs,
                uses = finalUses,
                addedAtMs = System.currentTimeMillis(),
                actions = manifest.actions
            )

            synchronized(fileLock) {
                rootDir.mkdirs()
                persistedFile.writeText(storedRaw, Charsets.UTF_8)
                saveMetaLocked(record)
                plaintext = dec.plaintext
                _active.value = record
            }
            restoreError = null
            if (oldId != null && oldId != id) runtime.invalidateScript(oldId)
            refreshOnlineSources()
            Result.success(record)
        }

    fun removeActive() {
        val rec = _active.value
        synchronized(fileLock) {
            runCatching { persistedFile.delete() }
            runCatching { metaFile.delete() }
            plaintext = null
            _active.value = null
            restoreError = null
        }
        rec?.let { runtime.invalidateScript(it.id) }
        refreshOnlineSources()
    }

    fun dismissRestoreError() {
        restoreError = null
    }

    // ==================== 元数据提示 ====================

    fun rememberTrackHints(tracks: List<RemoteTrack>) {
        if (trackHints.size > 2_000) trackHints.clear()
        for (t in tracks) {
            trackHints[t.remoteId] = ScriptTrackHint(
                title = t.title,
                artist = t.artist,
                album = t.album,
                durationMs = t.durationMs
            )
        }
    }

    fun rememberSongHint(song: Song) {
        if (ScriptSource.scriptIdFromSource(song.source) == null) return
        val rid = song.remoteId ?: return
        if (trackHints.size > 2_000) trackHints.clear()
        trackHints[rid] = ScriptTrackHint(
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs
        )
    }

    fun getTrackHint(remoteId: String): ScriptTrackHint? = trackHints[remoteId]

    // ==================== 歌词 ====================

    /**
     * 用脚本的 `lyric` 处理器抓取 LRC（含逐行译文）。
     * 返回 null 表示脚本不可用或未取到。
     */
    suspend fun fetchLyric(
        remoteId: String,
        title: String,
        artist: String,
        durationMs: Long
    ): String? {
        val rec = _active.value ?: return null
        val js = plaintext ?: return null
        val args = JSONObject().apply {
            put("id", remoteId)
            if (title.isNotBlank()) put("title", title)
            if (artist.isNotBlank()) put("artist", artist)
            if (durationMs > 0L) put("durationMs", durationMs)
        }
        val text = runCatching {
            runtime.invoke(rec.id, js, "lyric", args.toString())
        }.getOrNull() ?: return null
        if (text.isBlank() || text == "null") return null
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        return o.optString("lrc", "").takeIf { it.isNotBlank() }
    }

    // ==================== 持久化 ====================

    private fun restorePersisted() {
        if (!persistedFile.exists()) return
        val raw = runCatching { persistedFile.readText(Charsets.UTF_8) }.getOrNull()
        if (raw.isNullOrBlank()) return
        try {
            val dec = ScriptContainer.decrypt(raw)
            val saved = readMeta()
            val record = ScriptRecord(
                id = sanitizeScriptId(dec.info.id.ifBlank { saved?.id ?: "all" }),
                name = saved?.name?.takeIf { it.isNotBlank() } ?: dec.info.name.ifBlank { "音源脚本" },
                fileName = saved?.fileName ?: "persisted.jsx",
                kind = dec.info.kind,
                expMs = dec.info.expMs,
                uses = dec.info.uses,
                addedAtMs = saved?.addedAtMs ?: 0L,
                actions = saved?.actions.orEmpty()
            )
            plaintext = dec.plaintext
            _active.value = record
        } catch (e: Exception) {
            restoreError = e.message ?: "音源脚本恢复失败"
            plaintext = null
            _active.value = null
        }
    }

    private fun readMeta(): ScriptRecord? = runCatching {
        if (!metaFile.exists()) return null
        val o = JSONObject(metaFile.readText(Charsets.UTF_8))
        val id = o.optString("id", "").trim()
        if (id.isEmpty()) return null
        val actions = o.optJSONArray("actions")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.optString(i, "").trim()
                    if (a.isNotEmpty()) add(a)
                }
            }
        }.orEmpty()
        ScriptRecord(
            id = id,
            name = o.optString("name", ""),
            fileName = o.optString("fileName", "persisted.jsx"),
            kind = o.optString("kind", "master"),
            expMs = o.optLong("expMs", 0L),
            uses = o.optInt("uses", 0),
            addedAtMs = o.optLong("addedAtMs", 0L),
            actions = actions
        )
    }.getOrNull()

    private fun saveMetaLocked(record: ScriptRecord) {
        val o = JSONObject().apply {
            put("id", record.id)
            put("name", record.name)
            put("fileName", record.fileName)
            put("kind", record.kind)
            put("expMs", record.expMs)
            put("uses", record.uses)
            put("addedAtMs", record.addedAtMs)
            put("actions", JSONArray(record.actions))
        }
        metaFile.writeText(o.toString(2), Charsets.UTF_8)
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    companion object {
        private const val MAX_CONTAINER_BYTES = 2 * 1024 * 1024
        private const val MAX_SCAN_ENTRIES = 4_000

        @Volatile
        private var instance: ScriptRepository? = null

        fun get(context: Context): ScriptRepository =
            instance ?: synchronized(this) {
                instance ?: ScriptRepository(context.applicationContext).also { instance = it }
            }

        fun trimMemoryIfInitialized() {
            instance?.runtime?.trimMemoryIfIdle()
        }

        internal fun sanitizeScriptId(raw: String): String {
            val cleaned = raw.trim().lowercase(Locale.ROOT)
                .map { c -> if (c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '-') c else '_' }
                .joinToString("")
                .trim('_')
            if (cleaned.isEmpty()) return "all"
            return cleaned.take(48)
        }

        internal fun sha256Prefix(data: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(data)
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}
