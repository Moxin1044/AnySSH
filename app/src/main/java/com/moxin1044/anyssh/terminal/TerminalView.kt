package com.moxin1044.anyssh.terminal

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.text.InputType
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import kotlin.math.max
import kotlin.math.min

/**
 * 终端渲染视图。
 * - 等宽字体、黑底彩字、可见光标
 * - 根据尺寸自动计算行列并 resize 缓冲
 * - 处理软键盘与硬件键盘输入，转义为终端控制序列回传
 */
class TerminalView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** 绑定的终端解析器 */
    var terminal: AnsiParser? = null
        set(value) {
            field = value
            value?.onScreenChanged = { invalidate() }
            invalidate()
        }

    /** 终端尺寸变化回调（行列数） */
    var onSizeChanged: ((rows: Int, cols: Int) -> Unit)? = null

    /** 文本输入回调（已转换为终端字节） */
    var onTextInput: ((ByteArray) -> Unit)? = null

    /** 字号(sp) */
    var textSizeSp: Float = 13f
        set(value) { field = value; recalcMetrics(); invalidate() }

    /** 滚动偏移：负数表示向上翻历史行数 */
    var scrollOffset: Int = 0
        set(value) { field = value.coerceAtMost(0); invalidate() }

    // ANSI 16 色调色板
    private val palette = intArrayOf(
        0xFF000000.toInt(), 0xFFCC0000.toInt(), 0xFF4E9A06.toInt(), 0xFFC4A000.toInt(),
        0xFF3465A4.toInt(), 0xFF75507B.toInt(), 0xFF06989A.toInt(), 0xFFD3D7CF.toInt(),
        0xFF555753.toInt(), 0xFFEF2929.toInt(), 0xFF8AE234.toInt(), 0xFFFCE94F.toInt(),
        0xFF729FCF.toInt(), 0xFFAD7FA8.toInt(), 0xFF34E2E2.toInt(), 0xFFEEEEEC.toInt()
    )

    private val bgPaint = Paint().apply { color = 0xFF1E1E2E.toInt(); style = Paint.Style.FILL }
    private val fgPaint = Paint().apply {
        isAntiAlias = true
        typeface = android.graphics.Typeface.MONOSPACE
        textSize = textSizeSp * resources.displayMetrics.scaledDensity
    }
    private val cursorPaint = Paint().apply {
        color = 0xFFCCCCCC.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private var cellWidth: Float = 0f
    private var cellHeight: Float = 0f
    private var fontAscent: Float = 0f
    /** 当前可显示行数 */
    var rows: Int = 24
        private set
    /** 当前可显示列数 */
    var cols: Int = 80
        private set

    private var cursorVisible = true
    private val cursorAnim by lazy {
        android.animation.ValueAnimator.ofInt(0, 1).apply {
            duration = 600
            repeatMode = android.animation.ValueAnimator.RESTART
            repeatCount = android.animation.ValueAnimator.INFINITE
            addUpdateListener {
                cursorVisible = it.animatedValue as Int == 0
                invalidate()
            }
        }
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        recalcMetrics()
    }

    private fun recalcMetrics() {
        fgPaint.textSize = textSizeSp * resources.displayMetrics.scaledDensity
        val fm = fgPaint.fontMetrics
        cellHeight = (fm.descent - fm.ascent).coerceAtLeast(fgPaint.textSize * 1.2f)
        cellWidth = fgPaint.measureText("M").coerceAtLeast(fgPaint.textSize * 0.6f)
        fontAscent = -fm.ascent
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val newCols = max(1, (w / cellWidth).toInt())
        val newRows = max(1, (h / cellHeight).toInt())
        if (newCols != cols || newRows != rows) {
            cols = newCols
            rows = newRows
            terminal?.buffer?.resize(rows, cols)
            onSizeChanged?.invoke(rows, cols)
        }
        invalidate()
    }

    /** 外部通知数据更新 */
    fun notifyChanged() {
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val parser = terminal ?: return
        val buf = parser.buffer
        val histRows = buf.historySize()
        // 计算可见起始行索引（在 历史+屏幕 的合并坐标系中）
        // scrollOffset=0 时只画屏幕；scrollOffset<0 时向上翻历史
        val totalBefore = histRows + rows
        val startRow = (histRows + scrollOffset).coerceIn(0, histRows)
        val lines = buf.allLines() // 历史(旧→新) + 屏幕(0..rows)
        // 直接遍历屏幕行渲染（历史滚动暂时不绘制以保性能；保留接口）
        for (r in 0 until rows) {
            val y = r * cellHeight + fontAscent
            for (c in 0 until cols) {
                val cell = buf.getCell(r, c) ?: continue
                if (cell.char == ' ' || cell.char == '\u0000') {
                    // 仍可能需要绘制背景色（这里背景统一为黑，跳过空格）
                    continue
                }
                fgPaint.color = palette[cell.fg and 15]
                fgPaint.isFakeBoldText = cell.bold
                fgPaint.isUnderlineText = cell.underline
                canvas.drawText(cell.char.toString(), c * cellWidth, y, fgPaint)
            }
        }
        // 重置 paint 状态
        fgPaint.isFakeBoldText = false
        fgPaint.isUnderlineText = false

        // 光标
        if (cursorVisible) {
            val cx = parser.cursorCol * cellWidth
            val cy = parser.cursorRow * cellHeight
            canvas.drawRect(cx, cy, cx + cellWidth, cy + cellHeight, cursorPaint)
        }
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): android.view.inputmethod.InputConnection? {
        // 用 TYPE_CLASS_TEXT + NO_SUGGESTIONS 让输入法直接 commitText，避免 composing 干扰
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        return TerminalInputConnection(this, true)
    }

    override fun checkInputConnectionProxy(view: View?): Boolean = true

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action == android.view.MotionEvent.ACTION_DOWN) {
            requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(this, 0)
            if (!cursorAnim.isStarted) cursorAnim.start()
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val bytes = keyEventToBytes(keyCode, event) ?: return super.onKeyDown(keyCode, event)
        onTextInput?.invoke(bytes)
        return true
    }

    /** 把硬件按键映射为终端字节序列 */
    private fun keyEventToBytes(keyCode: Int, event: KeyEvent): ByteArray? {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> return byteArrayOf(0x1b, '['.code.toByte(), 'A'.code.toByte())
            KeyEvent.KEYCODE_DPAD_DOWN -> return byteArrayOf(0x1b, '['.code.toByte(), 'B'.code.toByte())
            KeyEvent.KEYCODE_DPAD_RIGHT -> return byteArrayOf(0x1b, '['.code.toByte(), 'C'.code.toByte())
            KeyEvent.KEYCODE_DPAD_LEFT -> return byteArrayOf(0x1b, '['.code.toByte(), 'D'.code.toByte())
            KeyEvent.KEYCODE_MOVE_HOME -> return byteArrayOf(0x1b, '['.code.toByte(), 'H'.code.toByte())
            KeyEvent.KEYCODE_MOVE_END -> return byteArrayOf(0x1b, '['.code.toByte(), 'F'.code.toByte())
            KeyEvent.KEYCODE_DEL -> return byteArrayOf(0x7f)
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> return byteArrayOf(0x0d)
            KeyEvent.KEYCODE_TAB -> return byteArrayOf(0x09)
            KeyEvent.KEYCODE_ESCAPE -> return byteArrayOf(0x1b)
        }
        val ch = event.unicodeChar
        if (ch != 0) {
            val s = String(Character.toChars(ch))
            return s.toByteArray(Charsets.UTF_8)
        }
        return null
    }

    /** 软键盘输入连接 */
    private class TerminalInputConnection(
        private val tView: View,
        fullEditor: Boolean
    ) : BaseInputConnection(tView, fullEditor) {

        /** 终端无编辑缓冲，composing 文本直接作为输入下发 */
        override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
            commitText(text, newCursorPosition)
            return true
        }

        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            // 终端要求回车为 \r (0x0d)，输入法回车下发的是 \n (0x0a)，必须转换
            val s = text.toString().replace("\n", "\r")
            val bytes = s.toByteArray(Charsets.UTF_8)
            if (bytes.isNotEmpty()) {
                android.util.Log.d("TermInput", "commitText: ${bytes.size} bytes = ${bytes.joinToString(",") { (it.toInt() and 0xff).toString() }}")
                (tView as TerminalView).onTextInput?.invoke(bytes)
            }
            return true
        }

        override fun finishComposingText(): Boolean = true

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            // 退格：按 beforeLength 次发送 DEL
            val v = tView as TerminalView
            val n = beforeLength.coerceAtLeast(0)
            if (n == 1) {
                v.onTextInput?.invoke(byteArrayOf(0x7f))
            } else if (n > 1) {
                v.onTextInput?.invoke(ByteArray(n) { 0x7f })
            }
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val v = tView as TerminalView
                v.keyEventToBytes(event.keyCode, event)?.let { v.onTextInput?.invoke(it) }
            }
            return true
        }

        override fun commitCompletion(text: android.view.inputmethod.CompletionInfo?): Boolean = true

        // 返回空文本，避免部分输入法因 NPE 崩溃
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence = ""
        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = ""
    }
}
