package com.moxin1044.anyssh.terminal

/**
 * 终端屏幕缓冲区。
 * 维护可见区域 + 滚动历史，每个单元格带颜色与样式属性。
 */
class TerminalBuffer(
    var rows: Int,
    var cols: Int,
    val scrollbackLimit: Int = 4000
) {
    /** 单元格：字符 + 前景/背景颜色索引 + 样式 */
    class Cell(
        var char: Char = ' ',
        var fg: Int = 7,
        var bg: Int = 0,
        var bold: Boolean = false,
        var dim: Boolean = false,
        var underline: Boolean = false
    ) {
        fun reset() {
            char = ' '; fg = 7; bg = 0; bold = false; dim = false; underline = false
        }
        fun setFrom(o: Cell) {
            char = o.char; fg = o.fg; bg = o.bg; bold = o.bold; dim = o.dim; underline = o.underline
        }
    }

    // 滚动历史行（每一行是 Cell 数组）
    private val history: ArrayDeque<Array<Cell>> = ArrayDeque()

    // 可见屏幕：rows × cols
    private var screen: Array<Array<Cell>> = Array(rows) { newRow() }

    private fun newRow(): Array<Cell> = Array(cols) { Cell() }

    fun getCell(row: Int, col: Int): Cell? {
        if (row < 0 || row >= rows || col < 0 || col >= cols) return null
        return screen[row][col]
    }

    /** 在指定位置写入字符（不处理换行，由 parser 负责光标移动） */
    fun putChar(c: Char, row: Int, col: Int, fg: Int, bg: Int, bold: Boolean, dim: Boolean, underline: Boolean) {
        if (row < 0 || row >= rows || col < 0 || col >= cols) return
        val cell = screen[row][col]
        cell.char = c
        cell.fg = fg
        cell.bg = bg
        cell.bold = bold
        cell.dim = dim
        cell.underline = underline
    }

    /** 清行：mode 0=光标及之后, 1=光标之前, 2=整行 */
    fun clearLine(row: Int, fromCol: Int, mode: Int) {
        if (row < 0 || row >= rows) return
        val r = screen[row]
        when (mode) {
            0 -> for (c in fromCol until cols) r[c].reset()
            1 -> for (c in 0..fromCol.coerceAtMost(cols - 1)) r[c].reset()
            2 -> for (c in 0 until cols) r[c].reset()
        }
    }

    /** 清屏：mode 0=光标及之后到屏幕末尾, 1=光标之前, 2=全屏, 3=全屏+滚动历史 */
    fun clearScreen(cursorRow: Int, cursorCol: Int, mode: Int) {
        when (mode) {
            0 -> {
                clearLine(cursorRow, cursorCol, 0)
                for (r in (cursorRow + 1) until rows) clearLine(r, 0, 2)
            }
            1 -> {
                for (r in 0 until cursorRow) clearLine(r, 0, 2)
                clearLine(cursorRow, cursorCol, 1)
            }
            2, 3 -> {
                for (r in 0 until rows) clearLine(r, 0, 2)
                if (mode == 3) history.clear()
            }
        }
    }

    /** 向上滚动 n 行：顶部 n 行进入历史 */
    fun scrollUp(n: Int) {
        if (n <= 0) return
        val k = n.coerceAtMost(rows)
        repeat(k) {
            // 保存顶行到历史（深拷贝）
            val saved = Array(cols) { Cell().apply { setFrom(screen[0][it]) } }
            history.addLast(saved)
            // 整屏上移一行
            for (r in 0 until rows - 1) {
                for (c in 0 until cols) screen[r][c].setFrom(screen[r + 1][c])
            }
            // 末行清空
            for (c in 0 until cols) screen[rows - 1][c].reset()
        }
        trimHistory()
    }

    /** 向下滚动 n 行：底部行被丢弃 */
    fun scrollDown(n: Int) {
        if (n <= 0) return
        val k = n.coerceAtMost(rows)
        repeat(k) {
            for (r in (rows - 1) downTo 1) {
                for (c in 0 until cols) screen[r][c].setFrom(screen[r - 1][c])
            }
            for (c in 0 until cols) screen[0][c].reset()
        }
    }

    private fun trimHistory() {
        while (history.size > scrollbackLimit) history.removeFirst()
    }

    /** resize：尽量保留左上角内容 */
    fun resize(newRows: Int, newCols: Int) {
        if (newRows == rows && newCols == cols) return
        val old = screen
        val oldRows = rows
        val oldCols = cols
        screen = Array(newRows) { Array(newCols) { Cell() } }
        rows = newRows
        cols = newCols
        val rr = minOf(oldRows, newRows)
        val cc = minOf(oldCols, newCols)
        for (r in 0 until rr) {
            for (c in 0 until cc) {
                screen[r][c].setFrom(old[r][c])
            }
        }
    }

    fun line(row: Int): String {
        if (row < 0 || row >= rows) return ""
        val sb = StringBuilder(cols)
        for (c in 0 until cols) sb.append(screen[row][c].char)
        return sb.toString().trimEnd('\u0000', ' ')
    }

    /** 返回历史行（从旧到新）+ 可见行，用于绘制/导出 */
    fun allLines(): List<String> {
        val out = ArrayList<String>(history.size + rows)
        history.forEach { row ->
            val sb = StringBuilder(row.size)
            row.forEach { sb.append(it.char) }
            out.add(sb.toString().trimEnd('\u0000', ' '))
        }
        for (r in 0 until rows) out.add(line(r))
        return out
    }

    fun historySize(): Int = history.size
}
