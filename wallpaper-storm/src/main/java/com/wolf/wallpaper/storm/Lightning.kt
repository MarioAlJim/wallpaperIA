package com.wolf.wallpaper.storm

import kotlin.math.exp
import kotlin.random.Random
import com.wolf.wallpaper.core.StormObject

class Lightning(
    var positionX: Float = 0f,
    var positionY: Float = 0f,
    var scaleX: Float = 1.0f,
    var scaleY: Float = 1.0f,
    var duration: Float = 0.25f,
    var intensity: Float = 1.0f,
    var selectedTextureIndex: Int = 0,
    var selectedColorIndex: Int = 0,
    var rotationAngle: Float = 0f,
    var growthProgress: Float = 1.0f,
    var isInternalOnly: Boolean = false
) : StormObject {

    var customColor: FloatArray? = null
    var parentCloud: StormCloud? = null
    var z: Float = 1.0f
    var relativeOffsetX: Float = 0f
    var relativeOffsetY: Float = 0f

    // Drawn flipped horizontally, so the same image gives two different bolts
    var mirrored: Boolean = false

    private var age = 0f
    private var growthTime = MAX_GROWTH_TIME
    private var strokeCount = 0
    private val strokeStart = FloatArray(MAX_STROKES)
    private val strokePeak = FloatArray(MAX_STROKES)
    private val strokeFade = FloatArray(MAX_STROKES)
    var isActive = false
        private set
    override fun update(deltaTime: Float) {
        if (!isActive) return

        val parent = parentCloud
        if (parent != null && !parent.isFadingOut) {
            positionX = parent.positionX + relativeOffsetX
            positionY = (parent.positionY + relativeOffsetY) - scaleY * 0.5f
            z = parent.z
        }

        age += deltaTime
        if (age >= duration) {
            isActive = false
            parentCloud = null
        } else {
            growthProgress = (age / growthTime).coerceIn(0f, 1f)

            var total = 0f
            for (i in 0 until strokeCount) {
                val strokeAge = age - strokeStart[i]
                if (strokeAge <= 0f) break
                // The first stroke stays at its brightest until the bolt has reached its full length
                val riseTime = if (i == 0) growthTime else RISE_TIME
                total += strokePeak[i] *
                    if (strokeAge < riseTime) strokeAge / riseTime else exp(-(strokeAge - riseTime) / strokeFade[i])
            }
            // Ends at exactly zero instead of cutting off the last of the exponential fade
            val closing = ((duration - age) / (duration * CLOSING_FRACTION)).coerceAtMost(1f)
            intensity = (total * closing).coerceIn(0f, 1f)
        }
    }

    /**
     * Rolls a new flicker: a full strength stroke followed by a few weaker ones at irregular
     * times, the last of them fading more slowly. Call it once [duration] is known.
     */
    private fun startStrokes() {
        intensity = 0f
        growthTime = minOf(MAX_GROWTH_TIME, duration * 0.2f)
        val span = duration * STROKES_FRACTION
        val maxCount = (1 + (span / MIN_STROKE_GAP).toInt()).coerceIn(2, MAX_STROKES)
        strokeCount = Random.nextInt(2, maxCount + 1)
        val gap = span / (strokeCount - 1)
        for (i in 0 until strokeCount) {
            val isLast = i == strokeCount - 1
            strokeStart[i] = if (i == 0) 0f else gap * (i - 0.4f * Random.nextFloat())
            strokePeak[i] = if (i == 0) 1f else 0.4f + Random.nextFloat() * 0.5f
            strokeFade[i] = if (isLast) duration * 0.18f else gap * (0.25f + Random.nextFloat() * 0.3f)
        }
    }

    override fun render() {
        // Coordinated by StormRenderer
    }
    fun trigger(aspectRatio: Float, textureCount: Int, colorIndex: Int, durationPercentage: Int = 30, isInternalOnly: Boolean = false, imageAspects: FloatArray? = null, sideStartY: ((Boolean) -> Float?)? = null) {
        this.isInternalOnly = isInternalOnly
        isActive = true
        age = 0f
        growthProgress = 0.0f
        parentCloud = null
        z = 1.0f
        relativeOffsetX = 0f
        relativeOffsetY = 0f
        
        val baseMin = if (durationPercentage <= 50) {
            0.15f + (durationPercentage / 50f) * 0.15f
        } else {
            0.30f + ((durationPercentage - 50) / 50f) * 0.70f
        }
        val baseMax = baseMin + 0.15f
        duration = kotlin.random.Random.nextFloat() * (baseMax - baseMin) + baseMin
        
        startStrokes()

        selectedTextureIndex = pickTextureIndex(textureCount)
        mirrored = Random.nextBoolean()
        selectedColorIndex = colorIndex
        if (colorIndex == 6) {
            val r = kotlin.random.Random.nextFloat()
            val g = kotlin.random.Random.nextFloat()
            val b = kotlin.random.Random.nextFloat()
            val max = maxOf(r, maxOf(g, b))
            val normR = if (max > 0f) r / max else 1.0f
            val normG = if (max > 0f) g / max else 1.0f
            val normB = if (max > 0f) b / max else 1.0f
            customColor = floatArrayOf(normR, normG, normB, 1.0f)
        } else {
            customColor = null
        }
        
        val startX: Float
        val startY: Float
        
        var borderType = kotlin.random.Random.nextInt(3)
        // From a side only where a cloud hides where it starts
        val cloudY = if (borderType != 0) sideStartY?.invoke(borderType == 1) else null
        if (sideStartY != null && cloudY == null) borderType = 0
        when (borderType) {
            0 -> { // Top border
                startX = (kotlin.random.Random.nextFloat() * 2.0f - 1.0f) * aspectRatio
                startY = 1.0f
                rotationAngle = kotlin.random.Random.nextFloat() * 30f - 15f // -15 to +15 degrees
            }
            1 -> { // Left border
                startX = -aspectRatio
                startY = cloudY ?: kotlin.random.Random.nextFloat() * 0.6f + 0.3f // upper part: 0.3 to 0.9
                rotationAngle = kotlin.random.Random.nextFloat() * 15f + 5f // +5 to +20 degrees (shoots down-right)
            }
            else -> { // Right border
                startX = aspectRatio
                startY = cloudY ?: kotlin.random.Random.nextFloat() * 0.6f + 0.3f // upper part: 0.3 to 0.9
                rotationAngle = -(kotlin.random.Random.nextFloat() * 15f + 5f) // -5 to -20 degrees (shoots down-left)
            }
        }

        setSize(MIN_EDGE_BOLT_LENGTH, MAX_EDGE_BOLT_LENGTH, aspectRatio, imageAspects)

        // Adjust positionX so that the lightning is cut off but always visible
        val maxOffset = (scaleX * 0.25f).coerceAtMost(aspectRatio * 0.5f)
        positionX = when (borderType) {
            1 -> -aspectRatio + maxOffset // Left border
            2 -> aspectRatio - maxOffset // Right border
            else -> startX.coerceIn(-aspectRatio + maxOffset, aspectRatio - maxOffset) // Top border
        }
        positionY = startY - scaleY * 0.5f
    }

    fun triggerAt(touchX: Float, touchY: Float, aspectRatio: Float, textureCount: Int, colorIndex: Int, durationPercentage: Int = 30, isInternalOnly: Boolean = false, imageAspects: FloatArray? = null, sideStartY: ((Boolean) -> Float?)? = null) {
        this.isInternalOnly = isInternalOnly
        isActive = true
        age = 0f
        growthProgress = 0.0f
        parentCloud = null
        z = 1.0f
        relativeOffsetX = 0f
        relativeOffsetY = 0f
        
        val baseMin = if (durationPercentage <= 50) {
            0.15f + (durationPercentage / 50f) * 0.15f
        } else {
            0.30f + ((durationPercentage - 50) / 50f) * 0.70f
        }
        val baseMax = baseMin + 0.15f
        duration = kotlin.random.Random.nextFloat() * (baseMax - baseMin) + baseMin
        
        startStrokes()

        selectedTextureIndex = pickTextureIndex(textureCount)
        mirrored = Random.nextBoolean()
        selectedColorIndex = colorIndex
        if (colorIndex == 6) {
            val r = kotlin.random.Random.nextFloat()
            val g = kotlin.random.Random.nextFloat()
            val b = kotlin.random.Random.nextFloat()
            val max = maxOf(r, maxOf(g, b))
            val normR = if (max > 0f) r / max else 1.0f
            val normG = if (max > 0f) g / max else 1.0f
            val normB = if (max > 0f) b / max else 1.0f
            customColor = floatArrayOf(normR, normG, normB, 1.0f)
        } else {
            customColor = null
        }

        val minHeight = 2.0f * 0.30f // 30% of screen height (0.60f)
        val maxHeight = 2.0f * 1.50f // 150% of screen height (3.00f)

        var borderType = if (touchY > 0.4f) {
            0 // Top border only
        } else {
            val rand = kotlin.random.Random.nextInt(2)
            if (touchX < -aspectRatio / 3f) {
                if (rand == 0) 0 else 1 // Top or Left
            } else if (touchX > aspectRatio / 3f) {
                if (rand == 0) 0 else 2 // Top or Right
            } else {
                0
            }
        }

        // From a side only if a cloud hides where it starts, and at an angle a bolt could have
        val cloudY = if (borderType != 0) sideStartY?.invoke(borderType == 1) else null
        val cloudAngle = if (cloudY != null) {
            kotlin.math.atan2(touchX + (if (borderType == 1) aspectRatio else -aspectRatio), cloudY - touchY) / DEG_TO_RAD_F
        } else {
            0f
        }
        if (sideStartY != null && (cloudY == null || kotlin.math.abs(cloudAngle) > MAX_TOUCH_ANGLE)) borderType = 0

        val startX: Float
        val startY: Float

        when (borderType) {
            0 -> { // Top border
                rotationAngle = kotlin.random.Random.nextFloat() * 30f - 15f // -15 to +15 degrees
                val rad = rotationAngle * DEG_TO_RAD_F
                scaleY = ((1.0f - touchY) / kotlin.math.cos(rad)).coerceIn(minHeight, maxHeight)
                startX = touchX - scaleY * kotlin.math.sin(rad)
                startY = 1.0f
            }
            1 -> { // Left border
                rotationAngle = if (cloudY != null) cloudAngle else kotlin.random.Random.nextFloat() * 15f + 10f // +10 to +25 degrees (shoots down-right)
                val rad = rotationAngle * DEG_TO_RAD_F
                scaleY = ((touchX + aspectRatio) / kotlin.math.sin(rad)).coerceIn(minHeight, maxHeight)
                startY = cloudY ?: (touchY + scaleY * kotlin.math.cos(rad)).coerceIn(0.3f, 1.0f)
                startX = -aspectRatio
            }
            else -> { // Right border
                rotationAngle = if (cloudY != null) cloudAngle else -(kotlin.random.Random.nextFloat() * 15f + 10f) // -10 to -25 degrees (shoots down-left)
                val rad = rotationAngle * DEG_TO_RAD_F
                scaleY = ((touchX - aspectRatio) / kotlin.math.sin(rad)).coerceIn(minHeight, maxHeight)
                startY = cloudY ?: (touchY + scaleY * kotlin.math.cos(rad)).coerceIn(0.3f, 1.0f)
                startX = aspectRatio
            }
        }

        // Keep the proportions of the image
        scaleX = scaleY * imageAspect(imageAspects)

        // Adjust positionX so that the lightning is cut off but always visible
        val maxOffset = (scaleX * 0.25f).coerceAtMost(aspectRatio * 0.5f)
        positionX = when (borderType) {
            1 -> -aspectRatio + maxOffset // Left border
            2 -> aspectRatio - maxOffset // Right border
            else -> startX.coerceIn(-aspectRatio + maxOffset, aspectRatio - maxOffset) // Top border
        }
        positionY = startY - scaleY * 0.5f
    }

    fun triggerFromCloud(
        cloud: StormCloud,
        aspectRatio: Float,
        textureCount: Int,
        colorIndex: Int,
        durationPercentage: Int = 30,
        isInternalOnly: Boolean = false,
        imageAspects: FloatArray? = null
    ) {
        this.isInternalOnly = isInternalOnly
        isActive = true
        age = 0f
        growthProgress = 0.0f
        
        val baseMin = if (durationPercentage <= 50) {
            0.15f + (durationPercentage / 50f) * 0.15f
        } else {
            0.30f + ((durationPercentage - 50) / 50f) * 0.70f
        }
        val baseMax = baseMin + 0.15f
        duration = kotlin.random.Random.nextFloat() * (baseMax - baseMin) + baseMin
        
        startStrokes()

        selectedTextureIndex = pickTextureIndex(textureCount)
        mirrored = Random.nextBoolean()
        selectedColorIndex = colorIndex
        if (colorIndex == 6) {
            val r = kotlin.random.Random.nextFloat()
            val g = kotlin.random.Random.nextFloat()
            val b = kotlin.random.Random.nextFloat()
            val max = maxOf(r, maxOf(g, b))
            val normR = if (max > 0f) r / max else 1.0f
            val normG = if (max > 0f) g / max else 1.0f
            val normB = if (max > 0f) b / max else 1.0f
            customColor = floatArrayOf(normR, normG, normB, 1.0f)
        } else {
            customColor = null
        }
        
        parentCloud = cloud
        z = cloud.z
        
        // Center with slight random offset under the cloud
        val cloudWidth = cloud.scale * 2.4f
        relativeOffsetX = (kotlin.random.Random.nextFloat() * 2.0f - 1.0f) * (cloudWidth * 0.25f)
        relativeOffsetY = -cloud.scale * 0.1f // spawn slightly below the center
        
        positionX = cloud.positionX + relativeOffsetX
        positionY = cloud.positionY + relativeOffsetY
        
        // Shorter the further away the cloud is
        setSize(MIN_CLOUD_BOLT_LENGTH * z, MAX_CLOUD_BOLT_LENGTH * z, aspectRatio, imageAspects)

        rotationAngle = kotlin.random.Random.nextFloat() * 20f - 10f // -10 to +10 degrees
        
        // Adjust positionY so that the lightning shoots downwards from its starting point
        positionY = positionY - scaleY * 0.5f
    }

    // Random length within the range, with the proportions of the image and never so wide that it
    // fills the screen from side to side
    private fun setSize(minLength: Float, maxLength: Float, aspectRatio: Float, imageAspects: FloatArray?) {
        val imageAspect = imageAspect(imageAspects)
        val length = minLength + Random.nextFloat() * (maxLength - minLength)
        scaleY = minOf(length, 2f * aspectRatio * MAX_BOLT_WIDTH / imageAspect)
        scaleX = scaleY * imageAspect
    }

    // Width / height of the selected image
    private fun imageAspect(aspects: FloatArray?): Float =
        if (aspects == null || aspects.isEmpty()) DEFAULT_IMAGE_ASPECT else aspects[selectedTextureIndex % aspects.size]

    companion object {
        private const val DEFAULT_IMAGE_ASPECT = 0.60f

        // Lengths in units of half the screen height
        private const val MIN_EDGE_BOLT_LENGTH = 0.6f
        const val MAX_EDGE_BOLT_LENGTH = 1.7f
        private const val MIN_CLOUD_BOLT_LENGTH = 0.6f
        const val MAX_CLOUD_BOLT_LENGTH = 1.3f
        private const val MAX_TOUCH_ANGLE = 40f
        const val MAX_BOLT_WIDTH = 0.8f // Of the screen width

        private const val DEG_TO_RAD_F = (Math.PI / 180.0).toFloat()

        private const val MAX_STROKES = 4
        private const val MIN_STROKE_GAP = 0.06f
        private const val STROKES_FRACTION = 0.6f // Part of the duration in which strokes can start
        private const val RISE_TIME = 0.02f
        private const val MAX_GROWTH_TIME = 0.05f
        private const val CLOSING_FRACTION = 0.2f

        private var lastTextureIndex = -1

        /** Random image, never the same one twice in a row. */
        @Synchronized
        fun pickTextureIndex(textureCount: Int): Int {
            if (textureCount <= 1) return 0
            val last = lastTextureIndex
            val index = if (last in 0 until textureCount) {
                (last + 1 + Random.nextInt(textureCount - 1)) % textureCount
            } else {
                Random.nextInt(textureCount)
            }
            lastTextureIndex = index
            return index
        }
    }
}
