// Modified 2026-12-02: Android media backgrounds.
// SPDX-License-Identifier: GPL-3.0-only
package com.zyfzsi.ninebotdash

import com.zyfzsi.ninebotdash.renderer.backgroundCrop
import com.zyfzsi.ninebotdash.renderer.wholeBackgroundCrop
import com.zyfzsi.ninebotdash.renderer.DashScreenProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeBackgroundGeometryTest {
    @Test fun portraitCoversFourPointThreeWithoutStretching() {
        val rect = backgroundCrop(800, 1600, 480f, 272f)
        assertEquals(0f, rect.left, 0.01f)
        assertEquals(-344f, rect.top, 0.01f)
        assertEquals(480f, rect.right, 0.01f)
        assertEquals(616f, rect.bottom, 0.01f)
    }

    @Test fun portraitFitsWholeWithoutStretchingOnFourPointThree() {
        val r = backgroundCrop(800, 1600, 480f, 272f, showWhole = true)
        assertEquals(172f, r.left, 0.01f)
        assertEquals(308f, r.right, 0.01f)
        assertEquals(0f, r.top, 0.01f)
        assertEquals(272f, r.bottom, 0.01f)
    }

    @Test fun fullImageOnFourPointThreeAvoidsStockOverlays() {
        val profile = DashScreenProfile.FOUR_THREE_INCH
        for ((w, h) in listOf(800 to 1600, 1600 to 900, 100 to 100)) {
            val r = wholeBackgroundCrop(w, h, profile)
            assertTrue(r.top >= profile.topInset && r.bottom <= profile.height - profile.bottomInset)
            val obstruction = requireNotNull(profile.floatingKeepout)
            assertTrue(r.right <= obstruction.minX || r.left >= obstruction.maxX ||
                r.top >= obstruction.maxY || r.bottom <= obstruction.minY)
            assertEquals(w.toFloat() / h, (r.right - r.left) / (r.bottom - r.top), 0.01f)
        }
    }

    @Test fun widescreenCropStaysCenteredOnEveryProfile() {
        for ((w, h) in listOf(480f to 272f, 848f to 480f, 1024f to 600f, 1024f to 480f)) {
            val r = backgroundCrop(1200, 400, w, h)
            assertEquals(w / 2, (r.left + r.right) / 2, 0.01f)
            assertEquals(h / 2, (r.top + r.bottom) / 2, 0.01f)
            assertTrue(r.left <= 0 && r.top <= 0 && r.right >= w && r.bottom >= h)
            assertEquals(3f, (r.right - r.left) / (r.bottom - r.top), 0.01f)
        }
    }
}
