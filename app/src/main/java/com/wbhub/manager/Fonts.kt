package com.wbhub.manager

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

/**
 * 字体：仅支持系统字体（Inkline 2.2 系统字体栈）。
 * 不打包字体文件、不提供字体切换；全部文字走系统 sans-serif 字族（Roboto / 系统黑体），
 * 仅按 inkline 字重分工取 400（正文） / 500（未选导航、中按钮） / 600（标题、金额、按钮强调）。
 */
object Fonts {
    const val WEIGHT_REGULAR = 400
    const val WEIGHT_MEDIUM = 500
    const val WEIGHT_SEMIBOLD = 600

    private val cache = ConcurrentHashMap<Int, Typeface>()

    fun typeface(ctx: Context, bold: Boolean): Typeface =
        typeface(ctx, if (bold) WEIGHT_SEMIBOLD else WEIGHT_REGULAR)

    fun typeface(ctx: Context, weight: Int): Typeface {
        val w = when {
            weight >= 600 -> WEIGHT_SEMIBOLD
            weight >= 500 -> WEIGHT_MEDIUM
            else -> WEIGHT_REGULAR
        }
        return cache.getOrPut(w) { build(w) }
    }

    private fun build(weight: Int): Typeface =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.SANS_SERIF, weight, false)
        } else {
            when (weight) {
                WEIGHT_SEMIBOLD -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
                WEIGHT_MEDIUM -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
                else -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
        }
}
