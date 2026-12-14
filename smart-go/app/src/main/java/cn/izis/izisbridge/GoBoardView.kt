package cn.izis.izisbridge

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

internal data class BoardDot(val point: Int, val color: Int, val rank: Int? = null, val hollow: Boolean = false, val label: String? = null, val highlighted: Boolean = false)

private const val BOARD_COLUMNS = "ABCDEFGHJKLMNOPQRSTUVWXYZ"

internal fun selectedIntersection(coordinate: String, size: Int): Int? {
    val value = coordinate.trim().uppercase(java.util.Locale.ROOT)
    val col = BOARD_COLUMNS.indexOf(value.firstOrNull() ?: ' ')
    val row = value.drop(1).toIntOrNull() ?: return null
    return if (col in 0 until size && row in 1..size) (row - 1) * size + col else null
}

class GoBoardView(context: Context) : View(context) {
    var size = 19
    var expected = IntArray(361)
    var physical: IntArray? = null
    var pendingMove: PhysicalMove? = null
    var analysisMarks: List<AnalysisMark> = emptyList()
    internal var region: List<Int>? = null
        set(value) { field = value; invalidate() }
    internal var reference: Int? = null
        set(value) { field = value; invalidate() }
    internal var dots: List<BoardDot> = emptyList()
    internal var sgfMarks: List<SgfMark> = emptyList()
    var territory = IntArray(0)
    var marked: Set<Int> = emptySet()
    var neutral: Set<Int> = emptySet()
    var captures: Set<Int> = emptySet()
    var lastMove: Int? = null
    var coordinates = false
    var onPoint: ((Int) -> Unit)? = null
        set(value) {
            field = value
            isClickable = value != null
            isFocusable = value != null
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stoneColors = arrayOf(
        intArrayOf(0xff474d52.toInt(), 0xff252b31.toInt(), 0xff11171b.toInt()),
        intArrayOf(Color.WHITE, 0xfff3f3ec.toInt(), 0xffc4c7bf.toInt()))
    private val stones by lazy {
        Array(2) { color ->
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                val brush = Paint(Paint.ANTI_ALIAS_FLAG)
                brush.color = 0xff9e774e.toInt()
                canvas.drawCircle(32.5f, 33.5f, 30f, brush)
                brush.shader = RadialGradient(22f, 18f, 45f, stoneColors[color],
                    floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
                canvas.drawCircle(32f, 31f, 30f, brush)
            }
        }
    }
    private val grain = Random(5).let { random -> FloatArray(54 * 2) { random.nextFloat() } }
    private var wood: Shader? = null
    private val side get() = min(width, height).toFloat()
    private val edge get() = side * (if (coordinates) .065f else if (size == 9) .075f else .045f)
    private val step get() = (side - 2 * edge) / (size - 1)
    private val left get() = (width - side) / 2f
    private val top get() = (height - side) / 2f
    private fun x(point: Int) = edge + point % size * step
    private fun y(point: Int) = edge + (size - 1 - point / size) * step

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val side = min(w, h).toFloat()
        wood = if (side > 0) LinearGradient(0f, 0f, side, side,
            intArrayOf(0xffe6bf8e.toInt(), 0xffe1b27d.toInt(), 0xffd2a16e.toInt()),
            floatArrayOf(0f, .47f, 1f), Shader.TileMode.CLAMP) else null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (side <= 0) return
        canvas.save()
        canvas.translate(left, top)
        paint.style = Paint.Style.FILL
        paint.shader = wood
        paint.color = Color.WHITE
        canvas.drawRoundRect(0f, 0f, side, side, min(13f, edge), min(13f, edge), paint)
        paint.shader = null
        paint.strokeWidth = 1f
        for (i in 1 until grain.size step 2) {
            val yy = grain[i - 1] * (side - 20f) + 10f
            paint.color = Color.argb((5 + grain[i] * 27).toInt(), 255, 239, 192)
            canvas.drawLine(6f, yy, side - 6f, yy + 1f, paint)
        }
        val end = side - edge
        paint.color = 0xff66513c.toInt()
        for (i in 0 until size) {
            val at = edge + step * i
            canvas.drawLine(edge, at, end, at, paint)
            canvas.drawLine(at, edge, at, end, paint)
        }
        if (coordinates) {
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textSize = min(edge * .58f, step * .68f)
            val baseline = -(paint.ascent() + paint.descent()) / 2
            for (i in 0 until size) {
                val at = edge + step * i
                canvas.drawText("ABCDEFGHJKLMNOPQRSTUVWXYZ"[i].toString(), at, edge / 2 + baseline, paint)
                canvas.drawText((size - i).toString(), edge / 2, at + baseline, paint)
            }
        }
        val star = if (size == 9) 2 else 3
        for (row in listOf(star, size / 2, size - 1 - star)) {
            for (col in listOf(star, size / 2, size - 1 - star)) {
                if (size == 19 || (row == size / 2) == (col == size / 2)) {
                    canvas.drawCircle(x(row * size + col), y(row * size + col), min(2.4f, step * .18f), paint)
                }
            }
        }
        for (mark in analysisMarks) {
            val weight = mark.weight.coerceIn(0.0, 1.0)
            val a = (52 + weight * 172).toInt()
            val black = mark.rgb and 255 == 0
            paint.color = if (black) Color.argb(a, 25, 102, 63) else Color.argb(a, 255, 252, 231)
            val x = x(mark.point); val y = y(mark.point); val r = step * (.16f + .21f * weight.toFloat())
            canvas.drawCircle(x, y, r, paint)
            if (!black) ring(canvas, x, y, r, Color.argb(a, 101, 77, 52), 1f)
        }
        for ((point, owner) in territory.withIndex()) {
            if (owner == 0 || expected[point] != 0) continue
            val radius = step * .17f
            val x = x(point); val y = y(point)
            paint.color = 0xff292722.toInt()
            canvas.drawRect(x - radius, y - radius, x + radius, y + radius, paint)
            if (owner == 2) {
                val inner = radius * .72f
                paint.color = Color.WHITE
                canvas.drawRect(x - inner, y - inner, x + inner, y + inner, paint)
            }
        }
        val r = step * .46f
        val bounds = RectF()
        for (p in 0 until size * size) {
            val x = x(p); val y = y(p)
            val accepted = expected.getOrElse(p) { 0 }
            val actual = physical?.getOrNull(p) ?: accepted
            val wanted = if (p == pendingMove?.point || actual == 0 && pendingMove?.prisoners?.contains(p) == true) actual else accepted
            if (actual in 1..2) {
                paint.color = Color.WHITE
                if (wanted == 0) paint.alpha = 105
                paint.style = Paint.Style.FILL
                bounds.set(x - r, y - r, x + r, y + r)
                canvas.drawBitmap(stones[actual - 1], null, bounds, paint)
            }
            if (actual == 0 && wanted != 0) ring(canvas, x, y, r, if (wanted == 1) 0xff252b31.toInt() else Color.WHITE, 2f)
            if (actual != wanted && actual != 0) ring(canvas, x, y, r, 0xffa34836.toInt(), 2f)
            if ((p in captures && actual != 0 && wanted == 0) || p in marked) {
                paint.color = 0xffa34836.toInt()
                paint.strokeWidth = 2f
                val cross = step * .16f
                canvas.drawLine(x - cross, y - cross, x + cross, y + cross, paint)
                canvas.drawLine(x - cross, y + cross, x + cross, y - cross, paint)
            }
            if (p in neutral) {
                paint.color = 0xff536e73.toInt()
                paint.strokeWidth = 2f
                canvas.drawLine(x - step * .2f, y, x + step * .2f, y, paint)
            }
            if (p == lastMove && actual == wanted && actual != 0) {
                ring(canvas, x, y, step * .15f, if (actual == 1) Color.WHITE else Color.DKGRAY, 1.5f)
            }
        }
        for (dot in dots) {
            val x = x(dot.point); val y = y(dot.point)
            if (dot.hollow) ring(canvas, x, y, r, dot.color, 2f)
            else {
                paint.style = Paint.Style.FILL
                paint.color = dot.color
                canvas.drawCircle(x, y, r, paint)
                ring(canvas, x, y, r, Color.WHITE, 1f)
                if (dot.highlighted) ring(canvas, x, y, r + 2f, Color.BLACK, 2f)
                (dot.label ?: dot.rank?.toString())?.let {
                    paint.color = Color.WHITE
                    paint.textSize = min(step * .53f, 21f)
                    paint.textAlign = Paint.Align.CENTER
                    paint.typeface = Typeface.DEFAULT_BOLD
                    canvas.drawText(it, x, y - (paint.ascent() + paint.descent()) / 2, paint)
                }
            }
        }
        region?.let { (left, right, bottom, top) ->
            val start = top * size + left
            val end = bottom * size + right
            val margin = step * .45f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = 0xff075b89.toInt()
            canvas.drawRect(x(start) - margin, y(start) - margin, x(end) + margin, y(end) + margin, paint)
        }
        drawSgfMarks(canvas)
        reference?.let {
            ring(canvas, x(it), y(it), step * .56f, Color.BLACK, 6f)
            ring(canvas, x(it), y(it), step * .56f, Color.YELLOW, 3f)
        }
        canvas.restore()
    }

