// Modified 2026-12-02: Android media backgrounds.
// SPDX-License-Identifier: GPL-3.0-only
package com.zyfzsi.ninebotdash.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

internal const val VIDEO_BACKGROUND_FRAME_MS = 40L
internal const val VIDEO_STORE_MAGIC = 0x4E425646 // NBVF
internal const val MAX_VIDEO_FRAMES = 200
internal const val MAX_VIDEO_FRAME_BYTES = 128 * 1024
private const val MAX_VIDEO_BYTES = 32L * 1024 * 1024
private const val MAX_VIDEO_FRAME_STORE_BYTES = 16L * 1024 * 1024
private const val OUTPUT_EDGE = 640

/** Decode at import only. Drop audio and retain a bounded local preview sequence, never the original video. */
internal object VideoThemeBackground {
    fun transcode(context: Context, uri: Uri): List<ByteArray> {
        // File-backed source also supports document providers that return pipes.
        val tmp = File.createTempFile("theme-video-", ".mp4", context.cacheDir)
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                tmp.outputStream().use { output ->
                    var total = 0L
                    val chunk = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(chunk)
                        if (n == -1) break
                        total += n
                        require(total <= MAX_VIDEO_BYTES)
                        output.write(chunk, 0, n)
                    }
                }
            }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(tmp.absolutePath)
                return sampleFrames(retriever)
            } finally { retriever.release() }
        } finally { tmp.delete() }
    }

    internal fun sampleFrames(retriever: MediaMetadataRetriever): List<ByteArray> {
        require(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
        val duration = requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
        val width = requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull())
        val height = requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull())
        val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        require(duration > 0 && width in 1..4096 && height in 1..4096 && width.toLong() * height <= 9_000_000L)
        val displayW = if (rotation % 180 == 0) width else height
        val displayH = if (rotation % 180 == 0) height else width
        val outputScale = minOf(1.0, OUTPUT_EDGE.toDouble() / maxOf(displayW, displayH))
        val w = (displayW * outputScale).roundToInt().coerceAtLeast(1)
        val h = (displayH * outputScale).roundToInt().coerceAtLeast(1)
        val count = videoSampleCount(duration)
        val frames = ArrayList<ByteArray>(count)
        val out = ByteArrayOutputStream()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        var storedBytes = 0L
        for (index in 0 until count) {
            val timeUs = index * VIDEO_BACKGROUND_FRAME_MS * 1000L
            val src = requireNotNull(
                if (Build.VERSION.SDK_INT >= 27) retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, w, h)
                else retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
            )
            val dest = if (src.width == w && src.height == h) src else {
                val scale = minOf(1.0, OUTPUT_EDGE.toDouble() / maxOf(src.width, src.height))
                val dw = (src.width * scale).roundToInt().coerceAtLeast(1)
                val dh = (src.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888).also {
                    Canvas(it).drawBitmap(src, null, Rect(0, 0, dw, dh), paint)
                    src.recycle()
                }
            }
            try {
                out.reset()
                check(dest.compress(Bitmap.CompressFormat.JPEG, 73, out))
                if (out.size() > MAX_VIDEO_FRAME_BYTES) {
                    out.reset()
                    check(dest.compress(Bitmap.CompressFormat.JPEG, 58, out))
                }
                storedBytes += out.size()
                check(out.size() in 1..MAX_VIDEO_FRAME_BYTES && storedBytes <= MAX_VIDEO_FRAME_STORE_BYTES)
                frames.add(out.toByteArray())
            } finally { dest.recycle() }
        }
        return frames
    }
}

internal fun videoSampleCount(durationMs: Long): Int =
    ((durationMs.coerceIn(1L, MAX_VIDEO_FRAMES * VIDEO_BACKGROUND_FRAME_MS) - 1L) / VIDEO_BACKGROUND_FRAME_MS + 1L).toInt()
