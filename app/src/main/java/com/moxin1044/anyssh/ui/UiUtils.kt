package com.moxin1044.anyssh.ui

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.view.View
import com.moxin1044.anyssh.R

/**
 * UI 通用工具：主机头像配色、状态等。
 */
object UiUtils {

    private val HOST_COLORS = intArrayOf(
        0xFF5B7CFA.toInt(),
        0xFF22D3EE.toInt(),
        0xFFA78BFA.toInt(),
        0xFFF472B6.toInt(),
        0xFF34D399.toInt(),
        0xFFFBBF24.toInt(),
        0xFFFB7185.toInt(),
        0xFF60A5FA.toInt()
    )

    fun colorFor(index: Int): Int = HOST_COLORS[index % HOST_COLORS.size]

    /** 给 View 设置圆形背景色（用于头像） */
    fun setCircleBg(view: View, color: Int) {
        val d = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        view.background = d
    }

    /** 首字母（取名称第一个字符大写） */
    fun initial(name: String): String {
        if (name.isEmpty()) return "·"
        return name.first().uppercaseChar().toString()
    }

    /** 友好的时间显示 */
    fun timeAgo(ts: Long): String {
        if (ts == 0L) return "未连接"
        val diff = System.currentTimeMillis() - ts
        val min = diff / 60000
        return when {
            min < 1 -> "刚刚"
            min < 60 -> "${min} 分钟前"
            min < 1440 -> "${min / 60} 小时前"
            min < 43200 -> "${min / 1440} 天前"
            else -> "${min / 43200} 月前"
        }
    }

    /** 格式化文件大小 */
    fun fileSize(bytes: Long): String {
        if (bytes < 0) return "-"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = bytes.toDouble() / 1024
        var i = 0
        while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
        return "%.1f %s".format(v, units[i])
    }
}
