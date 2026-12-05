package com.sonance.player.desktoplyrics

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.sonance.player.R
import com.sonance.player.data.Prefs
import com.sonance.player.playback.PlaybackCommands
import com.sonance.player.playback.PlaybackService
import com.sonance.player.data.LyricLine
import kotlin.math.hypot

/**
 * 桌面悬浮歌词管理器。
 */
object DesktopLyricsManager {

    const val COLOR_AUTO = 0
    const val COLOR_FOLLOW_COVER = -1
    // Opaque white shares the legacy follow-cover value. Give its swatch a distinct stored value.
    private const val COLOR_PURE_WHITE = 0xFEFFFFFF.toInt()

    const val ALIGN_CENTER = 0
    const val ALIGN_LEFT = 1
    const val ALIGN_RIGHT = 2

    val ALIGN_OPTIONS: List<Pair<Int, String>> = listOf(
        ALIGN_CENTER to "居中",
        ALIGN_LEFT to "居左",
        ALIGN_RIGHT to "居右"
    )

    val TEXT_COLOR_OPTIONS: List<Pair<Int, String>> = listOf(
        COLOR_AUTO to "自动",
        COLOR_FOLLOW_COVER to "跟随封面",
        COLOR_PURE_WHITE to "纯白",
        0xFFFFD98A.toInt() to "暖黄",
        0xFF9BE8C1.toInt() to "薄荷",
        0xFF9CD3FF.toInt() to "天蓝",
        0xFFFFAFA4.toInt() to "珊瑚",
        0xFFC7AEFF.toInt() to "紫罗兰"
    )

    @Volatile
    var onTextColorChanged: ((Int) -> Unit)? = null

    @Volatile
    private var coverAccentArgb: Int = 0

    /** 悬浮窗字号加减按钮的步长：设置页滑杆仍可细调 12–120sp */
    private const val FONT_SIZE_STEP_SP = 4

    /** 写入字号偏好并立即刷新悬浮窗（设置页滑杆 / 悬浮窗按钮共用） */
    fun applyFontSize(context: Context, sizeSp: Int) {
        val size = sizeSp.coerceIn(12, 120)
        Prefs(context).desktopLyricsFontSizeSp = size
        mainHandler.post {
            lyricStage?.setFontSize(size)
        }
    }

    /** 悬浮窗上加号/减号直接放大或缩小字号 */
    fun adjustFontSize(context: Context, deltaSp: Int) {
        if (deltaSp == 0) return
        val cur = Prefs(context.applicationContext).desktopLyricsFontSizeSp
        val next = (cur + deltaSp).coerceIn(12, 120)
        applyFontSize(context, next)
        Toast.makeText(context, "桌面歌词字号: ${next}sp", Toast.LENGTH_SHORT).show()
    }

    private const val CHANNEL_ID = "sonance_desktop_lyrics"
    private const val NOTIFICATION_ID = 20048

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var windowManager: WindowManager? = null

    @Volatile
    private var dismissBackdropView: View? = null

    @Volatile
    private var dismissBackdropParams: WindowManager.LayoutParams? = null

    @Volatile
    private var floatingView: View? = null

    @Volatile
    private var layoutParams: WindowManager.LayoutParams? = null

    private var rootView: LinearLayout? = null
    private var lyricsCard: View? = null
    private var lyricStage: DesktopLyricStage? = null
    private var controlsBar: DesktopLyricsControls? = null
    private var controlsDivider: View? = null
    private var controlsDivider2: View? = null
    private var snapAnimator: ValueAnimator? = null
    private var btnPlayPause: ImageButton? = null
    private var btnPrev: ImageButton? = null
    private var btnNext: ImageButton? = null
    private var btnBgStyle: ImageButton? = null
    private var btnTextColor: ImageButton? = null
    private var btnFontMinus: ImageButton? = null
    private var btnFontPlus: ImageButton? = null
    private var btnLock: ImageButton? = null
    private var btnClose: ImageButton? = null

    private var displayedPlaying: Boolean? = null

    private val autoHideRunnable = Runnable {
        hideControls()
    }

    /** 悬浮歌词是否正在展示 */
    fun isShowing(): Boolean = floatingView != null

