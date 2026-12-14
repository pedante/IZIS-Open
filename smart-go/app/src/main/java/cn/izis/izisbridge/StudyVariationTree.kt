package cn.izis.izisbridge

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper

internal class VariationCell(val node: StudyNode, val parent: VariationCell?, val row: Int, val column: Int,
                             val move: Int, val color: Int, val id: Int)

internal class VariationLayout(val rows: List<List<VariationCell>>, val cells: List<VariationCell>,
                               val selected: VariationCell, val hasVariation: Boolean) {
    val columns = rows.maxOf { it.last().column } + 1
    val forks = cells.filter { it.parent != null && it.parent.row != it.row }
}

internal fun variationLayout(root: StudyNode, current: StudyNode, concealFuture: Boolean): VariationLayout {
    val known = if (concealFuture) current.ancestors().toSet() else emptySet()
    val rows = mutableListOf(mutableListOf<VariationCell>())
    val cells = mutableListOf<VariationCell>()
    val pending = java.util.ArrayDeque<Pair<StudyNode, VariationCell?>>()
    pending.push(root to null)
    var personal = false
    while (pending.isNotEmpty()) {
        val (node, parent) = pending.pop()
        val personalMove = node.properties.containsKey(PERSONAL)
        if (concealFuture && node !in known && !personalMove) continue
        personal = personal || personalMove
        val row = if (parent == null || rows[parent.row].last() === parent) parent?.row ?: 0 else {
            rows.add(mutableListOf())
            rows.lastIndex
        }
        val color = when {
            node.properties.containsKey("B") -> 1
            node.properties.containsKey("W") -> 2
            else -> 0
        }
        val cell = VariationCell(node, parent, row, (parent?.column ?: -1) + 1,
            (parent?.move ?: 0) + (if (color == 0) 0 else 1), color, cells.size)
        cells.add(cell)
        rows[row].add(cell)
        node.children.asReversed().forEach { pending.push(it to cell) }
    }
    return VariationLayout(rows, cells, cells.first { it.node === current }, rows.size > 1 || personal)
}

