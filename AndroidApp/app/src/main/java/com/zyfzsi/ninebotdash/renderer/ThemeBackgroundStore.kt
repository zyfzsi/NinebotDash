// Modified 2026-12-02: Android media backgrounds.
// SPDX-License-Identifier: GPL-3.0-only

package com.zyfzsi.ninebotdash.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import android.util.AtomicFile
import android.util.LruCache
import com.zyfzsi.ninebotdash.core.telemetry.DashboardTheme
import kotlin.math.roundToInt

/** App-private copies; never keep a source URI, EXIF metadata, or an unbounded original. */
internal object ThemeBackgroundStore {
    private const val MAX_EDGE = 1280
    private data class Background(val picture: Bitmap? = null, val gif: GifThemeBackground? = null)
    private val cache = LruCache<DashboardTheme, Background>(3)
    private val lock = Any()
    private val missing = mutableSetOf<DashboardTheme>()

    private fun file(context: Context, theme: DashboardTheme): AtomicFile =
        AtomicFile(context.noBackupFilesDir.resolve("theme-backgrounds/${theme.rawValue}.jpg"))

    fun hasImage(context: Context, theme: DashboardTheme): Boolean = synchronized(lock) {
        val f = file(context, theme).baseFile
        f.isFile || f.parentFile?.resolve(f.name + ".bak")?.isFile == true
    }

    fun showWhole(context: Context, theme: DashboardTheme): Boolean =
        context.getSharedPreferences("background-fit", Context.MODE_PRIVATE).getBoolean(theme.rawValue, false)

    fun setShowWhole(context: Context, theme: DashboardTheme, whole: Boolean) {
        context.getSharedPreferences("background-fit", Context.MODE_PRIVATE).edit().putBoolean(theme.rawValue, whole).apply()
    }

    fun bitmap(context: Context, theme: DashboardTheme, now: Long = SystemClock.uptimeMillis()): Bitmap? =
        synchronized(lock) {
            background(context, theme)?.let { it.picture ?: it.gif?.frame(now) }
        }

    fun frameInterval(context: Context, theme: DashboardTheme): Long? = synchronized(lock) {
        background(context, theme)?.gif?.takeIf { it.animated }?.frameIntervalMs
    }

    fun isAnimated(context: Context, theme: DashboardTheme): Boolean = frameInterval(context, theme) != null

    private fun background(context: Context, theme: DashboardTheme): Background? {
        cache.get(theme)?.let { return it }
        if (theme in missing) return null
        if (!hasImage(context, theme)) {
            missing.add(theme)
            return null
        }
        return runCatching {
            file(context, theme).openRead().use { raw ->
                val stream = BufferedInputStream(raw)
                stream.mark(8)
                val data = DataInputStream(stream)
                when (data.readInt()) {
                    GIF_STORE_MAGIC -> Background(gif = GifBackgroundCodec.read(data))
                    VIDEO_STORE_MAGIC -> Background(gif = GifBackgroundCodec.read(data, video = true))
                    else -> {
                        stream.reset()
                        Background(picture = requireNotNull(BitmapFactory.decodeStream(stream)))
                    }
                }
            }
        }.getOrNull().also { if (it != null) cache.put(theme, it) else missing.add(theme) }
    }

    private fun mediaKind(context: Context, uri: Uri): String =
        context.contentResolver.openInputStream(uri)?.use {
            val data = DataInputStream(it)
            val header = ByteArray(12)
            data.readFully(header)
            val version = String(header, 0, 6, Charsets.US_ASCII)
            val box = String(header, 4, 4, Charsets.US_ASCII)
            val brand = String(header, 8, 4, Charsets.US_ASCII)
            when {
                version == "GIF87a" || version == "GIF89a" -> "gif"
                context.contentResolver.getType(uri)?.startsWith("video/") == true -> "video"
                box == "ftyp" && brand !in setOf("avif", "avis", "heic", "heix", "hevc", "hevx", "mif1", "msf1") -> "video"
                else -> "image"
            }
        } ?: "image"

    fun importImage(context: Context, theme: DashboardTheme, uri: Uri): Boolean = runCatching {
        require(uri.scheme == "content")
        val kind = mediaKind(context, uri)
        val video = kind == "video"
        val frames = if (video) VideoThemeBackground.transcode(context, uri)
        else if (kind == "gif") {
            requireNotNull(context.contentResolver.openInputStream(uri)).use {
                GifBackgroundCodec.transcode(it, theme.isLightAppearance)
            }
        } else null
        val normalized = if (frames == null) {
            val decoded = decode(context, uri)
            val scale = (MAX_EDGE.toDouble() / maxOf(decoded.width, decoded.height)).coerceAtMost(1.0)
            val width = (decoded.width * scale).roundToInt().coerceAtLeast(1)
            val height = (decoded.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawBitmap(decoded, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
                decoded.recycle()
            }
        } else null
        synchronized(lock) {
            val dest = file(context, theme)
            val output = dest.startWrite()
            try {
                if (frames != null) GifBackgroundCodec.write(DataOutputStream(output), frames, video)
                else check(requireNotNull(normalized).compress(Bitmap.CompressFormat.JPEG, 85, output))
                dest.finishWrite(output)
            } catch (e: Exception) {
                dest.failWrite(output)
                throw e
            }
            missing.remove(theme)
            // Read back on demand so the immediate preview matches the next app launch.
            cache.remove(theme)
        }
    }.isSuccess

    fun reset(context: Context, theme: DashboardTheme): Boolean = synchronized(lock) {
        file(context, theme).delete()
        cache.remove(theme)
        (!hasImage(context, theme)).also {
            if (it) {
                missing.add(theme)
                setShowWhole(context, theme, false)
            }
        }
    }

    private fun decode(context: Context, uri: Uri): Bitmap {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                require(w > 0 && h > 0)
                val factor = (MAX_EDGE.toDouble() / maxOf(w, h)).coerceAtMost(1.0)
                decoder.setTargetSize((w * factor).roundToInt().coerceAtLeast(1), (h * factor).roundToInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            val edge = maxOf(bounds.outWidth, bounds.outHeight)
            while (edge / inSampleSize > MAX_EDGE * 2) inSampleSize *= 2
        }
        return requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) })
    }
}
