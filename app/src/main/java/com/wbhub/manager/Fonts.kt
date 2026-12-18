package com.wbhub.manager

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

/**
 * 字体偏好：与「信息管理中枢」同一套三档字体方案。
 * - 系统字体：系统默认字族（sans-serif，Roboto / 系统黑体）
 * - 内置字体（默认）：圆体字族（sans-serif-rounded，离线可用；WenYuan 圆体的系统等效替身）
 * - 墨账字体：Nunito（拉丁与数字）+ 圆体中文（沿用墨账排版规范；asset 内置 Nunito Regular / Bold 子集）
 * 偏好存普通 SharedPreferences（无敏感信息）。
 */
object Fonts {
    const val MODE_SYSTEM = 0
    const val MODE_BUILTIN = 1
    const val MODE_INK = 2

    private const val PREFS = "wbhub_font"
    private const val KEY_MODE = "mode"

    private val cache = ConcurrentHashMap<String, Typeface>()

    fun mode(ctx: Context): Int {
        val m = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_MODE, MODE_BUILTIN)
        return if (m in MODE_SYSTEM..MODE_INK) m else MODE_BUILTIN
    }

    fun setMode(ctx: Context, newMode: Int) {
        val safe = if (newMode in MODE_SYSTEM..MODE_INK) newMode else MODE_BUILTIN
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_MODE, safe).apply()
    }

    fun label(mode: Int): String = when (mode) {
        MODE_SYSTEM -> "系统字体"
        MODE_INK -> "墨账字体"
        else -> "内置字体"
    }

    fun note(ctx: Context, mode: Int): String = when (mode) {
        MODE_SYSTEM -> "当前：系统字体 · 跟随系统默认字族（Roboto / 系统黑体），偏好保存在本机。"
        MODE_INK -> "当前：墨账字体 · Nunito（数字与拉丁）+ 圆体中文，沿用墨账排版规范。"
        else -> "当前：内置字体 · 圆体字族（sans-serif-rounded），应用默认字体，离线可用。"
    }

    /** 未显式设置字体的文本走主题默认字族：系统字体用 sans-serif，其余用圆体。 */
    fun themeRes(ctx: Context): Int =
        if (mode(ctx) == MODE_SYSTEM) R.style.AppTheme_SystemFont else R.style.AppTheme

    /** 当前字体的指定字重（Regular / Bold），按模式 + 字重缓存。 */
    fun typeface(ctx: Context, bold: Boolean): Typeface {
        val mode = mode(ctx)
        return cache.getOrPut("$mode:${if (bold) 1 else 0}") { build(ctx.applicationContext, mode, bold) }
    }

    private fun build(app: Context, mode: Int, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        return when (mode) {
            MODE_SYSTEM -> Typeface.create(Typeface.SANS_SERIF, style)
            MODE_BUILTIN -> Typeface.create("sans-serif-rounded", style)
            else -> buildInk(app, bold, style)
        }
    }

    /** 墨账字体：Nunito 只有拉丁 / 数字字形，中文回退到圆体（API 29+ 显式指定系统字族；低版本由系统默认回退）。 */
    private fun buildInk(app: Context, bold: Boolean, style: Int): Typeface {
        val asset = if (bold) "fonts/Nunito-Bold.ttf" else "fonts/Nunito-Regular.ttf"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val font = android.graphics.fonts.Font.Builder(app.assets, asset)
                    .setWeight(if (bold) 700 else 400)
                    .build()
                val family = android.graphics.fonts.FontFamily.Builder(font).build()
                return Typeface.CustomFallbackBuilder(family)
                    .setSystemFallback("sans-serif-rounded")
                    .build()
            } catch (_: Throwable) {
                // 落回直接加载 asset
            }
        }
        return try {
            Typeface.createFromAsset(app.assets, asset)
        } catch (_: Throwable) {
            Typeface.create("sans-serif-rounded", style)
        }
    }
}
