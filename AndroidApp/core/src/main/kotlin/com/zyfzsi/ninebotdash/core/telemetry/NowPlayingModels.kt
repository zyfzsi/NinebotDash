// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.core.telemetry

/**
 * Host-side "now playing" snapshot for music-focused themes (e.g. Likeusic).
 *
 * Sources: Android media-session bridge (notification-listener permission) + LRCLIB / local LRC cache.
 * The theme sandbox only receives this plain data; it never touches the network or notification APIs.
 *
 * Lyric fields are pre-computed by [NowPlayingLyrics.applyLyrics] so that a theme can drive its
 * per-character kinetic typography without string slicing support:
 *  - [lyricChars] / [lyricAdv]  : the active line split into characters and their advance widths (em units)
 *  - [lyricReveal]              : how many characters have been "sung" so far (fractional, 0..lyricCharCount)
 *  - [lyricPrevChar]            : last character of the previous line (rendered as the big dark echo)
 *  - [lyricElapsed] / [lyricDuration] / [lyricDone] : timing for pop / fade animations
 */
data class NowPlayingState(
    val hasMedia: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val source: String = "",
    val isPlaying: Boolean = false,
    val durationSec: Double = 0.0,
    val positionSec: Double = 0.0,
    val trackKey: String = "",
    val hasArtwork: Boolean = false,
    val artworkRevision: Int = 0,
    val hasLyrics: Boolean = false,
    val lyricIndex: Int = -1,
    val lyricLine: String = "",
    val lyricChars: List<String> = emptyList(),
    val lyricAdv: List<Double> = emptyList(),
    val lyricPrevChar: String = "",
    val lyricCharCount: Int = 0,
    val lyricReveal: Double = 0.0,
    val lyricLineProgress: Double = 0.0,
    val lyricElapsed: Double = 0.0,
    val lyricDuration: Double = 0.0,
    val lyricDone: Boolean = false,
    val lyricLineCount: Int = 0
)

/** One time-tagged lyric line parsed from LRC. */
data class LyricLine(val startSec: Double, val text: String)

/** Parser for standard LRC (line-synced) lyrics as returned by LRCLIB `syncedLyrics`. */
object LrcParser {
    private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val META_TAG = Regex("""^\[([a-zA-Z#]+):(.*)]$""")

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        var offsetMs = 0.0
        val out = ArrayList<LyricLine>()
        for (rawLine in raw.split('\n', '\r')) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val meta = META_TAG.find(line)
            if (meta != null && TIME_TAG.find(line) == null) {
                if (meta.groupValues[1].equals("offset", ignoreCase = true)) {
                    offsetMs = meta.groupValues[2].trim().toDoubleOrNull() ?: 0.0
                }
                continue
            }
            val times = ArrayList<Double>()
            for (m in TIME_TAG.findAll(line)) {
                val mm = m.groupValues[1].toDoubleOrNull() ?: continue
                val ss = m.groupValues[2].toDoubleOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val frac = when (fracRaw.length) {
                    0 -> 0.0
                    1 -> (fracRaw.toDoubleOrNull() ?: 0.0) / 10.0
                    2 -> (fracRaw.toDoubleOrNull() ?: 0.0) / 100.0
                    else -> (fracRaw.take(3).toDoubleOrNull() ?: 0.0) / 1000.0
                }
                times.add(mm * 60.0 + ss + frac)
            }
            if (times.isEmpty()) continue
            var text = TIME_TAG.replace(line, "").trim()
            text = text.replace(Regex("""\s+"""), " ")
            if (text.isEmpty() || text == "♪" || text == "..." || text == "…") continue
            for (t in times) {
                val sec = maxOf(0.0, t - offsetMs / 1000.0)
                out.add(LyricLine(sec, text))
            }
        }
        out.sortBy { it.startSec }
        // Drop exact duplicates that sometimes appear in multi-tag lines.
        val dedup = ArrayList<LyricLine>(out.size)
        for (l in out) {
            if (dedup.isNotEmpty() && kotlin.math.abs(dedup.last().startSec - l.startSec) < 0.005 && dedup.last().text == l.text) continue
            dedup.add(l)
        }
        return dedup
    }
}