internal class StudyVariationTree(activity: MainActivity, review: StudyReview, layout: VariationLayout,
                                  select: ((StudyNode) -> Unit)?) : FrameLayout(activity) {
    private val cellSize = activity.dp(48).coerceAtLeast(1)

    init {
        val graph = Graph(activity, review, layout, select)
        val horizontal = HorizontalScrollView(activity).apply {
            isFillViewport = true
            addView(graph, LayoutParams(layout.columns * cellSize, layout.rows.size * cellSize))
        }
        val vertical = object : ScrollView(activity) {
            override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN && (canScrollVertically(1) || canScrollVertically(-1))) {
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                return super.onInterceptTouchEvent(event)
            }
        }.apply { addView(horizontal, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
        addView(vertical, LayoutParams(LayoutParams.MATCH_PARENT, cellSize * layout.rows.size.coerceAtMost(3)))
        post {
            horizontal.scrollTo(layout.selected.column * cellSize - (horizontal.width - cellSize) / 2, 0)
            vertical.scrollTo(0, layout.selected.row * cellSize - cellSize)
        }
    }

    private inner class Graph(activity: MainActivity, private val review: StudyReview, private val layout: VariationLayout,
                              private val select: ((StudyNode) -> Unit)?) : View(activity) {
        private val palette = activity.palette
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = activity.dp(12).toFloat() }
        private val center = cellSize / 2f
        private val radius = cellSize * .32f
        private val clip = Rect()
        private fun x(cell: VariationCell) = cell.column * cellSize + center
        private fun y(cell: VariationCell) = cell.row * cellSize + center

        private fun at(x: Float, y: Float): VariationCell? {
            if (x < 0 || y < 0) return null
            val row = layout.rows.getOrNull((y / cellSize).toInt()) ?: return null
            val column = (x / cellSize).toInt()
            return row.getOrNull(column - row.first().column)
        }

        private fun visible(bounds: Rect): Sequence<VariationCell> = sequence {
            val firstColumn = (bounds.left / cellSize).coerceAtLeast(0)
            val lastColumn = (bounds.right / cellSize).coerceAtMost(layout.columns - 1)
            val firstRow = (bounds.top / cellSize).coerceAtLeast(0)
            val lastRow = (bounds.bottom / cellSize).coerceAtMost(layout.rows.lastIndex)
            for (row in firstRow..lastRow) {
                val line = layout.rows[row]
                val offset = line.first().column
                for (at in (firstColumn - offset).coerceAtLeast(0)..(lastColumn - offset).coerceAtMost(line.lastIndex)) {
                    yield(line[at])
                }
            }
        }

        private val accessibility = object : ExploreByTouchHelper(this) {
            override fun getVirtualViewAt(x: Float, y: Float) = at(x, y)?.id ?: INVALID_ID
            override fun getVisibleVirtualViews(ids: MutableList<Int>) {
                if (getLocalVisibleRect(clip)) visible(clip).forEach { ids.add(it.id) }
            }
            override fun onPopulateNodeForVirtualView(id: Int, info: AccessibilityNodeInfoCompat) {
                val cell = layout.cells[id]
                val move = if (cell.color == 0) null else runCatching { review.game.move(cell.node) }.getOrNull()
                info.contentDescription = when {
                    cell.parent == null && move == null -> context.getString(R.string.start_position)
                    move == null -> context.getString(R.string.setup_move, cell.move)
                    else -> context.getString(R.string.variation_move, cell.move, context.getString(if (move.color == 1) R.string.black_detail else R.string.white_detail), review.game.coordinate(move.point))
                }
                val left = cell.column * cellSize
                val top = cell.row * cellSize
                info.setBoundsInParent(Rect(left, top, left + cellSize, top + cellSize))
                info.isSelected = cell === layout.selected
                info.isClickable = select != null
                if (select != null) info.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            }
            override fun onPerformActionForVirtualView(id: Int, action: Int, args: android.os.Bundle?): Boolean {
                if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || select == null) return false
                sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED)
                select.invoke(layout.cells[id].node)
                return true
            }
        }

        init {
            ViewCompat.setAccessibilityDelegate(this, accessibility)
            isClickable = select != null
        }

        override fun dispatchHoverEvent(event: MotionEvent) = accessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)
        override fun dispatchKeyEvent(event: android.view.KeyEvent) = accessibility.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
        override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
            super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
            accessibility.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (select == null) return false
            if (event.action == MotionEvent.ACTION_UP) {
                val cell = at(event.x, event.y) ?: return false
                performClick()
                select.invoke(cell.node)
            }
            return true
        }

        override fun performClick(): Boolean { super.performClick(); return true }

        override fun onDraw(canvas: Canvas) {
            canvas.getClipBounds(clip)
            paint.color = palette.muted
            paint.strokeWidth = 2f
            for (cell in layout.forks) {
                val parent = requireNotNull(cell.parent)
                val bend = x(cell) - center
                if (bend < clip.left - cellSize || bend > clip.right + cellSize || y(cell) < clip.top || y(parent) > clip.bottom) continue
                canvas.drawLine(x(parent), y(parent), bend, y(parent), paint)
                canvas.drawLine(bend, y(parent), bend, y(cell), paint)
                canvas.drawLine(bend, y(cell), x(cell), y(cell), paint)
            }
            for (cell in visible(clip)) {
                val parent = cell.parent
                if (parent != null && parent.row == cell.row) canvas.drawLine(x(parent), y(cell), x(cell), y(cell), paint)
            }
            for (cell in visible(clip)) {
                if (cell === layout.selected) {
                    paint.color = palette.jade
                    canvas.drawCircle(x(cell), y(cell), radius + cellSize * .075f, paint)
                }
                paint.color = when (cell.color) { 1 -> 0xff252b31.toInt(); 2 -> 0xfff3f3ec.toInt(); else -> palette.surface }
                canvas.drawCircle(x(cell), y(cell), radius, paint)
                paint.color = when (cell.color) { 1 -> Color.WHITE; 2 -> 0xff252b31.toInt(); else -> palette.text }
                val label = if (cell.color != 0 || cell.parent == null) cell.move.toString() else "·"
                canvas.drawText(label, x(cell), y(cell) - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
    }
}
