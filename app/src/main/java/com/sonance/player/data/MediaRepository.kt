package com.sonance.player.data

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** 扫描曲库时的过滤规则 */
data class ScanFilters(
    val excludeLocked: Boolean = true,
    val excludeUnsupported: Boolean = true,
    val excludeNonSongFolders: Boolean = true,
    /** 用户排除的文件夹路径（含子文件夹）；空 = 不做此过滤 */
    val excludedDirs: Set<String> = emptySet()
)

/** 一次扫描的结果：可用曲库 + 各类被排除的数量 */
data class ScanOutcome(
    val songs: List<Song>,
    val excludedLocked: Int = 0,
    val excludedUnsupported: Int = 0,
    val excludedNonSong: Int = 0,
    val excludedShort: Int = 0
) {
    val excludedTotal: Int get() = excludedLocked + excludedUnsupported + excludedNonSong
}

/** 「扫描」面板里的一个可选目录：路径 + 展示名 + 曲目数 */
data class ScanFolderInfo(
    val path: String,
    val name: String,
    val songCount: Int
)

/**
 * 通过 MediaStore 扫描设备上的本地音频。
 *
 * 扫描时顺手把「播不了的」和「不是歌的」挡在曲库外，规则见 [ScanFilters]：
 * - **加密容器**：名字可疑（含 .kgm/.ncm 等标记）**或**时长解析不出来 → 读文件头确认魔数。
 *   最终只认魔数不认名字，所以已转换的 `X.kgm.mp3` 不会被误杀。
 * - **系统不支持的格式**：ape / wma / dsf … 按后缀排除。
 * - **录音 / 系统提示音**：按 MediaStore 标志与目录名排除。
 */
class MediaRepository(private val context: Context) {

