// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.media

import android.content.Context
import com.zyfzsi.ninebotdash.core.telemetry.LrcParser
import com.zyfzsi.ninebotdash.core.telemetry.LyricLine
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Fetches line-synced LRC lyrics for the current track from the public LRCLIB database
 * (https://lrclib.net, no API key required) and caches them on disk.
 *
 * All calls are blocking; run them on an IO thread. Any failure degrades cleanly to an empty list.
 */
object LyricsRepository {
    private const val USER_AGENT = "Likeusic/1.0 (NinebotDash; https://github.com/wsxlma)"
    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 6000
    private const val MAX_CACHE_FILES = 96
    private val failedKeys = HashSet<String>()

    fun load(ctx: Context, title: String, artist: String, durationSec: Double, trackKey: String): List<LyricLine> {
        if (title.isBlank() || trackKey.isBlank()) return emptyList()
        synchronized(failedKeys) { if (failedKeys.contains(trackKey)) return emptyList() }
        val dir = File(ctx.filesDir, "nowplaying_lyrics")
        val file = File(dir, sha1(trackKey) + ".lrc")
        if (file.isFile) {
            val cached = runCatching { LrcParser.parse(file.readText()) }.getOrDefault(emptyList())
            if (cached.isNotEmpty()) return cached
        }
        val raw = runCatching { fetchFromLrclib(title, artist, durationSec) }.getOrNull()
        if (raw.isNullOrBlank()) {
            synchronized(failedKeys) { failedKeys.add(trackKey) }
            return emptyList()
        }
        val lines = LrcParser.parse(raw)
        if (lines.isEmpty()) {
            synchronized(failedKeys) { failedKeys.add(trackKey) }
            return emptyList()
        }
        runCatching {
            dir.mkdirs()
            file.writeText(raw)
            prune(dir)
        }
        return lines
    }

    private fun fetchFromLrclib(title: String, artist: String, durationSec: Double): String? {
        val artists = LinkedHashSet<String>()
        val primary = artist.trim()
        if (primary.isNotEmpty()) {
            artists.add(primary)
            for (sep in listOf("/", "、", "&", ",", "feat.", "feat", "×", "x ")) {
                val head = primary.substringBefore(sep).trim()
                if (head.isNotEmpty() && head != primary) artists.add(head)
            }
        }
        for (a in artists) {
            val q = buildString {
                append("https://lrclib.net/api/search?track_name=")
                append(enc(title))
                if (a.isNotEmpty()) {
                    append("&artist_name=")
                    append(enc(a))
                }
            }
            val body = httpGet(q) ?: continue
            pickBestSyncedLyrics(body, durationSec)?.let { return it }
        }
        return null
    }

    private fun pickBestSyncedLyrics(body: String, durationSec: Double): String? {
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return null
        var best: String? = null
        var bestScore = Double.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val synced = o.optString("syncedLyrics", "")
            if (synced.isBlank()) continue
            val d = o.optDouble("duration", Double.NaN)
            val diff = if (d.isNaN() || durationSec <= 0.0) 0.0 else kotlin.math.abs(d - durationSec)
            if (diff > 12.0) continue
            if (diff < bestScore) {
                bestScore = diff
                best = synced
            }
        }
        return best
    }

    private fun httpGet(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun sha1(text: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        return md.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun prune(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: return
        if (files.size <= MAX_CACHE_FILES) return
        for (f in files.drop(MAX_CACHE_FILES)) runCatching { f.delete() }
    }
}
