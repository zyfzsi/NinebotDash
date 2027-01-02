// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.core.telemetry

/**
 * Host-side "now playing" snapshot for music-focused themes.
 *
 * Sources: Android media-session bridge (notification-listener permission) + lyric providers
 * (AMLL TTML DB word-synced TTML first, LRCLIB line-synced LRC fallback).
 * The theme sandbox only receives this plain data; it never touches the network or notification APIs.
 *
 * Lyric fields are pre-computed by [NowPlayingLyrics.applyLyrics] so that a theme can drive its
 * per-character kinetic typography without string slicing support:
 *  - [lyricChars] / [lyricAdv]  : the active line split into characters and their advance widths (em units)
 *  - [lyricReveal]              : how many characters have been "sung" so far (fractional, 0..lyricCharCount)
 *  - [lyricWordByWord]          : true when the timing comes from word-level TTML spans, false when interpolated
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
    val lyricWordByWord: Boolean = false,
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

/** One timed word / syllable inside a word-level lyric line. */
data class LyricWord(val text: String, val startSec: Double, val endSec: Double)

/** One timed lyric line; [words] is populated for word-level sources (TTML) and empty for line-only LRC. */
data class LyricLine(
    val startSec: Double,
    val text: String,
    val endSec: Double = 0.0,
    val words: List<LyricWord> = emptyList()
) {
    val isWordLevel: Boolean get() = words.isNotEmpty()
    val endOfLine: Double get() = maxOf(endSec, if (words.isNotEmpty()) words.maxOf { it.endSec } else 0.0)
}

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

/**
 * Parser for Apple Music style TTML as distributed by the AMLL TTML DB (`<p begin> <span begin end>字</span>…</p>`).
 * Background vocals (`ttm:role="x-bg"`) are dropped; plain text nodes between spans (spaces) are kept as zero-width
 * timed words so the rendered line keeps its spacing.
 */
object TtmlParser {
    private val P_BLOCK = Regex("""<p\b([^>]*)>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val SPAN_OPEN = Regex("""<span\b([^>]*)>""")
    private val SPAN_CLOSE = Regex("""</span\s*>""")
    private val ENTITY = Regex("""&(amp|lt|gt|quot|apos|#\d+|#x[0-9a-fA-F]+);""")

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank() || !raw.contains("<p")) return emptyList()
        val out = ArrayList<LyricLine>()
        for (m in P_BLOCK.findAll(raw)) {
            val attrs = m.groupValues[1]
            val body = m.groupValues[2]
            val begin = attrTime(attrs, "begin") ?: continue
            val end = attrTime(attrs, "end") ?: begin
            val words = parseBody(body, begin)
            val trimmed = trimWords(words)
            if (trimmed.isEmpty()) continue
            val text = trimmed.joinToString("") { it.text }.trim()
            if (text.isEmpty()) continue
            val lineEnd = maxOf(end, trimmed.maxOf { it.endSec })
            out.add(LyricLine(startSec = begin, text = text, endSec = lineEnd, words = trimmed))
        }
        out.sortBy { it.startSec }
        return out
    }

    private class Frame(val isBg: Boolean, val begin: Double, val end: Double, val text: StringBuilder = StringBuilder())

    private fun parseBody(body: String, fallbackBegin: Double): List<LyricWord> {
        val words = ArrayList<LyricWord>()
        val stack = ArrayList<Frame>()
        val top = StringBuilder()
        var i = 0
        fun flushTop() {
            if (top.isEmpty()) return
            val raw = top.toString()
            top.setLength(0)
            val collapsed = raw.replace(Regex("[ \\t\\r\\n]+"), " ")
            if (collapsed.isBlank()) {
                // Spacing between timed spans: zero-width word pinned to the previous word's end.
                val anchor = words.lastOrNull()?.endSec ?: fallbackBegin
                words.add(LyricWord(" ", anchor, anchor))
            } else {
                val anchor = words.lastOrNull()?.endSec ?: fallbackBegin
                words.add(LyricWord(collapsed.trim(), anchor, anchor))
            }
        }
        while (i < body.length) {
            val ch = body[i]
            if (ch == '<') {
                val rest = body.substring(i)
                val open = SPAN_OPEN.matchAt(rest, 0)
                if (open != null) {
                    flushTop()
                    val a = open.groupValues[1]
                    val isBg = a.contains("ttm:role=\"x-bg\"") || a.contains("ttm:role='x-bg'")
                    val parentBg = stack.lastOrNull()?.isBg == true
                    val b = attrTime(a, "begin") ?: fallbackBegin
                    val e = attrTime(a, "end") ?: b
                    stack.add(Frame(isBg || parentBg, b, e))
                    i += open.value.length
                    continue
                }
                val close = SPAN_CLOSE.matchAt(rest, 0)
                if (close != null) {
                    val frame = stack.removeLastOrNull()
                    if (frame != null && !frame.isBg) {
                        val rawText = decodeEntities(frame.text.toString()).trim()
                        if (rawText.isNotEmpty()) {
                            if (stack.lastOrNull()?.isBg == true) {
                                // nested inside a background frame: drop
                            } else if (stack.isNotEmpty()) {
                                stack.last().text.append(rawText)
                            } else {
                                words.add(LyricWord(rawText, frame.begin, frame.end))
                            }
                        }
                    }
                    i += close.value.length
                    continue
                }
                // Unknown tag (br, etc.): skip the tag itself.
                val gt = body.indexOf('>', i)
                i = if (gt >= 0) gt + 1 else body.length
                continue
            }
            // Plain text
            val nextTag = body.indexOf('<', i).let { if (it < 0) body.length else it }
            val textChunk = body.substring(i, nextTag)
            if (stack.isEmpty()) top.append(textChunk) else if (!stack.last().isBg) stack.last().text.append(textChunk)
            i = nextTag
        }
        flushTop()
        return words
    }

