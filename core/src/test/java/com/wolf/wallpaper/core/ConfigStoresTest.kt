package com.wolf.wallpaper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigStoresTest {

    private val prefs = FakeSharedPreferences()

    // --- StormConfigStore ---

    @Test
    fun storm_targetFps_defaultsTo60() {
        assertEquals(60, StormConfigStore(prefs).getTargetFps())
    }

    @Test
    fun storm_setTargetFps_cappedAt60AndSnapped() {
        val store = StormConfigStore(prefs)
        store.setTargetFps(120)
        assertEquals(60, store.getTargetFps())
        store.setTargetFps(30)
        assertEquals(30, store.getTargetFps())
        store.setTargetFps(40)
        assertEquals(30, store.getTargetFps())
    }

    @Test
    fun effectiveFps_powerSaveForces30() {
        assertEquals(60, ConfigManager.effectiveFps(60, powerSaveMode = false))
        assertEquals(30, ConfigManager.effectiveFps(60, powerSaveMode = true))
        assertEquals(30, ConfigManager.effectiveFps(30, powerSaveMode = true))
        assertEquals(60, ConfigManager.effectiveFps(144, powerSaveMode = false))
    }

    @Test
    fun storm_defaults_matchConfigManagerDefaults() {
        val store = StormConfigStore(prefs)
        assertEquals(ConfigManager.DEFAULT_CLOUD_DENSITY, store.getCloudDensity())
        assertEquals(ConfigManager.DEFAULT_RAIN_SPEED, store.getRainSpeed())
        assertTrue(store.isLightningFlashEnabled())
    }

    @Test
    fun storm_setCloudDensity_roundTrips() {
        val store = StormConfigStore(prefs)
        store.setCloudDensity(75)
        assertEquals(75, store.getCloudDensity())
    }

    @Test
    fun storm_setCloudDensity_clampsAboveRange() {
        val store = StormConfigStore(prefs)
        store.setCloudDensity(500)
        assertEquals(100, store.getCloudDensity())
    }

    @Test
    fun storm_setCloudDensity_clampsBelowRange() {
        val store = StormConfigStore(prefs)
        store.setCloudDensity(-20)
        assertEquals(0, store.getCloudDensity())
    }

    @Test
    fun storm_setRainColorIndex_clampsToValidPalette() {
        val store = StormConfigStore(prefs)
        store.setRainColorIndex(99)
        assertEquals(5, store.getRainColorIndex())
    }

    @Test
    fun storm_customColors_areKeptExactly() {
        val store = StormConfigStore(prefs)
        val custom = CustomColor.encode(0x12AB34)
        store.setRainColorIndex(custom)
        store.setLightningColorIndex(custom)
        store.setCloudFlashColorIndex(custom)
        for (value in intArrayOf(store.getRainColorIndex(), store.getLightningColorIndex(), store.getCloudFlashColorIndex())) {
            assertTrue(CustomColor.isCustom(value))
            assertEquals(0x12AB34, CustomColor.rgb(value))
        }
    }

    @Test
    fun customColor_blackIsNotThePaletteStart() {
        assertTrue(CustomColor.isCustom(CustomColor.encode(0)))
        assertFalse(CustomColor.isCustom(0))
        assertFalse(CustomColor.isCustom(6))
        assertFalse(CustomColor.isCustom(-1))
    }

    @Test
    fun customColor_toFloats_writesEachChannel() {
        val out = floatArrayOf(0f, 0f, 0f, 0.7f)
        CustomColor.toFloats(CustomColor.encode(0xFF0033), out)
        assertEquals(1f, out[0], 0.001f)
        assertEquals(0f, out[1], 0.001f)
        assertEquals(0.2f, out[2], 0.001f)
        assertEquals(0.7f, out[3], 0.001f)
    }

    @Test
    fun storm_setScreenDropletsSize_clampsToDocumentedRange() {
        val store = StormConfigStore(prefs)
        store.setScreenDropletsSize(1) // below the documented 10-200 range
        assertEquals(10, store.getScreenDropletsSize())
        store.setScreenDropletsSize(1000)
        assertEquals(200, store.getScreenDropletsSize())
    }

    @Test
    fun storm_setInteractiveLightningEnabled_roundTrips() {
        val store = StormConfigStore(prefs)
        store.setInteractiveLightningEnabled(false)
        assertFalse(store.isInteractiveLightningEnabled())
    }

    @Test
    fun storm_setLightningSpawnMode_roundTrips() {
        val store = StormConfigStore(prefs)
        store.setLightningSpawnMode(1)
        assertEquals(1, store.getLightningSpawnMode())
    }

    @Test
    fun storm_setLightningSpawnMode_clampsAboveRange() {
        val store = StormConfigStore(prefs)
        store.setLightningSpawnMode(5)
        assertEquals(2, store.getLightningSpawnMode())
    }

    @Test
    fun storm_bgBrightness_defaultsToNormal() {
        assertEquals(100, StormConfigStore(prefs).getBgBrightness())
    }

    @Test
    fun storm_bgBrightness_keepsPreviouslySavedValue() {
        StormConfigStore(prefs).setBgBrightness(20)
        assertEquals(20, StormConfigStore(prefs).getBgBrightness())
    }

    @Test
    fun storm_setBgBrightness_clampsToNormalMax() {
        val store = StormConfigStore(prefs)
        store.setBgBrightness(150)
        assertEquals(100, store.getBgBrightness())
        store.setBgBrightness(0)
        assertEquals(10, store.getBgBrightness())
    }

    @Test
    fun storm_bumpCustomBgVersion_increments() {
        val store = StormConfigStore(prefs)
        assertEquals(0, store.getCustomBgVersion())
        store.bumpCustomBgVersion()
        assertEquals(1, store.getCustomBgVersion())
    }

    @Test
    fun storm_setSunnyGyroEnabled_roundTrips() {
        val store = StormConfigStore(prefs)
        assertTrue(store.isSunnyGyroEnabled())
        store.setSunnyGyroEnabled(false)
        assertFalse(store.isSunnyGyroEnabled())
    }
}
