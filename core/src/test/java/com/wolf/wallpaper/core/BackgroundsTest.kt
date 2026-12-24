package com.wolf.wallpaper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackgroundsTest {

    @Test
    fun savedIndices_keepTheirImage() {
        assertEquals("background/background.jpg", Backgrounds.assetPath(1))
        assertEquals("background/background_07.webp", Backgrounds.assetPath(7))
        assertNull(Backgrounds.assetPath(Backgrounds.CUSTOM_PHOTO))
        assertEquals("background/background_08.webp", Backgrounds.assetPath(9))
    }

    @Test
    fun pickerOrder_hasEveryBackgroundOnceAndThePhotoLast() {
        assertEquals((0..Backgrounds.LAST_INDEX).toList(), Backgrounds.PICKER_ORDER.sorted())
        assertEquals(Backgrounds.CUSTOM_PHOTO, Backgrounds.PICKER_ORDER.last())
    }

    @Test
    fun everyLandscape_isInTheApp() {
        for (index in 0..Backgrounds.LAST_INDEX) {
            val path = Backgrounds.assetPath(index) ?: continue
            assertTrue(path, File("../wallpaper-storm/src/main/assets/$path").isFile)
        }
    }

    @Test
    fun setBackgroundIndex_acceptsTheLastOneAndClampsAbove() {
        val store = StormConfigStore(FakeSharedPreferences())
        store.setBackgroundIndex(Backgrounds.LAST_INDEX)
        assertEquals(Backgrounds.LAST_INDEX, store.getBackgroundIndex())
        store.setBackgroundIndex(99)
        assertEquals(Backgrounds.LAST_INDEX, store.getBackgroundIndex())
    }
}
