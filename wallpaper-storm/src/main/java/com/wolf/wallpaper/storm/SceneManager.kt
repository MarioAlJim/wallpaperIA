package com.wolf.wallpaper.storm

import android.content.Context
import com.wolf.wallpaper.core.ConfigProvider
import com.wolf.wallpaper.core.StormLimits
import com.wolf.wallpaper.storm.StormCloud
import kotlin.math.abs
import kotlin.random.Random

class SceneManager(
    private val context: Context?,
    val configProvider: ConfigProvider
) {
    companion object {
        // Variable Storm Mode phase timings (seconds) based on duration mode (0: Corta, 1: Media, 2: Larga)
        const val DURATION_CORTA = 0
        const val DURATION_MEDIA = 1
        const val DURATION_LARGA = 2

        // Current-value smoothing rate (lerp fraction per second)
        private const val VALUE_LERP_RATE = 5f

        // Wind angle / cloud drift
        private const val MAX_WIND_ANGLE_DEGREES = 35f
        private const val MAX_CLOUD_WIND_SPEED = 0.15f
        private const val CLOUD_WRAP_MARGIN = 0.02f

        // What a gust at full strength adds to the rain and the clouds
        private const val GUST_ANGLE_DEGREES = 14f
        private const val GUST_RAIN_SPEED = 0.35f
        private const val GUST_CLOUD_SPEED = 0.7f

        // Clouds on screen: with N clouds chosen, at least N - 2 (and never less than 1) stay visible
        private const val MAX_HIDDEN_CLOUDS = 2
        // Part of the drawn width that is solid cloud (the textures fade out towards the sides)
        private const val CLOUD_BODY_FRACTION = 0.8f
        // A cloud counts as visible when it covers this much of the screen width (or of its own, if smaller)
        private const val CLOUD_VISIBLE_FRACTION = 0.3f
        private const val CLOUD_VISIBLE_MIN_OPACITY = 0.4f
        // Extra speed while a cloud is out of view, so it comes back sooner
        private const val CLOUD_HIDDEN_SPEED_BOOST = 1.5f
        // Distance to the edge (fraction of half the screen) over which a cloud that must stay slows down
        private const val CLOUD_BRAKE_FRACTION = 0.5f
        private const val CLOUD_TRAVEL_LERP_RATE = 3f
        // Parallax: how far a full swipe moves the closest clouds (fraction of half the screen)
        private const val CLOUD_SWIPE_SHIFT = 0.3f

        /** Share of the parallax movement that reaches depth [z]: 0.2 at the back, 1 at the front. */
        fun parallaxDepthFactor(z: Float): Float = 0.2f + 0.8f * ((z - 0.3f) / 0.7f).coerceIn(0f, 1f)

        fun minVisibleClouds(count: Int): Int = if (count <= 0) 0 else maxOf(1, count - MAX_HIDDEN_CLOUDS)

        // Wind lines
        private const val WIND_LINES_MIN_INTENSITY = 50
        private const val WIND_LINES_MAX_COUNT = 8
        private const val WIND_LINES_HARD_CAP = 15

        // Variable Storm Mode target ranges (calm -> burst), mixed by transition factor
        private const val VARIABLE_CLOUD_DENSITY_CALM = 40
        private const val VARIABLE_CLOUD_DENSITY_BURST = 90
        private const val VARIABLE_RAIN_INTENSITY_CALM = 15
        private const val VARIABLE_RAIN_INTENSITY_BURST = 95
        private const val VARIABLE_LIGHTNING_FREQ_CALM = 10
        private const val VARIABLE_LIGHTNING_FREQ_BURST = 85
        private const val VARIABLE_CLOUD_FLASH_FREQ_CALM = 10
        private const val VARIABLE_CLOUD_FLASH_FREQ_BURST = 80
        private const val VARIABLE_WIND_INTENSITY_CALM = 15
        private const val VARIABLE_WIND_INTENSITY_BURST = 95
        private const val VARIABLE_RAIN_SPEED_CALM = 35
        private const val VARIABLE_RAIN_SPEED_BURST = 85

        private const val NUM_CLOUD_LAYERS = 5

        // Bolts out of clouds
        private const val SIDE_START = 0.3f // Fraction of half the screen, from the middle
        private const val MIN_TOUCH_BOLT = 0.3f
        private const val MAX_TOUCH_ANGLE = 40f

        // Maximum cloud textures loaded in pool to optimize startup time and VRAM usage
        const val MAX_CLOUD_TEXTURES = 12

        // Maximum lightning textures loaded in pool to optimize startup time and VRAM usage
        const val MAX_LIGHTNING_TEXTURES = 12

        private const val MAX_RAIN_DROP_COUNT = 1000

        // Depth comparators (cached to eliminate per-frame allocations)
        private val CLOUD_DEPTH_COMPARATOR = Comparator<StormCloud> { a, b -> a.z.compareTo(b.z) }
        private val WIND_LINE_DEPTH_COMPARATOR = Comparator<WindLine> { a, b -> a.z.compareTo(b.z) }
    }

    private val clouds = mutableListOf<StormCloud>()
    private val activeCloudsScratch = mutableListOf<StormCloud>()
    private val fadingCloudsScratch = mutableListOf<StormCloud>()
    private val roof = CloudRoof()
    private val rainDrops = mutableListOf<RainDrop>()
    private val rainProjectedXBuffer = FloatArray(MAX_RAIN_DROP_COUNT)
    private val windLines = mutableListOf<WindLine>()
    private var cloudsNeedSorting = true
    private var targetCloudCount = 0
    private var cloudSwipeOffset = 0f
    private var cloudGyroX = 0f
    private var windLinesNeedSorting = true
    val lightnings = List(6) { Lightning() }
    val lightning: Lightning get() = lightnings[0]

    /** Width / height of each loaded bolt image, set by the renderer. */
    var lightningImageAspects: FloatArray? = null

    /** False while the bolt images are still loading: no bolt is triggered until they can be drawn. */
    var lightningReady = true
    
    private var cloudDensity = -1
    private var rainIntensity = -1
    private var maxRainIntensity = 100
    private var lightningFrequency = -1
    private var cloudFlashFrequency = -1
    private var windDirection = -1
    private var windIntensity = -1
    private var rainSpeed = -1

    private var targetWindAngle = 0f
    private var targetRainSpeed = 50f
    private var currentWindAngle = 0f
    private var currentRainSpeed = 50f
    private val windGust = WindGust()
    
    private var timeSinceLastLightning = 0f
    private var nextLightningDelay = 0f
    private var aspectRatio = 1.0f
    private var viewWidth = 0
    private var viewHeight = 0
    @Volatile
    private var pendingTouch: Pair<Float, Float>? = null

    enum class VariableStormPhase {
        CALM,
        TRANSITION_TO_MEDIUM_UP,
        MEDIUM_UP,
        TRANSITION_TO_CHAOTIC,
        CHAOTIC,
        TRANSITION_TO_MEDIUM_DOWN,
        MEDIUM_DOWN,
        TRANSITION_TO_CALM
    }

    // Variable Storm Mode cycle state variables
    private var stormCycleTime = 0f
    private var stormPhase = VariableStormPhase.CALM
    private var isBurstActive = false
    private var currentBurstWindDirection = 2
    private var stormTransitionFactor = 0f
    private var lastBackgroundIndex = -1

    fun getCalmDuration(): Float = when (configProvider.getStormVariableDuration()) {
        DURATION_CORTA -> 20.0f
        DURATION_LARGA -> 100.0f
        else -> 50.0f
    }

    fun getMediumDuration(): Float = when (configProvider.getStormVariableDuration()) {
        DURATION_CORTA -> 15.0f
        DURATION_LARGA -> 60.0f
        else -> 30.0f
    }

    fun getChaoticDuration(): Float = when (configProvider.getStormVariableDuration()) {
        DURATION_CORTA -> 15.0f
        DURATION_LARGA -> 45.0f
        else -> 25.0f
    }

    fun getTransitionDuration(): Float = when (configProvider.getStormVariableDuration()) {
        DURATION_CORTA -> 5.0f
        DURATION_LARGA -> 15.0f
        else -> 10.0f
    }

    fun getStormPhase(): VariableStormPhase = stormPhase
    fun getStormTransitionFactor(): Float = stormTransitionFactor

    init {
        updateFromConfig()
        currentWindAngle = targetWindAngle
        currentRainSpeed = targetRainSpeed
        lastBackgroundIndex = configProvider.getBackgroundIndex()
        setupNextLightningDelay()
    }

    private fun getCloudLayer(index: Int, totalCount: Int, isFullCloud: Boolean): Int {
        val startLayer = if (isFullCloud) NUM_CLOUD_LAYERS / 2 else 0
        val activeLayerRange = NUM_CLOUD_LAYERS - startLayer
        return if (totalCount <= 1) {
            startLayer + activeLayerRange / 2
        } else if (totalCount <= activeLayerRange) {
            startLayer + (index * (activeLayerRange - 1)) / (totalCount - 1)
        } else {
            startLayer + (index * activeLayerRange) / totalCount
        }
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        // Also called every time the wallpaper comes back into view: with the same size the scene
        // carries on where it was instead of forming all over again.
        if (width == viewWidth && height == viewHeight) return
        viewWidth = width
        viewHeight = height
        aspectRatio = if (height > 0) width.toFloat() / height.toFloat() else 1.0f
        arrangeScene()
    }

    /** The wallpaper is seen again after a while: shows another sky, with other clouds in other places. */
    fun onReturnToView() {
        if (viewWidth > 0 && viewHeight > 0) arrangeScene()
    }

    // Spreads the clouds and the rain over the whole screen
    private fun arrangeScene() {
        clouds.removeAll { it.isFadingOut || it.isLeaving }
        val textureCount = getCloudTextureCount()
        val count = clouds.size
        val isFullCloud = (configProvider.getBackgroundIndex() == 0)
        val layerCounts = IntArray(NUM_CLOUD_LAYERS)
        for (i in 0 until count) {
            layerCounts[getCloudLayer(i, count, isFullCloud)]++
        }
        val currentLayerCounters = IntArray(NUM_CLOUD_LAYERS)
        // Each layer starts somewhere else, or every sky would look alike
        val layerShifts = FloatArray(NUM_CLOUD_LAYERS) { Random.nextFloat() * aspectRatio * 2f }
        for (i in 0 until count) {
            val layer = getCloudLayer(i, count, isFullCloud)
            val subIndex = currentLayerCounters[layer]++
            val cloudsInThisLayer = layerCounts[layer]
            val slotWidth = (aspectRatio * 2f) / maxOf(1, cloudsInThisLayer)
            val slotCenter = -aspectRatio + slotWidth * (subIndex + 0.5f)
            val jitter = (Random.nextFloat() * 0.4f - 0.2f) * slotWidth
            val startX = (slotCenter + jitter + layerShifts[layer] + aspectRatio).mod(aspectRatio * 2f) - aspectRatio
            val verticalT = if (isFullCloud) {
                if (count <= 1) 0.5f else (i + 0.5f) / count.toFloat()
            } else {
                null
            }
            clouds[i].reset(
                startX,
                aspectRatio,
                textureCount = textureCount,
                layer = layer,
                subIndex = subIndex,
                totalLayers = NUM_CLOUD_LAYERS,
                isFullCloudMode = isFullCloud,
                verticalT = verticalT
            )
        }
        cloudsNeedSorting = true
        roof.renew(aspectRatio, targetCloudCount > 0, textureCount)
        val allowFallback = configProvider.getRainSpawnMode() != 1
        var activeCount = 0
        rainDrops.removeAll { it.isRetiring }
        for (drop in rainDrops) {
            drop.reset(aspectRatio, currentWindAngle, currentRainSpeed, startOnScreen = true, spawnCloud = getSpawnCloudForDrop(), allowFallbackToEdge = allowFallback, existingProjectedX = rainProjectedXBuffer, activeCount = activeCount)
            if (activeCount < rainProjectedXBuffer.size) {
                rainProjectedXBuffer[activeCount++] = drop.getProjectedX()
            }
        }
        windLines.clear()
        windLinesNeedSorting = true
    }

    fun update(deltaTime: Float) {
        val touch = pendingTouch
        if (touch != null && lightningReady) {
            pendingTouch = null
            if (configProvider.isInteractiveLightningEnabled()) {
                triggerInteractiveLightning(touch.first, touch.second)
            }
        }

        if (configProvider.isStormVariableEnabled()) {
            val calmDur = getCalmDuration()
            val medDur = getMediumDuration()
            val chaoDur = getChaoticDuration()
            val transDur = getTransitionDuration()

            stormCycleTime += deltaTime

            var advancing = true
            while (advancing) {
                val currentPhaseDuration = when (stormPhase) {
                    VariableStormPhase.CALM -> calmDur
                    VariableStormPhase.TRANSITION_TO_MEDIUM_UP -> transDur
                    VariableStormPhase.MEDIUM_UP -> medDur
                    VariableStormPhase.TRANSITION_TO_CHAOTIC -> transDur
                    VariableStormPhase.CHAOTIC -> chaoDur
                    VariableStormPhase.TRANSITION_TO_MEDIUM_DOWN -> transDur
                    VariableStormPhase.MEDIUM_DOWN -> medDur
                    VariableStormPhase.TRANSITION_TO_CALM -> transDur
                }

                if (stormCycleTime >= currentPhaseDuration) {
                    stormCycleTime -= currentPhaseDuration
                    stormPhase = when (stormPhase) {
                        VariableStormPhase.CALM -> {
                            currentBurstWindDirection = if (Random.nextBoolean()) 2 else 0
                            VariableStormPhase.TRANSITION_TO_MEDIUM_UP
                        }
                        VariableStormPhase.TRANSITION_TO_MEDIUM_UP -> VariableStormPhase.MEDIUM_UP
                        VariableStormPhase.MEDIUM_UP -> VariableStormPhase.TRANSITION_TO_CHAOTIC
                        VariableStormPhase.TRANSITION_TO_CHAOTIC -> VariableStormPhase.CHAOTIC
                        VariableStormPhase.CHAOTIC -> VariableStormPhase.TRANSITION_TO_MEDIUM_DOWN
                        VariableStormPhase.TRANSITION_TO_MEDIUM_DOWN -> VariableStormPhase.MEDIUM_DOWN
                        VariableStormPhase.MEDIUM_DOWN -> VariableStormPhase.TRANSITION_TO_CALM
                        VariableStormPhase.TRANSITION_TO_CALM -> VariableStormPhase.CALM
                    }
                } else {
                    advancing = false
                }
            }

            val transProgress = if (transDur > 0f) (stormCycleTime / transDur).coerceIn(0f, 1f) else 1f
            stormTransitionFactor = when (stormPhase) {
                VariableStormPhase.CALM -> 0.0f
                VariableStormPhase.TRANSITION_TO_MEDIUM_UP -> 0.0f + 0.5f * transProgress
                VariableStormPhase.MEDIUM_UP -> 0.5f
                VariableStormPhase.TRANSITION_TO_CHAOTIC -> 0.5f + 0.5f * transProgress
                VariableStormPhase.CHAOTIC -> 1.0f
                VariableStormPhase.TRANSITION_TO_MEDIUM_DOWN -> 1.0f - 0.5f * transProgress
                VariableStormPhase.MEDIUM_DOWN -> 0.5f
                VariableStormPhase.TRANSITION_TO_CALM -> 0.5f - 0.5f * transProgress
            }
            isBurstActive = (stormPhase == VariableStormPhase.CHAOTIC || stormPhase == VariableStormPhase.TRANSITION_TO_CHAOTIC)
        } else {
            stormCycleTime = 0f
            stormPhase = VariableStormPhase.CALM
            isBurstActive = false
            stormTransitionFactor = 0f
        }

        updateFromConfig()

        // A gust tilts and speeds up the rain and pushes the clouds, all at once
        windGust.update(deltaTime, if (windDirection == 1) 0 else windIntensity)
        val gust = windGust.level
        val gustAngle = when (windDirection) {
            0 -> -gust
            2 -> gust
            else -> 0f
        } * GUST_ANGLE_DEGREES * (0.4f + 0.6f * windIntensity / 100f)
        val gustRainSpeed = gust * GUST_RAIN_SPEED * (25f + targetRainSpeed)

        // Interpolate current values (lerp)
        val lerpFactor = VALUE_LERP_RATE * deltaTime
        currentWindAngle += (targetWindAngle + gustAngle - currentWindAngle) * lerpFactor.coerceAtMost(1f)
        currentRainSpeed += (targetRainSpeed + gustRainSpeed - currentRainSpeed) * lerpFactor.coerceAtMost(1f)

        // 1. Update Clouds
        val windSpeed = when (windDirection) {
            0 -> -(windIntensity / 100f) * MAX_CLOUD_WIND_SPEED
            2 -> (windIntensity / 100f) * MAX_CLOUD_WIND_SPEED
            else -> 0f
        } * (1f + gust * GUST_CLOUD_SPEED)
        val dynamicsSpeed = configProvider.getCloudDynamicsSpeed() / 100f
        val isCloudFlashEnabled = configProvider.isCloudFlashEnabled()
        val flashFrequency = cloudFlashFrequency
        val flashColorIndex = configProvider.getCloudFlashColorIndex()
        val flashDuration = configProvider.getLightningDuration()
        for (cloud in clouds) {
            cloud.update(
                deltaTime,
                windSpeed,
                dynamicsSpeed,
                isCloudFlashEnabled,
                flashFrequency,
                flashColorIndex,
                flashDuration
            )
        }
        keepCloudsOnScreen(deltaTime, windSpeed)
        for (cloud in clouds) {
            if (!cloud.isLeaving && isPastEdge(cloud)) {
                cloud.wrap(aspectRatio, windSpeed, getCloudTextureCount(), cloudShiftX(cloud))
            }
        }

        roof.update(deltaTime, aspectRatio, windSpeed, targetCloudCount > 0, getCloudTextureCount())

        // Remove clouds that have finished fading out or that left after being replaced
        clouds.removeAll { (it.isFadingOut && it.opacity <= 0f) || (it.isLeaving && isPastEdge(it)) }

        // 2. Update Rain
        val allowFallback = configProvider.getRainSpawnMode() != 1
        var projectedBufferReady = false
        var hasFinishedDrops = false
        var projectedActiveCount = 0

        for (i in rainDrops.indices) {
            val drop = rainDrops[i]
            drop.updateVelocity(currentWindAngle, currentRainSpeed)
            drop.update(deltaTime)
            val drawnX = drop.positionX + rainShiftX(drop)
            // Check boundaries based on direction of velocity, or if the drop is an empty placeholder ready to check for clouds again
            val needsReset = drop.positionY < -1.05f ||
                (drop.velocityX < 0f && drawnX < -aspectRatio - 0.1f) ||
                (drop.velocityX > 0f && drawnX > aspectRatio + 0.1f) ||
                (drop.length == 0f && drop.spawnDelay <= 0f)
            if (needsReset && drop.isRetiring) {
                hasFinishedDrops = true
                drop.length = 0f
            } else if (needsReset) {
                if (!projectedBufferReady) {
                    projectedActiveCount = 0
                    for (otherDrop in rainDrops) {
                        if (projectedActiveCount < rainProjectedXBuffer.size) {
                            rainProjectedXBuffer[projectedActiveCount++] = otherDrop.getProjectedX()
                        }
                    }
                    projectedBufferReady = true
                }
                drop.reset(
                    aspectRatio,
                    currentWindAngle,
                    currentRainSpeed,
                    startOnScreen = false,
                    spawnCloud = getSpawnCloudForDrop(),
                    allowFallbackToEdge = allowFallback,
                    existingProjectedX = rainProjectedXBuffer,
                    activeCount = projectedActiveCount
                )
                if (i < rainProjectedXBuffer.size) {
                    rainProjectedXBuffer[i] = drop.getProjectedX()
                }
            }
        }

        if (hasFinishedDrops) rainDrops.removeAll { it.isRetiring && it.isWaiting }

        // 2b. Update Wind Lines
        val targetWindLinesCount = if (configProvider.isWindLinesEnabled() && windIntensity >= WIND_LINES_MIN_INTENSITY) {
            (configProvider.getWindLinesIntensity() / 100f * WIND_LINES_MAX_COUNT).toInt().coerceIn(1, WIND_LINES_HARD_CAP)
        } else {
            0
        }

        while (windLines.size < targetWindLinesCount) {
            val line = WindLine()
            line.reset(aspectRatio, currentWindAngle, windIntensity)
            line.lifetime = Random.nextFloat() * line.maxLifetime
            windLines.add(line)
            windLinesNeedSorting = true
        }
        while (windLines.size > targetWindLinesCount) {
            windLines.removeAt(windLines.size - 1)
        }

        for (line in windLines) {
            line.update(deltaTime)
            if (!line.isActive) {
                line.reset(aspectRatio, currentWindAngle, windIntensity)
                windLinesNeedSorting = true
            }
        }

        // 3. Update Lightning
        for (l in lightnings) {
            if (l.isActive) {
                l.update(deltaTime)
            }
        }

        if (lightningFrequency > 0 && lightningReady) {
            timeSinceLastLightning += deltaTime
            if (timeSinceLastLightning >= nextLightningDelay) {
                val inactiveLightning = lightnings.firstOrNull { !it.isActive }
                if (inactiveLightning != null) {
                    val colorToUse = configProvider.getLightningColorIndex()
                    val spawnMode = configProvider.getLightningSpawnMode() // 0: Bordes, 1: Nubes, 2: Ambos
                    
                    val useCloud = when (spawnMode) {
                        1 -> true
                        2 -> Random.nextBoolean()
                        else -> false
                    }
                    
                    var selectedCloud: StormCloud? = null
                    if (useCloud) {
                        selectedCloud = clouds.filter { isCenterOnScreen(it) }.randomOrNull()
                            ?: clouds.filter { !it.isFadingOut }.randomOrNull()
                    } else if (Random.nextInt(3) != 0) {
                        // One in three comes from the top; the rest, from the clouds at the sides
                        selectedCloud = clouds.filter {
                            isCenterOnScreen(it) && it.positionY >= 0f &&
                                abs(it.positionX + cloudShiftX(it)) > aspectRatio * SIDE_START
                        }.randomOrNull()
                    }
                    
                    if (selectedCloud != null) {
                        inactiveLightning.triggerFromCloud(
                            selectedCloud,
                            aspectRatio,
                            getLightningTextureCount(),
                            colorToUse,
                            configProvider.getLightningDuration(),
                            isInternalOnly = false,
                            imageAspects = lightningImageAspects
                        )
                    } else {
                        inactiveLightning.trigger(
                            aspectRatio,
                            getLightningTextureCount(),
                            colorToUse,
                            configProvider.getLightningDuration(),
                            isInternalOnly = false,
                            imageAspects = lightningImageAspects,
                            topOnly = targetCloudCount > 0
                        )
                    }
                }
                timeSinceLastLightning = 0f
                setupNextLightningDelay()
            }
        }
    }

    /** Swipe (-1..1) and tilt offsets the clouds are drawn with; set before [update]. */
    fun setCloudParallax(swipeOffset: Float, gyroX: Float) {
        cloudSwipeOffset = swipeOffset
        cloudGyroX = gyroX
    }

    /** Horizontal parallax offset of a cloud: the closer it is, the more it moves. */
    fun cloudShiftX(cloud: StormCloud): Float = cloudShiftX(cloud.z)

    /** Same offset for what hangs from a cloud at depth [z], such as its bolts. */
    fun cloudShiftX(z: Float): Float =
        (cloudGyroX - cloudSwipeOffset * aspectRatio * CLOUD_SWIPE_SHIFT) * parallaxDepthFactor(z)

    /** Drops that fell from a cloud move with it; the ones from the edge have no offset. */
    fun rainShiftX(drop: RainDrop): Float = if (drop.spawnFromCloud) cloudShiftX(drop.cloudDepth) else 0f

    // Farthest the drawn center can be from the middle of the screen with the cloud still in view
    private fun visibleLimit(cloud: StormCloud): Float {
        val body = cloud.halfWidth * CLOUD_BODY_FRACTION
        return aspectRatio + body - 2f * minOf(aspectRatio, body) * CLOUD_VISIBLE_FRACTION
    }

    private fun isInView(cloud: StormCloud): Boolean =
        abs(cloud.positionX + cloudShiftX(cloud)) <= visibleLimit(cloud) + 1e-4f

    private fun isPastEdge(cloud: StormCloud): Boolean =
        abs(cloud.positionX + cloudShiftX(cloud)) > aspectRatio + cloud.halfWidth + CLOUD_WRAP_MARGIN

    private fun countsAsVisible(cloud: StormCloud): Boolean =
        !cloud.isFadingOut && cloud.opacity >= CLOUD_VISIBLE_MIN_OPACITY && isInView(cloud)

    /** Clouds a person can see right now: far enough into the screen and already formed. */
    fun countVisibleClouds(): Int = clouds.count { countsAsVisible(it) }

    /**
     * Keeps at least [minVisibleClouds] on screen. Clouds near the edge slow down and wait there
     * until another one has come in, and the ones out of view travel faster to come back sooner.
     */
    private fun keepCloudsOnScreen(deltaTime: Float, windSpeed: Float) {
        val minVisible = minVisibleClouds(targetCloudCount)
        // As of the previous frame, so a cloud that has just crossed the edge can still be held
        var visibleCount = 0
        for (cloud in clouds) {
            if (cloud.wasInView && !cloud.isFadingOut && cloud.opacity >= CLOUD_VISIBLE_MIN_OPACITY) visibleCount++
        }

        var needsReplacement: StormCloud? = null
        for (cloud in clouds) {
            if (cloud.isFadingOut) {
                cloud.travelScale = 1f
                continue
            }
            val shift = cloudShiftX(cloud)
            val limit = visibleLimit(cloud)
            val counted = cloud.wasInView && cloud.opacity >= CLOUD_VISIBLE_MIN_OPACITY
            val mustStay = cloud.wasInView && visibleCount - (if (counted) 1 else 0) < minVisible

            var drawnX = cloud.positionX + shift
            if (mustStay && abs(drawnX) > limit) {
                drawnX = if (drawnX > 0f) limit else -limit
                cloud.positionX = drawnX - shift
            }
            val inView = abs(drawnX) <= limit + 1e-4f
            if (counted && !inView) visibleCount--
            cloud.wasInView = inView

            val isOutward = drawnX * cloud.netSpeed(windSpeed) > 0f
            val brakeDistance = aspectRatio * CLOUD_BRAKE_FRACTION
            val targetTravel = if (inView) {
                val remaining = limit - abs(drawnX)
                if (mustStay && isOutward && remaining < brakeDistance) {
                    if (targetCloudCount == 1 && !cloud.isLeaving) needsReplacement = cloud
                    remaining / brakeDistance
                } else {
                    1f
                }
            } else {
                val hiddenPart = ((abs(drawnX) - limit) / (aspectRatio * CLOUD_VISIBLE_FRACTION)).coerceIn(0f, 1f)
                1f + CLOUD_HIDDEN_SPEED_BOOST * hiddenPart
            }
            cloud.travelScale += (targetTravel - cloud.travelScale) * (CLOUD_TRAVEL_LERP_RATE * deltaTime).coerceAtMost(1f)
        }

        // With a single cloud there is no other one to take over: bring in a new one as it goes
        needsReplacement?.let { replaceLeavingCloud(it, windSpeed) }
    }

    private fun replaceLeavingCloud(leaving: StormCloud, windSpeed: Float) {
        leaving.isLeaving = true
        val textureCount = getCloudTextureCount()
        val cloud = StormCloud(leaving.id + 1, 0f, 0f, 0f, 0f, 0f, Random.nextInt(textureCount))
        cloud.reset(
            0f,
            aspectRatio,
            textureCount = textureCount,
            layer = leaving.layerIndex,
            subIndex = leaving.subLayerIndex,
            totalLayers = NUM_CLOUD_LAYERS,
            isFullCloudMode = leaving.isFullCloudMode,
            verticalT = 0.5f
        )
        cloud.wrap(aspectRatio, windSpeed, textureCount, cloudShiftX(cloud))
        clouds.add(cloud)
        cloudsNeedSorting = true
    }

    fun getClouds(): List<StormCloud> = clouds

    /** Clouds along the top edge, drawn behind the others. */
    fun getRoofClouds(): List<StormCloud> = roof.clouds

    fun getRainDrops(): List<RainDrop> = rainDrops
    // Sorts the internal wind line / cloud lists in place by depth (z)
    fun sortWindLinesByDepth() {
        if (windLinesNeedSorting) {
            windLines.sortWith(WIND_LINE_DEPTH_COMPARATOR)
            windLinesNeedSorting = false
        }
    }

    fun sortCloudsByDepth() {
        if (cloudsNeedSorting) {
            clouds.sortWith(CLOUD_DEPTH_COMPARATOR)
            cloudsNeedSorting = false
        }
    }
    fun getRainColorIndex(): Int = configProvider.getRainColorIndex()
    fun getBackgroundIndex(): Int = configProvider.getBackgroundIndex()
    fun getBgBrightness(): Float = configProvider.getBgBrightness() / 100f
    fun isLightningFlashEnabled(): Boolean = configProvider.isLightningFlashEnabled()
    fun isCloudFlashEnabled(): Boolean = configProvider.isCloudFlashEnabled()
    fun isScreenDropletsEnabled(): Boolean = configProvider.isScreenDropletsEnabled()
    fun getScreenDropletsSize(): Int = configProvider.getScreenDropletsSize()
    fun getWindLines(): List<WindLine> = windLines
    fun isWindLinesEnabled(): Boolean = configProvider.isWindLinesEnabled()
    fun getWindIntensity(): Int = windIntensity
    fun getRainIntensity(): Int = rainIntensity
    fun getCurrentWindAngle(): Float = currentWindAngle

    fun applySwipeWindImpulse(velocity: Float) {
        // A swipe to the right (positive velocity) generates wind to the left (negative angle impulse).
        // Scale velocity to degrees: e.g., velocity of 5.0 -> impulse of -45.0 degrees.
        // This angle impulse is what drives the swipe-following drift on rain drops (via
        // updateVelocity's windAngle param), so it's scaled down to 25% (75% reduction) to make
        // that particular slide effect subtler on the rain without touching the clouds' own
        // swipe offset, which is computed separately in StormRenderer via swipeOffset.
        val impulse = -velocity * 9f * 0.25f
        val cappedImpulse = impulse.coerceIn(-45f, 45f)
        currentWindAngle = (currentWindAngle + cappedImpulse).coerceIn(-90f, 90f)
    }

    private var cachedLightningTextureCount: Int? = null
    private var cachedCloudTextureCount: Int? = null

    fun getLightningTextureCount(): Int {
        cachedLightningTextureCount?.let { return it }
        val count = if (context == null) 1 else try {
            val files = context.assets.list("lightning") ?: emptyArray()
            val pngCount = files.count { it.endsWith(".png") || it.endsWith(".webp") }
            if (pngCount > 0) minOf(pngCount, MAX_LIGHTNING_TEXTURES) else 1
        } catch (e: Exception) {
            1
        }
        cachedLightningTextureCount = count
        return count
    }

    fun getCloudTextureCount(): Int {
        cachedCloudTextureCount?.let { return it }
        val count = if (context == null) 1 else try {
            val files = context.assets.list("clouds") ?: emptyArray()
            val pngCount = files.count { it.endsWith(".png") || it.endsWith(".webp") }
            if (pngCount > 0) minOf(pngCount, MAX_CLOUD_TEXTURES) else 1
        } catch (e: Exception) {
            1
        }
        cachedCloudTextureCount = count
        return count
    }

    private fun mixInt(start: Int, end: Int, fraction: Float): Int {
        return (start + (end - start) * fraction).toInt()
    }

    private fun smoothstep(x: Float): Float {
        return x * x * (3.0f - 2.0f * x)
    }

    private fun updateFromConfig() {
        val isVariable = configProvider.isStormVariableEnabled()
        val smoothFactor = smoothstep(stormTransitionFactor)

        val wantedDensity = if (isVariable) {
            mixInt(VARIABLE_CLOUD_DENSITY_CALM, VARIABLE_CLOUD_DENSITY_BURST, smoothFactor)
        } else {
            configProvider.getCloudDensity()
        }
        val targetDensity = StormLimits.limitClouds(wantedDensity, configProvider.getMaxClouds())

        val targetRain = if (isVariable) {
            minOf(
                mixInt(VARIABLE_RAIN_INTENSITY_CALM, VARIABLE_RAIN_INTENSITY_BURST, smoothFactor),
                configProvider.getMaxRainIntensity()
            )
        } else {
            configProvider.getRainIntensity()
        }

        val targetLightning = if (isVariable) {
            mixInt(VARIABLE_LIGHTNING_FREQ_CALM, VARIABLE_LIGHTNING_FREQ_BURST, smoothFactor)
        } else {
            configProvider.getLightningFrequency()
        }

        val targetCloudFlashFreq = if (isVariable) {
            mixInt(VARIABLE_CLOUD_FLASH_FREQ_CALM, VARIABLE_CLOUD_FLASH_FREQ_BURST, smoothFactor)
        } else {
            configProvider.getCloudFlashFrequency()
        }

        val targetWind = if (isVariable) {
            if (smoothFactor > 0.01f) currentBurstWindDirection else 0
        } else {
            val raw = configProvider.getWindDirection()
            if (raw == 1) 0 else raw
        }

        val targetWindIntensity = if (isVariable) {
            mixInt(VARIABLE_WIND_INTENSITY_CALM, VARIABLE_WIND_INTENSITY_BURST, smoothFactor)
        } else {
            val wind = configProvider.getWindIntensity()
            when {
                wind < 12 -> 0
                wind < 37 -> 25
                wind < 62 -> 50
                wind < 87 -> 75
                else -> 100
            }
        }

        val targetRainSpeedVal = if (isVariable) {
            // Snaps rain speed to 0, 25, or 50 based on the variable cycle progress (calm, transition, burst)
            when {
                smoothFactor < 0.33f -> 0
                smoothFactor < 0.66f -> 25
                else -> 50
            }
        } else {
            // Static configuration: coerce/snap to the nearest allowed speed
            val speed = configProvider.getRainSpeed()
            when {
                speed < 12 -> 0
                speed < 37 -> 25
                else -> 50
            }
        }

        if (targetDensity != cloudDensity) {
            adjustClouds(targetDensity)
            cloudDensity = targetDensity
        }

        val currentBgIndex = configProvider.getBackgroundIndex()
        if (currentBgIndex != lastBackgroundIndex) {
            val wasFullCloud = (lastBackgroundIndex == 0)
            val isNowFullCloud = (currentBgIndex == 0)
            lastBackgroundIndex = currentBgIndex
            if (wasFullCloud != isNowFullCloud) {
                adjustClouds(cloudDensity, forceRefresh = true)
            }
        }

        // Calculate target values
        targetWindAngle = when (targetWind) {
            0 -> -(targetWindIntensity / 100f) * MAX_WIND_ANGLE_DEGREES
            2 -> (targetWindIntensity / 100f) * MAX_WIND_ANGLE_DEGREES
            else -> 0f
        }
        targetRainSpeed = targetRainSpeedVal.toFloat()

        windDirection = targetWind
        windIntensity = targetWindIntensity
        rainSpeed = targetRainSpeedVal

        val maxRain = configProvider.getMaxRainIntensity()
        if (targetRain != rainIntensity || maxRain != maxRainIntensity) {
            maxRainIntensity = maxRain
            adjustRain(targetRain)
            rainIntensity = targetRain
        }

        if (targetLightning != lightningFrequency) {
            // Keep the fraction of the wait already elapsed: the variable storm changes the
            // frequency many times per transition, and restarting the count each time would
            // hold back every bolt until the ramp ends.
            val waitProgress = if (lightningFrequency > 0 && nextLightningDelay > 0f) {
                (timeSinceLastLightning / nextLightningDelay).coerceIn(0f, 1f)
            } else {
                0f
            }
            lightningFrequency = targetLightning
            setupNextLightningDelay()
            timeSinceLastLightning = if (lightningFrequency > 0) waitProgress * nextLightningDelay else 0f
        }

        if (targetCloudFlashFreq != cloudFlashFrequency) {
            cloudFlashFrequency = targetCloudFlashFreq
        }
    }

    private fun adjustClouds(density: Int, forceRefresh: Boolean = false) {
        val targetCount = StormLimits.cloudCount(density)
        targetCloudCount = targetCount
        val textureCount = getCloudTextureCount()
        
        activeCloudsScratch.clear()
        fadingCloudsScratch.clear()
        for (cloud in clouds) {
            if (cloud.isLeaving) {
                cloud.isLeaving = false
                cloud.isFadingOut = true
            }
            if (cloud.isFadingOut) fadingCloudsScratch.add(cloud) else activeCloudsScratch.add(cloud)
        }

        if (activeCloudsScratch.size < targetCount) {
            var needed = targetCount - activeCloudsScratch.size
            for (cloud in fadingCloudsScratch) {
                if (needed > 0) {
                    cloud.isFadingOut = false
                    activeCloudsScratch.add(cloud)
                    needed--
                }
            }
            while (needed > 0) {
                val cloudId = if (clouds.isNotEmpty()) clouds.maxOf { it.id } + 1 else 0
                val textureIndex = Random.nextInt(textureCount)
                val cloud = StormCloud(cloudId, 0f, 0f, 0f, 0f, 0f, textureIndex)
                cloud.opacity = 0f
                clouds.add(cloud)
                activeCloudsScratch.add(cloud)
                needed--
            }
        } else if (activeCloudsScratch.size > targetCount) {
            var excess = activeCloudsScratch.size - targetCount
            // Drop the ones out of view first, so the ones that remain are on screen
            for (i in activeCloudsScratch.indices.reversed()) {
                if (excess > 0 && !isInView(activeCloudsScratch[i])) {
                    activeCloudsScratch[i].isFadingOut = true
                    activeCloudsScratch.removeAt(i)
                    excess--
                }
            }
            for (i in activeCloudsScratch.indices.reversed()) {
                if (excess > 0) {
                    activeCloudsScratch[i].isFadingOut = true
                    activeCloudsScratch.removeAt(i)
                    excess--
                }
            }
        }

        // Re-assign natural staircase layers to active clouds with priority distribution (allowing multiple clouds per layer)
        val count = activeCloudsScratch.size
        val isFullCloud = (configProvider.getBackgroundIndex() == 0)
        val layerCounts = IntArray(NUM_CLOUD_LAYERS)
        for (i in 0 until count) {
            layerCounts[getCloudLayer(i, count, isFullCloud)]++
        }
        val currentLayerCounters = IntArray(NUM_CLOUD_LAYERS)
        for (i in 0 until count) {
            val cloud = activeCloudsScratch[i]
            val layer = getCloudLayer(i, count, isFullCloud)
            val subIndex = currentLayerCounters[layer]++
            val cloudsInThisLayer = layerCounts[layer]

            val isNew = (cloud.opacity == 0f)
            if (isNew || forceRefresh) {
                val startX = if (isNew) {
                    val slotWidth = (aspectRatio * 2f) / maxOf(1, cloudsInThisLayer)
                    val slotCenter = -aspectRatio + slotWidth * (subIndex + 0.5f)
                    val jitter = (Random.nextFloat() * 0.4f - 0.2f) * slotWidth
                    (slotCenter + jitter).coerceIn(-aspectRatio * 1.1f, aspectRatio * 1.1f)
                } else {
                    cloud.positionX
                }
                val prevOpacity = cloud.opacity
                val verticalT = if (isFullCloud) {
                    if (count <= 1) 0.5f else (i + 0.5f) / count.toFloat()
                } else {
                    null
                }
                cloud.reset(
                    startX,
                    aspectRatio,
                    textureCount = textureCount,
                    layer = layer,
                    subIndex = subIndex,
                    totalLayers = NUM_CLOUD_LAYERS,
                    isFullCloudMode = isFullCloud,
                    verticalT = verticalT
                )
                if (isNew) {
                    cloud.opacity = 0f
                } else {
                    cloud.opacity = prevOpacity
                }
            } else {
                // Keep visible clouds' texture, scale, and Y position intact so they don't pop mid-screen
                cloud.layerIndex = layer
                cloud.subLayerIndex = subIndex
            }
        }
        cloudsNeedSorting = true
    }

    private fun adjustRain(intensity: Int) {
        // By number of drops: the variable storm goes through levels that are not offered, and some
        // draw more drops than a higher one that is
        val targetCount = minOf(
            StormLimits.rainDropCount(intensity),
            StormLimits.rainDropCount(maxRainIntensity)
        )
        
        val allowFallback = configProvider.getRainSpawnMode() != 1
        // Only the first rain starts already spread over the screen. Later changes come in from
        // above, and what is left over finishes its fall, so nothing pops in or out mid-screen.
        val isFirstRain = rainIntensity < 0
        var remaining = rainDrops.count { !it.isRetiring }
        if (remaining > targetCount) {
            for (i in rainDrops.indices.reversed()) {
                if (remaining > targetCount && !rainDrops[i].isRetiring && rainDrops[i].isWaiting) {
                    rainDrops.removeAt(i)
                    remaining--
                }
            }
            for (i in rainDrops.indices.reversed()) {
                if (remaining > targetCount && !rainDrops[i].isRetiring) {
                    rainDrops[i].isRetiring = true
                    remaining--
                }
            }
            return
        }
        for (drop in rainDrops) {
            if (remaining < targetCount && drop.isRetiring) {
                drop.isRetiring = false
                remaining++
            }
        }

        var activeCount = 0
        if (remaining < targetCount) {
            for (otherDrop in rainDrops) {
                if (activeCount < rainProjectedXBuffer.size) {
                    rainProjectedXBuffer[activeCount++] = otherDrop.getProjectedX()
                }
            }
        }
        while (remaining < targetCount) {
            val drop = RainDrop(0f, 0f, 0f, 0f)
            drop.reset(aspectRatio, currentWindAngle, currentRainSpeed, startOnScreen = isFirstRain, spawnCloud = getSpawnCloudForDrop(), allowFallbackToEdge = allowFallback, existingProjectedX = rainProjectedXBuffer, activeCount = activeCount)
            if (activeCount < rainProjectedXBuffer.size) {
                rainProjectedXBuffer[activeCount++] = drop.getProjectedX()
            }
            rainDrops.add(drop)
            remaining++
        }
    }

    // Maps an event frequency (0-100) to a delay in seconds, with random variance applied:
    // 0 -> Never, 25 -> 20s, 50 -> 5s, 75 -> 2s, 90 -> 0.8s, 100 -> 0.25s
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
            frequency <= 90 -> {
                val t = (frequency - 75) / 15f
                2f - t * 1.2f
            }
            else -> {
                val t = (frequency - 90) / 10f
                0.8f - t * 0.55f
            }
        }

        // Add random variance (+/- 40% maximum tolerance) to make intervals feel natural and variable
        val maxVariance = 0.40f
        val variance = (Random.nextFloat() * 2f - 1f) * maxVariance * baseDelay
        return baseDelay + variance
    }

    private fun setupNextLightningDelay() {
        nextLightningDelay = frequencyToDelay(lightningFrequency)
    }

    private fun isCenterOnScreen(cloud: StormCloud): Boolean =
        !cloud.isFadingOut && cloud.opacity >= CLOUD_VISIBLE_MIN_OPACITY &&
            abs(cloud.positionX + cloudShiftX(cloud)) <= aspectRatio

    /** A cloud from whose center a bolt could reach the point, not too tilted and well in sight. */
    private fun cloudAbove(x: Float, y: Float): StormCloud? = clouds.filter {
        isCenterOnScreen(it) && it.positionY - y >= it.scale * Lightning.HIDDEN_CLOUD_FRACTION + MIN_TOUCH_BOLT &&
            abs(Lightning.angleFrom(it, x - cloudShiftX(it), y)) <= MAX_TOUCH_ANGLE
    }.randomOrNull()

    fun queueTouch(x: Float, y: Float) {
        pendingTouch = Pair(x, y)
    }

    private fun triggerInteractiveLightning(x: Float, y: Float) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val openglX = (x / viewWidth * 2.0f - 1.0f) * aspectRatio
        val openglY = 1.0f - (y / viewHeight * 2.0f)
        
        val inactiveLightning = lightnings.firstOrNull { !it.isActive }
        if (inactiveLightning != null) {
            val colorToUse = configProvider.getLightningColorIndex()
            val cloud = if (Random.nextBoolean()) cloudAbove(openglX, openglY) else null
            inactiveLightning.triggerAt(
                if (cloud != null) openglX - cloudShiftX(cloud) else openglX,
                openglY,
                aspectRatio,
                getLightningTextureCount(),
                colorToUse,
                configProvider.getLightningDuration(),
                isInternalOnly = false,
                imageAspects = lightningImageAspects,
                topOnly = targetCloudCount > 0,
                cloud = cloud
            )
        }
    }

    private fun getSpawnCloudForDrop(): StormCloud? {
        val mode = configProvider.getRainSpawnMode() // 0: Top Edge, 1: Clouds, 2: Everywhere
        if (mode == 0) return null
        if (mode == 2 && Random.nextBoolean()) return null
        
        var activeCount = 0
        for (c in clouds) {
            if (!c.isFadingOut) activeCount++
        }
        if (activeCount == 0) return null
        
        val targetIndex = Random.nextInt(activeCount)
        var currentIndex = 0
        for (c in clouds) {
            if (!c.isFadingOut) {
                if (currentIndex == targetIndex) {
                    return c
                }
                currentIndex++
            }
        }
        return null
    }
}
