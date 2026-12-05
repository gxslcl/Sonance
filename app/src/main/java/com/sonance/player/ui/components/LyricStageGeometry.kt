package com.sonance.player.ui.components

import com.sonance.player.data.LyricStyle
import kotlin.math.abs
import kotlin.math.pow

/** Pure stage geometry. Distances use pixels; unit is the prototype's viewport scale. */
internal data class LyricStagePose(
    val x: Float,
    val y: Float,
    val scale: Float,
    val opacity: Float,
    val blur: Float,
    val rotationZ: Float = 0f,
    val rotationX: Float = 0f,
    val emphasis: Float = 0f
)

internal fun lyricStagePose(
    style: LyricStyle,
    diff: Float,
    distance: Float,
    unit: Float,
    index: Int
): LyricStagePose {
    val a = abs(diff)
    val t = (1f - a).coerceIn(0f, 1f)
    val emphasis = t * t * (3f - 2f * t)
    // A fourth, invisible row is retained during transitions to avoid edge popping.
    val edge = (4f - a).coerceIn(0f, 1f)
    return when (style) {
        LyricStyle.VINYL -> LyricStagePose(
            x = -a.pow(1.45f) * 9.5f * unit,
            y = distance,
            scale = 0.80f + 0.20f * emphasis,
            opacity = ((0.68f - a * 0.22f).coerceAtLeast(0.12f) + 0.32f * emphasis) * edge,
            blur = if (a > 1.35f) ((a - 1.35f) * 1.15f).coerceAtMost(3.2f) * unit else 0f,
            rotationZ = diff * 10.5f,
            emphasis = emphasis
        )
        LyricStyle.POSTER_WAVE -> LyricStagePose(
            x = 0f,
            y = distance,
            // 潮流海报 2x 级视觉反差：当前句 1.0，普通句收束至 0.56..0.64
            scale = (0.56f + 0.44f * emphasis) * (1f - (a - 1f).coerceAtLeast(0f) * 0.05f).coerceAtLeast(0.84f),
            opacity = ((if (diff < 0f) 0.44f else 0.66f) - a * 0.17f).coerceAtLeast(0.12f) * edge + 0.34f * emphasis,
            blur = (if (diff < 0f) a * 1.35f else (a - 1f).coerceAtLeast(0f) * 1.15f).coerceAtMost(4.5f) * unit,
            emphasis = emphasis
        )
        LyricStyle.CRYSTAL_VINYL -> LyricStagePose(
            x = 0f,
            y = distance,
            scale = (0.64f + 0.36f * emphasis) * (1f - (a - 1f).coerceAtLeast(0f) * 0.05f).coerceAtLeast(0.84f),
            opacity = ((if (diff < 0f) 0.46f else 0.68f) - a * 0.19f).coerceAtLeast(0.12f) * edge + 0.32f * emphasis,
            blur = (if (a > 1.2f) (a - 1.2f) * 1.2f else 0f).coerceAtMost(4.0f) * unit,
            emphasis = emphasis
        )
        LyricStyle.MIRROR_LAKE -> {
            val z = if (a < 0.001f) 24f else -a * 88f
            val perspective = 760f / (760f - z)
            LyricStagePose(
                x = 0f,
                y = distance * perspective * 0.92f,
                scale = (0.68f + 0.32f * emphasis) * perspective,
                opacity = ((0.64f - a * 0.21f).coerceAtLeast(0.08f) * (1f - emphasis) + emphasis) * edge,
                blur = (a * 1.15f).coerceAtMost(4.2f) * unit,
                rotationX = (-diff * 6f).coerceIn(-18f, 18f),
                emphasis = emphasis
            )
        }
        LyricStyle.CLASSIC, LyricStyle.VERTICAL, LyricStyle.INK_SCROLL ->
            LyricStagePose(0f, distance, 1f, 1f, 0f, emphasis = emphasis)
    }
}

/** Interpolating a cumulative height table keeps multiline originals/translations apart. */
internal fun lyricStageCenters(heights: List<Float>, minimumSlot: Float, gap: Float): List<Float> {
    if (heights.isEmpty()) return emptyList()
    val centers = ArrayList<Float>(heights.size)
    centers.add(0f)
    for (i in 1 until heights.size) {
        centers.add(centers.last() + maxOf(minimumSlot, (heights[i - 1] + heights[i]) / 2f + gap))
    }
    return centers
}

internal fun lyricStageAnchor(centers: List<Float>, anchor: Float): Float {
    if (centers.isEmpty()) return 0f
    val bounded = anchor.coerceIn(0f, centers.lastIndex.toFloat())
    val i = bounded.toInt()
    val fraction = bounded - i
    return centers[i] + ((centers.getOrNull(i + 1) ?: centers[i]) - centers[i]) * fraction
}

/**
 * [lyricStageAnchor] 的反函数：给一个纵向位置，返回对应的（小数）行号。
 *
 * 手动滚动的核心：手指位移是像素，舞台位置是行号。用这张累计高度表做反查，
 * 可以让内容**严格跟手** —— 即使每行高度不同（长句折行、带翻译），
 * 也不会出现"有的行滑得飞快、有的行滑不动"。
 *
 * 位置超出首尾时夹到有效范围，保证滚动不会把歌词甩出边界。
 */
internal fun lyricIndexAtCenter(centers: List<Float>, y: Float): Float {
    if (centers.isEmpty()) return 0f
    if (centers.size == 1) return 0f
    if (y <= centers.first()) return 0f
    if (y >= centers.last()) return centers.lastIndex.toFloat()

    var lo = 0
    var hi = centers.lastIndex
    while (lo + 1 < hi) {
        val mid = (lo + hi) ushr 1
        if (centers[mid] <= y) lo = mid else hi = mid
    }
    val span = centers[hi] - centers[lo]
    if (span <= 0f) return lo.toFloat()
    return lo + ((y - centers[lo]) / span).coerceIn(0f, 1f)
}

internal fun lyricLineProgress(startMs: Long, nextMs: Long?, durationMs: Long, positionMs: Long): Float {
    // The last line uses the real track end, not the prototype's fixed 3.2-second timer.
    val end = nextMs?.takeIf { it > startMs } ?: durationMs
    if (end <= startMs) return 0f // Unknown duration: do not invent a fake full progress bar.
    return ((positionMs - startMs).toDouble() / (end - startMs)).toFloat().coerceIn(0f, 1f)
}

/** Find the next distinct timestamp in a sorted timeline, including duet/same-time rows. */
internal fun lyricNextTimes(times: List<Long>): List<Long?> {
    val out = MutableList<Long?>(times.size) { null }
    var next: Long? = null
    for (i in times.lastIndex downTo 0) {
        if (i < times.lastIndex && times[i + 1] > times[i]) next = times[i + 1]
        out[i] = next
    }
    return out
}
