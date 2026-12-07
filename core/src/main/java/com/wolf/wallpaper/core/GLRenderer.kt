package com.wolf.wallpaper.core

interface GLRenderer {
    fun onSurfaceCreated()
    fun onSurfaceChanged(width: Int, height: Int)

    /** Called on the GL thread when the surface and its GL context are about to be destroyed:
     * release programs, buffers and textures here. */
    fun onSurfaceDestroyed() {}
    fun onUpdate(deltaTime: Float)
    fun onDrawFrame()
    fun onTouchEvent(x: Float, y: Float) {}
    fun onOffsetsChanged(xOffset: Float, yOffset: Float) {}
    fun onSensorValuesChanged(tiltX: Float, tiltY: Float) {}

    /** Delivered on the GL thread whenever the wallpaper is shown or hidden. */
    fun onVisibilityChanged(visible: Boolean) {}

    /** The display's current refresh rate (Hz, 0 = unknown), delivered on the GL thread when it
     * becomes known or changes. */
    fun onDisplayRefreshRateChanged(refreshRateHz: Float) {}

    /** Desired interval between frames, in nanoseconds. Default ~60 FPS. */
    fun targetFrameIntervalNanos(): Long = 1_000_000_000L / 60L
}