/** Presentation helper that turns (LRC lines, playback position) into [NowPlayingState] lyric fields. */
object NowPlayingLyrics {
    private const val SEC_PER_CHAR = 0.30
    private const val LINE_BASE_SEC = 0.55
    private const val MIN_LINE_SEC = 0.85
    private const val MAX_LINE_SEC = 8.0

    /** Splits a lyric line into user-perceived characters (code points) so the theme can draw per-char. */
    fun splitChars(line: String): List<String> {
        if (line.isEmpty()) return emptyList()
        val out = ArrayList<String>(line.length)
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val n = Character.charCount(cp)
            out.add(line.substring(i, i + n))
            i += n
        }
        return out
    }

    /** Advance width in em units for a single character, tuned for mixed CJK / Latin lyric lines. */
    fun advanceEm(ch: String): Double {
        if (ch.isEmpty()) return 0.0
        val cp = ch.codePointAt(0)
        if (cp == ' '.code) return 0.34
        if (cp < 0x80) {
            return when (val c = cp.toChar()) {
                'i', 'l', 'I', 'j', '!', '.', ',', ':', ';', '\'', '|' -> 0.30
                'f', 't', 'r', '(', ')', '[', ']', '-', '"' -> 0.38
                'm', 'w', 'M', 'W', '@' -> 0.86
                else -> if (c.isUpperCase()) 0.64 else 0.56
            }
        }
        // CJK ideographs, kana, fullwidth forms and CJK punctuation are square.
        if (cp in 0x3000..0x303F || cp in 0x3040..0x30FF || cp in 0x3400..0x4DBF ||
            cp in 0x4E00..0x9FFF || cp in 0xAC00..0xD7AF || cp in 0xFF00..0xFFEF
        ) {
            return 1.0
        }
        return 0.72
    }

    private fun effectiveDuration(startSec: Double, nextStartSec: Double?, charCount: Int): Double {
        val natural = SEC_PER_CHAR * charCount + LINE_BASE_SEC
        val gap = if (nextStartSec != null) nextStartSec - startSec - 0.08 else Double.MAX_VALUE
        return maxOf(MIN_LINE_SEC, minOf(MAX_LINE_SEC, minOf(gap, natural)))
    }

    /** Clears all lyric fields (keeps media metadata) — used when a track has no synced lyrics. */
    fun stripLyrics(state: NowPlayingState, lineCount: Int = 0): NowPlayingState = state.copy(
        hasLyrics = lineCount > 0,
        lyricIndex = -1,
        lyricLine = "",
        lyricChars = emptyList(),
        lyricAdv = emptyList(),
        lyricPrevChar = "",
        lyricCharCount = 0,
        lyricReveal = 0.0,
        lyricLineProgress = 0.0,
        lyricElapsed = 0.0,
        lyricDuration = 0.0,
        lyricDone = false,
        lyricLineCount = lineCount
    )

    /** Computes the active lyric line + reveal progress for [positionSec] and fills them into [state]. */
    fun applyLyrics(state: NowPlayingState, lines: List<LyricLine>, positionSec: Double): NowPlayingState {
        if (lines.isEmpty()) return stripLyrics(state, 0)
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].startSec <= positionSec + 0.001) idx = i else break
        }
        if (idx < 0) return stripLyrics(state, lines.size)
        val cur = lines[idx]
        val nextStart = if (idx + 1 < lines.size) lines[idx + 1].startSec else null
        val chars = splitChars(cur.text)
        if (chars.isEmpty()) return stripLyrics(state, lines.size)
        val adv = chars.map { advanceEm(it) }
        val dur = effectiveDuration(cur.startSec, nextStart, chars.size)
        val elapsed = maxOf(0.0, positionSec - cur.startSec)
        val progress = (elapsed / dur).coerceIn(0.0, 1.0)
        val reveal = progress * chars.size
        val prevChar = if (idx > 0) {
            val prevChars = splitChars(lines[idx - 1].text)
            prevChars.lastOrNull() ?: ""
        } else ""
        return state.copy(
            hasLyrics = true,
            lyricIndex = idx,
            lyricLine = cur.text,
            lyricChars = chars,
            lyricAdv = adv,
            lyricPrevChar = prevChar,
            lyricCharCount = chars.size,
            lyricReveal = reveal,
            lyricLineProgress = progress,
            lyricElapsed = elapsed,
            lyricDuration = dur,
            lyricDone = elapsed >= dur,
            lyricLineCount = lines.size
        )
    }
}
