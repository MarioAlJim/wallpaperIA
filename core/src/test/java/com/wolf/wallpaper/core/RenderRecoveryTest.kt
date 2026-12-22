package com.wolf.wallpaper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderRecoveryTest {

    private val recovery = RenderRecovery()

    @Test
    fun surfaceErrorOnlyNeedsANewSurface() {
        recovery.onSurfaceFailure(RenderRecovery.EGL_BAD_SURFACE)
        assertFalse(recovery.needsNewContext)
        assertEquals(0L, recovery.retryDelayMillis())
    }

    @Test
    fun lostContextIsRebuiltAtOnce() {
        recovery.onSurfaceFailure(RenderRecovery.EGL_CONTEXT_LOST)
        assertTrue(recovery.needsNewContext)
        assertEquals(0L, recovery.retryDelayMillis())
        recovery.onContextCreated()
        assertFalse(recovery.needsNewContext)
    }

    @Test
    fun repeatedSurfaceErrorsEndUpRebuildingTheContext() {
        repeat(RenderRecovery.FAILURES_BEFORE_NEW_CONTEXT - 1) {
            recovery.onSurfaceFailure(RenderRecovery.EGL_BAD_SURFACE)
        }
        assertFalse(recovery.needsNewContext)
        recovery.onSurfaceFailure(RenderRecovery.EGL_BAD_SURFACE)
        assertTrue(recovery.needsNewContext)
    }

    @Test
    fun waitGrowsUpToALimitAndNeverStopsRetrying() {
        var previous = 0L
        repeat(200) {
            recovery.onContextFailure()
            val delay = recovery.retryDelayMillis()
            assertTrue(delay in previous..RenderRecovery.MAX_DELAY_MILLIS)
            previous = delay
        }
        assertEquals(RenderRecovery.MAX_DELAY_MILLIS, previous)
    }

    @Test
    fun aPresentedFrameStartsOver() {
        repeat(5) { recovery.onContextFailure() }
        recovery.onFramePresented()
        assertEquals(0, recovery.failures)
        assertEquals(0L, recovery.retryDelayMillis())
    }

    @Test
    fun comingBackRetriesAtOnceAndStillRebuildsTheContext() {
        repeat(5) { recovery.onContextFailure() }
        recovery.onPaused()
        assertEquals(0L, recovery.retryDelayMillis())
        assertTrue(recovery.needsNewContext)
    }

    @Test
    fun onlyAStreakOfBadFramesRebuildsTheContext() {
        repeat(RenderRecovery.FAILED_FRAMES_BEFORE_NEW_CONTEXT - 1) { assertFalse(recovery.onFrameFailure()) }
        recovery.onFramePresented()
        repeat(RenderRecovery.FAILED_FRAMES_BEFORE_NEW_CONTEXT - 1) { assertFalse(recovery.onFrameFailure()) }
        assertFalse(recovery.needsNewContext)
        assertTrue(recovery.onFrameFailure())
        assertTrue(recovery.needsNewContext)
    }
}
