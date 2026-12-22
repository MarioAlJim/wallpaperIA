package com.wolf.wallpaper.core

/**
 * A color mixed by the user, stored in the same preference as the palette index: palette entries
 * are small numbers, and a custom color is its RGB value with [FLAG] added.
 */
object CustomColor {
    private const val FLAG = 0x01000000
    private const val RGB_MASK = 0xFFFFFF

    fun encode(rgb: Int): Int = FLAG or (rgb and RGB_MASK)

    fun isCustom(value: Int): Boolean = value and RGB_MASK.inv() == FLAG

    fun rgb(value: Int): Int = value and RGB_MASK

    /** Keeps a custom color as it is and limits anything else to the palette (0..[lastIndex]). */
    fun sanitize(value: Int, lastIndex: Int): Int =
        if (isCustom(value)) value else value.coerceIn(0, lastIndex)

    /** Writes red, green and blue (0..1) into the first three slots of [out]. */
    fun toFloats(value: Int, out: FloatArray) {
        out[0] = ((value shr 16) and 0xFF) / 255f
        out[1] = ((value shr 8) and 0xFF) / 255f
        out[2] = (value and 0xFF) / 255f
    }
}
