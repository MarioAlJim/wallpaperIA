package com.wolf.wallpaper.storm

import android.content.Context
import com.wolf.wallpaper.core.ConfigProvider
import com.wolf.wallpaper.storm.StormCloud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import kotlin.math.abs

class SceneManagerTest {

    private val mockConfig = MockConfigProvider()
    private val mockContext: Context? = null

    class MockConfigProvider : ConfigProvider {
        var mockCloudDensity = 50
        var mockRainIntensity = 50
        var mockLightningFrequency = 50
        var mockWindDirection = 0
        var mockRainColorIndex = 0
        var mockWindIntensity = 50
        var mockRainSpeed = 50
        var mockLightningColorIndex = 0
        var mockLightningDuration = 30
        var mockBackgroundIndex = 1
        var mockCloudFlashFrequency = 50
        var mockCloudFlashColorIndex = 0
        var mockCloudDynamicsSpeed = 100
        var mockLightningFlashEnabled = true
        var mockCloudFlashEnabled = true
        var mockInteractiveLightningEnabled = true
        var mockLightningSpawnMode = 0
        var mockActiveEffect = 0
        var mockSunSize = 50
        var mockSunSpeed = 50
        var mockSunnyTheme = 0
        var mockSunPathDirection = 0
        var mockSunMoveSpeed = 50
        var mockSunnyBackgroundIndex = 0
        var mockWindLinesEnabled = true
        var mockWindLinesIntensity = 50
        var mockBgBrightness = 100
 
        override fun getCloudDensity(): Int = mockCloudDensity
        override fun getRainIntensity(): Int = mockRainIntensity
        override fun getLightningFrequency(): Int = mockLightningFrequency
        override fun getWindDirection(): Int = mockWindDirection
        override fun getRainColorIndex(): Int = mockRainColorIndex
        override fun getWindIntensity(): Int = mockWindIntensity
        override fun getRainSpeed(): Int = mockRainSpeed
        override fun getLightningColorIndex(): Int = mockLightningColorIndex
        override fun getLightningDuration(): Int = mockLightningDuration
        override fun getBackgroundIndex(): Int = mockBackgroundIndex
        override fun getCloudFlashFrequency(): Int = mockCloudFlashFrequency
        override fun getCloudFlashColorIndex(): Int = mockCloudFlashColorIndex
        override fun getCloudDynamicsSpeed(): Int = mockCloudDynamicsSpeed
        override fun isLightningFlashEnabled(): Boolean = mockLightningFlashEnabled
        override fun isCloudFlashEnabled(): Boolean = mockCloudFlashEnabled
        override fun isInteractiveLightningEnabled(): Boolean = mockInteractiveLightningEnabled
        override fun getActiveEffect(): Int = mockActiveEffect
        override fun isScreenDropletsEnabled(): Boolean = false
        override fun getScreenDropletsSize(): Int = 100
        override fun getRainSpawnMode(): Int = 0
        override fun getLightningSpawnMode(): Int = mockLightningSpawnMode
        override fun isWindLinesEnabled(): Boolean = mockWindLinesEnabled
        override fun getWindLinesIntensity(): Int = mockWindLinesIntensity
        override fun isSunnyGyroEnabled(): Boolean = false
        var mockStormVariableEnabled = false
        override fun isStormVariableEnabled(): Boolean = mockStormVariableEnabled
        var mockStormVariableDuration = 1
        override fun getStormVariableDuration(): Int = mockStormVariableDuration
        override fun getBgBrightness(): Int = mockBgBrightness
        var mockMaxClouds = 10
        override fun getMaxClouds(): Int = mockMaxClouds
        var mockMaxRainIntensity = 100
        override fun getMaxRainIntensity(): Int = mockMaxRainIntensity
    }

