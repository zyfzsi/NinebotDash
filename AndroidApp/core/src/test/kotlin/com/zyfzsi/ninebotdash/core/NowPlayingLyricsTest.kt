// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.core

import com.zyfzsi.ninebotdash.core.telemetry.LrcParser
import com.zyfzsi.ninebotdash.core.telemetry.NowPlayingLyrics
import com.zyfzsi.ninebotdash.core.telemetry.NowPlayingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingLyricsTest {
    private val sampleLrc = """
        [ti:零距离的思念]
        [ar:TINY7]
        [al:Chose one me]
        [offset:0]
        [00:21.99]让情歌在零点转
        [00:24.99]这世界因为你变温暖
        [00:27.84]不停下零距离的思念
        [00:31.50][00:35.50]再见
    """.trimIndent()

    @Test
    fun parsesTimestampsMetadataAndMultipleTags() {
        val lines = LrcParser.parse(sampleLrc)
        assertEquals(5, lines.size)
        assertEquals("让情歌在零点转", lines[0].text)
        assertEquals(21.99, lines[0].startSec, 1e-6)
        assertEquals(24.99, lines[1].startSec, 1e-6)
        assertEquals("再见", lines[3].text)
        assertEquals(31.50, lines[3].startSec, 1e-6)
        assertEquals(35.50, lines[4].startSec, 1e-6)
    }

    @Test
    fun ignoresEmptyAndSymbolLinesAndHandlesOffset() {
        val raw = "[offset:500]\n[00:01.00]\n[00:02.00]♪\n[00:03.00]  你好  \n[00:04.000]世界"
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        // offset +500ms shifts lyrics earlier by 0.5s
        assertEquals(2.5, lines[0].startSec, 1e-6)
        assertEquals("你好", lines[0].text)
        assertEquals(3.5, lines[1].startSec, 1e-6)
        assertEquals("世界", lines[1].text)
    }

    @Test
    fun splitsCjkAndSurrogatePairsPerCharacter() {
        val chars = NowPlayingLyrics.splitChars("零距离 A🎵")
        assertEquals(listOf("零", "距", "离", " ", "A", "🎵"), chars)
        assertEquals(1.0, NowPlayingLyrics.advanceEm("零"), 1e-9)
        assertTrue(NowPlayingLyrics.advanceEm("i") < 0.4)
        assertTrue(NowPlayingLyrics.advanceEm("m") > 0.8)
    }

    @Test
    fun appliesActiveLineRevealAndPreviousLastChar() {
        val lines = LrcParser.parse(sampleLrc)
        val base = NowPlayingState(hasMedia = true, title = "零距离的思念", artist = "TINY7")

        // Before first line: no active line.
        val before = NowPlayingLyrics.applyLyrics(base, lines, 10.0)
        assertTrue(before.hasLyrics)
        assertEquals(-1, before.lyricIndex)
        assertEquals(0, before.lyricCharCount)

        // Halfway through line 2 ("这世界因为你变温暖", 9 chars, next starts 27.84 -> gap 2.85, natural 3.25 => dur 2.77).
        val mid = NowPlayingLyrics.applyLyrics(base, lines, 24.99 + 1.0)
        assertEquals(1, mid.lyricIndex)
        assertEquals("这世界因为你变温暖", mid.lyricLine)
        assertEquals(9, mid.lyricCharCount)
        assertEquals("转", mid.lyricPrevChar)
        assertTrue(mid.lyricReveal > 0.0 && mid.lyricReveal < 9.0)
        assertFalse(mid.lyricDone)
        assertEquals(mid.lyricReveal / 9.0, mid.lyricLineProgress, 1e-9)

        // Past line duration -> done, reveal clamps at char count.
        val done = NowPlayingLyrics.applyLyrics(base, lines, 24.99 + 2.80)
        assertTrue(done.lyricDone)
        assertEquals(9.0, done.lyricReveal, 1e-6)
        assertEquals(1.0, done.lyricLineProgress, 1e-6)

        // Next line starts -> previous last char is "暖".
        val next = NowPlayingLyrics.applyLyrics(base, lines, 28.0)
        assertEquals(2, next.lyricIndex)
        assertEquals("暖", next.lyricPrevChar)
    }

    @Test
    fun noLyricsDegradesCleanly() {
        val base = NowPlayingState(hasMedia = true, title = "无名曲")
        val stripped = NowPlayingLyrics.applyLyrics(base, emptyList(), 12.0)
        assertFalse(stripped.hasLyrics)
        assertEquals(-1, stripped.lyricIndex)
        assertEquals(0, stripped.lyricCharCount)
        assertEquals("", stripped.lyricPrevChar)
        assertEquals(0, stripped.lyricLineCount)
    }
}
