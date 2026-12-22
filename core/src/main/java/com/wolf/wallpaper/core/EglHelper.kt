package com.wolf.wallpaper.core

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.view.SurfaceHolder

class EglHelper {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var eglConfig: EGLConfig? = null

    val hasSurface: Boolean
        get() = eglSurface != EGL14.EGL_NO_SURFACE

    val hasContext: Boolean
        get() = eglContext != EGL14.EGL_NO_CONTEXT

    /** A failed EGL call, with the code EGL gave for it (see [RenderRecovery]). */
    class EglException(call: String, val eglError: Int) :
        RuntimeException("$call failed (0x${Integer.toHexString(eglError)})")

    fun initEgl() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
            throw RuntimeException("eglGetDisplay failed")
        }
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            throw RuntimeException("eglInitialize failed")
        }

        // Configuration attributes for RGB888 and OpenGL ES 3.0 capability
        val attribList = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT or 0x0040, // 0x0040 is EGL_OPENGL_ES3_BIT
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            // No depth buffer: nothing depth-tests (everything is blended 2D), and a depth
            // attachment costs memory and a clear on every frame.
            EGL14.EGL_DEPTH_SIZE, 0,
            EGL14.EGL_NONE
        )

        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] <= 0) {
            throw RuntimeException("eglChooseConfig failed")
        }
        eglConfig = configs[0]

        // Context attributes for Client Version 3 (OpenGL ES 3.0)
        val contextAttribs = intArrayOf(
            0x3098, 3, // 0x3098 is EGL_CONTEXT_CLIENT_VERSION
            EGL14.EGL_NONE
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) {
            throw RuntimeException("eglCreateContext failed")
        }
    }

    fun createSurface(holder: SurfaceHolder) {
        destroySurface() // Ensure clean slate
        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, holder.surface, surfaceAttribs, 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) {
            throw EglException("eglCreateWindowSurface", EGL14.eglGetError())
        }
        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            val error = EGL14.eglGetError()
            destroySurface()
            throw EglException("eglMakeCurrent", error)
        }
        // Explicitly vsync-locked swaps: GLRenderThread relies on eglSwapBuffers blocking on
        // vsync to pace frames when the target FPS matches the display (see FramePacing).
        EGL14.eglSwapInterval(eglDisplay, 1)
    }

    /** Shows the frame. Returns EGL_SUCCESS, or the EGL error when it could not be shown. */
    fun swapBuffers(): Int {
        if (eglSurface == EGL14.EGL_NO_SURFACE) return EGL14.EGL_BAD_SURFACE
        return if (EGL14.eglSwapBuffers(eglDisplay, eglSurface)) EGL14.EGL_SUCCESS else EGL14.eglGetError()
    }

    fun destroySurface() {
        if (eglSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(eglDisplay, eglSurface)
            eglSurface = EGL14.EGL_NO_SURFACE
        }
    }

    fun destroyEgl() {
        destroySurface()
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
            EGL14.eglDestroyContext(eglDisplay, eglContext)
            eglContext = EGL14.EGL_NO_CONTEXT
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}
