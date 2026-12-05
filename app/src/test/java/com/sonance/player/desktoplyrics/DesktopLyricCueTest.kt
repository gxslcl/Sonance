package com.sonance.player.desktoplyrics

import com.sonance.player.data.LyricLine
import com.sonance.player.data.LyricSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLyricCueTest {
    @Test fun repeatedWordsAndUntimedSpacesUseDisplayedOffsets() {
        val line = LyricLine(100, "来 来 🎶", segments = listOf(
            LyricSegment(100, " 来"), LyricSegment(200, "来 "), LyricSegment(200, "🎶")
        ))
        assertEquals(listOf(DesktopLyricCue(100, 1), DesktopLyricCue(200, 3), DesktopLyricCue(200, 6)), desktopLyricCues(line))
    }

    @Test fun plainOrInconsistentTimingsFallBackToWholeLine() {
        val line = LyricLine(0, "夜色")
        assertTrue(desktopLyricCues(line).isEmpty())
        assertTrue(desktopLyricCues(line.copy(segments = listOf(LyricSegment(10, "月")))).isEmpty())
        assertTrue(desktopLyricCues(line.copy(segments = listOf(LyricSegment(20, "夜"), LyricSegment(10, "色")))).isEmpty())
    }

    @Test fun simultaneousSegmentsSweepTogetherWithoutJumpingAtTheTimestamp() {
        val line = LyricLine(100, "山水间", segments = listOf(
            LyricSegment(200, "山"), LyricSegment(200, "水"), LyricSegment(800, "间")
        ))
        assertEquals(
            listOf(DesktopLyricCue(200, 0), DesktopLyricCue(800, 2), DesktopLyricCue(1000, 3)),
            desktopSweepKnots(line, 1000)
        )
    }

    @Test fun desktopDisplayIndexAdvancesRightAfterLineFinishesSinging() {
        val lines = listOf(
            LyricLine(1000, "山间明月", segments = listOf(
                LyricSegment(1000, "山"),
                LyricSegment(1400, "间"),
                LyricSegment(1800, "明"),
                LyricSegment(2200, "月")
            )),
            LyricLine(6000, "江上清风")
        )
        assertEquals(0, desktopDisplayIndex(lines, 2800))
        assertEquals(0, desktopDisplayIndex(lines, 2900))
        assertEquals(1, desktopDisplayIndex(lines, 2970))
        assertEquals(1, desktopDisplayIndex(lines, 4500))
        assertEquals(1, desktopDisplayIndex(lines, 99999))
    }

    @Test fun ordinaryLrcSweepsAcrossTheIntervalBetweenLines() {
        assertEquals(
            listOf(DesktopLyricCue(1000, 0), DesktopLyricCue(2500, 4)),
            desktopSweepKnots(LyricLine(1000, "山间明月"), 2500)
        )
    }

    @Test fun ordinaryLrcCompletesBeforeALongInstrumentalGap() {
        val shortLine = LyricLine(1000, "山间明月")
        val longLine = LyricLine(1000, "晚风穿过长街吹过每一扇窗".repeat(3))

        assertEquals(2800L, desktopSweepKnots(shortLine, 12000L).last().timeMs)
        assertEquals(8500L, desktopSweepKnots(longLine, 12000L).last().timeMs)
        assertEquals(8500L, desktopSweepKnots(longLine, null).last().timeMs)
    }

    @Test fun ordinaryLrcRespectsTheNextLineEvenWhenItStartsWithin400Ms() {
        assertEquals(1250L, desktopSweepKnots(LyricLine(1000, "晚风"), 1250L).last().timeMs)
    }
}
