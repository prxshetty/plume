package com.prxshetty.plume.keyboard

import android.content.Context
import com.prxshetty.plume.R

/** The dots Hex draws in both the dictation waveform and the Ask globe: one radius, one colour, one alpha curve,
 * one easing. The shapes differ because they mean different things, not because they are different design systems. */
internal object DotStyle {
    const val RADIUS_DP = 0.95f
    const val ALPHA_FLOOR = 26
    const val ALPHA_RANGE = 220

    /** The colour comes from a function, not a const: R8 may rewrite R fields in release builds. */
    fun ink(context: Context) = context.getColor(R.color.ink)

    fun radius(density: Float) = density * RADIUS_DP

    /** A single ease for both views, applied once by the caller. */
    fun ease(t: Float): Float {
        val c = if (t < 0f) 0f else if (t > 1f) 1f else t
        return 1f - (1f - c) * (1f - c) * (1f - c)
    }
}
