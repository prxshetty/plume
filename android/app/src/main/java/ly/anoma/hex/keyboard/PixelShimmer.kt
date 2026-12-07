package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.abs

/** A small pixel shimmer for Ask while it is working: a grid of squares with a diagonal wave of light.
 * Procedural, so it needs no asset and stays crisp at any density. */
internal class PixelShimmer(context: Context) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val size = (20 * density).toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(ly.anoma.hex.R.color.ink)
        style = Paint.Style.FILL
    }
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 900
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    fun running(on: Boolean) {
        if (on) {
            if (!animator.isRunning) animator.start()
        } else animator.cancel()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(resolveSize(size, widthSpec), resolveSize(size, heightSpec))

    override fun onDraw(canvas: Canvas) {
        val cells = 5
        val pitch = width.toFloat() / cells
        val side = pitch * 0.58f
        val radius = pitch * 0.18f
        for (x in 0 until cells) {
            for (y in 0 until cells) {
                val place = (x + y).toFloat() / (2 * (cells - 1))
                val wave = (1f - abs(phase - place) * 3f).coerceIn(0f, 1f)
                paint.alpha = (40 + 215 * wave).toInt()
                val cx = x * pitch + (pitch - side) / 2
                val cy = y * pitch + (pitch - side) / 2
                canvas.drawRoundRect(cx, cy, cx + side, cy + side, radius, radius, paint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}
