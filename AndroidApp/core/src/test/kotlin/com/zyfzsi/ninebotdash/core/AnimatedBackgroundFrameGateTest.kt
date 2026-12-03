// Modified 2026-12-02: Android media backgrounds.
// SPDX-License-Identifier: GPL-3.0-only
package com.zyfzsi.ninebotdash.core

import com.zyfzsi.ninebotdash.core.stream.DashboardFrameGate
import com.zyfzsi.ninebotdash.core.telemetry.DashboardTheme
import com.zyfzsi.ninebotdash.core.telemetry.TelemetrySnapshot
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnimatedBackgroundFrameGateTest {
    @Test fun videoSchedulesUsefulIdleFramesWithoutRaisingInstrumentCap() {
        val gate = DashboardFrameGate()
        val theme = DashboardTheme.DAYLIGHT_CLEAN
        val snap = TelemetrySnapshot(timestampMs = 0L)
        assertTrue(gate.shouldSend(snap, theme, 1.0, videoBackground = true))
        assertFalse(gate.shouldSend(snap, theme, 1.06, videoBackground = true))
        assertTrue(gate.shouldSend(snap, theme, 1.10, videoBackground = true))
        assertEquals(10, com.zyfzsi.ninebotdash.core.stream.NinebotDashboardModel.FOUR_THREE_INCH.maxFps)
    }

    @Test fun animatedBackgroundKeepsAntiPreemptIdleCadence() {
        val gate = DashboardFrameGate()
        val theme = DashboardTheme.DAYLIGHT_CLEAN
        val snap = TelemetrySnapshot(timestampMs = 0L)
        fun send(at: Double) = gate.shouldSend(
            snap, theme, at, antiPreempt = true, antiPreemptInterval = 0.30,
            animatedBackground = true, videoBackground = true
        )
        assertTrue(send(1.0))
        assertFalse(send(1.25))
        assertTrue(send(1.31))
    }

    @Test fun staticThemeOnlyGetsFasterIdleRefreshWhenBackgroundIsAnimated() {
        val type = DashboardTheme.DAYLIGHT_CLEAN
        val snap = TelemetrySnapshot(timestampMs = 0L)
        val normal = DashboardFrameGate()
        assertTrue(normal.shouldSend(snap, type, 1.0))
        assertFalse(normal.shouldSend(snap, type, 1.25))
        assertTrue(normal.shouldSend(snap, type, 1.5))
        val gif = DashboardFrameGate()
        assertTrue(gif.shouldSend(snap, type, 1.0, animatedBackground = true))
        assertFalse(gif.shouldSend(snap, type, 1.1, animatedBackground = true))
        assertTrue(gif.shouldSend(snap, type, 1.25, animatedBackground = true))
        assertFalse(gif.shouldSend(snap, type, 1.5))
    }
}
