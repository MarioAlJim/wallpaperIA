package com.wolf.wallpaper.storm

import kotlin.random.Random
import kotlin.math.sin
import kotlin.math.abs
import com.wolf.wallpaper.core.CustomColor
import com.wolf.wallpaper.core.StormObject

class StormCloud(
    val id: Int,
    var positionX: Float,
    var positionY: Float,
    var speedFactor: Float,
    var scale: Float,
    var opacity: Float,
    var textureIndex: Int
) : StormObject {

    var z: Float = 1.0f
    var layerIndex: Int = 0
    var subLayerIndex: Int = 0
    var flipX: Boolean = false
    var aspectStretch: Float = 1.0f
    var targetOpacity: Float = opacity
    var isFadingOut: Boolean = false

    // Drifting out for good: its replacement is already on the way in, so it is removed instead
    // of wrapping around once it is off screen.
    var isLeaving: Boolean = false

    // Whether it was far enough into the screen in the last frame, tracked by SceneManager
    var wasInView: Boolean = false

    // Multiplier over the horizontal travel, set by SceneManager to keep enough clouds on screen
    var travelScale: Float = 1.0f

    // Half the width of the drawn quad, in screen units
    val halfWidth: Float
        get() = scale * HALF_WIDTH_PER_SCALE * aspectStretch

    private var lastDynamicsSpeed = 1.0f

    var driftSpeed: Float = 0f
    var baseScale: Float = scale
    var basePositionY: Float = positionY
    var pulseTime: Float = 0f
    var onlyGrows: Boolean = true
    var isFullCloudMode: Boolean = false

    // What its layer asks for: every trip varies around these
    private var layerScale: Float = scale
    private var layerPositionY: Float = positionY

    // Exaggerated parallax: background clouds drift far slower and foreground clouds far faster,
    // since relative speed difference is the strongest depth cue for the human eye.
    val speedZFactor: Float
        get() = 0.15f + ((z - 0.3f) / 0.7f) * 1.30f

    private val flash = CloudFlash()
    val flashIntensity: Float
        get() = flash.intensity

    // Source of the flash light relative to the cloud's center, in screen units
    val flashOffsetX: Float
        get() = flash.x * 2f * halfWidth
    val flashOffsetY: Float
        get() = flash.y * scale

    val flashColor: FloatArray = floatArrayOf(1.0f, 1.0f, 1.0f)
    
    private var timeSinceLastFlash = 0f
    private var nextFlashDelay = 0f
    private var delayFrequency = 0 // Frequency that nextFlashDelay was computed for

    companion object {
        // The quad spans [-0.5, 0.5] and is drawn 2.4 times wider than the scale
        const val HALF_WIDTH_PER_SCALE = 1.2f
        private const val DRIFT_WIND_THRESHOLD = 0.1f

        const val MIN_SCALE = 0.43125f
        const val MAX_SCALE = 1.40625f
        private const val FULL_CLOUD_SCALE = 0.75f

        // How different a cloud can be from one trip to the next
        private const val SCALE_VARIATION = 0.25f
        private const val HEIGHT_VARIATION = 0.12f

        private val FLASH_COLORS = arrayOf(
            floatArrayOf(1.0f, 1.0f, 1.0f),
            floatArrayOf(0.4f, 0.6f, 1.0f),
            floatArrayOf(1.0f, 0.9f, 0.2f),
            floatArrayOf(1.0f, 0.2f, 0.2f),
            floatArrayOf(0.2f, 1.0f, 0.2f),
            floatArrayOf(0.8f, 0.3f, 1.0f)
        )
    }

    private fun frequencyToDelay(frequency: Int): Float {
        if (frequency <= 0) return Float.MAX_VALUE

        val baseDelay = when {
            frequency <= 25 -> {
                val t = frequency / 25f
                if (t <= 0.05f) 3600f else 60f - t * 40f
            }
            frequency <= 50 -> {
                val t = (frequency - 25) / 25f
                20f - t * 15f
            }
            frequency <= 75 -> {
                val t = (frequency - 50) / 25f
                5f - t * 3f
            }
            else -> {
                val t = (frequency - 75) / 25f
                2f - t * 1.75f
            }
        }
        val variance = 0.7f + Random.nextFloat() * 0.6f
        return baseDelay * variance
    }

    override fun update(deltaTime: Float) {
        // Default call using 0f windSpeed and 1f dynamicsSpeed to satisfy StormObject contract
        update(deltaTime, 0f, 1.0f, false, 0, 0)
    }

    fun update(
        deltaTime: Float,
        windSpeed: Float,
        dynamicsSpeed: Float = 1.0f,
        isCloudFlashEnabled: Boolean = false,
        flashFrequency: Int = 0,
        flashColorIndex: Int = 0,
        flashDuration: Int = 50
    ) {
        val windFactorOpacity = 1.0f + abs(windSpeed) * 2.5f
        val windFactorBreathing = 1.0f + abs(windSpeed) * 1.25f
        pulseTime += deltaTime * windFactorBreathing * 0.1f * dynamicsSpeed
        
        lastDynamicsSpeed = dynamicsSpeed
        applyBreathing()

        // Subtle vertical Y axis movement based on dynamicsSpeed
        positionY = basePositionY + sin(pulseTime * 0.5f) * 0.12f * baseScale * dynamicsSpeed

        positionX += netSpeed(windSpeed) * speedFactor * speedZFactor * travelScale * deltaTime
        
        // Smoothly transition opacity - decreased by 90% (base speed from 1.5f to 0.3375f) and scaled by dynamicsSpeed (min speed 20%)
        val activeFadeSpeed = 0.3375f * windFactorOpacity * (0.2f + 0.8f * dynamicsSpeed)
        if (isFadingOut) {
            opacity = (opacity - activeFadeSpeed * deltaTime).coerceAtLeast(0f)
        } else {
            if (opacity < targetOpacity) {
                opacity = (opacity + activeFadeSpeed * deltaTime).coerceAtMost(targetOpacity)
            } else if (opacity > targetOpacity) {
                opacity = (opacity - activeFadeSpeed * deltaTime).coerceAtLeast(targetOpacity)
            }
        }

        // Individual cloud flash logic
        if (isCloudFlashEnabled && flashFrequency > 0) {
            if (flashFrequency != delayFrequency) {
                // Rescale the current wait instead of finishing one computed for the old frequency
                val waitProgress = if (nextFlashDelay > 0f) {
                    (timeSinceLastFlash / nextFlashDelay).coerceIn(0f, 1f)
                } else {
                    0f
                }
                nextFlashDelay = frequencyToDelay(flashFrequency)
                timeSinceLastFlash = waitProgress * nextFlashDelay
                delayFrequency = flashFrequency
            }
            if (flash.isActive) {
                flash.update(deltaTime)
            } else {
                timeSinceLastFlash += deltaTime
                if (timeSinceLastFlash >= nextFlashDelay) {
                    flash.start(durationPercentage = flashDuration)

                    if (flashColorIndex == 6) {
                        val r = Random.nextFloat()
                        val g = Random.nextFloat()
                        val b = Random.nextFloat()
                        val max = maxOf(r, maxOf(g, b))
                        flashColor[0] = if (max > 0f) r / max else 1.0f
                        flashColor[1] = if (max > 0f) g / max else 1.0f
                        flashColor[2] = if (max > 0f) b / max else 1.0f
                    } else if (CustomColor.isCustom(flashColorIndex)) {
                        CustomColor.toFloats(flashColorIndex, flashColor)
                    } else {
                        val c = FLASH_COLORS.getOrElse(flashColorIndex) { FLASH_COLORS[0] }
                        flashColor[0] = c[0]
                        flashColor[1] = c[1]
                        flashColor[2] = c[2]
                    }
                    timeSinceLastFlash = 0f
                    nextFlashDelay = frequencyToDelay(flashFrequency)
                }
            }
        } else {
            flash.stop()
            nextFlashDelay = 0f
            delayFrequency = 0
            timeSinceLastFlash = 0f
        }
    }

    // Wind plus the cloud's own drift, which fades out as the wind picks up
    fun netSpeed(windSpeed: Float): Float {
        val driftInfluence = (1.0f - (abs(windSpeed) / DRIFT_WIND_THRESHOLD)).coerceIn(0f, 1f)
        return windSpeed + driftSpeed * driftInfluence
    }

    private fun variation(amount: Float): Float = (Random.nextFloat() * 2f - 1f) * amount

    private fun applyBreathing() {
        val breathingFactor = (sin(pulseTime) + 1.0f) * 0.5f
        val baseAmplitude = if (isFullCloudMode) 0.15f else 0.84375f
        val amplitude = baseAmplitude * lastDynamicsSpeed
        scale = if (onlyGrows) {
            baseScale * (1.0f + breathingFactor * amplitude)
        } else {
            baseScale * (1.0f - breathingFactor * amplitude)
        }
    }

    override fun render() {
        // Rendering is coordinated by StormRenderer using the StormCloud attributes
    }

    fun reset(
        startX: Float,
        aspectRatio: Float,
        textureCount: Int = 0,
        layer: Int? = null,
        subIndex: Int? = null,
        totalLayers: Int = 5,
        isFullCloudMode: Boolean = false,
        verticalT: Float? = null
    ) {
        val safeTotalLayers = if (totalLayers > 1) totalLayers else 5
        val l = (layer ?: Random.nextInt(safeTotalLayers)).coerceIn(0, safeTotalLayers - 1)
        val s = (subIndex ?: Random.nextInt(2)).coerceAtLeast(0)
        layerIndex = l
        subLayerIndex = s

        val startLayer = if (isFullCloudMode) safeTotalLayers / 2 else 0
        val effectiveRange = maxOf(1, safeTotalLayers - 1 - startLayer)
        val t = if (isFullCloudMode) {
            ((l - startLayer).toFloat() / effectiveRange.toFloat()).coerceIn(0f, 1f)
        } else {
            (l.toFloat() / (safeTotalLayers - 1).toFloat()).coerceIn(0f, 1f)
        }

        // Depth: each layer has a distinct depth band. Multiple clouds in the same layer get subtle offsets
        val stepZ = 0.65f / (safeTotalLayers - 1).toFloat()
        val zBase = 0.30f + l * stepZ
        val zOffset = s * 0.015f + Random.nextFloat() * 0.006f
        z = (zBase + zOffset).coerceIn(0.30f, 1.0f)

        positionX = startX
        speedFactor = Random.nextFloat() * 0.4f + 0.8f // Random speed factor between 0.8 and 1.2

        this.isFullCloudMode = isFullCloudMode

        // Scale: in full cloud mode, all clouds are large (maxScale down to 15% smaller, independent of Y/layer).
        // In landscape mode, scale is proportional to layer with natural jitter.
        val scaleMultiplier = if (isFullCloudMode) FULL_CLOUD_SCALE else 1.0f
        val minScale = MIN_SCALE * scaleMultiplier
        val maxScale = MAX_SCALE * scaleMultiplier
        baseScale = if (isFullCloudMode) {
            maxScale * (1.0f - Random.nextFloat() * 0.15f)
        } else {
            val nominalScale = minScale + (maxScale - minScale) * t
            val scaleJitter = (Random.nextFloat() * 0.05f - 0.025f) * scaleMultiplier
            (nominalScale + scaleJitter).coerceIn(minScale, maxScale)
        }
        scale = baseScale
        layerScale = baseScale

        // Vertical position Y: bottom (horizon, Y = 0.20) climbing to top (Y = 0.88)
        // In full cloud mode, distribute clouds uniformly across the full screen height [-0.80, 0.80]
        // instead of clustering on the 3 discrete depth layers.
        val minY = if (isFullCloudMode) -0.80f else 0.20f
        val maxY = if (isFullCloudMode) 0.80f else 0.88f
        val effectiveYT = if (isFullCloudMode) (verticalT ?: t).coerceIn(0f, 1f) else t
        val nominalY = minY + (maxY - minY) * effectiveYT
        val yJitter = if (isFullCloudMode) Random.nextFloat() * 0.10f - 0.05f else Random.nextFloat() * 0.06f - 0.03f
        positionY = if (isFullCloudMode) {
            (nominalY + yJitter).coerceIn(-0.85f, 0.85f)
        } else {
            (nominalY + yJitter).coerceIn(0.18f, 0.95f)
        }
        basePositionY = positionY
        layerPositionY = nominalY

        // Form variation (Punto 3): flipX and aspect ratio stretch
        flipX = Random.nextBoolean()
        aspectStretch = Random.nextFloat() * 0.22f + 0.89f

        targetOpacity = ((Random.nextFloat() * 0.3f + 0.55f) * 2.0f * (0.6f + 0.4f * z)).coerceAtMost(1.0f)
        opacity = targetOpacity
        isFadingOut = false
        isLeaving = false
        travelScale = 1.0f

        driftSpeed = Random.nextFloat() * 0.06f - 0.03f
        pulseTime = Random.nextFloat() * 10f
        onlyGrows = Random.nextBoolean()

        if (textureCount > 1) {
            textureIndex = Random.nextInt(textureCount)
        }
    }

    // Sends the cloud to just outside the edge it will drift in from, looking like another one.
    // [shiftX] is the parallax offset it is drawn with.
    fun wrap(aspectRatio: Float, windSpeed: Float, textureCount: Int = 0, shiftX: Float = 0f) {
        if (textureCount > 1) {
            // Pick a different texture to guarantee visual alternation across cycles
            textureIndex = (textureIndex + 1 + Random.nextInt(textureCount - 1)) % textureCount
        }
        flipX = Random.nextBoolean()
        aspectStretch = Random.nextFloat() * 0.22f + 0.89f

        driftSpeed = Random.nextFloat() * 0.06f - 0.03f
        pulseTime = Random.nextFloat() * 10f
        onlyGrows = Random.nextBoolean()

        speedFactor = Random.nextFloat() * 0.6f + 0.7f
        val scaleLimit = if (isFullCloudMode) FULL_CLOUD_SCALE else 1.0f
        baseScale = (layerScale * (1f + variation(SCALE_VARIATION))).coerceIn(MIN_SCALE * scaleLimit, MAX_SCALE * scaleLimit)
        basePositionY = if (isFullCloudMode) {
            (layerPositionY + variation(HEIGHT_VARIATION)).coerceIn(-0.85f, 0.85f)
        } else {
            (layerPositionY + variation(HEIGHT_VARIATION)).coerceIn(0.18f, 0.95f)
        }
        positionY = basePositionY

        // The breathing phase just changed: size it now so the edge below matches what is drawn
        applyBreathing()
        val offscreenX = aspectRatio + halfWidth
        positionX = (if (netSpeed(windSpeed) >= 0f) -offscreenX else offscreenX) - shiftX
    }
}
