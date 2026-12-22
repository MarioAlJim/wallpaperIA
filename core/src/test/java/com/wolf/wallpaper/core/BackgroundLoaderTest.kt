package com.wolf.wallpaper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class BackgroundLoaderTest {

    @Test
    fun take_waitsForTheItemAndHandsItOverOnce() {
        val gate = CountDownLatch(1)
        val loader = BackgroundLoader<String>(listOf("a", "b")) { path ->
            if (path == "b") gate.await(5, TimeUnit.SECONDS)
            path.uppercase()
        }
        assertEquals("A", loader.take(0))
        assertNull(loader.take(0))
        assertTrue(loader.isPending(1))
        gate.countDown()
        assertEquals("B", loader.take(1))
        assertEquals(0, loader.pendingCount)
        assertEquals(-1, loader.nextReady())
    }

    @Test
    fun failedItemsComeBackAsNullWithoutStoppingTheRest() {
        val loader = BackgroundLoader<String>(listOf("bad", "oom", "good")) { path ->
            when (path) {
                "bad" -> throw IllegalStateException()
                "oom" -> throw OutOfMemoryError()
                else -> path
            }
        }
        assertNull(loader.take(0))
        assertNull(loader.take(1))
        assertEquals("good", loader.take(2))
    }

    @Test
    fun nextReady_doesNotWait() {
        val gate = CountDownLatch(1)
        val loader = BackgroundLoader<String>(listOf("a")) { gate.await(5, TimeUnit.SECONDS); it }
        assertEquals(-1, loader.nextReady())
        gate.countDown()
        val limit = System.nanoTime() + 5_000_000_000L
        while (loader.nextReady() < 0 && System.nanoTime() < limit) Thread.sleep(1)
        assertEquals(0, loader.nextReady())
    }

    @Test
    fun cancel_releasesWhatWasLoadedButNotPickedUp() {
        val discarded = mutableListOf<String>()
        val loader = BackgroundLoader<String>(listOf("a", "b"), discard = { discarded.add(it) }) { it }
        val limit = System.nanoTime() + 5_000_000_000L
        assertEquals("a", loader.take(0))
        while (loader.nextReady() < 0 && System.nanoTime() < limit) Thread.sleep(1)
        loader.cancel()
        assertEquals(listOf("b"), discarded)
        assertEquals(0, loader.pendingCount)
        assertFalse(loader.isPending(1))
    }
}
