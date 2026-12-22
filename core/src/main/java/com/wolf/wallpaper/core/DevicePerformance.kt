package com.wolf.wallpaper.core

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import java.util.concurrent.CopyOnWriteArrayList

/**
 * How powerful the phone is ("gama"), measured once on the first launch. Each tier sets the
 * resolution the storm is drawn at, a frame rate cap, and the most rain and clouds offered.
 *
 * It comes from the GPU benchmark ([recordBenchmark]) or, until one has run on this phone and
 * Android build, from a quick guess based on what the system reports ([computeHintTier]).
 *
 * It lives in its own prefs file, apart from the user's settings: the caps never overwrite what
 * the user chose, they only limit what is shown and drawn. The wallpaper runs in the app's
 * process, so in-memory listeners are enough.
 */
object DevicePerformance {
    const val TIER_HIGH = 0
    const val TIER_MEDIUM = 1
    const val TIER_LOW = 2

    /**
     * @param renderScale share of the screen resolution drawn, per axis
     * @param maxRainIntensity highest rain level, 0-100
     */
    class TierSpec(val renderScale: Float, val maxFps: Int, val maxRainIntensity: Int, val maxClouds: Int)

    private val SPECS = arrayOf(
        TierSpec(renderScale = 1.0f, maxFps = 60, maxRainIntensity = 100, maxClouds = 10),
        TierSpec(renderScale = 0.75f, maxFps = 60, maxRainIntensity = 75, maxClouds = 6),
        TierSpec(renderScale = 0.6f, maxFps = 30, maxRainIntensity = 50, maxClouds = 4)
    )

    fun specFor(tier: Int): TierSpec = SPECS[tier.coerceIn(TIER_HIGH, TIER_LOW)]

    // Usual time (ms) to draw one full-resolution frame of the heaviest scene. A Galaxy S23 Ultra
    // takes 9-13 at 1080x2316 and holds 60 FPS. The medium tier draws 56% of the pixels and fewer
    // clouds, so a phone that needs up to 30 can still hold 60 with it.
    const val HIGH_MAX_FRAME_MS = 18f
    const val MEDIUM_MAX_FRAME_MS = 30f

    fun tierForFrameMs(frameMs: Float): Int = when {
        !frameMs.isFinite() || frameMs <= 0f -> TIER_MEDIUM
        frameMs <= HIGH_MAX_FRAME_MS -> TIER_HIGH
        frameMs <= MEDIUM_MAX_FRAME_MS -> TIER_MEDIUM
        else -> TIER_LOW
    }

    /**
     * Guess used before any benchmark. Only a recent performance class declared by the maker
     * counts as high: plenty of phones with a lot of memory have a mid-range GPU.
     */
    fun computeHintTier(mediaPerformanceClass: Int, totalRamBytes: Long): Int {
        val ramGb = totalRamBytes / (1024.0 * 1024.0 * 1024.0)
        return when {
            mediaPerformanceClass >= Build.VERSION_CODES.TIRAMISU -> TIER_HIGH
            ramGb in 0.1..4.5 -> TIER_LOW
            else -> TIER_MEDIUM
        }
    }

    private const val PREFS_NAME = "device_performance"
    private const val KEY_DETECTED_TIER = "detected_tier"
    private const val KEY_BENCHMARK_FRAME_MS = "benchmark_frame_ms"
    private const val KEY_BENCHMARK_FINGERPRINT = "benchmark_fingerprint"

    private var prefs: SharedPreferences? = null
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    // High until init(), so nothing is limited by accident
    @Volatile private var hintTier = TIER_HIGH
    @Volatile private var detectedTier = -1

    @Volatile var benchmarkRunning = false
        private set

    val effectiveTier: Int
        get() {
            val detected = detectedTier
            return if (detected >= 0) detected else hintTier
        }

    val spec: TierSpec get() = specFor(effectiveTier)

    /** Loads the stored state. Safe to call many times. */
    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val app = context.applicationContext ?: context
        val p = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val performanceClass =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
        hintTier = computeHintTier(performanceClass, totalRamBytes(app))
        // A result from another phone (restored backup) or Android version says nothing about this one
        if (p.getString(KEY_BENCHMARK_FINGERPRINT, null) == Build.FINGERPRINT) {
            detectedTier = p.getInt(KEY_DETECTED_TIER, -1)
        }
        prefs = p
    }

    fun needsBenchmark(): Boolean = detectedTier < 0

    fun setBenchmarkRunning(running: Boolean) {
        if (benchmarkRunning == running) return
        benchmarkRunning = running
        notifyListeners()
    }

    fun recordBenchmark(frameMs: Float) {
        val tier = tierForFrameMs(frameMs)
        detectedTier = tier
        prefs?.edit()
            ?.putInt(KEY_DETECTED_TIER, tier)
            ?.putFloat(KEY_BENCHMARK_FRAME_MS, frameMs)
            ?.putString(KEY_BENCHMARK_FINGERPRINT, Build.FINGERPRINT)
            ?.apply()
        notifyListeners()
    }

    /** Called, on the thread that made the change, when the tier or the benchmark state changes. */
    fun addListener(listener: () -> Unit) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        for (listener in listeners) listener()
    }

    private fun totalRamBytes(context: Context): Long = try {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
        info.totalMem
    } catch (e: RuntimeException) {
        0L
    }
}
