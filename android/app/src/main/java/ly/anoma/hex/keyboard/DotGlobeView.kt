package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The Ask globe, drawn in the same dots as the recording waveform. It is a static dotted sphere when idle;
 * while a request runs the sphere turns and a soft band of light sweeps from pole to pole. */
internal class DotGlobeView(context: Context, private val animated: Boolean = false) : View(context) {
    private companion object {
        const val TAU = 6.2831853f
        const val TILT = 0.30f
        val CP = cos(TILT).toFloat()
        val SP = sin(TILT).toFloat()
        const val COUNT = 72
        /** Unit points spread evenly over the sphere by the golden-angle spiral. */
        val DOTS: List<FloatArray> = buildList {
            val golden = 2.3999632f
            repeat(COUNT) { i ->
                val y = 1 - (i + 0.5f) / COUNT * 2
                val ring = sqrt(1 - y * y)
                val a = i * golden
                add(floatArrayOf(cos(a) * ring, y, sin(a) * ring))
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
    /** Fades the globe in when a request starts, so it does not pop mid-animation. */
    private var presence = 1f

    private val turn = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    private val fade = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 260
        interpolator = LinearInterpolator()
        addUpdateListener { presence = it.animatedValue as Float; invalidate() }
    }

    /** Starts the turn-and-sweep. A second call while it is running does nothing. */
    fun running(on: Boolean) {
        if (!animated) return
        if (!on) { reset(); return }
        if (turn.isRunning) return
        fade.start()
        turn.start()
    }

    /** Replays the animation for Regenerate, even if the previous one is still running. */
    fun restart() {
        if (!animated) return
        reset()
        fade.start()
        turn.start()
    }

    private fun reset() {
        turn.cancel()
        fade.cancel()
        phase = 0f
        presence = 1f
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(resolveSize(baseSize.toInt(), widthSpec), resolveSize(baseSize.toInt(), heightSpec))

    override fun onDraw(canvas: Canvas) {
        val moving = animated && (turn.isRunning || fade.isRunning)
        val yaw = if (moving) phase * TAU else 0.4f
        val cyw = cos(yaw).toFloat()
        val syw = sin(yaw).toFloat()
        val c = minOf(width, height) / 2f
        val r = c * 0.80f
        // The light band starts at the top pole and sweeps down, easing through the equator.
        val band = if (moving) -cos(phase * TAU) else 0f
        val shown = if (moving) presence else 1f
        for (dot in DOTS) {
            val x1 = dot[0] * cyw + dot[2] * syw
            val z1 = -dot[0] * syw + dot[2] * cyw
            val y2 = dot[1] * CP - z1 * SP
            val z2 = dot[1] * SP + z1 * CP
            val f = 2.8f / (2.8f - z2)
            val depth = (z2 + 1f) / 2f
            val lit = (1f - abs(y2 - band) / 0.55f).coerceIn(0f, 1f)
            val glow = lit * lit * (3f - 2f * lit)
            val alpha = (0.10f + 0.42f * depth * depth + 0.80f * glow * (0.4f + 0.6f * depth)) * shown
            paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(c + x1 * r * f, c - y2 * r * f, radius, paint)
        }
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}
