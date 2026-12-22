package com.wolf.wallpaper

import com.wolf.wallpaper.core.ConfigProvider
import com.wolf.wallpaper.core.DevicePerformance
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickConfigManagerTest {

    private class FakeConfigProvider(
        var mockCloudDensity: Int = 6,
        var mockRainIntensity: Int = 75,
        var mockLightningFrequency: Int = 62,
        var mockCloudFlashFrequency: Int = 62,
        var mockWindIntensity: Int = 50,
        var mockWindLinesEnabled: Boolean = true,
        var mockWindLinesIntensity: Int = 50,
        var mockScreenDropletsEnabled: Boolean = true,
        var mockLightningFlashEnabled: Boolean = true,
        var mockCloudFlashEnabled: Boolean = true
    ) : ConfigProvider {
        override fun getCloudDensity(): Int = mockCloudDensity
        override fun getRainIntensity(): Int = mockRainIntensity
        override fun getLightningFrequency(): Int = mockLightningFrequency
        override fun getWindDirection(): Int = 0
        override fun getRainColorIndex(): Int = 0
        override fun getWindIntensity(): Int = mockWindIntensity
        override fun getRainSpeed(): Int = 50
        override fun getLightningColorIndex(): Int = 0
        override fun getLightningDuration(): Int = 50
        override fun getBackgroundIndex(): Int = 0
        override fun getCloudFlashFrequency(): Int = mockCloudFlashFrequency
        override fun getCloudFlashColorIndex(): Int = 0
        override fun getCloudDynamicsSpeed(): Int = 100
        override fun isLightningFlashEnabled(): Boolean = mockLightningFlashEnabled
        override fun isCloudFlashEnabled(): Boolean = mockCloudFlashEnabled
        override fun isInteractiveLightningEnabled(): Boolean = true
        override fun isScreenDropletsEnabled(): Boolean = mockScreenDropletsEnabled
        override fun getScreenDropletsSize(): Int = 50
        override fun getRainSpawnMode(): Int = 2
        override fun isWindLinesEnabled(): Boolean = mockWindLinesEnabled
        override fun getWindLinesIntensity(): Int = mockWindLinesIntensity
        override fun isStormVariableEnabled(): Boolean = false
        override fun getLightningSpawnMode(): Int = 0
        override fun getBgBrightness(): Int = 100
    }

    @Test
    fun evaluateEffectsTier_matchesExactProfile_andReturnsCustomOnDivergence() {
        val config = FakeConfigProvider()
        assertEquals(QuickConfigManager.EffectsTier.HIGH, QuickConfigManager.evaluateEffectsTier(config))

        config.mockRainIntensity = 50
        assertEquals(QuickConfigManager.EffectsTier.CUSTOM, QuickConfigManager.evaluateEffectsTier(config))
    }

    @Test
    fun evaluateEffectsTier_matchesLowProfile() {
        val low = QuickConfigManager.PROFILES.getValue(QuickConfigManager.EffectsTier.LOW)
        val config = FakeConfigProvider(
            mockCloudDensity = low.cloudDensity,
            mockRainIntensity = low.rainIntensity,
            mockLightningFrequency = low.lightningFrequency,
            mockCloudFlashFrequency = low.cloudFlashFrequency,
            mockWindIntensity = low.windIntensity,
            mockWindLinesEnabled = low.windLinesEnabled,
            mockWindLinesIntensity = low.windLinesIntensity,
            mockScreenDropletsEnabled = low.screenDropletsEnabled,
            mockLightningFlashEnabled = low.lightningFlashEnabled,
            mockCloudFlashEnabled = low.cloudFlashEnabled
        )
        assertEquals(QuickConfigManager.EffectsTier.LOW, QuickConfigManager.evaluateEffectsTier(config))
    }

    @Test
    fun availableTiers_leavesOutTheProfilesThePhoneCannotDraw() {
        fun offered(tier: Int): List<QuickConfigManager.EffectsTier> {
            val spec = DevicePerformance.specFor(tier)
            return QuickConfigManager.availableTiers(spec.maxClouds, spec.maxRainIntensity)
        }
        val all = listOf(
            QuickConfigManager.EffectsTier.MAXIMUM,
            QuickConfigManager.EffectsTier.HIGH,
            QuickConfigManager.EffectsTier.MEDIUM,
            QuickConfigManager.EffectsTier.LOW
        )
        assertEquals(all, offered(DevicePerformance.TIER_HIGH))
        assertEquals(all.drop(1), offered(DevicePerformance.TIER_MEDIUM))
        assertEquals(all.drop(2), offered(DevicePerformance.TIER_LOW))
    }
}