    suspend fun scan(
        filterShortAudio: Boolean = true,
        filters: ScanFilters = ScanFilters(),
        /** 只扫描这些目录（路径与 [ScanFolderInfo.path] 一致）；null = 全量扫描 */
        folderPaths: Set<String>? = null,
        /** 已检查的 MediaStore 行数，用于面板进度显示 */
        onProgress: ((Int) -> Unit)? = null,
        /** 已通过 SAF 授权的外置/U 盘目录列表 */
        safTrees: List<SafScanTree> = ExternalStoragePaths.parseSafScanTrees(Prefs(context).safScanTrees)
    ): ScanOutcome = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val hasRecordingCol = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.IS_RINGTONE)
            add(MediaStore.Audio.Media.IS_NOTIFICATION)
            add(MediaStore.Audio.Media.IS_ALARM)
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
            if (hasRecordingCol) {
                add(MediaStore.Audio.AudioColumns.IS_RECORDING)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        // 不再用 `IS_MUSIC != 0` 当 SQL 前置条件：Download、第三方下载或无标签音频
        // 常被系统标记为 IS_MUSIC = 0，后续已有专门的铃声/录音与目录规则过滤。
        val selection: String? = null
        val out = ArrayList<Song>(512)
        // 可疑项：名字带加密标记、或时长解析不出来。留到第二轮读文件头确认。
        val suspicious = ArrayList<Pair<Song, Long>>()
        val seenIds = HashSet<Long>()
        val seenPathKeys = HashSet<String>()
        val seenRawPaths = HashSet<String>()

        var excludedLocked = 0
        var excludedUnsupported = 0
        var excludedNonSong = 0
        var excludedShort = 0
        var scanned = 0

        try {
            queryAudioMediaWithFallback(collection, projection)?.use { cursor ->
                val iId = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                if (iId < 0) return@use
                val iTitle = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val iArtist = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val iAlbum = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val iAlbumId = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val iDur = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val iName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val iSize = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val iDate = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val iTrack = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
                val iRing = cursor.getColumnIndex(MediaStore.Audio.Media.IS_RINGTONE)
                val iNoti = cursor.getColumnIndex(MediaStore.Audio.Media.IS_NOTIFICATION)
                val iAlarm = cursor.getColumnIndex(MediaStore.Audio.Media.IS_ALARM)
                val iRecording = if (hasRecordingCol) {
                    cursor.getColumnIndex(MediaStore.Audio.AudioColumns.IS_RECORDING)
                } else -1
                @Suppress("DEPRECATION")
                val iData = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val iPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    iData
                }

                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    scanned++
                    if (scanned % 64 == 0) onProgress?.invoke(scanned)
                    val id = cursor.getLong(iId)
                    val duration = if (iDur >= 0) cursor.getLong(iDur) else 0L
                    val rawTitle = if (iTitle >= 0) cursor.getString(iTitle)?.trim().orEmpty() else ""
                    val displayName = if (iName >= 0) cursor.getString(iName)?.trim().orEmpty() else ""
                    val sizeBytes = if (iSize >= 0) cursor.getLong(iSize) else 0L
                    if (displayName.isEmpty() || displayName.startsWith(".") || sizeBytes <= 0L) continue
                    val path = if (iPath >= 0) cursor.getString(iPath).orEmpty() else ""
                    val rawDataPath = if (iData >= 0) cursor.getString(iData).orEmpty() else ""
                    val title = ExternalAudioResolver.sanitizeTitle(rawTitle, displayName)
                    val artist = sanitize(if (iArtist >= 0) cursor.getString(iArtist) else null)
                    val album = sanitize(if (iAlbum >= 0) cursor.getString(iAlbum) else null)

                    val folder = folderOf(path)
                    val folderName = folder.substringAfterLast('/').ifBlank { "根目录" }

                    seenIds += id
                    seenPathKeys += pathKeyOf(folder, displayName)
                    if (rawDataPath.isNotBlank()) seenRawPaths += rawDataPath.lowercase()

                    // 限定扫描范围：不在所选目录里的条目直接跳过（不参与任何排除计数）
                    if (folderPaths != null && folder !in folderPaths) continue

                    // 用户排除的文件夹（含子文件夹）：整支剪掉，不参与排除计数
                    if (filters.excludedDirs.isNotEmpty() &&
                        filters.excludedDirs.any { ex -> folder == ex || folder.startsWith("$ex/") }
                    ) continue

                    val song = Song(
                        id = id,
                        title = title,
                        artist = artist,
                        album = album,
                        albumId = if (iAlbumId >= 0) cursor.getLong(iAlbumId) else -1L,
                        durationMs = duration,
                        uri = ContentUris.withAppendedId(collection, id),
                        folderPath = folder,
                        folderName = folderName,
                        displayName = displayName,
                        sizeBytes = sizeBytes,
                        dateAddedSec = if (iDate >= 0) cursor.getLong(iDate) else 0L,
                        track = if (iTrack >= 0) cursor.getInt(iTrack) else 0
                    )

                    // ---- 过滤 1：系统提示音 / 录音目录 ----
                    val systemSound = (iRing >= 0 && cursor.getInt(iRing) == 1) ||
                        (iNoti >= 0 && cursor.getInt(iNoti) == 1) ||
                        (iAlarm >= 0 && cursor.getInt(iAlarm) == 1) ||
                        (iRecording >= 0 && cursor.getInt(iRecording) == 1)
                    if (filters.excludeNonSongFolders &&
                        (systemSound || LockedFormat.isNonSongFolder(folder))
                    ) {
                        excludedNonSong++
                        continue
                    }

                    // ---- 过滤 2：系统解码器不支持的格式 ----
                    if (filters.excludeUnsupported && LockedFormat.isPlainUnsupported(displayName)) {
                        excludedUnsupported++
                        continue
                    }

                    // ---- 过滤 3：短音频 ----
                    if (filterShortAudio && duration in 1..14_000) {
                        excludedShort++
                        continue
                    }

                    // ---- 可疑项：留到第二轮读头确认 ----
                    val suspiciousName = LockedFormat.looksLikeLockedContainer(displayName)
                    if (filters.excludeLocked && (suspiciousName || duration <= 0)) {
                        suspicious += song to duration
                    } else {
                        out += song
                    }
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            // 权限缺失或媒体库异常时返回空表
            Log.w(TAG, "Pass 1 MediaStore.Audio query failed", e)
        }

        // 兜底 Pass 2：MediaStore.Files（捕获系统未归类进 Audio.Media 的 .opus/.oga/.mka/.flac 等音频）
        val filesUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        try {
            val filesProjection = buildList {
                add(MediaStore.Files.FileColumns._ID)
                add(MediaStore.Files.FileColumns.MEDIA_TYPE)
                add(MediaStore.MediaColumns.DISPLAY_NAME)
                add(MediaStore.MediaColumns.TITLE)
                add(MediaStore.MediaColumns.SIZE)
                add(MediaStore.MediaColumns.DATE_ADDED)
                add(MediaStore.MediaColumns.MIME_TYPE)
                @Suppress("DEPRECATION")
                add(MediaStore.MediaColumns.DATA)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.MediaColumns.RELATIVE_PATH)
                    add(MediaStore.MediaColumns.DURATION)
                }
            }.toTypedArray()
            val filesSelection =
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE} AND " +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}"
            queryFilesWithFallback(filesUri, filesProjection, filesSelection)?.use { cursor ->
                val iId = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val iMediaType = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val iName = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val iTitle = cursor.getColumnIndex(MediaStore.MediaColumns.TITLE)
                val iSize = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val iDate = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val iMime = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                @Suppress("DEPRECATION")
                val iData = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val iPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    iData
                }
                val iDur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                } else -1

                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    if (iId < 0 || iName < 0) continue
                    val id = cursor.getLong(iId)
                    if (id in seenIds) continue
                    val displayName = cursor.getString(iName)?.trim().orEmpty()
                    if (displayName.isEmpty() || displayName.startsWith(".")) continue
                    val sizeBytes = if (iSize >= 0) cursor.getLong(iSize) else 0L
                    if (sizeBytes <= 0L) continue
                    val mimeType = if (iMime >= 0) cursor.getString(iMime) else null
                    val mediaType = if (iMediaType >= 0) cursor.getInt(iMediaType) else null
                    if (!ExternalAudioResolver.isScannableMediaFileCandidate(
                            displayName = displayName,
                            mimeType = mimeType,
                            mediaType = mediaType,
                            audioMediaTypeValue = MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO
                        )
                    ) continue

                    val rawPath = if (iPath >= 0) cursor.getString(iPath).orEmpty() else ""
                    val rawDataPath = if (iData >= 0) cursor.getString(iData).orEmpty() else ""
                    val folder = folderOf(rawPath)
                    val pk = pathKeyOf(folder, displayName)
                    if (pk in seenPathKeys || (rawDataPath.isNotBlank() && rawDataPath.lowercase() in seenRawPaths)) {
                        continue
                    }

                    scanned++
                    if (scanned % 64 == 0) onProgress?.invoke(scanned)
                    seenIds += id
                    seenPathKeys += pk
                    if (rawDataPath.isNotBlank()) seenRawPaths += rawDataPath.lowercase()

                    if (folderPaths != null && folder !in folderPaths) continue
                    if (filters.excludedDirs.isNotEmpty() &&
                        filters.excludedDirs.any { ex -> folder == ex || folder.startsWith("$ex/") }
                    ) continue
                    if (filters.excludeNonSongFolders && LockedFormat.isNonSongFolder(folder)) {
                        excludedNonSong++
                        continue
                    }
                    if (filters.excludeUnsupported && LockedFormat.isPlainUnsupported(displayName)) {
                        excludedUnsupported++
                        continue
                    }

                    val uri = ContentUris.withAppendedId(filesUri, id)
                    val initialDuration = if (iDur >= 0) cursor.getLong(iDur) else 0L
                    val meta = probeAudioMetadata(uri, rawDataPath)
                    val duration = if (initialDuration > 0L) initialDuration else meta.durationMs
                    if (filterShortAudio && duration in 1..14_000) {
                        excludedShort++
                        continue
                    }

                    val rawTitle = if (iTitle >= 0) cursor.getString(iTitle)?.trim().orEmpty() else ""
                    val song = Song(
                        id = id,
                        title = ExternalAudioResolver.sanitizeTitle(meta.title ?: rawTitle, displayName),
                        artist = sanitize(meta.artist),
                        album = sanitize(meta.album),
                        albumId = -1L,
                        durationMs = duration,
                        uri = uri,
                        folderPath = folder,
                        folderName = folder.substringAfterLast('/').ifBlank { "根目录" },
                        displayName = displayName,
                        sizeBytes = sizeBytes,
                        dateAddedSec = if (iDate >= 0) cursor.getLong(iDate) else 0L,
                        track = meta.track
                    )
                    val suspiciousName = LockedFormat.looksLikeLockedContainer(displayName)
                    if (filters.excludeLocked && (suspiciousName || duration <= 0)) {
                        suspicious += song to duration
                    } else {
                        out += song
                    }
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            // 个别机型对 MediaStore.Files 限制较严时静默退化，不影响 Pass 1/Pass 3 结果
            Log.w(TAG, "Pass 2 MediaStore.Files query failed", e)
        }

        // 兜底 Pass 3：扫描共享存储中尚未入库（MediaScanner 延迟 / .nomedia 音乐目录）的本地音频
        val shouldScanFilesystem = folderPaths == null ||
            folderPaths.any { !it.startsWith(ExternalStoragePaths.SAF_SCOPE_PREFIX) }
        val fsFoundPathsToIndex = ArrayList<String>()
        if (shouldScanFilesystem) {
            scanUnindexedFilesystem(
                filterShortAudio = filterShortAudio,
                filters = filters,
                folderPaths = folderPaths,
                seenPathKeys = seenPathKeys,
                seenRawPaths = seenRawPaths,
                onScannedStep = {
                    scanned++
                    if (scanned % 64 == 0) onProgress?.invoke(scanned)
                },
                onExcludedUnsupported = { excludedUnsupported++ },
                onExcludedShort = { excludedShort++ },
                out = out,
                suspicious = suspicious,
                toMediaScan = fsFoundPathsToIndex
            )
        }
        if (fsFoundPathsToIndex.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    fsFoundPathsToIndex.toTypedArray(),
                    null,
                    null
                )
            }
        }

        // 兜底 Pass 4：扫描用户通过 SAF（OpenDocumentTree）授权的 U 盘 / 外置目录
        if (safTrees.isNotEmpty()) {
            scanSafTrees(
                safTrees = safTrees,
                filterShortAudio = filterShortAudio,
                filters = filters,
                folderPaths = folderPaths,
                seenPathKeys = seenPathKeys,
                seenRawPaths = seenRawPaths,
                onScannedStep = {
                    scanned++
                    if (scanned % 64 == 0) onProgress?.invoke(scanned)
                },
                onExcludedUnsupported = { excludedUnsupported++ },
                onExcludedShort = { excludedShort++ },
                onExcludedNonSong = { excludedNonSong++ },
                out = out,
                suspicious = suspicious
            )
        }

        // 第二轮：只对可疑项读 64 字节文件头，按魔数定生死。
        // 名字带加密标记但能正常解出时长（= 已转换的成品）会被放行。
        for ((song, duration) in suspicious) {
            coroutineContext.ensureActive()
            val byMagic = readIsLockedContainer(song.uri)
            val byHeuristic = LockedFormat.looksLikeLockedContainer(song.displayName) && duration <= 0
            if (byMagic || byHeuristic) excludedLocked++ else out += song
        }

        onProgress?.invoke(scanned)
        ScanOutcome(
            songs = out,
            excludedLocked = excludedLocked,
            excludedUnsupported = excludedUnsupported,
            excludedNonSong = excludedNonSong,
            excludedShort = excludedShort
        )
    }

    /**
     * 部分厂商系统（如 OriginOS / ColorOS 新版 MediaProvider）会拒绝查询 `IS_RECORDING`
     * 或废弃的 `DATA` 列，或对 `COLLATE NOCASE` 排序报错。这里按兼容级别逐级降级重试。
     */
    private fun queryAudioMediaWithFallback(
        collection: Uri,
        fullProjection: Array<String>
    ): Cursor? {
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        try {
            return context.contentResolver.query(collection, fullProjection, null, null, sortOrder)
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore.Audio full projection failed, retrying core columns", e)
        }

        val coreProjection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.IS_RINGTONE)
            add(MediaStore.Audio.Media.IS_NOTIFICATION)
            add(MediaStore.Audio.Media.IS_ALARM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        try {
            return context.contentResolver.query(collection, coreProjection, null, null, sortOrder)
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore.Audio core projection failed, retrying minimal columns", e)
        }

        val minimalProjection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        return context.contentResolver.query(collection, minimalProjection, null, null, null)
    }

    private fun queryFilesWithFallback(
        filesUri: Uri,
        fullProjection: Array<String>,
        selection: String
    ): Cursor? {
        try {
            return context.contentResolver.query(filesUri, fullProjection, selection, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore.Files full projection failed, retrying minimal columns", e)
        }

        val minimalProjection = buildList {
            add(MediaStore.Files.FileColumns._ID)
            add(MediaStore.Files.FileColumns.MEDIA_TYPE)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.TITLE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.MediaColumns.DATA)
            }
        }.toTypedArray()

        return context.contentResolver.query(filesUri, minimalProjection, selection, null, null)
    }

    /**
     * 列出设备上的音频目录，按目录聚合并统计曲目数。
     *
     * 移除 IS_MUSIC != 0 限制并补充 MediaStore.Files 中的音频目录，确保「下载」等目录完整可见。
     */
    suspend fun listFolders(
        safTrees: List<SafScanTree> = ExternalStoragePaths.parseSafScanTrees(Prefs(context).safScanTrees)
    ): List<ScanFolderInfo> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        }
        val counts = LinkedHashMap<String, Int>()
        val seenIds = HashSet<Long>()
        val seenKeys = HashSet<String>()
        try {
            val proj = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.IS_RINGTONE,
                MediaStore.Audio.Media.IS_NOTIFICATION,
                MediaStore.Audio.Media.IS_ALARM,
                pathColumn
            )
            context.contentResolver.query(
                collection,
                proj,
                null,
                null,
                null
            )?.use { cursor ->
                val iId = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val iName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val iRing = cursor.getColumnIndex(MediaStore.Audio.Media.IS_RINGTONE)
                val iNoti = cursor.getColumnIndex(MediaStore.Audio.Media.IS_NOTIFICATION)
                val iAlarm = cursor.getColumnIndex(MediaStore.Audio.Media.IS_ALARM)
                val iPath = cursor.getColumnIndex(pathColumn)
                if (iPath >= 0) {
                    while (cursor.moveToNext()) {
                        coroutineContext.ensureActive()
                        if ((iRing >= 0 && cursor.getInt(iRing) == 1) ||
                            (iNoti >= 0 && cursor.getInt(iNoti) == 1) ||
                            (iAlarm >= 0 && cursor.getInt(iAlarm) == 1)
                        ) continue
                        val folder = folderOf(cursor.getString(iPath).orEmpty())
                        if (LockedFormat.isNonSongFolder(folder)) continue
                        if (iId >= 0) seenIds += cursor.getLong(iId)
                        if (iName >= 0) {
                            val name = cursor.getString(iName).orEmpty()
                            if (name.isNotBlank()) seenKeys += pathKeyOf(folder, name)
                        }
                        counts[folder] = (counts[folder] ?: 0) + 1
                    }
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            // 权限缺失或媒体库异常时返回空表
            Log.w(TAG, "Pass 1 MediaStore.Audio query failed", e)
        }

        // 补充 MediaStore.Files 中的音频目录
        try {
            val filesUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Files.getContentUri("external")
            }
            val filesPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.MediaColumns.RELATIVE_PATH
            } else {
                @Suppress("DEPRECATION")
                MediaStore.MediaColumns.DATA
            }
            val filesSel =
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE} AND " +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}"
            context.contentResolver.query(
                filesUri,
                arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.SIZE,
                    filesPathCol
                ),
                filesSel,
                null,
                null
            )?.use { cursor ->
                val iId = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val iType = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val iName = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val iMime = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val iSize = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val iPath = cursor.getColumnIndex(filesPathCol)
                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    if (iId < 0 || iName < 0 || iPath < 0) continue
                    val id = cursor.getLong(iId)
                    if (id in seenIds) continue
                    val name = cursor.getString(iName)?.trim().orEmpty()
                    if (name.isEmpty() || name.startsWith(".")) continue
                    if (iSize >= 0 && cursor.getLong(iSize) <= 0L) continue
                    val mime = if (iMime >= 0) cursor.getString(iMime) else null
                    val mType = if (iType >= 0) cursor.getInt(iType) else null
                    if (!ExternalAudioResolver.isScannableMediaFileCandidate(
                            name, mime, mType, MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO
                        )
                    ) continue
                    val folder = folderOf(cursor.getString(iPath).orEmpty())
                    if (LockedFormat.isNonSongFolder(folder)) continue
                    val pk = pathKeyOf(folder, name)
                    if (pk in seenKeys) continue
                    seenIds += id
                    seenKeys += pk
                    counts[folder] = (counts[folder] ?: 0) + 1
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
        }

        // 补充当前可直接访问的外置 USB / OTG 目录（若 MediaStore 未索引也能在扫描范围中看到）
        try {
            val roots = storageRoots()
            for (rootInfo in roots) {
                if (!rootInfo.isExternalVolume) continue
                try {
                    val rootPath = rootInfo.dir.absolutePath.trimEnd('/')
                    val stack = ArrayDeque<Pair<File, Int>>()
                    stack.addLast(rootInfo.dir to 0)
                    var visitedDirs = 0
                    var countedFiles = 0
                    while (stack.isNotEmpty() && visitedDirs < 300 && countedFiles < 2_000) {
                        coroutineContext.ensureActive()
                        val (dir, depth) = stack.removeLast()
                        if (depth > FS_MAX_DEPTH || !dir.canRead()) continue
                        visitedDirs++
                        val folder = filesystemFolderOf(dir.absolutePath, rootPath, rootInfo.volumeLabel, isExternalVolume = true)
                        val leaf = dir.name.lowercase()
                        if (depth > 0 && (leaf.startsWith(".") || leaf in FS_PRUNED_DIR_NAMES)) continue
                        if (LockedFormat.isNonSongFolder(folder)) continue
                        val children = dir.listFiles() ?: continue
                        for (child in children) {
                            coroutineContext.ensureActive()
                            val name = child.name
                            if (name.startsWith(".")) continue
                            if (child.isDirectory) {
                                if (depth < FS_MAX_DEPTH) stack.addLast(child to (depth + 1))
                                continue
                            }
                            if (!child.isFile || !child.canRead() || child.length() <= 0L) continue
                            if (!isAudioCandidate(name, null)) continue
                            val pk = pathKeyOf(folder, name)
                            if (seenKeys.add(pk)) {
                                counts[folder] = (counts[folder] ?: 0) + 1
                                countedFiles++
                            }
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Throwable) {
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
        }

        val safFolders = safTrees.map { tree ->
            val count = try {
                countSafTreeAudioFiles(tree)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                0
            }
            ScanFolderInfo(
                path = ExternalStoragePaths.safScopePathOf(tree.uriString),
                name = "外置 · ${tree.label}",
                songCount = count
            )
        }

        val regularFolders = counts.map { (path, count) ->
            ScanFolderInfo(
                path = path,
                name = path.substringAfterLast('/').ifBlank { "根目录" },
                songCount = count
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.path })

        safFolders + regularFolders
    }

    /** 按外部 URI 提供的线索从 MediaStore 直接查找单首歌曲（曲库缓存过旧时兜底）。 */
    fun findSingleSong(
        mediaId: Long?,
        pathHint: String?,
        displayName: String?,
        sizeBytes: Long
    ): Song? {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.TRACK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        fun cursorToSongs(uri: Uri, sel: String?, args: Array<String>?): List<Song> {
            val found = ArrayList<Song>()
            runCatching {
                context.contentResolver.query(uri, projection, sel, args, null)?.use { cursor ->
                    val iId = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                    val iTitle = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                    val iArtist = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                    val iAlbum = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                    val iAlbumId = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                    val iDur = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                    val iName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                    val iSize = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                    val iDate = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                    val iTrack = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
                    val iPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                    } else {
                        @Suppress("DEPRECATION")
                        cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                    }
                    while (cursor.moveToNext()) {
                        if (iId < 0) continue
                        val id = cursor.getLong(iId)
                        val name = if (iName >= 0) cursor.getString(iName)?.trim().orEmpty() else ""
                        val rawTitle = if (iTitle >= 0) cursor.getString(iTitle)?.trim().orEmpty() else ""
                        val folder = folderOf(if (iPath >= 0) cursor.getString(iPath).orEmpty() else "")
                        found += Song(
                            id = id,
                            title = ExternalAudioResolver.sanitizeTitle(rawTitle, name),
                            artist = sanitize(if (iArtist >= 0) cursor.getString(iArtist) else null),
                            album = sanitize(if (iAlbum >= 0) cursor.getString(iAlbum) else null),
                            albumId = if (iAlbumId >= 0) cursor.getLong(iAlbumId) else -1L,
                            durationMs = if (iDur >= 0) cursor.getLong(iDur) else 0L,
                            uri = ContentUris.withAppendedId(collection, id),
                            folderPath = folder,
                            folderName = folder.substringAfterLast('/').ifBlank { "根目录" },
                            displayName = name,
                            sizeBytes = if (iSize >= 0) cursor.getLong(iSize) else 0L,
                            dateAddedSec = if (iDate >= 0) cursor.getLong(iDate) else 0L,
                            track = if (iTrack >= 0) cursor.getInt(iTrack) else 0
                        )
                    }
                }
            }
            return found
        }

        if (mediaId != null && mediaId > 0L) {
            val byId = cursorToSongs(collection, "${MediaStore.Audio.Media._ID} = ?", arrayOf(mediaId.toString()))
            if (byId.isNotEmpty()) return byId.first()
        }

        val targetName = displayName?.takeIf { it.isNotBlank() }
            ?: ExternalAudioResolver.normalizeHintFolderAndName(pathHint)?.second
        if (!targetName.isNullOrBlank()) {
            val candidates = cursorToSongs(
                collection,
                "${MediaStore.Audio.Media.DISPLAY_NAME} = ?",
                arrayOf(targetName)
            )
            val idx = ExternalAudioResolver.matchLibrarySongIndex(
                entries = candidates,
                entryOf = { LibraryMatchEntry(it.id, it.folderPath, it.displayName, it.sizeBytes) },
                mediaId = mediaId,
                pathHint = pathHint,
                displayName = targetName,
                sizeBytes = sizeBytes
            )
            if (idx >= 0) return candidates[idx]
        }
        return null
    }

    private fun pathKeyOf(folder: String, displayName: String): String =
        "${folder.trim('/').lowercase()}/${displayName.trim().lowercase()}"

    private fun probeAudioMetadata(uri: Uri, rawPath: String?): ExternalAudioResolver.AudioMetadata {
        if (!rawPath.isNullOrBlank()) {
            val fromPath = ExternalAudioResolver.readMetadataFromPath(rawPath)
            if (fromPath.durationMs > 0L || !fromPath.title.isNullOrBlank() || !fromPath.artist.isNullOrBlank()) {
                return fromPath
            }
        }
        val lowerPath = rawPath?.lowercase().orEmpty()
        val lowerUri = uri.toString().lowercase()
        if (lowerPath.endsWith(".dsf") || lowerPath.endsWith(".dff") ||
            lowerUri.endsWith(".dsf") || lowerUri.endsWith(".dff")
        ) {
            return ExternalAudioResolver.AudioMetadata()
        }
        val mmr = MediaMetadataRetriever()
        return try {
            val ok = runCatching {
                mmr.setDataSource(context, uri)
                true
            }.getOrElse {
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        mmr.setDataSource(pfd.fileDescriptor)
                        true
                    } ?: false
                }.getOrDefault(false)
            }
            if (!ok) ExternalAudioResolver.AudioMetadata()
            else ExternalAudioResolver.AudioMetadata(
                title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim(),
                artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()
                    ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim(),
                album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim(),
                durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                track = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                    ?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0
            )
        } catch (_: Throwable) {
            ExternalAudioResolver.AudioMetadata()
        } finally {
            runCatching { mmr.release() }
        }
    }

    private data class ScanStorageRoot(
        val dir: File,
        val isExternalVolume: Boolean,
        val volumeLabel: String
    )

    private fun isAudioCandidate(name: String, mimeType: String?): Boolean {
        val ext = LockedFormat.extensionOf(name)
        return ext in LockedFormat.strictAudioExtensions ||
            ext in LockedFormat.plainUnsupportedExtensions ||
            LockedFormat.looksLikeLockedContainer(name) ||
            (mimeType?.startsWith("audio/", ignoreCase = true) == true)
    }

    private suspend fun scanUnindexedFilesystem(
        filterShortAudio: Boolean,
        filters: ScanFilters,
        folderPaths: Set<String>?,
        seenPathKeys: HashSet<String>,
        seenRawPaths: HashSet<String>,
        onScannedStep: () -> Unit,
        onExcludedUnsupported: () -> Unit,
        onExcludedShort: () -> Unit,
        out: MutableList<Song>,
        suspicious: MutableList<Pair<Song, Long>>,
        toMediaScan: MutableList<String>
    ) {
        val roots = try {
            storageRoots()
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            return
        }
        if (roots.isEmpty()) return

        val seenCanonicalDirs = HashSet<String>()
        var visitedDirs = 0

        for (rootInfo in roots) {
            try {
                val root = rootInfo.dir
            val rootPath = root.absolutePath.trimEnd('/')
            val stack = ArrayDeque<Pair<File, Int>>()
            if (folderPaths != null) {
                for (fp in folderPaths) {
                    if (fp.startsWith(ExternalStoragePaths.SAF_SCOPE_PREFIX)) continue
                    val target = resolveScopedTargetDir(root, rootPath, rootInfo, fp) ?: continue
                    if (target.isDirectory && target.canRead()) {
                        stack.addLast(target to 0)
                    }
                }
            } else {
                stack.addLast(root to 0)
            }

            while (stack.isNotEmpty() && visitedDirs < FS_MAX_DIRS) {
                coroutineContext.ensureActive()
                val (dir, depth) = stack.removeLast()
                if (depth > FS_MAX_DEPTH || !dir.canRead()) continue
                val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: dir.absolutePath
                if (!seenCanonicalDirs.add(canonical)) continue
                visitedDirs++

                val relFolder = filesystemFolderOf(
                    dirPath = dir.absolutePath,
                    rootPath = rootPath,
                    volumeLabel = rootInfo.volumeLabel,
                    isExternalVolume = rootInfo.isExternalVolume
                )
                val leaf = dir.name.lowercase()
                if (dir != root && (leaf.startsWith(".") || leaf in FS_PRUNED_DIR_NAMES)) continue
                if (relFolder.isNotEmpty()) {
                    if (filters.excludedDirs.isNotEmpty() &&
                        filters.excludedDirs.any { ex -> relFolder == ex || relFolder.startsWith("$ex/") }
                    ) continue
                    if (filters.excludeNonSongFolders && LockedFormat.isNonSongFolder(relFolder)) continue
                }

                val children = dir.listFiles() ?: continue
                val hasNoMedia = children.any { it.name == ".nomedia" }
                if (hasNoMedia && !rootInfo.isExternalVolume && !hasMusicFolderHint(relFolder)) continue

                for (child in children) {
                    coroutineContext.ensureActive()
                    val name = child.name
                    if (name.startsWith(".")) continue
                    if (child.isDirectory) {
                        if (folderPaths == null && depth < FS_MAX_DEPTH) {
                            stack.addLast(child to (depth + 1))
                        }
                        continue
                    }
                    if (!child.isFile || !child.canRead()) continue
                    val size = child.length()
                    if (size <= 0L) continue

                    if (!isAudioCandidate(name, null)) continue

                    val absPath = child.absolutePath
                    val pk = pathKeyOf(relFolder, name)
                    if (pk in seenPathKeys || absPath.lowercase() in seenRawPaths) continue

                    onScannedStep()
                    seenPathKeys += pk
                    seenRawPaths += absPath.lowercase()

                    if (folderPaths != null && relFolder !in folderPaths) continue
                    if (filters.excludeUnsupported && LockedFormat.isPlainUnsupported(name)) {
                        onExcludedUnsupported()
                        continue
                    }

                    val meta = ExternalAudioResolver.readMetadataFromPath(absPath)
                    val duration = meta.durationMs
                    if (filterShortAudio && duration in 1..14_000) {
                        onExcludedShort()
                        continue
                    }

                    if (toMediaScan.size < 512) toMediaScan += absPath

                    val song = Song(
                        id = unindexedSongId(absPath),
                        title = ExternalAudioResolver.sanitizeTitle(meta.title, name),
                        artist = sanitize(meta.artist),
                        album = sanitize(meta.album),
                        albumId = -1L,
                        durationMs = duration,
                        uri = Uri.fromFile(child),
                        folderPath = relFolder,
                        folderName = relFolder.substringAfterLast('/').ifBlank { "根目录" },
                        displayName = name,
                        sizeBytes = size,
                        dateAddedSec = child.lastModified() / 1000L,
                        track = meta.track
                    )
                    val suspiciousName = LockedFormat.looksLikeLockedContainer(name)
                    if (filters.excludeLocked && (suspiciousName || duration <= 0L)) {
                        suspicious += song to duration
                    } else {
                        out += song
                    }
                }
            }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
            }
        }
    }

    private fun resolveScopedTargetDir(
        root: File,
        rootPath: String,
        rootInfo: ScanStorageRoot,
        scopePath: String
    ): File? {
        if (scopePath.startsWith("/")) {
            return if (scopePath == rootPath || scopePath.startsWith("$rootPath/")) File(scopePath) else null
        }
        if (rootInfo.isExternalVolume) {
            val label = rootInfo.volumeLabel
            return when {
                scopePath == label -> root
                scopePath.startsWith("$label/") -> File(root, scopePath.removePrefix("$label/"))
                else -> null
            }
        }
        return if (scopePath.isBlank()) root else File(root, scopePath)
    }

    private suspend fun scanSafTrees(
        safTrees: List<SafScanTree>,
        filterShortAudio: Boolean,
        filters: ScanFilters,
        folderPaths: Set<String>?,
        seenPathKeys: HashSet<String>,
        seenRawPaths: HashSet<String>,
        onScannedStep: () -> Unit,
        onExcludedUnsupported: () -> Unit,
        onExcludedShort: () -> Unit,
        onExcludedNonSong: () -> Unit,
        out: MutableList<Song>,
        suspicious: MutableList<Pair<Song, Long>>
    ) {
        val primaryRootPath = ExternalStoragePaths.defaultPrimaryRoot()?.absolutePath?.trimEnd('/')
        for (tree in safTrees) {
            val treeScopePath = ExternalStoragePaths.safScopePathOf(tree.uriString)
            val baseFolder = ExternalStoragePaths.safFolderPath(tree.label, "")
            val entireTreeSelected = folderPaths == null || treeScopePath in folderPaths
            if (!entireTreeSelected) {
                val anySubSelected = folderPaths.orEmpty().any { it == baseFolder || it.startsWith("$baseFolder/") }
                if (!anySubSelected) continue
            }

            traverseSafTree(
                tree = tree,
                maxDirs = FS_MAX_DIRS,
                shouldEnterDir = { relSubDir ->
                    val folderPath = ExternalStoragePaths.safFolderPath(tree.label, relSubDir)
                    val excludedByUser = filters.excludedDirs.isNotEmpty() &&
                        filters.excludedDirs.any { ex -> folderPath == ex || folderPath.startsWith("$ex/") }
                    val excludedNonSong = relSubDir.isNotEmpty() &&
                        filters.excludeNonSongFolders &&
                        LockedFormat.isNonSongFolder(relSubDir)
                    if (excludedNonSong) onExcludedNonSong()
                    !excludedByUser && !excludedNonSong
                }
            ) { authority, childDocId, docUri, name, rawSize, lastModifiedMs, relSubDir ->
                val folderPath = ExternalStoragePaths.safFolderPath(tree.label, relSubDir)
                val docUriKey = docUri.toString().lowercase()
                if (docUriKey in seenRawPaths) return@traverseSafTree true
                if (isDuplicateOfIndexedDocument(
                        authority = authority,
                        docId = childDocId,
                        displayName = name,
                        primaryRootPath = primaryRootPath,
                        seenPathKeys = seenPathKeys,
                        seenRawPaths = seenRawPaths
                    )
                ) return@traverseSafTree true

                val pk = pathKeyOf(folderPath, name)
                if (pk in seenPathKeys) return@traverseSafTree true

                onScannedStep()
                seenPathKeys += pk
                seenRawPaths += docUriKey

                if (!entireTreeSelected && folderPath !in folderPaths.orEmpty()) {
                    return@traverseSafTree true
                }
                if (filters.excludeUnsupported && LockedFormat.isPlainUnsupported(name)) {
                    onExcludedUnsupported()
                    return@traverseSafTree true
                }

                val meta = probeAudioMetadata(docUri, null)
                val duration = meta.durationMs
                if (filterShortAudio && duration in 1..14_000) {
                    onExcludedShort()
                    return@traverseSafTree true
                }

                val song = Song(
                    id = unindexedSongId("saf:$docUriKey"),
                    title = ExternalAudioResolver.sanitizeTitle(meta.title, name),
                    artist = sanitize(meta.artist),
                    album = sanitize(meta.album),
                    albumId = -1L,
                    durationMs = duration,
                    uri = docUri,
                    folderPath = folderPath,
                    folderName = folderPath.substringAfterLast('/').ifBlank { tree.label },
                    displayName = name,
                    sizeBytes = rawSize.coerceAtLeast(0L),
                    dateAddedSec = (lastModifiedMs / 1000L).coerceAtLeast(0L),
                    track = meta.track
                )
                val suspiciousName = LockedFormat.looksLikeLockedContainer(name)
                if (filters.excludeLocked && (suspiciousName || duration <= 0L)) {
                    suspicious += song to duration
                } else {
                    out += song
                }
                true
            }
        }
    }

    private suspend fun countSafTreeAudioFiles(tree: SafScanTree): Int {
        var count = 0
        traverseSafTree(tree = tree, maxDirs = 300) { _, _, _, _, _, _, _ ->
            count++
            count < 5_000
        }
        return count
    }

    private suspend fun traverseSafTree(
        tree: SafScanTree,
        maxDirs: Int,
        shouldEnterDir: (relSubDir: String) -> Boolean = { true },
        onCandidate: suspend (
            authority: String?,
            childDocId: String,
            docUri: Uri,
            name: String,
            sizeBytes: Long,
            lastModifiedMs: Long,
            relSubDir: String
        ) -> Boolean
    ) {
        val treeUri = runCatching { Uri.parse(tree.uriString) }.getOrNull() ?: return
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return
        val stack = ArrayDeque<Triple<String, String, Int>>()
        stack.addLast(Triple(rootDocId, "", 0))
        var visitedDirs = 0

        while (stack.isNotEmpty() && visitedDirs < maxDirs) {
            coroutineContext.ensureActive()
            val (docId, relSubDir, depth) = stack.removeLast()
            if (depth > FS_MAX_DEPTH) continue
            visitedDirs++
            if (!shouldEnterDir(relSubDir)) continue

            val childrenUri = try {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            } catch (_: Throwable) {
                continue
            }
            try {
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val iId = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val iName = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val iMime = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val iSize = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val iMod = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        coroutineContext.ensureActive()
                        if (iId < 0 || iName < 0) continue
                        val childDocId = cursor.getString(iId)?.trim().orEmpty()
                        val name = cursor.getString(iName)?.trim().orEmpty()
                        if (childDocId.isEmpty() || name.isEmpty() || name.startsWith(".")) continue
                        val mime = if (iMime >= 0) cursor.getString(iMime) else null

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (name.lowercase() !in FS_PRUNED_DIR_NAMES && depth < FS_MAX_DEPTH) {
                                val childSub = if (relSubDir.isEmpty()) name else "$relSubDir/$name"
                                stack.addLast(Triple(childDocId, childSub, depth + 1))
                            }
                            continue
                        }

                        val rawSize = if (iSize >= 0 && !cursor.isNull(iSize)) cursor.getLong(iSize) else -1L
                        if (rawSize == 0L) continue
                        if (!isAudioCandidate(name, mime)) continue

                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
                        val lastMod = if (iMod >= 0 && !cursor.isNull(iMod)) cursor.getLong(iMod) else 0L
                        val keepGoing = onCandidate(
                            treeUri.authority,
                            childDocId,
                            docUri,
                            name,
                            rawSize,
                            lastMod,
                            relSubDir
                        )
                        if (!keepGoing) return
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                // 外置存储被拔出、系统组件缺失或权限被收回时静默跳过，保留其它可用目录
            }
        }
    }

    private fun isDuplicateOfIndexedDocument(
        authority: String?,
        docId: String,
        displayName: String,
        primaryRootPath: String?,
        seenPathKeys: Set<String>,
        seenRawPaths: Set<String>
    ): Boolean {
        if (authority != "com.android.externalstorage.documents" || !docId.contains(':')) return false
        val volId = docId.substringBefore(':')
        val relPath = docId.substringAfter(':').trimStart('/')
        if (relPath.isEmpty()) return false
        if (volId.equals("primary", ignoreCase = true)) {
            val folder = relPath.substringBeforeLast('/', "")
            if (pathKeyOf(folder, displayName) in seenPathKeys) return true
            if (!primaryRootPath.isNullOrBlank() && "$primaryRootPath/$relPath".lowercase() in seenRawPaths) return true
        } else if (volId.isNotBlank()) {
            if ("/storage/$volId/$relPath".lowercase() in seenRawPaths) return true
        }
        return false
    }

    private fun storageRoots(): List<ScanStorageRoot> {
        val roots = ArrayList<ScanStorageRoot>()
        val seenCanonical = HashSet<String>()
        fun addReadable(dir: File?, isExternal: Boolean) {
            if (dir == null || !dir.isDirectory || !dir.canRead()) return
            val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }.trimEnd('/')
            if (!seenCanonical.add(canonical)) return
            roots += ScanStorageRoot(
                dir = dir,
                isExternalVolume = isExternal,
                volumeLabel = if (isExternal) dir.name.ifBlank { "外置存储" } else ""
            )
        }
        val primary = ExternalStoragePaths.defaultPrimaryRoot()
        addReadable(primary, isExternal = false)
        runCatching { context.getExternalFilesDirs(null) }
            .getOrNull()
            ?.forEach { appDir ->
                if (appDir == null) return@forEach
                val marker = "${File.separator}Android${File.separator}data${File.separator}"
                val p = appDir.absolutePath
                val idx = p.indexOf(marker)
                if (idx > 0) addReadable(File(p.substring(0, idx)), isExternal = true)
            }
        ExternalStoragePaths.discoverReadableExternalRoots(context, primary)
            .forEach { addReadable(it, isExternal = true) }
        return roots
    }

    private fun filesystemFolderOf(
        dirPath: String,
        rootPath: String,
        volumeLabel: String,
        isExternalVolume: Boolean
    ): String {
        val cleanDir = dirPath.trimEnd('/')
        val relative = when {
            cleanDir == rootPath -> ""
            cleanDir.startsWith("$rootPath/") -> cleanDir.substring(rootPath.length + 1)
            else -> cleanDir
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ExternalStoragePaths.formatVolumeRelativeFolder(relative, volumeLabel, isExternalVolume)
        } else {
            cleanDir
        }
    }

    private fun hasMusicFolderHint(relFolder: String): Boolean {
        val lower = relFolder.lowercase()
        return FS_MUSIC_NOMEDIA_WHITELIST.any { lower.contains(it) }
    }

    /** 与 [scan] 中曲目目录计算保持完全一致的归一化（扫描范围用它做匹配） */
    private fun folderOf(path: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            path.trimEnd('/')
        } else {
            path.substringBeforeLast('/', "")
        }

    /**
     * 读文件头 64 字节，按魔数判断是否为已知加密容器（KGM/KGMA/KGG/VPR、NCM、KWM）。
     *
     * 这里只做 `startsWith` 比对，不做完整解析 —— 扫描要遍历整个曲库，
     * 每首都跑一遍 NCM 的两轮 AES 是不可接受的。真正的完整探测留给
     * [ContainerRestorer.probe]（还原流程才用）。
     *
     * 读不到一律按「不是」处理：宁可让可疑文件留在库里，也不要误删用户的歌。
     */
    private fun readIsLockedContainer(uri: Uri): Boolean = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val header = ByteArray(AudioDecoder.HEADER_MIN)
            var off = 0
            while (off < header.size) {
                val n = input.read(header, off, header.size - off)
                if (n < 0) break
                off += n
            }
            off == header.size && ContainerRestorer.looksLocked(header)
        } ?: false
    } catch (_: Throwable) {
        false
    }

    private fun sanitize(v: String?): String {
        val s = ExternalAudioResolver.repairMojibake(v?.trim().orEmpty())
        return if (s.isEmpty() || s == "<unknown>") UNKNOWN_ARTIST else s
    }

    companion object {
        private const val TAG = "SonanceScan"
        private const val FS_MAX_DEPTH = 8
        private const val FS_MAX_DIRS = 4_000
        private val FS_PRUNED_DIR_NAMES = setOf(
            "android", "dcim", "pictures", "movies", "backups",
            "cache", "log", "logs", "tmp", "temp", "lost+found"
        )
        private val FS_MUSIC_NOMEDIA_WHITELIST = listOf(
            "music", "song", "songs", "audio", "flac", "mp3", "lossless",
            "netease", "cloudmusic", "qqmusic", "kgmusic", "kuwo", "音乐", "歌曲", "无损"
        )

        private fun <T, K : Comparable<K>> sortWithKeys(
            items: List<T>,
            ascending: Boolean = true,
            keyOf: (T) -> K
        ): List<T> {
            if (items.size <= 1) return items
            val keyed = items.map { it to keyOf(it) }
            val cmp = Comparator<Pair<T, K>> { a, b -> a.second.compareTo(b.second) }
            val ordered = if (ascending) keyed.sortedWith(cmp) else keyed.sortedWith(cmp.reversed())
            return ordered.map { it.first }
        }

        fun groupAlbums(songs: List<Song>): List<Album> =
            sortWithKeys(
                songs.groupBy { it.albumId to it.album }
                    .map { (key, list) ->
                        Album(
                            albumId = key.first,
                            name = key.second,
                            artist = list.groupingBy { it.artist }.eachCount()
                                .maxByOrNull { it.value }?.key ?: UNKNOWN_ARTIST,
                            songs = list.sortedBy { it.track }
                        )
                    }
            ) { it.name.lowercase(Locale.ROOT) }

        fun groupArtists(songs: List<Song>, splitAndMerge: Boolean = true): List<Artist> {
            if (!splitAndMerge) {
                return sortWithKeys(
                    songs.groupBy { it.artist }
                        .map { (name, list) ->
                            Artist(name = name, songs = list, albumCount = list.map { it.albumId }.distinct().size)
                        }
                ) { it.name.lowercase(Locale.ROOT) }
            }

            // 先收集无歧义的独立歌手键（单人或强分隔符拆出的歌手），辅助“和/与/及”单字名消歧
            val knownSingleKeys = HashSet<String>(songs.size)
            for (s in songs) {
                val quick = splitArtistNames(s.artist, knownSingleKeys = emptySet())
                if (quick.size == 1 && !quick[0].any { it == '和' || it == '与' || it == '及' }) {
                    knownSingleKeys.add(normalizeArtistKey(quick[0]))
                } else if (quick.size > 1) {
                    for (part in quick) knownSingleKeys.add(normalizeArtistKey(part))
                }
            }

            // key -> (原始展示名计数表, 关联歌曲列表)
            val buckets = LinkedHashMap<String, Pair<MutableMap<String, Int>, MutableList<Song>>>()
            for (song in songs) {
                val names = splitArtistNames(song.artist, knownSingleKeys)
                val seenSongKeys = HashSet<String>(names.size)
                for (rawName in names) {
                    val key = normalizeArtistKey(rawName)
                    if (key.isEmpty() || !seenSongKeys.add(key)) continue
                    val bucket = buckets.getOrPut(key) {
                        LinkedHashMap<String, Int>() to ArrayList<Song>(4)
                    }
                    bucket.first[rawName] = (bucket.first[rawName] ?: 0) + 1
                    bucket.second.add(song)
                }
            }

            val grouped = buckets.values.map { (nameCounts, songList) ->
                val canonicalName = nameCounts.entries
                    .maxWithOrNull(
                        compareBy<Map.Entry<String, Int>> { it.value }
                            .thenBy { it.key.count { ch -> ch.isUpperCase() } }
                            .thenBy { it.key.length }
                    )?.key ?: UNKNOWN_ARTIST
                val distinctSongs = if (songList.size <= 1) songList else songList.distinctBy { it.id }
                Artist(
                    name = canonicalName,
                    songs = distinctSongs,
                    albumCount = distinctSongs.map { it.albumId }.distinct().size
                )
            }
            return sortWithKeys(grouped) { it.name.lowercase(Locale.ROOT) }
        }

        private val PAREN_FEAT_REGEX = Regex(
            pattern = "[\\(（\\[]\\s*(?:feat\\.?|ft\\.?|featuring|with)\\s+([^\\)）\\]]+)[\\)）\\]]",
            option = RegexOption.IGNORE_CASE
        )
        private val HARD_ARTIST_DELIM_REGEX = Regex("[/／;；,，、&＆+×]+")
        private val EN_COLLAB_REGEX = Regex(
            pattern = "\\s+(?:feat\\.?|ft\\.?|featuring|with|vs\\.?|x)\\s+",
            option = RegexOption.IGNORE_CASE
        )
        private val CN_SPACED_COLLAB_REGEX = Regex("\\s+[和与及]\\s+")
        private val MULTI_SPACE_REGEX = Regex("\\s+")

        /** 艺术家名称归一化键（去首尾空白、折叠连续空格、小写），用于同名合并匹配。 */
        fun normalizeArtistKey(name: String): String =
            name.trim().replace(MULTI_SPACE_REGEX, " ").lowercase(Locale.ROOT)

        /**
         * 将合辑/合唱歌手字符串拆分为独立歌手名称列表（例如 `"张杰和张碧晨"` -> `["张杰", "张碧晨"]`）。
         * 对无空格的中文连接词「和/与/及」做了消歧保护：避免误拆 `"杨和苏"` 等人名。
         */
        fun splitArtistNames(raw: String, knownSingleKeys: Set<String> = emptySet()): List<String> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.equals("<unknown>", ignoreCase = true)) {
                return listOf(UNKNOWN_ARTIST)
            }
            val expandedParens = PAREN_FEAT_REGEX.replace(trimmed) { mr -> ", ${mr.groupValues[1]}" }
            val stage1 = expandedParens.split(HARD_ARTIST_DELIM_REGEX)
            val stage2 = ArrayList<String>(stage1.size + 2)
            for (seg in stage1) {
                val parts = seg.split(EN_COLLAB_REGEX)
                for (p in parts) stage2.add(p)
            }
            val stage3 = ArrayList<String>(stage2.size + 2)
            for (seg in stage2) {
                val spaced = seg.split(CN_SPACED_COLLAB_REGEX)
                for (s in spaced) {
                    splitCnCollabTight(s.trim().replace(MULTI_SPACE_REGEX, " "), knownSingleKeys, stage3)
                }
            }
            val result = ArrayList<String>(stage3.size)
            val seenKeys = HashSet<String>(stage3.size)
            for (cand in stage3) {
                val clean = cand.trim().replace(MULTI_SPACE_REGEX, " ")
                if (clean.isEmpty()) continue
                val key = normalizeArtistKey(clean)
                if (seenKeys.add(key)) {
                    result.add(clean)
                }
            }
            return result.ifEmpty { listOf(trimmed) }
        }

        private fun splitCnCollabTight(
            text: String,
            knownSingleKeys: Set<String>,
            out: MutableList<String>
        ) {
            if (text.isEmpty()) return
            for (i in 1 until text.length - 1) {
                val ch = text[i]
                if (ch != '和' && ch != '与' && ch != '及') continue
                val left = text.substring(0, i).trim()
                val right = text.substring(i + 1).trim()
                if (left.isEmpty() || right.isEmpty()) continue
                val bothLong = left.length >= 2 && right.length >= 2
                val bothKnown = knownSingleKeys.isNotEmpty() &&
                    normalizeArtistKey(left) in knownSingleKeys &&
                    normalizeArtistKey(right) in knownSingleKeys
                if (bothLong || bothKnown) {
                    splitCnCollabTight(left, knownSingleKeys, out)
                    splitCnCollabTight(right, knownSingleKeys, out)
                    return
                }
            }
            out.add(text)
        }

        fun groupFolders(songs: List<Song>): List<MusicFolder> =
            sortWithKeys(
                songs.groupBy { it.folderPath }
                    .map { (path, list) -> MusicFolder(path = path, name = list.first().folderName, songs = list) }
            ) { it.name.lowercase(Locale.ROOT) }

        /**
         * 行为类排序字段（播放次数 / 最近播放）的排序键。
         *
         * 抽成纯函数是为了能单测 —— [Song] 带 `android.net.Uri` 字段，
         * 纯 JVM 测试构造不出来（项目没引 Robolectric）。
         *
         * 两个关键约定：
         * - 没有播放记录的当 **0** 次（降序时自然排最后）
         * - 没播过的用 **Int.MAX_VALUE** 当"最近播放序号"，降序时排在末尾
         */
        internal fun statsSortKey(songId: Long, field: SortField, stats: SongStats): Long =
            when (field) {
                SortField.PLAY_COUNT -> (stats.playCounts[songId] ?: 0).toLong()
                SortField.RECENT_PLAYED ->
                    (stats.recentOrder[songId] ?: Int.MAX_VALUE).toLong()
                else -> 0L
            }

        /**
         * 单首歌提取出的不可变排序键。
         *
         * 在排序前为每个元素一次性物化后再比较，避免排序过程中查表出现
         * 「有键走拼音、缺键退回码点」的混合比较而破坏全序传递性导致 `TimSort` 崩溃。
         */
        internal data class SongSortKey(
            val primaryLong: Long = 0L,
            val primaryText: String = "",
            val secondaryLong: Long = 0L,
            val secondaryText: String = ""
        ) : Comparable<SongSortKey> {
            override fun compareTo(other: SongSortKey): Int {
                val p1 = primaryLong.compareTo(other.primaryLong)
                if (p1 != 0) return p1
                val p2 = primaryText.compareTo(other.primaryText)
                if (p2 != 0) return p2
                val s1 = secondaryLong.compareTo(other.secondaryLong)
                if (s1 != 0) return s1
                return secondaryText.compareTo(other.secondaryText)
            }
        }

        internal data class SongSortDescriptor(
            val id: Long,
            val title: String,
            val artist: String,
            val album: String,
            val displayName: String,
            val track: Int,
            val durationMs: Long,
            val dateAddedSec: Long
        )

        private fun resolveTextSortKey(
            songId: Long,
            raw: String,
            keys: Map<Long, IndexKeys>,
            pick: (IndexKeys) -> String
        ): String {
            if (keys.isEmpty()) return raw.lowercase(Locale.ROOT)
            return keys[songId]?.let(pick) ?: IndexKey.of(raw)
        }

        internal fun songSortKey(
            id: Long,
            title: String,
            artist: String,
            album: String,
            displayName: String,
            track: Int,
            durationMs: Long,
            dateAddedSec: Long,
            field: SortField,
            stats: SongStats,
            keys: Map<Long, IndexKeys>
        ): SongSortKey = when (field) {
            SortField.TITLE -> SongSortKey(
                primaryText = resolveTextSortKey(id, title, keys) { it.title }
            )

            SortField.ARTIST -> SongSortKey(
                primaryText = resolveTextSortKey(id, artist, keys) { it.artist },
                secondaryText = album.lowercase(Locale.ROOT)
            )

            SortField.ALBUM -> SongSortKey(
                primaryText = resolveTextSortKey(id, album, keys) { it.album },
                secondaryLong = track.toLong()
            )

            SortField.DURATION -> SongSortKey(primaryLong = durationMs)
            SortField.DATE_ADDED -> SongSortKey(primaryLong = dateAddedSec)
            SortField.FILE_NAME -> SongSortKey(
                primaryText = resolveTextSortKey(id, displayName, keys) { it.fileName }
            )

            SortField.PLAY_COUNT,
            SortField.RECENT_PLAYED -> SongSortKey(
                primaryLong = statsSortKey(id, field, stats),
                secondaryText = title.lowercase(Locale.ROOT)
            )
        }

        internal fun collectionSortKey(
            primaryName: String,
            secondaryArtist: String,
            songs: List<Song>,
            field: SortField,
            stats: SongStats
        ): SongSortKey = when (field) {
            SortField.TITLE,
            SortField.ALBUM,
            SortField.FILE_NAME -> SongSortKey(
                primaryText = IndexKey.of(primaryName),
                secondaryText = IndexKey.of(secondaryArtist)
            )
            SortField.ARTIST -> SongSortKey(
                primaryText = IndexKey.of(secondaryArtist.ifBlank { primaryName }),
                secondaryText = IndexKey.of(primaryName)
            )
            SortField.DURATION -> SongSortKey(
                primaryLong = songs.sumOf { it.durationMs },
                secondaryText = IndexKey.of(primaryName)
            )
            SortField.DATE_ADDED -> SongSortKey(
                primaryLong = songs.maxOfOrNull { it.dateAddedSec } ?: 0L,
                secondaryText = IndexKey.of(primaryName)
            )
            SortField.PLAY_COUNT -> SongSortKey(
                primaryLong = songs.sumOf { (stats.playCounts[it.id] ?: 0).toLong() },
                secondaryText = IndexKey.of(primaryName)
            )
            SortField.RECENT_PLAYED -> SongSortKey(
                primaryLong = songs.minOfOrNull { (stats.recentOrder[it.id] ?: Int.MAX_VALUE).toLong() }
                    ?: Int.MAX_VALUE.toLong(),
                secondaryText = IndexKey.of(primaryName)
            )
        }

        fun sortAlbums(
            albums: List<Album>,
            field: SortField,
            ascending: Boolean,
            stats: SongStats = SongStats()
        ): List<Album> = sortWithKeys(albums, ascending) { a ->
            collectionSortKey(a.name, a.artist, a.songs, field, stats)
        }

        fun sortArtists(
            artists: List<Artist>,
            field: SortField,
            ascending: Boolean,
            stats: SongStats = SongStats()
        ): List<Artist> = sortWithKeys(artists, ascending) { a ->
            collectionSortKey(a.name, a.name, a.songs, field, stats)
        }

        fun sortFolders(
            folders: List<MusicFolder>,
            field: SortField,
            ascending: Boolean,
            stats: SongStats = SongStats()
        ): List<MusicFolder> = sortWithKeys(folders, ascending) { f ->
            collectionSortKey(f.name, f.name, f.songs, field, stats)
        }

        internal fun sortDescriptors(
            items: List<SongSortDescriptor>,
            field: SortField,
            ascending: Boolean,
            stats: SongStats = SongStats(),
            keys: Map<Long, IndexKeys> = emptyMap()
        ): List<SongSortDescriptor> = sortWithKeys(items, ascending) { d ->
            songSortKey(
                id = d.id,
                title = d.title,
                artist = d.artist,
                album = d.album,
                displayName = d.displayName,
                track = d.track,
                durationMs = d.durationMs,
                dateAddedSec = d.dateAddedSec,
                field = field,
                stats = stats,
                keys = keys
            )
        }

        fun sortSongs(
            songs: List<Song>,
            field: SortField,
            ascending: Boolean,
            stats: SongStats = SongStats(),
            /** songId → 四个文本字段的归一化排序键；为空则退回码点序 */
            keys: Map<Long, IndexKeys> = emptyMap()
        ): List<Song> = sortWithKeys(songs, ascending) { s ->
            songSortKey(
                id = s.id,
                title = s.title,
                artist = s.artist,
                album = s.album,
                displayName = s.displayName,
                track = s.track,
                durationMs = s.durationMs,
                dateAddedSec = s.dateAddedSec,
                field = field,
                stats = stats,
                keys = keys
            )
        }

        fun search(
            songs: List<Song>,
            query: String,
            pinyin: Map<Long, String> = emptyMap()
        ): List<Song> {
            if (query.isBlank()) return songs
            val q = query.trim().lowercase()
            // 拼音查询同样去掉空格，让 "zhou jie lun" 也能命中
            val pinyinQ = q.replace(" ", "")
            return songs.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q) ||
                    it.folderName.lowercase().contains(q) ||
                    (pinyinQ.isNotEmpty() && pinyin[it.id]?.contains(pinyinQ) == true)
            }
        }

        /**
         * 「点某首歌播放」时**进队列**的列表。
         *
         * 搜索是**找入口**，不是"我要只听这几首" —— 拿筛选后的列表当队列的话，
         * 用户搜一首歌点播放，队列里就只剩搜索结果（搜索只命中一首时就只剩那一首），
         * 播完就没了。用户报的就是这个（"点击播放就默认只把这首歌放入播放列表"）。
         *
         * 不搜索时列表本身就是完整曲库，直接用它，行为不变。
         *
         * 抽成**泛型**纯函数是为了可测：[SongsScreen] 要 `SonanceViewModel`，
         * JVM 单测里起不来；而 `Song` 又带 `android.net.Uri`、在 JVM 上构造不出来
         * （`Uri.parse` 是返回 null 的桩）。这个函数只做"用哪个列表"的选择、
         * 跟元素类型无关，所以泛型化没有任何代价 —— 和 [findDuplicatesIn] 同一个做法。
         *
         * @param display  列表当前显示的歌（可能被搜索筛过）
         * @param library  完整曲库（已排序、已排除隐藏项）
         * @param searching 当前是否在搜索
         */
        fun <T> playQueue(display: List<T>, library: List<T>, searching: Boolean): List<T> =
            if (searching) library else display
    }
}

