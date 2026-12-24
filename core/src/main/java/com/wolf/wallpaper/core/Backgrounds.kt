package com.wolf.wallpaper.core

/**
 * What can be shown behind the storm. The saved setting is an index of this list, so an index never
 * changes its meaning: new landscapes go at the end, and [PICKER_ORDER] decides where they appear.
 */
object Backgrounds {
    const val ONLY_CLOUDS = 0
    const val CUSTOM_PHOTO = 8

    /** Landscape that replaces an image that cannot be shown. */
    const val FALLBACK_ASSET = "background/background.jpg"

    private val ASSETS = arrayOf(
        "background/cloud_bg_01.jpg",
        FALLBACK_ASSET,
        "background/background_02.webp",
        "background/background_03.webp",
        "background/background_04.webp",
        "background/background_05.webp",
        "background/background_06.webp",
        "background/background_07.webp",
        null, // The photo is not part of the app
        "background/background_08.webp",
        "background/background_09.webp",
        "background/background_10.webp",
        "background/background_11.webp",
        "background/background_12.webp",
        "background/background_13.webp"
    )

    val LAST_INDEX = ASSETS.lastIndex

    /** Indices in the order the settings show them: the user's photo is always the last one. */
    val PICKER_ORDER: List<Int> = ASSETS.indices.filter { it != CUSTOM_PHOTO } + CUSTOM_PHOTO

    /** Image inside the app for [index], or null for the user's photo and unknown indices. */
    fun assetPath(index: Int): String? = ASSETS.getOrNull(index)
}
