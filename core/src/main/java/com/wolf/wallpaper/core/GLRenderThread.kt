package com.wolf.wallpaper.core

import android.util.Log
import android.view.SurfaceHolder

class GLRenderThread(
    private val surfaceHolder: SurfaceHolder,
    private val renderer: GLRenderer
) : Thread("GLRenderThread") {

    private val eglHelper = EglHelper()
    private val lock = Object()
    private var frameErrorCount = 0L

    @Volatile private var running = true
    @Volatile private var visible = false
    @Volatile private var visibilityChanged = false
    @Volatile private var width = 0
    @Volatile private var height = 0
    @Volatile private var surfaceChanged = false
    @Volatile private var surfaceSizeChanged = false
    private var hasPendingTouch = false
    private var pendingTouchX = 0f
    private var pendingTouchY = 0f
    @Volatile private var xOffset = 0.5f
    @Volatile private var yOffset = 0.5f
    @Volatile private var tiltX = 0f
    @Volatile private var tiltY = 0f

    /** Display vsync period (ns), 0 = unknown - see [setDisplayRefreshRate] and [FramePacing]. */
    @Volatile private var vsyncPeriodNanos = 0L
    @Volatile private var displayRefreshRateHz = 0f

    /** The display's current refresh rate (Hz, 0 = unknown). With it the loop lets vsync pace
     * frames when the target matches the display, instead of sleeping (see [FramePacing]).
     * Safe to call from any thread. */
    fun setDisplayRefreshRate(refreshRateHz: Float) {
        val period = FramePacing.vsyncPeriodNanos(refreshRateHz)
        displayRefreshRateHz = if (period > 0L) refreshRateHz else 0f
        vsyncPeriodNanos = period
    }

    fun setVisible(visible: Boolean) {
        synchronized(lock) {
            if (this.visible != visible) {
                this.visible = visible
                this.visibilityChanged = true
            }
            lock.notifyAll()
        }
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        synchronized(lock) {
            if (this.width > 0 && this.height > 0 && (this.width != width || this.height != height)) {
                this.surfaceSizeChanged = true
            }
            this.width = width
            this.height = height
            this.surfaceChanged = true
            lock.notifyAll()
        }
    }

    fun queueTouch(x: Float, y: Float) {
        synchronized(lock) {
            pendingTouchX = x
            pendingTouchY = y
            hasPendingTouch = true
            lock.notifyAll()
        }
    }

    fun queueOffsets(xOffset: Float, yOffset: Float) {
        synchronized(lock) {
            this.xOffset = xOffset
            this.yOffset = yOffset
            lock.notifyAll()
        }
    }

    fun queueSensorValues(tiltX: Float, tiltY: Float) {
        synchronized(lock) {
            this.tiltX = tiltX
            this.tiltY = tiltY
            lock.notifyAll()
        }
    }

    fun shutdown() {
        synchronized(lock) {
            running = false
            lock.notifyAll()
        }
    }

    override fun run() {
        var rendererInitialized = false
        try {
            eglHelper.initEgl()

            synchronized(lock) {
                val surf = surfaceHolder.surface
                if (surf != null && surf.isValid) {
                    try {
                        eglHelper.createSurface(surfaceHolder)
                    } catch (e: RuntimeException) {
                        Log.w(TAG, "Deferred surface creation on start", e)
                        eglHelper.destroySurface()
                    }
                }
            }

            if (eglHelper.hasSurface) rendererInitialized = initRenderer()

            var lastTime = System.nanoTime()
            // Last values actually delivered to the renderer: lets the loop skip
            // onOffsetsChanged()/onSensorValuesChanged() on frames where nothing moved.
            var lastDeliveredXOffset = Float.NaN
            var lastDeliveredYOffset = Float.NaN
            var lastDeliveredTiltX = Float.NaN
            var lastDeliveredTiltY = Float.NaN
            var lastDeliveredRefreshRate = -1f
            // Absolute schedule for sleep-paced frames (FramePacing.nextDeadline), 0 = none yet.
            var nextFrameDeadline = 0L

            while (running) {
                synchronized(lock) {
                    while (running) {
                        val surf = surfaceHolder.surface
                        if (visible && surf != null && surf.isValid) break
                        eglHelper.destroySurface()

                        try {
                            lock.wait()
                        } catch (e: InterruptedException) {
                            // ignore
                        }

                        val resumedSurf = surfaceHolder.surface
                        if (running && visible && resumedSurf != null && resumedSurf.isValid) {
                            try {
                                eglHelper.createSurface(surfaceHolder)
                                surfaceChanged = true
                            } catch (e: RuntimeException) {
                                Log.w(TAG, "Error creating surface on resume", e)
                                eglHelper.destroySurface()
                            }
                        }
                    }
                }

                if (!running) break
                if (!rendererInitialized && eglHelper.hasSurface) rendererInitialized = initRenderer()
                if (!rendererInitialized) {
                    // Surface became valid but creation failed: wait for the next signal
                    // instead of drawing without a context.
                    synchronized(lock) {
                        try { lock.wait(100) } catch (e: InterruptedException) { /* ignore */ }
                    }
                    continue
                }

                // Snapshot every per-frame input in a single critical section.
                var localWidth = 0
                var localHeight = 0
                var needsViewportUpdate = false
                var needsSurfaceRecreate = false
                var deliverVisibility = false
                var currentVisible = false
                var localHasTouch = false
                var localTouchX = 0f
                var localTouchY = 0f
                var localXOffset: Float
                var localYOffset: Float
                var localTiltX: Float
                var localTiltY: Float
                synchronized(lock) {
                    if (visibilityChanged) {
                        deliverVisibility = true
                        currentVisible = visible
                        visibilityChanged = false
                    }
                    if (surfaceChanged) {
                        localWidth = width
                        localHeight = height
                        needsViewportUpdate = true
                        surfaceChanged = false
                    }
                    if (surfaceSizeChanged) {
                        needsSurfaceRecreate = true
                        surfaceSizeChanged = false
                    }
                    if (hasPendingTouch) {
                        localHasTouch = true
                        localTouchX = pendingTouchX
                        localTouchY = pendingTouchY
                        hasPendingTouch = false
                    }
                    localXOffset = xOffset
                    localYOffset = yOffset
                    localTiltX = tiltX
                    localTiltY = tiltY
                }

                if (needsSurfaceRecreate) {
                    val surf = surfaceHolder.surface
                    if (surf != null && surf.isValid) {
                        try {
                            eglHelper.createSurface(surfaceHolder)
                        } catch (e: Throwable) {
                            Log.e(TAG, "Failed to recreate the EGL surface after a resize", e)
                        }
                    }
                }

                if (deliverVisibility) {
                    renderer.onVisibilityChanged(currentVisible)
                    // The pause itself is not a frame: restart the timeline.
                    lastTime = System.nanoTime()
                    nextFrameDeadline = 0L
                }

                if (needsViewportUpdate && localWidth > 0 && localHeight > 0) {
                    renderer.onSurfaceChanged(localWidth, localHeight)
                }

                if (localHasTouch) {
                    renderer.onTouchEvent(localTouchX, localTouchY)
                }

                if (localXOffset != lastDeliveredXOffset || localYOffset != lastDeliveredYOffset) {
                    renderer.onOffsetsChanged(localXOffset, localYOffset)
                    lastDeliveredXOffset = localXOffset
                    lastDeliveredYOffset = localYOffset
                }
                if (localTiltX != lastDeliveredTiltX || localTiltY != lastDeliveredTiltY) {
                    renderer.onSensorValuesChanged(localTiltX, localTiltY)
                    lastDeliveredTiltX = localTiltX
                    lastDeliveredTiltY = localTiltY
                }
                val localRefreshRate = displayRefreshRateHz
                if (localRefreshRate != lastDeliveredRefreshRate) {
                    renderer.onDisplayRefreshRateChanged(localRefreshRate)
                    lastDeliveredRefreshRate = localRefreshRate
                }

                val currentTime = System.nanoTime()
                val deltaTime = (currentTime - lastTime) / 1_000_000_000f
                lastTime = currentTime
                val clampedDelta = deltaTime.coerceIn(0f, 0.1f)

                // A single bad frame (transient GL/EGL hiccup, OOM from a native buffer) must not
                // kill the thread and freeze the wallpaper for the rest of the process's life.
                try {
                    renderer.onUpdate(clampedDelta)
                    renderer.onDrawFrame()
                    eglHelper.swapBuffers()
                } catch (e: Throwable) {
                    // Log the first failure and then one in every 600 (~10 s at 60 FPS).
                    if (frameErrorCount++ % 600L == 0L) {
                        Log.e(TAG, "Frame failed (x$frameErrorCount)", e)
                    }
                }

                // Frame pacing (see FramePacing for why it isn't "sleep(target - elapsed)").
                val intervalNanos = renderer.targetFrameIntervalNanos()
                val vsync = vsyncPeriodNanos
                val sleepNanos = if (FramePacing.isVsyncPaced(intervalNanos, vsync)) {
                    // eglSwapBuffers already waited for vsync. Only guard against a driver whose
                    // swap doesn't block (which would spin the CPU).
                    nextFrameDeadline = 0L
                    FramePacing.minVsyncPacedFrameNanos(vsync) - (System.nanoTime() - currentTime)
                } else {
                    nextFrameDeadline = FramePacing.nextDeadline(nextFrameDeadline, currentTime, intervalNanos)
                    nextFrameDeadline - System.nanoTime()
                }
                if (sleepNanos > 0) {
                    try {
                        sleep(sleepNanos / 1_000_000L, (sleepNanos % 1_000_000L).toInt())
                    } catch (e: InterruptedException) {
                        // ignore
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Render thread stopped by an unexpected error", e)
        } finally {
            if (rendererInitialized) {
                try {
                    renderer.onSurfaceDestroyed()
                } catch (e: Throwable) {
                    Log.e(TAG, "Error releasing renderer resources", e)
                }
            }
            eglHelper.destroySurface()
            eglHelper.destroyEgl()
        }
    }

    // Loading shaders and images takes a while: it runs without holding [lock], so the UI thread
    // never has to wait for it to deliver a touch, a size or a visibility change.
    private fun initRenderer(): Boolean = try {
        renderer.onSurfaceCreated()
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "Deferred renderer creation", e)
        synchronized(lock) { eglHelper.destroySurface() }
        false
    }

    private companion object {
        const val TAG = "GLRenderThread"
    }
}
