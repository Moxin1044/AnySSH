package com.moxin1044.anyssh.terminal

/**
 * ANSI 转义序列解析器。
 * 接收 SSH shell 输出的字节流，维护光标并更新 [TerminalBuffer]。
 * 支持常见 CSI 序列：光标移动、清屏/清行、SGR 颜色、滚动。
 */
class AnsiParser(val buffer: TerminalBuffer) {

    /** 当前光标位置（0-based） */
    var cursorRow: Int = 0
        private set
    var cursorCol: Int = 0
        private set

    /** 内容变化回调（View 注册以触发重绘） */
    var onScreenChanged: (() -> Unit)? = null

    /** 是否保存了光标位置（DECSC/DECRC） */
    private var savedRow = 0
    private var savedCol = 0

    // 当前文本属性
    private var fg: Int = 7
    private var bg: Int = 0
    private var bold = false
    private var dim = false
    private var underline = false

    private enum class State { GROUND, ESC, CSI, OSC, OSC_ESC }
    private var state = State.GROUND
    private val csiBuf = StringBuilder()
    private val oscBuf = StringBuilder()

    /** 喂入字符串 */
    fun feed(s: String) {
        for (ch in s) feedChar(ch)
        notifyChanged()
    }

    /** 喂入字节 */
    fun feed(bytes: ByteArray) {
        feed(String(bytes, Charsets.UTF_8))
    }

    private fun feedChar(ch: Char) {
        when (state) {
            State.GROUND -> handleGround(ch)
            State.ESC -> handleEsc(ch)
            State.CSI -> handleCsi(ch)
            State.OSC -> when (ch.code) {
                0x1b -> state = State.OSC_ESC      // ESC 开始 ST(ESC\) 结束符
                0x07 -> state = State.GROUND        // BEL 也结束 OSC
                else -> oscBuf.append(ch)
            }
            State.OSC_ESC -> { state = State.GROUND } // OSC 以 ST(ESC\) 结束
        }
    }

    private fun handleGround(ch: Char) {
        when (ch.code) {
            0x1b -> state = State.ESC            // ESC
            0x0d -> cursorCol = 0                // \r 回到行首
            0x0a, 0x0b, 0x0c -> lineFeed()       // \n \v \f 换行
            0x08 -> { if (cursorCol > 0) cursorCol-- }  // \b 退格
            0x09 -> {                            // \t 制表
                val next = ((cursorCol / 8) + 1) * 8
                cursorCol = if (next >= buffer.cols) buffer.cols - 1 else next
            }
            0x07 -> { /* BEL 响铃，忽略 */ }
            else -> {
                if (ch.code >= 0x20) {
                    buffer.putChar(ch, cursorRow, cursorCol, fg, bg, bold, dim, underline)
                    cursorCol++
                    if (cursorCol >= buffer.cols) {
                        cursorCol = 0
                        lineFeed()
                    }
                }
            }
        }
    }

    private fun lineFeed() {
        if (cursorRow >= buffer.rows - 1) {
            buffer.scrollUp(1)
        } else {
            cursorRow++
        }
    }

    private fun handleEsc(ch: Char) {
        when (ch) {
            '[' -> { state = State.CSI; csiBuf.setLength(0) }
            ']' -> { state = State.OSC; oscBuf.setLength(0) }
            '7' -> { savedRow = cursorRow; savedCol = cursorCol; state = State.GROUND } // DECSC
            '8' -> { cursorRow = savedRow; cursorCol = savedCol; state = State.GROUND } // DECRC
            'D' -> { lineFeed(); state = State.GROUND }      // IND
            'M' -> { reverseLineFeed(); state = State.GROUND } // RI
            'E' -> { cursorCol = 0; lineFeed(); state = State.GROUND } // NEL
            'c' -> { reset(); state = State.GROUND }          // RIS 完整重置
            '(', ')', '*', '+' -> { /* 字符集切换，吞掉下一字节 */ state = State.GROUND }
            else -> { state = State.GROUND }
        }
    }

    private fun reverseLineFeed() {
        if (cursorRow == 0) buffer.scrollDown(1)
        else cursorRow--
    }

