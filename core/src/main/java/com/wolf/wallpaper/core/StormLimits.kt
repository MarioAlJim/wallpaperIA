package com.wolf.wallpaper.core

/** Turns the saved cloud and rain levels into amounts, and limits them to what the phone allows. */
object StormLimits {
    const val MAX_CLOUDS = 10

    /** 0-10 is the number of clouds itself; above that, the percentage saved by older versions. */
    fun cloudCount(density: Int): Int = when {
        density <= MAX_CLOUDS -> density
        density == 25 -> 2
        density == 50 -> 5
        density == 75 -> 8
        density == 90 -> 9
        else -> density * MAX_CLOUDS / 100
    }.coerceIn(0, MAX_CLOUDS)

    /** [density] as it was saved, or [maxClouds] if it asks for more than that. */
    fun limitClouds(density: Int, maxClouds: Int): Int =
        if (cloudCount(density) > maxClouds) maxClouds else density

    /** Not proportional: 0, 15, 39, 78 and 234 drops for the levels offered in the settings. */
    fun rainDropCount(intensity: Int): Int = when (intensity) {
        25 -> 15
        50 -> 39
        75 -> 78
        else -> (intensity.coerceIn(0, 100) / 100f * 234).toInt()
    }
}