/**
 * 排序需要的用户行为数据。
 *
 * 单独作为参数传进来，而不是让 `MediaRepository` 去依赖 `Prefs` ——
 * 这样这个对象仍然是无状态纯函数，也方便单测。
 */
data class SongStats(
    /** songId -> 播放次数 */
    val playCounts: Map<Long, Int> = emptyMap(),
    /** songId -> 最近播放序号（越小越近） */
    val recentOrder: Map<Long, Int> = emptyMap()
)

/**
 * 一组重复条目：保留 [keep]，其余 [duplicates] 建议从列表里隐藏。
 */
data class DuplicateGroup<T>(
    val key: String,
    val keep: T,
    val duplicates: List<T>
)

/**
 * 重复检测结果。
 *
 * - [exactGroups]：**同一首歌的多份文件** —— 标题、歌手归一化后一致，且时长在
 *   [DUPLICATE_DURATION_TOLERANCE_MS] 容差内。基本可以确定是重复
 *   （同一文件拷了两份 / 换过格式又留了原件）。
 * - [sameNameGroups]：**同名但时长不同** —— 可能是同一首的不同版本（现场 / 重录 / 不同码率），
 *   也可能是真的重复。所以清理时单独一个按钮、单独确认，不跟"确定重复"混在一起。
 *
 * 标题 / 歌手的「一致」是归一化后的一致：全角半角、大小写、括号修饰、音轨号前缀、
 * 复制体尾巴、中英标点、多歌手顺序都不算差异（见 [canonicalTitle] / [canonicalArtist]）。
 */
