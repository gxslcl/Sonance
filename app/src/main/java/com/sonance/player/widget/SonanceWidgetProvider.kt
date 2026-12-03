package com.sonance.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import androidx.core.content.ContextCompat
import com.sonance.player.MainActivity
import com.sonance.player.R
import com.sonance.player.data.Prefs
import com.sonance.player.playback.PlaybackCommands
import com.sonance.player.ui.theme.Skin
import com.sonance.player.ui.theme.Skins
import java.util.concurrent.Executors

internal enum class WidgetProgressMode {
    NONE,
    THIN_BOTTOM,
    RAIL_WITH_DOT
}

/**
 * STYLE A 桌面小组件全家族枚举：
 * 完整保留原有 5 列系列（3×1 / 5×1 / 3×2 / 5×2 / 5×4），
 * 并新增一套独立的 4 列系列（2×1 / 4×1 / 2×2 / 4×2 / 4×4），共 10 套。
 *
 * 所有样式共用 [WidgetRenderer] 渲染链与同一套 `widget_*` view id（未使用的元素在各自 XML 中设为 gone + 0dp）。
 */
internal enum class WidgetStyle(
    val providerClass: Class<out AppWidgetProvider>,
    @LayoutRes val layoutId: Int,
    val coverClass: WidgetCoverClass,
    val isFourCol: Boolean,
    val showCover: Boolean,
    val hasMiniCover: Boolean,
    val hasAccentBar: Boolean,
    val hasHqBadge: Boolean,
    val showBrand: Boolean,
    val supportsLyricToggle: Boolean,
    val isCornerPillControls: Boolean,
    val isPillPlayButton: Boolean,
    val progressMode: WidgetProgressMode,
    val triLineLyrics: Boolean,
    val playBtnWdp: Int,
    val playBtnHdp: Int,
    val baseCoverDp: Float,
    val baseMiniDp: Float,
    val coverPx: Int,
    val miniCoverPx: Int,
    val coverRadiusRatio: Float,
    val defaultWidthDp: Int,
    val defaultHeightDp: Int
) {
    // ===== 保留 · 一行 5 格系列（5 套） =====
    BAR(
        SonanceWidgetBar::class.java, R.layout.widget_bar,
        WidgetCoverClass.BAR, isFourCol = false,
        showCover = true, hasMiniCover = false, hasAccentBar = false, hasHqBadge = false,
        showBrand = false, supportsLyricToggle = true, isCornerPillControls = false,
        isPillPlayButton = false, progressMode = WidgetProgressMode.THIN_BOTTOM, triLineLyrics = false,
        playBtnWdp = 34, playBtnHdp = 34, baseCoverDp = 46f, baseMiniDp = 0f,
        coverPx = 144, miniCoverPx = 0,
        coverRadiusRatio = 0.22f, defaultWidthDp = 340, defaultHeightDp = 72
    ),
    CARD(
        SonanceWidgetCard::class.java, R.layout.widget_card,
        WidgetCoverClass.CARD, isFourCol = false,
        showCover = true, hasMiniCover = true, hasAccentBar = false, hasHqBadge = false,
        showBrand = false, supportsLyricToggle = true, isCornerPillControls = true,
        isPillPlayButton = true, progressMode = WidgetProgressMode.NONE, triLineLyrics = false,
        playBtnWdp = 56, playBtnHdp = 28, baseCoverDp = 78f, baseMiniDp = 28f,
        coverPx = 234, miniCoverPx = 84,
        coverRadiusRatio = 0.20f, defaultWidthDp = 210, defaultHeightDp = 152
    ),
    WIDE(
        SonanceWidgetWide::class.java, R.layout.widget_wide,
        WidgetCoverClass.WIDE, isFourCol = false,
        showCover = true, hasMiniCover = false, hasAccentBar = false, hasHqBadge = true,
        showBrand = false, supportsLyricToggle = true, isCornerPillControls = false,
        isPillPlayButton = false, progressMode = WidgetProgressMode.RAIL_WITH_DOT, triLineLyrics = false,
        playBtnWdp = 36, playBtnHdp = 36, baseCoverDp = 112f, baseMiniDp = 0f,
        coverPx = 256, miniCoverPx = 0,
        coverRadiusRatio = 0.13f, defaultWidthDp = 340, defaultHeightDp = 156
    ),
    MINIMAL(
        SonanceWidgetMinimal::class.java, R.layout.widget_minimal,
        WidgetCoverClass.NONE, isFourCol = false,
        showCover = false, hasMiniCover = false, hasAccentBar = true, hasHqBadge = false,
        showBrand = false, supportsLyricToggle = true, isCornerPillControls = false,
        isPillPlayButton = false, progressMode = WidgetProgressMode.NONE, triLineLyrics = false,
        playBtnWdp = 32, playBtnHdp = 32, baseCoverDp = 0f, baseMiniDp = 0f,
        coverPx = 0, miniCoverPx = 0,
        coverRadiusRatio = 0.20f, defaultWidthDp = 210, defaultHeightDp = 72
    ),
    LARGE(
        SonanceWidgetLarge::class.java, R.layout.widget_large,
        WidgetCoverClass.LARGE, isFourCol = false,
        showCover = true, hasMiniCover = true, hasAccentBar = false, hasHqBadge = false,
        showBrand = true, supportsLyricToggle = true, isCornerPillControls = true,
        isPillPlayButton = false, progressMode = WidgetProgressMode.RAIL_WITH_DOT, triLineLyrics = true,
        playBtnWdp = 44, playBtnHdp = 44, baseCoverDp = 124f, baseMiniDp = 40f,
        coverPx = 288, miniCoverPx = 104,
        coverRadiusRatio = 0.13f, defaultWidthDp = 340, defaultHeightDp = 310
    ),

    // ===== 新增 · 一行 4 格系列（5 套） =====
    BAR_4(
        SonanceWidgetBar4::class.java, R.layout.widget_bar_4,
        WidgetCoverClass.BAR, isFourCol = true,
        showCover = true, hasMiniCover = false, hasAccentBar = false, hasHqBadge = false,
        showBrand = false, supportsLyricToggle = true, isCornerPillControls = false,
        isPillPlayButton = false, progressMode = WidgetProgressMode.THIN_BOTTOM, triLineLyrics = false,
        playBtnWdp = 32, playBtnHdp = 32, baseCoverDp = 40f, baseMiniDp = 0f,
        coverPx = 132, miniCoverPx = 0,
        coverRadiusRatio = 0.22f, defaultWidthDp = 280, defaultHeightDp = 70
    ),
    CARD_4(
        SonanceWidgetCard4::class.java, R.layout.widget_card_4,
        WidgetCoverClass.CARD, isFourCol = true,
        showCover = true, hasMiniCover = true, hasAccentBar = false, hasHqBadge = false,
        showBrand = false, supportsLyricToggle = true, isCornerPillControls = true,
        isPillPlayButton = true, progressMode = WidgetProgressMode.NONE, triLineLyrics = false,
        playBtnWdp = 48, playBtnHdp = 27, baseCoverDp = 74f, baseMiniDp = 26f,
        coverPx = 222, miniCoverPx = 78,
        coverRadiusRatio = 0.20f, defaultWidthDp = 156, defaultHeightDp = 152
    ),
    WIDE_4(
        SonanceWidgetWide4::class.java, R.layout.widget_wide_4,
        WidgetCoverClass.WIDE, isFourCol = true,
        showCover = true, hasMiniCover = false, hasAccentBar = false, hasHqBadge = true,
        showBrand = false, supportsLyricToggle = true, isCornerPillControls = false,
        isPillPlayButton = false, progressMode = WidgetProgressMode.RAIL_WITH_DOT, triLineLyrics = false,
        playBtnWdp = 34, playBtnHdp = 34, baseCoverDp = 84f, baseMiniDp = 0f,
        coverPx = 232, miniCoverPx = 0,
        coverRadiusRatio = 0.13f, defaultWidthDp = 280, defaultHeightDp = 152
    ),
    MINIMAL_4(
        SonanceWidgetMinimal4::class.java, R.layout.widget_minimal_4,
        WidgetCoverClass.NONE, isFourCol = true,
        showCover = false, hasMiniCover = false, hasAccentBar = true, hasHqBadge = false,
        showBrand = false, supportsLyricToggle = false, isCornerPillControls = false,
        isPillPlayButton = false, progressMode = WidgetProgressMode.NONE, triLineLyrics = false,
        playBtnWdp = 31, playBtnHdp = 31, baseCoverDp = 0f, baseMiniDp = 0f,
        coverPx = 0, miniCoverPx = 0,
        coverRadiusRatio = 0.20f, defaultWidthDp = 156, defaultHeightDp = 70
    ),
    LARGE_4(
        SonanceWidgetLarge4::class.java, R.layout.widget_large_4,
        WidgetCoverClass.LARGE, isFourCol = true,
        showCover = true, hasMiniCover = true, hasAccentBar = false, hasHqBadge = false,
        showBrand = true, supportsLyricToggle = true, isCornerPillControls = true,
        isPillPlayButton = false, progressMode = WidgetProgressMode.RAIL_WITH_DOT, triLineLyrics = true,
        playBtnWdp = 41, playBtnHdp = 41, baseCoverDp = 114f, baseMiniDp = 38f,
        coverPx = 264, miniCoverPx = 96,
        coverRadiusRatio = 0.13f, defaultWidthDp = 280, defaultHeightDp = 296
    );
}

