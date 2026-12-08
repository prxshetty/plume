package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.sin

/** The Ask indicator: the same dot grid as the recording waveform. A static wave when idle; while a request
 * runs the columns arrive left to right and a travelling wave moves through them. Regenerating replays it. */
internal class DotWaveView(context: Context, private val animated: Boolean = false) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val baseSize = (if (animated) 26 else 20) * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DotStyle.ink(context)
        style = Paint.Style.FILL
    }
    private val radius = DotStyle.radius(density)

    private var phase = 0f
    /** How many columns are showing, left to right, when a request starts. */
    private var reveal = 1f
    private var wanted = false

    private val wave = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1200
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    private val appear = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 320
        interpolator = LinearInterpolator()
        addUpdateListener { reveal = it.animatedValue as Float; invalidate() }
    }

    /** Starts the wave. A second call while it is running does nothing. */
    fun running(on: Boolean) {
        if (!animated) return
        wanted = on
        if (!on) { reset(); return }
        if (wave.isRunning) return
        appear.start()
        wave.start()
    }

    /** Replays the wave for Regenerate, even if the previous one is still running. */
    fun restart() {
        if (!animated) return
        reset()
        wanted = true
        appear.start()
        wave.start()
    }

    private fun reset() {
        wanted = false
        wave.cancel(); appear.cancel()
        phase = 0f
        reveal = 1f
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(resolveSize(baseSize.toInt(), widthSpec), resolveSize(baseSize.toInt(), heightSpec))

    override fun onDraw(canvas: Canvas) {
        val columns = 5
        val rows = 7
        val stepX = width.toFloat() / columns
        val stepY = height.toFloat() / rows
        val moving = animated && (wave.isRunning || appear.isRunning)
        val t = if (moving) phase else 0f
        for (x in 0 until columns) {
            val shown = (reveal * columns - x).coerceIn(0f, 1f)
            if (shown <= 0f) continue
            for (y in 0 until rows) {
                val yy = y - (rows - 1) / 2f
                // Two waves crossing, so the shape keeps changing as it travels.
                val crest = if (moving) {
                    sin(x * 0.9f - t * TAU) * 1.8f + sin(x * 0.45f + t * TAU * 0.6f) * 0.9f
                } else {
                    sin(x * 0.9f) * 1.3f
                }
                val edge = (1f - abs(yy - crest) / 2.2f).coerceIn(0f, 1f)
                paint.alpha = ((DotStyle.ALPHA_FLOOR + DotStyle.ALPHA_RANGE * edge) * shown).toInt()
                    .coerceIn(0, 255)
                canvas.drawCircle((x + .5f) * stepX, (y + .5f) * stepY, radius, paint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val TAU = 6.2831853f
    }
}
