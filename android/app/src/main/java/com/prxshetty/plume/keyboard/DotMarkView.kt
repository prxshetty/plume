package com.prxshetty.plume.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** The Ask mark, in the same dots as the recording waveform: the Plume logo (a rounded diamond ring around
 * a diamond hole) laid out as curved dot contours. Static when idle; while a request runs a shimmer travels
 * across the dots. */
internal class DotMarkView(context: Context, private val animated: Boolean = false) : View(context) {
    private companion object {
        const val TAU = 6.2831853f
        /** The logo's superellipse: below 2 it is a rounded diamond. */
        const val OUTER_N = 1.2f
        /** The diamond hole, as a Manhattan radius from the centre. */
        const val HOLE = 0.42f
        /** The dot radius, as a share of the waveform's. */
        const val FILL = 0.62f
        val RINGS = floatArrayOf(1f, 0.8f, 0.6f)
        val COUNTS = intArrayOf(40, 30, 20)
        const val HOLE_COUNT = 18

        /** The dots of the mark: curved contours between the outline and the hole, so the edges stay round. */
        val DOTS: List<FloatArray> = buildList {
            for (k in RINGS.indices) {
                val count = COUNTS[k]
                repeat(count) { i ->
                    val a = i.toFloat() / count * TAU
                    val ct = cos(a)
                    val st = sin(a)
                    val r = RINGS[k] / (abs(ct).pow(OUTER_N) + abs(st).pow(OUTER_N)).pow(1f / OUTER_N)
                    add(floatArrayOf(ct * r, st * r))
                }
            }
            repeat(HOLE_COUNT) { i ->
                val a = i.toFloat() / HOLE_COUNT * TAU
                val ct = cos(a)
                val st = sin(a)
                val r = HOLE / (abs(ct) + abs(st))
                add(floatArrayOf(ct * r, st * r))
            }
        }
    }

    private val density = context.resources.displayMetrics.density
    private val baseSize = (if (animated) 26 else 20) * density
    private val radius = DotStyle.radius(density) * FILL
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
        val r = c * 0.9f
        val shown = if (moving) presence else 1f
        val t = if (moving) phase else 0f
        for (dot in DOTS) {
            val x = dot[0]
            val y = dot[1]
            val lit = if (moving) {
                val wave = sin((x * 1.3f + y * 0.7f) * 2.1f - t * TAU)
                val n = (wave + 1f) / 2f
                n * n * n
            } else 0f
            val alpha = if (moving) 0.34f + 0.66f * lit else 0.7f
            paint.alpha = (alpha * shown * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(c + x * r, c - y * r, radius * (1f + 0.4f * lit), paint)
        }
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}
