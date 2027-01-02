// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.media

import android.content.Context
import com.zyfzsi.ninebotdash.core.telemetry.LrcParser
import com.zyfzsi.ninebotdash.core.telemetry.LyricLine
import com.zyfzsi.ninebotdash.core.telemetry.TtmlParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Resolves line / word synced lyrics for the current track and caches them on disk.
 *
 * Provider order:
 *  1. AMLL TTML DB (https://api.amll.dev, open Apple-Music-style TTML with **native word-level timestamps**):
 *     search by song name + artist -> fetch the matched entry -> [TtmlParser].
 *  2. LRCLIB (https://lrclib.net, community line-synced LRC, no word timing): used when AMLL has no entry,
 *     parsed by [LrcParser] and presented with per-character interpolation.
 *  3. Nothing -> empty list, the theme hides its lyric block.
 *
 * All calls are blocking; run them on an IO thread. Any failure degrades cleanly to an empty list.
 */
object LyricsRepository {
    private const val USER_AGENT = "Likeusic/1.0 (NinebotDash; https://github.com/wsxlma)"
    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 6000
    private const val MAX_CACHE_FILES = 192
    private const val AMLL_SEARCH = "https://api.amll.dev/v1/lyrics/search"
    private const val AMLL_GET = "https://api.amll.dev/v1/lyrics/get"
    private const val LRCLIB_SEARCH = "https://lrclib.net/api/search"
    private val failedKeys = HashSet<String>()

    fun load(ctx: Context, title: String, artist: String, durationSec: Double, trackKey: String): List<LyricLine> {
        if (title.isBlank() || trackKey.isBlank()) return emptyList()
        synchronized(failedKeys) { if (failedKeys.contains(trackKey)) return emptyList() }
        val dir = File(ctx.filesDir, "nowplaying_lyrics")
        val base = sha1(trackKey)
        val ttmlFile = File(dir, "$base.ttml")
        val lrcFile = File(dir, "$base.lrc")
        if (ttmlFile.isFile) {
            val cached = runCatching { TtmlParser.parse(ttmlFile.readText()) }.getOrDefault(emptyList())
            if (cached.isNotEmpty()) return cached
        }
        if (lrcFile.isFile) {
            val cached = runCatching { LrcParser.parse(lrcFile.readText()) }.getOrDefault(emptyList())
            if (cached.isNotEmpty()) return cached
        }

        val ttml = runCatching { fetchAmllTtml(title, artist) }.getOrNull()
        if (!ttml.isNullOrBlank()) {
            val lines = runCatching { TtmlParser.parse(ttml) }.getOrDefault(emptyList())
            if (lines.isNotEmpty()) {
                runCatching {
                    dir.mkdirs()
                    ttmlFile.writeText(ttml)
                    prune(dir)
                }
                return lines
            }
        }

        val rawLrc = runCatching { fetchFromLrclib(title, artist, durationSec) }.getOrNull()
        if (!rawLrc.isNullOrBlank()) {
            val lines = runCatching { LrcParser.parse(rawLrc) }.getOrDefault(emptyList())
            if (lines.isNotEmpty()) {
                runCatching {
                    dir.mkdirs()
                    lrcFile.writeText(rawLrc)
                    prune(dir)
                }
                return lines
            }
        }

        synchronized(failedKeys) { failedKeys.add(trackKey) }
        return emptyList()
    }

    // ── AMLL TTML DB ────────────────────────────────────────────────────────

    private fun fetchAmllTtml(title: String, artist: String): String? {
        val artistTokens = artist.split('/', '、', '&', ',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        var items = amllSearch(buildMap {
            put("musicName", title)
            if (artist.isNotBlank()) put("artistName", artist)
            put("pageSize", "6")
        })
        if (items.isEmpty() && artistTokens.isNotEmpty()) {
            items = amllSearch(buildMap {
                put("musicName", title)
                put("artistName", artistTokens.first())
                put("pageSize", "6")
            })
        }
        if (items.isEmpty()) {
            items = amllSearch(buildMap {
                put("q", if (artist.isBlank()) title else "$title $artist")
                put("pageSize", "6")
            })
        }
        if (items.isEmpty()) return null
        val best = items.maxByOrNull { scoreAmllItem(it, title, artistTokens) } ?: return null
        if (scoreAmllItem(best, title, artistTokens) <= -100) return null
        val id = best.optString("id", "")
        if (id.isBlank()) return null
        val body = httpGet("$AMLL_GET?id=${enc(id)}") ?: return null
        val data = runCatching { JSONObject(body).optJSONObject("data") }.getOrNull() ?: return null
        val lyrics = data.optString("lyrics", "")
        if (lyrics.isBlank() || !lyrics.contains("<tt")) return null
        return lyrics
    }

    private fun amllSearch(params: Map<String, String>): List<JSONObject> {
        val q = params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val body = httpGet("$AMLL_SEARCH?$q") ?: return emptyList()
        val data = runCatching { JSONObject(body).optJSONObject("data") }.getOrNull() ?: return emptyList()
        val arr = data.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<JSONObject>(arr.length())
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(it) }
        return out
    }

    private fun scoreAmllItem(item: JSONObject, title: String, artistTokens: List<String>): Int {
        val norm = { s: String -> s.lowercase().replace(Regex("""\s+"""), " ").trim() }
        val wantTitle = norm(title)
        val names = stringList(item.optJSONArray("musicNames"))
        val artists = stringList(item.optJSONArray("artistNames"))
        var score = 0
        if (names.any { norm(it) == wantTitle }) score += 3
        else if (names.any { norm(it).contains(wantTitle) || wantTitle.contains(norm(it)) }) score += 1
        else score -= 100
        if (artistTokens.isNotEmpty()) {
            val itemArtists = artists.joinToString(" ").lowercase()
            if (artists.any { a -> artistTokens.any { t -> norm(a).contains(t) || t.contains(norm(a)) } }) score += 3
            else if (artistTokens.any { it.isNotBlank() && itemArtists.contains(it) }) score += 1
            else score -= 1
        }
        if (stringList(item.optJSONArray("ncmMusicIds")).isNotEmpty() || stringList(item.optJSONArray("qqMusicIds")).isNotEmpty()) score += 1
        return score
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optString(i, "")
            if (v.isNotBlank()) out.add(v)
        }
        return out
    }

    // ── LRCLIB (line-synced fallback) ───────────────────────────────────────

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
        if (artists.isEmpty()) artists.add("")
        for (a in artists) {
            val q = buildString {
                append("$LRCLIB_SEARCH?track_name=")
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
