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
import kotlin.math.min

/** A keycap's face: one cached Path and its Paints, rebuilt only when the key's bounds change. [draw] allocates
 * nothing, so a pill can follow the key's real height without touching the touch target (the enclosing KeyCap).
 * An optional 1dp edge keeps pale keys distinct on pale panels; it is a palette token, not a user border. */
internal class KeyShapeDrawable(
    private val fill: Int,
    edge: Int?,
    private val style: KeyStyle,
    private val density: Float,
) : Drawable() {
    private val hasEdge = edge != null
    private val edgeWidth = if (hasEdge) density else 0f
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL; color = fill }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = edgeWidth
        if (hasEdge) color = edge!!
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
        val inset = edgeWidth / 2f
        val radius = (style.radius(width, height, density).coerceAtMost(min(width, height) / 2f) - inset)
            .coerceAtLeast(0f)
        path.reset()
        path.addRoundRect(RectF(inset, inset, width - inset, height - inset), radius, radius, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty()) return
        if (fill != Color.TRANSPARENT) canvas.drawPath(path, fillPaint)
        if (hasEdge) canvas.drawPath(path, edgePaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = Color.alpha(fill) * alpha / 255
        edgePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        fillPaint.colorFilter = filter; edgePaint.colorFilter = filter; invalidateSelf()
    }

    @Suppress("DEPRECATION") // Drawable still requires this; the opacity is genuinely translucent.
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The pressed and resting faces of one key. Built when the keyboard is built, never in onDraw. */
internal fun keyBackground(fill: Int, pressed: Int, paints: KeyPaints, density: Float): Drawable {
    val style = paints.style
    if (style.shape == KeyShape.Flat) return ColorDrawable(Color.TRANSPARENT)
    fun face(colour: Int) = KeyShapeDrawable(colour, paints.keyEdge, style, density)
    return StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), face(pressed))
        addState(intArrayOf(), face(fill))
    }
}
