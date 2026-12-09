package com.prxshetty.plume.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import kotlin.math.max
import kotlin.math.min

/** A keycap's face: one cached Path and two Paints, rebuilt only when the key's bounds change. [draw] allocates
 * nothing, so a pill can follow the key's real height without touching the touch target (the enclosing KeyCap). */
internal class KeyShapeDrawable(
    private val fill: Int,
    border: Int?,
    private val strokeWidth: Float,
    private val style: KeyStyle,
    private val density: Float,
) : Drawable() {
    private val hasBorder = border != null
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL; color = fill }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        this.strokeWidth = strokeWidth
        if (hasBorder) color = border!!
    }
    private val path = Path()
    private var drawnWidth = -1
    private var drawnHeight = -1

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val width = bounds.width()
        val height = bounds.height()
        if (width == drawnWidth && height == drawnHeight) return
        drawnWidth = width; drawnHeight = height
        val inset = if (hasBorder && strokeWidth > 0f) strokeWidth / 2f else 0f
        val radius = max(0f, style.radius(width, height, density).coerceAtMost(min(width, height) / 2f) - inset)
        path.reset()
        path.addRoundRect(RectF(inset, inset, width - inset, height - inset), radius, radius, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty()) return
        if (fill != Color.TRANSPARENT) canvas.drawPath(path, fillPaint)
        if (hasBorder && strokeWidth > 0f) canvas.drawPath(path, strokePaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = Color.alpha(fill) * alpha / 255
        strokePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        fillPaint.colorFilter = filter; strokePaint.colorFilter = filter; invalidateSelf()
    }

    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The pressed and resting faces of one key. Built when the keyboard is built, never in onDraw. */
internal fun keyBackground(fill: Int, pressed: Int, paints: KeyPaints, density: Float): Drawable {
    val style = paints.style
    if (style.shape == KeyShape.Flat) return ColorDrawable(Color.TRANSPARENT)
    val border = if (style.border) paints.border else null
    val width = if (style.border) style.borderDp * density else 0f
    fun face(colour: Int) = KeyShapeDrawable(colour, border, width, style, density)
    return StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), face(pressed))
        addState(intArrayOf(), face(fill))
    }
}
