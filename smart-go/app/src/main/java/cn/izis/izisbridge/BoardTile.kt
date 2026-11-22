package cn.izis.izisbridge

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

internal class BoardTile(private val size: Int, color: Int, private val width: Int) : Drawable() {
    private val paint = Paint().apply { this.color = color; strokeWidth = 1f }
    override fun getIntrinsicWidth() = width
    override fun getIntrinsicHeight() = width
    override fun draw(canvas: Canvas) {
        val b = bounds
        for (i in 0 until size) {
            val dx = i * (b.width() - 1) / (size - 1) + .5f
            val dy = i * (b.height() - 1) / (size - 1) + .5f
            canvas.drawLine(b.left + dx, b.top.toFloat(), b.left + dx, b.bottom.toFloat(), paint)
            canvas.drawLine(b.left.toFloat(), b.top + dy, b.right.toFloat(), b.top + dy, paint)
        }
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Platform Drawable API")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
