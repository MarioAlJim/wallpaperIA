package com.wolf.wallpaper

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.wolf.wallpaper.core.ConfigManager
import com.wolf.wallpaper.core.DevicePerformance
import com.wolf.wallpaper.core.FramePacing
import com.wolf.wallpaper.core.GLRenderThread
import com.wolf.wallpaper.storm.SceneManager
import com.wolf.wallpaper.storm.StormRenderer

/**
 * Runs the real [StormRenderer] inside a [SurfaceView] on the settings screen, using the same
 * [GLRenderThread] as [DynamicWallpaperService]. Supports tap-to-lightning, horizontal swipe
 * parallax, accelerometer 3D tilt, and automatic pausing when scrolled off-screen or paused.
 */
class LivePreviewController(
    private val surfaceView: SurfaceView,
    private val config: ConfigManager,
    lifecycleOwner: LifecycleOwner
) : SurfaceHolder.Callback, DefaultLifecycleObserver, SensorEventListener {

    private val appContext: Context = surfaceView.context.applicationContext
    private val sceneManager = SceneManager(appContext, config)
    private val renderer = StormRenderer(appContext, sceneManager)

    private var renderThread: GLRenderThread? = null
    private var resumed = false
    private var onScreen = true
    private var previewWidth = 0

    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var sensorRegistered = false
    private var smoothedTiltX = 0f
    private var smoothedTiltY = 0f

    private var isDragging = false
    private var startX = 0f
    private var virtualXOffset = 0.5f
    private var startOffset = 0.5f

    private val visibleRect = Rect()
    private val scrollListener = ViewTreeObserver.OnScrollChangedListener { updateOnScreen() }
    private val layoutListener = ViewTreeObserver.OnGlobalLayoutListener { updateOnScreen() }

    // The preview waits while the phone is being measured, or both would slow each other down
    private val tierListener: () -> Unit = { surfaceView.post { applyVisibility() } }

    init {
        surfaceView.holder.addCallback(this)
        surfaceView.viewTreeObserver.addOnScrollChangedListener(scrollListener)
        surfaceView.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
        lifecycleOwner.lifecycle.addObserver(this)
        DevicePerformance.addListener(tierListener)
        attachTouch()
    }

    fun onSettingsChanged() = updateSensorRegistration()

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTouch() {
        surfaceView.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    isDragging = true
                    startX = event.x
                    startOffset = virtualXOffset
                    renderThread?.queueTouch(event.x, event.y)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isDragging) {
                        val width = previewWidth.takeIf { it > 0 } ?: view.width
                        if (width > 0) {
                            val deltaOffset = -(event.x - startX) / width.toFloat()
                            virtualXOffset = (startOffset + deltaOffset).coerceIn(0f, 1f)
                            renderThread?.queueOffsets(virtualXOffset, 0.5f)
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    isDragging = false
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    view.performClick()
                }
                MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            true
        }
    }

    // ---- SurfaceHolder.Callback ------------------------------------------------------------

    override fun surfaceCreated(holder: SurfaceHolder) {
        stopThread()
        val frame = holder.surfaceFrame
        if (frame.width() > 0) previewWidth = frame.width()
        renderThread = GLRenderThread(holder, renderer).apply {
            setVisible(shouldRender())
            setDisplayRefreshRate(FramePacing.currentRefreshRateHz(appContext))
            renderer.powerSaveMode =
                appContext.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
            if (frame.width() > 0 && frame.height() > 0) {
                onSurfaceChanged(frame.width(), frame.height())
            }
            start()
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        previewWidth = width
        renderThread?.onSurfaceChanged(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) = stopThread()

    // ---- Lifecycle ------------------------------------------------------------------------

    override fun onResume(owner: LifecycleOwner) {
        resumed = true
        updateOnScreen()
        applyVisibility()
    }

    override fun onPause(owner: LifecycleOwner) {
        resumed = false
        applyVisibility()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        owner.lifecycle.removeObserver(this)
        DevicePerformance.removeListener(tierListener)
        surfaceView.holder.removeCallback(this)
        if (surfaceView.viewTreeObserver.isAlive) {
            surfaceView.viewTreeObserver.removeOnScrollChangedListener(scrollListener)
            surfaceView.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
        }
        unregisterSensor()
        stopThread()
    }

    // ---- Sensors --------------------------------------------------------------------------

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            if (!config.isSunnyGyroEnabled()) {
                smoothedTiltX = 0f
                smoothedTiltY = 0f
                renderThread?.queueSensorValues(0f, 0f)
                return
            }
            val targetTiltX = (event.values[0] / 9.8f).coerceIn(-1f, 1f)
            val targetTiltY = ((event.values[1] - 4.9f) / 4.9f).coerceIn(-1f, 1f)
            val alpha = 0.1f
            smoothedTiltX += alpha * (targetTiltX - smoothedTiltX)
            smoothedTiltY += alpha * (targetTiltY - smoothedTiltY)
            renderThread?.queueSensorValues(smoothedTiltX, smoothedTiltY)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun updateSensorRegistration() {
        val wanted = shouldRender() && config.isSunnyGyroEnabled()
        if (wanted && !sensorRegistered) {
            val sm = sensorManager ?: return
            val acc = accelerometer ?: return
            sensorRegistered = sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME)
        } else if (!wanted) {
            unregisterSensor()
        }
    }

    private fun unregisterSensor() {
        if (sensorRegistered) {
            sensorManager?.unregisterListener(this)
            sensorRegistered = false
        }
        smoothedTiltX = 0f
        smoothedTiltY = 0f
        renderThread?.queueSensorValues(0f, 0f)
    }

    // ---- Visibility -----------------------------------------------------------------------

    private fun shouldRender() = resumed && onScreen && !DevicePerformance.benchmarkRunning

    private fun updateOnScreen() {
        if (!surfaceView.isLaidOut) return
        val visible = surfaceView.isShown && surfaceView.getLocalVisibleRect(visibleRect)
        if (visible != onScreen) {
            onScreen = visible
            applyVisibility()
        }
    }

    private fun applyVisibility() {
        renderThread?.setVisible(shouldRender())
        updateSensorRegistration()
    }

    private fun stopThread() {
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

    companion object {
        /** Height/width of the whole display, used to give the preview frame the phone's shape. */
        fun screenAspect(context: Context): Float {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                val bounds = context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds
                if (bounds != null && bounds.width() > 0) {
                    return bounds.height().toFloat() / bounds.width()
                }
            }
            val dm = context.resources.displayMetrics
            return if (dm.widthPixels > 0) dm.heightPixels.toFloat() / dm.widthPixels else 2f
        }
    }
}