    private fun trimWords(words: List<LyricWord>): List<LyricWord> {
        var from = 0
        var to = words.size
        while (from < to && words[from].text.isBlank()) from++
        while (to > from && words[to - 1].text.isBlank()) to--
        if (from >= to) return emptyList()
        return words.subList(from, to).map { LyricWord(it.text, it.startSec, maxOf(it.endSec, it.startSec)) }
    }

    private fun attrTime(attrs: String, name: String): Double? {
        val m = Regex("""\b""" + name + """\s*=\s*"([^"]+)"""").find(attrs) ?: return null
        return parseTime(m.groupValues[1])
    }

    fun parseTime(value: String): Double? {
        val s = value.trim()
        if (s.isEmpty()) return null
        val parts = s.split(':')
        return try {
            when (parts.size) {
                1 -> s.toDoubleOrNull()
                2 -> parts[0].toDouble() * 60.0 + parts[1].toDouble()
                3 -> parts[0].toDouble() * 3600.0 + parts[1].toDouble() * 60.0 + parts[2].toDouble()
                else -> null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun decodeEntities(text: String): String =
        ENTITY.replace(text) { m ->
            when (val e = m.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                else -> if (e.startsWith("#x") || e.startsWith("#X")) {
                    e.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value
                } else {
                    e.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
                }
            }
        }
}

/** Presentation helper that turns (lyric lines, playback position) into [NowPlayingState] lyric fields. */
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
        lyricWordByWord = false,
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

    /** Expands timed words into per-character [start, end] spans proportionally to character advance widths. */
    private fun charSpans(chars: List<String>, words: List<LyricWord>): List<Pair<Double, Double>>? {
        val spans = ArrayList<Pair<Double, Double>>(chars.size)
        var ci = 0
        for (w in words) {
            val wChars = splitChars(w.text)
            val start = w.startSec
            val end = maxOf(w.endSec, w.startSec)
            val total = wChars.sumOf { advanceEm(it) }
            var acc = 0.0
            for (wc in wChars) {
                if (ci >= chars.size) return null
                if (chars[ci] != wc) return null
                val frac0 = if (total > 0.0) acc / total else 0.0
                acc += advanceEm(wc)
                val frac1 = if (total > 0.0) acc / total else 1.0
                spans.add(start + (end - start) * frac0 to start + (end - start) * frac1)
                ci++
            }
        }
        return if (ci == chars.size) spans else null
    }

    private fun revealedAmount(pos: Double, spans: List<Pair<Double, Double>>): Double {
        var sum = 0.0
        for ((s, e) in spans) {
            sum += when {
                pos <= s -> 0.0
                pos >= e -> 1.0
                e - s <= 1e-6 -> 1.0
                else -> (pos - s) / (e - s)
            }
        }
        return sum
    }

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
        val wordSpans = if (cur.isWordLevel) charSpans(chars, cur.words) else null
        val wordLevel = wordSpans != null
        val elapsed = maxOf(0.0, positionSec - cur.startSec)
        val duration: Double
        val reveal: Double
        val progress: Double
        if (wordLevel) {
            val endOfLine = cur.endOfLine.takeIf { it > cur.startSec }
                ?: (cur.startSec + effectiveDuration(cur.startSec, nextStart, chars.size))
            duration = maxOf(0.05, endOfLine - cur.startSec)
            progress = (elapsed / duration).coerceIn(0.0, 1.0)
            reveal = if (positionSec >= endOfLine) chars.size.toDouble()
            else revealedAmount(positionSec, wordSpans!!).coerceIn(0.0, chars.size.toDouble())
        } else {
            duration = effectiveDuration(cur.startSec, nextStart, chars.size)
            progress = (elapsed / duration).coerceIn(0.0, 1.0)
            reveal = progress * chars.size
        }
        val prevChar = if (idx > 0) {
            val prevChars = splitChars(lines[idx - 1].text)
            prevChars.lastOrNull() ?: ""
        } else ""
        return state.copy(
            hasLyrics = true,
            lyricWordByWord = wordLevel,
            lyricIndex = idx,
            lyricLine = cur.text,
            lyricChars = chars,
            lyricAdv = adv,
            lyricPrevChar = prevChar,
            lyricCharCount = chars.size,
            lyricReveal = reveal,
            lyricLineProgress = progress,
            lyricElapsed = elapsed,
            lyricDuration = duration,
            lyricDone = elapsed >= duration,
            lyricLineCount = lines.size
        )
    }
}
