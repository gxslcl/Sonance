package com.sonance.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SidecarAssetResolverTest {

    @Test
    fun `three separate files in same folder match even when cover and lyric names differ`() {
        val candidates = listOf("01. Track One.flac", "artwork_hires.png", "song_words.lrc")
        assertEquals(
            "artwork_hires.png",
            SidecarAssetResolver.selectBestSidecarCover(
                audioBaseName = "01. Track One",
                songTitle = "Track One",
                candidates = candidates,
                audioCountInFolder = 1
            )
        )
        assertEquals(
            "song_words.lrc",
            SidecarAssetResolver.selectBestSidecarLyric(
                audioBaseName = "01. Track One",
                songTitle = "Track One",
                candidates = candidates,
                audioCountInFolder = 1
            )
        )
    }

    @Test
    fun `multi-song folder prefers exact stem or standard cover name and does not mismatch random files`() {
        val candidates = listOf(
            "SongA.flac", "SongB.flac",
            "SongA.lrc", "cover.jpg", "random.jpg", "other.lrc"
        )
        assertEquals(
            "cover.jpg",
            SidecarAssetResolver.selectBestSidecarCover("SongA", "Song A", candidates, audioCountInFolder = 2)
        )
        assertEquals(
            "SongA.lrc",
            SidecarAssetResolver.selectBestSidecarLyric("SongA", "Song A", candidates, audioCountInFolder = 2)
        )
        assertNull(
            SidecarAssetResolver.selectBestSidecarLyric("SongB", "Song B", candidates, audioCountInFolder = 2)
        )
    }

    @Test
    fun `matches same-folder artist-title and track-numbered lrc variants`() {
        val candidates = listOf(
            "陈慧娴 - 千千阙歌.mp3",
            "陈慧娴 - 千千阙歌.lrc",
            "其他歌曲.mp3",
            "其他歌曲.lrc"
        )
        assertEquals(
            "陈慧娴 - 千千阙歌.lrc",
            SidecarAssetResolver.selectBestSidecarLyric(
                audioBaseName = "陈慧娴 - 千千阙歌",
                songTitle = "千千阙歌",
                candidates = candidates,
                audioCountInFolder = 2,
                songArtist = "陈慧娴"
            )
        )
        assertEquals(
            "陈慧娴 - 千千阙歌.lrc",
            SidecarAssetResolver.selectBestSidecarLyric(
                audioBaseName = "01. 陈慧娴 - 千千阙歌",
                songTitle = "千千阙歌",
                candidates = candidates,
                audioCountInFolder = 2,
                songArtist = "陈慧娴"
            )
        )
    }

    @Test
    fun `maps physical paths to external storage SAF document ids accurately`() {
        assertEquals(
            "primary:音乐/陈慧娴 - 千千阙歌.mp3",
            SidecarAssetResolver.physicalPathToExternalDocId("/storage/emulated/0/音乐/陈慧娴 - 千千阙歌.mp3")
        )
        assertEquals(
            "primary:音乐",
            SidecarAssetResolver.parentDocumentIdOf("primary:音乐/陈慧娴 - 千千阙歌.mp3")
        )
        assertEquals(
            true,
            SidecarAssetResolver.isDocUnderTree("primary:音乐/怀旧", "primary:音乐")
        )
        assertEquals(
            false,
            SidecarAssetResolver.isDocUnderTree("primary:音乐2", "primary:音乐")
        )
    }
}