    @Test
    fun testCloudDensityMapping() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920) // set aspect ratio

        // Case 1: Density 0 -> 0 clouds
        mockConfig.mockCloudDensity = 0
        sceneManager.update(0.016f)
        assertEquals(0, sceneManager.getClouds().filter { !it.isFadingOut }.size)

        // Case 2: Density 25 -> 2 clouds
        mockConfig.mockCloudDensity = 25
        sceneManager.update(0.016f)
        assertEquals(2, sceneManager.getClouds().filter { !it.isFadingOut }.size)

        // Case 3: Density 50 -> 5 clouds
        mockConfig.mockCloudDensity = 50
        sceneManager.update(0.016f)
        assertEquals(5, sceneManager.getClouds().filter { !it.isFadingOut }.size)

        // Case 4: Density 100 -> 10 clouds
        mockConfig.mockCloudDensity = 100
        sceneManager.update(0.016f)
        assertEquals(10, sceneManager.getClouds().filter { !it.isFadingOut }.size)
    }

    @Test
    fun testBackgroundConfigWrapper() {
        val sceneManager = SceneManager(mockContext, mockConfig)

        mockConfig.mockBackgroundIndex = 2
        sceneManager.update(0.016f)
        assertEquals(2, sceneManager.getBackgroundIndex())

        mockConfig.mockBackgroundIndex = 0
        sceneManager.update(0.016f)
        assertEquals(0, sceneManager.getBackgroundIndex())
    }

    @Test
    fun testRainIntensityMapping() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)

        // Case 1: Intensity 0 -> 0 rain drops, once the ones on screen finish their fall
        mockConfig.mockRainIntensity = 0
        repeat(100) { sceneManager.update(0.1f) }
        assertEquals(0, sceneManager.getRainDrops().size)

        // Case 2: Intensity 50 -> 39 rain drops
        mockConfig.mockRainIntensity = 50
        sceneManager.update(0.016f)
        assertEquals(39, sceneManager.getRainDrops().size)

        // Case 3: Intensity 100 -> 234 rain drops
        mockConfig.mockRainIntensity = 100
        sceneManager.update(0.016f)
        assertEquals(234, sceneManager.getRainDrops().size)
    }

    @Test
    fun testLightningFrequencyDelayCalculation() {
        val sceneManager = SceneManager(mockContext, mockConfig)

        // Test frequency 25 -> base delay of 20s (+/- 40% tolerance)
        // Expected range: [12.0s, 28.0s]
        mockConfig.mockLightningFrequency = 25
        for (i in 0 until 50) {
            sceneManager.update(0.016f)
            val field = SceneManager::class.java.getDeclaredField("nextLightningDelay")
            field.isAccessible = true
            val delay = field.get(sceneManager) as Float
            assertTrue("Delay $delay out of bounds for freq 25", delay >= 12.0f && delay <= 28.0f)
        }

        // Test frequency 50 -> base delay 5s (+/- 40% tolerance)
        // Expected range: [3.0s, 7.0s]
        mockConfig.mockLightningFrequency = 50
        for (i in 0 until 50) {
            sceneManager.update(0.016f)
            val field = SceneManager::class.java.getDeclaredField("nextLightningDelay")
            field.isAccessible = true
            val delay = field.get(sceneManager) as Float
            assertTrue("Delay $delay out of bounds for freq 50", delay >= 3.0f && delay <= 7.0f)
        }

        // Test frequency 75 -> base delay 2s (+/- 40% tolerance)
        // Expected range: [1.2s, 2.8s]
        mockConfig.mockLightningFrequency = 75
        for (i in 0 until 50) {
            sceneManager.update(0.016f)
            val field = SceneManager::class.java.getDeclaredField("nextLightningDelay")
            field.isAccessible = true
            val delay = field.get(sceneManager) as Float
            assertTrue("Delay $delay out of bounds for freq 75", delay >= 1.2f && delay <= 2.8f)
        }

        // Test frequency 100 -> base delay 0.25s (+/- 40% tolerance)
        // Expected range: [0.15s, 0.35s]
        mockConfig.mockLightningFrequency = 100
        for (i in 0 until 50) {
            sceneManager.update(0.016f)
            val field = SceneManager::class.java.getDeclaredField("nextLightningDelay")
            field.isAccessible = true
            val delay = field.get(sceneManager) as Float
            assertTrue("Delay $delay out of bounds for freq 100", delay >= 0.15f && delay <= 0.35f)
        }
    }

    @Test
    fun testRainSpeedUpdates() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)

        // Set initial rainSpeed
        mockConfig.mockRainSpeed = 50
        sceneManager.update(0.016f)

        // Verify private rainSpeed field
        val field = SceneManager::class.java.getDeclaredField("rainSpeed")
        field.isAccessible = true
        assertEquals(50, field.get(sceneManager) as Int)

        // Change rainSpeed
        mockConfig.mockRainSpeed = 25
        sceneManager.update(0.016f)
        assertEquals(25, field.get(sceneManager) as Int)
    }

    @Test
    fun testLightningColorTrigger() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        
        // 1. Specific Color (e.g. Rojo = 3)
        mockConfig.mockLightningColorIndex = 3
        sceneManager.lightning.trigger(1.0f, 1, mockConfig.getLightningColorIndex())
        assertEquals(3, sceneManager.lightning.selectedColorIndex)
        assertNull(sceneManager.lightning.customColor)

        // 2. Random Mode (index 6) -> should set selectedColorIndex to 6 and generate customColor
        mockConfig.mockLightningColorIndex = 6
        sceneManager.lightning.trigger(1.0f, 1, mockConfig.getLightningColorIndex())
        assertEquals(6, sceneManager.lightning.selectedColorIndex)
        val customColor = sceneManager.lightning.customColor
        assertNotNull(customColor)
        assertEquals(4, customColor!!.size)
        assertEquals(1.0f, customColor[3]) // alpha is 1.0f
    }

    @Test
    fun testLightningTextureAlternation() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        val textureCount = 5
        
        // Random order, but never the same image twice in a row and every one gets used
        val indices = mutableListOf<Int>()
        for (i in 0 until 200) {
            if (i % 2 == 0) {
                sceneManager.lightning.trigger(1.0f, textureCount, 0)
            } else {
                sceneManager.lightning.triggerAt(0f, 0f, 1.0f, textureCount, 0)
            }
            indices.add(sceneManager.lightning.selectedTextureIndex)
        }
        for (i in 0 until indices.size - 1) {
            assertTrue(indices[i] != indices[i + 1])
        }
        assertEquals((0 until textureCount).toSet(), indices.toSet())
    }

    @Test
    fun testDiagonalLightningTrigger() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        for (i in 0 until 100) {
            sceneManager.lightning.trigger(1.0f, 1, 0)
            assertTrue("ScaleY should be in range [0.60f, 1.70f]", sceneManager.lightning.scaleY in 0.60f..1.71f)
            assertTrue("ScaleX should be set correctly", sceneManager.lightning.scaleX in 0.36f..1.03f)
            assertEquals("Aspect ratio should be exactly 0.6", 0.6f, sceneManager.lightning.scaleX / sceneManager.lightning.scaleY, 1e-4f)
            assertTrue("Rotation angle should be in bounds [-45, 45]", sceneManager.lightning.rotationAngle in -45f..45f)
        }
    }

    @Test
    fun testLightningKeepsImageProportions() {
        val aspects = floatArrayOf(0.36f, 0.45f, 0.56f, 0.78f, 1.0f)
        val screenAspect = 0.45f
        val cloud = StormCloud(0, 0f, 0.5f, 1f, 1.4f, 1f, 0)
        val bolt = Lightning()
        repeat(300) {
            when (it % 3) {
                0 -> {
                    bolt.trigger(screenAspect, aspects.size, 0, imageAspects = aspects)
                    assertTrue(bolt.scaleY <= Lightning.MAX_EDGE_BOLT_LENGTH + 1e-4f)
                    assertTrue(bolt.scaleX <= 2f * screenAspect * Lightning.MAX_BOLT_WIDTH + 1e-4f)
                }
                1 -> bolt.triggerAt(0f, 0f, screenAspect, aspects.size, 0, imageAspects = aspects)
                else -> {
                    cloud.scale = 0.2f + 1.8f * (it / 300f)
                    bolt.triggerFromCloud(cloud, screenAspect, aspects.size, 0, imageAspects = aspects)
                    val shortest = cloud.scale * Lightning.HIDDEN_CLOUD_FRACTION + Lightning.MIN_VISIBLE_LENGTH
                    val widest = 2f * screenAspect * Lightning.MAX_BOLT_WIDTH / aspects[bolt.selectedTextureIndex]
                    assertTrue(bolt.scaleY <= maxOf(cloud.scale * Lightning.MAX_CLOUD_BOLT_RATIO, shortest) + 1e-4f)
                    assertTrue(bolt.scaleY >= minOf(maxOf(cloud.scale * Lightning.MIN_CLOUD_BOLT_RATIO, shortest), widest) - 1e-4f)
                    assertTrue(bolt.scaleX <= 2f * screenAspect * Lightning.MAX_BOLT_WIDTH + 1e-4f)
                }
            }
            assertEquals(aspects[bolt.selectedTextureIndex], bolt.scaleX / bolt.scaleY, 1e-3f)
        }
    }

    @Test
    fun testNoBoltsUntilTheirImagesAreReady() {
        mockConfig.mockLightningFrequency = 100
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)
        sceneManager.lightningReady = false
        sceneManager.queueTouch(540f, 960f)
        repeat(120) { sceneManager.update(1f / 60f) }
        assertTrue(sceneManager.lightnings.none { it.isActive })

        // The touch was kept and strikes as soon as they are ready
        sceneManager.lightningReady = true
        sceneManager.update(1f / 60f)
        assertTrue(sceneManager.lightnings.any { it.isActive })
    }

    @Test
    fun testLightningDurationMapping() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        
        // 1. Duration at 0% should be in range [0.15s, 0.30s]
        sceneManager.lightning.trigger(1.0f, 1, 0, durationPercentage = 0)
        var duration = sceneManager.lightning.duration
        assertTrue("Duration $duration out of bounds for 0%", duration in 0.15f..0.30f)

        // 2. Duration at 50% should be in range [0.30s, 0.45s]
        sceneManager.lightning.trigger(1.0f, 1, 0, durationPercentage = 50)
        duration = sceneManager.lightning.duration
        assertTrue("Duration $duration out of bounds for 50%", duration in 0.30f..0.45f)

        // 3. Duration at 100% should be in range [1.00s, 1.15s]
        sceneManager.lightning.trigger(1.0f, 1, 0, durationPercentage = 100)
        duration = sceneManager.lightning.duration
        assertTrue("Duration $duration out of bounds for 100%", duration in 1.00f..1.15f)
    }

    @Test
    fun testLightningGrowthProgress() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.lightning.trigger(1.0f, 1, 0, durationPercentage = 50)
        
        // At start (age = 0f), growthProgress should be exactly 0.0f
        assertEquals(0.0f, sceneManager.lightning.growthProgress)
        
        // Halfway through the 0.05s it takes to reach its full length
        sceneManager.lightning.update(0.025f)
        assertEquals(0.5f, sceneManager.lightning.growthProgress, 0.01f)

        sceneManager.lightning.update(0.03f)
        assertEquals("Growth progress should reach exactly 1.0", 1.0f, sceneManager.lightning.growthProgress)
    }

    @Test
    fun testLightningFlickerStartsStrongAndEndsDark() {
        for (percentage in intArrayOf(0, 30, 50, 100)) {
            repeat(100) {
                val bolt = Lightning()
                bolt.trigger(1.0f, 1, 0, durationPercentage = percentage)
                assertEquals(0f, bolt.intensity, 0f)
                val step = 1f / 240f
                var time = 0f
                var peakTime = -1f
                var last = 0f
                while (bolt.isActive) {
                    bolt.update(step)
                    if (!bolt.isActive) break
                    time += step
                    assertTrue(bolt.intensity in 0f..1f)
                    if (peakTime < 0f && bolt.intensity > 0.8f) peakTime = time
                    last = bolt.intensity
                }
                assertTrue("Lit up late: $peakTime", peakTime in 0f..0.06f)
                assertTrue("Cut off at $last", last < 0.1f)
            }
        }
    }

    @Test
    fun testRainChangesNeverPopMidScreen() {
        mockConfig.mockRainIntensity = 50
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)
        repeat(300) { sceneManager.update(1f / 60f) }

        // On screen, sideways too: the wind takes some drops out past the edges
        fun falling() = sceneManager.getRainDrops().filter { !it.isWaiting && it.positionY in -1f..1f && abs(it.positionX) <= 0.5625f }

        // Less rain: what is on screen finishes its fall, and then only the new amount is left
        val before = falling()
        assertTrue(before.isNotEmpty())
        mockConfig.mockRainIntensity = 25
        sceneManager.update(1f / 60f)
        val after = sceneManager.getRainDrops().toSet()
        assertTrue(before.all { it in after })
        repeat(600) { sceneManager.update(1f / 60f) }
        assertEquals(15, sceneManager.getRainDrops().size)

        // More rain: the new drops wait for their turn instead of showing up on screen
        val known = sceneManager.getRainDrops().toSet()
        mockConfig.mockRainIntensity = 100
        sceneManager.update(0f)
        val added = sceneManager.getRainDrops().filter { it !in known }
        assertEquals(234 - 15, added.size)
        assertTrue(added.all { it.isWaiting })
    }

    @Test
    fun testCloudRainFollowsItsCloudOnSwipe() {
        mockConfig.mockRainIntensity = 100
        mockConfig.mockCloudDensity = 50
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)
        sceneManager.setCloudParallax(1f, 0f)
        for (drop in sceneManager.getRainDrops()) {
            val cloud = drop.parentCloud
            val expected = if (cloud == null) 0f else sceneManager.cloudShiftX(cloud)
            assertEquals(expected, sceneManager.rainShiftX(drop), 1e-5f)
        }
    }

    @Test
    fun testCloudWindAndWrapping() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920) // aspectRatio is 1080 / 1920 = 0.5625

        // Map density 50 -> 5 clouds
        mockConfig.mockCloudDensity = 50
        sceneManager.update(0.016f)
        val clouds = sceneManager.getClouds()
        assertEquals(5, clouds.size)

        // Save initial positions of clouds
        val initialXPositions = clouds.map { it.positionX }

        // Case 1: Right wind (mockWindDirection = 2, mockWindIntensity = 100) -> windSpeed > 0f
        mockConfig.mockWindDirection = 2
        mockConfig.mockWindIntensity = 100
        sceneManager.update(1.0f) // Move by 1 second

        // All clouds should have moved to the right (positionX increased)
        // unless they wrapped around
        for (i in clouds.indices) {
            val cloud = clouds[i]
            val initialX = initialXPositions[i]
            if (cloud.positionX < initialX) {
                // If it wrapped, it must have exceeded maxBound and wrapped to -maxBound
                val halfWidth = cloud.halfWidth
                val maxBound = 0.5625f + halfWidth
                assertTrue("Wrapped cloud should be on the left side", cloud.positionX <= -maxBound + 0.5f)
            } else {
                assertTrue("Cloud should have moved right", cloud.positionX > initialX)
            }
        }

        // Case 2: Left wind (mockWindDirection = 0, mockWindIntensity = 100) -> windSpeed < 0f
        mockConfig.mockWindDirection = 0
        mockConfig.mockWindIntensity = 100
        sceneManager.update(0.0f) // update config only
        val currentXPositions = clouds.map { it.positionX }
        sceneManager.update(1.0f) // Move left by 1 second

        for (i in clouds.indices) {
            val cloud = clouds[i]
            val preX = currentXPositions[i]
            if (cloud.positionX > preX) {
                // Wrapped, should be on the right side
                val halfWidth = cloud.halfWidth
                val maxBound = 0.5625f + halfWidth
                assertTrue("Wrapped cloud should be on the right side", cloud.positionX >= maxBound - 0.5f)
            } else {
                assertTrue("Cloud should have moved left", cloud.positionX < preX)
            }
        }
    }

    @Test
    fun testCloudNeutralWindWrapping() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920) // aspectRatio is 1080 / 1920 = 0.5625
        val aspectRatio = 0.5625f

        // Map density 50 -> 5 clouds
        mockConfig.mockCloudDensity = 50
        // Set wind to neutral (0)
        mockConfig.mockWindDirection = 1 // Neutral/variable
        mockConfig.mockWindIntensity = 0
        sceneManager.update(0.016f)
        val clouds = sceneManager.getClouds()
        assertEquals(5, clouds.size)

        val cloud = clouds[0]
        val halfWidth = cloud.halfWidth
        val maxBound = aspectRatio + halfWidth

        // Test 1: Force cloud out of bounds to the right
        cloud.positionX = maxBound + 2.0f
        // Update should trigger reset & wrap
        sceneManager.update(0.016f)

        // After reset, the cloud should be positioned according to the direction of its new driftSpeed
        if (cloud.driftSpeed >= 0f) {
            // Reappear on left
            assertTrue("Should reappear on the left side of the screen", cloud.positionX < 0f)
        } else {
            // Reappear on right
            assertTrue("Should reappear on the right side of the screen", cloud.positionX > 0f)
        }

        // Test 2: Force cloud out of bounds to the left
        val currentHalfWidth = cloud.halfWidth
        val currentMaxBound = aspectRatio + currentHalfWidth
        cloud.positionX = -currentMaxBound - 2.0f
        // Update should trigger reset & wrap
        sceneManager.update(0.016f)

        if (cloud.driftSpeed >= 0f) {
            // Reappear on left
            assertTrue("Should reappear on the left side of the screen", cloud.positionX < 0f)
        } else {
            // Reappear on right
            assertTrue("Should reappear on the right side of the screen", cloud.positionX > 0f)
        }
    }

    @Test
    fun testRainDropDepthAndScaling() {
        val drop = RainDrop(0f, 0f, 0f, 0f)
        
        // Before reset, z defaults to 1.0f
        assertEquals(1.0f, drop.z)
        
        // Reset 100 times to check z bounds, scaling of length and velocity
        for (i in 0 until 100) {
            drop.reset(1.0f, 0f, 50f, startOnScreen = false)
            
            // 1. z should be between 0.2f and 1.0f
            assertTrue("z (${drop.z}) should be in range [0.2, 1.0]", drop.z in 0.2f..1.0f)
            
            // 2. Length should be scaled by z
            // Base length formula: (Random.nextFloat() * 0.09492f + 0.04368f) * z
            // Min base length = 0.04368f, Max base length = 0.1386f
            val minExpectedLength = 0.04368f * drop.z - 0.001f
            val maxExpectedLength = 0.1386f * drop.z + 0.001f
            assertTrue("Length (${drop.length}) should be scaled by z", drop.length in minExpectedLength..maxExpectedLength)
            
            // 3. Closer drops fall faster: baseSpeed = [3.6, 4.4] * (0.55 + 0.75 * z), and
            // speedFactor = 0.6 for rainSpeed = 50
            val speed = kotlin.math.sqrt(drop.velocityX * drop.velocityX + drop.velocityY * drop.velocityY)
            val depthSpeed = 0.6f * (0.55f + 0.75f * drop.z)
            assertTrue("Speed ($speed) out of range for z ${drop.z}", speed in 3.59f * depthSpeed..4.41f * depthSpeed)
        }
    }

    @Test
    fun testInternalLightningFeature() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        
        // Verify pool size is 6
        assertEquals(6, sceneManager.lightnings.size)
        
        // Trigger lightning and verify it supports isInternalOnly setting
        var hasInternal = false
        var hasNormal = false
        for (i in 0 until 100) {
            val l = Lightning()
            l.trigger(1.0f, 1, 0, durationPercentage = 30, isInternalOnly = (i % 2 == 0))
            if (l.isInternalOnly) {
                hasInternal = true
            } else {
                hasNormal = true
            }
        }
        assertTrue("Should support internal-only lightning triggers", hasInternal)
        assertTrue("Should support normal lightning triggers", hasNormal)
    }

    @Test
    fun testCloudDepthAndParallax() {
        val cloud = StormCloud(id = 1, positionX = 0f, positionY = 0f, speedFactor = 1.0f, scale = 1.0f, opacity = 1.0f, textureIndex = 0)
        
        // Before reset, z defaults to 1.0f
        assertEquals(1.0f, cloud.z)
        
        // Reset 100 times to verify bounds and scaling
        for (i in 0 until 100) {
            cloud.reset(0f, 1.0f)
            
            // 1. z must be in [0.3f, 1.0f]
            assertTrue("z (${cloud.z}) should be in range [0.3, 1.0]", cloud.z in 0.3f..1.0f)
            
            // 2. scale should be in range [0.43125, 1.40625] independent of z
            val minExpectedScale = 0.43125f - 0.001f
            val maxExpectedScale = 1.40625f + 0.001f
            assertTrue("Scale (${cloud.scale}) should be in range [0.43125, 1.40625]", cloud.scale in minExpectedScale..maxExpectedScale)
            
            // 3. opacity should be ((Random.nextFloat() * 0.3f + 0.55f) * 2.0f * (0.6f + 0.4f * z)).coerceAtMost(1.0f)
            val minExpectedOpacity = (1.1f * (0.6f + 0.4f * cloud.z)).coerceAtMost(1.0f) - 0.001f
            val maxExpectedOpacity = (1.7f * (0.6f + 0.4f * cloud.z)).coerceAtMost(1.0f) + 0.001f
            assertTrue("Opacity (${cloud.opacity}) should be scaled by z", cloud.opacity in minExpectedOpacity..maxExpectedOpacity)
        }
    }

    @Test
    fun testIndependentCloudFlashes() {
        val sceneManager = SceneManager(mockContext, mockConfig)

        // 1. Set Lightning Frequency to 0 (Never) and Cloud Flash Frequency to 100 (Always/Maximum)
        mockConfig.mockLightningFrequency = 0
        mockConfig.mockCloudFlashFrequency = 100
        sceneManager.update(0.016f) // triggers updateFromConfig

        var triggeredCloudFlash = false
        // Simulate to guarantee trigger
        for (i in 0 until 500) {
            sceneManager.update(0.05f)
            for (cloud in sceneManager.getClouds()) {
                if (cloud.flashIntensity > 0f) {
                    triggeredCloudFlash = true
                }
            }
        }
        assertTrue("Cloud flashes should have triggered independently on the clouds", triggeredCloudFlash)

        // 2. Set Lightning Frequency to 100 and Cloud Flash Frequency to 0
        mockConfig.mockLightningFrequency = 100
        mockConfig.mockCloudFlashFrequency = 0
        sceneManager.update(0.016f)
        
        // Deactivate all lightnings
        for (l in sceneManager.lightnings) {
            val field = l.javaClass.getDeclaredField("isActive")
            field.isAccessible = true
            field.set(l, false)
        }

        var triggeredNormalLightning = false
        for (i in 0 until 500) {
            sceneManager.update(0.05f)
            // Verify that clouds do NOT have flashIntensity > 0 since cloudFlashFrequency is 0
            for (cloud in sceneManager.getClouds()) {
                assertEquals("Cloud flash intensity must be 0 when cloudFlash is disabled", 0f, cloud.flashIntensity)
            }
            val active = sceneManager.lightnings.filter { it.isActive }
            for (l in active) {
                assertTrue("Any active lightning must be normal (not internal) when cloudFlashFreq is 0", !l.isInternalOnly)
                triggeredNormalLightning = true
            }
        }
        assertTrue("Normal lightnings should have triggered independently", triggeredNormalLightning)
    }

    @Test
    fun testCloudSpeedBasedOnDepth() {
        val cloudNear = StormCloud(id = 1, positionX = 0f, positionY = 0f, speedFactor = 1.0f, scale = 1.0f, opacity = 1.0f, textureIndex = 0)
        cloudNear.z = 1.0f
        // When z = 1.0f, speedZFactor must be exactly 1.45f (0.15 + 1.30)
        assertEquals(1.45f, cloudNear.speedZFactor, 0.001f)

        val cloudFar = StormCloud(id = 2, positionX = 0f, positionY = 0f, speedFactor = 1.0f, scale = 1.0f, opacity = 1.0f, textureIndex = 0)
        cloudFar.z = 0.3f
        // When z = 0.3f, speedZFactor must be exactly 0.15f (normZ = 0)
        assertEquals(0.15f, cloudFar.speedZFactor, 0.001f)

        // Test position updates
        cloudNear.update(deltaTime = 1.0f, windSpeed = 1.0f)
        assertEquals(1.45f, cloudNear.positionX, 0.001f)

        cloudFar.update(deltaTime = 1.0f, windSpeed = 1.0f)
        assertEquals(0.15f, cloudFar.positionX, 0.001f)
    }

    @Test
    fun testCloudFadeInAndFadeOut() {
        // 1. Spawning transition (Fade In)
        // Set mockConfig to 0 so we initialize with no clouds, then trigger density change to 50
        mockConfig.mockCloudDensity = 0
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)
        
        assertEquals(0, sceneManager.getClouds().size)

        mockConfig.mockCloudDensity = 50 // should trigger 5 active clouds
        // update(0.0f) triggers updateFromConfig and adjustClouds but advances no time, leaving opacity at 0f
        sceneManager.update(0.0f)
        
        val clouds = sceneManager.getClouds()
        assertEquals(5, clouds.size)
        // Since they were just created, their opacity should start at 0f
        for (c in clouds) {
            assertEquals(0f, c.opacity, 0.001f)
            assertTrue("targetOpacity should be set to positive value", c.targetOpacity > 0f)
        }

        // Simulate 0.5 seconds of time -> opacity should increase towards targetOpacity
        sceneManager.update(0.5f)
        for (c in clouds) {
            assertTrue("Opacity should have increased from 0f", c.opacity > 0f)
        }

        // 2. Despawning transition (Fade Out)
        mockConfig.mockCloudDensity = 0 // should trigger 0 active clouds
        sceneManager.update(0.016f)

        // The clouds are NOT immediately removed from list, but marked isFadingOut
        val cloudsAfterDespawn = sceneManager.getClouds()
        assertTrue("Clouds should not be immediately removed", cloudsAfterDespawn.isNotEmpty())
        for (c in cloudsAfterDespawn) {
            assertTrue("Clouds should be marked as fading out", c.isFadingOut)
        }

        // Simulate time to finish fading out (6.0 seconds total, in smaller steps of 0.1s to avoid boundary teleports)
        for (i in 0 until 60) {
            sceneManager.update(0.1f)
        }
        // They should be removed from the sceneManager's list entirely
        assertTrue("Faded out clouds should be removed from list", sceneManager.getClouds().isEmpty())
    }

    @Test
    fun testCloudDriftAndScaleOscillation() {
        val cloud = StormCloud(id = 1, positionX = 0f, positionY = 0f, speedFactor = 1.0f, scale = 1.0f, opacity = 0.5f, textureIndex = 0)
        cloud.reset(0f, 1.0f)
        
        // 1. Verify drift speed is initialized in range [-0.03f, 0.03f]
        assertTrue("driftSpeed (${cloud.driftSpeed}) should be in range [-0.03f, 0.03f]", cloud.driftSpeed in -0.0301f..0.0301f)
        
        // 2. Verify cloud moves even when windSpeed = 0f
        val startX = cloud.positionX
        cloud.update(deltaTime = 1.0f, windSpeed = 0f)
        assertTrue("Cloud should have moved due to driftSpeed", startX != cloud.positionX)
        
        // 3. Verify scale oscillates within the new bounds (+/- 56.25% of baseScale)
        val baseSc = cloud.baseScale
        
        // Force grow-only behavior
        cloud.onlyGrows = true
        cloud.pulseTime = 0f
        cloud.update(deltaTime = 0f, windSpeed = 0f) // recalculate scale
        val initialScaleGrow = cloud.scale
        assertTrue("For grow-only, scale should be >= baseScale", cloud.scale >= baseSc - 0.001f)
        assertTrue("Grow-only scale should be in range [baseScale, baseScale * 1.84375f]", cloud.scale in baseSc - 0.001f..baseSc * 1.84376f)
        
        cloud.update(deltaTime = 5.0f, windSpeed = 0f)
        assertTrue("Scale should change over time", initialScaleGrow != cloud.scale)
        assertTrue("Grow-only scale should remain in range [baseScale, baseScale * 1.84375f]", cloud.scale in baseSc - 0.001f..baseSc * 1.84376f)
        
        // Force shrink-only behavior
        cloud.onlyGrows = false
        cloud.update(deltaTime = 0f, windSpeed = 0f) // recalculate scale
        val initialScaleShrink = cloud.scale
        assertTrue("For shrink-only, scale should be <= baseScale", cloud.scale <= baseSc + 0.001f)
        assertTrue("Shrink-only scale should be in range [baseScale * 0.15625f, baseScale]", cloud.scale in baseSc * 0.15624f..baseSc + 0.001f)
        
        cloud.update(deltaTime = 5.0f, windSpeed = 0f)
        assertTrue("Scale should change over time", initialScaleShrink != cloud.scale)
        assertTrue("Shrink-only scale should remain in range [baseScale * 0.15625f, baseScale]", cloud.scale in baseSc * 0.15624f..baseSc + 0.001f)
        
        // 4. Verify scaling proportional to wind speed
        // Under zero wind, windFactor = 1.0f -> pulseTime increments by 0.1s
        val pTimeZero = cloud.pulseTime
        cloud.update(deltaTime = 0.1f, windSpeed = 0f)
        val deltaZero = cloud.pulseTime - pTimeZero
        
        // Under strong wind (0.15f), windFactor = 1.0f + 0.15f * 1.25 = 1.1875f -> pulseTime increments by 0.11875s
        val pTimeWind = cloud.pulseTime
        cloud.update(deltaTime = 0.1f, windSpeed = 0.15f)
        val deltaWind = cloud.pulseTime - pTimeWind
        
        assertTrue("Pulse time should accumulate faster with wind ($deltaWind vs $deltaZero)", deltaWind > deltaZero * 1.05f)

        // 5. Verify drift speed is fully attenuated at or above windThreshold (0.1f)
        // With windSpeed = 0.1f, driftInfluence should be 0.0f.
        // The cloud movement should be exactly windSpeed * speedFactor * speedZFactor * deltaTime.
        val startXWind = cloud.positionX
        cloud.update(deltaTime = 1.0f, windSpeed = 0.1f)
        val expectedMove = 0.1f * cloud.speedFactor * cloud.speedZFactor * 1.0f
        assertEquals(startXWind + expectedMove, cloud.positionX, 0.001f)

        // 6. Verify Y-axis oscillation
        val basePosY = cloud.basePositionY
        val initialPosY = cloud.positionY
        // With dynamicsSpeed = 1.0f, positionY should oscillate sutilmente around basePositionY
        assertTrue("Initial Y position should be near basePositionY", kotlin.math.abs(cloud.positionY - basePosY) <= 0.121f * cloud.baseScale)
        
        cloud.update(deltaTime = 2.0f, windSpeed = 0f, dynamicsSpeed = 1.0f)
        assertTrue("Y position should change over time", initialPosY != cloud.positionY)
        assertTrue("Y position should remain within oscillation bounds", kotlin.math.abs(cloud.positionY - basePosY) <= 0.121f * cloud.baseScale)
        
        // With dynamicsSpeed = 0f, Y position should be exactly basePositionY
        cloud.update(deltaTime = 1.0f, windSpeed = 0f, dynamicsSpeed = 0f)
        assertEquals(basePosY, cloud.positionY, 0.001f)
    }

    @Test
    fun testCloudDynamicsSpeedConfig() {
        val cloud = StormCloud(id = 1, positionX = 0f, positionY = 0f, speedFactor = 1.0f, scale = 1.0f, opacity = 0.5f, textureIndex = 0)
        cloud.reset(0f, 1.0f)
        
        // 1. With dynamicsSpeed = 0f (0% speed)
        // Breathing phase should not advance (pulseTime remains the same)
        val pTimeBefore = cloud.pulseTime
        cloud.update(deltaTime = 1.0f, windSpeed = 0f, dynamicsSpeed = 0f)
        assertEquals(pTimeBefore, cloud.pulseTime, 0.001f)
        
        // Scale should remain exactly baseScale (no amplitude fluctuation)
        assertEquals(cloud.baseScale, cloud.scale, 0.001f)

        // Y position should remain exactly basePositionY
        assertEquals(cloud.basePositionY, cloud.positionY, 0.001f)
        
        // Opacity transition should still progress at a minimum of 20% speed
        // Set targetOpacity to 1.0f (so it fades in)
        cloud.targetOpacity = 1.0f
        cloud.opacity = 0.5f
        cloud.update(deltaTime = 1.0f, windSpeed = 0f, dynamicsSpeed = 0f)
        // windFactorOpacity = 1.0f
        // activeFadeSpeed = 0.3375f * 1.0f * (0.2f + 0.8f * 0f) = 0.0675f
        // opacity should increase by exactly 0.0675f
        assertEquals(0.5675f, cloud.opacity, 0.001f)
    }

    @Test
    fun testLightningFlashToggleConfig() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        
        // 1. Enabled by default
        assertTrue(sceneManager.isLightningFlashEnabled())
        
        // 2. Disable
        mockConfig.mockLightningFlashEnabled = false
        sceneManager.update(0.016f)
        assertTrue(!sceneManager.isLightningFlashEnabled())
    }

    @Test
    fun testCloudFlashToggleConfig() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        
        // 1. Enabled by default
        assertTrue(sceneManager.isCloudFlashEnabled())
        
        // 2. Disable
        mockConfig.mockCloudFlashEnabled = false
        sceneManager.update(0.016f)
        assertTrue(!sceneManager.isCloudFlashEnabled())
    }

    @Test
    fun testInteractiveLightningTouchTrigger() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920) // set aspect ratio = 1080 / 1920 = 0.5625
        val aspectRatio = 0.5625f
        sceneManager.update(0.016f)

        // Queue a touch at the center: x = 540, y = 960 (corresponding to openglX = 0f, openglY = 0f)
        sceneManager.queueTouch(540f, 960f)
        sceneManager.update(0.016f)

        // Verify that one lightning became active
        val activeLightnings = sceneManager.lightnings.filter { it.isActive }
        assertEquals(1, activeLightnings.size)
        val l = activeLightnings[0]

        // Verify that the bottom-center of the lightning lands close to (0f, 0f)
        val rad = Math.toRadians(l.rotationAngle.toDouble()).toFloat()
        val startY = l.positionY + l.scaleY * 0.5f
        val bottomX = l.positionX + l.scaleY * kotlin.math.sin(rad)
        val bottomY = startY - l.scaleY * kotlin.math.cos(rad)

        assertEquals(0f, bottomX, 0.05f)
        assertEquals(0f, bottomY, 0.05f)
    }

    @Test
    fun testWindLinesSimulation() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)

        // 1. Enable wind lines and check generation count
        mockConfig.mockWindLinesEnabled = true
        mockConfig.mockWindLinesIntensity = 50
        sceneManager.update(0.016f)

        val targetCount = (50f / 100f * 8).toInt().coerceIn(1, 15) // should be 4
        assertEquals(targetCount, sceneManager.getWindLines().size)

        // Verify properties
        val firstLine = sceneManager.getWindLines()[0]
        assertTrue(firstLine.isActive)
        assertTrue(firstLine.length >= 0f)

        // 2. Update to check travel movement
        val initialX = firstLine.positionX
        sceneManager.update(0.1f)
        // positionX should change based on dirX and speed
        assertTrue(firstLine.positionX != initialX)

        // 3. Disable wind lines and check list is empty
        mockConfig.mockWindLinesEnabled = false
        sceneManager.update(0.016f)
        assertEquals(0, sceneManager.getWindLines().size)
    }

    @Test
    fun testVariableStormCycle() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)

        // 1. Enable variable storm mode with default duration (Media: Calm 50s, Trans 10s, Med 30s, Chao 25s)
        mockConfig.mockStormVariableEnabled = true
        mockConfig.mockStormVariableDuration = 1
        sceneManager.update(0.0f)

        val densityField = SceneManager::class.java.getDeclaredField("cloudDensity").apply { isAccessible = true }
        val rainField = SceneManager::class.java.getDeclaredField("rainIntensity").apply { isAccessible = true }
        val lightningField = SceneManager::class.java.getDeclaredField("lightningFrequency").apply { isAccessible = true }
        val windField = SceneManager::class.java.getDeclaredField("windIntensity").apply { isAccessible = true }

        // Start in Calm state (density=40, rain=15, wind=15, lightning=10)
        assertEquals(SceneManager.VariableStormPhase.CALM, sceneManager.getStormPhase())
        assertEquals(40, densityField.get(sceneManager) as Int)
        assertEquals(15, rainField.get(sceneManager) as Int)
        assertEquals(10, lightningField.get(sceneManager) as Int)
        assertEquals(15, windField.get(sceneManager) as Int)

        // 2. Advance past Calm (50s) + Transition (10s) -> Enters Medium Phase
        sceneManager.update(60.0f)
        assertEquals(SceneManager.VariableStormPhase.MEDIUM_UP, sceneManager.getStormPhase())
        assertEquals(65, densityField.get(sceneManager) as Int)
        assertEquals(55, rainField.get(sceneManager) as Int)
        assertEquals(47, lightningField.get(sceneManager) as Int)
        assertEquals(55, windField.get(sceneManager) as Int)

        // 3. Advance past Medium (30s) + Transition (10s) -> Enters Chaotic Phase
        sceneManager.update(40.0f)
        assertEquals(SceneManager.VariableStormPhase.CHAOTIC, sceneManager.getStormPhase())
        assertEquals(90, densityField.get(sceneManager) as Int)
        assertEquals(95, rainField.get(sceneManager) as Int)
        assertEquals(85, lightningField.get(sceneManager) as Int)
        assertEquals(95, windField.get(sceneManager) as Int)

        // 4. Advance past Chaotic (25s) + Transition (10s) -> Enters Medium Down Phase
        sceneManager.update(35.0f)
        assertEquals(SceneManager.VariableStormPhase.MEDIUM_DOWN, sceneManager.getStormPhase())
        assertEquals(65, densityField.get(sceneManager) as Int)
        assertEquals(55, rainField.get(sceneManager) as Int)

        // 5. Advance past Medium Down (30s) + Transition (10s) -> Returns to Calm
        sceneManager.update(40.0f)
        assertEquals(SceneManager.VariableStormPhase.CALM, sceneManager.getStormPhase())
        assertEquals(40, densityField.get(sceneManager) as Int)
        assertEquals(15, rainField.get(sceneManager) as Int)
        assertEquals(10, lightningField.get(sceneManager) as Int)
        assertEquals(15, windField.get(sceneManager) as Int)
    }

    @Test
    fun testVariableStormKeepsStrikingDuringRampToChaotic() {
        val runs = 20
        var strikes = 0
        repeat(runs) {
            val sceneManager = SceneManager(mockContext, mockConfig)
            sceneManager.onSurfaceChanged(1080, 1920)
            mockConfig.mockStormVariableEnabled = true
            mockConfig.mockStormVariableDuration = SceneManager.DURATION_MEDIA
            // Calm (50s) + transition (10s) + medium (30s) -> start of the 10s ramp to chaotic
            sceneManager.update(90.0f)
            assertEquals(SceneManager.VariableStormPhase.TRANSITION_TO_CHAOTIC, sceneManager.getStormPhase())

            val wasActive = BooleanArray(sceneManager.lightnings.size) { sceneManager.lightnings[it].isActive }
            while (sceneManager.getStormPhase() == SceneManager.VariableStormPhase.TRANSITION_TO_CHAOTIC) {
                sceneManager.update(1f / 60f)
                sceneManager.lightnings.forEachIndexed { index, l ->
                    if (l.isActive && !wasActive[index]) strikes++
                    wasActive[index] = l.isActive
                }
            }
        }
        // Delays go from about 6s down to 1.3s along the ramp: around 3 strikes per run
        assertTrue("Only $strikes strikes in $runs ramps", strikes >= runs * 2)
    }

    @Test
    fun testVariableStormDrivesCloudFlashFrequency() {
        mockConfig.mockCloudFlashFrequency = 0 // The cycle must win over the static setting
        mockConfig.mockStormVariableEnabled = true
        mockConfig.mockStormVariableDuration = SceneManager.DURATION_MEDIA
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)
        sceneManager.update(100.0f)
        assertEquals(SceneManager.VariableStormPhase.CHAOTIC, sceneManager.getStormPhase())

        var flashed = false
        repeat(20 * 60) {
            sceneManager.update(1f / 60f)
            if (sceneManager.getClouds().any { it.flashIntensity > 0f }) flashed = true
        }
        assertTrue("Clouds should flash in the chaotic phase", flashed)
    }

    @Test
    fun testLightningDurationAlsoChangesCloudFlashesLive() {
        mockConfig.mockCloudFlashFrequency = 50
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)

        fun litFrames(duration: Int): Int {
            mockConfig.mockLightningDuration = duration
            var lit = 0
            repeat(60 * 90) {
                sceneManager.update(1f / 60f)
                lit += sceneManager.getClouds().count { it.flashIntensity > 0f }
            }
            return lit
        }
        val short = litFrames(0)
        val long = litFrames(100) // Same scene: the wallpaper that is already set must follow the change
        assertTrue("Short: $short, long: $long", long > short * 1.5f)
    }

    @Test
    fun testCloudFlashWaitAdaptsToFrequencyChange() {
        val cloud = StormCloud(0, 0f, 0f, 0f, 1f, 1f, 0)
        cloud.update(1.0f, 0f, 1f, true, 10, 0) // Rare: waits at least 26s
        var flashed = false
        repeat(60) {
            cloud.update(1f / 60f, 0f, 1f, true, 100, 0) // Very frequent: at most 0.35s
            if (cloud.flashIntensity > 0f) flashed = true
        }
        assertTrue("The pending wait should shrink with the new frequency", flashed)
    }

    @Test
    fun testVariableStormPhaseDurationCorta() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)

        mockConfig.mockStormVariableEnabled = true
        mockConfig.mockStormVariableDuration = SceneManager.DURATION_CORTA // Corta: Calm 20s, Trans 5s, Med 15s, Chao 15s
        sceneManager.update(0.0f)

        assertEquals(20.0f, sceneManager.getCalmDuration(), 0.01f)
        assertEquals(15.0f, sceneManager.getMediumDuration(), 0.01f)
        assertEquals(15.0f, sceneManager.getChaoticDuration(), 0.01f)
        assertEquals(5.0f, sceneManager.getTransitionDuration(), 0.01f)
        assertEquals(SceneManager.VariableStormPhase.CALM, sceneManager.getStormPhase())

        // Past Calm (20s) + Trans (5s) -> Medium
        sceneManager.update(25.0f)
        assertEquals(SceneManager.VariableStormPhase.MEDIUM_UP, sceneManager.getStormPhase())

        // Past Medium (15s) + Trans (5s) -> Chaotic
        sceneManager.update(20.0f)
        assertEquals(SceneManager.VariableStormPhase.CHAOTIC, sceneManager.getStormPhase())
    }

    @Test
    fun testVariableStormPhaseDurationLarga() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)

        mockConfig.mockStormVariableEnabled = true
        mockConfig.mockStormVariableDuration = SceneManager.DURATION_LARGA // Larga: Calm 100s, Trans 15s, Med 60s, Chao 45s
        sceneManager.update(0.0f)

        assertEquals(100.0f, sceneManager.getCalmDuration(), 0.01f)
        assertEquals(60.0f, sceneManager.getMediumDuration(), 0.01f)
        assertEquals(45.0f, sceneManager.getChaoticDuration(), 0.01f)
        assertEquals(15.0f, sceneManager.getTransitionDuration(), 0.01f)
        assertEquals(SceneManager.VariableStormPhase.CALM, sceneManager.getStormPhase())

        // Past Calm (100s) + Trans (15s) -> Medium
        sceneManager.update(115.0f)
        assertEquals(SceneManager.VariableStormPhase.MEDIUM_UP, sceneManager.getStormPhase())

        // Past Medium (60s) + Trans (15s) -> Chaotic
        sceneManager.update(75.0f)
        assertEquals(SceneManager.VariableStormPhase.CHAOTIC, sceneManager.getStormPhase())
    }

    @Test
    fun testCloudLightningSpawningAndFallback() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.onSurfaceChanged(1080, 1920)

        // 1. Spawning Mode = 1 (Clouds only), with clouds present (Density = 50 -> 5 clouds)
        mockConfig.mockLightningSpawnMode = 1
        mockConfig.mockCloudDensity = 50
        mockConfig.mockLightningFrequency = 100 // triggers lightning immediately
        sceneManager.update(0.016f) // triggers layout adjustments and spawns clouds

        // Deactivate all lightnings so we start clean
        for (l in sceneManager.lightnings) {
            val field = l.javaClass.getDeclaredField("isActive").apply { isAccessible = true }
            field.set(l, false)
        }

        // Force a lightning trigger
        val delayField = SceneManager::class.java.getDeclaredField("nextLightningDelay").apply { isAccessible = true }
        delayField.set(sceneManager, 0.0f)
        val timeField = SceneManager::class.java.getDeclaredField("timeSinceLastLightning").apply { isAccessible = true }
        timeField.set(sceneManager, 10.0f)

        sceneManager.update(0.1f)

        // One lightning should be active, and its parentCloud should NOT be null!
        val activeLightnings = sceneManager.lightnings.filter { it.isActive }
        assertEquals(1, activeLightnings.size)
        val l = activeLightnings[0]
        assertNotNull("Lightning should be attached to a parent cloud", l.parentCloud)

        // 2. Spawning Mode = 1 (Clouds only), but NO clouds present (Density = 0)
        mockConfig.mockCloudDensity = 0
        repeat(40) { sceneManager.update(0.1f) } // let all clouds fade out and get removed
        
        // Deactivate all lightnings so we start clean
        for (lightning in sceneManager.lightnings) {
            val field = lightning.javaClass.getDeclaredField("isActive").apply { isAccessible = true }
            field.set(lightning, false)
            lightning.parentCloud = null
        }

        // Trigger another lightning
        delayField.set(sceneManager, 0.0f)
        timeField.set(sceneManager, 10.0f)
        sceneManager.update(0.1f)

        // One lightning should be active, but its parentCloud should be null (fallback to screen border)!
        val activeLightningsFallback = sceneManager.lightnings.filter { it.isActive }
        assertEquals(1, activeLightningsFallback.size)
        val lFallback = activeLightningsFallback[0]
        assertNull("Lightning should fallback to screen borders and have no parent cloud", lFallback.parentCloud)
    }

    @Test
    fun testApplySwipeWindImpulse_adjustsWindAngle() {
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.update(0.016f)

        val initialAngle = sceneManager.getCurrentWindAngle()
        sceneManager.applySwipeWindImpulse(2.0f)
        val afterPositiveAngle = sceneManager.getCurrentWindAngle()
        assertTrue("Wind angle should decrease after positive swipe", afterPositiveAngle < initialAngle)

        sceneManager.applySwipeWindImpulse(-4.0f)
        val afterNegativeAngle = sceneManager.getCurrentWindAngle()
        assertTrue("Wind angle should increase after negative swipe", afterNegativeAngle > afterPositiveAngle)
    }

    @Test
    fun testGustsPushRainAndCloudsTheSameWay() {
        for (direction in intArrayOf(0, 2)) {
            mockConfig.mockWindDirection = direction
            mockConfig.mockWindIntensity = 50
            val scene = SceneManager(mockContext, mockConfig)
            scene.onSurfaceChanged(1080, 2400)
            val calmAngle = abs(scene.getCurrentWindAngle())
            var maxAngle = 0f
            repeat(60 * 60) {
                scene.update(1f / 60f)
                val angle = scene.getCurrentWindAngle()
                assertTrue("Gust against the wind: $angle", if (direction == 0) angle < 0f else angle > 0f)
                assertTrue("The gust took away from the wind", abs(angle) >= calmAngle - 0.01f)
                maxAngle = maxOf(maxAngle, abs(angle))
            }
            assertTrue("No gust in a minute ($maxAngle)", maxAngle > calmAngle + 3f)
        }
    }

    @Test
    fun testBgBrightness_normalizedFloat() {
        val sceneManager = SceneManager(mockContext, mockConfig)

        mockConfig.mockBgBrightness = 100
        assertEquals(1.0f, sceneManager.getBgBrightness(), 0.001f)

        mockConfig.mockBgBrightness = 30
        assertEquals(0.3f, sceneManager.getBgBrightness(), 0.001f)

        mockConfig.mockBgBrightness = 60
        assertEquals(0.6f, sceneManager.getBgBrightness(), 0.001f)

        mockConfig.mockBgBrightness = 150
        assertEquals(1.5f, sceneManager.getBgBrightness(), 0.001f)
    }

    @Test
    fun testFullCloudMode_cloudLayersScaleAndYCoverage() {
        mockConfig.mockBackgroundIndex = 0
        val sceneManager = SceneManager(mockContext, mockConfig)
        sceneManager.update(0.016f)

        val clouds = sceneManager.getClouds()
        assertTrue(clouds.isNotEmpty())
        for (cloud in clouds) {
            assertTrue("Layer must be in closest half (>= 2), was: ${cloud.layerIndex}", cloud.layerIndex >= 2)
            assertTrue("Cloud baseScale (${cloud.baseScale}) must be >= ${1.40625f * 0.75f * 0.85f}", cloud.baseScale >= 1.40625f * 0.75f * 0.85f - 0.0001f)
            assertTrue("Cloud baseScale (${cloud.baseScale}) must be <= ${1.40625f * 0.75f}", cloud.baseScale <= 1.40625f * 0.75f + 0.0001f)
        }
        val minY = clouds.minOf { it.positionY }
        assertTrue("At least one cloud should be in the lower half in full cloud mode, was: $minY", minY < 0.20f)
    }

    // Runs a scene and checks on every frame that the promised number of clouds is on screen
    private fun assertCloudsStayVisible(width: Int, height: Int, swipe: Boolean = false, windFlips: Boolean = false) {
        val dt = 1f / 30f
        for (count in 1..10) for (wind in intArrayOf(0, 25, 100)) for (dynamics in intArrayOf(0, 100)) for (background in 0..1) {
            val config = MockConfigProvider().apply {
                mockCloudDensity = count
                mockWindIntensity = wind
                mockWindDirection = if (count % 2 == 0) 2 else 0
                mockCloudDynamicsSpeed = dynamics
                mockBackgroundIndex = background
                mockRainIntensity = 0
                mockWindLinesEnabled = false
            }
            val scene = SceneManager(mockContext, config)
            scene.onSurfaceChanged(width, height)
            var swipeOffset = 0f
            for (frame in 0 until 9000) {
                if (swipe) {
                    val target = if ((frame / 200) % 2 == 0) 1f else -1f
                    swipeOffset += (target - swipeOffset) * 4f * dt
                    scene.setCloudParallax(swipeOffset, 0f)
                }
                if (windFlips && frame % 1500 == 1499) config.mockWindDirection = 2 - config.mockWindDirection
                scene.update(dt)
                val visible = scene.countVisibleClouds()
                assertTrue(
                    "$visible of $count clouds visible at frame $frame (wind $wind, dynamics $dynamics, background $background)",
                    visible >= SceneManager.minVisibleClouds(count)
                )
            }
        }
    }

    @Test
    fun testMinVisibleClouds() {
        assertEquals(listOf(0, 1, 1, 1, 2, 3, 4, 5, 6, 7, 8), (0..10).map { SceneManager.minVisibleClouds(it) })
    }

    @Test
    fun testCloudsStayVisible_portrait() = assertCloudsStayVisible(1080, 2400)

    @Test
    fun testCloudsStayVisible_landscape() = assertCloudsStayVisible(2400, 1080)

    @Test
    fun testCloudsStayVisible_whileSwiping() = assertCloudsStayVisible(1080, 2400, swipe = true)

    @Test
    fun testCloudsStayVisible_whenWindTurns() = assertCloudsStayVisible(1080, 2400, windFlips = true)

    @Test
    fun testCloudsKeepMovingAndNeverJumpOnScreen() {
        val dt = 1f / 30f
        for (count in intArrayOf(1, 2, 10)) {
            val config = MockConfigProvider().apply {
                mockCloudDensity = count
                mockWindIntensity = 100
                mockWindDirection = 2
                mockRainIntensity = 0
            }
            val scene = SceneManager(mockContext, config)
            scene.onSurfaceChanged(1080, 2400)
            val lastX = HashMap<StormCloud, Float>()
            val entries = HashSet<StormCloud>()
            var arrivals = 0
            for (frame in 0 until 9000) {
                scene.update(dt)
                for (cloud in scene.getClouds()) {
                    val onScreen = abs(cloud.positionX) < 0.45f + cloud.halfWidth
                    val previous = lastX.put(cloud, cloud.positionX)
                    if (!onScreen) {
                        entries.add(cloud)
                        continue
                    }
                    if (entries.remove(cloud)) arrivals++
                    if (previous != null) {
                        val step = abs(cloud.positionX - previous)
                        assertTrue("Cloud jumped $step on screen ($count clouds)", step < 0.04f)
                    }
                }
            }
            assertTrue("Clouds must keep passing by, only $arrivals came in ($count clouds)", arrivals >= 3 * count)
        }
    }

    @Test
    fun testCloudsSurviveComingBackIntoView() {
        val scene = SceneManager(mockContext, mockConfig)
        scene.onSurfaceChanged(1080, 2400)
        scene.update(0.016f)
        val before = scene.getClouds().map { Triple(it.id, it.positionX, it.opacity) }
        assertEquals(5, scene.countVisibleClouds())

        scene.onSurfaceChanged(1080, 2400)
        assertEquals(before, scene.getClouds().map { Triple(it.id, it.positionX, it.opacity) })
    }

    @Test
    fun comingBackAfterAWhile_showsAnotherSky() {
        for (count in intArrayOf(1, 2, 5, 10)) {
            mockConfig.mockCloudDensity = count
            val scene = SceneManager(mockContext, mockConfig)
            scene.onReturnToView() // Before it has a size: nothing to do yet
            scene.onSurfaceChanged(1080, 2400)
            scene.update(0.016f)
            val aspect = 1080f / 2400f
            var smallest = aspect
            var largest = -aspect
            repeat(60) {
                scene.onReturnToView()
                assertEquals(count, scene.getClouds().size)
                assertEquals(count, scene.countVisibleClouds())
                val x = scene.getClouds().minByOrNull { it.id }!!.positionX
                smallest = minOf(smallest, x)
                largest = maxOf(largest, x)
            }
            assertTrue("The first cloud only moved from $smallest to $largest", largest - smallest > aspect)
        }
    }

    @Test
    fun everyTripOfACloud_looksDifferentWithinTheSameLimits() {
        for (background in 0..1) {
            mockConfig.mockBackgroundIndex = background
            val limit = if (background == 0) 0.75f else 1f
            val scene = SceneManager(mockContext, mockConfig)
            scene.onSurfaceChanged(1080, 2400)
            for (cloud in scene.getClouds()) {
                val startScale = cloud.baseScale
                val scales = mutableListOf<Float>()
                val heights = mutableListOf<Float>()
                val speeds = mutableListOf<Float>()
                repeat(400) {
                    cloud.wrap(0.45f, 0.2f)
                    scales.add(cloud.baseScale)
                    heights.add(cloud.basePositionY)
                    speeds.add(cloud.speedFactor)
                }
                assertTrue(scales.all { it in StormCloud.MIN_SCALE * limit..StormCloud.MAX_SCALE * limit })
                assertTrue(scales.max() - scales.min() > startScale * 0.2f)
                assertTrue(heights.max() - heights.min() > 0.1f)
                assertTrue(speeds.max() - speeds.min() > 0.4f)
                assertTrue("Clouds must not get bigger over time", scales.average() < startScale * 1.12f)
            }
        }
    }

    @Test
    fun boltsStartAtTheTopOrAtTheCenterOfTheirCloud() {
        val aspect = 1080f / 2400f
        var fromClouds = 0
        for (count in intArrayOf(1, 2, 5, 10)) {
            mockConfig.mockCloudDensity = count
            val scene = SceneManager(mockContext, mockConfig)
            scene.onSurfaceChanged(1080, 2400)
            repeat(400) { i ->
                if (i % 40 == 0) {
                    scene.onReturnToView()
                    scene.update(0.016f)
                }
                scene.queueTouch((i * 97 % 1080).toFloat(), (i * 211 % 2400).toFloat())
                val known = scene.lightnings.filter { it.isActive }.toSet()
                scene.update(1f / 30f)
                for (bolt in scene.lightnings.filter { it.isActive && it !in known }) {
                    val top = bolt.positionY + bolt.scaleY * 0.5f
                    val cloud = bolt.parentCloud
                    if (cloud == null) {
                        assertEquals(1f, top, 0.001f)
                        continue
                    }
                    fromClouds++
                    assertTrue(cloud in scene.getClouds())
                    // The cloud moves a little after the bolt is placed in the same frame
                    assertEquals(cloud.positionX, bolt.positionX, 0.05f)
                    assertEquals(cloud.positionY, top, 0.05f)
                    assertTrue("Hidden by its cloud", bolt.scaleY > cloud.scale * Lightning.HIDDEN_CLOUD_FRACTION + 0.1f)
                    assertTrue(abs(cloud.positionX) <= aspect + 0.05f)
                }
                repeat(20) { scene.update(1f / 30f) }
            }
        }
        assertTrue("Only $fromClouds bolts came out of a cloud", fromClouds > 20)
    }

    @Test
    fun testFewerCloudsKeepsTheVisibleOnes() {
        mockConfig.mockWindIntensity = 100
        for (attempt in 0 until 50) {
            mockConfig.mockCloudDensity = 10
            val scene = SceneManager(mockContext, mockConfig)
            scene.onSurfaceChanged(1080, 2400)
            repeat(900) { scene.update(1f / 30f) }
            mockConfig.mockCloudDensity = 4
            scene.update(1f / 30f)
            assertTrue(scene.countVisibleClouds() >= 2)
        }
    }

    @Test
    fun variableStorm_neverGoesOverWhatThePhoneAllows() {
        for ((clouds, rain, drops) in listOf(Triple(10, 100, 234), Triple(6, 75, 78), Triple(4, 50, 39))) {
            val config = MockConfigProvider().apply {
                mockStormVariableEnabled = true
                mockStormVariableDuration = SceneManager.DURATION_CORTA
                mockMaxClouds = clouds
                mockMaxRainIntensity = rain
            }
            val scene = SceneManager(null, config)
            scene.onSurfaceChanged(1080, 2316)
            var mostClouds = 0
            var mostDrops = 0
            repeat(60 * 240) {
                scene.update(1f / 60f)
                mostClouds = maxOf(mostClouds, scene.getClouds().count { !it.isFadingOut && !it.isLeaving })
                mostDrops = maxOf(mostDrops, scene.getRainDrops().count { !it.isRetiring })
            }
            assertTrue("$mostClouds clouds with a limit of $clouds", mostClouds in 1..clouds)
            assertTrue("$mostDrops drops with a limit of $drops", mostDrops in 1..drops)
        }
    }

    @Test
    fun limitsThatChangeWhileRunning_areApplied() {
        val config = MockConfigProvider().apply { mockCloudDensity = 10; mockRainIntensity = 100 }
        val scene = SceneManager(null, config)
        scene.onSurfaceChanged(1080, 2316)
        scene.update(1f / 60f)
        assertEquals(234, scene.getRainDrops().count { !it.isRetiring })
        config.mockMaxClouds = 4
        config.mockMaxRainIntensity = 50
        scene.update(1f / 60f)
        assertEquals(39, scene.getRainDrops().count { !it.isRetiring })
        assertEquals(4, scene.getClouds().count { !it.isFadingOut && !it.isLeaving })
    }
}
