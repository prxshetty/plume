package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The Ask mark, in the same dots as the recording waveform: the Hex logo as a dot grid when idle, and while a
 * request runs a shimmer travels across it. The logo is the same nested hexagons as the regular mark. */
internal class DotMarkView(context: Context, private val animated: Boolean = false) : View(context) {
    private companion object {
        const val TAU = 6.2831853f
        const val GRID = 11
        val OUTER = hexagon(1f)
        val OUTER_INNER = hexagon(0.76f)
        val CENTRE = hexagon(0.32f)

        fun hexagon(radius: Float): FloatArray {
            val points = FloatArray(12)
            for (k in 0 until 6) {
                val a = (PI / 2 + k * PI / 3).toFloat()
                points[k * 2] = cos(a) * radius
                points[k * 2 + 1] = sin(a) * radius
            }
            return points
        }

        fun inside(poly: FloatArray, x: Float, y: Float): Boolean {
            var hit = false
            var j = poly.size - 2
            var i = 0
            while (i < poly.size) {
                val xi = poly[i]; val yi = poly[i + 1]
                val xj = poly[j]; val yj = poly[j + 1]
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) hit = !hit
                j = i; i += 2
            }
            return hit
        }

        /** The grid points that fall on the mark: the outline ring or the filled centre. */
        val LIT: List<FloatArray> = buildList {
            val half = (GRID - 1) / 2f
            for (row in 0 until GRID) for (col in 0 until GRID) {
                val x = (col - half) / half * 1.05f
                val y = (row - half) / half * 1.05f
                if (inside(OUTER, x, y) && !inside(OUTER_INNER, x, y) || inside(CENTRE, x, y)) {
                    add(floatArrayOf(x, y))
                }
            }
        }
    }

    private val density = context.resources.displayMetrics.density
    private val baseSize = (if (animated) 26 else 20) * density
    private val radius = DotStyle.radius(density)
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
            canvas.drawCircle(c + x * r, c - y * r, radius * (1f + 0.4f * lit), paint)
        }
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}
