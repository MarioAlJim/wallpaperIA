package com.wolf.wallpaper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FramePacingTest {

    private val hz120 = FramePacing.vsyncPeriodNanos(120f)
    private val hz60 = FramePacing.vsyncPeriodNanos(60f)
    private val fps120 = 1_000_000_000L / 120L
    private val fps60 = 1_000_000_000L / 60L
    private val fps30 = 1_000_000_000L / 30L

    @Test
    fun vsyncPeriodRejectsUnknownRates() {
        assertEquals(8_333_333L, hz120)
        assertEquals(0L, FramePacing.vsyncPeriodNanos(0f))
        assertEquals(0L, FramePacing.vsyncPeriodNanos(-60f))
        assertEquals(0L, FramePacing.vsyncPeriodNanos(Float.NaN))
        assertEquals(0L, FramePacing.vsyncPeriodNanos(Float.POSITIVE_INFINITY))
        assertEquals(0L, FramePacing.vsyncPeriodNanos(5f))
    }

    @Test
    fun targetMatchingTheDisplayFollowsVsync() {
        assertTrue(FramePacing.isVsyncPaced(fps120, hz120))
        // 120 FPS asked on a 60 Hz screen: the screen is the limit, follow it.
        assertTrue(FramePacing.isVsyncPaced(fps120, hz60))
        // 119.88 Hz panels still count as 120.
        assertTrue(FramePacing.isVsyncPaced(fps120, FramePacing.vsyncPeriodNanos(119.88f)))
        // Slower targets sleep on their own schedule.
        assertFalse(FramePacing.isVsyncPaced(fps60, hz120))
        assertFalse(FramePacing.isVsyncPaced(fps30, hz60))
        // Unknown display: always sleep-paced, like before.
        assertFalse(FramePacing.isVsyncPaced(fps120, 0L))
    }

    @Test
    fun deadlinesAdvanceByExactlyOneIntervalSoErrorsNeverAccumulate() {
        var deadline = FramePacing.nextDeadline(0L, 1_000L, fps60)
        assertEquals(1_000L + fps60, deadline)
        // Each frame starts a bit late (sleep overshoot): the schedule doesn't drift with it.
        for (frame in 1..1_000) {
            val start = deadline + 300_000L // 0.3 ms overshoot every frame
            val next = FramePacing.nextDeadline(deadline, start, fps60)
            assertEquals(deadline + fps60, next)
            deadline = next
        }
        assertEquals(1_000L + 1_001L * fps60, deadline)
    }

    @Test
    fun fallingFarBehindRestartsTheScheduleInsteadOfRushing() {
        val deadline = 10_000_000L
        val muchLater = deadline + 5 * fps60 // e.g. the wallpaper was hidden
        assertEquals(muchLater + fps60, FramePacing.nextDeadline(deadline, muchLater, fps60))
        // A deadline absurdly far ahead (clock jump) also resets.
        assertEquals(0L + fps60, FramePacing.nextDeadline(10 * fps60, 0L, fps60))
    }

    @Test
    fun vsyncPacedLoopNeverSpinsFasterThanThreeQuartersOfAVsync() {
        assertEquals(hz120 * 3 / 4, FramePacing.minVsyncPacedFrameNanos(hz120))
        assertEquals(0L, FramePacing.minVsyncPacedFrameNanos(0L))
    }
}
