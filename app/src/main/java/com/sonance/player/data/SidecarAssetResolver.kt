package com.sonance.player.data

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import androidx.annotation.VisibleForTesting
import java.io.File
import java.util.Locale

/**
 * 同目录独立媒体文件关联器：
 * 当「音频文件 + 独立封面图片 + 独立歌词文件」放在同一个文件夹中时，
 * 自动把它们识别并配对成同一首歌的封面与歌词。
 *
 * Android 11+ 读取同目录 `.lrc` 侧车文件按以下顺序互补打通：
 * 1. 所有文件访问权限（`MANAGE_EXTERNAL_STORAGE`）或旧版文件系统直读；
 * 2. 已持久化的 SAF 目录授权（`safScanTrees` / `persistedUriPermissions`）；
 * 3. `MediaStore.Files`（兼容本应用下载器写入的自有 `.lrc`）。
 */
internal object SidecarAssetResolver {

    /** 当前是否拥有直接读取外部存储任意目录非媒体文件（如 `.lrc`）的权限。 */
    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    /** 跳转到系统「所有文件访问权限」开关页（仅 Android 11+ 有效）。 */
    fun createAllFilesAccessIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            if (appIntent.resolveActivity(context.packageManager) != null) return appIntent
            return Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
    }

    internal data class SidecarSource(
        val file: File? = null,
        val uri: Uri? = null
    ) {
        fun readBytes(context: Context, maxBytes: Int): ByteArray? = runCatching {
            val bytes = when {
                file != null && file.isFile && file.canRead() -> {
                    if (file.length() > maxBytes.toLong()) return null
                    file.readBytes()
                }
                uri != null -> {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > maxBytes) return null
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                }
                else -> null
            }
            bytes?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
    private const val MAX_LYRIC_BYTES = 256 * 1024

    private val COVER_EXTS = listOf("jpg", "jpeg", "png", "webp", "bmp")
    private val STANDARD_COVER_STEMS = listOf("cover", "folder", "front", "album", "artwork", "poster", "thumb")
    private val LYRIC_EXTS = listOf("lrc", "yrc", "ttml", "srt", "txt")
    private val AUDIO_EXTS = LockedFormat.strictAudioExtensions + LockedFormat.plainUnsupportedExtensions

    private val coverMissCache = LruCache<String, Boolean>(512)
    private val coverHitCache = LruCache<String, SidecarSource>(256)
    private val lyricMissCache = LruCache<String, Boolean>(512)
    private val lyricHitCache = LruCache<String, String>(128)

    fun clear() {
        coverMissCache.evictAll()
        coverHitCache.evictAll()
        lyricMissCache.evictAll()
        lyricHitCache.evictAll()
    }

    fun resolveCoverBytes(
        context: Context,
        songUri: Uri,
        songTitle: String? = null
    ): ByteArray? {
        val key = songUri.toString()
        coverHitCache.get(key)?.let { cached ->
            return cached.readBytes(context, MAX_IMAGE_BYTES)
        }
        if (coverMissCache.get(key) == true) return null

        val found = findCoverSource(context, songUri, songTitle)
        if (found != null) {
            val bytes = found.readBytes(context, MAX_IMAGE_BYTES)
            if (bytes != null) {
                coverHitCache.put(key, found)
                return bytes
            }
        }
        coverMissCache.put(key, true)
        return null
    }

    fun resolveLyrics(
        context: Context,
        songUri: Uri,
        songTitle: String? = null,
        songArtist: String? = null
    ): String? {
        val key = songUri.toString()
        lyricHitCache.get(key)?.let { return it }
        if (lyricMissCache.get(key) == true) return null

        val found = findLyricSource(context, songUri, songTitle, songArtist)
        if (found != null) {
            val bytes = found.readBytes(context, MAX_LYRIC_BYTES)
            if (bytes != null) {
                val decoded = LyricsRepository.decodeLyricsBytes(bytes).removePrefix("\uFEFF").trim()
                if (decoded.isNotEmpty()) {
                    lyricHitCache.put(key, decoded)
                    return decoded
                }
            }
        }
        lyricMissCache.put(key, true)
        return null
    }

    private fun findCoverSource(context: Context, songUri: Uri, songTitle: String?): SidecarSource? {
        val listing = inspectSongFolder(context, songUri) ?: return null
        val match = selectBestSidecarCover(
            audioBaseName = listing.audioBaseName,
            songTitle = songTitle,
            candidates = listing.entries.map { it.name },
            audioCountInFolder = listing.audioCount
        ) ?: return null
        return listing.entries.firstOrNull { it.name.equals(match, ignoreCase = true) }?.source
    }

    private fun findLyricSource(
        context: Context,
        songUri: Uri,
        songTitle: String?,
        songArtist: String? = null
    ): SidecarSource? {
        val listing = inspectSongFolder(context, songUri) ?: return null
        val match = selectBestSidecarLyric(
            audioBaseName = listing.audioBaseName,
            songTitle = songTitle,
            candidates = listing.entries.map { it.name },
            audioCountInFolder = listing.audioCount,
            songArtist = songArtist
        ) ?: return null
        val entry = listing.entries.firstOrNull { it.name.equals(match, ignoreCase = true) } ?: return null
        // `.txt` 作为唯一单曲目录兜底时做轻校验，避免把无关说明文本读成歌词
        if (entry.name.substringAfterLast('.', "").equals("txt", ignoreCase = true) &&
            !entry.name.substringBeforeLast('.').equals(listing.audioBaseName, ignoreCase = true) &&
            !normalizeStem(entry.name.substringBeforeLast('.')).equals(normalizeStem(songTitle.orEmpty()))
        ) {
            val raw = entry.source.readBytes(context, MAX_LYRIC_BYTES)
                ?.let(LyricsRepository::decodeLyricsBytes)
                ?: return null
            if (!raw.contains('[') && raw.lines().count { it.isNotBlank() } < 4) return null
        }
        return entry.source
    }

    private data class FolderEntry(val name: String, val source: SidecarSource)
    private data class FolderListing(
        val audioBaseName: String,
        val audioCount: Int,
        val entries: List<FolderEntry>
    )

    private fun inspectSongFolder(context: Context, songUri: Uri): FolderListing? {
        // 1) file:// URI 直接扫父目录
        if (songUri.scheme.equals("file", ignoreCase = true)) {
            val file = songUri.path?.let(::File) ?: return null
            return inspectJavaDir(file.parentFile, file.nameWithoutExtension)
        }

        // 2) SAF 文档 URI（通过 U 盘 / 外置目录扫描加入的歌曲）
        if (songUri.scheme.equals("content", ignoreCase = true) &&
            runCatching { DocumentsContract.isDocumentUri(context, songUri) }.getOrDefault(false)
        ) {
            inspectSafDocumentFolder(context, songUri)?.let { return it }
        }

        // 3) MediaStore 查询该曲目的物理路径 / RELATIVE_PATH
        var audioDisplayName = ""
        var dataPath = ""
        var relPath = ""
        if (songUri.scheme.equals("content", ignoreCase = true)) {
            runCatching {
                val cols = buildList {
                    add(MediaStore.MediaColumns.DISPLAY_NAME)
                    @Suppress("DEPRECATION")
                    add(MediaStore.MediaColumns.DATA)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        add(MediaStore.MediaColumns.RELATIVE_PATH)
                    }
                }.toTypedArray()
                context.contentResolver.query(songUri, cols, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val iName = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        @Suppress("DEPRECATION")
                        val iData = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                        val iRel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                        } else -1
                        if (iName >= 0) audioDisplayName = c.getString(iName).orEmpty()
                        if (iData >= 0) dataPath = c.getString(iData).orEmpty()
                        if (iRel >= 0) relPath = c.getString(iRel).orEmpty()
                    }
                }
            }
        }

        val audioBase = audioDisplayName.substringBeforeLast('.')
            .ifBlank { File(dataPath).nameWithoutExtension }

        val merged = LinkedHashMap<String, FolderEntry>()
        var audioCount = 0
        fun addAll(listing: FolderListing?) {
            if (listing == null) return
            audioCount = maxOf(audioCount, listing.audioCount)
            for (e in listing.entries) {
                val key = e.name.lowercase(Locale.ROOT)
                if (key !in merged && merged.size < 200) merged[key] = e
            }
        }

        // 3A) 文件系统父目录（所有文件访问权限 / Android 10 及以下 / 自建目录最完整）
        if (dataPath.isNotBlank()) {
            val parent = File(dataPath).parentFile
            if (parent != null && parent.isDirectory) {
                if (parent.canRead()) {
                    addAll(inspectJavaDir(parent, audioBase))
                }
                // 即使 listFiles 被过滤，也直接探测同名 .lrc / .yrc / 封面文件
                if (audioBase.isNotBlank()) {
                    for (ext in LYRIC_EXTS) {
                        val direct = File(parent, "$audioBase.$ext")
                        if (direct.isFile && direct.canRead()) {
                            val k = direct.name.lowercase(Locale.ROOT)
                            if (k !in merged) merged[k] = FolderEntry(direct.name, SidecarSource(file = direct))
                        }
                    }
                }
            }
        }

        val hasAnyLyric = merged.values.any {
            it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in LYRIC_EXTS
        }

        // 3B) 已持久化的 SAF 目录映射（无「所有文件权限」但用户在扫描范围授权过该目录时直接读出 .lrc）
        if (!hasAnyLyric && dataPath.isNotBlank()) {
            val docId = physicalPathToExternalDocId(dataPath)
            if (docId != null) {
                val parentDocId = parentDocumentIdOf(docId)
                if (parentDocId != null) {
                    addAll(inspectSafFolderByDocId(context, parentDocId, audioBase))
                }
            }
        }

        // 3C) 分区存储兼容：通过 MediaStore.Files + Images 补充同一文件夹中的侧车封面与自有歌词
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && relPath.isNotBlank()) {
            val out = ArrayList<FolderEntry>()
            var msAudioCount = 0
            val filesUri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME
            )
            runCatching {
                context.contentResolver.query(
                    filesUri,
                    projection,
                    "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                    arrayOf(relPath),
                    null
                )?.use { c ->
                    val iId = c.getColumnIndex(MediaStore.Files.FileColumns._ID)
                    val iName = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    while (c.moveToNext() && out.size < 200) {
                        val name = if (iName >= 0) c.getString(iName).orEmpty() else ""
                        if (name.isBlank() || name.startsWith(".")) continue
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        if (ext in AUDIO_EXTS) {
                            msAudioCount++
                        } else if (ext in COVER_EXTS || ext in LYRIC_EXTS) {
                            val id = c.getLong(iId)
                            val uri = if (ext in COVER_EXTS) {
                                ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                            } else {
                                ContentUris.withAppendedId(filesUri, id)
                            }
                            out += FolderEntry(name, SidecarSource(uri = uri))
                        }
                    }
                }
            }
            if (out.isNotEmpty() || msAudioCount > 0) {
                addAll(FolderListing(audioBase, msAudioCount.coerceAtLeast(1), out))
            }
        }

        if (merged.isEmpty()) return null
        return FolderListing(audioBase, audioCount.coerceAtLeast(1), merged.values.toList())
    }

    private fun inspectSafDocumentFolder(context: Context, songUri: Uri): FolderListing? {
        val docId = runCatching { DocumentsContract.getDocumentId(songUri) }.getOrNull() ?: return null
        val fileName = docId.substringAfterLast('/').substringAfterLast(':')
        val audioBase = fileName.substringBeforeLast('.')
        val parentDocId = parentDocumentIdOf(docId) ?: return null
        return inspectSafFolderByDocId(context, parentDocId, audioBase)
    }

    private fun inspectSafFolderByDocId(
        context: Context,
        parentDocId: String,
        audioBase: String
    ): FolderListing? {
        val candidateTreeUris = LinkedHashSet<Uri>()
        runCatching {
            context.contentResolver.persistedUriPermissions.forEach { perm ->
                if (perm.isReadPermission) candidateTreeUris += perm.uri
            }
        }
        runCatching {
            ExternalStoragePaths.parseSafScanTrees(Prefs(context).safScanTrees).forEach { tree ->
                runCatching { Uri.parse(tree.uriString) }.getOrNull()?.let { candidateTreeUris += it }
            }
        }
        if (candidateTreeUris.isEmpty()) return null

        val matchingTree = candidateTreeUris.firstOrNull { treeUri ->
            val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return@firstOrNull false
            isDocUnderTree(parentDocId, treeDocId)
        } ?: return null

        val childrenUri = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(matchingTree, parentDocId)
        }.getOrNull() ?: return null

        val entries = ArrayList<FolderEntry>()
        var audioCount = 0
        runCatching {
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                val iId = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val iName = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val iMime = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (c.moveToNext() && entries.size < 200) {
                    val mime = if (iMime >= 0) c.getString(iMime).orEmpty() else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val name = if (iName >= 0) c.getString(iName).orEmpty() else ""
                    if (name.isBlank() || name.startsWith(".")) continue
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext in AUDIO_EXTS) {
                        audioCount++
                    } else if (ext in COVER_EXTS || ext in LYRIC_EXTS) {
                        val childId = if (iId >= 0) c.getString(iId) else null
                        if (!childId.isNullOrBlank()) {
                            val childUri = DocumentsContract.buildDocumentUriUsingTree(matchingTree, childId)
                            entries += FolderEntry(name, SidecarSource(uri = childUri))
                        }
                    }
                }
            }
        }
        if (entries.isEmpty()) return null
        return FolderListing(audioBase, audioCount.coerceAtLeast(1), entries)
    }

    @VisibleForTesting
    internal fun physicalPathToExternalDocId(dataPath: String): String? {
        val clean = dataPath.replace('\\', '/').trim()
        val primaryPrefixes = listOf("/storage/emulated/0/", "/sdcard/")
        for (p in primaryPrefixes) {
            if (clean.startsWith(p, ignoreCase = true)) {
                return "primary:${clean.substring(p.length).trimStart('/')}"
            }
        }
        if (clean.startsWith("/storage/", ignoreCase = true)) {
            val rest = clean.substring("/storage/".length)
            val slash = rest.indexOf('/')
            if (slash > 0) {
                val vol = rest.substring(0, slash)
                if (!vol.equals("emulated", ignoreCase = true) && !vol.equals("self", ignoreCase = true)) {
                    return "$vol:${rest.substring(slash + 1).trimStart('/')}"
                }
            }
        }
        return null
    }

    @VisibleForTesting
    internal fun parentDocumentIdOf(docId: String): String? {
        val colon = docId.indexOf(':')
        if (colon < 0) return null
        val vol = docId.substring(0, colon)
        val rel = docId.substring(colon + 1).trimEnd('/')
        if (rel.isEmpty()) return null
        val lastSlash = rel.lastIndexOf('/')
        return if (lastSlash < 0) "$vol:" else "$vol:${rel.substring(0, lastSlash)}"
    }

    @VisibleForTesting
    internal fun isDocUnderTree(docId: String, treeDocId: String): Boolean {
        val normDoc = docId.trimEnd('/')
        val normTree = treeDocId.trimEnd('/')
        if (normDoc.equals(normTree, ignoreCase = true)) return true
        if (normTree.endsWith(":")) {
            return normDoc.startsWith(normTree, ignoreCase = true)
        }
        return normDoc.startsWith("$normTree/", ignoreCase = true)
    }

    private fun inspectJavaDir(dir: File?, audioBaseName: String): FolderListing? {
        if (dir == null || !dir.isDirectory || !dir.canRead()) return null
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return null
        val entries = ArrayList<FolderEntry>()
        var audioCount = 0
        for (f in children) {
            if (!f.isFile || f.name.startsWith(".")) continue
            val ext = f.extension.lowercase(Locale.ROOT)
            if (ext in AUDIO_EXTS) {
                audioCount++
            } else if (ext in COVER_EXTS || ext in LYRIC_EXTS) {
                if (entries.size < 200) entries += FolderEntry(f.name, SidecarSource(file = f))
            }
        }
        return FolderListing(audioBaseName, audioCount.coerceAtLeast(1), entries)
    }

    @VisibleForTesting
    internal fun selectBestSidecarCover(
        audioBaseName: String,
        songTitle: String?,
        candidates: List<String>,
        audioCountInFolder: Int
    ): String? {
        val images = candidates.filter {
            it.substringAfterLast('.', "").lowercase(Locale.ROOT) in COVER_EXTS
        }
        if (images.isEmpty()) return null

        val normAudio = normalizeStem(audioBaseName)
        val normTitle = normalizeStem(songTitle.orEmpty())

        // 1. 与音频文件完全同主名（精确 / 归一化）
        images.firstOrNull { it.substringBeforeLast('.').equals(audioBaseName, ignoreCase = true) }
            ?.let { return it }
        if (normAudio.isNotEmpty()) {
            images.firstOrNull { normalizeStem(it.substringBeforeLast('.')) == normAudio }
                ?.let { return it }
        }

        // 2. 与歌曲标题同主名
        if (normTitle.isNotEmpty()) {
            images.firstOrNull { normalizeStem(it.substringBeforeLast('.')) == normTitle }
                ?.let { return it }
        }

        // 3. 通用封面命名（cover / folder / front / album / artwork ...）
        for (stem in STANDARD_COVER_STEMS) {
            images.firstOrNull { it.substringBeforeLast('.').equals(stem, ignoreCase = true) }
                ?.let { return it }
        }

        // 4. 同文件夹单曲兜底：该目录内只有 1 首音频文件时，哪怕封面文件名不同也直接关联
        if (audioCountInFolder <= 1) {
            return images.firstOrNull()
        }
        return null
    }

    @VisibleForTesting
    internal fun selectBestSidecarLyric(
        audioBaseName: String,
        songTitle: String?,
        candidates: List<String>,
        audioCountInFolder: Int,
        songArtist: String? = null
    ): String? {
        val lyrics = candidates.filter {
            it.substringAfterLast('.', "").lowercase(Locale.ROOT) in LYRIC_EXTS
        }
        if (lyrics.isEmpty()) return null

        val sorted = lyrics.sortedBy { extPriority(it.substringAfterLast('.', "").lowercase(Locale.ROOT)) }
        val normAudio = normalizeStem(audioBaseName)
        val normTitle = normalizeStem(songTitle.orEmpty())
        val normArtist = normalizeStem(songArtist.orEmpty())

        // 1. 与音频文件完全同主名（精确 / 归一化）
        sorted.firstOrNull { it.substringBeforeLast('.').equals(audioBaseName, ignoreCase = true) }
            ?.let { return it }
        if (normAudio.isNotEmpty()) {
            sorted.firstOrNull { normalizeStem(it.substringBeforeLast('.')) == normAudio }
                ?.let { return it }
        }

        // 2. 与「歌手 - 歌名」或「歌名 - 歌手」同主名（音频文件名和 lrc 命名顺序互换或带序号前缀时也能配对）
        if (normTitle.isNotEmpty() && normArtist.isNotEmpty()) {
            val artistTitle = normArtist + normTitle
            val titleArtist = normTitle + normArtist
            sorted.firstOrNull {
                val stem = normalizeStem(it.substringBeforeLast('.'))
                stem == artistTitle || stem == titleArtist
            }?.let { return it }
        }

        // 3. 与歌曲标题同主名，或剥离「歌手 - 」前缀后标题一致
        if (normTitle.isNotEmpty()) {
            sorted.firstOrNull { normalizeStem(it.substringBeforeLast('.')) == normTitle }
                ?.let { return it }
            sorted.firstOrNull { cand ->
                val base = cand.substringBeforeLast('.')
                val tail = base.substringAfterLast(" - ", "").takeIf { it.isNotBlank() }
                    ?: base.substringAfterLast("-", "").takeIf { it.isNotBlank() }
                tail != null && normalizeStem(tail) == normTitle &&
                    (normArtist.isEmpty() || normalizeStem(base.substringBeforeLast('-')).contains(normArtist))
            }?.let { return it }
        }

        // 4. 音频文件名带「01. 」等前缀而 lrc 不带序号前缀时匹配
        val strippedAudio = stripLeadingTrackNumber(audioBaseName)
        val normStripped = normalizeStem(strippedAudio)
        if (normStripped.isNotEmpty() && normStripped != normAudio) {
            sorted.firstOrNull { normalizeStem(stripLeadingTrackNumber(it.substringBeforeLast('.'))) == normStripped }
                ?.let { return it }
        }

        // 5. 同文件夹单曲兜底：独立「歌曲 + 封面 + 歌词」三文件放在同一目录时直接匹配
        if (audioCountInFolder <= 1) {
            return sorted.firstOrNull()
        }
        return null
    }

    private fun stripLeadingTrackNumber(raw: String): String =
        raw.replace(Regex("""^\s*\d{1,3}\s*[.\-_、)\]]+\s*"""), "")

    private fun extPriority(ext: String): Int = when (ext) {
        "yrc" -> 0
        "lrc" -> 1
        "ttml" -> 2
        "srt" -> 3
        else -> 4
    }

    private fun normalizeStem(raw: String): String =
        raw.lowercase(Locale.ROOT)
            .replace(Regex("""[\s\-_·•()\[\]（）【】'"]+"""), "")
}
