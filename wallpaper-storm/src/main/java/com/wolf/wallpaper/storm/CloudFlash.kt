package com.wolf.wallpaper.storm

import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Light of one discharge inside a cloud. Like a real one, it is a burst of a few irregular
 * strokes: each lights up almost at once, fades more slowly and comes from a slightly different
 * spot, and the last one leaves a longer afterglow.
 */
class CloudFlash {

    var isActive = false
        private set
    var intensity = 0f
        private set

    // Where the light comes from, as a fraction of the drawn cloud measured from its center
    var x = 0f
        private set
    var y = 0f
        private set

    private var time = 0f
    private var endTime = 0f
    private var strokeCount = 0
    private val strokeStart = FloatArray(MAX_STROKES)
    private val strokePeak = FloatArray(MAX_STROKES)
    private val strokeFade = FloatArray(MAX_STROKES)
    private val strokeX = FloatArray(MAX_STROKES)
    private val strokeY = FloatArray(MAX_STROKES)

    /** [durationPercentage] is the bolt duration setting: 50 is normal, 0 lasts half and 100 twice as long. */
    fun start(random: Random = Random, durationPercentage: Int = 50) {
        val percentage = durationPercentage.coerceIn(0, 100)
        val length = if (percentage <= 50) 0.5f + percentage / 100f else percentage / 50f
        // Longer flashes have both more strokes and more time between them, so they keep
        // flickering instead of turning into a slow pulse
        val pace = sqrt(length)
        val originX = between(random, -MAX_ORIGIN_X, MAX_ORIGIN_X)
        val originY = between(random, -MAX_ORIGIN_Y, MAX_ORIGIN_Y)
        strokeCount = (random.nextInt(MIN_STROKES, NORMAL_MAX_STROKES + 1) * pace).roundToInt()
            .coerceIn(MIN_STROKES, MAX_STROKES)
        val strongest = random.nextInt(strokeCount)
        var start = 0f
        for (i in 0 until strokeCount) {
            strokeStart[i] = start
            strokePeak[i] = if (i == strongest) 1f else between(random, 0.3f, 0.8f)
            strokeFade[i] = if (i == strokeCount - 1) {
                between(random, 0.14f, 0.22f) * length
            } else {
                between(random, 0.04f, 0.09f) * pace
            }
            strokeX[i] = originX + between(random, -STROKE_SPREAD, STROKE_SPREAD)
            strokeY[i] = originY + between(random, -STROKE_SPREAD, STROKE_SPREAD)
            start += between(random, 0.06f, 0.19f) * pace
        }
        endTime = strokeStart[strokeCount - 1] + RISE_TIME + strokeFade[strokeCount - 1] * FADES_UNTIL_DARK
        time = 0f
        intensity = 0f
        x = strokeX[0]
        y = strokeY[0]
        isActive = true
    }

    fun update(deltaTime: Float) {
        if (!isActive) return
        time += deltaTime
        if (time >= endTime) {
            stop()
            return
        }

        var total = 0f
        var weightedX = 0f
        var weightedY = 0f
        for (i in 0 until strokeCount) {
            val age = time - strokeStart[i]
            if (age <= 0f) break
            val level = strokePeak[i] *
                if (age < RISE_TIME) age / RISE_TIME else exp(-(age - RISE_TIME) / strokeFade[i])
            total += level
            weightedX += level * strokeX[i]
            weightedY += level * strokeY[i]
        }
        if (total > 0f) {
            x = weightedX / total
            y = weightedY / total
        }
        // Ends at exactly zero instead of cutting off the last of the exponential fade
        val closing = ((endTime - time) / CLOSING_TIME).coerceAtMost(1f)
        intensity = (total * closing).coerceIn(0f, MAX_INTENSITY)
    }

    fun stop() {
        isActive = false
        intensity = 0f
    }

    private fun between(random: Random, min: Float, max: Float) = min + random.nextFloat() * (max - min)

    companion object {
        const val MIN_STROKES = 2
        const val NORMAL_MAX_STROKES = 5
        const val MAX_STROKES = 7 // With the longest duration
        const val MAX_INTENSITY = 1.2f

        private const val RISE_TIME = 0.025f
        private const val FADES_UNTIL_DARK = 3.5f
        private const val CLOSING_TIME = 0.12f
        private const val MAX_ORIGIN_X = 0.20f
        private const val MAX_ORIGIN_Y = 0.12f
        private const val STROKE_SPREAD = 0.06f
    }
}
