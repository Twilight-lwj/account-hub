package com.wbhub.manager

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.sin
import kotlin.math.tan

/**
 * 主题色板与外观模式。
 * 四档：日间 / 夜间 / 跟随系统 / 日出日落。
 * 偏好存普通 SharedPreferences（非加密，无敏感信息），旧版 night/follow_system 会自动迁移。
 * 日出日落按东八区基准 120°E / 30°N 用太阳赤纬近似计算，落地时可替换为定位计算。
 */
object Theme {
    const val MODE_LIGHT = 0
    const val MODE_DARK = 1
    const val MODE_SYSTEM = 2
    const val MODE_SOLAR = 3

    private const val PREFS = "wbhub_theme"
    private const val KEY_MODE = "mode"
    private const val KEY_NIGHT = "night"           // 旧版兼容
    private const val KEY_FOLLOW = "follow_system"  // 旧版兼容

    data class Palette(
        val night: Boolean,
        val bg: Int,
        val bgAlt: Int,
        val card: Int,
        val cardAlt: Int,
        val text: Int,
        val sub: Int,
        val faint: Int,
        val line: Int,
        val primary: Int,
        val primarySoft: Int,
        val onPrimary: Int,
        val green: Int,
        val greenSoft: Int,
        val amber: Int,
        val amberSoft: Int,
        val red: Int,
        val redSoft: Int,
        val chip: Int,
        val shadow: Int,
        // 深色顶栏（两主题共用深蓝灰，保证分层）
        val bar: Int,
        val barText: Int,
        val barMuted: Int,
        val barLine: Int,
        val barChip: Int,
        // 玻璃质感：半透明面板 + 高光描边 + 背景光晕
        val glass: Int,
        val glassTop: Int,
        val glassLine: Int,
        val glassShadow: Int,
        val auraA: Int,
        val auraB: Int,
        val auraC: Int
    )

    private val BAR = Color.rgb(30, 39, 51)
    private val BAR_MUTED = Color.rgb(159, 179, 200)
    private val BAR_LINE = Color.argb(77, 255, 255, 255)
    private val BAR_CHIP = Color.argb(20, 255, 255, 255)

    val light = Palette(
        night = false,
        // 与 UI预览.html / 资产管理中枢统一令牌对齐（2026-12-05 统一规范）
        bg = Color.rgb(244, 246, 250),        // --paper #f4f6fa
        bgAlt = Color.rgb(237, 240, 246),
        card = Color.rgb(255, 255, 255),      // --surface #ffffff
        cardAlt = Color.rgb(241, 244, 249),   // --surface-2 #f1f4f9
        text = Color.rgb(18, 22, 29),         // --ink #12161d
        sub = Color.rgb(106, 116, 132),       // --muted #6a7484
        faint = Color.rgb(152, 162, 179),     // --muted-2 #98a2b3
        line = Color.rgb(228, 233, 241),      // --edge #e4e9f1
        primary = Color.rgb(47, 111, 237),    // --accent #2f6fed
        primarySoft = Color.rgb(232, 239, 255),   // --accent-soft #e8efff
        onPrimary = Color.WHITE,
        green = Color.rgb(21, 154, 98),       // --income #159a62
        greenSoft = Color.rgb(226, 245, 236), // --income-soft #e2f5ec
        amber = Color.rgb(217, 130, 31),      // --amber #d9821f
        amberSoft = Color.rgb(253, 239, 220), // --amber-soft #fdefdc
        red = Color.rgb(214, 59, 59),         // --pos #d63b3b（涨红）
        redSoft = Color.rgb(253, 236, 236),   // --warn-soft #fdecec
        chip = Color.rgb(231, 236, 244),      // --surface-3 #e7ecf4
        shadow = Color.rgb(18, 30, 60),
        bar = BAR, barText = Color.WHITE, barMuted = BAR_MUTED, barLine = BAR_LINE, barChip = BAR_CHIP,
        // 底色纯白：玻璃必须靠「上白下冷灰的渐变 + 发丝描边 + 投影」才立得住
        glass = Color.argb(232, 243, 246, 251),
        glassTop = Color.argb(255, 255, 255, 255),
        glassLine = Color.argb(22, 15, 23, 42),
        glassShadow = Color.argb(34, 15, 23, 42),
        auraA = Color.TRANSPARENT,
        auraB = Color.TRANSPARENT,
        auraC = Color.TRANSPARENT
    )