/**
 * 所有小组件样式共用的基类。
 *
 * 按钮通过显式 Intent 直达 [WidgetCommandReceiver] 与 [PlaybackCommands]。
 */
abstract class SonanceWidgetProvider internal constructor(
    private val style: WidgetStyle
) : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SonanceWidgets.invalidateWidgetPresence(true)
        com.sonance.player.playback.PlaybackService.wakePlaybackTicker()
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // 10 个 Provider 共享全局存在缓存：单个样式被删不应一刀切关掉其余样式的刷新
        SonanceWidgets.invalidateWidgetPresence(null)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pending = goAsync()
        val app = context.applicationContext
        val ids = appWidgetIds.copyOf()
        SonanceWidgets.invalidateWidgetPresence(if (ids.isNotEmpty()) true else null)
        com.sonance.player.playback.PlaybackService.refreshLyricsIfEmpty()
        com.sonance.player.playback.PlaybackService.wakePlaybackTicker()
        Thread {
            try {
                ids.forEach { WidgetRenderer.render(app, appWidgetManager, it, style) }
            } finally {
                runCatching { pending.finish() }
            }
        }.start()
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                WidgetRenderer.render(app, appWidgetManager, appWidgetId, style, newOptions)
            } finally {
                runCatching { pending.finish() }
            }
        }.start()
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val app = context.applicationContext
        WidgetState.clearWidget(app, appWidgetIds)
        SonanceWidgets.invalidateWidgetPresence(null)
        super.onDeleted(context, appWidgetIds)
    }
}

// ===== 保留 5 列系列 Receivers =====
class SonanceWidgetBar : SonanceWidgetProvider(WidgetStyle.BAR)
class SonanceWidgetCard : SonanceWidgetProvider(WidgetStyle.CARD)
class SonanceWidgetWide : SonanceWidgetProvider(WidgetStyle.WIDE)
class SonanceWidgetMinimal : SonanceWidgetProvider(WidgetStyle.MINIMAL)
class SonanceWidgetLarge : SonanceWidgetProvider(WidgetStyle.LARGE)

// ===== 新增 4 列系列 Receivers =====
class SonanceWidgetBar4 : SonanceWidgetProvider(WidgetStyle.BAR_4)
class SonanceWidgetCard4 : SonanceWidgetProvider(WidgetStyle.CARD_4)
class SonanceWidgetWide4 : SonanceWidgetProvider(WidgetStyle.WIDE_4)
class SonanceWidgetMinimal4 : SonanceWidgetProvider(WidgetStyle.MINIMAL_4)
class SonanceWidgetLarge4 : SonanceWidgetProvider(WidgetStyle.LARGE_4)

/** 小组件的对外入口：应用侧只跟它打交道。 */
object SonanceWidgets {

    internal const val RC_OPEN = 0x54