data class DuplicateReport<T>(
    val exactGroups: List<DuplicateGroup<T>>,
    val sameNameGroups: List<DuplicateGroup<T>>
) {
    val exactCount: Int get() = exactGroups.sumOf { it.duplicates.size }
    val sameNameCount: Int get() = sameNameGroups.sumOf { it.duplicates.size }
    val isEmpty: Boolean get() = exactCount == 0 && sameNameCount == 0
}

/**
 * 在内存里的曲库中找重复。**不碰文件系统**，纯列表比对。
 *
 * 比对前先把标题 / 歌手过一遍**繁 → 简**（[ChineseConverter]）：同一首歌在曲库里
 * 常常一份是简体标签、一份是繁体标签（台版 / 港版抓轨、老 CD 抓轨），不做这一步
 * 会把它俩当成两首不同的歌，正是"明明重复却检测不出来"的主因。
 *
 * 转换只作用于**判定键**，[Song] 里显示的值一个都不改。
 */
fun findDuplicates(songs: List<Song>, context: Context): DuplicateReport<Song> = findDuplicatesIn(
    items = songs,
    id = { it.id },
    title = { ChineseConverter.toSimplified(context, it.title) },
    artist = { ChineseConverter.toSimplified(context, it.artist) },
    durationMs = { it.durationMs },
    sizeBytes = { it.sizeBytes }
)

