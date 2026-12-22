package com.wolf.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.Surface
import androidx.core.content.ContextCompat
import com.wolf.wallpaper.core.ConfigManager
import com.wolf.wallpaper.core.DevicePerformance
import com.wolf.wallpaper.core.FramePacing
import com.wolf.wallpaper.core.GLRenderThread
import com.wolf.wallpaper.core.GLRenderer
import com.wolf.wallpaper.storm.SceneManager
import com.wolf.wallpaper.storm.StormRenderer

class DynamicWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine {
        return DynamicEngine()
    }

    inner class DynamicEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener, SensorEventListener {
        private var renderThread: GLRenderThread? = null
        private lateinit var configManager: ConfigManager
        private var currentRenderer: GLRenderer? = null
        private var currentHolder: SurfaceHolder? = null
        private var currentWidth = 0
        private var currentHeight = 0

        // Sensor variables for 3D tilt
        private var sensorManager: SensorManager? = null
        private var accelerometer: Sensor? = null
        private var smoothedTiltX = 0f
        private var smoothedTiltY = 0f

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            configManager = ConfigManager(applicationContext)
            val sceneManager = SceneManager(applicationContext, configManager)
            val stormRenderer = StormRenderer(applicationContext, sceneManager)
            currentRenderer = stormRenderer
            this.stormRenderer = stormRenderer

            setTouchEventsEnabled(true)

            applicationContext.getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(this)

            sensorManager = applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

            displayManager = applicationContext.getSystemService(DisplayManager::class.java)
            displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))

            powerManager = applicationContext.getSystemService(PowerManager::class.java)
            stormRenderer.powerSaveMode = powerManager?.isPowerSaveMode == true
            // System broadcasts still reach a NOT_EXPORTED receiver.
            ContextCompat.registerReceiver(
                applicationContext,
                powerSaveReceiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            DevicePerformance.addListener(tierListener)
        }

        // The phone was measured: its frame rate cap may be a different one
        private val mainHandler = Handler(Looper.getMainLooper())
        private val tierListener: () -> Unit = { mainHandler.post { applyFramePacing() } }

        private var stormRenderer: StormRenderer? = null

        // System battery saver: the renderer drops to ConfigManager.POWER_SAVE_FPS while it is on.
        private var powerManager: PowerManager? = null
        private val powerSaveReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                stormRenderer?.powerSaveMode = powerManager?.isPowerSaveMode == true
                applyFramePacing()
            }
        }

        // Adaptive-refresh displays (60/90/120 Hz, LTPO) change rate at runtime: keep the render
        // thread's vsync period current so FramePacing can let vsync pace the frames.
        private var displayManager: DisplayManager? = null
        private val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) applyFramePacing()
            }
        }

        /**
         * Tells the system the rate this wallpaper draws at (Surface.setFrameRate, API 30+) so an
         * adaptive display picks a matching rate, and tells the render thread the display's real
         * refresh rate (see FramePacing).
         */
        private fun applyFramePacing() {
            val renderer = currentRenderer
            if (renderer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val surface = currentHolder?.surface
                    if (surface != null && surface.isValid) {
                        val fps = 1_000_000_000f / renderer.targetFrameIntervalNanos()
                        surface.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                    }
                } catch (e: Exception) {
                    // Some surfaces reject frame-rate hints; pacing still works without it.
                }
            }
            renderThread?.setDisplayRefreshRate(FramePacing.currentRefreshRateHz(applicationContext))
        }

        private var isDragging = false
        private var startX = 0f
        private var virtualXOffset = 0.5f
        private var startOffset = 0.5f

        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            if (event != null) {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        isDragging = true
                        startX = event.x
                        startOffset = virtualXOffset
                        renderThread?.queueTouch(event.x, event.y)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (isDragging) {
                            val diffX = event.x - startX
                            val screenWidth = currentWidth.toFloat()
                            if (screenWidth > 0f) {
                                val deltaOffset = -diffX / screenWidth
                                virtualXOffset = (startOffset + deltaOffset).coerceIn(0f, 1f)
                                renderThread?.queueOffsets(virtualXOffset, 0.5f)
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isDragging = false
                    }
                }
            }
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xStep: Float,
            yStep: Float,
            xPixels: Int,
            yPixels: Int
        ) {
            super.onOffsetsChanged(xOffset, yOffset, xStep, yStep, xPixels, yPixels)
            val clampedX = xOffset.coerceIn(0f, 1f)
            virtualXOffset = clampedX
            renderThread?.queueOffsets(clampedX, yOffset)
        }

        override fun onDestroy() {
            super.onDestroy()
            DevicePerformance.removeListener(tierListener)
            applicationContext.getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(this)
            sensorManager?.unregisterListener(this)
            displayManager?.unregisterDisplayListener(displayListener)
            try {
                applicationContext.unregisterReceiver(powerSaveReceiver)
            } catch (e: IllegalArgumentException) {
                // Not registered (onCreate failed early).
            }
            stopRenderThread()
            if (::configManager.isInitialized) {
                configManager.release()
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            renderThread?.setVisible(visible)
            if (visible) applyFramePacing()
            updateSensorListener()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            currentHolder = holder
            startRenderThread(holder)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            currentWidth = width
            currentHeight = height
            renderThread?.onSurfaceChanged(width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            currentHolder = null
            stopRenderThread()
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            if (key == ConfigManager.KEY_SUNNY_GYRO_ENABLED) {
                updateSensorListener()
            } else if (key == ConfigManager.KEY_TARGET_FPS) {
                applyFramePacing()
            }
        }

        private fun updateSensorListener() {
            if (isVisible && configManager.isSunnyGyroEnabled()) {
                val acc = accelerometer
                if (acc != null) {
                    sensorManager?.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME)
                }
            } else {
                sensorManager?.unregisterListener(this)
                smoothedTiltX = 0f
                smoothedTiltY = 0f
                renderThread?.queueSensorValues(0f, 0f)
            }
        }

        private fun startRenderThread(holder: SurfaceHolder) {
            stopRenderThread()
            val renderer = currentRenderer ?: return
            renderThread = GLRenderThread(holder, renderer).apply {
                setVisible(isVisible)
                if (currentWidth > 0 && currentHeight > 0) {
                    onSurfaceChanged(currentWidth, currentHeight)
                }
                start()
            }
            applyFramePacing()
        }

        private fun stopRenderThread() {
            renderThread?.apply {
                shutdown()
                try {
                    join(1000)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            renderThread = null
        }

        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null) return
            if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                if (!configManager.isSunnyGyroEnabled()) {
                    smoothedTiltX = 0f
                    smoothedTiltY = 0f
                    renderThread?.queueSensorValues(0f, 0f)
                    return
                }

                val ax = event.values[0]
                val ay = event.values[1]

                val targetTiltX = (ax / 9.8f).coerceIn(-1f, 1f)
                val targetTiltY = ((ay - 4.9f) / 4.9f).coerceIn(-1f, 1f)

                val alpha = 0.1f
                smoothedTiltX = smoothedTiltX + alpha * (targetTiltX - smoothedTiltX)
                smoothedTiltY = smoothedTiltY + alpha * (targetTiltY - smoothedTiltY)

                renderThread?.queueSensorValues(smoothedTiltX, smoothedTiltY)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }
}
