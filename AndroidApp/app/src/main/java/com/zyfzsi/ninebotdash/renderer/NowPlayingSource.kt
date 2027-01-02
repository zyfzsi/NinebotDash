// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.renderer

import android.graphics.Bitmap
import com.zyfzsi.ninebotdash.core.telemetry.NowPlayingState

/**
 * Host-side source of "now playing" media data injected into [com.zyfzsi.ninebotdash.core.telemetry.TelemetrySnapshot]
 * every frame (music-focused hot themes read it through `s.nowPlaying.*` and the reserved artwork sprite
 * `__now_playing_artwork`).
 */
interface NowPlayingSource {
    /** Current snapshot including extrapolated playback position and lyric reveal progress. */
    fun snapshot(): NowPlayingState

    /** Album artwork bitmap for the current track, or null when unavailable. */
    fun artwork(): Bitmap?
}