    private fun drawSgfMarks(canvas: Canvas) {
        val r = step * .25f
        for (mark in sgfMarks) {
            val x = x(mark.point); val y = y(mark.point)
            val onBlack = (physical?.getOrNull(mark.point) ?: expected.getOrNull(mark.point)) == 1
            paint.color = if (onBlack) Color.WHITE else Color.BLACK
            paint.strokeWidth = maxOf(1.5f, step * .07f)
            paint.style = Paint.Style.STROKE
            when (mark.kind) {
                "TR" -> {
                    val triangle = android.graphics.Path().apply {
                        moveTo(x, y - r); lineTo(x - r, y + r); lineTo(x + r, y + r); close()
                    }
                    canvas.drawPath(triangle, paint)
                }
                "CR" -> canvas.drawCircle(x, y, r, paint)
                "MA" -> {
                    canvas.drawLine(x - r, y - r, x + r, y + r, paint)
                    canvas.drawLine(x - r, y + r, x + r, y - r, paint)
                }
                "SQ", "SL", "TB", "TW", "DD" -> {
                    if (mark.kind != "SQ") paint.style = Paint.Style.FILL
                    if (mark.kind == "TB") paint.color = Color.BLACK
                    if (mark.kind == "TW") paint.color = Color.WHITE
                    if (mark.kind == "DD") paint.color = 0x708a7258
                    canvas.drawRect(x - r, y - r, x + r, y + r, paint)
                }
                "LB" -> {
                    paint.style = Paint.Style.FILL
                    paint.textSize = min(step * .58f, 22f)
                    paint.textAlign = Paint.Align.CENTER
                    paint.typeface = Typeface.DEFAULT_BOLD
                    canvas.drawText(mark.text, x, y - (paint.ascent() + paint.descent()) / 2, paint)
                }
                "LN", "AR" -> {
                    val end = mark.end ?: continue
                    val toX = x(end); val toY = y(end)
                    canvas.drawLine(x, y, toX, toY, paint)
                    if (mark.kind == "AR" && end != mark.point) {
                        val angle = kotlin.math.atan2(toY - y, toX - x)
                        for (offset in listOf(-.5f, .5f)) {
                            canvas.drawLine(toX, toY, toX - r * kotlin.math.cos(angle + offset),
                                toY - r * kotlin.math.sin(angle + offset), paint)
                        }
                    }
                }
            }
        }
        paint.style = Paint.Style.FILL
    }

