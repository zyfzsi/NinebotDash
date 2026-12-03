// Modified 2026-12-02: Android media backgrounds.
// SPDX-License-Identifier: GPL-3.0-only
package com.zyfzsi.ninebotdash

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import com.zyfzsi.ninebotdash.renderer.GifBackgroundCodec
import com.zyfzsi.ninebotdash.renderer.VIDEO_STORE_MAGIC
import com.zyfzsi.ninebotdash.renderer.VideoThemeBackground
import com.zyfzsi.ninebotdash.renderer.videoSampleCount
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoBackgroundTest {
    @Test fun samplesAndLoopsAtTwentyFiveFramesPerSecond() {
        val path = "mock-background.mp4"
        val source = DataSource.toDataSource(path)
        val metadata = mapOf(
            MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO to "yes",
            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH to "1280",
            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT to "720",
            MediaMetadataRetriever.METADATA_KEY_DURATION to "120"
        )
        metadata.forEach { (key, value) -> ShadowMediaMetadataRetriever.addMetadata(source, key, value) }
        listOf(Color.RED, Color.GREEN, Color.BLUE).forEachIndexed { i, color ->
            val frame = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
            frame.eraseColor(color)
            ShadowMediaMetadataRetriever.addScaledFrame(source, 40_000L * i, 640, 360, frame)
        }
        val retriever = MediaMetadataRetriever()
        val frames = try {
            retriever.setDataSource(path)
            VideoThemeBackground.sampleFrames(retriever)
        } finally { retriever.release() }
        assertEquals(3, frames.size)
        val bytes = ByteArrayOutputStream()
        GifBackgroundCodec.write(DataOutputStream(bytes), frames, video = true)
        val incoming = DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
        assertEquals(VIDEO_STORE_MAGIC, incoming.readInt())
        val loop = GifBackgroundCodec.read(incoming, video = true)
        val start = SystemClock.uptimeMillis()
        assertTrue(Color.red(loop.frame(start)!!.getPixel(0, 0)) > 230)
        assertTrue(Color.green(loop.frame(start + 40)!!.getPixel(0, 0)) > 230)
        assertTrue(Color.blue(loop.frame(start + 80)!!.getPixel(0, 0)) > 230)
        assertTrue(Color.red(loop.frame(start + 120)!!.getPixel(0, 0)) > 230)
        assertEquals(75, videoSampleCount(3_000))
        assertEquals(200, videoSampleCount(12_000))
    }
}
