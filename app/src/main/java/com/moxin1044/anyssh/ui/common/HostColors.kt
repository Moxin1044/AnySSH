package com.moxin1044.anyssh.ui.common

import android.content.Context
import androidx.core.content.ContextCompat
import com.moxin1044.anyssh.R

/** 主机头像调色板工具 */
object HostColors {

    private val colorRes = intArrayOf(
        R.color.host_c0, R.color.host_c1, R.color.host_c2, R.color.host_c3,
        R.color.host_c4, R.color.host_c5, R.color.host_c6, R.color.host_c7
    )

    fun color(context: Context, index: Int): Int {
        val i = ((index % colorRes.size) + colorRes.size) % colorRes.size
        return ContextCompat.getColor(context, colorRes[i])
    }

    /** 根据名称生成稳定的颜色索引 */
    fun indexFor(name: String): Int {
        var h = 0
        for (c in name) h = h * 31 + c.code
        return ((h % 8) + 8) % 8
    }

    /** 取首字母（支持中文取第一个字） */
    fun initial(name: String): String {
        val t = name.trim()
        if (t.isEmpty()) return "#"
        return t.first().uppercaseChar().toString()
    }
}
