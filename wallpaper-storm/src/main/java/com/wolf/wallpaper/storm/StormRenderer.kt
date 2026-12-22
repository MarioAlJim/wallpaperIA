package com.wolf.wallpaper.storm

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.SystemClock
import com.wolf.wallpaper.core.BackgroundLoader
import com.wolf.wallpaper.core.ColorRenderTarget
import com.wolf.wallpaper.core.ConfigManager
import com.wolf.wallpaper.core.CustomColor
import com.wolf.wallpaper.core.DevicePerformance
import com.wolf.wallpaper.core.GLRenderer
import com.wolf.wallpaper.core.GLRenderUtils
import com.wolf.wallpaper.storm.StormCloud
import com.wolf.wallpaper.core.StormObject
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

class StormRenderer(
    private val context: Context,
    private val sceneManager: SceneManager
) : GLRenderer {

    private var cloudProgram = 0
    private var rainProgram = 0
    private var lightningProgram = 0
    private var backgroundProgram = 0
    private var windProgram = 0
    private var elapsedTime = 0f

    // Texture IDs
    private var cloudTextures = IntArray(0) // 0 while it is not loaded
    private var lightningTextures = IntArray(0)
    private var lightningAspects = FloatArray(0)

    // Only some of the images are loaded at a time. The others take turns, see swapImages
    private var cloudImages = ImagePool(emptyList(), 0)
    private var lightningImages = ImagePool(emptyList(), 0)
    private var loadingSlots: List<Int> = emptyList() // Clouds first, then bolts
    private var isSwappingImages = false
    private var lastUpdateMillis = 0L

    // Clouds first and then bolts, decoded in the background and uploaded little by little
    private var imageLoader: BackgroundLoader<Bitmap>? = null
    private val backgroundTextures = IntArray(8)
    private val cloudBgTextures = IntArray(3)
    private var cloudBgTexturesLoaded = false
    private var currentCloudBgIndex = 0
    private var nextCloudBgIndex = 1
    private var cloudBgTransitionProgress = 0f
    private var isCloudBgTransitioning = false
    private var cloudBgDisplayTimer = 0f

    companion object {
        private const val IMAGE_MAX_SIZE = 512

        // Away for less than this, the scene carries on where it was
        private const val NEW_SKY_AFTER_MILLIS = 3000L
        private const val IMAGES_PER_SWAP = 3

        private const val CLOUD_BG_DISPLAY_TIME = 15.0f
        private const val CLOUD_BG_TRANSITION_TIME = 3.5f

        // Must match MAX_FLASH_LIGHTS in each shader
        private const val CLOUD_FLASH_LIGHTS = 3
        private const val CLOUD_BOLTS = 6 // MAX_BOLTS
        private const val BG_FLASH_LIGHTS = 4

        // Rain lines, in units of half the screen height
        private const val RAIN_FAR_HALF_WIDTH = 0.0016f
        private const val RAIN_NEAR_HALF_WIDTH = 0.0052f
        private const val RAIN_FAR_OPACITY = 0.55f
        private const val RAIN_NEAR_OPACITY = 0.50f
        private const val RAIN_LINE_STRETCH = 1.5f

        // How far the light of a flash travels, relative to the size of its cloud
        private const val FLASH_RADIUS_PER_SCALE = 1.25f
        private const val BG_FLASH_RADIUS_FACTOR = 1.3f

        // Share of the light that reaches other clouds, and how fast it drops with depth
        private const val NEIGHBOR_FLASH_GAIN = 0.6f
        private const val NEIGHBOR_FLASH_DEPTH_FALLOFF = 3.5f
        private const val MIN_FLASH_LIGHT = 0.01f
    }

    private var viewportWidth = 0
    private var viewportHeight = 0

    // Slower phones draw into this smaller image, which is then stretched over the screen
    private val sceneTarget = ColorRenderTarget("Storm")
    private var renderHeight = 0

    /** Ignores the resolution set for this phone, to measure what a whole frame costs. */
    var fullResolution = false

    val imagesLoaded: Boolean get() = imageLoader == null

    // Small prebaked noise grid sampled by storm_cloud.frag/background.frag's noise()/fbm()
    // for the Dark God Rays effect, replacing per-fragment sin()/fract() hash math.
    private var noiseTexture = 0
    private val noiseTextureSize = 64
    
    // MVP Matrices
    private val projectionMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16)

    // Aspect ratio and scaling
    private var aspectRatio = 1.0f
    private val backgroundAspectRatios = FloatArray(8) { 1.0f }

    // Buffers for geometric drawing
    private lateinit var fullscreenQuadBuffer: FloatBuffer
    private lateinit var cloudQuadBuffer: FloatBuffer
    private lateinit var lightningQuadBuffer: FloatBuffer
    private lateinit var backgroundQuadBuffer: FloatBuffer

    // Gyroscope tilt variables for cloud slicing parallax
    private var sensorTiltX = 0f
    private var sensorTiltY = 0f
    private var targetTiltX = 0f
    private var targetTiltY = 0f
    private var swipeOffset = 0f
    private var targetSwipeOffset = 0f

    // Reusable buffers to avoid allocations in drawRain and drawWindLines
    private var rainVertexBuffer: FloatBuffer? = null
    private var rainByteBuffer: ByteBuffer? = null
    private var rainCapacityBytes = 0

    private var windVertexBuffer: FloatBuffer? = null
    private var windByteBuffer: ByteBuffer? = null
    private var windCapacityBytes = 0

    // Reusable Kotlin arrays backing the vertex data before it's copied into the direct buffers above
    private var rainVertexData = FloatArray(0)
    private var windVertexData = FloatArray(0)

    // Reusable lists to avoid allocating new lists every frame when partitioning rain drops
    private val cloudRainBuffer = mutableListOf<RainDrop>()
    private val edgeRainBuffer = mutableListOf<RainDrop>()
    private val edgeBoltsBuffer = mutableListOf<Lightning>()
    private val cloudBoltsBuffer = mutableListOf<Lightning>()

    // Scratch matrices reused across per-object draw calls (clouds, lightning, background)
    private val scratchModelMatrix = FloatArray(16)
    private val scratchMVPMatrix = FloatArray(16)

    // Cached uniform locations, resolved once in onSurfaceCreated instead of being
    // re-queried via glGetUniformLocation (a string-hash lookup) on every single frame.

    private var cloudMvpHandle = -1
    private var cloudOpacityHandle = -1
    private var cloudTextureHandle = -1
    private var cloudFlashIntensityHandle = -1
    private var cloudFlashColorHandle = -1
    private var cloudCloudColorHandle = -1
    private var cloudHeightFactorHandle = -1
    private var cloudTimeHandle = -1
    private var cloudAspectHandle = -1
    private var cloudLightningPosHandle = -1
    private var cloudNoiseTextureHandle = -1
    private var cloudBgBrightnessHandle = -1
    private var cloudBoltCountHandle = -1
    private var cloudBoltEndsHandle = -1
    private var cloudBoltLevelHandle = -1
    private var cloudFlashLightCountHandle = -1
    private var cloudFlashLightPosHandle = -1
    private var cloudFlashLightColorHandle = -1
    private var cloudSizeHandle = -1

    private var rainMvpHandle = -1
    private var rainColorHandleCached = -1
    private var rainBgBrightnessHandle = -1
    private var rainFlashIntensityHandle = -1
    private var rainFlashColorHandle = -1

    private var windMvpHandle = -1
    private var windColorHandleCached = -1

    private var lightningMvpHandle = -1
    private var lightningFlashIntensityHandle = -1
    private var lightningIsTexturedHandle = -1
    private var lightningTextureHandle = -1
    private var lightningColorHandleCached = -1
    private var lightningGrowthProgressHandle = -1

    private var bgMvpHandle = -1
    private var bgFlashIntensityHandle = -1
    private var bgFlashColorHandle = -1
    private var bgTextureHandle = -1
    private var bgTextureNextHandle = -1
    private var bgTransitionAlphaHandle = -1
    private var bgIsCloudModeHandle = -1
    private var bgTimeHandle = -1
    private var bgAspectHandle = -1
    private var bgDropletsEnabledHandle = -1
    private var bgDropletsSizeHandle = -1
    private var bgRainColorHandle = -1
    private var bgRainIntensityHandle = -1
    private var bgLightningPosHandle = -1
    private var bgFlashLightCountHandle = -1
    private var bgFlashLightPosHandle = -1
    private var bgFlashLightColorHandle = -1
    private var bgNoiseTextureHandle = -1
    private var bgTexCoordScaleHandle = -1
    private var bgBrightnessHandle = -1

    init {
        Matrix.setIdentityM(identityMatrix, 0)
    }

    override fun onSurfaceCreated() {
        cloudBgTexturesLoaded = false
        hasLoadedLandscapeBackground = false
        lastCustomBgVersion = -1
        // Enable blending for textures and transparency effects
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        sceneTarget.resetAfterContextLoss()
        startLoadingImages()

        // Compile and link shaders
        val cloudVert = readAssetFile(context, "shaders/storm_cloud.vert")
        val cloudFrag = readAssetFile(context, "shaders/storm_cloud.frag")
        cloudProgram = createProgram(cloudVert, cloudFrag)

        val rainVert = readAssetFile(context, "shaders/rain.vert")
        val rainFrag = readAssetFile(context, "shaders/rain.frag")
        rainProgram = createProgram(rainVert, rainFrag)

        val lightningVert = readAssetFile(context, "shaders/lightning.vert")
        val lightningFrag = readAssetFile(context, "shaders/lightning.frag")
        lightningProgram = createProgram(lightningVert, lightningFrag)

        val backgroundVert = readAssetFile(context, "shaders/background.vert")
        val backgroundFrag = readAssetFile(context, "shaders/background.frag")
        backgroundProgram = createProgram(backgroundVert, backgroundFrag)

        val windVert = readAssetFile(context, "shaders/wind.vert")
        val windFrag = readAssetFile(context, "shaders/wind.frag")
        windProgram = createProgram(windVert, windFrag)

        cacheUniformLocations()

        // Load background textures (Lazy loading: only initialize the active background)
        backgroundTextures.indices.forEach { backgroundTextures[it] = 0 }
        loadBackgroundByIndex(sceneManager.getBackgroundIndex())

        noiseTexture = createNoiseTexture(noiseTextureSize)

        // Screen quad coordinates (for full-screen flash using identity matrix)
        val fullscreenCoords = floatArrayOf(
            -1f,  1f,
            -1f, -1f,
             1f,  1f,
             1f, -1f
        )
        fullscreenQuadBuffer = ByteBuffer.allocateDirect(fullscreenCoords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply {
                put(fullscreenCoords)
                position(0)
            }

        // Cloud quad coordinates with UV coordinates: (X, Y, U, V)
        val cloudCoords = floatArrayOf(
            -0.5f,  0.5f, 0f, 0f,
            -0.5f, -0.5f, 0f, 1f,
             0.5f,  0.5f, 1f, 0f,
             0.5f, -0.5f, 1f, 1f
        )
        cloudQuadBuffer = ByteBuffer.allocateDirect(cloudCoords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply {
                put(cloudCoords)
                position(0)
            }

        // Lightning quad coordinates with UV coordinates: (X, Y, U, V)
        val lightningCoords = floatArrayOf(
            -0.5f,  0.5f, 0f, 0f,
            -0.5f, -0.5f, 0f, 1f,
             0.5f,  0.5f, 1f, 0f,
             0.5f, -0.5f, 1f, 1f
        )
        lightningQuadBuffer = ByteBuffer.allocateDirect(lightningCoords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply {
                put(lightningCoords)
                position(0)
            }

        // Background quad coordinates with UV coordinates: (X, Y, U, V)
        val backgroundCoords = floatArrayOf(
            -1f,  1f, 0f, 0f,
            -1f, -1f, 0f, 1f,
             1f,  1f, 1f, 0f,
             1f, -1f, 1f, 1f
        )
        backgroundQuadBuffer = ByteBuffer.allocateDirect(backgroundCoords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply {
                put(backgroundCoords)
                position(0)
            }
    }

    private fun startLoadingImages() {
        imageLoader?.cancel()
        cloudImages = ImagePool(listImages("clouds"), SceneManager.MAX_CLOUD_TEXTURES)
        lightningImages = ImagePool(listImages("lightning"), SceneManager.MAX_LIGHTNING_TEXTURES)
        cloudTextures = IntArray(cloudImages.size)
        lightningTextures = IntArray(lightningImages.size)
        lightningAspects = FloatArray(lightningImages.size)
        sceneManager.lightningReady = false
        isSwappingImages = false
        val paths = cloudImages.loaded + lightningImages.loaded
        loadImages(paths.indices.toList(), paths)
    }

    private fun loadImages(slots: List<Int>, paths: List<String>) {
        loadingSlots = slots
        imageLoader = BackgroundLoader(paths, discard = { it.recycle() }) { path ->
            GLRenderUtils.decodeAsset(context, path, IMAGE_MAX_SIZE)
        }
    }

    /** Changes a few of the images that are not on screen for others that were not loaded. */
    private fun swapImages() {
        if (imageLoader != null) return
        val slots = mutableListOf<Int>()
        val paths = mutableListOf<String>()
        fun swap(pool: ImagePool, firstSlot: Int) {
            val free = pool.loaded.indices.filter { !isSlotInUse(firstSlot + it) }.shuffled()
            for (slot in free.take(IMAGES_PER_SWAP)) {
                paths.add(pool.swap(slot) ?: break)
                slots.add(firstSlot + slot)
            }
        }
        swap(cloudImages, 0)
        swap(lightningImages, cloudImages.size)
        if (slots.isEmpty()) return
        isSwappingImages = true
        loadImages(slots, paths)
    }

    private fun isSlotInUse(slot: Int): Boolean = if (slot < cloudTextures.size) {
        sceneManager.getClouds().any { it.textureIndex % cloudTextures.size == slot } ||
            sceneManager.getRoofClouds().any { it.textureIndex % cloudTextures.size == slot }
    } else {
        val bolt = slot - cloudTextures.size
        sceneManager.lightnings.any { it.isActive && it.selectedTextureIndex % lightningTextures.size == bolt }
    }

    private fun listImages(folder: String): List<String> = try {
        (context.assets.list(folder) ?: emptyArray())
            .filter { it.endsWith(".png") || it.endsWith(".webp") }.map { "$folder/$it" }
    } catch (e: IOException) {
        emptyList()
    }

    /**
     * Uploads one of the images that are ready, so no frame gets long. The clouds already in the
     * scene do not wait for their turn: they are there from the first frame.
     */
    private fun uploadLoadedImages() {
        val loader = imageLoader ?: return
        if (!isSwappingImages) {
            for (cloud in sceneManager.getRoofClouds() + sceneManager.getClouds()) {
                if (cloudTextures.isEmpty()) break
                val index = cloud.textureIndex % cloudTextures.size
                if (loader.isPending(index)) uploadImage(loader, index)
            }
        }
        // An image is never changed while it is being seen
        val ready = loader.nextReady { !isSwappingImages || !isSlotInUse(loadingSlots[it]) }
        if (ready >= 0) uploadImage(loader, ready)
        if (loader.pendingCount == 0) {
            // A bolt that could not be loaded is drawn with another one, with its shape
            val spare = lightningTextures.indexOfFirst { it != 0 }
            for (i in lightningTextures.indices) {
                if (lightningTextures[i] == 0 && spare >= 0) lightningAspects[i] = lightningAspects[spare]
            }
            sceneManager.lightningImageAspects = if (spare >= 0) lightningAspects else null
            sceneManager.lightningReady = true
            imageLoader = null
        }
    }

    private fun uploadImage(loader: BackgroundLoader<Bitmap>, index: Int) {
        val bitmap = loader.take(index) ?: return
        val aspect = bitmap.width.toFloat() / bitmap.height
        val texture = GLRenderUtils.uploadTexture(bitmap)
        if (texture == 0) return
        val slot = loadingSlots[index]
        if (slot < cloudTextures.size) {
            deleteTexture(cloudTextures[slot])
            cloudTextures[slot] = texture
        } else {
            val bolt = slot - cloudTextures.size
            deleteTexture(lightningTextures[bolt])
            lightningTextures[bolt] = texture
            lightningAspects[bolt] = aspect
        }
    }

    private fun deleteTexture(texture: Int) {
        if (texture != 0) GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
    }

    // An image that could not be loaded is replaced by any other one
    private fun cloudTexture(cloud: StormCloud): Int {
        if (cloudTextures.isEmpty()) return 0
        val texture = cloudTextures[cloud.textureIndex % cloudTextures.size]
        return if (texture != 0) texture else cloudTextures.firstOrNull { it != 0 } ?: 0
    }

    private fun lightningTexture(lightning: Lightning): Int {
        if (lightningTextures.isEmpty()) return 0
        val texture = lightningTextures[lightning.selectedTextureIndex % lightningTextures.size]
        return if (texture != 0) texture else lightningTextures.firstOrNull { it != 0 } ?: 0
    }

    private fun cacheUniformLocations() {
        cloudMvpHandle = GLES30.glGetUniformLocation(cloudProgram, "uMVPMatrix")
        cloudOpacityHandle = GLES30.glGetUniformLocation(cloudProgram, "uOpacity")
        cloudTextureHandle = GLES30.glGetUniformLocation(cloudProgram, "uTexture")
        cloudFlashIntensityHandle = GLES30.glGetUniformLocation(cloudProgram, "uFlashIntensity")
        cloudFlashColorHandle = GLES30.glGetUniformLocation(cloudProgram, "uFlashColor")
        cloudCloudColorHandle = GLES30.glGetUniformLocation(cloudProgram, "uCloudColor")
        cloudHeightFactorHandle = GLES30.glGetUniformLocation(cloudProgram, "uHeightFactor")
        cloudTimeHandle = GLES30.glGetUniformLocation(cloudProgram, "uTime")
        cloudAspectHandle = GLES30.glGetUniformLocation(cloudProgram, "uAspectRatio")
        cloudLightningPosHandle = GLES30.glGetUniformLocation(cloudProgram, "uLightningPos")
        cloudNoiseTextureHandle = GLES30.glGetUniformLocation(cloudProgram, "uNoiseTexture")
        cloudBgBrightnessHandle = GLES30.glGetUniformLocation(cloudProgram, "uBgBrightness")
        cloudBoltCountHandle = GLES30.glGetUniformLocation(cloudProgram, "uBoltCount")
        cloudBoltEndsHandle = GLES30.glGetUniformLocation(cloudProgram, "uBoltEnds")
        cloudBoltLevelHandle = GLES30.glGetUniformLocation(cloudProgram, "uBoltLevel")
        cloudFlashLightCountHandle = GLES30.glGetUniformLocation(cloudProgram, "uFlashLightCount")
        cloudFlashLightPosHandle = GLES30.glGetUniformLocation(cloudProgram, "uFlashLightPos")
        cloudFlashLightColorHandle = GLES30.glGetUniformLocation(cloudProgram, "uFlashLightColor")
        cloudSizeHandle = GLES30.glGetUniformLocation(cloudProgram, "uCloudSize")

        rainMvpHandle = GLES30.glGetUniformLocation(rainProgram, "uMVPMatrix")
        rainColorHandleCached = GLES30.glGetUniformLocation(rainProgram, "uRainColor")
        rainBgBrightnessHandle = GLES30.glGetUniformLocation(rainProgram, "uBgBrightness")
        rainFlashIntensityHandle = GLES30.glGetUniformLocation(rainProgram, "uFlashIntensity")
        rainFlashColorHandle = GLES30.glGetUniformLocation(rainProgram, "uFlashColor")

        windMvpHandle = GLES30.glGetUniformLocation(windProgram, "uMVPMatrix")
        windColorHandleCached = GLES30.glGetUniformLocation(windProgram, "uWindColor")

        lightningMvpHandle = GLES30.glGetUniformLocation(lightningProgram, "uMVPMatrix")
        lightningFlashIntensityHandle = GLES30.glGetUniformLocation(lightningProgram, "uFlashIntensity")
        lightningIsTexturedHandle = GLES30.glGetUniformLocation(lightningProgram, "uIsTextured")
        lightningTextureHandle = GLES30.glGetUniformLocation(lightningProgram, "uTexture")
        lightningColorHandleCached = GLES30.glGetUniformLocation(lightningProgram, "uLightningColor")
        lightningGrowthProgressHandle = GLES30.glGetUniformLocation(lightningProgram, "uGrowthProgress")

        bgMvpHandle = GLES30.glGetUniformLocation(backgroundProgram, "uMVPMatrix")
        bgFlashIntensityHandle = GLES30.glGetUniformLocation(backgroundProgram, "uFlashIntensity")
        bgFlashColorHandle = GLES30.glGetUniformLocation(backgroundProgram, "uFlashColor")
        bgTextureHandle = GLES30.glGetUniformLocation(backgroundProgram, "uTexture")
        bgTextureNextHandle = GLES30.glGetUniformLocation(backgroundProgram, "uTextureNext")
        bgTransitionAlphaHandle = GLES30.glGetUniformLocation(backgroundProgram, "uTransitionAlpha")
        bgIsCloudModeHandle = GLES30.glGetUniformLocation(backgroundProgram, "uIsCloudMode")
        bgTimeHandle = GLES30.glGetUniformLocation(backgroundProgram, "uTime")
        bgAspectHandle = GLES30.glGetUniformLocation(backgroundProgram, "uAspectRatio")
        bgDropletsEnabledHandle = GLES30.glGetUniformLocation(backgroundProgram, "uScreenDropletsEnabled")
        bgDropletsSizeHandle = GLES30.glGetUniformLocation(backgroundProgram, "uScreenDropletsSize")
        bgRainColorHandle = GLES30.glGetUniformLocation(backgroundProgram, "uRainColor")
        bgRainIntensityHandle = GLES30.glGetUniformLocation(backgroundProgram, "uRainIntensity")
        bgLightningPosHandle = GLES30.glGetUniformLocation(backgroundProgram, "uLightningPos")
        bgFlashLightCountHandle = GLES30.glGetUniformLocation(backgroundProgram, "uFlashLightCount")
        bgFlashLightPosHandle = GLES30.glGetUniformLocation(backgroundProgram, "uFlashLightPos")
        bgFlashLightColorHandle = GLES30.glGetUniformLocation(backgroundProgram, "uFlashLightColor")
        bgNoiseTextureHandle = GLES30.glGetUniformLocation(backgroundProgram, "uNoiseTexture")
        bgTexCoordScaleHandle = GLES30.glGetUniformLocation(backgroundProgram, "uTexCoordScale")
        bgBrightnessHandle = GLES30.glGetUniformLocation(backgroundProgram, "uBgBrightness")
    }

    override fun onSurfaceChanged(width: Int, height: Int) {
        viewportWidth = width
        viewportHeight = height
        GLES30.glViewport(0, 0, width, height)
        aspectRatio = if (height > 0) width.toFloat() / height.toFloat() else 1.0f
        // Setup orthographic camera matrix (RF-006: Keeps proportions in rotation/scale)
        Matrix.orthoM(projectionMatrix, 0, -aspectRatio, aspectRatio, -1f, 1f, -1f, 1f)
        sceneManager.onSurfaceChanged(width, height)
    }

    // Builds a small tileable grid of random single-channel values sampled by
    // storm_cloud.frag/background.frag's noise()/fbm() for the Dark God Rays effect.
    // GL_LINEAR + GL_REPEAT reproduces the same bilinear-interpolated value noise the
    // shaders used to compute per-fragment via sin()/fract() hash math, but as one
    // hardware-filtered texture fetch instead of four hash calls per octave.
    private fun createNoiseTexture(size: Int): Int {
        val textureIds = IntArray(1)
        GLES30.glGenTextures(1, textureIds, 0)
        val textureId = textureIds[0]
        if (textureId == 0) return 0

        val random = kotlin.random.Random(0)
        val buffer = ByteBuffer.allocateDirect(size * size).order(ByteOrder.nativeOrder())
        repeat(size * size) {
            buffer.put(random.nextInt(256).toByte())
        }
        buffer.position(0)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, size, size, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buffer)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return textureId
    }
    override fun onVisibilityChanged(visible: Boolean) {
        if (!visible || lastUpdateMillis == 0L) return
        if (SystemClock.elapsedRealtime() - lastUpdateMillis < NEW_SKY_AFTER_MILLIS) return
        sceneManager.onReturnToView()
        swapImages()
    }

    override fun onUpdate(deltaTime: Float) {
        lastUpdateMillis = SystemClock.elapsedRealtime()
        elapsedTime += deltaTime
        val lerpFactor = 5f * deltaTime
        sensorTiltX += (targetTiltX - sensorTiltX) * lerpFactor
        sensorTiltY += (targetTiltY - sensorTiltY) * lerpFactor
        
        // Smoothly interpolate the swipe offset to make dragging/swiping look soft and fluid
        val swipeLerpFactor = 4f * deltaTime
        swipeOffset += (targetSwipeOffset - swipeOffset) * swipeLerpFactor
        
        if (sceneManager.getBackgroundIndex() == 0) {
            if (isCloudBgTransitioning) {
                cloudBgTransitionProgress += deltaTime / CLOUD_BG_TRANSITION_TIME
                if (cloudBgTransitionProgress >= 1.0f) {
                    cloudBgTransitionProgress = 0f
                    isCloudBgTransitioning = false
                    currentCloudBgIndex = nextCloudBgIndex
                    cloudBgDisplayTimer = 0f
                }
            } else {
                cloudBgDisplayTimer += deltaTime
                if (cloudBgDisplayTimer >= CLOUD_BG_DISPLAY_TIME) {
                    isCloudBgTransitioning = true
                    cloudBgTransitionProgress = 0f
                    nextCloudBgIndex = (currentCloudBgIndex + 1 + kotlin.random.Random.nextInt(2)) % 3
                }
            }
        }

        sceneManager.setCloudParallax(
            swipeOffset,
            if (sceneManager.configProvider.isSunnyGyroEnabled()) sensorTiltX * 0.12f else 0f
        )
        sceneManager.update(deltaTime)
    }

    override fun onDrawFrame() {
        uploadLoadedImages()
        val scale = if (fullResolution) 1f else DevicePerformance.spec.renderScale
        val targetHeight = (viewportHeight * scale).toInt()
        val isScaled = scale < 1f && sceneTarget.ensure((viewportWidth * scale).toInt(), targetHeight)
        if (isScaled) {
            renderHeight = targetHeight
            sceneTarget.bind()
            drawFrame(sceneManager)
            sceneTarget.blitToScreen(viewportWidth, viewportHeight)
        } else {
            sceneTarget.release()
            renderHeight = viewportHeight
            drawFrame(sceneManager)
        }
    }

    override fun onTouchEvent(x: Float, y: Float) {
        sceneManager.queueTouch(x, y)
    }

    override fun onOffsetsChanged(xOffset: Float, yOffset: Float) {
        val clampedX = xOffset.coerceIn(0f, 1f)
        targetSwipeOffset = (clampedX - 0.5f) * 2.0f
    }

    /** System battery saver state, set by the host (any thread). While on, frames drop to
     * [ConfigManager.POWER_SAVE_FPS]. */
    @Volatile var powerSaveMode: Boolean = false

    override fun targetFrameIntervalNanos(): Long {
        val fps = ConfigManager.effectiveFps(sceneManager.configProvider.getTargetFps(), powerSaveMode)
        return 1_000_000_000L / fps
    }

    override fun onSensorValuesChanged(tiltX: Float, tiltY: Float) {
        if (sceneManager.configProvider.isSunnyGyroEnabled()) {
            targetTiltX = tiltX
            targetTiltY = tiltY
        } else {
            targetTiltX = 0f
            targetTiltY = 0f
        }
    }

    /**
     * Aggregated lightning-flash contribution over some subset of [Lightning]s (the exact
     * subset depends on the caller's predicate — see [aggregateLightningFlash]). Computed once
     * per frame and reused wherever the same subset would otherwise be re-aggregated.
     */
    private class LightningFlashAggregate(
        var maxIntensity: Float = 0f,
        var resolvedR: Float = 0f,
        var resolvedG: Float = 0f,
        var resolvedB: Float = 0f,
        var activeCount: Int = 0,
        var brightest: Lightning? = null
    )

    private val emptyLightningFlash = LightningFlashAggregate()
    private val stormFlashScratch = LightningFlashAggregate()

    private inline fun aggregateLightningFlash(
        lightnings: List<Lightning>,
        predicate: (Lightning) -> Boolean
    ): LightningFlashAggregate {
        var maxIntensity = 0f
        var resolvedR = 0f
        var resolvedG = 0f
        var resolvedB = 0f
        var activeCount = 0
        var brightest: Lightning? = null
        for (lightning in lightnings) {
            if (predicate(lightning)) {
                if (lightning.intensity > maxIntensity) {
                    maxIntensity = lightning.intensity
                    brightest = lightning
                }
                val color = lightning.customColor ?: getLightningColor(lightning.selectedColorIndex)
                resolvedR += color[0] * lightning.intensity
                resolvedG += color[1] * lightning.intensity
                resolvedB += color[2] * lightning.intensity
                activeCount++
            }
        }
        if (activeCount == 0) return emptyLightningFlash
        return stormFlashScratch.apply {
            this.maxIntensity = maxIntensity
            this.resolvedR = resolvedR
            this.resolvedG = resolvedG
            this.resolvedB = resolvedB
            this.activeCount = activeCount
            this.brightest = brightest
        }
    }

    // Clouds with a discharge inside in the current frame, and scratch arrays for their uniforms
    private val flashingClouds = ArrayList<StormCloud>()
    private val flashPosScratch = FloatArray(BG_FLASH_LIGHTS * 3)
    private val flashColorScratch = FloatArray(BG_FLASH_LIGHTS * 3)
    private val flashLevelScratch = FloatArray(BG_FLASH_LIGHTS)
    private var flashScratchCount = 0

    private fun collectFlashingClouds(clouds: List<StormCloud>) {
        flashingClouds.clear()
        for (i in clouds.indices) {
            if (clouds[i].flashIntensity > MIN_FLASH_LIGHT) flashingClouds.add(clouds[i])
        }
    }

    private fun cloudDrawX(cloud: StormCloud): Float = cloud.positionX + sceneManager.cloudShiftX(cloud)

    private fun cloudDrawY(cloud: StormCloud): Float = cloud.positionY + gyroShiftY(cloud.z)

    // Foreground objects (z = 1.0) shift more with the gyroscope; background ones (z = 0.3) less
    private fun gyroShiftY(z: Float): Float {
        if (!sceneManager.configProvider.isSunnyGyroEnabled()) return 0f
        return sensorTiltY * 0.12f * SceneManager.parallaxDepthFactor(z)
    }

    // A bolt that comes out of a cloud follows it on swipes too; the others only on tilts
    private fun lightningDrawX(lightning: Lightning): Float {
        val shift = when {
            lightning.parentCloud != null -> sceneManager.cloudShiftX(lightning.z)
            sceneManager.configProvider.isSunnyGyroEnabled() ->
                sensorTiltX * 0.12f * SceneManager.parallaxDepthFactor(lightning.z)
            else -> 0f
        }
        return lightning.positionX + shift
    }

    private fun lightningDrawY(lightning: Lightning): Float = lightning.positionY + gyroShiftY(lightning.z)

    /** Sends the center of the bolt as drawn, in the -1..1 screen coordinates the shaders expect. */
    private fun uploadLightningPos(handle: Int, lightning: Lightning?) {
        if (lightning == null) {
            GLES30.glUniform2f(handle, 0f, 1f)
            return
        }
        // It is rotated around its top end, which moves the center sideways and up
        val angle = Math.toRadians(lightning.rotationAngle.toDouble()).toFloat()
        val halfHeight = lightning.scaleY * 0.5f
        val centerX = lightningDrawX(lightning) + halfHeight * sin(angle)
        val centerY = lightningDrawY(lightning) + halfHeight * (1f - cos(angle))
        GLES30.glUniform2f(handle, centerX / aspectRatio, centerY)
    }

    private val boltEndsScratch = FloatArray(CLOUD_BOLTS * 4)
    private val boltLevelScratch = FloatArray(CLOUD_BOLTS)

    /** Sends both ends of every bolt in [flash] as drawn, so the clouds know how close they are. */
    private fun uploadBolts(flash: LightningFlashAggregate) {
        var count = 0
        if (flash.maxIntensity > 0f) {
            for (bolt in sceneManager.lightnings) {
                if (!bolt.isActive || bolt.isInternalOnly || count == CLOUD_BOLTS) continue
                // It hangs from its top end, which is also the center of its rotation
                val angle = Math.toRadians(bolt.rotationAngle.toDouble()).toFloat()
                val length = bolt.scaleY * bolt.growthProgress
                val topX = lightningDrawX(bolt)
                val topY = lightningDrawY(bolt) + bolt.scaleY * 0.5f
                boltEndsScratch[count * 4] = topX
                boltEndsScratch[count * 4 + 1] = topY
                boltEndsScratch[count * 4 + 2] = topX + length * sin(angle)
                boltEndsScratch[count * 4 + 3] = topY - length * cos(angle)
                boltLevelScratch[count] = bolt.intensity / flash.maxIntensity
                count++
            }
        }
        GLES30.glUniform1i(cloudBoltCountHandle, count)
        if (count > 0) {
            GLES30.glUniform4fv(cloudBoltEndsHandle, count, boltEndsScratch, 0)
            GLES30.glUniform1fv(cloudBoltLevelHandle, count, boltLevelScratch, 0)
        }
    }

    /** Fills the scratch arrays with the [limit] strongest lights seen by [target], or by the sky if null. */
    private fun selectFlashLights(target: StormCloud?, limit: Int) {
        flashScratchCount = 0
        for (i in flashingClouds.indices) {
            val source = flashingClouds[i]
            var level = source.flashIntensity * source.opacity
            var radius = source.scale * FLASH_RADIUS_PER_SCALE
            val lightX = cloudDrawX(source) + source.flashOffsetX
            val lightY = cloudDrawY(source) + source.flashOffsetY
            if (target == null) {
                radius *= BG_FLASH_RADIUS_FACTOR
            } else if (source !== target) {
                // Skip the clouds the light cannot touch: the shader costs nothing for them
                if (abs(cloudDrawX(target) - lightX) > radius + target.halfWidth ||
                    abs(cloudDrawY(target) - lightY) > radius + target.scale * 0.5f
                ) continue
                level *= NEIGHBOR_FLASH_GAIN * exp(-abs(source.z - target.z) * NEIGHBOR_FLASH_DEPTH_FALLOFF)
            }
            if (level > MIN_FLASH_LIGHT) insertFlashLight(level, lightX, lightY, radius, source.flashColor, limit)
        }
    }

    // Keeps the scratch arrays sorted from strongest to weakest, dropping what does not fit
    private fun insertFlashLight(level: Float, x: Float, y: Float, radius: Float, color: FloatArray, limit: Int) {
        var slot = flashScratchCount
        while (slot > 0 && flashLevelScratch[slot - 1] < level) slot--
        if (slot >= limit) return
        if (flashScratchCount < limit) flashScratchCount++
        for (i in flashScratchCount - 1 downTo slot + 1) {
            flashLevelScratch[i] = flashLevelScratch[i - 1]
            for (c in 0 until 3) {
                flashPosScratch[i * 3 + c] = flashPosScratch[(i - 1) * 3 + c]
                flashColorScratch[i * 3 + c] = flashColorScratch[(i - 1) * 3 + c]
            }
        }
        flashLevelScratch[slot] = level
        flashPosScratch[slot * 3] = x
        flashPosScratch[slot * 3 + 1] = y
        flashPosScratch[slot * 3 + 2] = radius
        for (c in 0 until 3) flashColorScratch[slot * 3 + c] = color[c] * level
    }

    private fun uploadFlashLights(countHandle: Int, posHandle: Int, colorHandle: Int) {
        GLES30.glUniform1i(countHandle, flashScratchCount)
        if (flashScratchCount > 0) {
            GLES30.glUniform3fv(posHandle, flashScratchCount, flashPosScratch, 0)
            GLES30.glUniform3fv(colorHandle, flashScratchCount, flashColorScratch, 0)
        }
    }

    private fun drawFrame(sceneManager: SceneManager) {

        // Clear background with deep dark storm color
        var clearR = 0.04f
        var clearG = 0.04f
        var clearB = 0.06f

        val lightningFlashEnabled = sceneManager.isLightningFlashEnabled()

        // Apply lightning flash peak color directly to background if enabled. drawBackground()
        // and drawLightning() need this exact same aggregate (same predicate, same lightning
        // list) below, so it's computed once here and threaded through instead of each of the
        // three re-running the same loop over sceneManager.lightnings every frame.
        val stormFlash = if (lightningFlashEnabled) {
            aggregateLightningFlash(sceneManager.lightnings) { it.isActive && !it.isInternalOnly }
        } else {
            emptyLightningFlash
        }

        if (stormFlash.activeCount > 0) {
            val flashCoeff = stormFlash.maxIntensity * 0.45f
            clearR += (stormFlash.resolvedR / stormFlash.activeCount) * flashCoeff
            clearG += (stormFlash.resolvedG / stormFlash.activeCount) * flashCoeff
            clearB += (stormFlash.resolvedB / stormFlash.activeCount) * flashCoeff
        }

        GLES30.glClearColor(clearR, clearG, clearB, 1.0f)
        // Color only: the EGL surface has no depth buffer (nothing here depth-tests).
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        // Render layered elements in order: Fondo -> Gotas de Nube -> Rayos del borde -> Nubes, cada una con sus rayos detras -> Gotas de Borde
        val allRain = sceneManager.getRainDrops()
        cloudRainBuffer.clear()
        edgeRainBuffer.clear()
        for (drop in allRain) {
            if (drop.spawnFromCloud) cloudRainBuffer.add(drop) else edgeRainBuffer.add(drop)
        }

        collectFlashingClouds(sceneManager.getClouds())
        drawBackground(sceneManager.getBackgroundIndex(), stormFlash)
        drawRain(cloudRainBuffer, sceneManager.getRainColorIndex(), stormFlash)
        drawLightning(sceneManager.lightnings, stormFlash)
        if (sceneManager.isWindLinesEnabled() && sceneManager.getWindIntensity() >= 50) {
            sceneManager.sortWindLinesByDepth()
            drawWindLines(sceneManager.getWindLines())
        }
        sceneManager.sortCloudsByDepth()
        drawClouds(sceneManager.getRoofClouds(), stormFlash)
        drawCloudsWithBolts(sceneManager.getClouds(), stormFlash)
        drawRain(edgeRainBuffer, sceneManager.getRainColorIndex(), stormFlash)
    }

    // Each bolt goes right behind the cloud it comes out of, and in front of the ones further away
    private fun drawCloudsWithBolts(clouds: List<StormCloud>, flash: LightningFlashAggregate) {
        var drawn = 0
        for (i in clouds.indices) {
            cloudBoltsBuffer.clear()
            for (lightning in sceneManager.lightnings) {
                if (isBoltDrawn(lightning) && lightning.parentCloud === clouds[i]) cloudBoltsBuffer.add(lightning)
            }
            if (cloudBoltsBuffer.isEmpty()) continue
            drawClouds(clouds.subList(drawn, i), flash)
            drawBolts(cloudBoltsBuffer)
            drawn = i
        }
        drawClouds(clouds.subList(drawn, clouds.size), flash)
    }

    private fun isBoltDrawn(lightning: Lightning): Boolean = lightning.isActive && !lightning.isInternalOnly

    private fun drawClouds(clouds: List<StormCloud>, globalLightningFlash: LightningFlashAggregate) {
        if (clouds.isEmpty()) return

        GLES30.glUseProgram(cloudProgram)
        val mvpMatrixHandle = cloudMvpHandle
        val opacityHandle = cloudOpacityHandle
        val textureHandle = cloudTextureHandle
        val flashIntensityHandle = cloudFlashIntensityHandle
        val flashColorHandle = cloudFlashColorHandle
        val cloudColorHandle = cloudCloudColorHandle
        val heightFactorHandle = cloudHeightFactorHandle
        // Harmonized atmospheric storm filter consistent with the background sky
        if (sceneManager.getBackgroundIndex() == 0) {
            GLES30.glUniform3f(cloudColorHandle, 0.62f, 0.66f, 0.80f)
        } else {
            GLES30.glUniform3f(cloudColorHandle, 0.70f, 0.70f, 0.70f)
        }
        GLES30.glUniform1f(cloudBgBrightnessHandle, sceneManager.getBgBrightness())

        // Bind additional uniforms for refraction and dark god rays
        val timeHandle = cloudTimeHandle
        val aspectHandle = cloudAspectHandle
        val lightningPosHandle = cloudLightningPosHandle

        GLES30.glUniform1f(timeHandle, elapsedTime)
        GLES30.glUniform1f(aspectHandle, aspectRatio)

        uploadLightningPos(lightningPosHandle, globalLightningFlash.brightest)

        // Bind positions attribute (location 0)
        cloudQuadBuffer.position(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, cloudQuadBuffer)
        GLES30.glEnableVertexAttribArray(0)

        // Bind UV coordinates attribute (location 1)
        cloudQuadBuffer.position(2)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, cloudQuadBuffer)
        GLES30.glEnableVertexAttribArray(1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1i(textureHandle, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, noiseTexture)
        GLES30.glUniform1i(cloudNoiseTextureHandle, 1)

        // The bolts light up the most what is closest to them
        uploadBolts(globalLightningFlash)
        val boltCount = globalLightningFlash.activeCount
        GLES30.glUniform1f(flashIntensityHandle, globalLightningFlash.maxIntensity.coerceIn(0f, 1.5f))
        GLES30.glUniform3f(
            flashColorHandle,
            if (boltCount > 0) (globalLightningFlash.resolvedR / boltCount).coerceIn(0f, 1f) else 1f,
            if (boltCount > 0) (globalLightningFlash.resolvedG / boltCount).coerceIn(0f, 1f) else 1f,
            if (boltCount > 0) (globalLightningFlash.resolvedB / boltCount).coerceIn(0f, 1f) else 1f
        )

        // Already sorted by depth in place by SceneManager.sortCloudsByDepth()
        var lastBoundTexture = -1
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        for (cloud in clouds) {
            val tex = cloudTexture(cloud)
            if (tex == 0) continue
            selectFlashLights(cloud, CLOUD_FLASH_LIGHTS)
            uploadFlashLights(cloudFlashLightCountHandle, cloudFlashLightPosHandle, cloudFlashLightColorHandle)

            if (tex != lastBoundTexture) {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
                lastBoundTexture = tex
            }

            // Gyroscope + swipe shift (moving in the same direction as the user's swipe/drag)
            val posX = cloudDrawX(cloud)
            val posY = cloudDrawY(cloud)

            val modelMatrix = scratchModelMatrix
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, posX, posY, 0f)
            val flipFactor = if (cloud.flipX) -1.0f else 1.0f
            val drawnWidth = flipFactor * cloud.scale * 2.4f * cloud.aspectStretch
            Matrix.scaleM(modelMatrix, 0, drawnWidth, cloud.scale, 1.0f)
            GLES30.glUniform2f(cloudSizeHandle, drawnWidth, cloud.scale)

            val modelViewProjection = scratchMVPMatrix
            Matrix.multiplyMM(modelViewProjection, 0, projectionMatrix, 0, modelMatrix, 0)

            GLES30.glUniformMatrix4fv(mvpMatrixHandle, 1, false, modelViewProjection, 0)
            
            // Restore height factor and opacity (uCloudColor is always 0.7,0.7,0.7 set once outside the loop)
            val heightFactor = ((cloud.z - 0.3f) / 0.7f).coerceIn(0f, 1f)
            GLES30.glUniform1f(heightFactorHandle, heightFactor)
            GLES30.glUniform1f(opacityHandle, cloud.opacity)

            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun drawRain(
        rainDrops: List<RainDrop>,
        colorIndex: Int,
        globalLightningFlash: LightningFlashAggregate
    ) {
        if (rainDrops.isEmpty()) return

        GLES30.glUseProgram(rainProgram)
        val mvpMatrixHandle = rainMvpHandle
        val colorHandle = rainColorHandleCached
        val bgBrightnessHandle = rainBgBrightnessHandle
        val flashIntensityHandle = rainFlashIntensityHandle
        val flashColorHandle = rainFlashColorHandle
        
        GLES30.glUniformMatrix4fv(mvpMatrixHandle, 1, false, projectionMatrix, 0)

        val color = getRainColor(colorIndex)
        GLES30.glUniform4fv(colorHandle, 1, color, 0)
        GLES30.glUniform1f(bgBrightnessHandle, sceneManager.getBgBrightness())

        val flashIntensity: Float
        val flashR: Float
        val flashG: Float
        val flashB: Float
        if (globalLightningFlash.maxIntensity > 0f && globalLightningFlash.activeCount > 0) {
            flashIntensity = globalLightningFlash.maxIntensity.coerceIn(0f, 1.5f)
            flashR = (globalLightningFlash.resolvedR / globalLightningFlash.activeCount).coerceIn(0f, 1f)
            flashG = (globalLightningFlash.resolvedG / globalLightningFlash.activeCount).coerceIn(0f, 1f)
            flashB = (globalLightningFlash.resolvedB / globalLightningFlash.activeCount).coerceIn(0f, 1f)
        } else {
            flashIntensity = 0f
            flashR = 1f
            flashG = 1f
            flashB = 1f
        }
        GLES30.glUniform1f(flashIntensityHandle, flashIntensity)
        GLES30.glUniform3f(flashColorHandle, flashR, flashG, flashB)

        // Rain drops are already sorted by depth (z) in place by SceneManager.sortRainDropsByDepth()
        val sortedDrops = rainDrops

        // Construct interleaved coordinate buffer (X, Y, Depth, U, V, Opacity) for all rain drop quads
        // Each vertex has 6 floats. 6 vertices (2 triangles) per drop.
        val requiredSize = sortedDrops.size * 36
        if (rainVertexData.size < requiredSize) {
            rainVertexData = FloatArray(requiredSize)
        }
        val minHalfW = if (renderHeight > 0) 2f / renderHeight else 0f
        var idx = 0
        for (drop in sortedDrops) {
            val zDepth = drop.z
            // Closer lines look wider, longer and, being out of focus, more see-through
            val closeness = ((zDepth - 0.2f) / 0.8f).coerceIn(0f, 1f)
            val lineHalfW = RAIN_FAR_HALF_WIDTH + (RAIN_NEAR_HALF_WIDTH - RAIN_FAR_HALF_WIDTH) * closeness
            // Never thinner than the screen can draw: it gets fainter instead, or it would flicker
            val halfW = maxOf(lineHalfW, minHalfW)
            val opacity = (RAIN_FAR_OPACITY + (RAIN_NEAR_OPACITY - RAIN_FAR_OPACITY) * closeness) *
                (lineHalfW / halfW) * (drop.parentCloud?.opacity ?: 1.0f)

            val length = drop.length * RAIN_LINE_STRETCH
            val x1 = drop.positionX + sceneManager.rainShiftX(drop)
            val y1 = drop.positionY + if (drop.spawnFromCloud) gyroShiftY(drop.cloudDepth) else 0f
            val x2 = x1 + drop.dirX * length
            val y2 = y1 + drop.dirY * length
            val offsetX = -drop.dirY * halfW
            val offsetY = drop.dirX * halfW

            // Two triangles: top left, top right, bottom left / bottom left, top right, bottom right
            idx = putRainVertex(idx, x1 - offsetX, y1 - offsetY, closeness, 0f, 0f, opacity)
            idx = putRainVertex(idx, x1 + offsetX, y1 + offsetY, closeness, 1f, 0f, opacity)
            idx = putRainVertex(idx, x2 - offsetX, y2 - offsetY, closeness, 0f, 1f, opacity)
            idx = putRainVertex(idx, x2 - offsetX, y2 - offsetY, closeness, 0f, 1f, opacity)
            idx = putRainVertex(idx, x1 + offsetX, y1 + offsetY, closeness, 1f, 0f, opacity)
            idx = putRainVertex(idx, x2 + offsetX, y2 + offsetY, closeness, 1f, 1f, opacity)
        }

        val rainBuffer = getRainBuffer(requiredSize).apply {
            put(rainVertexData, 0, requiredSize)
            position(0)
        }

        // Bind positions attribute (location 0, stride 24 bytes: 6 floats)
        rainBuffer.position(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 24, rainBuffer)
        GLES30.glEnableVertexAttribArray(0)

        // Bind depth attribute (location 1, stride 24 bytes: 6 floats)
        rainBuffer.position(2)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, 24, rainBuffer)
        GLES30.glEnableVertexAttribArray(1)

        // Bind texCoord attribute (location 2, stride 24 bytes: 6 floats)
        rainBuffer.position(3)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 24, rainBuffer)
        GLES30.glEnableVertexAttribArray(2)

        // Bind cloudOpacity attribute (location 3, stride 24 bytes: 6 floats)
        rainBuffer.position(5)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, 24, rainBuffer)
        GLES30.glEnableVertexAttribArray(3)

        // Draw all drops as quads using a single draw call (GL_TRIANGLES)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, sortedDrops.size * 6)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDisableVertexAttribArray(3)
    }

    private fun putRainVertex(start: Int, x: Float, y: Float, depth: Float, u: Float, v: Float, opacity: Float): Int {
        val data = rainVertexData
        data[start] = x
        data[start + 1] = y
        data[start + 2] = depth
        data[start + 3] = u
        data[start + 4] = v
        data[start + 5] = opacity
        return start + 6
    }

    private fun drawWindLines(windLines: List<WindLine>) {
        if (windLines.isEmpty()) return

        GLES30.glUseProgram(windProgram)
        val mvpMatrixHandle = windMvpHandle
        val colorHandle = windColorHandleCached

        GLES30.glUniformMatrix4fv(mvpMatrixHandle, 1, false, projectionMatrix, 0)

        GLES30.glUniform4f(colorHandle, 0.85f, 0.90f, 0.98f, 0.35f)

        // Wind lines are already sorted by depth (z) in place by SceneManager.sortWindLinesByDepth()
        val sortedLines = windLines

        val requiredSize = sortedLines.size * 8
        if (windVertexData.size < requiredSize) {
            windVertexData = FloatArray(requiredSize)
        }
        val vertexData = windVertexData
        var idx = 0
        // Lines are already sorted by depth (z ascending), so the far/medium/near bucket
        // counts needed below for the three depth-ordered draw calls are accumulated in this
        // same pass instead of re-iterating sortedLines a second time just to count them.
        var countFar = 0
        var countMedium = 0
        var countNear = 0
        for (line in sortedLines) {
            val progress = line.lifetime / line.maxLifetime
            val fadeIn = (progress / 0.15f).coerceIn(0f, 1f)
            val fadeOut = ((1f - progress) / 0.15f).coerceIn(0f, 1f)
            val lineAlpha = fadeIn * fadeOut * line.alphaMultiplier

            // Start vertex
            vertexData[idx++] = line.positionX
            vertexData[idx++] = line.positionY
            vertexData[idx++] = line.z
            vertexData[idx++] = lineAlpha

            // End vertex
            vertexData[idx++] = line.positionX + line.dirX * line.length
            vertexData[idx++] = line.positionY + line.dirY * line.length
            vertexData[idx++] = line.z
            vertexData[idx++] = lineAlpha * 0.25f

            when {
                line.z < 0.4f -> countFar++
                line.z < 0.7f -> countMedium++
                else -> countNear++
            }
        }

        val windBuffer = getWindBuffer(requiredSize).apply {
            put(vertexData, 0, requiredSize)
            position(0)
        }

        windBuffer.position(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, windBuffer)
        GLES30.glEnableVertexAttribArray(0)

        windBuffer.position(2)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, 16, windBuffer)
        GLES30.glEnableVertexAttribArray(1)

        windBuffer.position(3)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 16, windBuffer)
        GLES30.glEnableVertexAttribArray(2)

        val lineScale = if (viewportHeight > 0) renderHeight.toFloat() / viewportHeight else 1f
        if (countFar > 0) {
            GLES30.glLineWidth(1.0f)
            GLES30.glDrawArrays(GLES30.GL_LINES, 0, countFar * 2)
        }

        if (countMedium > 0) {
            GLES30.glLineWidth(maxOf(1.0f, 2.0f * lineScale))
            GLES30.glDrawArrays(GLES30.GL_LINES, countFar * 2, countMedium * 2)
        }

        if (countNear > 0) {
            GLES30.glLineWidth(maxOf(1.0f, 3.0f * lineScale))
            GLES30.glDrawArrays(GLES30.GL_LINES, (countFar + countMedium) * 2, countNear * 2)
        }

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
    }

    // Precomputed once instead of allocating a new FloatArray on every call (called
    // multiple times per frame, e.g. once per active lightning, every frame).
    private val rainColors = arrayOf(
        floatArrayOf(0.7f, 0.8f, 1.0f, 0.7f), // Azul Claro
        floatArrayOf(1.0f, 1.0f, 1.0f, 0.7f), // Blanco
        floatArrayOf(1.0f, 0.2f, 0.2f, 0.7f), // Rojo
        floatArrayOf(0.2f, 1.0f, 0.2f, 0.7f), // Verde
        floatArrayOf(1.0f, 0.9f, 0.0f, 0.7f), // Amarillo
        floatArrayOf(0.7f, 0.3f, 1.0f, 0.7f)  // Morado
    )

    private val customRainColor = floatArrayOf(1.0f, 1.0f, 1.0f, 0.7f)

    private fun getRainColor(index: Int): FloatArray {
        if (!CustomColor.isCustom(index)) return rainColors.getOrElse(index) { rainColors[0] }
        CustomColor.toFloats(index, customRainColor)
        return customRainColor
    }

    private fun drawLightning(lightnings: List<Lightning>, flash: LightningFlashAggregate) {
        edgeBoltsBuffer.clear()
        var hasBolts = false
        for (lightning in lightnings) {
            if (!isBoltDrawn(lightning)) continue
            hasBolts = true
            // The others are drawn with their cloud, unless it is already gone
            if (lightning.parentCloud !in sceneManager.getClouds()) edgeBoltsBuffer.add(lightning)
        }
        if (!hasBolts) return

        GLES30.glUseProgram(lightningProgram)
        val mvpMatrixHandle = lightningMvpHandle
        val flashIntensityHandle = lightningFlashIntensityHandle
        val isTexturedHandle = lightningIsTexturedHandle
        val colorHandle = lightningColorHandleCached
        val growthProgressHandle = lightningGrowthProgressHandle

        // 1. Draw a single combined full screen overlay flash.
        // `flash` is the same isActive && !isInternalOnly aggregate drawFrame() already
        // computed over this exact list.
        if (flash.activeCount > 0) {
            GLES30.glUniform1i(isTexturedHandle, 0)
            GLES30.glUniformMatrix4fv(mvpMatrixHandle, 1, false, identityMatrix, 0)
            GLES30.glUniform1f(flashIntensityHandle, flash.maxIntensity * 0.20f)
            GLES30.glUniform1f(growthProgressHandle, 1.0f)

            GLES30.glUniform4f(
                colorHandle,
                (flash.resolvedR / flash.activeCount).coerceIn(0f, 1f),
                (flash.resolvedG / flash.activeCount).coerceIn(0f, 1f),
                (flash.resolvedB / flash.activeCount).coerceIn(0f, 1f),
                1.0f
            )

            fullscreenQuadBuffer.position(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, fullscreenQuadBuffer)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        // 2. Draw the bolts that do not come out of a cloud
        drawBolts(edgeBoltsBuffer)
    }

    private fun drawBolts(bolts: List<Lightning>) {
        if (bolts.isEmpty()) return

        GLES30.glUseProgram(lightningProgram)
        val mvpMatrixHandle = lightningMvpHandle
        val flashIntensityHandle = lightningFlashIntensityHandle
        val textureHandle = lightningTextureHandle
        val colorHandle = lightningColorHandleCached
        val growthProgressHandle = lightningGrowthProgressHandle

        GLES30.glUniform1i(lightningIsTexturedHandle, 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1i(textureHandle, 0)

        // Bind position coordinates (location 0)
        lightningQuadBuffer.position(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, lightningQuadBuffer)
        GLES30.glEnableVertexAttribArray(0)

        // Bind UV texture coordinates (location 1)
        lightningQuadBuffer.position(2)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, lightningQuadBuffer)
        GLES30.glEnableVertexAttribArray(1)

        var lastBoundTexture = -1
        for (lightning in bolts) {
            val tex = lightningTexture(lightning)
            if (tex != 0) {
                GLES30.glUniform1f(flashIntensityHandle, lightning.intensity)
                val color = lightning.customColor ?: getLightningColor(lightning.selectedColorIndex)
                GLES30.glUniform4fv(colorHandle, 1, color, 0)
                GLES30.glUniform1f(growthProgressHandle, lightning.growthProgress)

                val modelMatrix = scratchModelMatrix
                Matrix.setIdentityM(modelMatrix, 0)

                val posX = lightningDrawX(lightning)
                val posY = lightningDrawY(lightning)

                // Apply world translation
                Matrix.translateM(modelMatrix, 0, posX, posY, 0f)

                if (lightning.rotationAngle != 0f) {
                    val halfHeight = lightning.scaleY * 0.5f
                    Matrix.translateM(modelMatrix, 0, 0f, halfHeight, 0f)
                    Matrix.rotateM(modelMatrix, 0, lightning.rotationAngle, 0f, 0f, 1f)
                    Matrix.translateM(modelMatrix, 0, 0f, -halfHeight, 0f)
                }

                // Apply scale
                val drawnWidth = if (lightning.mirrored) -lightning.scaleX else lightning.scaleX
                Matrix.scaleM(modelMatrix, 0, drawnWidth, lightning.scaleY, 1.0f)

                val modelViewProjection = scratchMVPMatrix
                Matrix.multiplyMM(modelViewProjection, 0, projectionMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(mvpMatrixHandle, 1, false, modelViewProjection, 0)

                if (tex != lastBoundTexture) {
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
                    lastBoundTexture = tex
                }

                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }
        }
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(0)
    }

    // Precomputed once instead of allocating a new FloatArray on every call.
    private val lightningColors = arrayOf(
        floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f), // Blanco
        floatArrayOf(0.4f, 0.6f, 1.0f, 1.0f), // Azul
        floatArrayOf(1.0f, 0.9f, 0.2f, 1.0f), // Amarillo
        floatArrayOf(1.0f, 0.2f, 0.2f, 1.0f), // Rojo
        floatArrayOf(0.2f, 1.0f, 0.2f, 1.0f), // Verde
        floatArrayOf(0.8f, 0.3f, 1.0f, 1.0f)  // Morado
    )

    private val customLightningColor = floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f)

    private fun getLightningColor(index: Int): FloatArray {
        if (!CustomColor.isCustom(index)) return lightningColors.getOrElse(index) { lightningColors[0] }
        CustomColor.toFloats(index, customLightningColor)
        return customLightningColor
    }

    private fun readAssetFile(context: Context, path: String): String =
        GLRenderUtils.readAssetFile(context, path)

    private fun loadTexture(context: Context, assetPath: String, maxSize: Int = 0): Int =
        GLRenderUtils.loadTexture(context, assetPath, maxSize)

    private fun createProgram(vertexCode: String, fragmentCode: String): Int =
        GLRenderUtils.createProgram(vertexCode, fragmentCode)

    private fun loadBackgroundTexture(context: Context, index: Int, assetPath: String) {
        val result = GLRenderUtils.loadBackgroundTextureFromAsset(context, assetPath) ?: return
        val (textureId, aspectRatio) = result
        backgroundAspectRatios[index] = aspectRatio
        backgroundTextures[index] = textureId
    }

    private fun loadCustomBackgroundTexture(context: Context, index: Int) {
        val file = java.io.File(context.filesDir, "custom_background.png")
        // The photo is excluded from backups, so restored settings may point to a missing file:
        // fall back to the same landscape the settings preview shows.
        val result = GLRenderUtils.loadBackgroundTextureFromFile(file)
            ?: GLRenderUtils.loadBackgroundTextureFromAsset(context, "background/background.jpg")
            ?: return
        val (textureId, aspectRatio) = result
        backgroundAspectRatios[index] = aspectRatio
        backgroundTextures[index] = textureId
    }

    private fun loadCloudBgTextures() {
        if (cloudBgTexturesLoaded) return
        val cloudBgFiles = arrayOf(
            "background/cloud_bg_01.jpg",
            "background/cloud_bg_02.jpg",
            "background/cloud_bg_03.jpg"
        )
        for (i in cloudBgFiles.indices) {
            cloudBgTextures[i] = loadTexture(context, cloudBgFiles[i], maxSize = 1024)
        }
        currentCloudBgIndex = kotlin.random.Random.nextInt(3)
        nextCloudBgIndex = (currentCloudBgIndex + 1 + kotlin.random.Random.nextInt(2)) % 3
        cloudBgTexturesLoaded = true
    }

    private fun freeCloudBgTextures() {
        if (!cloudBgTexturesLoaded) return
        val toDelete = IntArray(1)
        for (i in cloudBgTextures.indices) {
            if (cloudBgTextures[i] != 0) {
                toDelete[0] = cloudBgTextures[i]
                GLES30.glDeleteTextures(1, toDelete, 0)
                cloudBgTextures[i] = 0
            }
        }
        cloudBgTexturesLoaded = false
    }

    private var hasLoadedLandscapeBackground = false
    private var lastCustomBgVersion: Int = -1

    private fun loadBackgroundByIndex(backgroundIndex: Int) {
        if (backgroundIndex < 0 || backgroundIndex > backgroundTextures.size) return

        if (backgroundIndex == 0) {
            if (hasLoadedLandscapeBackground) {
                deleteTextureArray(backgroundTextures)
                hasLoadedLandscapeBackground = false
            }
            loadCloudBgTextures()
            return
        }

        freeCloudBgTextures()
        val texIndex = backgroundIndex - 1

        // Check if custom background was updated
        if (backgroundIndex == 8) {
            val currentVersion = sceneManager.configProvider.getCustomBgVersion()
            if (backgroundTextures[7] != 0 && currentVersion != lastCustomBgVersion) {
                val toDelete = intArrayOf(backgroundTextures[7])
                GLES30.glDeleteTextures(1, toDelete, 0)
                backgroundTextures[7] = 0
            }
            lastCustomBgVersion = currentVersion
        }

        // Free previously loaded background texture if different to reclaim VRAM
        val toDelete = IntArray(1)
        for (i in backgroundTextures.indices) {
            if (backgroundTextures[i] != 0 && i != texIndex) {
                toDelete[0] = backgroundTextures[i]
                GLES30.glDeleteTextures(1, toDelete, 0)
                backgroundTextures[i] = 0
            }
        }

        if (backgroundTextures[texIndex] != 0) return

        when (backgroundIndex) {
            1 -> loadBackgroundTexture(context, 0, "background/background.jpg")
            2 -> loadBackgroundTexture(context, 1, "background/background_02.webp")
            3 -> loadBackgroundTexture(context, 2, "background/background_03.webp")
            4 -> loadBackgroundTexture(context, 3, "background/background_04.webp")
            5 -> loadBackgroundTexture(context, 4, "background/background_05.webp")
            6 -> loadBackgroundTexture(context, 5, "background/background_06.webp")
            7 -> loadBackgroundTexture(context, 6, "background/background_07.webp")
            8 -> loadCustomBackgroundTexture(context, 7)
        }
        if (backgroundTextures[texIndex] != 0) {
            hasLoadedLandscapeBackground = true
        }
    }

    private fun drawBackground(backgroundIndex: Int, flash: LightningFlashAggregate) {
        if (backgroundIndex < 0 || backgroundIndex > backgroundTextures.size) return
        val isCloudMode = (backgroundIndex == 0)

        if (isCloudMode) {
            if (hasLoadedLandscapeBackground) {
                deleteTextureArray(backgroundTextures)
                hasLoadedLandscapeBackground = false
            }
            if (!cloudBgTexturesLoaded) {
                loadCloudBgTextures()
            }
        } else {
            if (cloudBgTexturesLoaded) {
                freeCloudBgTextures()
            }
            val texIndex = backgroundIndex - 1
            if (backgroundTextures[texIndex] == 0 || (backgroundIndex == 8 && sceneManager.configProvider.getCustomBgVersion() != lastCustomBgVersion)) {
                loadBackgroundByIndex(backgroundIndex)
            }
        }

        val textureId = if (isCloudMode) {
            cloudBgTextures[currentCloudBgIndex]
        } else {
            backgroundTextures[backgroundIndex - 1]
        }
        if (textureId == 0) return

        val nextTextureId = if (isCloudMode && isCloudBgTransitioning) {
            cloudBgTextures[nextCloudBgIndex]
        } else {
            textureId
        }

        val transitionAlpha = if (isCloudMode && isCloudBgTransitioning) {
            val p = cloudBgTransitionProgress.coerceIn(0f, 1f)
            p * p * (3f - 2f * p) // smoothstep
        } else {
            0f
        }

        GLES30.glUseProgram(backgroundProgram)
        val mvpMatrixHandle = bgMvpHandle
        val flashIntensityHandle = bgFlashIntensityHandle
        val flashColorHandle = bgFlashColorHandle
        val textureHandle = bgTextureHandle
        val timeHandle = bgTimeHandle
        val aspectHandle = bgAspectHandle
        val dropletsEnabledHandle = bgDropletsEnabledHandle
        val dropletsSizeHandle = bgDropletsSizeHandle
        val rainColorHandle = bgRainColorHandle
        val rainIntensityHandle = bgRainIntensityHandle

        backgroundQuadBuffer.position(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, backgroundQuadBuffer)
        GLES30.glEnableVertexAttribArray(0)

        backgroundQuadBuffer.position(2)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, backgroundQuadBuffer)
        GLES30.glEnableVertexAttribArray(1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glUniform1i(textureHandle, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, noiseTexture)
        GLES30.glUniform1i(bgNoiseTextureHandle, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, nextTextureId)
        GLES30.glUniform1i(bgTextureNextHandle, 2)
        GLES30.glUniform1f(bgTransitionAlphaHandle, transitionAlpha)
        GLES30.glUniform1f(bgIsCloudModeHandle, if (isCloudMode) 1.0f else 0.0f)

        val modelMatrix = scratchModelMatrix
        Matrix.setIdentityM(modelMatrix, 0)

        val screenAspect = aspectRatio
        val bgAspect = if (isCloudMode) 1.0f else backgroundAspectRatios[backgroundIndex - 1]
        var scaleX = 1.0f
        var scaleY = 1.0f

        if (screenAspect > bgAspect) {
            scaleX = screenAspect
            scaleY = screenAspect / bgAspect
        } else {
            scaleX = bgAspect
            scaleY = 1.0f
        }

        // In pure cloud mode, add subtle background parallax / drift imitating original Storm APK
        if (isCloudMode) {
            val maxShift = (scaleX - screenAspect).coerceAtLeast(0f)
            val gyroX = if (sceneManager.configProvider.isSunnyGyroEnabled()) sensorTiltX * 0.04f else 0f
            val swipeShift = -swipeOffset * screenAspect * 0.06f
            val bgDriftX = (gyroX + swipeShift).coerceIn(-maxShift, maxShift)
            Matrix.translateM(modelMatrix, 0, bgDriftX, 0f, 0f)
        }

        val texCoordScaleX = screenAspect / scaleX
        val texCoordScaleY = 1.0f / scaleY

        Matrix.scaleM(modelMatrix, 0, scaleX, scaleY, 1.0f)

        val modelViewProjection = scratchMVPMatrix
        Matrix.multiplyMM(modelViewProjection, 0, projectionMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(mvpMatrixHandle, 1, false, modelViewProjection, 0)

        // `flash` is precomputed once in drawFrame() over this exact predicate
        // (isActive && !isInternalOnly) instead of being re-aggregated here every frame.
        GLES30.glUniform1f(flashIntensityHandle, flash.maxIntensity)
        if (flash.activeCount > 0) {
            GLES30.glUniform3f(
                flashColorHandle,
                (flash.resolvedR / flash.activeCount).coerceIn(0f, 1f),
                (flash.resolvedG / flash.activeCount).coerceIn(0f, 1f),
                (flash.resolvedB / flash.activeCount).coerceIn(0f, 1f)
            )
        } else {
            GLES30.glUniform3f(flashColorHandle, 1.0f, 1.0f, 1.0f)
        }
        GLES30.glUniform1f(timeHandle, elapsedTime)
        GLES30.glUniform1f(aspectHandle, screenAspect)
        GLES30.glUniform2f(bgTexCoordScaleHandle, texCoordScaleX, texCoordScaleY)
        GLES30.glUniform1f(dropletsEnabledHandle, if (sceneManager.isScreenDropletsEnabled()) 1.0f else 0.0f)
        val sizeFactor = (sceneManager.getScreenDropletsSize() / 100f) * 3.0f
        GLES30.glUniform1f(dropletsSizeHandle, sizeFactor)
        val rainColor = getRainColor(sceneManager.getRainColorIndex())
        GLES30.glUniform3f(rainColorHandle, rainColor[0], rainColor[1], rainColor[2])
        GLES30.glUniform1f(rainIntensityHandle, sceneManager.getRainIntensity() / 100.0f)
        GLES30.glUniform1f(bgBrightnessHandle, sceneManager.getBgBrightness())

        // Pass lightning position for Rim Lighting and Dark God Rays
        uploadLightningPos(bgLightningPosHandle, flash.brightest)

        selectFlashLights(null, BG_FLASH_LIGHTS)
        uploadFlashLights(bgFlashLightCountHandle, bgFlashLightPosHandle, bgFlashLightColorHandle)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    override fun onSurfaceDestroyed() {
        imageLoader?.cancel()
        imageLoader = null
        sceneTarget.release()
        deleteTextureArray(cloudTextures)
        deleteTextureArray(lightningTextures)

        val singleTex = IntArray(1)
        if (noiseTexture != 0) {
            singleTex[0] = noiseTexture
            GLES30.glDeleteTextures(1, singleTex, 0)
            noiseTexture = 0
        }

        deleteTextureArray(backgroundTextures)
        deleteTextureArray(cloudBgTextures)
        cloudBgTexturesLoaded = false
        hasLoadedLandscapeBackground = false
        lastCustomBgVersion = -1

        cloudProgram = deleteProgram(cloudProgram)
        rainProgram = deleteProgram(rainProgram)
        lightningProgram = deleteProgram(lightningProgram)
        backgroundProgram = deleteProgram(backgroundProgram)
        windProgram = deleteProgram(windProgram)

        rainVertexBuffer = null
        rainByteBuffer = null
        rainCapacityBytes = 0
        windVertexBuffer = null
        windByteBuffer = null
        windCapacityBytes = 0
    }

    private fun deleteTextureArray(textures: IntArray) {
        val toDelete = IntArray(1)
        for (i in textures.indices) {
            if (textures[i] != 0) {
                toDelete[0] = textures[i]
                GLES30.glDeleteTextures(1, toDelete, 0)
                textures[i] = 0
            }
        }
    }

    private fun deleteProgram(program: Int): Int {
        if (program != 0) {
            GLES30.glDeleteProgram(program)
        }
        return 0
    }

    private fun getRainBuffer(requiredFloats: Int): FloatBuffer {
        val requiredBytes = requiredFloats * 4
        var currentByteBuf = rainByteBuffer
        var currentFloatBuf = rainVertexBuffer
        if (currentByteBuf == null || rainCapacityBytes < requiredBytes) {
            val newCapacity = requiredBytes * 2
            currentByteBuf = ByteBuffer.allocateDirect(newCapacity).order(ByteOrder.nativeOrder())
            currentFloatBuf = currentByteBuf.asFloatBuffer()
            rainByteBuffer = currentByteBuf
            rainVertexBuffer = currentFloatBuf
            rainCapacityBytes = newCapacity
        }
        currentFloatBuf!!.clear()
        return currentFloatBuf
    }

    private fun getWindBuffer(requiredFloats: Int): FloatBuffer {
        val requiredBytes = requiredFloats * 4
        var currentByteBuf = windByteBuffer
        var currentFloatBuf = windVertexBuffer
        if (currentByteBuf == null || windCapacityBytes < requiredBytes) {
            val newCapacity = requiredBytes * 2
            currentByteBuf = ByteBuffer.allocateDirect(newCapacity).order(ByteOrder.nativeOrder())
            currentFloatBuf = currentByteBuf.asFloatBuffer()
            windByteBuffer = currentByteBuf
            windVertexBuffer = currentFloatBuf
            windCapacityBytes = newCapacity
        }
        currentFloatBuf!!.clear()
        return currentFloatBuf
    }


}