    /** 检查是否有悬浮窗权限 */
    fun hasOverlayPermission(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    /** 是否已开启桌面歌词 */
    fun isEnabled(context: Context): Boolean {
        return Prefs(context).desktopLyricsEnabled
    }

    /** 是否处于锁定（手势穿透）状态 */
    fun isLocked(context: Context): Boolean {
        return Prefs(context).desktopLyricsLocked
    }

    /** 设置桌面歌词开关 */
    fun setEnabled(context: Context, enabled: Boolean) {
        Prefs(context).desktopLyricsEnabled = enabled
        if (enabled) {
            show(context)
            com.sonance.player.playback.PlaybackService.refreshLyricsIfEmpty()
        } else {
            hide(context)
        }
    }

    /** 设置锁定状态（穿透触摸） */
    fun setLocked(context: Context, locked: Boolean) {
        val app = context.applicationContext
        Prefs(app).desktopLyricsLocked = locked
        mainHandler.post {
            hideControls()
            val view = floatingView ?: return@post
            val params = layoutParams ?: return@post
            val wm = windowManager ?: return@post

            // 锁定态优先保证底层应用正常触摸（全手势穿透）
            if (locked) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                showUnlockNotification(app)
            } else {
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                cancelUnlockNotification(app)
                Toast.makeText(app, "桌面歌词已解锁", Toast.LENGTH_SHORT).show()
            }
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    /** 循环切换背景样式 */
    fun cycleBgMode(context: Context) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        val cur = DesktopLyricsBgMode.fromId(prefs.desktopLyricsBgMode)
        val next = cur.next()
        prefs.desktopLyricsBgMode = next.id
        mainHandler.post {
            applyBgMode(app, next)
            Toast.makeText(app, "桌面歌词背景: ${next.label}", Toast.LENGTH_SHORT).show()
        }
    }

    /** 设置特定背景样式 */
    fun setBgMode(context: Context, mode: DesktopLyricsBgMode) {
        val app = context.applicationContext
        Prefs(app).desktopLyricsBgMode = mode.id
        mainHandler.post {
            applyBgMode(app, mode)
        }
    }

    /** 用户在设置里改了歌词颜色：按当前背景模式整份重刷一遍 */
    fun applyTextColor(context: Context) {
        val app = context.applicationContext
        mainHandler.post {
            applyBgMode(app, DesktopLyricsBgMode.fromId(Prefs(app).desktopLyricsBgMode))
        }
    }

    /** 设置对齐方式：0=居中，1=居左，2=居右；切换时回落基准边距，保证面板展开不漂移 */
    fun applyAlign(context: Context, resetOffset: Boolean = false) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        if (resetOffset) {
            prefs.desktopLyricsOffsetX = 0
        }
        mainHandler.post {
            applyAlignmentInternal(app, updateLayout = true)
        }
    }

    internal fun usesCoverAccent(color: Int): Boolean = color == COLOR_AUTO || color == COLOR_FOLLOW_COVER

    /** 从专辑封面更新自动配色和跟随封面的强调色 */
    fun updateCoverColor(context: Context, argb: Int) {
        if (coverAccentArgb == argb) return
        coverAccentArgb = argb
        val app = context.applicationContext
        if (floatingView == null || !usesCoverAccent(Prefs(app).desktopLyricsTextColor)) return
        mainHandler.post {
            val prefs = Prefs(app)
            if (floatingView != null && usesCoverAccent(prefs.desktopLyricsTextColor)) {
                applyBgMode(app, DesktopLyricsBgMode.fromId(prefs.desktopLyricsBgMode))
            }
        }
    }