    val dark = Palette(
        night = true,
        bg = Color.rgb(13, 17, 23),           // --paper #0d1117
        bgAlt = Color.rgb(16, 20, 28),
        card = Color.rgb(21, 27, 36),         // --surface #151b24
        cardAlt = Color.rgb(27, 34, 48),      // --surface-2 #1b2230
        text = Color.rgb(230, 237, 243),      // --ink #e6edf3
        sub = Color.rgb(139, 149, 167),       // --muted #8b95a7
        faint = Color.rgb(109, 127, 148),     // --muted-2 #6d7f94
        line = Color.rgb(37, 45, 59),         // --edge #252d3b
        primary = Color.rgb(108, 155, 255),   // --accent #6c9bff
        primarySoft = Color.argb(41, 108, 155, 255),   // --accent-soft rgba(108,155,255,.16)
        onPrimary = Color.rgb(13, 17, 23),    // --on-accent #0d1117
        green = Color.rgb(62, 207, 142),      // --income #3ecf8e
        greenSoft = Color.argb(36, 62, 207, 142),      // --income-soft rgba(62,207,142,.14)
        amber = Color.rgb(240, 162, 74),      // --amber #f0a24a
        amberSoft = Color.argb(41, 240, 162, 74),      // --amber-soft rgba(240,162,74,.16)
        red = Color.rgb(255, 107, 107),       // --pos #ff6b6b
        redSoft = Color.argb(36, 255, 107, 107),       // --warn-soft rgba(255,107,107,.14)
        chip = Color.rgb(36, 45, 60),         // --surface-3 #242d3c
        shadow = Color.rgb(0, 0, 0),
        bar = BAR, barText = Color.WHITE, barMuted = BAR_MUTED, barLine = BAR_LINE, barChip = BAR_CHIP,
        glass = Color.argb(168, 28, 35, 48),
        glassTop = Color.argb(190, 36, 44, 60),
        glassLine = Color.argb(46, 255, 255, 255),
        glassShadow = Color.argb(120, 0, 0, 0),
        auraA = Color.TRANSPARENT,
        auraB = Color.TRANSPARENT,
        auraC = Color.TRANSPARENT
    )


    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(ctx: Context): Int {
        val p = prefs(ctx)
        if (p.contains(KEY_MODE)) return p.getInt(KEY_MODE, MODE_LIGHT)
        // 旧版偏好迁移：未显式设置过「跟随系统」时旧默认值为 true
        return if (p.getBoolean(KEY_FOLLOW, true)) MODE_SYSTEM
        else if (p.getBoolean(KEY_NIGHT, false)) MODE_DARK else MODE_LIGHT
    }

    fun setMode(ctx: Context, newMode: Int) {
        prefs(ctx).edit().putInt(KEY_MODE, newMode).apply()
    }

    fun isSystemNight(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    data class SunTimes(val riseMin: Int, val setMin: Int)

    /** 东八区基准（120°E / 30°N）的日出日落，返回当天分钟数。 */
    fun sunTimes(now: Calendar = Calendar.getInstance()): SunTimes {
        val start = Calendar.getInstance().apply {
            set(now.get(Calendar.YEAR), 0, 0, 0, 0, 0)
        }
        val doy = ((now.timeInMillis - start.timeInMillis) / 86_400_000L).toInt()
        val decl = 23.45 * sin(2 * PI * (284 + doy) / 365.0) * PI / 180.0
        val lat = 30.0 * PI / 180.0
        val c = (-tan(lat) * tan(decl)).coerceIn(-1.0, 1.0)
        val halfHours = acos(c) * 180.0 / PI / 15.0
        return SunTimes(
            riseMin = ((12 - halfHours) * 60).toInt(),
            setMin = ((12 + halfHours) * 60).toInt()
        )
    }

    fun fmtMinute(min: Int): String =
        "${String.format("%02d", min / 60)}:${String.format("%02d", min % 60)}"

    fun isSolarNight(now: Calendar = Calendar.getInstance()): Boolean {
        val t = sunTimes(now)
        val m = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return m < t.riseMin || m >= t.setMin
    }

    fun isNight(ctx: Context): Boolean = when (mode(ctx)) {
        MODE_LIGHT -> false
        MODE_DARK -> true
        MODE_SYSTEM -> isSystemNight(ctx)
        MODE_SOLAR -> isSolarNight()
        else -> false
    }

    fun palette(ctx: Context): Palette = if (isNight(ctx)) dark else light

    fun modeNote(ctx: Context): String = when (mode(ctx)) {
        MODE_LIGHT -> "当前：日间模式 · 固定浅色，偏好保存在本机。"
        MODE_DARK -> "当前：夜间模式 · 固定深色，偏好保存在本机。"
        MODE_SYSTEM -> "当前：跟随系统 · 系统现为${if (isSystemNight(ctx)) "深色" else "浅色"}，自动同步。"
        MODE_SOLAR -> {
            val t = sunTimes()
            "当前：日出日落 · 今日约 ${fmtMinute(t.riseMin)} 日出 / ${fmtMinute(t.setMin)} 日落（东八区基准），到达时间自动切换。"
        }
        else -> ""
    }
}
