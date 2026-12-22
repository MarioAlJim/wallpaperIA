package com.wolf.wallpaper.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePerformanceTest {

    @Test
    fun tierForFrameMs_usesTheThresholds() {
        assertEquals(DevicePerformance.TIER_HIGH, DevicePerformance.tierForFrameMs(DevicePerformance.HIGH_MAX_FRAME_MS))
        assertEquals(DevicePerformance.TIER_MEDIUM, DevicePerformance.tierForFrameMs(DevicePerformance.HIGH_MAX_FRAME_MS + 0.1f))
        assertEquals(DevicePerformance.TIER_MEDIUM, DevicePerformance.tierForFrameMs(DevicePerformance.MEDIUM_MAX_FRAME_MS))
        assertEquals(DevicePerformance.TIER_LOW, DevicePerformance.tierForFrameMs(DevicePerformance.MEDIUM_MAX_FRAME_MS + 0.1f))
    }

    @Test
    fun tierForFrameMs_badMeasurementIsMedium() {
        assertEquals(DevicePerformance.TIER_MEDIUM, DevicePerformance.tierForFrameMs(Float.NaN))
        assertEquals(DevicePerformance.TIER_MEDIUM, DevicePerformance.tierForFrameMs(0f))
    }

    @Test
    fun hintTier_fromPerformanceClassAndMemory() {
        val gb = 1024L * 1024L * 1024L
        assertEquals(DevicePerformance.TIER_HIGH, DevicePerformance.computeHintTier(33, 8 * gb))
        assertEquals(DevicePerformance.TIER_MEDIUM, DevicePerformance.computeHintTier(0, 8 * gb))
        assertEquals(DevicePerformance.TIER_LOW, DevicePerformance.computeHintTier(0, 3 * gb))
        assertEquals(DevicePerformance.TIER_MEDIUM, DevicePerformance.computeHintTier(0, 0L))
    }

    @Test
    fun limitClouds_keepsWhatFitsAndCapsTheRest() {
        assertEquals(6, StormLimits.limitClouds(10, 6))
        assertEquals(4, StormLimits.limitClouds(4, 6))
        // Percentages saved by older versions: 50 is 5 clouds
        assertEquals(50, StormLimits.limitClouds(50, 6))
        assertEquals(4, StormLimits.limitClouds(50, 4))
        assertEquals(6, StormLimits.limitClouds(90, 6))
    }
}
