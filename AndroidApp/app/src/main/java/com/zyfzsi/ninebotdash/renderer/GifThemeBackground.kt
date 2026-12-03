// Modified 2026-12-02: Android media backgrounds.
// SPDX-License-Identifier: GPL-3.0-only
package com.zyfzsi.ninebotdash.renderer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import com.bumptech.glide.gifdecoder.GifDecoder
import com.bumptech.glide.gifdecoder.GifHeaderParser
import com.bumptech.glide.gifdecoder.StandardGifDecoder
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.nio.ByteBuffer

internal const val BACKGROUND_FRAME_MS = 200L
private const val MAX_PLAY_MS = 8_000
private const val MAX_GIF_BYTES = 6 * 1024 * 1024
private const val MAX_FRAME_BYTES = 160 * 1024
private const val MAX_FRAMES = 40
internal const val GIF_STORE_MAGIC = 0x4E424746 // NBGF

internal class GifThemeBackground(
    private val frames: List<ByteArray>,
    private val startTime: Long = SystemClock.uptimeMillis(),
    val frameIntervalMs: Long = BACKGROUND_FRAME_MS
) {
    private val decodeOptions = if (frameIntervalMs == VIDEO_BACKGROUND_FRAME_MS) {
        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
    } else null
    private var lastIndex = -1
    private var lastBitmap: Bitmap? = null
    val animated: Boolean get() = frames.size > 1
    fun frame(now: Long): Bitmap? {
        val index = (((now - startTime).coerceAtLeast(0) / frameIntervalMs) % frames.size).toInt()
        if (index != lastIndex) {
            val data = frames[index]
            lastBitmap = BitmapFactory.decodeByteArray(data, 0, data.size, decodeOptions)
            lastIndex = index
        }
        return lastBitmap
    }
}

internal object GifBackgroundCodec {
    /** Only import uses a full GIF decoder. Playback uses pre-sized, immutable cached frames. */
    fun transcode(source: InputStream, light: Boolean): List<ByteArray> {
        val raw = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = source.read(buffer)
            if (n == -1) break
            require(raw.size() + n <= MAX_GIF_BYTES)
            raw.write(buffer, 0, n)
        }
        val bytes = raw.toByteArray()
        validateBlocks(bytes)
        val header = GifHeaderParser().setData(bytes).parseHeader()
        require(header.status == GifDecoder.STATUS_OK && header.numFrames in 1..480)
        require(header.width in 1..1600 && header.height in 1..1600 &&
            header.width.toLong() * header.height <= 2_000_000L)

        var sample = 1
        while (maxOf(header.width, header.height) / sample > 720 &&
            minOf(header.width, header.height) / (sample * 2) > 0) sample *= 2
        // Reject extreme stripes that cannot be sampled without producing a zero-sized frame.
        require(maxOf(header.width, header.height) / sample <= 720)
        val decoder = StandardGifDecoder(Provider, header, ByteBuffer.wrap(bytes), sample)
        val frames = ArrayList<ByteArray>()
        var position = 0
        var next = 0
        val out = ByteArrayOutputStream()
        try {
            repeat(header.numFrames) {
                if (position >= MAX_PLAY_MS || frames.size >= MAX_FRAMES) return@repeat
                decoder.advance()
                val bitmap = requireNotNull(decoder.nextFrame)
                try {
                    require(decoder.status == GifDecoder.STATUS_OK)
                    val until = (position + decoder.nextDelay.coerceAtLeast(20)).coerceAtMost(MAX_PLAY_MS)
                    if (next < until) {
                        // JPEG does not carry transparency: keep a light or dark base for the preset.
                        val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                        try {
                            flat.eraseColor(if (light) Color.WHITE else Color.BLACK)
                            Canvas(flat).drawBitmap(bitmap, 0f, 0f, null)
                            out.reset()
                            require(flat.compress(Bitmap.CompressFormat.JPEG, 75, out))
                            require(out.size() in 1..MAX_FRAME_BYTES)
                            val encoded = out.toByteArray()
                            while (next < until && frames.size < MAX_FRAMES) {
                                frames.add(encoded)
                                next += BACKGROUND_FRAME_MS.toInt()
                            }
                        } finally { flat.recycle() }
                    }
                    position = until
                } finally { bitmap.recycle() }
            }
        } finally { decoder.clear() }
        require(frames.isNotEmpty())
        return frames
    }

    // Bound every frame descriptor before its LZW decoder can allocate pixel buffers.
    private fun validateBlocks(bytes: ByteArray) {
        require(bytes.size >= 14)
        var pos = 6
        fun byte(): Int {
            require(pos < bytes.size)
            return bytes[pos++].toInt() and 255
        }
        fun word(): Int = byte() or (byte() shl 8)
        fun skip(n: Int) {
            require(n >= 0 && n <= bytes.size - pos)
            pos += n
        }
        fun table(packed: Int) {
            if ((packed and 128) != 0) skip(3 * (2 shl (packed and 7)))
        }
        fun subBlocks() {
            var n = byte()
            while (n > 0) {
                skip(n)
                n = byte()
            }
        }
        val screenW = word()
        val screenH = word()
        require(screenW in 1..1600 && screenH in 1..1600 && screenW.toLong() * screenH <= 2_000_000)
        val screenFlags = byte()
        skip(2)
        table(screenFlags)
        var frames = 0
        while (true) {
            when (byte()) {
                0x3B -> { require(frames > 0); return }
                0x21 -> { byte(); subBlocks() }
                0x2C -> {
                    val x = word()
                    val y = word()
                    val w = word()
                    val h = word()
                    require(w > 0 && h > 0 && x + w <= screenW && y + h <= screenH)
                    require(++frames <= 480)
                    table(byte())
                    require(byte() in 2..8)
                    subBlocks()
                }
                else -> throw IllegalArgumentException("Invalid GIF block")
            }
        }
    }

    fun write(out: DataOutputStream, frames: List<ByteArray>, video: Boolean = false) {
        out.writeInt(if (video) VIDEO_STORE_MAGIC else GIF_STORE_MAGIC)
        out.writeInt(frames.size)
        for (frame in frames) {
            out.writeInt(frame.size)
            out.write(frame)
        }
        out.flush()
    }

    fun read(input: DataInputStream, video: Boolean = false): GifThemeBackground {
        val size = input.readInt()
        require(size in 1..(if (video) MAX_VIDEO_FRAMES else MAX_FRAMES))
        return GifThemeBackground(List(size) {
            val len = input.readInt()
            require(len in 1..(if (video) MAX_VIDEO_FRAME_BYTES else MAX_FRAME_BYTES))
            ByteArray(len).also { input.readFully(it) }
        }, frameIntervalMs = if (video) VIDEO_BACKGROUND_FRAME_MS else BACKGROUND_FRAME_MS)
    }

    private object Provider : GifDecoder.BitmapProvider {
        override fun obtain(width: Int, height: Int, config: Bitmap.Config): Bitmap =
            Bitmap.createBitmap(width, height, config)
        override fun release(bitmap: Bitmap) { bitmap.recycle() }
        override fun obtainByteArray(size: Int) = ByteArray(size)
        override fun release(bytes: ByteArray) = Unit
        override fun obtainIntArray(size: Int) = IntArray(size)
        override fun release(array: IntArray) = Unit
    }
}
