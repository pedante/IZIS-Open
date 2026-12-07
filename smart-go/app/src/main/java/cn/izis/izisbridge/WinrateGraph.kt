package cn.izis.izisbridge

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

internal class WinrateGraph(context: Context, private val line: Int, private val guide: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var samples: Map<Int, Double> = emptyMap()
    var move = 0

    override fun onDraw(canvas: Canvas) {
        val margin = 6f * resources.displayMetrics.density
        val left = margin * 6
        val w = (width - left - margin).coerceAtLeast(0f)
        val h = (height - 3 * margin).coerceAtLeast(0f)
        val end = maxOf(move, samples.keys.maxOrNull() ?: 0, 1)
        fun x(at: Int) = left + w * at / end
        fun y(probability: Double) = margin * 1.5f + h * (1 - probability).toFloat()
        paint.color = guide
        paint.strokeWidth = 1f
        paint.textSize = margin * 1.8f
        for (probability in listOf(0.0, .5, 1.0)) {
            val y = y(probability)
            canvas.drawText("${(probability * 100).toInt()}%", 0f, y - (paint.ascent() + paint.descent()) / 2, paint)
            canvas.drawLine(left, y, left + w, y, paint)
        }
        canvas.drawLine(x(move), y(1.0), x(move), y(0.0), paint)
        paint.color = line
        paint.strokeWidth = 2 * resources.displayMetrics.density
        for ((at, probability) in samples) {
            samples[at - 1]?.let { prior -> canvas.drawLine(x(at - 1), y(prior), x(at), y(probability), paint) }
            canvas.drawCircle(x(at), y(probability), if (at == move) margin * .7f else margin * .45f, paint)
        }
    }
}
