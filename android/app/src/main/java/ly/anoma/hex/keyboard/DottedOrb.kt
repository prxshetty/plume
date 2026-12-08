package ly.anoma.hex.keyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** The dotted globe used for Ask: a full static sphere when idle, and on a request a brief fade, a top-down
 * assembly, then a light arc travelling around it. Regenerating replays the whole sequence. */
internal class DottedOrb(context: Context, private val animated: Boolean = false) : View(context) {
    private data class Dot(val x: Float, val y: Float, val z: Float, val u: Float)

    private companion object {
        const val RINGS = 10
        const val TAU = 6.2831853f
        const val TILT = 0.35
        val CP = cos(TILT).toFloat()
        val SP = sin(TILT).toFloat()
        val DOTS: List<Dot> = buildList {
            repeat(RINGS) { k ->
                val y = 1 - ((k + 0.5f) / RINGS) * 2
                val ring = sqrt(1 - y * y)
                val count = maxOf(4, round(17 * ring).toInt())
                repeat(count) { j ->
                    val a = (j.toFloat() / count) * TAU + k * 0.35f
                    add(Dot(cos(a) * ring, y, sin(a) * ring, (1 - y) / 2))
                }
            }
        }
    }

    private val density = context.resources.displayMetrics.density
    private val baseSize = (if (animated) 26 else 20) * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DotStyle.ink(context)
        style = Paint.Style.FILL
    }

    /** 1 while idle; driven 1 → 0 → 1 when a request starts. */
    private var growth = 1f
    private var phase = 0f
    private var wanted = false

    private val fade = ValueAnimator.ofFloat(1f, 0f).apply {
        duration = 100
        interpolator = LinearInterpolator()
        addUpdateListener { growth = it.animatedValue as Float; invalidate() }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                // cancel() also calls this; only the still-wanted case assembles.
                if (wanted) { grow.start(); arc.start() }
            }
        })
    }
    private val grow = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 500
        interpolator = LinearInterpolator()
        addUpdateListener { growth = it.animatedValue as Float; invalidate() }
    }
    private val arc = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500
        startDelay = 300
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    /** Starts the assemble-and-shimmer sequence. A second call while it is running does nothing. */
    fun running(on: Boolean) {
        if (!animated) return
        wanted = on
        if (!on) { reset(); return }
        if (fade.isRunning || grow.isRunning || arc.isRunning) return
        fade.setFloatValues(growth, 0f)
        fade.start()
    }

    /** Replays the sequence for Regenerate, even if the previous one is still running. */
    fun restart() {
        if (!animated) return
        reset()
        wanted = true
        fade.setFloatValues(1f, 0f)
        fade.start()
    }

    private fun reset() {
        wanted = false
        fade.cancel(); grow.cancel(); arc.cancel()
        growth = 1f
        phase = 0f
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(resolveSize(baseSize.toInt(), widthSpec), resolveSize(baseSize.toInt(), heightSpec))

    override fun onDraw(canvas: Canvas) {
        val spinning = animated && (grow.isRunning || arc.isRunning)
        val yaw = if (spinning) phase * TAU else 0.35f
        val cyw = cos(yaw).toFloat()
        val syw = sin(yaw).toFloat()
        val c = minOf(width, height) / 2f
        val r = c * 0.82f
        val head = (phase * DOTS.size).toInt()
        // Thin dots on a 24 dp sphere: larger ones merge into a solid disc and hide the motion.
        val radiusBase = DotStyle.radius(density) * (c / 20f)
        for ((index, dot) in DOTS.withIndex()) {
            // Top dots appear first, bottom last; the eased value is applied once, here.
            val ki = (growth * 2.5f - 1.5f * dot.u).coerceIn(0f, 1f)
            if (ki <= 0.001f) continue
            val shown = DotStyle.ease(ki)
            val x1 = dot.x * cyw + dot.z * syw
            val z1 = -dot.x * syw + dot.z * cyw
            val y2 = dot.y * CP - z1 * SP
            val z2 = dot.y * SP + z1 * CP
            val f = 2.8f / (2.8f - z2)
            val depth = (z2 + 1f) / 2f
            var alpha = 0.10f + 0.52f * depth * depth
            if (animated && spinning) {
                var d = abs(index - head)
                if (d > DOTS.size - d) d = DOTS.size - d
                val lit = (1f - d / 9f).coerceIn(0f, 1f)
                alpha = 0.08f + 0.4f * depth * depth + 0.95f * lit * lit
            }
            paint.alpha = (alpha * shown * 255).toInt().coerceIn(0, 255)
            val radius = radiusBase * (0.7f + 0.5f * depth) * f * (0.4f + 0.6f * shown)
            canvas.drawCircle(c + x1 * r * f, c - y2 * r * f, radius, paint)
        }
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}