    fun extractVibrantAccent(bmp: Bitmap): Int {
        if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return 0
        val cols = 10
        val rows = 10
        val hsv = FloatArray(3)
        var bestArgb = 0
        var bestScore = -1f
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0L
        for (ry in 0 until rows) {
            val y = ((ry + 0.5f) * bmp.height / rows).toInt().coerceIn(0, bmp.height - 1)
            for (rx in 0 until cols) {
                val x = ((rx + 0.5f) * bmp.width / cols).toInt().coerceIn(0, bmp.width - 1)
                val px = bmp.getPixel(x, y)
                if (Color.alpha(px) < 128) continue
                sumR += Color.red(px)
                sumG += Color.green(px)
                sumB += Color.blue(px)
                count++
                Color.colorToHSV(px, hsv)
                val sat = hsv[1]
                val valB = hsv[2]
                // 偏好饱和度高且不过暗/过曝的鲜活主题色
                val lumWeight = 1f - kotlin.math.abs(valB - 0.62f)
                val score = sat * 2.4f + lumWeight * 0.45f
                if (score > bestScore) {
                    bestScore = score
                    bestArgb = px or (0xFF shl 24)
                }
            }
        }
        if (bestArgb != 0 && bestScore > 0.45f) return bestArgb
        return if (count > 0L) {
            Color.rgb((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
        } else 0
    }

    /** 在桌面控制栏直接循环切换桌面歌词字体颜色 */
    fun cycleTextColor(context: Context) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        val cur = prefs.desktopLyricsTextColor
        val curIdx = TEXT_COLOR_OPTIONS.indexOfFirst { it.first == cur }
        val nextIdx = if (curIdx < 0) 0 else (curIdx + 1) % TEXT_COLOR_OPTIONS.size
        val (nextColor, label) = TEXT_COLOR_OPTIONS[nextIdx]
        prefs.desktopLyricsTextColor = nextColor
        mainHandler.post {
            onTextColorChanged?.invoke(nextColor)
            applyBgMode(app, DesktopLyricsBgMode.fromId(prefs.desktopLyricsBgMode))
            Toast.makeText(app, "桌面歌词颜色: $label", Toast.LENGTH_SHORT).show()
        }
    }

    private fun windowGravityForAlign(align: Int): Int = when (align) {
        ALIGN_LEFT -> Gravity.TOP or Gravity.START
        ALIGN_RIGHT -> Gravity.TOP or Gravity.END
        else -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
    }

    private fun textGravityForAlign(align: Int): Int = when (align) {
        ALIGN_LEFT -> Gravity.START
        ALIGN_RIGHT -> Gravity.END
        else -> Gravity.CENTER_HORIZONTAL
    }

    private fun applyAlignmentInternal(context: Context, updateLayout: Boolean) {
        val align = Prefs(context).desktopLyricsAlign
        val hGrav = textGravityForAlign(align)
        lyricStage?.setAlignment(hGrav)
        (lyricsCard?.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            if (lp.gravity != hGrav) {
                lp.gravity = hGrav
                lyricsCard?.layoutParams = lp
            }
        }
        (controlsBar?.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            if (lp.gravity != hGrav) {
                lp.gravity = hGrav
                controlsBar?.layoutParams = lp
            }
        }
        val params = layoutParams ?: return
        val newGrav = windowGravityForAlign(align)
        if (params.gravity != newGrav) {
            params.gravity = newGrav
            params.x = Prefs(context).desktopLyricsOffsetX
        }
        if (updateLayout) {
            val view = floatingView
            val wm = windowManager
            if (view != null && wm != null) {
                runCatching { wm.updateViewLayout(view, params) }
            }
        }
    }

    private fun tuneCoverColorForBg(baseArgb: Int, mode: DesktopLyricsBgMode): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(baseArgb, hsv)
        if (mode == DesktopLyricsBgMode.LIGHT) {
            hsv[1] = hsv[1].coerceIn(0.35f, 0.65f)
            hsv[2] = hsv[2].coerceIn(0.32f, 0.52f)
        } else {
            hsv[1] = hsv[1].coerceIn(0.28f, 0.52f)
            hsv[2] = hsv[2].coerceIn(0.90f, 0.98f)
        }
        return Color.HSVToColor(0xFF, hsv)
    }

