package com.wolf.wallpaper.core

import android.opengl.GLES30
import android.util.Log

/**
 * An offscreen RGBA8 color buffer (framebuffer + renderbuffer) to draw a frame into at a
 * reduced resolution and then stretch onto the screen with [blitToScreen] - the "render scale"
 * of games. Wallpapers can't shrink their own surface (WallpaperService rejects
 * SurfaceHolder.setFixedSize outside previews), so this is how a slower phone draws fewer
 * pixels. Must be used on the GL thread that owns the context.
 */
class ColorRenderTarget(private val name: String) {
    var width = 0
        private set
    var height = 0
        private set
    private var fbo = 0
    private var rbo = 0
    /** Set when the driver refused the target: callers then draw straight to the screen. */
    var failed = false
        private set

    /** (Re)creates the buffers for a [w] x [h] target. False when unavailable. */
    fun ensure(w: Int, h: Int): Boolean {
        if (failed || w <= 0 || h <= 0) return false
        if (fbo != 0 && w == width && h == height) return true
        release()
        val ids = IntArray(1)
        GLES30.glGenRenderbuffers(1, ids, 0)
        rbo = ids[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rbo)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_RGBA8, w, h)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, 0)

        GLES30.glGenFramebuffers(1, ids, 0)
        fbo = ids[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferRenderbuffer(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, rbo
        )
        val complete = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) ==
            GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (!complete || fbo == 0 || rbo == 0) {
            Log.w(TAG, "$name render target unavailable ($w x $h), drawing at full resolution")
            release()
            failed = true
            return false
        }
        width = w
        height = h
        return true
    }

    /** Makes this the draw target, with a viewport covering it. */
    fun bind() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, width, height)
    }

    /**
     * Stretches this target over the whole screen ([screenWidth] x [screenHeight], linear
     * filtering), leaves the screen bound with a full viewport, and tells the driver this
     * target's contents are no longer needed (no write-back to memory on tiled GPUs).
     */
    fun blitToScreen(screenWidth: Int, screenHeight: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fbo)
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, 0)
        GLES30.glBlitFramebuffer(
            0, 0, width, height,
            0, 0, screenWidth, screenHeight,
            GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_LINEAR
        )
        GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 1, COLOR_ATTACHMENT, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, screenWidth, screenHeight)
    }

    /** Drops this target's contents without showing them (for throwaway passes). */
    fun discard() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, COLOR_ATTACHMENT, 0)
    }

    fun release() {
        if (fbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            fbo = 0
        }
        if (rbo != 0) {
            GLES30.glDeleteRenderbuffers(1, intArrayOf(rbo), 0)
            rbo = 0
        }
        width = 0
        height = 0
    }

    /** After the GL context is gone: a new one may support what this one didn't. */
    fun resetAfterContextLoss() {
        fbo = 0
        rbo = 0
        width = 0
        height = 0
        failed = false
    }

    private companion object {
        const val TAG = "ColorRenderTarget"
        val COLOR_ATTACHMENT = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
    }
}
