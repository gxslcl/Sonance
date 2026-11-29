package com.sonance.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * 「上一次播放封面 + 背景色带」的落盘快照：冷启动首帧同步读回，
 * 让播放页封面与主界面沉浸背景**第一帧就在**，而不是先空白 / 先兜底色再渐变。
 *
 * 性能优化：
 * - 启动首次检查磁盘后置位缓存标志，后续滚动/切歌零主线程 `File.exists()` / `listFiles()`；
 * - [saveCoverDebounced] 对快速切歌做 800ms 防抖与同 songId 去重，且缩至 360px / JPEG q=80，
 *   消除连切时单次 `135ms` 大图 JPEG 压缩与 GC 尖刺。
 */
object LaunchCoverSnapshot {
    private const val COVER_PREFIX = "launch_cover_"
    private const val BANDS_PREFIX = "launch_bands_"
    private const val MAX_SNAPSHOT_PX = 360
    private const val DEBOUNCE_MS = 800L

    @Volatile
    private var cachedCover: Pair<Long, ImageBitmap>? = null

    @Volatile
    private var cachedBands: Pair<Long, List<Color>>? = null

    @Volatile
    private var cachedAnySongId: Long = Long.MIN_VALUE

    @Volatile
    private var diskCheckedAnyCover = false

    @Volatile
    private var diskCheckedAnyBands = false

    @Volatile
    private var lastSavedCoverSongId: Long = -1L

    @Volatile
    private var lastSavedBandsSongId: Long = -1L