    private val renderExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "sonance-widget-render").apply { isDaemon = true }
    }

    @Volatile
    private var cachedHasWidgets: Boolean? = null

    @Volatile
    private var lastFullRenderedSig: String? = null

    @Volatile
    var appInForeground: Boolean = false
        private set

    @Volatile
    private var pendingBackgroundSync: Boolean = false

    private val scheduleLock = Any()
    private var pendingFullRefreshTask: java.util.concurrent.ScheduledFuture<*>? = null

    fun onAppForegroundChanged(context: Context, inForeground: Boolean) {
        appInForeground = inForeground
        val app = context.applicationContext
        if (!inForeground && hasAnyWidgets(app)) {
            if (pendingBackgroundSync) {
                pendingBackgroundSync = false
                scheduleFullRefresh(app, delayMs = 0L)
            } else {
                renderExecutor.execute { runCatching { refreshLive(app) } }
            }
        }
    }

    private fun scheduleFullRefresh(context: Context, delayMs: Long) {
        val app = context.applicationContext
        synchronized(scheduleLock) {
            pendingFullRefreshTask?.cancel(false)
            pendingFullRefreshTask = if (delayMs <= 0L) {
                renderExecutor.submit { runCatching { refreshAll(app) } }
                null
            } else {
                renderExecutor.schedule({
                    runCatching { refreshAll(app) }
                }, delayMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
        }
    }

    fun invalidateWidgetPresence(known: Boolean? = null) {
        cachedHasWidgets = known
    }

    fun hasAnyWidgets(context: Context): Boolean {
        cachedHasWidgets?.let { return it }
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return false
        return WidgetStyle.entries.any { widgetIds(manager, app, it).isNotEmpty() }
            .also { cachedHasWidgets = it }
    }

    fun onPlaybackChanged(
        context: Context,
        mediaId: Long = -1L,
        title: String,
        artist: String,
        isPlaying: Boolean,
        albumId: Long,
        sourceUri: String?,
        coverKey: String?,
        refreshUi: Boolean = true
    ) {
        val app = context.applicationContext
        if (!hasAnyWidgets(app)) return
        val previous = WidgetState.read(app)
        val prefs = Prefs(app)
        val resolvedMediaId = if (mediaId != -1L) mediaId else previous.mediaId
        val isFav = resolvedMediaId != 0L && prefs.isAnyFavoriteId(resolvedMediaId)
        val mode = prefs.playMode.ifBlank { "REPEAT_ALL" }
        val snap = WidgetState.Snapshot(
            hasSong = title.isNotBlank() || resolvedMediaId != -1L || !sourceUri.isNullOrBlank(),
            mediaId = resolvedMediaId,
            title = title,
            artist = artist,
            isPlaying = isPlaying,
            albumId = albumId,
            sourceUri = sourceUri,
            coverKey = coverKey,
            isFavorite = isFav,
            playMode = mode,
            colorBg = previous.colorBg,
            colorText = previous.colorText,
            colorTextDim = previous.colorTextDim,
            colorAccent = previous.colorAccent,
            colorOnAccent = previous.colorOnAccent
        )
        val changed = WidgetState.write(app, snap)
        val sig = WidgetState.artworkSignature(snap)
        val trackChanged = snap.mediaId != previous.mediaId ||
            snap.title != previous.title ||
            snap.artist != previous.artist
        val artworkChanged = !snap.sameArtwork(previous) || lastFullRenderedSig != sig
        val needFullRefresh = changed || lastFullRenderedSig != sig
        if (needFullRefresh && hasAnyWidgets(app)) {
            if (appInForeground || !refreshUi) {
                pendingBackgroundSync = true
            } else {
                pendingBackgroundSync = false
                if (trackChanged) {
                    // 第一阶段（<15ms）：不等待封面 I/O 解码，先增量把新歌名/歌手/播放态立刻推到桌面
                    pushInstantTrackMeta(app, snap)
                }
                scheduleFullRefresh(app, delayMs = if (artworkChanged || trackChanged) 0L else 40L)
            }
        }
    }

    /** 切歌瞬间先用轻量级 partiallyUpdateAppWidget 把歌名、歌手与旧词清空立刻推上桌面，零 I/O 阻塞。 */
    private fun pushInstantTrackMeta(context: Context, snap: WidgetState.Snapshot) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val titleText = if (snap.hasSong) snap.title else context.getString(R.string.widget_idle_title)
        val artistText = when {
            !snap.hasSong -> context.getString(R.string.widget_idle_subtitle)
            snap.artist.isNotBlank() -> snap.artist
            else -> context.getString(R.string.app_name)
        }
        WidgetStyle.entries.forEach { style ->
            val ids = widgetIds(manager, context, style)
            if (ids.isEmpty()) return@forEach
            val views = RemoteViews(context.packageName, style.layoutId)
            views.setTextViewText(R.id.widget_title, titleText)
            views.setTextViewText(R.id.widget_artist, artistText)
            if (style.hasMiniCover) {
                views.setTextViewText(R.id.widget_lyric_song_title, titleText)
                views.setTextViewText(R.id.widget_lyric_song_artist, artistText)
            } else if (style.hasAccentBar) {
                views.setTextViewText(
                    R.id.widget_lyric_song_title,
                    if (snap.hasSong) "${snap.title} · 词" else artistText
                )
            }
            views.setTextViewText(R.id.widget_lyric_prev, "")
            views.setTextViewText(R.id.widget_lyric_cur, "♪")
            views.setTextViewText(R.id.widget_lyric_next, artistText)
            views.setTextViewText(R.id.widget_time_cur, "0:00")
            runCatching { manager.partiallyUpdateAppWidget(ids, views) }
        }
    }

    fun onCoverUpdated(context: Context, mediaId: Long, coverKey: String?) {
        val app = context.applicationContext
        if (!hasAnyWidgets(app)) return
        val snap = WidgetState.read(app)
        val matched = (mediaId != -1L && mediaId != 0L && snap.mediaId == mediaId) ||
            (!coverKey.isNullOrBlank() && snap.coverKey == coverKey)
        if (!matched) return
        WidgetCover.clear()
        lastFullRenderedSig = null
        if (appInForeground) {
            pendingBackgroundSync = true
        } else {
            pendingBackgroundSync = false
            scheduleFullRefresh(app, delayMs = 80L)
        }
    }

    fun onFavoriteOrModeChanged(context: Context) {
        val app = context.applicationContext
        val previous = WidgetState.read(app)
        val prefs = Prefs(app)
        val isFav = previous.mediaId != 0L && prefs.isAnyFavoriteId(previous.mediaId)
        val mode = prefs.playMode.ifBlank { "REPEAT_ALL" }
        WidgetState.write(app, previous.copy(isFavorite = isFav, playMode = mode))
        if (hasAnyWidgets(app)) {
            if (appInForeground) pendingBackgroundSync = true
            else scheduleFullRefresh(app, delayMs = 80L)
        }
    }

    fun onTick(
        context: Context,
        positionMs: Long,
        durationMs: Long,
        lyric: WidgetState.LyricTriplet
    ) {
        if (appInForeground) return
        val app = context.applicationContext
        if (!WidgetState.writeLive(app, positionMs, durationMs, lyric)) return
        if (hasAnyWidgets(app)) renderExecutor.execute { refreshLive(app) }
    }

    fun onSkinChanged(
        context: Context,
        bg: Int,
        text: Int,
        textDim: Int,
        accent: Int,
        onAccent: Int
    ) {
        val app = context.applicationContext
        WidgetState.writeSkin(app, bg, text, textDim, accent, onAccent)
        WidgetRenderer.clearDecorCache()
        if (hasAnyWidgets(app)) renderExecutor.execute { refreshAll(app) }
    }

    fun onAppearanceChanged(context: Context, appearance: WidgetAppearance) {
        val app = context.applicationContext
        WidgetState.writeAppearance(app, appearance)
        WidgetRenderer.clearDecorCache()
        if (hasAnyWidgets(app)) renderExecutor.execute { refreshAll(app) }
    }

    /** 完整重画所有已放置的小组件（同步版本，调用方负责不在主线程上跑） */
    fun refreshAll(context: Context) {
        pendingBackgroundSync = false
        val manager = AppWidgetManager.getInstance(context) ?: return
        val sig = WidgetState.artworkSignature(WidgetState.read(context))
        WidgetStyle.entries.forEach { style ->
            widgetIds(manager, context, style).forEach {
                WidgetRenderer.render(context, manager, it, style)
            }
        }
        lastFullRenderedSig = sig
    }

    /** 增量刷新进度条、时间数字和歌词行，确保浅色/深色外观下颜色始终一致。 */
    private fun refreshLive(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val live = WidgetState.readLive(context)
        val snap = WidgetState.read(context)
        if (pendingBackgroundSync || lastFullRenderedSig != WidgetState.artworkSignature(snap)) {
            refreshAll(context)
            return
        }
        val palette = WidgetRenderer.resolveCurrentPalette(context, snap, extractIfMissing = false)
        val curTime = formatTime(live.positionSec)
        val totalTime = if (live.durationSec > 0) formatTime(live.durationSec) else "--:--"
        val lyricCur = lyricText(context, live)

        var thinProgressBmp: Bitmap? = null
        var railProgressBmp: Bitmap? = null

        WidgetStyle.entries.forEach { style ->
            val ids = widgetIds(manager, context, style)
            if (ids.isEmpty()) return@forEach

            val views = RemoteViews(context.packageName, style.layoutId)
            views.setTextViewText(R.id.widget_time_cur, curTime)
            views.setTextViewText(R.id.widget_time_total, totalTime)
            views.setTextViewText(R.id.widget_lyric_prev, live.lyric.prev)
            views.setTextViewText(R.id.widget_lyric_cur, lyricCur)
            views.setTextViewText(
                R.id.widget_lyric_next,
                barLyricNextText(context, snap, live)
            )

            when (style.progressMode) {
                WidgetProgressMode.THIN_BOTTOM -> {
                    val bmp = thinProgressBmp ?: WidgetRenderer.renderProgress(
                        live.positionSec, live.durationSec, palette, thin = true
                    ).also { thinProgressBmp = it }
                    views.setImageViewBitmap(R.id.widget_progress, bmp)
                }
                WidgetProgressMode.RAIL_WITH_DOT -> {
                    val bmp = railProgressBmp ?: WidgetRenderer.renderProgress(
                        live.positionSec, live.durationSec, palette, thin = false
                    ).also { railProgressBmp = it }
                    views.setImageViewBitmap(R.id.widget_progress, bmp)
                }
                WidgetProgressMode.NONE -> Unit
            }

            val ok = runCatching { manager.partiallyUpdateAppWidget(ids, views) }.isSuccess
            if (!ok) {
                ids.forEach { WidgetRenderer.render(context, manager, it, style) }
            }
        }
    }

    private fun widgetIds(
        manager: AppWidgetManager,
        context: Context,
        style: WidgetStyle
    ): IntArray = runCatching {
        manager.getAppWidgetIds(ComponentName(context, style.providerClass))
    }.getOrDefault(IntArray(0))
}

