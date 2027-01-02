// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash

import com.zyfzsi.ninebotdash.core.telemetry.NowPlayingState
import com.zyfzsi.ninebotdash.core.telemetry.TelemetrySnapshot
import com.zyfzsi.ninebotdash.renderer.hottheme.FluxHostBindings
import com.zyfzsi.ninebotdash.renderer.hottheme.FluxValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingBindingTest {
    @Test
    fun snapshotExposesNowPlayingObjectToFlux() {
        val np = NowPlayingState(
            hasMedia = true,
            title = "零距离的思念",
            artist = "TINY7",
            album = "Chose one me",
            source = "Apple Music",
            isPlaying = true,
            durationSec = 222.0,
            positionSec = 42.5,
            trackKey = "k1",
            hasArtwork = true,
            artworkRevision = 3,
            hasLyrics = true,
            lyricWordByWord = true,
            lyricIndex = 2,
            lyricLine = "这世界因为你变温暖",
            lyricChars = listOf("这", "世", "界", "因", "为", "你", "变", "温", "暖"),
            lyricAdv = List(9) { 1.0 },
            lyricPrevChar = "转",
            lyricCharCount = 9,
            lyricReveal = 4.5,
            lyricLineProgress = 0.5,
            lyricElapsed = 1.2,
            lyricDuration = 2.4,
            lyricDone = false,
            lyricLineCount = 20
        )
        val snapshot = TelemetrySnapshot(nowPlaying = np)
        val host = FluxHostBindings.getHostProperty(snapshot, "nowPlaying", 1)
        assertTrue(host is FluxValue.HostVal)
        val obj = (host as FluxValue.HostVal).obj

        assertEquals("零距离的思念", (FluxHostBindings.getHostProperty(obj, "title", 1) as FluxValue.StringVal).v)
        assertEquals("TINY7", (FluxHostBindings.getHostProperty(obj, "artist", 1) as FluxValue.StringVal).v)
        assertEquals(222.0, (FluxHostBindings.getHostProperty(obj, "durationSec", 1) as FluxValue.DoubleVal).v, 1e-9)
        assertEquals(2, (FluxHostBindings.getHostProperty(obj, "lyricIndex", 1) as FluxValue.IntVal).v)
        assertEquals(4.5, (FluxHostBindings.getHostProperty(obj, "lyricReveal", 1) as FluxValue.DoubleVal).v, 1e-9)
        assertFalse((FluxHostBindings.getHostProperty(obj, "lyricDone", 1) as FluxValue.BoolVal).v)
        assertTrue((FluxHostBindings.getHostProperty(obj, "lyricWordByWord", 1) as FluxValue.BoolVal).v)
        val chars = (FluxHostBindings.getHostProperty(obj, "lyricChars", 1) as FluxValue.ArrayVal).box.elements
        assertEquals(9, chars.size)
        assertEquals("暖", (chars[8] as FluxValue.StringVal).v)
        val adv = (FluxHostBindings.getHostProperty(obj, "lyricAdv", 1) as FluxValue.ArrayVal).box.elements
        assertEquals(9, adv.size)
        assertEquals(1.0, (adv[0] as FluxValue.DoubleVal).v, 1e-9)
    }

    @Test
    fun defaultSnapshotHasEmptyNowPlaying() {
        val snapshot = TelemetrySnapshot()
        val host = FluxHostBindings.getHostProperty(snapshot, "nowPlaying", 1) as FluxValue.HostVal
        assertFalse((FluxHostBindings.getHostProperty(host.obj, "hasMedia", 1) as FluxValue.BoolVal).v)
        assertFalse((FluxHostBindings.getHostProperty(host.obj, "hasLyrics", 1) as FluxValue.BoolVal).v)
        assertEquals(0, (FluxHostBindings.getHostProperty(host.obj, "lyricCharCount", 1) as FluxValue.IntVal).v)
    }
}
