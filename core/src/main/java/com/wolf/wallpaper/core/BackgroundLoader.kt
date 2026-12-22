package com.wolf.wallpaper.core

import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Loads a list of items on a few worker threads, in order, while the thread that owns this object
 * picks them up when it needs them. Everything but [load] runs on the owner thread.
 *
 * @param load reads one item; null or an exception means it could not be loaded
 * @param discard releases an item that was loaded but never picked up
 */
class BackgroundLoader<T : Any>(
    paths: List<String>,
    threads: Int = 3,
    private val discard: (T) -> Unit = {},
    load: (String) -> T?
) {
    private val pool = Executors.newFixedThreadPool(threads) { Thread(it, "ImageLoader") }
    private val futures: Array<Future<T?>?> = Array(paths.size) { i -> pool.submit<T?> { load(paths[i]) } }

    var pendingCount = paths.size
        private set

    init {
        // Takes no more work: the threads end by themselves after the last item
        pool.shutdown()
    }

    fun isPending(index: Int): Boolean = futures[index] != null

    /** First item that is ready to be picked up without waiting and that [accept] lets through, or -1. */
    fun nextReady(accept: (Int) -> Boolean = { true }): Int {
        for (i in futures.indices) {
            if (futures[i]?.isDone == true && accept(i)) return i
        }
        return -1
    }

    /** Picks up an item, waiting for it if needed. Null if it failed or was already picked up. */
    fun take(index: Int): T? {
        val future = futures[index] ?: return null
        futures[index] = null
        pendingCount--
        return try {
            future.get()
        } catch (e: ExecutionException) {
            null
        } catch (e: CancellationException) {
            null
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        }
    }

    /** Drops everything that has not been picked up. */
    fun cancel() {
        for (i in futures.indices) {
            val future = futures[i] ?: continue
            if (future.cancel(false)) {
                futures[i] = null
                pendingCount--
            } else {
                take(i)?.let(discard)
            }
        }
        pool.shutdownNow()
    }
}