private fun lyricText(context: Context, live: WidgetState.Live): String = when {
    !live.lyric.hasLyrics -> context.getString(R.string.widget_no_lyrics)
    live.lyric.cur.isBlank() -> "♪"
    else -> live.lyric.cur
}

private fun barLyricNextText(
    context: Context,
    snap: WidgetState.Snapshot,
    live: WidgetState.Live
): String = when {
    live.lyric.next.isNotBlank() -> live.lyric.next
    snap.hasSong && snap.artist.isNotBlank() -> snap.artist
    snap.hasSong -> snap.title
    else -> context.getString(R.string.app_name)
}

/** 锁 Locale.US，保证进度时钟数字不随系统区域变形。 */
private fun formatTime(totalSec: Int): String {
    val s = totalSec.coerceAtLeast(0)
    return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60)
}

/**
 * STYLE A `RemoteViews` 统一渲染器（全部 10 套尺寸共用）。
 */
internal object WidgetRenderer {

    private val decorCache = LruCache<String, Bitmap>(12)

    fun clearDecorCache() = decorCache.evictAll()

    internal data class ResolvedAppearance(
        val isLight: Boolean,
        val isLiquidGlass: Boolean,
        val isCoverTint: Boolean
    )

    fun resolveAppearanceStyle(context: Context): ResolvedAppearance {
        return when (WidgetState.readAppearance(context)) {
            WidgetAppearance.DARK -> ResolvedAppearance(isLight = false, isLiquidGlass = false, isCoverTint = false)
            WidgetAppearance.LIGHT -> ResolvedAppearance(isLight = true, isLiquidGlass = false, isCoverTint = false)
            WidgetAppearance.COVER_TINT -> ResolvedAppearance(isLight = false, isLiquidGlass = false, isCoverTint = true)
            WidgetAppearance.LIQUID_GLASS -> ResolvedAppearance(isLight = false, isLiquidGlass = true, isCoverTint = false)
            WidgetAppearance.FOLLOW_SKIN -> {
                val skinId = Prefs(context).skinId
                val isLight = runCatching { Skins.byId(skinId).isLight }.getOrDefault(false)
                ResolvedAppearance(isLight = isLight, isLiquidGlass = false, isCoverTint = false)
            }
        }
    }

    fun resolveIsLight(context: Context): Boolean = resolveAppearanceStyle(context).isLight

    fun resolveCurrentPalette(
        context: Context,
        snap: WidgetState.Snapshot,
        extractIfMissing: Boolean
    ): WidgetAuraPalette {
        val styleMode = resolveAppearanceStyle(context)
        val sig = WidgetState.artworkSignature(snap)
        val (hit, savedRgb) = WidgetState.readExtractedRgb(context, sig)
        val rawRgb = when {
            !snap.hasSong -> null
            hit -> savedRgb
            extractIfMissing -> WidgetCover.extractRawRgb(context, snap)
            else -> null
        }
        return WidgetAuraPalette.fromRgb(
            rawRgb = rawRgb,
            isLight = styleMode.isLight,
            isLiquidGlass = styleMode.isLiquidGlass,
            isCoverTint = styleMode.isCoverTint
        )
    }

    fun render(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        style: WidgetStyle,
        optionsOverride: Bundle? = null
    ) {
        val snap = WidgetState.read(context)
        val live = WidgetState.readLive(context)
        val prefs = Prefs(context)
        val styleMode = resolveAppearanceStyle(context)
        val isLight = styleMode.isLight
        val isLiquidGlass = styleMode.isLiquidGlass
        val isCoverTint = styleMode.isCoverTint
        val lyricOn = style.supportsLyricToggle && WidgetState.isLyricOn(context, widgetId)
        val views = RemoteViews(context.packageName, style.layoutId)

        val (widthDp, heightDp) = resolveWidgetSizeDp(context, manager, widgetId, style, optionsOverride)
        val density = context.resources.displayMetrics.density
        val coverDp = if (style.showCover) {
            WidgetSizing.computeCoverDp(style.coverClass, style.baseCoverDp, style.isFourCol, widthDp, heightDp)
        } else 0f
        val coverTargetPx = if (style.showCover) {
            WidgetSizing.computeCoverPx(coverDp, style.coverPx, density)
        } else 0
        val miniDp = if (style.hasMiniCover) {
            WidgetSizing.computeMiniCoverDp(style.coverClass, style.baseMiniDp, coverDp)
        } else 0f
        val miniTargetPx = if (style.hasMiniCover) {
            WidgetSizing.computeCoverPx(miniDp, style.miniCoverPx, density).coerceAtMost(144)
        } else 0

        // ---- 1. 封面解码（仅读一次） + 配色提取 ----
        val coverStroke = when {
            isLiquidGlass -> 0x58FFFFFF
            isCoverTint -> 0x32FFFFFF
            isLight -> 0x1A151822
            else -> 0x26FFFFFF
        }
        val coverBundle = if (style.showCover) {
            WidgetCover.loadRoundedCover(context, snap, coverTargetPx, style.coverRadiusRatio, coverStroke)
        } else null
        val rawRgb = when {
            !snap.hasSong -> null
            coverBundle != null -> coverBundle.rawRgb
            else -> WidgetCover.extractRawRgb(context, snap)
        }
        val palette = WidgetAuraPalette.fromRgb(
            rawRgb = rawRgb,
            isLight = isLight,
            isLiquidGlass = isLiquidGlass,
            isCoverTint = isCoverTint
        )

        views.setInt(
            R.id.widget_root,
            "setBackgroundResource",
            when {
                isLiquidGlass -> R.drawable.widget_clip_bg_glass
                isLight -> R.drawable.widget_clip_bg_light
                else -> R.drawable.widget_clip_bg_dark
            }
        )
        views.setImageViewBitmap(R.id.widget_bg_img, renderAuraBackground(palette, widthDp, heightDp))

        if (style.showCover) {
            val coverBmp = coverBundle?.bitmap ?: renderCoverPlaceholder(
                context, palette, coverTargetPx.coerceIn(96, WidgetSizing.MAX_COVER_PX), style.coverRadiusRatio
            )
            views.setImageViewBitmap(R.id.widget_cover, coverBmp)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutWidth(R.id.widget_cover, coverDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_cover, coverDp, TypedValue.COMPLEX_UNIT_DIP)
            }
            views.setViewVisibility(R.id.widget_cover, View.VISIBLE)
        }