/**
 * 判定「同一首歌」时允许的时长偏差（毫秒）。
 *
 * 同一首歌重新编码（换码率、mp3 ↔ flac）后时长常差几百毫秒，硬比相等会漏判。
 * 取 **1 秒以下**：真·不同版本（现场 / 重录）通常差几十秒，不会被误并。
 */
internal const val DUPLICATE_DURATION_TOLERANCE_MS = 1000L

/** 全角转半角，顺带做 Unicode 兼容分解（`Ｈｅｌｌｏ` → `Hello`、`①` → `1`） */
private fun normalizeWidth(s: String): String =
    runCatching { java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC) }
        .getOrDefault(s)

/** 括号及其内容：`(Live)` / `【伴奏】` / `（1）` */
private val TITLE_BRACKET = Regex("""[(\[【（][^)\]】）]*[)\]】）]""")

/** 开头的音轨号：`01 - ` / `03.` / `12、` */
private val TITLE_TRACK_PREFIX = Regex("""^\s*\d{1,3}\s*[-–—.、_]\s*""")

/** 复制体尾巴：`- 副本` / ` copy 2` */
private val TITLE_COPY_TAIL = Regex("""(?i)[-_ ]*(copy|副本|拷贝)\s*\d*\s*$""")

/** 标点 / 空白一律折叠成空格 */
private val TITLE_NON_WORD = Regex("""[^\p{L}\p{N}]+""")
private val WHITESPACE_RUN = Regex("""\s+""")