    private fun handleCsi(ch: Char) {
        if ((ch in '0'..'9') || ch == ';' || ch == '?' || ch == '>' || ch == '=' || ch == '!' || ch == ':') {
            csiBuf.append(ch)
            return
        }
        val params = csiBuf.toString().split(';').filter { it.isNotEmpty() }
            .map { it.removePrefix("?").removePrefix(">").removePrefix("=").toIntOrNull() ?: 0 }
        when (ch) {
            'A' -> moveCursor(-getParam(params, 0, 1), 0)         // 上
            'B' -> moveCursor(getParam(params, 0, 1), 0)          // 下
            'C' -> moveCursor(0, getParam(params, 0, 1))          // 右
            'D' -> moveCursor(0, -getParam(params, 0, 1))         // 左
            'E' -> { cursorRow = (cursorRow + getParam(params, 0, 1)).coerceIn(0, buffer.rows - 1); cursorCol = 0 }
            'F' -> { cursorRow = (cursorRow - getParam(params, 0, 1)).coerceIn(0, buffer.rows - 1); cursorCol = 0 }
            'G', '`' -> cursorCol = (getParam(params, 0, 1) - 1).coerceIn(0, buffer.cols - 1)
            'd' -> cursorRow = (getParam(params, 0, 1) - 1).coerceIn(0, buffer.rows - 1)
            'H', 'f' -> {
                cursorRow = (getParam(params, 0, 1) - 1).coerceIn(0, buffer.rows - 1)
                cursorCol = (getParam(params, 1, 1) - 1).coerceIn(0, buffer.cols - 1)
            }
            'J' -> buffer.clearScreen(cursorRow, cursorCol, getParam(params, 0, 0))
            'K' -> buffer.clearLine(cursorRow, cursorCol, getParam(params, 0, 0))
            'S' -> buffer.scrollUp(getParam(params, 0, 1))
            'T' -> buffer.scrollDown(getParam(params, 0, 1))
            'm' -> applySgr(params)
            's' -> { savedRow = cursorRow; savedCol = cursorCol }
            'u' -> { cursorRow = savedRow; cursorCol = savedCol }
            'r' -> { /* 设置滚动区域，简化为忽略（全屏滚动） */ }
            'h', 'l' -> { /* 模式开关，忽略 */ }
            else -> { /* 未知序列忽略 */ }
        }
        state = State.GROUND
    }

    private fun moveCursor(dRow: Int, dCol: Int) {
        cursorRow = (cursorRow + dRow).coerceIn(0, buffer.rows - 1)
        cursorCol = (cursorCol + dCol).coerceIn(0, buffer.cols - 1)
    }

    private fun getParam(params: List<Int>, index: Int, default: Int): Int {
        return if (index < params.size && params[index] != 0) params[index] else default
    }

    /** SGR 颜色与样式 */
    private fun applySgr(params: List<Int>) {
        if (params.isEmpty()) { resetAttrs(); return }
        var i = 0
        while (i < params.size) {
            val p = params[i]
            when {
                p == 0 -> resetAttrs()
                p == 1 -> bold = true
                p == 2 -> dim = true
                p == 4 -> underline = true
                p == 21 -> bold = false
                p == 22 -> { bold = false; dim = false }
                p == 24 -> underline = false
                p in 30..37 -> fg = p - 30
                p in 40..47 -> bg = p - 40
                p in 90..97 -> fg = p - 90 + 8
                p in 100..107 -> bg = p - 100 + 8
                p == 39 -> fg = 7
                p == 49 -> bg = 0
                p == 38 || p == 48 -> {
                    // 扩展颜色：38;5;n (256) 或 38;2;r;g;b (真彩色)，跳过参数
                    if (i + 1 < params.size) {
                        when (params[i + 1]) {
                            5 -> i += 2 // 跳过 5;n，近似映射
                            2 -> i += 4
                        }
                    }
                }
            }
            i++
        }
    }

    private fun resetAttrs() {
        fg = 7; bg = 0; bold = false; dim = false; underline = false
    }

    fun reset() {
        buffer.clearScreen(0, 0, 2)
        cursorRow = 0; cursorCol = 0
        resetAttrs()
        state = State.GROUND
        notifyChanged()
    }

    /** 用于外部强制写入后通知 */
    fun notifyChanged() {
        onScreenChanged?.invoke()
    }
}
