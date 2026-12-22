package com.wolf.wallpaper.storm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class CloudFlashTest {

    private val frame = 1f / 60f

    @Test
    fun everyFlashLightsUpAndEndsDark() {
        for (seed in 0 until 500) {
            val flash = CloudFlash()
            flash.start(Random(seed))
            var peak = 0f
            var last = 0f
            var seconds = 0f
            while (flash.isActive) {
                last = flash.intensity
                flash.update(frame)
                peak = maxOf(peak, flash.intensity)
                seconds += frame
                assertTrue("Seed $seed never ends", seconds < 3f)
                assertTrue(flash.intensity in 0f..CloudFlash.MAX_INTENSITY)
                assertTrue("The light must stay inside the cloud", abs(flash.x) < 0.5f && abs(flash.y) < 0.5f)
            }
            assertTrue("Seed $seed is too dim: $peak", peak > 0.6f)
            assertTrue("Seed $seed cuts off at $last", last < 0.05f)
            assertEquals(0f, flash.intensity, 0f)
        }
    }

    @Test
    fun flashesFlickerAndDifferFromEachOther() {
        val durations = HashSet<Int>()
        var flickering = 0
        for (seed in 0 until 200) {
            val flash = CloudFlash()
            flash.start(Random(seed))
            var frames = 0
            var rises = 0
            var wasRising = false
            var previous = 0f
            while (flash.isActive) {
                flash.update(frame)
                val rising = flash.intensity > previous
                if (rising && !wasRising) rises++
                wasRising = rising
                previous = flash.intensity
                frames++
            }
            durations.add(frames)
            if (rises >= 2) flickering++
        }
        assertTrue("Only $flickering of 200 flicker", flickering > 180)
        assertTrue("Only ${durations.size} different durations", durations.size > 15)
    }

    private fun averageSeconds(durationPercentage: Int): Float {
        var frames = 0
        for (seed in 0 until 300) {
            val flash = CloudFlash()
            flash.start(Random(seed), durationPercentage)
            while (flash.isActive) {
                flash.update(frame)
                assertTrue(flash.intensity in 0f..CloudFlash.MAX_INTENSITY)
                frames++
            }
        }
        return frames * frame / 300
    }

    @Test
    fun durationSettingMakesFlashesShorterOrLonger() {
        val seconds = listOf(0, 25, 50, 75, 100).map { averageSeconds(it) }
        for (i in 1 until seconds.size) {
            assertTrue("Each step must be noticeable: $seconds", seconds[i] > seconds[i - 1] * 1.15f)
        }
    }

    @Test
    fun cloudUsesTheDurationItIsGiven() {
        fun litFrames(duration: Int): Int {
            val cloud = StormCloud(0, 0f, 0f, 0f, 1f, 1f, 0)
            var lit = 0
            repeat(60 * 300) {
                cloud.update(frame, 0f, 1f, true, 50, 0, duration)
                if (cloud.flashIntensity > 0f) lit++
            }
            return lit
        }
        assertTrue(litFrames(100) > litFrames(0) * 1.5f)
    }

    @Test
    fun stopTurnsTheLightOffAtOnce() {
        val flash = CloudFlash()
        flash.start(Random(1))
        flash.update(frame)
        flash.stop()
        assertFalse(flash.isActive)
        assertEquals(0f, flash.intensity, 0f)
    }
}