/**
 * 标题归一化 —— 把「同一首歌的不同写法」折叠成同一个键。
 *
 * 覆盖曲库里真实存在的差异：全角半角、大小写、括号修饰（`(Live)` / `【伴奏】`）、
 * 开头音轨号（`01 - `）、复制体尾巴（`X (1)` / `X - 副本`）、中英标点。
 *
 * 只在去重判定里用，**不写回 [Song]** —— 列表里显示的仍是原始标题。
 */
internal fun canonicalTitle(raw: String): String {
    if (raw.isBlank()) return ""
    var s = normalizeWidth(raw).lowercase()
    s = TITLE_COPY_TAIL.replace(s, "")
    s = TITLE_TRACK_PREFIX.replace(s, "")
    s = TITLE_BRACKET.replace(s, " ")
    s = TITLE_NON_WORD.replace(s, " ")
    return s.trim().replace(WHITESPACE_RUN, " ")
}

/** 歌手分隔符：`A/B`、`A、B`、`A & B`、`A feat. B` 都视为同一组人 */
private val ARTIST_SEPARATOR =
    Regex("""(?i)\s*(?:[/\\、,，;；&＆+]|feat\.?|ft\.?|with)\s*""")

/** 视为「没有歌手信息」的写法 —— 这类条目在聚簇时按通配处理 */
private val UNKNOWN_ARTIST_TOKENS = setOf(
    UNKNOWN_ARTIST.lowercase(), "unknown", "<unknown>", "未知", "未知歌手"
)

