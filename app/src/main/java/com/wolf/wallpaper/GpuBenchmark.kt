package com.wolf.wallpaper

import android.app.Activity
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.wolf.wallpaper.core.ConfigProvider
import com.wolf.wallpaper.core.DevicePerformance
import com.wolf.wallpaper.storm.SceneManager
import com.wolf.wallpaper.storm.StormRenderer

/**
 * Measures the GPU on the first launch: draws the heaviest storm at the real screen resolution,
 * out of sight, and hands the usual frame time to [DevicePerformance.recordBenchmark].
 *
 * It takes a few seconds on its own thread. With the phone hot or in battery saver it is left for
 * a later launch: it would measure slower than it really is.
 */
object GpuBenchmark {
    private const val TAG = "GpuBenchmark"
    private const val STEP_SEC = 1f / 60f
    private const val MAX_LOAD_MS = 4000L
    // Simulated time before measuring, so the rain already covers the screen
    private const val PRE_SIM_STEPS = 180
    private const val WARMUP_FRAMES = 15
    private const val MEASURED_FRAMES = 150
    private const val MAX_MEASURE_MS = 2500L

    /** Starts it if this phone has no result yet and now is a fair moment to measure. */
    fun runIfNeeded(activity: Activity): Boolean {
        DevicePerformance.init(activity)
        if (!DevicePerformance.needsBenchmark() || DevicePerformance.benchmarkRunning) return false
        val context = activity.applicationContext
        if (!canMeasure(context)) return false
        val (width, height) = screenSize(activity)
        DevicePerformance.setBenchmarkRunning(true)
        Thread({
            try {
                val frameMs = run(context, width, height)
                if (frameMs != null && canMeasure(context)) {
                    DevicePerformance.recordBenchmark(frameMs)
                    Log.i(TAG, "$frameMs ms per frame at ${width}x$height, tier ${DevicePerformance.effectiveTier}")
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Benchmark failed, keeping the tier guessed from the system", e)
            } finally {
                DevicePerformance.setBenchmarkRunning(false)
            }
        }, "GpuBenchmark").start()
        return true
    }

    private fun canMeasure(context: Context): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return true
        if (power.isPowerSaveMode) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            power.currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE
    }

    private fun screenSize(activity: Activity): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = activity.windowManager.maximumWindowMetrics.bounds
            return maxOf(bounds.width(), 1) to maxOf(bounds.height(), 1)
        }
        val size = android.graphics.Point()
        @Suppress("DEPRECATION")
        activity.windowManager.defaultDisplay.getRealSize(size)
        return maxOf(size.x, 1) to maxOf(size.y, 1)
    }

    private fun run(context: Context, width: Int, height: Int): Float? {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }
        val attribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0) { "No pbuffer config" }
        val eglContext = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
        val surface = EGL14.eglCreatePbufferSurface(
            display, configs[0], intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE), 0
        )
        try {
            check(surface != EGL14.EGL_NO_SURFACE) { "eglCreatePbufferSurface failed" }
            check(EGL14.eglMakeCurrent(display, surface, surface, eglContext)) { "eglMakeCurrent failed" }
            return measure(context, width, height)
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, eglContext)
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(display) // Only drops this use of it: Android counts them
        }
    }

    private fun measure(context: Context, width: Int, height: Int): Float? {
        val renderer = StormRenderer(context, SceneManager(context, HeaviestStorm)).apply { fullResolution = true }
        renderer.onSurfaceCreated()
        try {
            renderer.onSurfaceChanged(width, height)
            val loadDeadline = SystemClock.elapsedRealtime() + MAX_LOAD_MS
            while (!renderer.imagesLoaded) {
                if (SystemClock.elapsedRealtime() > loadDeadline) return null
                renderer.onUpdate(STEP_SEC)
                renderer.onDrawFrame()
                GLES30.glFinish()
            }
            repeat(PRE_SIM_STEPS) { renderer.onUpdate(STEP_SEC) }
            val samples = ArrayList<Float>(MEASURED_FRAMES)
            var deadline = Long.MAX_VALUE
            for (frame in 0 until WARMUP_FRAMES + MEASURED_FRAMES) {
                if (frame == WARMUP_FRAMES) deadline = SystemClock.elapsedRealtime() + MAX_MEASURE_MS
                val start = System.nanoTime()
                renderer.onUpdate(STEP_SEC)
                renderer.onDrawFrame()
                GLES30.glFinish()
                if (frame >= WARMUP_FRAMES) samples.add((System.nanoTime() - start) / 1_000_000f)
                if (SystemClock.elapsedRealtime() > deadline) break
            }
            samples.sort()
            // Not the median: a bolt or the rest of the phone can slow down a good part of the frames
            return samples.getOrNull(samples.size / 4)
        } finally {
            renderer.onSurfaceDestroyed()
        }
    }

    /** Everything at its maximum, whatever the user chose: every phone draws the same. */
    private object HeaviestStorm : ConfigProvider {
        override fun getCloudDensity(): Int = 10
        override fun getRainIntensity(): Int = 100
        override fun getLightningFrequency(): Int = 87
        override fun getWindDirection(): Int = 0
        override fun getRainColorIndex(): Int = 0
        override fun getWindIntensity(): Int = 75
        override fun getRainSpeed(): Int = 50
        override fun getLightningColorIndex(): Int = 0
        override fun getLightningDuration(): Int = 50
        override fun getBackgroundIndex(): Int = 1
        override fun getCloudFlashFrequency(): Int = 87
        override fun getCloudFlashColorIndex(): Int = 0
        override fun getCloudDynamicsSpeed(): Int = 100
        override fun isLightningFlashEnabled(): Boolean = true
        override fun isCloudFlashEnabled(): Boolean = true
        override fun isInteractiveLightningEnabled(): Boolean = false
        override fun isScreenDropletsEnabled(): Boolean = true
        override fun getScreenDropletsSize(): Int = 50
        override fun getRainSpawnMode(): Int = 2
        override fun isWindLinesEnabled(): Boolean = true
        override fun getWindLinesIntensity(): Int = 75
        override fun isStormVariableEnabled(): Boolean = false
        override fun getLightningSpawnMode(): Int = 0
        override fun getBgBrightness(): Int = 100
        override fun isSunnyGyroEnabled(): Boolean = false
    }
}
