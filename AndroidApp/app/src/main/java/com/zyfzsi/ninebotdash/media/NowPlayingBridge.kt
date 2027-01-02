// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import com.zyfzsi.ninebotdash.core.telemetry.LyricLine
import com.zyfzsi.ninebotdash.core.telemetry.NowPlayingLyrics
import com.zyfzsi.ninebotdash.core.telemetry.NowPlayingState
import com.zyfzsi.ninebotdash.renderer.NowPlayingSource
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Root-free "now playing" bridge for Android.
 *
 * Reads the active [MediaController] sessions exposed by [MediaSessionManager] (requires the user to grant
 * notification-listener access to [NowPlayingListenerService]), keeps metadata / playback position / artwork
 * up to date, and fetches line-synced lyrics from LRCLIB on a background thread.
 *
 * Themes never touch this class directly: [snapshot] is copied into the per-frame telemetry snapshot.
 */
class NowPlayingBridge private constructor(private val ctx: Context) : NowPlayingSource {
    companion object {
        @Volatile
        private var instance: NowPlayingBridge? = null

        fun get(ctx: Context): NowPlayingBridge =
            instance ?: synchronized(this) {
                instance ?: NowPlayingBridge(ctx.applicationContext).also { instance = it }
            }

        fun peek(): NowPlayingBridge? = instance

        fun isNotificationAccessGranted(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(
                ctx.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val cn = ComponentName(ctx, NowPlayingListenerService::class.java)
            val flat = cn.flattenToString()
            val short = cn.flattenToShortString()
            return enabled.split(':').any { it == flat || it == short || it == cn.packageName + "/" + cn.className }
        }

        fun openNotificationAccessSettings(ctx: Context) {
            runCatching {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
            }
        }
    }

    private class Meta(
        val title: String,
        val artist: String,
        val album: String,
        val source: String,
        val trackKey: String,
        val durationSec: Double
    )

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Likeusic-NowPlaying").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var meta: Meta? = null
    @Volatile private var baseState: NowPlayingState = NowPlayingState()
    @Volatile private var playing: Boolean = false
    @Volatile private var positionBaseMs: Long = 0L
    @Volatile private var positionBaseElapsed: Long = 0L
    @Volatile private var playbackSpeed: Float = 0f
    @Volatile private var artworkBitmap: Bitmap? = null
    @Volatile private var artworkRev: Int = 0
    @Volatile private var artworkKey: String = ""
    @Volatile private var lyricLines: List<LyricLine> = emptyList()
    @Volatile private var lyricKey: String = ""

    @Volatile var lastError: String? = null
        private set

    private var controller: MediaController? = null
    private var sessionsListenerRegistered = false

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            refreshFromController()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            refreshFromController()
        }

        override fun onSessionDestroyed() {
            refreshFromController()
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        pickController(controllers)
    }

    init {
        if (isNotificationAccessGranted(ctx)) {
            mainHandler.post { onListenerEvent() }
        }
    }