/**
 * 歌手归一化。返回空串表示「歌手未知」，调用方按**通配**处理 ——
 * 同一首歌常常一份打了标签、一份没打，按空串硬分桶就永远聚不到一起。
 */
internal fun canonicalArtist(raw: String): String {
    val s = normalizeWidth(raw).lowercase().trim()
    if (s.isEmpty() || s in UNKNOWN_ARTIST_TOKENS) return ""
    return s.split(ARTIST_SEPARATOR)
        .map { it.trim() }
        .filter { it.isNotEmpty() && it !in UNKNOWN_ARTIST_TOKENS }
        .distinct()
        .sorted()
        .joinToString("/")
}

/**
 * 同一标题下的条目按歌手聚簇。
 *
 * 歌手未知（归一化后为空）的条目**与任何簇兼容**：先并进已有簇，没有簇时自己起一个
 * 待定簇（后续有具名歌手进来会补上代表歌手）。
 */
private fun <T> clusterByArtist(items: List<T>, artist: (T) -> String): List<MutableList<T>> {
    val clusters = ArrayList<MutableList<T>>()
    val reps = ArrayList<String>()
    for (item in items) {
        val a = canonicalArtist(artist(item))
        if (a.isEmpty()) {
            if (clusters.isEmpty()) {
                clusters.add(ArrayList<T>(2).also { it.add(item) })
                reps.add("")
            } else {
                clusters[0].add(item)
            }
            continue
        }
        val idx = reps.indexOfFirst { it.isEmpty() || it == a }
        if (idx >= 0) {
            clusters[idx].add(item)
            if (reps[idx].isEmpty()) reps[idx] = a
        } else {
            clusters.add(ArrayList<T>(2).also { it.add(item) })
            reps.add(a)
        }
    }
    return clusters
}

