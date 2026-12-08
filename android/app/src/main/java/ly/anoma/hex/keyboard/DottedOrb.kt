package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** The dotted globe used for Ask: static as the strip's icon, animated while a request runs.
 * Points are a Fibonacci-like ring layout projected with a slight tilt, so it reads as a sphere. */
internal class DottedOrb(context: Context, private val animated: Boolean = false) : View(context) {
    private data class Dot(val x: Float, val y: Float, val z: Float, val seed: Float)

    private companion object {
        const val RINGS = 10
        const val TAU = 6.2831853f
        const val TILT = 0.35
        val CP = cos(TILT).toFloat()
        val SP = sin(TILT).toFloat()
        val DOTS: List<Dot> = buildList {
            var seed = 7L
            fun random(): Float {
                seed = (seed * 6364136223846793005L + 1442695040888963407L)
                return ((seed ushr 33) and 0xffffff).toFloat() / 0xffffff
            }
            repeat(RINGS) { k ->
                val y = 1 - ((k + 0.5f) / RINGS) * 2
                val ring = sqrt(1 - y * y)
                val count = maxOf(4, round(17 * ring).toInt())
                repeat(count) { j ->
                    val a = (j.toFloat() / count) * TAU + k * 0.35f
                    add(Dot(cos(a) * ring, y, sin(a) * ring, random() * TAU))
                }
            }
        }
    }

    private val density = context.resources.displayMetrics.density
    private val baseSize = (if (animated) 26 else 20) * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(ly.anoma.hex.R.color.ink)
        style = Paint.Style.FILL
    }
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    fun running(on: Boolean) {
        if (!animated) return
        if (on) { if (!animator.isRunning) animator.start() } else animator.cancel()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(resolveSize(baseSize.toInt(), widthSpec), resolveSize(baseSize.toInt(), heightSpec))

    override fun onDraw(canvas: Canvas) {
        val yaw = if (animated) phase * TAU else 0.35f
        val cyw = cos(yaw).toFloat()
        val syw = sin(yaw).toFloat()
        val c = minOf(width, height) / 2f
        val r = c * 0.82f
        val head = (phase * DOTS.size).toInt()
        for ((index, dot) in DOTS.withIndex()) {
            val x1 = dot.x * cyw + dot.z * syw
            val z1 = -dot.x * syw + dot.z * cyw
            val y2 = dot.y * CP - z1 * SP
            val z2 = dot.y * SP + z1 * CP
            val f = 2.8f / (2.8f - z2)
            val depth = (z2 + 1f) / 2f
            var alpha = 0.10f + 0.52f * depth * depth
            if (animated) {
                // A short bright arc moves around the sphere, against the dim body, so the motion is visible.
                var d = abs(index - head)
                if (d > DOTS.size - d) d = DOTS.size - d
                val lit = (1f - d / 9f).coerceIn(0f, 1f)
                alpha = 0.08f + 0.4f * depth * depth + 0.95f * lit * lit
            }
            paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
            val radius = (0.42f + 0.38f * depth) * f * (c / 16f)
            canvas.drawCircle(c + x1 * r * f, c - y2 * r * f, radius, paint)
        }
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}