    /** Called by [NowPlayingListenerService] whenever notification access is connected or notifications change. */
    fun onListenerEvent() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { onListenerEvent() }
            return
        }
        if (!isNotificationAccessGranted(ctx)) return
        val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        val cn = ComponentName(ctx, NowPlayingListenerService::class.java)
        try {
            if (!sessionsListenerRegistered) {
                msm.addOnActiveSessionsChangedListener(sessionsListener, cn, mainHandler)
                sessionsListenerRegistered = true
            }
            pickController(msm.getActiveSessions(cn))
        } catch (e: SecurityException) {
            lastError = "未授权通知使用权"
        } catch (_: Throwable) {
        }
    }

    private fun pickController(controllers: List<MediaController>?) {
        val list = controllers.orEmpty()
        val chosen = list.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING && it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) != null
        } ?: list.firstOrNull {
            it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) != null
        }
        if (chosen !== controller) {
            runCatching { controller?.unregisterCallback(controllerCallback) }
            controller = chosen
            runCatching { chosen?.registerCallback(controllerCallback, mainHandler) }
        }
        refreshFromController()
    }

    private fun refreshFromController() {
        val c = controller
        val md = runCatching { c?.metadata }.getOrNull()
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        if (c == null || md == null || title.isEmpty()) {
            clear()
            return
        }
        val artist = (md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)).orEmpty().trim()
        val album = md.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty().trim()
        val durationMs = max(0L, md.getLong(MediaMetadata.METADATA_KEY_DURATION))
        val durationSec = durationMs / 1000.0
        val pkg = c.packageName.orEmpty()
        val source = appLabel(pkg)
        val ps = runCatching { c.playbackState }.getOrNull()
        val state = ps?.state ?: PlaybackState.STATE_NONE
        val isPlaying = state == PlaybackState.STATE_PLAYING
        val speed = if (isPlaying) {
            val s = ps?.playbackSpeed ?: 0f
            if (s > 0f) s else 1f
        } else 0f
        playing = isPlaying
        positionBaseMs = max(0L, ps?.position ?: 0L)
        positionBaseElapsed = SystemClock.elapsedRealtime()
        playbackSpeed = speed

        val key = "$title\u0001$artist\u0001${durationMs / 1000}"
        val prev = meta
        val newMeta = Meta(title, artist, album, source, key, durationSec)
        val trackChanged = prev == null || prev.trackKey != key
        meta = newMeta
        publishBase()
        if (trackChanged) {
            artworkKey = ""
            lyricLines = emptyList()
            lyricKey = ""
            artworkRev += 1
            val art = extractArtwork(md)
            io.execute { onTrackChanged(newMeta, art) }
        }
    }

    private fun clear() {
        controller?.let { runCatching { it.unregisterCallback(controllerCallback) } }
        controller = null
        playing = false
        playbackSpeed = 0f
        meta = null
        artworkBitmap = null
        artworkKey = ""
        lyricLines = emptyList()
        lyricKey = ""
        baseState = NowPlayingState()
    }

    private fun publishBase() {
        val m = meta
        baseState = if (m == null) NowPlayingState() else NowPlayingState(
            hasMedia = true,
            title = m.title,
            artist = m.artist,
            album = m.album,
            source = m.source,
            isPlaying = playing,
            durationSec = m.durationSec,
            positionSec = 0.0,
            trackKey = m.trackKey,
            hasArtwork = artworkBitmap != null,
            artworkRevision = artworkRev
        )
    }

    private fun onTrackChanged(m: Meta, art: Bitmap?) {
        val scaled = art?.let { downscale(it) }
        artworkBitmap = scaled
        publishBase()
        val lines = LyricsRepository.load(ctx, m.title, m.artist, m.durationSec, m.trackKey)
        if (meta?.trackKey == m.trackKey) {
            lyricLines = lines
            lyricKey = m.trackKey
        }
    }

    private fun extractArtwork(md: MediaMetadata): Bitmap? {
        val keys = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON
        )
        for (k in keys) {
            val b = runCatching { md.getBitmap(k) }.getOrNull()
            if (b != null && !b.isRecycled) return b
        }
        return null
    }

    private fun downscale(src: Bitmap): Bitmap {
        val maxSide = 320
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return src
        if (max(w, h) <= maxSide) return src
        val scale = maxSide.toFloat() / max(w, h)
        return runCatching {
            Bitmap.createScaledBitmap(src, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
        }.getOrDefault(src)
    }

    private fun appLabel(pkg: String): String {
        if (pkg.isEmpty()) return ""
        return runCatching {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    private fun currentPositionSec(durationSec: Double): Double {
        val elapsed = SystemClock.elapsedRealtime() - positionBaseElapsed
        val posMs = positionBaseMs + (elapsed * playbackSpeed).toLong()
        val sec = posMs / 1000.0
        return if (durationSec > 0.0) sec.coerceIn(0.0, durationSec) else sec.coerceAtLeast(0.0)
    }

    override fun snapshot(): NowPlayingState {
        val base = baseState
        if (!base.hasMedia) return base
        val pos = currentPositionSec(base.durationSec)
        val withPos = base.copy(positionSec = pos, isPlaying = playing)
        val lines = lyricLines
        return if (lines.isEmpty() || lyricKey != base.trackKey) {
            NowPlayingLyrics.stripLyrics(withPos, 0)
        } else {
            NowPlayingLyrics.applyLyrics(withPos, lines, pos)
        }
    }

    override fun artwork(): Bitmap? = artworkBitmap?.takeIf { !it.isRecycled }

    /** Short human-readable status for the settings sheet. */
    fun statusSummary(): String {
        if (!isNotificationAccessGranted(ctx)) return "未开启通知使用权"
        if (lastError != null) return lastError ?: "不可用"
        val base = baseState
        if (!base.hasMedia) return "已授权，等待音乐播放"
        val playingLabel = if (playing) "正在播放" else "已暂停"
        return "$playingLabel · ${base.title} — ${base.artist.ifEmpty { base.source }}"
    }
}