    /** 应用背景模式到当前悬浮窗 */
    private fun applyBgMode(context: Context, mode: DesktopLyricsBgMode) {
        val root = rootView ?: return
        val card = lyricsCard ?: root
        val stage = lyricStage ?: return
        val cBar = controlsBar ?: return
        val divider = controlsDivider
        val divider2 = controlsDivider2
        root.background = null
        root.elevation = 0f

        when (mode) {
            DesktopLyricsBgMode.NONE -> {
                card.background = null
                card.elevation = 0f
                cBar.setBackgroundResource(R.drawable.desktop_lyrics_controls_bg)
                cBar.elevation = 0f

                val tintWhite = Color.WHITE
                btnPrev?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnPlayPause?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnNext?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnBgStyle?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnTextColor?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnFontMinus?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnFontPlus?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnLock?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                divider?.setBackgroundColor(0x24FFFFFF)
                divider2?.setBackgroundColor(0x24FFFFFF)
            }
            DesktopLyricsBgMode.LIGHT -> {
                card.setBackgroundResource(R.drawable.desktop_lyrics_bg_light)
                card.elevation = 6f
                cBar.setBackgroundResource(R.drawable.desktop_lyrics_bg_light)
                cBar.elevation = 6f

                val tintDark = 0xFF2A2A32.toInt()
                btnPrev?.setColorFilter(tintDark, PorterDuff.Mode.SRC_IN)
                btnPlayPause?.setColorFilter(tintDark, PorterDuff.Mode.SRC_IN)
                btnNext?.setColorFilter(tintDark, PorterDuff.Mode.SRC_IN)
                btnBgStyle?.setColorFilter(tintDark, PorterDuff.Mode.SRC_IN)
                btnTextColor?.setColorFilter(tintDark, PorterDuff.Mode.SRC_IN)
                btnFontMinus?.setColorFilter(tintDark, PorterDuff.Mode.SRC_IN)
                btnFontPlus?.setColorFilter(tintDark, PorterDuff.Mode.SRC_IN)
                btnLock?.setColorFilter(tintDark, PorterDuff.Mode.SRC_IN)
                divider?.setBackgroundColor(0x26000000)
                divider2?.setBackgroundColor(0x26000000)
            }
            DesktopLyricsBgMode.DARK -> {
                card.setBackgroundResource(R.drawable.desktop_lyrics_bg_dark)
                card.elevation = 6f
                cBar.setBackgroundResource(R.drawable.desktop_lyrics_controls_bg)
                cBar.elevation = 6f

                val tintWhite = Color.WHITE
                btnPrev?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnPlayPause?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnNext?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnBgStyle?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnTextColor?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnFontMinus?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnFontPlus?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                btnLock?.setColorFilter(tintWhite, PorterDuff.Mode.SRC_IN)
                divider?.setBackgroundColor(0x24FFFFFF)
                divider2?.setBackgroundColor(0x24FFFFFF)
            }
        }
        val closeTint = if (mode == DesktopLyricsBgMode.LIGHT) 0x992A2A32.toInt() else 0xB8FFFFFF.toInt()
        btnClose?.setColorFilter(closeTint, PorterDuff.Mode.SRC_IN)

        val colorPref = Prefs(context).desktopLyricsTextColor
        val light = mode == DesktopLyricsBgMode.LIGHT
        val accent = coverAccentArgb
        val highlight = when (colorPref) {
            COLOR_AUTO -> if (light) 0xFF18191F.toInt() else Color.WHITE
            COLOR_FOLLOW_COVER -> if (accent != 0) tuneCoverColorForBg(accent, mode) else if (light) 0xFF18191F.toInt() else Color.WHITE
            COLOR_PURE_WHITE -> Color.WHITE
            else -> colorPref
        }
        val unsung = when (colorPref) {
            COLOR_AUTO -> if (light) 0x7318191F else 0x85FFFFFF.toInt()
            COLOR_PURE_WHITE -> 0x85FFFFFF.toInt()
            else -> if (light) 0x7824262C else 0xB8FFFFFF.toInt()
        }
        when (mode) {
            DesktopLyricsBgMode.NONE -> stage.setPalette(highlight, unsung, 6.0f, 1.2f, 0x6B000000, 0f, Color.TRANSPARENT)
            DesktopLyricsBgMode.LIGHT -> stage.setPalette(highlight, unsung, 3f, 1f, 0x26000000)
            DesktopLyricsBgMode.DARK -> stage.setPalette(highlight, unsung, 4f, 1f, 0x80000000.toInt())
        }
        if (colorPref != COLOR_AUTO && (colorPref != COLOR_FOLLOW_COVER || accent != 0)) {
            val tint = (highlight and 0x00FFFFFF) or (0xE0 shl 24)
            listOf(btnPrev, btnPlayPause, btnNext, btnBgStyle, btnTextColor, btnFontMinus, btnFontPlus, btnLock)
                .forEach { it?.setColorFilter(tint, PorterDuff.Mode.SRC_IN) }
        }
    }

