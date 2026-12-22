package com.wolf.wallpaper.storm

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WindGustTest {

    @Test
    fun gustsComeAndGoSmoothly() {
        for (seed in 0 until 50) {
            val gust = WindGust(Random(seed))
            var previous = 0f
            var calmFrames = 0
            var gusts = 0
            repeat(120 * 60) {
                gust.update(1f / 60f, 100)
                assertTrue(gust.level in 0f..1f)
                assertTrue("Jump of ${gust.level - previous}", abs(gust.level - previous) < 0.05f)
                if (gust.level == 0f) calmFrames++
                if (previous == 0f && gust.level > 0f) gusts++
                previous = gust.level
            }
            assertTrue("Only $gusts gusts in two minutes", gusts >= 6)
            assertTrue("Calm for $calmFrames frames", calmFrames > 120 * 60 / 4)
        }
    }

    @Test
    fun noGustsWithoutWind() {
        val gust = WindGust(Random(1))
        repeat(60 * 60) {
            gust.update(1f / 60f, 0)
            assertEquals(0f, gust.level, 0f)
        }
    }

    @Test
    fun gustDiesDownSmoothlyWhenTheWindIsTurnedOff() {
        val gust = WindGust(Random(1))
        var frames = 0
        while (gust.level < 0.5f && frames++ < 60 * 60) gust.update(1f / 60f, 100)
        var previous = gust.level
        assertTrue(previous >= 0.5f)
        repeat(120) {
            gust.update(1f / 60f, 0)
            assertTrue(previous - gust.level < 0.05f)
            previous = gust.level
        }
        assertEquals(0f, previous, 0f)
    }
}
