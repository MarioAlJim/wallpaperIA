package com.wolf.wallpaper.storm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class ImagePoolTest {

    private val files = List(21) { "bolt_$it" }

    @Test
    fun picksDifferentImagesEachTime() {
        val first = ImagePool(files, 12, Random(1)).loaded
        assertEquals(12, first.toSet().size)
        assertNotEquals(first.toSet(), ImagePool(files, 12, Random(2)).loaded.toSet())
    }

    @Test
    fun everyImageGetsItsTurn() {
        val pool = ImagePool(files, 12, Random(1))
        val seen = pool.loaded.toMutableSet()
        repeat(9) {
            seen.add(pool.swap(it % 3)!!)
            assertEquals(12, pool.loaded.toSet().size)
        }
        assertEquals(files.toSet(), seen)
    }

    @Test
    fun fewImages_areAllLoadedAndNeverSwapped() {
        val pool = ImagePool(files.take(5), 12)
        assertEquals(files.take(5).toSet(), pool.loaded.toSet())
        assertNull(pool.swap(0))
        assertEquals(0, ImagePool(emptyList(), 12).size)
    }
}
