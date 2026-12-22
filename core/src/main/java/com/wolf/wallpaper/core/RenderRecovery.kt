package com.wolf.wallpaper.core

/**
 * Decides how [GLRenderThread] gets back on its feet when drawing fails: whether a new surface is
 * enough or the whole GL context has to be rebuilt, and how long to wait before each attempt.
 * Free of Android calls so it can be unit tested. Used only from the render thread.
 */
class RenderRecovery {

    /** Failures in a row, back to 0 once a frame reaches the screen. */
    var failures = 0
        private set

    /** The GL context (and with it every texture and shader) must be created again. */
    var needsNewContext = false
        private set

    private var failedFrames = 0

    /** The surface could not be created or presented; [eglError] is what EGL reported. */
    fun onSurfaceFailure(eglError: Int) {
        failures++
        failedFrames = 0
        if (isContextError(eglError) || failures % FAILURES_BEFORE_NEW_CONTEXT == 0) needsNewContext = true
    }

    /** The context or the renderer's own resources could not be created. */
    fun onContextFailure() {
        failures++
        failedFrames = 0
        needsNewContext = true
    }

    /** Drawing a frame threw. Returns true when it has happened so many times in a row that the
     * context should be rebuilt; a few bad frames are simply skipped. */
    fun onFrameFailure(): Boolean {
        if (++failedFrames < FAILED_FRAMES_BEFORE_NEW_CONTEXT) return false
        onContextFailure()
        return true
    }

    fun onContextCreated() {
        needsNewContext = false
    }

    /** The wallpaper went off screen: when it comes back, try again without waiting. */
    fun onPaused() {
        failures = 0
    }

    fun onFramePresented() {
        failures = 0
        failedFrames = 0
    }

    /** Wait before the next attempt: none for the first one, then longer each time. */
    fun retryDelayMillis(): Long {
        if (failures <= 1) return 0L
        val doublings = (failures - 2).coerceAtMost(MAX_DOUBLINGS)
        return (FIRST_DELAY_MILLIS shl doublings).coerceAtMost(MAX_DELAY_MILLIS)
    }

    companion object {
        const val EGL_SUCCESS = 0x3000
        const val EGL_NOT_INITIALIZED = 0x3001
        const val EGL_BAD_CONTEXT = 0x3006
        const val EGL_BAD_DISPLAY = 0x3008
        const val EGL_BAD_SURFACE = 0x300D
        const val EGL_CONTEXT_LOST = 0x300E

        const val FAILURES_BEFORE_NEW_CONTEXT = 3
        const val FAILED_FRAMES_BEFORE_NEW_CONTEXT = 60
        const val FIRST_DELAY_MILLIS = 100L
        const val MAX_DELAY_MILLIS = 5_000L
        private const val MAX_DOUBLINGS = 10

        fun isContextError(eglError: Int): Boolean = when (eglError) {
            EGL_CONTEXT_LOST, EGL_BAD_CONTEXT, EGL_BAD_DISPLAY, EGL_NOT_INITIALIZED -> true
            else -> false
        }
    }
}