    private fun ring(canvas: Canvas, x: Float, y: Float, r: Float, color: Int, width: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.color = color
        canvas.drawCircle(x, y, r, paint)
        paint.style = Paint.Style.FILL
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = onPoint ?: return super.onTouchEvent(event)
        if (event.action == MotionEvent.ACTION_UP && step > 0f) {
            val x = ((event.x - left - edge) / step).roundToInt()
            val y = size - 1 - ((event.y - top - edge) / step).roundToInt()
            if (x in 0 until size && y in 0 until size) {
                action(y * size + x)
                super.performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        val select = onPoint ?: return false
        val columns = BOARD_COLUMNS.take(size)
        val input = android.widget.EditText(context).apply {
            isSingleLine = true
            hint = context.getString(R.string.coordinate_e_g_a)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        val dialog = android.app.AlertDialog.Builder(context).setTitle(context.getString(R.string.select_intersection))
            .setView(input).setNegativeButton(context.getString(R.string.cancel), null).setPositiveButton(context.getString(R.string.select), null).create()
        input.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        val selectButton = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
        selectButton.setOnClickListener {
            val point = selectedIntersection(input.text.toString(), size)
            if (point == null) input.error = context.getString(R.string.use_a_through_skip_i, columns.last(), size)
            else {
                dialog.dismiss()
                select(point)
            }
        }
        input.setOnEditorActionListener { _, action, _ ->
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            selectButton.performClick()
            true
        }
        return true
    }
}
