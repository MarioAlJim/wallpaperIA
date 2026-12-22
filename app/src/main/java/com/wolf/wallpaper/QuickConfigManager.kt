package com.wolf.wallpaper

import com.wolf.wallpaper.core.ConfigManager
import com.wolf.wallpaper.core.ConfigProvider

/**
 * Quick-configuration profiles for Storm Live Wallpaper (ported from Dot's QuickConfigManager):
 * offers preset intensity tiers (Máximo, Alto, Medio, Bajo) and evaluates as [EffectsTier.CUSTOM]
 * whenever any individual setting diverges.
 */
object QuickConfigManager {

    enum class EffectsTier {
        LOW,
        MEDIUM,
        HIGH,
        MAXIMUM,
        CUSTOM;

        fun getDisplayNameRes(): Int = when (this) {
            LOW -> R.string.quick_profile_low
            MEDIUM -> R.string.quick_profile_medium
            HIGH -> R.string.quick_profile_high
            MAXIMUM -> R.string.quick_profile_maximum
            CUSTOM -> R.string.quick_profile_custom
        }

        fun getDescriptionRes(): Int = when (this) {
            LOW -> R.string.quick_profile_low_desc
            MEDIUM -> R.string.quick_profile_medium_desc
            HIGH -> R.string.quick_profile_high_desc
            MAXIMUM -> R.string.quick_profile_maximum_desc
            CUSTOM -> R.string.quick_profile_custom_desc
        }
    }

    data class EffectsProfile(
        val cloudDensity: Int,
        val rainIntensity: Int,
        val lightningFrequency: Int,
        val cloudFlashFrequency: Int,
        val windIntensity: Int,
        val windLinesEnabled: Boolean,
        val windLinesIntensity: Int,
        val screenDropletsEnabled: Boolean,
        val lightningFlashEnabled: Boolean,
        val cloudFlashEnabled: Boolean
    )

    val PROFILES: Map<EffectsTier, EffectsProfile> = linkedMapOf(
        EffectsTier.MAXIMUM to EffectsProfile(
            cloudDensity = 10,
            rainIntensity = 100,
            lightningFrequency = 87,
            cloudFlashFrequency = 87,
            windIntensity = 75,
            windLinesEnabled = true,
            windLinesIntensity = 75,
            screenDropletsEnabled = true,
            lightningFlashEnabled = true,
            cloudFlashEnabled = true
        ),
        EffectsTier.HIGH to EffectsProfile(
            cloudDensity = 6,
            rainIntensity = 75,
            lightningFrequency = 62,
            cloudFlashFrequency = 62,
            windIntensity = 50,
            windLinesEnabled = true,
            windLinesIntensity = 50,
            screenDropletsEnabled = true,
            lightningFlashEnabled = true,
            cloudFlashEnabled = true
        ),
        EffectsTier.MEDIUM to EffectsProfile(
            cloudDensity = 4,
            rainIntensity = 50,
            lightningFrequency = 31,
            cloudFlashFrequency = 31,
            windIntensity = 25,
            windLinesEnabled = false,
            windLinesIntensity = 25,
            screenDropletsEnabled = true,
            lightningFlashEnabled = true,
            cloudFlashEnabled = true
        ),
        EffectsTier.LOW to EffectsProfile(
            cloudDensity = 2,
            rainIntensity = 25,
            lightningFrequency = 12,
            cloudFlashFrequency = 12,
            windIntensity = 0,
            windLinesEnabled = false,
            windLinesIntensity = 0,
            screenDropletsEnabled = false,
            lightningFlashEnabled = false,
            cloudFlashEnabled = false
        )
    )

    /** The profiles this phone can draw whole, from the strongest to the lightest. */
    fun availableTiers(maxClouds: Int, maxRainIntensity: Int): List<EffectsTier> =
        PROFILES.filterValues { it.cloudDensity <= maxClouds && it.rainIntensity <= maxRainIntensity }.keys.toList()

    fun evaluateEffectsTier(config: ConfigProvider): EffectsTier =
        PROFILES.entries.firstOrNull { (_, profile) -> matches(profile, config) }?.key
            ?: EffectsTier.CUSTOM

    fun applyEffectsTier(tier: EffectsTier, config: ConfigManager) {
        val p = PROFILES[tier] ?: return
        config.setCloudDensity(p.cloudDensity)
        config.setRainIntensity(p.rainIntensity)
        config.setLightningFrequency(p.lightningFrequency)
        config.setCloudFlashFrequency(p.cloudFlashFrequency)
        config.setWindIntensity(p.windIntensity)
        config.setWindLinesEnabled(p.windLinesEnabled)
        config.setWindLinesIntensity(p.windLinesIntensity)
        config.setScreenDropletsEnabled(p.screenDropletsEnabled)
        config.setLightningFlashEnabled(p.lightningFlashEnabled)
        config.setCloudFlashEnabled(p.cloudFlashEnabled)
    }

    internal fun matches(p: EffectsProfile, config: ConfigProvider): Boolean =
        config.getCloudDensity() == p.cloudDensity &&
            config.getRainIntensity() == p.rainIntensity &&
            config.getLightningFrequency() == p.lightningFrequency &&
            config.getCloudFlashFrequency() == p.cloudFlashFrequency &&
            config.getWindIntensity() == p.windIntensity &&
            config.isWindLinesEnabled() == p.windLinesEnabled &&
            config.getWindLinesIntensity() == p.windLinesIntensity &&
            config.isScreenDropletsEnabled() == p.screenDropletsEnabled &&
            config.isLightningFlashEnabled() == p.lightningFlashEnabled &&
            config.isCloudFlashEnabled() == p.cloudFlashEnabled
}