        if (style.hasMiniCover) {
            val miniBundle = WidgetCover.loadRoundedCover(
                context, snap, miniTargetPx, 0.22f, coverStroke
            )
            val miniBmp = miniBundle.bitmap ?: renderCoverPlaceholder(
                context, palette, miniTargetPx.coerceIn(72, 160), 0.22f
            )
            views.setImageViewBitmap(R.id.widget_cover_mini, miniBmp)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && miniDp > 0f) {
                views.setViewLayoutWidth(R.id.widget_cover_mini, miniDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_cover_mini, miniDp, TypedValue.COMPLEX_UNIT_DIP)
            }
        }

        if (style.hasAccentBar) {
            views.setImageViewBitmap(R.id.widget_minimal_accent, renderMinimalAccentBar(palette.accentBar))
        }

        // ---- 2. 歌曲文本与明暗对比色 ----
        val titleText = if (snap.hasSong) snap.title else context.getString(R.string.widget_idle_title)
        val artistText = when {
            !snap.hasSong -> context.getString(R.string.widget_idle_subtitle)
            snap.artist.isNotBlank() -> snap.artist
            else -> context.getString(R.string.app_name)
        }

        views.setTextViewText(R.id.widget_title, titleText)
        views.setTextViewText(R.id.widget_artist, artistText)
        views.setTextColor(R.id.widget_title, palette.textPrimary)
        views.setTextColor(R.id.widget_artist, palette.textSecondary)

        if (style.hasMiniCover) {
            views.setTextViewText(R.id.widget_lyric_song_title, titleText)
            views.setTextViewText(R.id.widget_lyric_song_artist, artistText)
            views.setTextColor(R.id.widget_lyric_song_title, palette.textPrimary)
            views.setTextColor(R.id.widget_lyric_song_artist, palette.textSecondary)
        } else if (style.hasAccentBar) {
            val subLyric = if (snap.hasSong) "${snap.title} · 词" else artistText
            views.setTextViewText(R.id.widget_lyric_song_title, subLyric)
            views.setTextColor(R.id.widget_lyric_song_title, palette.textSecondary)
        }

        if (style.showBrand) {
            views.setTextViewText(R.id.widget_brand, context.getString(R.string.widget_brand))
            views.setTextColor(R.id.widget_brand, palette.textSecondary)
            views.setImageViewBitmap(R.id.widget_brand_dot, renderBrandDot(context, palette))
            views.setInt(
                R.id.widget_brand_pill_wrap,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_pill_light else R.drawable.widget_pill_dark
            )
            views.setInt(
                R.id.widget_lyric_header_wrap,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_card_inner_light else R.drawable.widget_card_inner_dark
            )
        }

        if (style.hasHqBadge) {
            views.setTextColor(R.id.widget_hq_badge, palette.textDim)
        }

        // ---- 3. 歌词切换（由 XML 各自决定 1 / 2 / 3 行显隐） ----
        views.setViewVisibility(R.id.widget_info_group, if (lyricOn) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_lyric_group, if (lyricOn) View.VISIBLE else View.GONE)

        views.setTextViewText(R.id.widget_lyric_prev, live.lyric.prev)
        views.setTextViewText(R.id.widget_lyric_cur, lyricText(context, live))
        views.setTextViewText(R.id.widget_lyric_next, barLyricNextText(context, snap, live))
        views.setTextColor(R.id.widget_lyric_prev, palette.textDim)
        views.setTextColor(R.id.widget_lyric_cur, palette.textPrimary)
        views.setTextColor(
            R.id.widget_lyric_next,
            if (style.triLineLyrics) palette.textDim else palette.textSecondary
        )

        // ---- 4. 进度条（底缘 2.5dp 贴边 / 带点横条） ----
        when (style.progressMode) {
            WidgetProgressMode.THIN_BOTTOM -> {
                views.setViewVisibility(R.id.widget_progress_row, View.VISIBLE)
                views.setImageViewBitmap(
                    R.id.widget_progress,
                    renderProgress(live.positionSec, live.durationSec, palette, thin = true)
                )
            }
            WidgetProgressMode.RAIL_WITH_DOT -> {
                views.setViewVisibility(R.id.widget_progress_row, View.VISIBLE)
                views.setImageViewBitmap(
                    R.id.widget_progress,
                    renderProgress(live.positionSec, live.durationSec, palette, thin = false)
                )
                views.setTextViewText(R.id.widget_time_cur, formatTime(live.positionSec))
                views.setTextViewText(
                    R.id.widget_time_total,
                    if (live.durationSec > 0) formatTime(live.durationSec) else "--:--"
                )
                views.setTextColor(R.id.widget_time_cur, palette.textSecondary)
                views.setTextColor(R.id.widget_time_total, palette.textSecondary)
            }
            WidgetProgressMode.NONE -> {
                views.setViewVisibility(R.id.widget_progress_row, View.GONE)
            }
        }

        // ---- 5. STYLE A 高对比实心播放键 + 克制磨砂功能图标 ----
        views.setImageViewBitmap(
            R.id.widget_play,
            renderPlayButton(
                context = context,
                isPlaying = snap.isPlaying,
                widthDp = style.playBtnWdp,
                heightDp = style.playBtnHdp,
                palette = palette,
                isPill = style.isPillPlayButton
            )
        )
        views.setImageViewBitmap(
            R.id.widget_prev,
            renderIcon(context, R.drawable.widget_ic_prev, 96, palette.textPrimary, 0.88f, pillBg = 0)
        )
        views.setImageViewBitmap(
            R.id.widget_next,
            renderIcon(context, R.drawable.widget_ic_next, 96, palette.textPrimary, 0.88f, pillBg = 0)
        )

        val isFav = snap.mediaId != 0L && (snap.isFavorite || prefs.isAnyFavoriteId(snap.mediaId))
        val favIcon = if (isFav) R.drawable.widget_ic_heart_filled else R.drawable.widget_ic_heart_outline
        val cornerBg = if (style.isCornerPillControls) palette.pillBg else 0
        views.setImageViewBitmap(
            R.id.widget_fav,
            renderHeartIcon(context, favIcon, 96, isFav, palette.textPrimary, cornerBg)
        )

        val modeName = prefs.playMode.ifBlank { snap.playMode }
        val modeIcon = when (modeName) {
            "SHUFFLE" -> R.drawable.widget_ic_mode_shuffle
            "REPEAT_ONE" -> R.drawable.widget_ic_mode_repeat_one
            "SEQUENTIAL" -> R.drawable.widget_ic_mode_sequential
            else -> R.drawable.widget_ic_mode_repeat_all
        }
        views.setImageViewBitmap(
            R.id.widget_mode,
            renderIcon(context, modeIcon, 96, palette.textPrimary, 0.86f, pillBg = 0)
        )

        val lyricBg = if (lyricOn || style.isCornerPillControls) palette.pillBg else 0
        views.setImageViewBitmap(
            R.id.widget_lyric_toggle,
            renderIcon(
                context,
                R.drawable.widget_ic_lyric,
                96,
                palette.textPrimary,
                if (lyricOn) 1f else 0.86f,
                pillBg = lyricBg
            )
        )
        views.setContentDescription(
            R.id.widget_lyric_toggle,
            context.getString(if (lyricOn) R.string.widget_lyric_on_desc else R.string.widget_lyric_off_desc)
        )

        // ---- 6. 点击事件（卡片打开 App，控制键直达服务） ----
        views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))
        views.setOnClickPendingIntent(
            R.id.widget_play, WidgetCommandReceiver.pendingIntent(context, PlaybackCommands.PLAY_PAUSE, widgetId)
        )
        views.setOnClickPendingIntent(
            R.id.widget_prev, WidgetCommandReceiver.pendingIntent(context, PlaybackCommands.PREVIOUS, widgetId)
        )
        views.setOnClickPendingIntent(
            R.id.widget_next, WidgetCommandReceiver.pendingIntent(context, PlaybackCommands.NEXT, widgetId)
        )
        views.setOnClickPendingIntent(
            R.id.widget_fav, WidgetCommandReceiver.pendingIntent(context, PlaybackCommands.TOGGLE_FAVORITE, widgetId)
        )
        views.setOnClickPendingIntent(
            R.id.widget_mode, WidgetCommandReceiver.pendingIntent(context, PlaybackCommands.CYCLE_PLAY_MODE, widgetId)
        )
        views.setOnClickPendingIntent(
            R.id.widget_lyric_toggle, WidgetCommandReceiver.pendingIntent(context, PlaybackCommands.TOGGLE_LYRICS, widgetId)
        )

        manager.updateAppWidget(widgetId, views)
    }

    private fun resolveWidgetSizeDp(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        style: WidgetStyle,
        optionsOverride: Bundle?
    ): Pair<Int, Int> {
        val opts = optionsOverride ?: runCatching { manager.getAppWidgetOptions(widgetId) }.getOrNull()
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && opts != null) {
            @Suppress("DEPRECATION")
            val sizes: ArrayList<SizeF>? = opts.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            if (!sizes.isNullOrEmpty()) {
                WidgetSizing.pickSizeFromPairs(
                    isLandscape = isLandscape,
                    candidates = sizes.map { it.width to it.height }
                )?.let { return it }
            }
        }

        val minW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val maxW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
        val minH = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
        val maxH = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
        return WidgetSizing.pickOrientationSize(
            isLandscape = isLandscape,
            minW = minW,
            maxW = maxW,
            minH = minH,
            maxH = maxH,
            defaultW = style.defaultWidthDp,
            defaultH = style.defaultHeightDp
        )
    }

    /**
     * STYLE A 卡片底图渲染器：
     * - 常规深色 / 浅色：克制莫兰迪底色 + 收敛辉光 + 顶沿柔光；
     * - 压暗封面取色（COVER_TINT）：沉稳压暗专辑主色渐变 + 双侧漫射氛围光 + 柔润染色描边；
     * - 苹果风液态玻璃（LIQUID_GLASS）：高通透晶莹水光玻璃本体（零粗颗粒磨砂噪点）+
     *   顶部凸面镜弧形高光 + 底部折光回弹 + 双层光学折射棱边（外层锐利高光棱 + 内层极细冷暖色散边）。
     */
    private fun renderAuraBackground(palette: WidgetAuraPalette, widthDp: Int, heightDp: Int): Bitmap {
        val maxSide = maxOf(widthDp, heightDp).coerceAtLeast(1)
        val scale = minOf(2.0f, WidgetSizing.MAX_BG_W_PX.toFloat() / maxSide.toFloat())
        val wPx = (widthDp * scale).toInt().coerceIn(144, WidgetSizing.MAX_BG_W_PX)
        val hPx = (heightDp * scale).toInt().coerceIn(80, WidgetSizing.MAX_BG_H_PX)
        val key = "bg_v3|${palette.isLiquidGlass}|${palette.isCoverTint}|${palette.isLight}|${palette.bgTopLeft}|${palette.bgBottomRight}|$wPx|$hPx"
        decorCache.get(key)?.let { return it }

        val out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val fullW = wPx.toFloat()
        val fullH = hPx.toFloat()
        val cornerPx = (22f * scale).coerceAtMost(minOf(fullW, fullH) * 0.48f)

        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, fullW, fullH,
                intArrayOf(palette.bgTopLeft, palette.bgMid, palette.bgBottomRight),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, fullW, fullH, basePaint)

        val glow1Radius = when {
            palette.isLiquidGlass -> maxOf(fullW, fullH) * 0.92f
            palette.isCoverTint -> maxOf(fullW, fullH) * 0.86f
            else -> maxOf(fullW, fullH) * 0.72f
        }
        val glow1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                fullW * 0.16f, fullH * 0.22f, glow1Radius,
                palette.glowTopLeft, 0x00000000, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, fullW, fullH, glow1)

        if (Color.alpha(palette.glowBottomRight) > 0) {
            val glow2Radius = when {
                palette.isLiquidGlass -> maxOf(fullW, fullH) * 0.85f
                palette.isCoverTint -> maxOf(fullW, fullH) * 0.78f
                else -> maxOf(fullW, fullH) * 0.64f
            }
            val glow2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    fullW * 0.86f, fullH * 0.82f, glow2Radius,
                    palette.glowBottomRight, 0x00000000, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, fullW, fullH, glow2)
        }

        if (palette.isLiquidGlass) {
            // 1) 凸面水滴顶部透镜反射高光（苹果液态玻璃的核心立体水光感，非扁平磨砂）
            canvas.save()
            canvas.scale(1.65f, 0.68f, fullW * 0.34f, 0f)
            val lensHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    fullW * 0.34f, 0f, maxOf(fullW * 0.44f, fullH * 0.78f),
                    intArrayOf(0x62FFFFFF, 0x24FFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 0.46f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(-fullW, -fullH, fullW * 2f, fullH * 2f, lensHighlight)
            canvas.restore()

            // 2) 斜向流动水光焦散带（清澈玻璃面掠光）
            val liquidSweep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, fullW * 0.92f, fullH,
                    intArrayOf(0x28FFFFFF, 0x06FFFFFF, 0x00FFFFFF, 0x16FFFFFF, 0x26FFFFFF),
                    floatArrayOf(0f, 0.24f, 0.56f, 0.82f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, fullW, fullH, liquidSweep)

            // 3) 底部内沿折光回弹（光线穿过曲面玻璃后在底缘聚光）
            val bottomBounce = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, fullH * 0.76f, 0f, fullH,
                    intArrayOf(0x00FFFFFF, 0x14FFFFFF, 0x36FFFFFF),
                    floatArrayOf(0f, 0.60f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, fullH * 0.76f, fullW, fullH, bottomBounce)

            // 4) 内层极细冷暖色散折射边（模拟厚玻璃边缘的光学厚度与轻微色散）
            val innerInset = maxOf(2.4f, 1.35f * scale)
            val innerRect = RectF(innerInset, innerInset, fullW - innerInset, fullH - innerInset)
            val innerRadius = (cornerPx - innerInset * 0.7f).coerceAtLeast(4f)
            val dispersionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1.6f, 1.15f * scale)
                shader = LinearGradient(
                    0f, 0f, fullW, fullH,
                    intArrayOf(0x4AD4EEFF, 0x10FFFFFF, 0x0C000000, 0x14FFFFFF, 0x38FFE8D2),
                    floatArrayOf(0f, 0.28f, 0.52f, 0.76f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(innerRect, innerRadius, innerRadius, dispersionPaint)

            // 5) 外层锐利高光玻璃棱边（左上主高光 + 右下反光 + 侧肩通透衰减）
            val rimW = maxOf(1.6f, 1.05f * scale)
            val rimInset = rimW * 0.55f
            val rimRect = RectF(rimInset, rimInset, fullW - rimInset, fullH - rimInset)
            val rimRadius = (cornerPx - rimInset * 0.5f).coerceAtLeast(4f)
            val specularRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = rimW
                shader = LinearGradient(
                    0f, 0f, fullW, fullH,
                    intArrayOf(
                        0xEBFFFFFF.toInt(),
                        0x88FFFFFF.toInt(),
                        0x20FFFFFF,
                        0x18FFFFFF,
                        0x6EFFFFFF,
                        0xC4FFFFFF.toInt()
                    ),
                    floatArrayOf(0f, 0.17f, 0.44f, 0.62f, 0.84f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(rimRect, rimRadius, rimRadius, specularRim)
        } else if (palette.isCoverTint) {
            // 压暗封面取色：右下柔和暗角保对比 + 顶部柔和镜面柔光 + 细腻染色边线
            val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, fullH * 0.35f, fullW, fullH,
                    intArrayOf(0x00000000, 0x1A000000, 0x38000000),
                    floatArrayOf(0f, 0.62f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, fullW, fullH, vignette)

            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, fullH * 0.24f,
                    palette.topSheen, 0x00000000, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, fullW, fullH * 0.24f, sheenPaint)

            val rimW = maxOf(1.2f, 0.8f * scale)
            val rimInset = rimW * 0.55f
            val rimRect = RectF(rimInset, rimInset, fullW - rimInset, fullH - rimInset)
            val rimRadius = (cornerPx - rimInset * 0.5f).coerceAtLeast(4f)
            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = rimW
                color = palette.borderColor
            }
            canvas.drawRoundRect(rimRect, rimRadius, rimRadius, rimPaint)
        } else {
            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, fullH * 0.18f,
                    palette.topSheen and 0x44FFFFFF, 0x00000000, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, fullW, fullH * 0.20f, sheenPaint)
        }

        decorCache.put(key, out)
        return out
    }

    /** 高对比实心播放/暂停按钮（方形卡片用胶囊形，其余用正圆形；液态玻璃下叠加晶莹镜面外棱）。 */
    private fun renderPlayButton(
        context: Context,
        isPlaying: Boolean,
        widthDp: Int,
        heightDp: Int,
        palette: WidgetAuraPalette,
        isPill: Boolean
    ): Bitmap {
        val scale = 2.6f
        val wPx = (widthDp * scale).toInt().coerceIn(72, 168)
        val hPx = (heightDp * scale).toInt().coerceIn(64, 132)
        val key = "play_v2|$isPlaying|$isPill|${palette.isLiquidGlass}|$wPx|$hPx|${palette.playBtnBg}|${palette.playBtnFg}"
        decorCache.get(key)?.let { return it }

        val out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val pad = maxOf(2f, minOf(wPx, hPx) * 0.06f)
        val rect = RectF(pad, pad * 0.7f, wPx - pad, hPx - pad * 1.3f)
        val radius = minOf(rect.width(), rect.height()) * 0.5f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (palette.isLiquidGlass) {
                shader = LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    intArrayOf(0xF5FFFFFF.toInt(), palette.playBtnBg, 0xCCE8F1FF.toInt()),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                color = palette.playBtnBg
            }
        }
        if (isPill) {
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
        } else {
            canvas.drawCircle(rect.centerX(), rect.centerY(), radius, bgPaint)
        }
        if (palette.isLiquidGlass) {
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                shader = LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    intArrayOf(0xFFFFFFFF.toInt(), 0x44FFFFFF, 0xCCFFFFFF.toInt()),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            if (isPill) {
                canvas.drawRoundRect(rect, radius, radius, strokePaint)
            } else {
                canvas.drawCircle(rect.centerX(), rect.centerY(), radius - 1f, strokePaint)
            }
        }

        val iconRes = if (isPlaying) R.drawable.widget_ic_pause else R.drawable.widget_ic_play
        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()
        if (drawable != null) {
            drawable.setTint(palette.playBtnFg)
            val iconSize = (minOf(rect.width(), rect.height()) * 0.46f).toInt()
            val nudgeX = if (isPlaying) 0 else (iconSize * 0.06f).toInt()
            val left = (rect.centerX() - iconSize / 2f).toInt() + nudgeX
            val top = (rect.centerY() - iconSize / 2f).toInt()
            drawable.setBounds(left, top, left + iconSize, top + iconSize)
            drawable.draw(canvas)
        }

        decorCache.put(key, out)
        return out
    }

    /** 极简条（2×1 / 3×1）左侧竖向氛围细光柱。 */
    private fun renderMinimalAccentBar(color: Int): Bitmap {
        val key = "mbar|$color"
        decorCache.get(key)?.let { return it }
        val out = Bitmap.createBitmap(12, 84, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        canvas.drawRoundRect(RectF(1f, 2f, 11f, 82f), 5f, 5f, paint)
        decorCache.put(key, out)
        return out
    }

    /** 大幅卡片（4×4 / 5×4）左上角品牌音符方徽标。 */
    private fun renderBrandDot(context: Context, palette: WidgetAuraPalette): Bitmap {
        val key = "bdot|${palette.playBtnBg}|${palette.playBtnFg}"
        decorCache.get(key)?.let { return it }
        val size = 42
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.playBtnBg }
        canvas.drawRoundRect(RectF(1f, 1f, size - 1f, size - 1f), 12f, 12f, bg)
        val note = ContextCompat.getDrawable(context, R.drawable.widget_ic_note)?.mutate()
        if (note != null) {
            note.setTint(palette.playBtnFg)
            val inset = 10
            note.setBounds(inset, inset, size - inset, size - inset)
            note.draw(canvas)
        }
        decorCache.put(key, out)
        return out
    }

    /** 复用单线程进度条位图与画笔，消除小组件每秒分配位图触发的 LOS GC。 */
    private var reusableThinBitmap: Bitmap? = null
    private var reusableThinCanvas: Canvas? = null
    private var reusableRailBitmap: Bitmap? = null
    private var reusableRailCanvas: Canvas? = null
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val progressRect = RectF()

    /** 细进度条：横条底缘（thin=true）或宽卡/大卡带指示圆点的轨道（thin=false）。 */
    internal fun renderProgress(
        positionSec: Int,
        durationSec: Int,
        palette: WidgetAuraPalette,
        thin: Boolean
    ): Bitmap {
        val ratio = if (durationSec > 0) {
            (positionSec.toFloat() / durationSec.toFloat()).coerceIn(0f, 1f)
        } else 0f

        if (thin) {
            val w = 320
            val h = 8
            val out = reusableThinBitmap?.takeIf { !it.isRecycled && it.width == w && it.height == h }
                ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                    reusableThinBitmap = it
                    reusableThinCanvas = Canvas(it)
                }
            val canvas = reusableThinCanvas ?: Canvas(out).also { reusableThinCanvas = it }
            out.eraseColor(0)
            progressRect.set(2f, 2f, w - 2f, h - 2f)
            progressPaint.style = Paint.Style.FILL
            progressPaint.color = palette.trackBg
            canvas.drawRoundRect(progressRect, 3f, 3f, progressPaint)
            if (ratio > 0f) {
                val fillW = maxOf(4f, (w - 4f) * ratio)
                progressRect.set(2f, 2f, 2f + fillW, h - 2f)
                progressPaint.color = palette.trackFill
                canvas.drawRoundRect(progressRect, 3f, 3f, progressPaint)
            }
            return out
        }

        val w = 360
        val h = 22
        val out = reusableRailBitmap?.takeIf { !it.isRecycled && it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                reusableRailBitmap = it
                reusableRailCanvas = Canvas(it)
            }
        val canvas = reusableRailCanvas ?: Canvas(out).also { reusableRailCanvas = it }
        out.eraseColor(0)
        val cy = h / 2f
        val pad = 7f
        progressPaint.style = Paint.Style.STROKE
        progressPaint.strokeCap = Paint.Cap.ROUND
        progressPaint.strokeWidth = 5f
        progressPaint.color = palette.trackBg
        canvas.drawLine(pad, cy, w - pad, cy, progressPaint)

        val endX = pad + (w - pad * 2f) * ratio
        if (ratio > 0f) {
            progressPaint.strokeWidth = 5.4f
            progressPaint.color = palette.trackFill
            canvas.drawLine(pad, cy, endX, cy, progressPaint)
        }
        progressPaint.style = Paint.Style.FILL
        progressPaint.color = palette.trackFill
        canvas.drawCircle(endX, cy, 5.2f, progressPaint)
        return out
    }

    private fun renderIcon(
        context: Context,
        @DrawableRes iconRes: Int,
        sizePx: Int,
        tintColor: Int,
        alphaFraction: Float,
        pillBg: Int
    ): Bitmap {
        val alpha = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        val finalTint = (tintColor and 0x00FFFFFF) or (alpha shl 24)
        val key = "ic|$iconRes|$sizePx|$finalTint|$pillBg"
        decorCache.get(key)?.let { return it }

        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (Color.alpha(pillBg) > 0) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pillBg }
            canvas.drawOval(RectF(2f, 2f, sizePx - 2f, sizePx - 2f), bg)
        }
        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()
        if (drawable != null) {
            drawable.setTint(finalTint)
            val inset = if (Color.alpha(pillBg) > 0) (sizePx * 0.25f).toInt() else (sizePx * 0.16f).toInt()
            drawable.setBounds(inset, inset, sizePx - inset, sizePx - inset)
            drawable.draw(canvas)
        }
        decorCache.put(key, out)
        return out
    }

    private fun renderHeartIcon(
        context: Context,
        @DrawableRes iconRes: Int,
        sizePx: Int,
        isFavorite: Boolean,
        normalTint: Int,
        pillBg: Int
    ): Bitmap {
        val tint = if (isFavorite) 0xFFFF4D6D.toInt() else {
            val baseA = Color.alpha(normalTint)
            (normalTint and 0x00FFFFFF) or ((baseA * 0.88f).toInt() shl 24)
        }
        val key = "heart|$iconRes|$sizePx|$isFavorite|$tint|$pillBg"
        decorCache.get(key)?.let { return it }

        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (Color.alpha(pillBg) > 0) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pillBg }
            canvas.drawOval(RectF(2f, 2f, sizePx - 2f, sizePx - 2f), bg)
        }
        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()
        if (drawable != null) {
            drawable.setTint(tint)
            val inset = if (Color.alpha(pillBg) > 0) (sizePx * 0.25f).toInt() else (sizePx * 0.16f).toInt()
            drawable.setBounds(inset, inset, sizePx - inset, sizePx - inset)
            drawable.draw(canvas)
        }
        decorCache.put(key, out)
        return out
    }

    /** 无封面 / 空闲态圆角方图占位图，与有封面时造型一致。 */
    private fun renderCoverPlaceholder(
        context: Context,
        palette: WidgetAuraPalette,
        sizePx: Int,
        cornerRadiusRatio: Float
    ): Bitmap {
        val side = sizePx.coerceIn(72, 320)
        val key = "ph_a|${palette.isLight}|${palette.placeholderBgTop}|$side|$cornerRadiusRatio"
        decorCache.get(key)?.let { return it }

        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val padSide = maxOf(2f, side * 0.032f)
        val padTop = maxOf(1.5f, side * 0.020f)
        val padBottom = maxOf(3f, side * 0.044f)
        val box = RectF(padSide, padTop, side - padSide, side - padBottom)
        val innerSide = minOf(box.width(), box.height())
        val sq = RectF(
            box.centerX() - innerSide * 0.5f,
            box.centerY() - innerSide * 0.5f,
            box.centerX() + innerSide * 0.5f,
            box.centerY() + innerSide * 0.5f
        )
        val radius = (innerSide * cornerRadiusRatio).coerceIn(4f, innerSide * 0.42f)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                sq.left, sq.top, sq.right, sq.bottom,
                palette.placeholderBgTop, palette.placeholderBgBottom, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(sq, radius, radius, fill)

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.2f, side * 0.010f)
            color = palette.placeholderStroke
        }
        canvas.drawRoundRect(sq, radius, radius, stroke)

        val note = ContextCompat.getDrawable(context, R.drawable.widget_ic_note)?.mutate()
        if (note != null) {
            note.setTint(palette.placeholderIconTint)
            val iconSide = (innerSide * 0.36f).toInt()
            val left = (sq.centerX() - iconSide * 0.5f).toInt()
            val top = (sq.centerY() - iconSide * 0.5f).toInt()
            note.setBounds(left, top, left + iconSide, top + iconSide)
            note.draw(canvas)
        }

        decorCache.put(key, out)
        return out
    }

    private fun flags(): Int =
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(context, SonanceWidgets.RC_OPEN, intent, flags())
    }
}