/**
 * 把一簇条目按时长（带 [DUPLICATE_DURATION_TOLERANCE_MS] 容差）切成若干子簇。
 *
 * 先按时长排序，再让每个子簇的**跨度**不超过容差 —— 避免 200.0 / 200.9 / 201.8
 * 这种链式相邻被串成一串（跨度 1.8s，其实已经是两首不同的东西）。
 */
private fun <T> splitByDuration(items: List<T>, durationMs: (T) -> Long): List<MutableList<T>> {
    if (items.size < 2) return listOf(ArrayList(items))
    val sorted = items.sortedBy { durationMs(it) }
    val out = ArrayList<MutableList<T>>()
    var current = ArrayList<T>()
    var firstMs = 0L
    for (item in sorted) {
        val d = durationMs(item)
        if (current.isEmpty()) {
            firstMs = d
            current.add(item)
        } else if (d - firstMs < DUPLICATE_DURATION_TOLERANCE_MS) {
            current.add(item)
        } else {
            out.add(current)
            current = ArrayList()
            firstMs = d
            current.add(item)
        }
    }
    if (current.isNotEmpty()) out.add(current)
    return out
}

/**
 * 去重的核心逻辑。做成泛型是为了能在**纯 JVM 单测**里覆盖 ——
 * [Song] 带 `android.net.Uri` 字段，普通单元测试构造不出来（项目没引 Robolectric）。
 *
 * 分三层判定：
 * 1. **标题**（归一化后）分桶 —— 「是不是同一首歌」的主键；
 * 2. 同标题下按**歌手**聚簇，歌手未知者当通配；
 * 3. 簇内按**时长**（带容差）切分：时长一致 → 确定重复；否则 → 同名待确认。
 *
 * 归一化见 [canonicalTitle] / [canonicalArtist]，容差见 [DUPLICATE_DURATION_TOLERANCE_MS]。
 */
internal fun <T> findDuplicatesIn(
    items: List<T>,
    id: (T) -> Long,
    title: (T) -> String,
    artist: (T) -> String,
    durationMs: (T) -> Long,
    sizeBytes: (T) -> Long
): DuplicateReport<T> {
    if (items.size < 2) return DuplicateReport(emptyList(), emptyList())

    // 1) 按归一化标题分桶
    val byTitle = LinkedHashMap<String, MutableList<T>>()
    for (item in items) {
        val t = canonicalTitle(title(item))
        if (t.isEmpty()) continue
        byTitle.getOrPut(t) { ArrayList(2) }.add(item)
    }

    val exactGroups = ArrayList<DuplicateGroup<T>>()
    val sameNameGroups = ArrayList<DuplicateGroup<T>>()

    for ((titleKey, titleGroup) in byTitle) {
        if (titleGroup.size < 2) continue

        // 2) 同标题下按歌手聚簇（歌手未知 = 通配）
        for (cluster in clusterByArtist(titleGroup, artist)) {
            if (cluster.size < 2) continue

            // 3) 时长一致（含容差）的算「确定重复」，保留体积最大的那份
            //    （同样时长下体积大 = 码率更高）
            val hiddenHere = HashSet<Long>()
            for (sub in splitByDuration(cluster, durationMs)) {
                if (sub.size < 2) continue
                val sorted = sub.sortedByDescending { sizeBytes(it) }
                val dups = sorted.drop(1)
                exactGroups.add(DuplicateGroup(titleKey, sorted.first(), dups))
                dups.forEach { hiddenHere.add(id(it)) }
            }

            // 4) 剩下的（时长不同 / 没被算进重复）只要还有 ≥2 个，就算同名。
            //    保留时长最长的那份（通常是完整版）。
            val rest = cluster.filter { id(it) !in hiddenHere }
            if (rest.size >= 2) {
                val sorted = rest.sortedByDescending { durationMs(it) }
                sameNameGroups.add(DuplicateGroup(titleKey, sorted.first(), sorted.drop(1)))
            }
        }
    }

    return DuplicateReport(exactGroups, sameNameGroups)
}

/**
 * 把扫描结果序列化成 JSON 写进 Prefs，避免下次冷启动再跑一遍 MediaStore。
 *
 * 字段与 [Song] 的 data class 字段一一对应——id / uri 这两个最关键：
 * 文件被外部删了之后，[id] 还在但访问可能拿不到内容；保留它在 cache 里也没坏处，
 * 真用到了再 lazy-load 一次 MediaStore 行，发现不存在就忽略。
 */
fun encodeSongsToJson(songs: List<Song>): String {
    val arr = JSONArray()
    for (s in songs) {
        arr.put(JSONObject().apply {
            put("id", s.id)
            put("title", s.title)
            put("artist", s.artist)
            put("album", s.album)
            put("albumId", s.albumId)
            put("durationMs", s.durationMs)
            put("uri", s.uri.toString())
            put("folderPath", s.folderPath)
            put("folderName", s.folderName)
            put("displayName", s.displayName)
            put("sizeBytes", s.sizeBytes)
            put("dateAddedSec", s.dateAddedSec)
            put("track", s.track)
        })
    }
    return arr.toString()
}

fun decodeSongsFromJson(json: String): List<Song> {
    val arr = JSONArray(json)
    val out = ArrayList<Song>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        if (!o.has("id")) continue
        val uriText = o.optString("uri")
        if (uriText.isBlank()) continue
        out += Song(
            id = o.optLong("id"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = o.optString("album"),
            albumId = o.optLong("albumId"),
            durationMs = o.optLong("durationMs"),
            uri = Uri.parse(uriText),
            folderPath = o.optString("folderPath"),
            folderName = o.optString("folderName"),
            displayName = o.optString("displayName"),
            sizeBytes = o.optLong("sizeBytes"),
            dateAddedSec = o.optLong("dateAddedSec"),
            track = o.optInt("track")
        )
    }
    return out
}