    private val saveExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "sonance-launch-snapshot").apply { isDaemon = true }
    }
    private val debounceLock = Any()
    private var pendingCoverTask: ScheduledFuture<*>? = null

    private fun coverFile(context: Context, songId: Long) =
        File(context.filesDir, "$COVER_PREFIX$songId.jpg")

    private fun bandsFile(context: Context, songId: Long) =
        File(context.filesDir, "$BANDS_PREFIX$songId.txt")

    private fun firstFile(context: Context, prefix: String): File? =
        context.filesDir.listFiles { f -> f.name.startsWith(prefix) && f.isFile }
            ?.maxByOrNull { it.lastModified() }

    private fun idOf(file: File, prefix: String): Long =
        file.name.removePrefix(prefix).substringBefore('.').toLongOrNull() ?: -1L

    fun saveCoverDebounced(context: Context, songId: Long, bitmap: ImageBitmap) {
        if (songId == 0L || songId == -1L) return
        if (lastSavedCoverSongId == songId && cachedCover?.first == songId) return
        val app = context.applicationContext
        cachedCover = songId to bitmap
        cachedAnySongId = songId
        synchronized(debounceLock) {
            pendingCoverTask?.cancel(false)
            pendingCoverTask = saveExecutor.schedule({
                saveCover(app, songId, bitmap)
            }, DEBOUNCE_MS, TimeUnit.MILLISECONDS)
        }
    }

    /** 落盘封面（调用方保证在后台线程）。无效 songId 或同曲目已落盘时跳过。 */
    fun saveCover(context: Context, songId: Long, bitmap: ImageBitmap) {
        if (songId == 0L || songId == -1L) return
        if (lastSavedCoverSongId == songId && cachedCover?.first == songId) return
        runCatching {
            val raw = bitmap.asAndroidBitmap()
            if (raw.isRecycled || raw.width <= 0 || raw.height <= 0) return
            val software = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                raw.config == Bitmap.Config.HARDWARE
            ) {
                raw.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                raw
            }
            val longest = maxOf(software.width, software.height)
            val scaled = if (longest > MAX_SNAPSHOT_PX) {
                val ratio = MAX_SNAPSHOT_PX.toFloat() / longest.toFloat()
                Bitmap.createScaledBitmap(
                    software,
                    (software.width * ratio).toInt().coerceAtLeast(1),
                    (software.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                software
            }
            val out = coverFile(context, songId)
            val tmp = File(context.filesDir, "$COVER_PREFIX.songid.tmp")
            tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            if (scaled !== software) scaled.recycle()
            if (software !== raw) software.recycle()
            context.filesDir.listFiles { f -> f.name.startsWith(COVER_PREFIX) && f != out && f != tmp }
                ?.forEach { it.delete() }
            if (out.exists()) out.delete()
            tmp.renameTo(out)
            cachedCover = songId to bitmap
            cachedAnySongId = songId
            lastSavedCoverSongId = songId
            diskCheckedAnyCover = true
        }
    }

    /** 落盘背景色带（调用方保证在后台线程）。 */
    fun saveBands(context: Context, songId: Long, bands: List<Color>) {
        if (songId == 0L || songId == -1L || bands.isEmpty()) return
        if (lastSavedBandsSongId == songId && cachedBands?.first == songId) return
        runCatching {
            val out = bandsFile(context, songId)
            out.writeText(bands.joinToString(",") { it.toArgb().toString() })
            context.filesDir.listFiles { f -> f.name.startsWith(BANDS_PREFIX) && f != out }
                ?.forEach { it.delete() }
            cachedBands = songId to bands
            lastSavedBandsSongId = songId
            diskCheckedAnyBands = true
        }
    }

    /** 同步取指定歌的快照封面；启动首次已读入后不重复扫盘，避免滚动期间主线程 IO。 */
    fun peekCover(context: Context, songId: Long): ImageBitmap? {
        if (songId == 0L || songId == -1L) return null
        cachedCover?.let { return if (it.first == songId) it.second else null }
        if (diskCheckedAnyCover) return null
        diskCheckedAnyCover = true
        val f = coverFile(context, songId)
        if (!f.exists()) return null
        return decode(f)?.also {
            cachedCover = songId to it
            cachedAnySongId = songId
            lastSavedCoverSongId = songId
        }
    }

    /** 同步取指定歌的背景色带快照；没有则 null。进程内缓存一次，绘制期调用零 I/O。 */
    fun peekBands(context: Context, songId: Long): List<Color>? {
        if (songId == 0L || songId == -1L) return null
        cachedBands?.let { return if (it.first == songId) it.second else null }
        if (diskCheckedAnyBands) return null
        diskCheckedAnyBands = true
        val f = bandsFile(context, songId)
        if (!f.exists()) return null
        return runCatching {
            f.readText().split(",").mapNotNull { it.trim().toIntOrNull()?.let(::Color) }
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.also {
            cachedBands = songId to it
            lastSavedBandsSongId = songId
        }
    }

    /** 同步取最近一首的快照封面（不校验 id，供背景首帧种子化）。 */
    fun peekAnyCover(context: Context): ImageBitmap? {
        cachedCover?.let { return it.second }
        if (diskCheckedAnyCover) return null
        diskCheckedAnyCover = true
        val f = firstFile(context, COVER_PREFIX) ?: return null
        val id = idOf(f, COVER_PREFIX)
        return decode(f)?.also {
            cachedCover = id to it
            cachedAnySongId = id
            lastSavedCoverSongId = id
        }
    }

    /** 最近一首快照的 songId；没有则 -1。 */
    fun anySongId(context: Context): Long {
        cachedCover?.let { return it.first }
        if (cachedAnySongId != Long.MIN_VALUE) return cachedAnySongId
        val f = firstFile(context, COVER_PREFIX) ?: return (-1L).also { cachedAnySongId = it }
        return idOf(f, COVER_PREFIX).also { cachedAnySongId = it }
    }

    /** 同步取最近一首的背景色带；没有则 null。 */
    fun peekAnyBands(context: Context): List<Color>? {
        cachedBands?.let { return it.second }
        if (diskCheckedAnyBands) return null
        diskCheckedAnyBands = true
        val f = firstFile(context, BANDS_PREFIX) ?: return null
        val id = idOf(f, BANDS_PREFIX)
        return runCatching {
            f.readText().split(",").mapNotNull { it.trim().toIntOrNull()?.let(::Color) }
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.also {
            cachedBands = id to it
            lastSavedBandsSongId = id
        }
    }

    private fun decode(f: File): ImageBitmap? =
        runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
}