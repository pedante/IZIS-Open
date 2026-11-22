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
        val w = (width - 2 * margin).coerceAtLeast(0f)
        val h = (height - 2 * margin).coerceAtLeast(0f)
        val end = maxOf(move, samples.keys.maxOrNull() ?: 0, 1)
        fun x(at: Int) = margin + w * at / end
        fun y(probability: Double) = margin + h * (1 - probability).toFloat()
        paint.color = guide
        paint.strokeWidth = 1f
        canvas.drawLine(margin, y(.5), margin + w, y(.5), paint)
        canvas.drawLine(x(move), margin, x(move), margin + h, paint)
        paint.color = line
        paint.strokeWidth = 2 * resources.displayMetrics.density
        for ((at, probability) in samples) {
            samples[at - 1]?.let { prior -> canvas.drawLine(x(at - 1), y(prior), x(at), y(probability), paint) }
            canvas.drawCircle(x(at), y(probability), if (at == move) margin * .7f else margin * .45f, paint)
        }
    }
}
