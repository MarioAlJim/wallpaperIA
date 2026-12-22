package com.wolf.wallpaper.storm

import kotlin.math.sin
import kotlin.random.Random

/**
 * Passing gusts of wind. Each one builds up quickly, wavers a little while it blows and dies down
 * slowly, and the next one comes after an irregular pause: shorter the stronger the wind is.
 */
class WindGust(private val random: Random = Random) {

    /** Strength of the gust right now, from 0 (no gust) to 1. */
    var level = 0f
        private set

    private var time = 0f
    private var peak = 0f
    private var riseTime = 0f
    private var fallTime = 0f
    private var pause = between(MIN_PAUSE, MAX_PAUSE)

    /** @param windIntensity 0-100; without wind there are no gusts */
    fun update(deltaTime: Float, windIntensity: Int) {
        if (windIntensity <= 0) {
            // The current gust dies down instead of stopping dead
            level = (level - deltaTime / MIN_RISE).coerceAtLeast(0f)
            time = 0f
            return
        }
        time += deltaTime
        if (time < pause) {
            level = (level - deltaTime / MIN_RISE).coerceAtLeast(0f)
            return
        }
        if (peak == 0f) {
            peak = between(MIN_PEAK, 1f)
            riseTime = between(MIN_RISE, MAX_RISE)
            fallTime = between(MIN_FALL, MAX_FALL)
        }
        val age = time - pause
        if (age >= riseTime + fallTime) {
            level = 0f
            peak = 0f
            time = 0f
            pause = between(MIN_PAUSE, MAX_PAUSE) * (2f - windIntensity.coerceAtMost(100) / 100f)
            return
        }
        val envelope = if (age < riseTime) smooth(age / riseTime) else smooth(1f - (age - riseTime) / fallTime)
        level = peak * envelope * (1f - WAVER * (0.5f + 0.5f * sin(age * WAVER_SPEED)))
    }

    private fun smooth(x: Float) = x * x * (3f - 2f * x)

    private fun between(min: Float, max: Float) = min + random.nextFloat() * (max - min)

    private companion object {
        const val MIN_PAUSE = 4f
        const val MAX_PAUSE = 10f
        const val MIN_PEAK = 0.55f
        const val MIN_RISE = 0.8f
        const val MAX_RISE = 1.6f
        const val MIN_FALL = 2f
        const val MAX_FALL = 4f
        const val WAVER = 0.2f
        const val WAVER_SPEED = 4.5f
    }
}
