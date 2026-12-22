package com.wolf.wallpaper.storm

import kotlin.random.Random

/**
 * Picks at random which of the [files] are loaded, up to [maxLoaded] at a time. The rest wait in
 * line, so all of them get their turn before one comes back.
 */
class ImagePool(files: List<String>, maxLoaded: Int, random: Random = Random.Default) {
    private val waiting = ArrayDeque(files.shuffled(random))
    private val slots = MutableList(minOf(maxLoaded, files.size)) { waiting.removeFirst() }

    val loaded: List<String> get() = slots
    val size: Int get() = slots.size

    /** Puts the next image in line in [slot]. Null if all of them are already loaded. */
    fun swap(slot: Int): String? {
        val next = waiting.removeFirstOrNull() ?: return null
        waiting.addLast(slots[slot])
        slots[slot] = next
        return next
    }
}
