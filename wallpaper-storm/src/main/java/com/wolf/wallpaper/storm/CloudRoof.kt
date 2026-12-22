package com.wolf.wallpaper.storm

import kotlin.math.ceil
import kotlin.random.Random

/**
 * Row of dark clouds along the top edge of the screen, so there is never a gap above the other
 * clouds. They do not count as part of the clouds the user chose.
 */
class CloudRoof {
    val clouds = mutableListOf<StormCloud>()
    private var opacity = 0f

    fun update(deltaTime: Float, aspectRatio: Float, windSpeed: Float, isWanted: Boolean, textureCount: Int) {
        val target = if (isWanted) MAX_OPACITY else 0f
        val step = FADE_SPEED * deltaTime
        opacity = if (opacity < target) minOf(opacity + step, target) else maxOf(opacity - step, target)
        if (opacity <= 0f) {
            clouds.clear()
            return
        }

        val count = cloudCount(aspectRatio)
        if (clouds.size != count) fill(count, textureCount)
        // They keep the same distance between them, so no gap can open
        val row = count * SPACING
        val travel = (windSpeed * WIND_SHARE + DRIFT_SPEED) * deltaTime
        for (cloud in clouds) {
            cloud.positionX += travel
            cloud.opacity = opacity
            if (cloud.positionX > row / 2f) {
                cloud.positionX -= row
                changeLook(cloud, textureCount)
            } else if (cloud.positionX < -row / 2f) {
                cloud.positionX += row
                changeLook(cloud, textureCount)
            }
        }
    }

    /** Shows it at once, with other clouds, instead of fading in. */
    fun renew(aspectRatio: Float, isWanted: Boolean, textureCount: Int) {
        clouds.clear()
        opacity = if (isWanted) MAX_OPACITY else 0f
        update(0f, aspectRatio, 0f, isWanted, textureCount)
    }

    // The extra ones come and go out of sight, also when the screen is swiped or tilted
    private fun cloudCount(aspectRatio: Float): Int = ceil(aspectRatio * 2f / SPACING).toInt() + 4

    private fun fill(count: Int, textureCount: Int) {
        clouds.clear()
        for (i in 0 until count) {
            val cloud = StormCloud(i, (i + 0.5f - count / 2f) * SPACING, HEIGHT, 1f, MIN_SCALE, opacity, 0)
            cloud.z = DEPTH
            changeLook(cloud, textureCount)
            clouds.add(cloud)
        }
    }

    private fun changeLook(cloud: StormCloud, textureCount: Int) {
        cloud.textureIndex = if (textureCount > 1) Random.nextInt(textureCount) else 0
        cloud.flipX = Random.nextBoolean()
        cloud.scale = MIN_SCALE + Random.nextFloat() * SCALE_RANGE
        cloud.positionY = HEIGHT + Random.nextFloat() * HEIGHT_RANGE
    }

    private companion object {
        const val MAX_OPACITY = 0.95f
        const val FADE_SPEED = 0.5f
        const val SPACING = 0.45f
        const val DEPTH = 0.3f
        const val MIN_SCALE = 0.42f
        const val SCALE_RANGE = 0.12f
        const val HEIGHT = 0.96f
        const val HEIGHT_RANGE = 0.04f
        const val WIND_SHARE = 0.15f
        const val DRIFT_SPEED = 0.004f
    }
}
