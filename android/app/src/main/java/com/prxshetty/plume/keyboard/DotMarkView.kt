package com.prxshetty.plume.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/** The Ask mark, in the same dots as the recording waveform: a rounded four-point star around a concave
 * diamond hole. Static when idle; while a request runs a shimmer travels across the lit dots. */
internal class DotMarkView(context: Context, private val animated: Boolean = false) : View(context) {
    private companion object {
        const val TAU = 6.2831853f
        const val GRID = 11
        /** How far the grid reaches: a little past the shape so its points are not clipped. */
        const val SCALE = 0.98f
        /** Below 1 the outline is concave between the four points. */
        const val OUTER_N = 1.2f
        /** The diamond hole, as a Manhattan radius from the centre. */
        const val HOLE = 0.42f
        /** The dot diameter as a fraction of the grid step, the same ratio as the recording waveform. */
        const val FILL = 0.19f

        /** The grid points that fall on the mark: inside the star and outside its hole. */
        val LIT: List<FloatArray> = buildList {
            val half = (GRID - 1) / 2f
            for (row in 0 until GRID) for (col in 0 until GRID) {
                val x = (col - half) / half * SCALE
                val y = (row - half) / half * SCALE
                val outer = abs(x).pow(OUTER_N) + abs(y).pow(OUTER_N) <= 1f
                val hole = abs(x) + abs(y) <= HOLE
                if (outer && !hole) add(floatArrayOf(x, y))
            }
        }
    }

    private val density = context.resources.displayMetrics.density
    private val baseSize = (if (animated) 26 else 20) * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DotStyle.ink(context)
        style = Paint.Style.FILL
    }

    private var phase = 0f
    /** Fades the mark in when a request starts, so it does not pop mid-animation. */
    private var presence = 1f

    private val shimmer = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    private val fade = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 220
        interpolator = LinearInterpolator()
        addUpdateListener { presence = it.animatedValue as Float; invalidate() }
    }

    /** Starts the shimmer. A second call while it is running does nothing. */
    fun running(on: Boolean) {
        if (!animated) return
        if (!on) { reset(); return }
        if (shimmer.isRunning) return
        fade.start()
        shimmer.start()
    }

    /** Replays the shimmer for Regenerate, even if the previous one is still running. */
    fun restart() {
        if (!animated) return
        reset()
        fade.start()
        shimmer.start()
    }

    private fun reset() {
        shimmer.cancel()
        fade.cancel()
        phase = 0f
        presence = 1f
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(resolveSize(baseSize.toInt(), widthSpec), resolveSize(baseSize.toInt(), heightSpec))

    override fun onDraw(canvas: Canvas) {
        val moving = animated && (shimmer.isRunning || fade.isRunning)
        val c = minOf(width, height) / 2f
        val r = c * 0.92f
        val step = 2f * SCALE / (GRID - 1) * r
        val radius = step * FILL
        val shown = if (moving) presence else 1f
        val t = if (moving) phase else 0f
        for (dot in LIT) {
            val x = dot[0]
            val y = dot[1]
            val lit = if (moving) {
                val wave = sin((x * 1.3f + y * 0.7f) * 2.1f - t * TAU)
                val n = (wave + 1f) / 2f
                n * n * n
            } else 0f
            val alpha = if (moving) 0.34f + 0.66f * lit else 0.7f
            paint.alpha = (alpha * shown * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(c + x * r, c - y * r, radius * (1f + 0.5f * lit), paint)
        }
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}