    /** 显示桌面悬浮歌词 */
    @SuppressLint("ClickableViewAccessibility")
    fun show(context: Context) {
        val app = context.applicationContext
        if (!hasOverlayPermission(app)) return

        mainHandler.post {
            if (floatingView != null) return@post

            val wm = app.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            windowManager = wm

            val prefs = Prefs(app)
            val locked = prefs.desktopLyricsLocked

            val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            var flags = WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            if (locked) {
                flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }

            val dm = app.resources.displayMetrics
            val align = prefs.desktopLyricsAlign
            val initX = prefs.desktopLyricsOffsetX
            val savedY = prefs.desktopLyricsY
            val initY = if (savedY >= 0) savedY else (dm.heightPixels * 0.16f).toInt()

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = windowGravityForAlign(align)
                x = initX
                y = initY
            }
            layoutParams = params

            val view = LayoutInflater.from(app).inflate(R.layout.view_desktop_lyrics, null)
            floatingView = view

            rootView = view.findViewById(R.id.desktop_lyrics_root)
            lyricsCard = view.findViewById(R.id.desktop_lyrics_card)
            lyricStage = view.findViewById(R.id.desktop_lyrics_text_container)
            controlsBar = view.findViewById(R.id.desktop_lyrics_controls)
            controlsDivider = view.findViewById(R.id.controls_divider)
            controlsDivider2 = view.findViewById(R.id.controls_divider_2)
            btnPrev = view.findViewById(R.id.btn_prev)
            btnPlayPause = view.findViewById(R.id.btn_play_pause)
            btnNext = view.findViewById(R.id.btn_next)
            btnBgStyle = view.findViewById(R.id.btn_bg_style)
            btnTextColor = view.findViewById(R.id.btn_text_color)
            btnFontMinus = view.findViewById(R.id.btn_font_minus)
            btnFontPlus = view.findViewById(R.id.btn_font_plus)
            btnLock = view.findViewById(R.id.btn_lock)
            btnClose = view.findViewById(R.id.btn_close)

            lyricStage?.setFontSize(prefs.desktopLyricsFontSizeSp)

            applyAlignmentInternal(app, updateLayout = false)

            // 应用用户偏好的背景模式（默认没有背景）
            val bgMode = DesktopLyricsBgMode.fromId(prefs.desktopLyricsBgMode)
            applyBgMode(app, bgMode)

            // 触摸收缩回弹、拖动磁吸（左/中/右同步对齐）、双击暂停/播放与长按震动呼出播控
            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var isDragging = false
            var longPressTriggered = false
            var lastTapUpTimeMs = 0L
            var dragSnapZone: Int? = null
            var dragAlignPreview = prefs.desktopLyricsAlign
            val touchSlop = ViewConfiguration.get(app).scaledTouchSlop
            val touchTarget = lyricsCard ?: view
            val longPressRunnable = Runnable {
                val expanded = controlsBar?.isExpanded == true
                if (!isDragging && !prefs.desktopLyricsLocked && !expanded) {
                    longPressTriggered = true
                    lastTapUpTimeMs = 0L
                    performLightHaptic(app, touchTarget)
                    animatePressScale(touchTarget, pressed = false)
                    showControls()
                }
            }
            touchTarget.setOnTouchListener { _, event ->
                val isLocked = prefs.desktopLyricsLocked
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        snapAnimator?.cancel()
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        isDragging = false
                        longPressTriggered = false
                        dragSnapZone = null
                        dragAlignPreview = prefs.desktopLyricsAlign
                        animatePressScale(touchTarget, pressed = true)
                        mainHandler.removeCallbacks(longPressRunnable)
                        if (!isLocked && controlsBar?.isExpanded != true) {
                            mainHandler.postDelayed(longPressRunnable, LONG_PRESS_TRIGGER_MS)
                        }
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (isLocked) return@setOnTouchListener true
                        val dx = event.rawX - initialTouchX
                        val dy = event.rawY - initialTouchY
                        if (!isDragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                            mainHandler.removeCallbacks(longPressRunnable)
                            lastTapUpTimeMs = 0L
                            isDragging = true
                            animatePressScale(touchTarget, pressed = false)
                            hideControls()
                        }
                        if (isDragging) {
                            val density = app.resources.displayMetrics.density
                            val screenW = app.resources.displayMetrics.widthPixels.coerceAtLeast(1)
                            val winW = view.width.coerceAtLeast(1)
                            val curAlign = prefs.desktopLyricsAlign
                            val edgeMargin = (8f * density).toInt()
                            val stageView = lyricStage
                            val stageOffsetInRoot = (lyricsCard?.left ?: 0) + (stageView?.left ?: 0)
                            val (textLInStage, textRInStage) = stageView?.visibleTextHorizontalBounds() ?: (0f to winW.toFloat())
                            val textLInWin = stageOffsetInRoot + textLInStage
                            val textRInWin = stageOffsetInRoot + textRInStage

                            val rawX = if (curAlign == ALIGN_RIGHT) (initialX - dx).toInt() else (initialX + dx).toInt()
                            val rawLeft = when (curAlign) {
                                ALIGN_LEFT -> rawX
                                ALIGN_RIGHT -> screenW - winW - rawX
                                else -> (screenW - winW) / 2 + rawX
                            }
                            val minWinLeft = (edgeMargin - textLInWin).toInt()
                            val maxWinLeft = (screenW - edgeMargin - textRInWin).toInt().coerceAtLeast(minWinLeft)
                            var clampedLeft = rawLeft.coerceIn(minWinLeft, maxWinLeft)

                            // 窄磁吸判定：文字碰左右边线（<=4dp）贴边；文字中心或窗口中心进入中线 ±12dp 窄带时直接磁吸锁中线
                            val textScreenL = clampedLeft + textLInWin
                            val textScreenR = clampedLeft + textRInWin
                            val textCenterX = (textScreenL + textScreenR) / 2f
                            val winCenterX = clampedLeft + winW / 2f
                            val edgeStickPx = 4f * density
                            val centerBandPx = 12f * density
                            val atLeftEdge = textScreenL <= edgeMargin + edgeStickPx
                            val atRightEdge = textScreenR >= screenW - edgeMargin - edgeStickPx
                            val atCenter = !atLeftEdge && !atRightEdge && (
                                kotlin.math.abs(textCenterX - screenW / 2f) <= centerBandPx ||
                                    kotlin.math.abs(winCenterX - screenW / 2f) <= 10f * density
                            )
                            val zone: Int? = when {
                                atLeftEdge -> ALIGN_LEFT
                                atRightEdge -> ALIGN_RIGHT
                                atCenter -> ALIGN_CENTER
                                else -> null
                            }
                            if (zone == ALIGN_CENTER) {
                                clampedLeft = (screenW - winW) / 2
                            }
                            params.x = when (curAlign) {
                                ALIGN_LEFT -> clampedLeft
                                ALIGN_RIGHT -> screenW - winW - clampedLeft
                                else -> clampedLeft - (screenW - winW) / 2
                            }
                            params.y = (initialY + dy).toInt().coerceIn(0, (dm.heightPixels - 80).coerceAtLeast(0))
                            runCatching { wm.updateViewLayout(view, params) }

                            val prevZone = dragSnapZone
                            dragSnapZone = zone
                            if (zone != null && (zone != dragAlignPreview || zone != prevZone)) {
                                dragAlignPreview = zone
                                lyricStage?.setAlignment(textGravityForAlign(zone))
                                performLightHaptic(app, touchTarget, durationMs = 10L, amplitude = 48)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        animatePressScale(touchTarget, pressed = false)
                        if (isDragging) {
                            val screenW = app.resources.displayMetrics.widthPixels.coerceAtLeast(1)
                            val winW = view.width.coerceAtLeast(1)
                            val oldAlign = prefs.desktopLyricsAlign
                            val zone = dragSnapZone
                            if (zone != null) {
                                val curLeft = when (oldAlign) {
                                    ALIGN_LEFT -> params.x
                                    ALIGN_RIGHT -> screenW - winW - params.x
                                    else -> (screenW - winW) / 2 + params.x
                                }
                                val edgeMargin = (8f * app.resources.displayMetrics.density).toInt()
                                val targetX = if (zone == ALIGN_CENTER) 0 else edgeMargin
                                val startXInNewCoord = when (zone) {
                                    ALIGN_LEFT -> curLeft
                                    ALIGN_RIGHT -> screenW - winW - curLeft
                                    else -> curLeft - (screenW - winW) / 2
                                }
                                prefs.desktopLyricsAlign = zone
                                prefs.desktopLyricsOffsetX = targetX
                                prefs.desktopLyricsY = params.y
                                params.gravity = windowGravityForAlign(zone)
                                params.x = startXInNewCoord
                                applyAlignmentInternal(app, updateLayout = false)
                                runCatching { wm.updateViewLayout(view, params) }
                                snapAnimator?.cancel()
                                snapAnimator = ValueAnimator.ofInt(startXInNewCoord, targetX).apply {
                                    duration = 160L
                                    interpolator = controlsEase
                                    addUpdateListener { anim ->
                                        if (floatingView === view) {
                                            params.x = anim.animatedValue as Int
                                            runCatching { wm.updateViewLayout(view, params) }
                                        }
                                    }
                                    start()
                                }
                            } else {
                                // 自由区松手：保留当前位置与拖动中已切换好的对齐状态
                                if (dragAlignPreview != oldAlign) {
                                    val curLeft = when (oldAlign) {
                                        ALIGN_LEFT -> params.x
                                        ALIGN_RIGHT -> screenW - winW - params.x
                                        else -> (screenW - winW) / 2 + params.x
                                    }
                                    val newX = when (dragAlignPreview) {
                                        ALIGN_LEFT -> curLeft
                                        ALIGN_RIGHT -> screenW - winW - curLeft
                                        else -> curLeft - (screenW - winW) / 2
                                    }
                                    prefs.desktopLyricsAlign = dragAlignPreview
                                    prefs.desktopLyricsOffsetX = newX
                                    params.gravity = windowGravityForAlign(dragAlignPreview)
                                    params.x = newX
                                    applyAlignmentInternal(app, updateLayout = true)
                                } else {
                                    prefs.desktopLyricsOffsetX = params.x
                                }
                                prefs.desktopLyricsY = params.y
                            }
                            lastTapUpTimeMs = 0L
                        } else if (!longPressTriggered) {
                            if (controlsBar?.isExpanded == true) {
                                lastTapUpTimeMs = 0L
                                hideControls()
                            } else {
                                val now = SystemClock.uptimeMillis()
                                if (now - lastTapUpTimeMs in 1L..DOUBLE_TAP_TIMEOUT_MS) {
                                    lastTapUpTimeMs = 0L
                                    performLightHaptic(app, touchTarget, durationMs = 12L, amplitude = 55)
                                    PlaybackService.executeWidgetCommand(PlaybackCommands.PLAY_PAUSE)
                                } else {
                                    lastTapUpTimeMs = now
                                }
                            }
                        }
                        isDragging = false
                        longPressTriggered = false
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        animatePressScale(touchTarget, pressed = false)
                        if (isDragging) {
                            lyricStage?.setAlignment(textGravityForAlign(prefs.desktopLyricsAlign))
                        }
                        isDragging = false
                        longPressTriggered = false
                        true
                    }
                    else -> false
                }
            }

            // 控制条按键事件
            btnPrev?.setOnClickListener {
                PlaybackService.executeWidgetCommand(PlaybackCommands.PREVIOUS)
                scheduleAutoHide()
            }
            btnPlayPause?.setOnClickListener {
                PlaybackService.executeWidgetCommand(PlaybackCommands.PLAY_PAUSE)
                scheduleAutoHide()
            }
            btnNext?.setOnClickListener {
                PlaybackService.executeWidgetCommand(PlaybackCommands.NEXT)
                scheduleAutoHide()
            }
            btnBgStyle?.setOnClickListener {
                cycleBgMode(app)
                scheduleAutoHide()
            }
            btnTextColor?.setOnClickListener {
                cycleTextColor(app)
                scheduleAutoHide()
            }
            btnFontMinus?.setOnClickListener {
                adjustFontSize(app, -FONT_SIZE_STEP_SP)
                scheduleAutoHide()
            }
            btnFontPlus?.setOnClickListener {
                adjustFontSize(app, +FONT_SIZE_STEP_SP)
                scheduleAutoHide()
            }
            btnLock?.setOnClickListener {
                setLocked(app, true)
                Toast.makeText(app, "桌面歌词已锁定（手势穿透），可从通知栏解锁", Toast.LENGTH_SHORT).show()
            }
            btnClose?.setOnClickListener {
                setEnabled(app, false)
            }

            // 在歌词窗口正下方预挂载全屏透明防穿透拦截层（默认 0x0 不可触摸），展开播控时激活以拦截任意外部点击并关闭
            val backdrop = View(app).apply {
                setBackgroundColor(Color.TRANSPARENT)
                setOnTouchListener { _, ev ->
                    if (ev.actionMasked == MotionEvent.ACTION_DOWN && controlsBar?.isExpanded == true) {
                        hideControls()
                    }
                    true
                }
            }
            val backdropParams = WindowManager.LayoutParams(
                0,
                0,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            dismissBackdropView = backdrop
            dismissBackdropParams = backdropParams
            runCatching { wm.addView(backdrop, backdropParams) }
            runCatching { wm.addView(view, params) }
            PlaybackService.wakePlaybackTicker()

            if (locked) {
                showUnlockNotification(app)
            }
        }
    }

