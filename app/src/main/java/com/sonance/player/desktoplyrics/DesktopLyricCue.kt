package com.sonance.player.desktoplyrics

import com.sonance.player.data.LyricLine
import com.sonance.player.data.indexAt

internal data class DesktopLyricCue(val timeMs: Long, val end: Int)

/** Match against the displayed text, including untimed spaces between TTML spans. */
internal fun desktopLyricCues(line: LyricLine): List<DesktopLyricCue> {
    val segments = line.segments ?: return emptyList()
    val cues = ArrayList<DesktopLyricCue>(segments.size)
    var end = 0
    for (segment in segments) {
        val word = segment.text.trim()
        if (word.isEmpty()) continue
        val start = line.text.indexOf(word, end)
        if (start < 0 || segment.timeMs < (cues.lastOrNull()?.timeMs ?: Long.MIN_VALUE)) return emptyList()
        end = start + word.length
        cues.add(DesktopLyricCue(segment.timeMs, end))
    }
    return cues
}

/** Each knot is the text boundary reached at that time, rather than an instantaneous colour change. */
internal fun desktopSweepKnots(line: LyricLine, nextStartMs: Long?): List<DesktopLyricCue> {
    val words = desktopLyricCues(line)
    if (words.isEmpty()) {
        val maxSingDuration = (line.text.length * 360L).coerceIn(1800L, 7500L)
        val latestEnd = line.timeMs + maxSingDuration
        val end = if (nextStartMs == null) latestEnd else {
            minOf(nextStartMs, latestEnd).coerceAtLeast(minOf(nextStartMs, line.timeMs + 400L))
        }
        return listOf(DesktopLyricCue(line.timeMs, 0), DesktopLyricCue(end, line.text.length))
    }
    val knots = ArrayList<DesktopLyricCue>(words.size + 1)
    var previousEnd = 0
    for (word in words) {
        val start = word.timeMs.coerceAtLeast(line.timeMs)
        if (start != knots.lastOrNull()?.timeMs) knots.add(DesktopLyricCue(start, previousEnd))
        previousEnd = word.end
    }
    val lastStart = knots.last().timeMs
    // LRC records onsets. A final syllable should resolve before a long instrumental gap.
    val tail = minOf(nextStartMs ?: Long.MAX_VALUE, lastStart + 650L).coerceAtLeast(lastStart + 1)
    knots.add(DesktopLyricCue(tail, line.text.length))
    return knots
}

/**
 * 桌面歌词展示行下标：本句最后一个字扫完并经过极短自然余韵（120ms）后，
 * 只要存在下一句即提前切入下一句（以未唱态在主行待命），不再傻等到下句开头才翻页。
 */
internal fun desktopDisplayIndex(lines: List<LyricLine>, positionMs: Long): Int {
    val base = lines.indexAt(positionMs)
    if (base !in lines.indices || base + 1 >= lines.size) return base
    val line = lines[base]
    val next = lines[base + 1]
    val finishMs = desktopSweepKnots(line, next.timeMs).lastOrNull()?.timeMs ?: return base
    val advanceAt = minOf(next.timeMs, finishMs + EARLY_ADVANCE_GRACE_MS)
    return if (positionMs >= advanceAt) base + 1 else base
}

internal const val EARLY_ADVANCE_GRACE_MS = 120L
