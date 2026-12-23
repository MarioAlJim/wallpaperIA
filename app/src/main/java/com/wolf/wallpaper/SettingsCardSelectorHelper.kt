package com.wolf.wallpaper

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView

/**
 * Shared builder for settings selectors: every option is a visible card with a small preview above
 * its name, in one row (up to 4 options) or in a grid, so choosing takes a single tap.
 */
object SettingsCardSelectorHelper {

    /** Handle to the cards built into one container: re-binds them without recreating any view. */
    class Selector internal constructor(
        internal val options: List<String>,
        val previews: List<View>,
        private val highlight: (Int) -> Unit,
        internal var onSelected: (Int) -> Unit
    ) {
        internal fun select(index: Int) = highlight(index)
    }

    /**
     * Fills [container] with one card per entry in [options]. The settings refresh after every
     * change, so when it already holds cards for the same options they are reused: only the
     * selection and [onSelected] are re-bound.
     *
     * @param widePreview the preview takes the whole width of the card (pictures)
     */
    fun populate(
        context: Context,
        container: LinearLayout,
        options: Array<String>,
        selectedIndex: Int,
        widePreview: Boolean = false,
        previewFactory: (optionIndex: Int) -> View,
        onSelected: (optionIndex: Int) -> Unit
    ): Selector {
        val selected = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
        (container.getTag(R.id.tag_card_selector) as? Selector)?.let { existing ->
            if (existing.options == options.asList()) {
                existing.onSelected = onSelected
                existing.select(selected)
                return existing
            }
        }

        container.removeAllViews()
        container.orientation = LinearLayout.VERTICAL

        val density = context.resources.displayMetrics.density
        fun Int.px() = Math.round(this * density)
        fun color(id: Int) = ContextCompat.getColor(context, id)

        val cards = ArrayList<MaterialCardView>(options.size)
        val titles = ArrayList<TextView>(options.size)
        val previews = ArrayList<View>(options.size)

        fun highlight(index: Int) {
            cards.forEachIndexed { i, card ->
                val active = i == index
                card.isSelected = active
                card.strokeWidth = if (active) 2.px() else 1.px()
                card.strokeColor = color(if (active) R.color.settings_accent_text else R.color.settings_stroke)
                card.setCardBackgroundColor(
                    color(if (active) R.color.settings_chip_bg_active else R.color.settings_card_bg_alt)
                )
                titles[i].setTextColor(
                    color(if (active) R.color.settings_accent_text else R.color.settings_text_primary)
                )
            }
        }

        val selector = Selector(options.toList(), previews, ::highlight, onSelected)

        fun createCard(i: Int): MaterialCardView {
            val preview = previewFactory(i)
            val frame = FrameLayout(context).apply {
                setBackgroundResource(R.drawable.mini_screen_bg)
                clipToOutline = true
                addView(preview, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                ))
            }
            val title = TextView(context).apply {
                text = options[i]
                textSize = 12f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
            }
            val content = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(6.px(), 8.px(), 6.px(), 8.px())
                addView(frame, LinearLayout.LayoutParams(
                    if (widePreview) LinearLayout.LayoutParams.MATCH_PARENT else 44.px(),
                    if (widePreview) 72.px() else 48.px()
                ))
                addView(title, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 6.px() })
            }
            val card = MaterialCardView(context).apply {
                radius = 12.px().toFloat()
                cardElevation = 0f
                isClickable = true
                isFocusable = true
                addView(content)
                setOnClickListener {
                    highlight(i)
                    selector.onSelected(i)
                }
            }
            cards.add(card)
            titles.add(title)
            previews.add(preview)
            return card
        }

        val columns = when {
            options.size <= 4 -> options.size.coerceAtLeast(1)
            options.size in 7..8 -> 4
            else -> 3
        }
        for (rowStart in options.indices step columns) {
            val row = LinearLayout(context)
            for (column in 0 until columns) {
                val i = rowStart + column
                // An empty view keeps the cards of the last row as wide as the others
                val cell = if (i < options.size) createCard(i) else View(context)
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (column > 0) marginStart = 6.px()
                })
            }
            container.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { if (rowStart > 0) topMargin = 6.px() })
        }

        container.setTag(R.id.tag_card_selector, selector)
        highlight(selected)
        return selector
    }

    /** Index into [values] whose entry is numerically closest to [current] (ties favor the lower index). */
    fun closestValueIndex(values: IntArray, current: Int): Int =
        values.indices.minByOrNull { kotlin.math.abs(values[it] - current) } ?: 0
}