    /** 隐藏桌面悬浮歌词 */
    fun hide(context: Context? = null) {
        val app = context?.applicationContext
        mainHandler.post {
            mainHandler.removeCallbacks(autoHideRunnable)
            snapAnimator?.cancel()
            snapAnimator = null
            controlsBar?.animate()?.cancel()
            val view = floatingView
            val backdrop = dismissBackdropView
            val wm = windowManager
            if (view != null && wm != null) {
                runCatching { wm.removeView(view) }
            }
            if (backdrop != null && wm != null) {
                runCatching { wm.removeView(backdrop) }
            }
            dismissBackdropView = null
            dismissBackdropParams = null
            floatingView = null
            layoutParams = null
            windowManager = null
            rootView = null
            lyricStage = null
            displayedPlaying = null
            controlsBar = null
            lyricsCard = null
            controlsDivider = null
            controlsDivider2 = null
            btnPrev = null
            btnPlayPause = null
            btnNext = null
            btnBgStyle = null
            btnTextColor = null
            btnFontMinus = null
            btnFontPlus = null
            btnLock = null
            btnClose = null

            app?.let { cancelUnlockNotification(it) }
        }
    }

    private val controlsEase = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    private const val LONG_PRESS_TRIGGER_MS = 380L
    private const val DOUBLE_TAP_TIMEOUT_MS = 280L
    private val pressDownEase = PathInterpolator(0.2f, 0f, 0.2f, 1f)
    private val pressUpEase = OvershootInterpolator(1.5f)

