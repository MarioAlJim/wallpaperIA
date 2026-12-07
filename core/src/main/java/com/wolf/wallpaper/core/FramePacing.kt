package com.wolf.wallpaper.core

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

/**
 * Frame scheduling for [GLRenderThread], kept free of Android calls (except [currentRefreshRateHz])
 * so it can be unit tested.
 *
 * Why it exists: the render loop used to sleep `target - timeSpent` after every frame. Sleep
 * always overshoots a little and that error accumulated, so the loop ran slightly slower than its
 * target. At 120 FPS on a 120 Hz screen that means every so often a vsync passes with no new frame
 * and the previous one is shown twice - a visible hitch even on a fast phone.
 *
 * Now:
 * - When the target is at least the display's own rate, the loop doesn't sleep at all and lets
 *   eglSwapBuffers (swap interval 1) block on vsync - the display itself sets the cadence.
 * - Otherwise frames are scheduled on an absolute timeline (deadline += interval), so sleep
 *   overshoot never accumulates and the phase against vsync stays put.
 */
object FramePacing {

    /** A target within 5% of the vsync period counts as "as fast as the display". */
    private const val VSYNC_TOLERANCE_DIVISOR = 20L

    /** Even when vsync-paced, never loop faster than this fraction of a vsync: guards against
     * drivers whose swap doesn't block (the loop would otherwise spin a CPU core). */
    private const val MIN_VSYNC_FRACTION_NUM = 3L
    private const val MIN_VSYNC_FRACTION_DEN = 4L

    /** Lowest refresh rate taken as real; below it (or unknown) pacing falls back to sleeping. */
    private const val MIN_VALID_REFRESH_HZ = 20f
    private const val MAX_VALID_REFRESH_HZ = 1000f

    /** Vsync period (ns) for [refreshRateHz], or 0 when it is unknown/invalid. */
    fun vsyncPeriodNanos(refreshRateHz: Float): Long {
        if (!refreshRateHz.isFinite() ||
            refreshRateHz < MIN_VALID_REFRESH_HZ ||
            refreshRateHz > MAX_VALID_REFRESH_HZ
        ) {
            return 0L
        }
        return (1_000_000_000.0 / refreshRateHz).toLong()
    }

    /** True when frames should simply follow vsync (no sleeping): the target interval is no
     * longer than one vsync period (plus a 5% tolerance for 119.9 vs 120 Hz). */
    fun isVsyncPaced(targetIntervalNanos: Long, vsyncNanos: Long): Boolean =
        vsyncNanos > 0L && targetIntervalNanos <= vsyncNanos + vsyncNanos / VSYNC_TOLERANCE_DIVISOR

    /** Shortest loop period allowed while vsync-paced (see [MIN_VSYNC_FRACTION_NUM]). */
    fun minVsyncPacedFrameNanos(vsyncNanos: Long): Long =
        if (vsyncNanos <= 0L) 0L else vsyncNanos * MIN_VSYNC_FRACTION_NUM / MIN_VSYNC_FRACTION_DEN

    /**
     * When the next frame should start, given the [previousDeadline] (0 = none yet), the current
     * frame's start [now] and the [intervalNanos] between frames. Deadlines advance by exactly one
     * interval each frame, so sleep overshoot never builds up; if the loop fell more than one
     * interval behind (a pause, a very slow frame) the timeline restarts from [now] instead of
     * rushing several frames back-to-back to catch up.
     */
    fun nextDeadline(previousDeadline: Long, now: Long, intervalNanos: Long): Long {
        if (intervalNanos <= 0L) return now
        if (previousDeadline <= 0L) return now + intervalNanos
        val next = previousDeadline + intervalNanos
        val behind = now - next
        val ahead = next - now
        return if (behind > intervalNanos || ahead > 2 * intervalNanos) now + intervalNanos else next
    }

    /** The default display's current refresh rate (Hz), or 0 if it can't be read. */
    fun currentRefreshRateHz(context: Context): Float = try {
        context.getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY)
            ?.refreshRate
            ?: 0f
    } catch (e: Exception) {
        0f
    }
}
