package com.sonance.player.desktoplyrics

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import com.sonance.player.data.LyricLine
import com.sonance.player.data.indexAt
import java.text.Bidi
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The lyrics share a single drawing surface, including the space used to enter and leave. */
internal class DesktopLyricStage(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18f, resources.displayMetrics)
    }
    private var highlight = 0xFF6CE5FF.toInt()
    private var unsung = 0xD6FFFFFF.toInt()
    private var shadowRadius = 0f
    private var shadowDy = 0f
    private var shadowColor = Color.TRANSPARENT
    private var strokeWidthPx = 0f
    private var strokeColor = Color.TRANSPARENT
    private var feather = 1f
    private lateinit var gradient: LinearGradient
    private val matrix = Matrix()
    private val fadeWidth = 16f * density
    private val endPad = 10f * density
    private val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val leftFadeShader = LinearGradient(0f, 0f, fadeWidth, 0f, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
    private val rightFadeShader = LinearGradient(0f, 0f, fadeWidth, 0f, 0xFF000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
    private val fadeMatrix = Matrix()
    private var alignment = Gravity.CENTER_HORIZONTAL
    private var columnWidth = 0
    private var rowHeight = 0
    private var stride = 0f
    private var gutter = 0f

    private class Row {
        var text = ""
        var layout: StaticLayout? = null
        var slot = 0f
        var opacity = 0f
        var fromSlot = 0f
        var fromOpacity = 0f
        var scale = 1f
        var fromScale = 1f
        var scrollX = 0f
        var fromScrollX = 0f
        var bold = false
        var knots: List<DesktopLyricCue> = emptyList()
        var edges = FloatArray(0)
        var plainColor = Color.WHITE
    }

    private val rows = List(3) { Row() }
    private var current = rows[0]
    private var preview = rows[1]
    private var outgoing = rows[2]
    private var track: String? = null
    private var index = -1
    private var activeLine: LyricLine? = null
    private var nextTime: Long? = null
    private var cachedLines: List<LyricLine> = emptyList()
    private var cachedFallback: String = ""
    private var earlyAdvancePosted = false
    private var hasLyrics = false
    private var sampledAt = 0L
    private var positionMs = 0L
    private var speed = 0f
    private var direction = 0
    private val roll = ValueAnimator.ofFloat(0f, 1f).apply {
        interpolator = PathInterpolator(0.36f, 0f, 0.20f, 1f)
        addUpdateListener { applyRoll(it.animatedValue as Float) }
    }

    init {
        rebuildGradient()
        current.text = "山水有清音"
        current.opacity = 1f
        current.bold = true
        preview.scale = PREVIEW_SCALE
        preview.slot = 1f
        contentDescription = current.text
    }

    fun setFontSize(sizeSp: Int) {
        ink.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat(), resources.displayMetrics)
        rebuildGradient()
        rebuildLayouts()
        requestLayout()
        invalidate()
    }

    fun setAlignment(horizontal: Int) {
        alignment = horizontal
        invalidate()
    }

    /** 返回当前主行/预览行实际可见文字在 View 内的左右边界 [left, right]（像素） */
    fun visibleTextHorizontalBounds(): Pair<Float, Float> {
        if (width <= 0) return 0f to 0f
        var minL = Float.POSITIVE_INFINITY
        var maxR = Float.NEGATIVE_INFINITY
        val hAlign = Gravity.getAbsoluteGravity(alignment, layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK
        for (r in listOf(current, preview)) {
            val layout = r.layout ?: continue
            if (r.opacity <= 0.05f) continue
            val tw = ((layout.getLineRight(0) - layout.getLineLeft(0)) * r.scale).coerceAtMost(width.toFloat())
            val x = when (hAlign) {
                Gravity.LEFT -> 0f
                Gravity.RIGHT -> width - tw
                else -> (width - tw) / 2f
            }
            if (x < minL) minL = x
            if (x + tw > maxR) maxR = x + tw
        }
        return if (minL <= maxR) minL.coerceIn(0f, width.toFloat()) to maxR.coerceIn(0f, width.toFloat()) else 0f to width.toFloat()
    }

    fun setPalette(
        highlight: Int,
        unsung: Int,
        radius: Float,
        dy: Float,
        shadow: Int,
        strokeWidthDp: Float = 0f,
        strokeColor: Int = Color.TRANSPARENT
    ) {
        this.highlight = highlight
        this.unsung = unsung
        val newStrokePx = (strokeWidthDp * density).coerceAtLeast(0f)
        val shadowGeometryChanged = shadowRadius != radius || shadowDy != dy || strokeWidthPx != newStrokePx
        shadowRadius = radius
        shadowDy = dy
        shadowColor = shadow
        strokeWidthPx = newStrokePx
        this.strokeColor = strokeColor
        outgoing.plainColor = if (direction > 0) highlight else unsung
        rebuildGradient()
        if (shadowGeometryChanged) requestLayout()
        invalidate()
    }

    private fun rebuildGradient() {
        feather = (ink.textSize * 0.16f).coerceIn(2f * density, 6f * density)
        gradient = LinearGradient(-feather / 2f, 0f, feather / 2f, 0f, highlight, unsung, Shader.TileMode.CLAMP)
    }

    fun sync(key: String, lines: List<LyricLine>, fallback: String, position: Long, playbackSpeed: Float) {
        positionMs = position
        sampledAt = SystemClock.uptimeMillis()
        speed = playbackSpeed
        cachedLines = lines
        cachedFallback = fallback
        earlyAdvancePosted = false
        val i = desktopDisplayIndex(lines, position)
        val line = lines.getOrNull(i)
        val next = lines.getOrNull(i + 1)
        val text = line?.text ?: fallback
        val nextText = next?.text.orEmpty()
        if (track != key || index != i || line != activeLine || current.text != text ||
            preview.text != nextText || nextTime != next?.timeMs) {
            val step = if (track == key && hasLyrics && lines.isNotEmpty() && isLaidOut) i - index else 0
            roll.cancel()
            val recycled = outgoing
            when (step) {
                1 -> {
                    outgoing = current
                    outgoing.knots = emptyList()
                    outgoing.plainColor = highlight
                    current = preview
                    preview = recycled
                    preview.slot = 1f + EDGE_TRAVEL
                    preview.opacity = 0f
                    preview.scale = PREVIEW_SCALE
                    preview.scrollX = 0f
                }
                -1 -> {
                    outgoing = preview
                    outgoing.plainColor = unsung
                    preview = current
                    current = recycled
                    current.slot = -EDGE_TRAVEL
                    current.opacity = 0f
                    current.scale = OUTGOING_SCALE
                    current.scrollX = 0f
                }
            }
            if (hasLyrics != lines.isNotEmpty()) requestLayout()
            hasLyrics = lines.isNotEmpty()
            track = key
            index = i
            activeLine = line
            nextTime = next?.timeMs
            current.bold = true
            preview.bold = false
            bind(current, text, line?.let { desktopSweepKnots(it, nextTime) }.orEmpty())
            bind(preview, nextText, emptyList())
            contentDescription = if (nextText.isEmpty()) text else "$text\n$nextText"
            direction = step
            if (step == 1 || step == -1) {
                rows.forEach {
                    it.fromSlot = it.slot
                    it.fromOpacity = it.opacity
                    it.fromScale = it.scale
                    it.fromScrollX = it.scrollX
                }
                val availableMs = if (speed > 0 && next != null) (next.timeMs - positionMs) / speed else 380f
                roll.duration = availableMs.toLong().coerceIn(180L, 380L)
                roll.start()
            } else {
                applyRoll(1f)
            }
        }
        invalidate()
    }

    private fun clockPosition() = positionMs + ((SystemClock.uptimeMillis() - sampledAt) * speed).toLong()

    private fun applyRoll(t: Float) {
        fun place(row: Row, slot: Float, alpha: Float, scale: Float, fade: Float) {
            row.slot = row.fromSlot + (slot - row.fromSlot) * t
            row.opacity = row.fromOpacity + (alpha - row.fromOpacity) * fade
            row.scale = row.fromScale + (scale - row.fromScale) * t
        }
        val exit = if (direction < 0) 1f + EDGE_TRAVEL else -EDGE_TRAVEL
        place(outgoing, exit, 0f, OUTGOING_SCALE, 1f - (1f - t) * (1f - t))
        place(current, 0f, 1f, 1f, t)
        place(preview, 1f, PREVIEW_ALPHA, PREVIEW_SCALE, if (direction == 1) t * t else t)
        preview.scrollX = preview.fromScrollX * (1f - t)
        invalidate()
    }

    private fun bind(row: Row, text: String, knots: List<DesktopLyricCue>) {
        val changed = row.text != text
        row.text = text
        row.knots = knots
        if (changed) layoutRow(row) else updateEdges(row)
    }

    private fun rebuildLayouts() = rows.forEach(::layoutRow)

    private fun layoutRow(row: Row) {
        row.layout = if (columnWidth <= 0 || row.text.isEmpty()) null else {
            val cleanText = row.text.replace('\n', ' ').replace('\r', ' ')
            val textWidth = ceil(maxOf(ink.measureText(cleanText), Layout.getDesiredWidth(cleanText, ink))).toInt()
            StaticLayout.Builder.obtain(cleanText, 0, cleanText.length, ink, textWidth.coerceAtLeast(columnWidth))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(1).setIncludePad(true).build()
        }
        updateEdges(row)
    }

    private fun updateEdges(row: Row) {
        val layout = row.layout ?: return
        if (row.knots.isEmpty()) return
        val rtl = layout.getParagraphDirection(0) < 0
        val start = if (rtl) layout.getLineRight(0) else layout.getLineLeft(0)
        val end = if (rtl) layout.getLineLeft(0) else layout.getLineRight(0)
        val mixed = Bidi(layout.text.toString(), Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).isMixed
        val sign = if (rtl) -1f else 1f
        row.edges = FloatArray(row.knots.size) { i ->
            val offset = row.knots[i].end
            when {
                offset == 0 -> start - sign * feather
                offset >= layout.text.length -> end + sign * feather
                mixed -> start + (end - start) * offset / layout.text.length
                else -> layout.getPrimaryHorizontal(offset)
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val column = minOf((340 * density).roundToInt(), resources.displayMetrics.widthPixels - (28 * density).roundToInt())
        val width = resolveSize(column.coerceAtLeast(1), widthMeasureSpec)
        if (width != columnWidth) {
            columnWidth = width
            rebuildLayouts()
        }
        val fm = ink.fontMetricsInt
        rowHeight = fm.bottom - fm.top
        stride = rowHeight + 6f * density
        val shadowSpace = maxOf(3f * density, shadowRadius + abs(shadowDy))
        // Even at maximum travel the complete glyph and its shadow remain inside the surface.
        gutter = ceil(shadowSpace + if (hasLyrics) stride * EDGE_TRAVEL else 0f)
        val height = ceil(2f * gutter + rowHeight + if (hasLyrics) stride else 0f).toInt()
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val position = clockPosition()
        val save = canvas.save()
        canvas.clipRect(0, 0, width, height)
        drawRow(canvas, outgoing, position, outgoing.plainColor)
        drawRow(canvas, preview, position, highlight)
        drawRow(canvas, current, position, highlight)
        canvas.restoreToCount(save)
        val last = current.knots.lastOrNull() ?: return
        if (speed > 0f && isShown && windowVisibility == VISIBLE) {
            if (position < last.timeMs) {
                val wait = current.knots.first().timeMs - position
                if (wait > 0) postInvalidateDelayed(ceil(wait / speed.toDouble()).toLong())
                else postInvalidateOnAnimation()
            } else if (cachedLines.isNotEmpty() && index in cachedLines.indices && index + 1 < cachedLines.size) {
                val nextStart = cachedLines[index + 1].timeMs
                val advanceAt = minOf(nextStart, last.timeMs + EARLY_ADVANCE_GRACE_MS)
                if (position >= advanceAt) {
                    if (!earlyAdvancePosted) {
                        earlyAdvancePosted = true
                        val key = track.orEmpty()
                        post {
                            if (track == key && speed > 0f) {
                                sync(key, cachedLines, cachedFallback, clockPosition(), speed)
                            }
                        }
                    }
                } else {
                    postInvalidateDelayed(ceil((advanceAt - position) / speed.toDouble()).toLong().coerceAtLeast(16L))
                }
            }
        }
    }

    private fun sweepFront(row: Row, time: Long): Float {
        val knots = row.knots
        if (time <= knots.first().timeMs) return row.edges.first()
        if (time >= knots.last().timeMs) return row.edges.last()
        val match = knots.binarySearchBy(time) { it.timeMs }
        val i = if (match >= 0) match else -match - 2
        val start = knots[i].timeMs
        val progress = (time - start).toFloat() / (knots[i + 1].timeMs - start)
        return row.edges[i] + (row.edges[i + 1] - row.edges[i]) * progress
    }

    private fun drawRow(canvas: Canvas, row: Row, time: Long, plainColor: Int) {
        val layout = row.layout ?: return
        if (row.opacity <= 0f) return
        val left = layout.getLineLeft(0)
        val right = layout.getLineRight(0)
        val rtl = layout.getParagraphDirection(0) < 0
        val timed = row.knots.isNotEmpty()
        val front = if (timed) sweepFront(row, time) else if (rtl) right else left
        val textWidth = (right - left) * row.scale
        val maxScroll = if (textWidth > width) (textWidth - width + endPad).coerceAtLeast(0f) else 0f
        if (row === current) {
            val distance = if (rtl) right - front else front - left
            row.scrollX = (distance * row.scale - width * 0.55f).coerceIn(0f, maxScroll)
        }
        val clampedScroll = row.scrollX.coerceIn(0f, maxScroll)
        val x = if (maxScroll > 0f) {
            if (rtl) -maxScroll + clampedScroll else -clampedScroll
        } else {
            when (Gravity.getAbsoluteGravity(alignment, layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK) {
                Gravity.LEFT -> 0f
                Gravity.RIGHT -> width - textWidth
                else -> (width - textWidth) / 2f
            }
        }
        val y = gutter + row.slot * stride + (rowHeight - layout.height * row.scale) / 2f
        val shadowAlpha = (Color.alpha(shadowColor) * row.opacity * row.opacity).roundToInt().coerceIn(0, 255)
        val fadeLeft = maxScroll > 0f && (if (rtl) (maxScroll - clampedScroll > 1f) else (clampedScroll > 1f))
        val fadeRight = maxScroll > 0f && (if (rtl) (clampedScroll > 1f) else (maxScroll - clampedScroll > 1f))
        val needFade = (fadeLeft || fadeRight) && width > fadeWidth * 2f
        val layerSave = if (needFade) canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null) else -1
        val save = canvas.save()
        canvas.translate(x - left * row.scale, y)
        canvas.scale(row.scale, row.scale)
        ink.isFakeBoldText = row.bold
        ink.style = Paint.Style.FILL
        if (shadowAlpha > 0 && shadowRadius > 0f) {
            // Pass 1：纯填充剪影柔影层（无 STROKE 镂空感，无 shader 阴影跳变，纯白底与深/彩色壁纸均自然清晰）
            ink.shader = null
            ink.color = 0x01000000
            ink.setShadowLayer(shadowRadius, 0f, shadowDy, (shadowColor and 0x00FFFFFF) or (shadowAlpha shl 24))
            layout.draw(canvas)
            ink.clearShadowLayer()
        } else {
            ink.clearShadowLayer()
        }
        val color = if (!timed) {
            ink.shader = null
            plainColor
        } else {
            matrix.setScale(if (rtl) -1f else 1f, 1f)
            matrix.postTranslate(front, 0f)
            gradient.setLocalMatrix(matrix)
            ink.shader = gradient
            Color.WHITE
        }
        ink.color = color
        ink.alpha = (Color.alpha(color) * row.opacity).roundToInt()
        layout.draw(canvas)
        canvas.restoreToCount(save)
        ink.style = Paint.Style.FILL
        if (needFade) {
            if (fadeLeft) {
                fadePaint.shader = leftFadeShader
                canvas.drawRect(0f, 0f, fadeWidth, height.toFloat(), fadePaint)
            }
            if (fadeRight) {
                fadeMatrix.setTranslate(width - fadeWidth, 0f)
                rightFadeShader.setLocalMatrix(fadeMatrix)
                fadePaint.shader = rightFadeShader
                canvas.drawRect(width - fadeWidth, 0f, width.toFloat(), height.toFloat(), fadePaint)
            }
            fadePaint.shader = null
            canvas.restoreToCount(layerSave)
        }
        ink.shader = null
        ink.alpha = 255
        ink.isFakeBoldText = false
        ink.clearShadowLayer()
    }

    override fun onDetachedFromWindow() {
        roll.cancel()
        applyRoll(1f)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val PREVIEW_ALPHA = 0.66f
        const val PREVIEW_SCALE = 0.84f
        const val OUTGOING_SCALE = 0.90f
        const val EDGE_TRAVEL = 0.38f
    }
}