    private fun animatePressScale(target: View, pressed: Boolean) {
        target.animate().cancel()
        if (pressed) {
            target.animate()
                .scaleX(0.94f)
                .scaleY(0.94f)
                .setDuration(110L)
                .setInterpolator(pressDownEase)
                .start()
        } else {
            target.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(190L)
                .setInterpolator(pressUpEase)
                .start()
        }
    }

    private fun performLightHaptic(context: Context, view: View, durationMs: Long = 18L, amplitude: Int = 75) {
        val vibrated = runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(durationMs)
                }
                true
            } else false
        }.getOrDefault(false)
        if (!vibrated) {
            runCatching { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
        }
    }

    private fun setDismissBackdropActive(active: Boolean) {
        val wm = windowManager ?: return
        val backdrop = dismissBackdropView ?: return
        val bp = dismissBackdropParams ?: return
        if (active) {
            bp.width = WindowManager.LayoutParams.MATCH_PARENT
            bp.height = WindowManager.LayoutParams.MATCH_PARENT
            bp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            bp.width = 0
            bp.height = 0
            bp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        runCatching { wm.updateViewLayout(backdrop, bp) }
    }

    /** 展开播控条：只改变透明度零重排，同时激活全屏透明防穿透拦截层 */
    private fun showControls() {
        val bar = controlsBar ?: return
        if (bar.isExpanded) return
        bar.isExpanded = true
        setDismissBackdropActive(true)
        bar.animate().cancel()
        bar.animate()
            .alpha(1f)
            .setDuration(160L)
            .setInterpolator(controlsEase)
            .start()
        scheduleAutoHide()
    }

    private fun hideControls() {
        mainHandler.removeCallbacks(autoHideRunnable)
        setDismissBackdropActive(false)
        val bar = controlsBar ?: return
        if (!bar.isExpanded) return
        bar.isExpanded = false
        bar.animate().cancel()
        bar.animate()
            .alpha(0f)
            .setDuration(130L)
            .setInterpolator(controlsEase)
            .start()
    }

    private fun scheduleAutoHide() {
        mainHandler.removeCallbacks(autoHideRunnable)
        mainHandler.postDelayed(autoHideRunnable, 4500L)
    }

    /** PlaybackService publishes one authoritative snapshot on the player thread (main). */
    internal fun onTick(
        context: Context,
        trackKey: String,
        title: String,
        artist: String,
        lines: List<LyricLine>,
        positionMs: Long,
        isPlaying: Boolean,
        speed: Float
    ) {
        val stage = lyricStage
        if (stage == null) {
            if (isEnabled(context) && hasOverlayPermission(context)) show(context)
            return
        }
        val fallback = when {
            title.isBlank() -> "山水有清音"
            artist.isBlank() -> title
            else -> "$title · $artist"
        }
        stage.sync(trackKey, lines, fallback, positionMs, if (isPlaying) speed else 0f)
        if (displayedPlaying != isPlaying) {
            btnPlayPause?.setImageResource(if (isPlaying) R.drawable.widget_ic_pause else R.drawable.widget_ic_play)
            displayedPlaying = isPlaying
        }
    }

    /** 发送锁定状态的通知 */
    private fun showUnlockNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "桌面歌词",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "桌面歌词手势锁定与快捷解锁"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        val unlockIntent = Intent(context, DesktopLyricsReceiver::class.java).apply {
            action = DesktopLyricsReceiver.ACTION_UNLOCK
        }
        val unlockPendingIntent = PendingIntent.getBroadcast(
            context,
            1002,
            unlockIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val closeIntent = Intent(context, DesktopLyricsReceiver::class.java).apply {
            action = DesktopLyricsReceiver.ACTION_CLOSE
        }
        val closePendingIntent = PendingIntent.getBroadcast(
            context,
            1003,
            closeIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle("桌面歌词已锁定")
            .setContentText("已开启全屏手势穿透，点击此处随时解锁")
            .setOngoing(true)
            .setContentIntent(unlockPendingIntent)
            .addAction(0, "点击解锁", unlockPendingIntent)
            .addAction(0, "关闭歌词", closePendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    /** 清除锁定通知 */
    private fun cancelUnlockNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.cancel(NOTIFICATION_ID) }
    }
}
