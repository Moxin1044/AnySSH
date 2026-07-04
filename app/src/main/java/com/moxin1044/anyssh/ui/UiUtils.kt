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

    /** 渐变色对：每项 [startColor, endColor] */
    private val HOST_GRADIENTS = arrayOf(
        intArrayOf(0xFF818CF8.toInt(), 0xFF6366F1.toInt()),  // 靛蓝
        intArrayOf(0xFF22D3EE.toInt(), 0xFF0891B2.toInt()),  // 青色
        intArrayOf(0xFFC4B5FD.toInt(), 0xFF8B5CF6.toInt()),  // 紫罗兰
        intArrayOf(0xFFF9A8D4.toInt(), 0xFFEC4899.toInt()),  // 粉红
        intArrayOf(0xFF6EE7B7.toInt(), 0xFF10B981.toInt()),  // 翠绿
        intArrayOf(0xFFFCD34D.toInt(), 0xFFF59E0B.toInt()),  // 琥珀
        intArrayOf(0xFFFDA4AF.toInt(), 0xFFF43F5E.toInt()),  // 玫红
        intArrayOf(0xFF93C5FD.toInt(), 0xFF3B82F6.toInt())   // 蔚蓝
    )

    /** 单色（兼容旧调用） */
    fun colorFor(index: Int): Int = HOST_GRADIENTS[index % HOST_GRADIENTS.size][1]

    /** 给 View 设置圆形渐变背景（用于头像） */
    fun setCircleBg(view: View, color: Int) {
        val gradient = gradientFor(color) ?: intArrayOf(color, color)
        val d = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            gradient
        ).apply { shape = GradientDrawable.OVAL }
        view.background = d
    }

    /** 根据末端色反查渐变对 */
    private fun gradientFor(endColor: Int): IntArray? =
        HOST_GRADIENTS.firstOrNull { it[1] == endColor }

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
