package com.hydromate.mobile.ui

import android.content.Context
import android.graphics.Typeface

/**
 * Brand typography (docs/marca): Urbanist for titles and large numbers, Manrope for text.
 * Both ship as OFL variable fonts in assets/fonts; each weight is instanced once and cached.
 * If a file cannot be read, the system sans-serif keeps the screen usable.
 */
object BrandType {
    private val cache = HashMap<String, Typeface>()
    fun display(context: Context, weight: Int = 650) = load(context, "Urbanist", weight)
    fun body(context: Context, weight: Int = 450) = load(context, "Manrope", weight)
    private fun load(context: Context, family: String, weight: Int): Typeface = synchronized(cache) {
        cache.getOrPut("$family-$weight") {
            runCatching {
                Typeface.Builder(context.assets, "fonts/$family.ttf")
                    .setFontVariationSettings("'wght' $weight").setWeight(weight).build()
            }.getOrNull() ?: Typeface.create(Typeface.SANS_SERIF, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}
