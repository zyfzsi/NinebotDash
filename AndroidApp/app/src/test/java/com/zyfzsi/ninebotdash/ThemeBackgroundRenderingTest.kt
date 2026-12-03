// Modified 2026-12-02: Android media backgrounds.
// SPDX-License-Identifier: GPL-3.0-only
package com.zyfzsi.ninebotdash

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.content.FileProvider
import com.zyfzsi.ninebotdash.core.telemetry.DashboardTheme
import com.zyfzsi.ninebotdash.core.telemetry.TelemetrySnapshot
import com.zyfzsi.ninebotdash.renderer.AndroidDashboardRenderer
import com.zyfzsi.ninebotdash.renderer.DashScreenProfile
import com.zyfzsi.ninebotdash.renderer.ThemeBackgroundStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeBackgroundRenderingTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val profile = DashScreenProfile.FOUR_THREE_INCH
    private val snapshot = TelemetrySnapshot(speedKmh = 26.0, maxSpeedKmh = 34.0,
        hasGPSFix = true, timestampMs = 1_800_000_000_000, batteryLevel = 0.74)

    private fun picture(name: String, color: Int?, width: Int = 240, height: Int = 180): File {
        val dst = File(app.cacheDir, "exports/$name").apply { parentFile!!.mkdirs() }
        if (color == null) dst.writeText("not an image")
        else Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.eraseColor(color) }.let {
            dst.outputStream().use { output -> assertTrue(it.compress(Bitmap.CompressFormat.PNG, 100, output)) }
        }
        return dst
    }

    private fun import(theme: DashboardTheme, file: File): Boolean {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        return ThemeBackgroundStore.importImage(app, theme, uri)
    }

    @After fun reset() {
        for (theme in DashboardTheme.entries) ThemeBackgroundStore.reset(app, theme)
    }

    @Test fun allPresetsRenderLocalWallpaperAndKeepIndependentSlots() {
        val photo = picture("pink.png", Color.MAGENTA)
        for (theme in DashboardTheme.entries) {
            val baseline = AndroidDashboardRenderer(app).renderStandaloneBitmap(snapshot, theme, profile)
            assertTrue(theme.name, import(theme, photo))
            val themed = AndroidDashboardRenderer(app).renderStandaloneBitmap(snapshot, theme, profile)
            val public = AndroidDashboardRenderer(app, allowCustomBackgrounds = false)
                .renderStandaloneBitmap(snapshot, theme, profile)
            assertEquals(theme.name, 480, themed.width)
            assertEquals(theme.name, 272, themed.height)
            assertFalse(theme.name, baseline.sameAs(themed))
            assertEquals(theme.name, public.getPixel(3, 3), themed.getPixel(3, 3))
            assertEquals(theme.name, public.getPixel(400, 40), themed.getPixel(400, 40))
            assertTrue(theme.name, baseline.sameAs(public))
        }
        reset()
        verifyReplacementIsolationAndReset()
        verifyGifLoopAndFit()
    }

    private fun verifyGifLoopAndFit() {
        val theme = DashboardTheme.DAYLIGHT_CLEAN
        val file = File(app.cacheDir, "exports/red-blue.gif")
        requireNotNull(javaClass.getResourceAsStream("/background-fixtures/red-blue.gif")).use { file.writeBytes(it.readBytes()) }
        assertTrue(import(theme, file))
        assertTrue(file.delete())
        assertTrue(ThemeBackgroundStore.isAnimated(app, theme))
        val start = android.os.SystemClock.uptimeMillis()
        val red = ThemeBackgroundStore.bitmap(app, theme, start)!!
        val blue = ThemeBackgroundStore.bitmap(app, theme, start + 200)!!
        val redAgain = ThemeBackgroundStore.bitmap(app, theme, start + 400)!!
        assertTrue(Color.red(red.getPixel(0, 0)) > 210)
        assertTrue(Color.blue(blue.getPixel(0, 0)) > 210)
        assertTrue(red.sameAs(redAgain))
        val covered = AndroidDashboardRenderer(app).renderStandaloneBitmap(snapshot, theme, profile)
        ThemeBackgroundStore.setShowWhole(app, theme, true)
        assertTrue(ThemeBackgroundStore.showWhole(app, theme))
        val whole = AndroidDashboardRenderer(app).renderStandaloneBitmap(snapshot, theme, profile)
        assertFalse(covered.sameAs(whole))
        assertFalse(ThemeBackgroundStore.showWhole(app, DashboardTheme.TRACK_PRO))
        assertTrue(ThemeBackgroundStore.reset(app, theme))
        assertFalse(ThemeBackgroundStore.isAnimated(app, theme))
        assertFalse(ThemeBackgroundStore.showWhole(app, theme))
    }

    private fun verifyReplacementIsolationAndReset() {
        val a = DashboardTheme.CYBER_SPORT
        val b = DashboardTheme.TRACK_PRO
        val red = picture("red.png", Color.RED, 1900, 900)
        val blue = picture("blue.png", Color.BLUE)
        val bad = picture("bad.png", null)
        assertTrue(import(a, red))
        assertTrue(import(b, blue))
        assertTrue(red.delete())
        val aBitmap = ThemeBackgroundStore.bitmap(app, a)!!
        val bBitmap = ThemeBackgroundStore.bitmap(app, b)!!
        assertEquals(1280, aBitmap.width)
        assertTrue(Color.red(aBitmap.getPixel(0, 0)) > 230)
        assertTrue(Color.blue(bBitmap.getPixel(0, 0)) > 230)
        assertFalse(import(a, bad))
        assertSame(aBitmap, ThemeBackgroundStore.bitmap(app, a))
        assertTrue(ThemeBackgroundStore.reset(app, a))
        assertNull(ThemeBackgroundStore.bitmap(app, a))
        assertSame(bBitmap, ThemeBackgroundStore.bitmap(app, b))
    }
}
