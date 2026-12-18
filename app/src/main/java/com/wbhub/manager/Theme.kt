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
        val auraC: Int,
        // 墨账 v1（Dock 改版）新增 Token：按键分级 / 分段控件 / 发丝线 / Dock / 停用开关
        val btnBg: Int,        // 次操作键底
        val btnLine: Int,      // 次操作键描边（14% / 16%）
        val btnSoft: Int,      // 主操作键淡底（主色 11% / 深色 14%）
        val btnSoftLine: Int,  // 主操作键淡描边（26% / 32%）
        val btnSoftInk: Int,   // 主操作键字色（#3F49AD / #A9B2F8）
        val btnOffBg: Int,     // 禁用键底（中性 6%）
        val btnOffInk: Int,    // 禁用键字（#8B96A8 / #8A8A8A）
        val segTrack: Int,     // 分段控件底槽
        val segOn: Int,        // 分段控件选中段底
        val hair: Int,         // 发丝线（7% / 9%）
        val dockBg: Int,
        val dockLine: Int,
        val dockActive: Int,
        val dockInactive: Int,
        val num: Int,          // 大数值色（#3F49AD / #8C96F2）
        val swTrack: Int,      // 停用开关轨道（关）
        val swKnob: Int        // 停用开关滑块
    )

    private val BAR = Color.rgb(30, 39, 51)
    private val BAR_MUTED = Color.rgb(159, 179, 200)
    private val BAR_LINE = Color.argb(77, 255, 255, 255)
    private val BAR_CHIP = Color.argb(20, 255, 255, 255)

    val light = Palette(
        night = false,
        // 墨账 Ink Ledger 设计包（2026-12-11 v1.1.0）：页面纯白、卡片淡灰蓝、主色墨印靛
        bg = Color.rgb(255, 255, 255),        // --bg #ffffff
        bgAlt = Color.rgb(246, 247, 250),     // 顶栏/次级页底，比纯白低一档
        card = Color.rgb(238, 240, 244),      // --card #eef0f4（卡片淡灰蓝，不再是白卡）
        cardAlt = Color.rgb(233, 235, 242),   // --surface-2 #e9ebf2
        text = Color.rgb(26, 34, 49),         // --ink #1a2231
        sub = Color.rgb(91, 104, 128),        // --ink2 #5b6880
        faint = Color.rgb(139, 150, 168),     // --ink3 #8b96a8
        line = Color.rgb(223, 227, 235),      // --line #dfe3eb
        primary = Color.rgb(63, 73, 173),     // --accent #3f49ad（墨印靛）
        primarySoft = Color.rgb(233, 235, 250),   // --accent-soft #e9ebfa
        onPrimary = Color.WHITE,
        green = Color.rgb(15, 138, 95),       // --green #0f8a5f（跌/负/收入）
        greenSoft = Color.rgb(230, 244, 238), // --green-soft #e6f4ee
        amber = Color.rgb(168, 100, 18),      // --amber #a86412（导入/强调）
        amberSoft = Color.rgb(247, 236, 220), // --amber-soft #f7ecdc
        red = Color.rgb(198, 40, 40),         // --red #c62828（涨/正/警示）
        redSoft = Color.rgb(253, 234, 234),   // --red-soft #fdeaea
        chip = Color.rgb(223, 227, 235),      // --surface-3 #dfe3eb
        shadow = Color.rgb(26, 34, 49),
        bar = BAR, barText = Color.WHITE, barMuted = BAR_MUTED, barLine = BAR_LINE, barChip = BAR_CHIP,
        // 墨账是扁平纸面，不用玻璃渐变；glass* 仅供少数 tag 描边复用
        glass = Color.argb(232, 246, 247, 250),
        glassTop = Color.argb(255, 255, 255, 255),
        glassLine = Color.argb(26, 26, 34, 49),
        glassShadow = Color.argb(20, 26, 34, 49),
        auraA = Color.TRANSPARENT,
        auraB = Color.TRANSPARENT,
        auraC = Color.TRANSPARENT,
        btnBg = Color.WHITE,
        btnLine = Color.argb(36, 26, 34, 49),          // rgba(26,34,49,.14)
        btnSoft = Color.argb(28, 63, 73, 173),         // rgba(63,73,173,.11)
        btnSoftLine = Color.argb(66, 63, 73, 173),     // rgba(63,73,173,.26)
        btnSoftInk = Color.rgb(63, 73, 173),           // #3f49ad
        btnOffBg = Color.argb(15, 26, 34, 49),         // rgba(26,34,49,.06)
        btnOffInk = Color.rgb(139, 150, 168),          // #8b96a8
        segTrack = Color.argb(23, 26, 34, 49),         // rgba(26,34,49,.09)
        segOn = Color.WHITE,
        hair = Color.argb(18, 26, 34, 49),             // rgba(26,34,49,.07)
        dockBg = Color.WHITE,
        dockLine = Color.rgb(223, 227, 235),           // #dfe3eb
        dockActive = Color.rgb(63, 73, 173),           // #3f49ad
        dockInactive = Color.rgb(91, 104, 128),        // #5b6880
        num = Color.rgb(63, 73, 173),                  // #3f49ad
        swTrack = Color.rgb(213, 218, 228),            // #d5dae4
        swKnob = Color.WHITE
    )

    val dark = Palette(
        night = true,
        bg = Color.rgb(0, 0, 0),              // --bg #000000（页面纯黑）
        bgAlt = Color.rgb(10, 10, 10),
        card = Color.rgb(36, 36, 36),         // --card #242424
        cardAlt = Color.rgb(26, 26, 26),      // --surface-2 #1a1a1a（比卡片更深，呈凹陷感）
        text = Color.rgb(237, 237, 237),      // --ink #ededed
        sub = Color.rgb(158, 158, 158),       // --ink2 #9e9e9e
        faint = Color.rgb(138, 138, 138),     // --ink3 #8a8a8a
        line = Color.rgb(51, 51, 51),         // --line #333333
        primary = Color.rgb(91, 104, 214),    // --accent #5b68d6
        primarySoft = Color.argb(38, 91, 104, 214),    // rgba(91,104,214,.15)
        onPrimary = Color.WHITE,
        green = Color.rgb(52, 211, 153),      // --green #34d399
        greenSoft = Color.argb(36, 52, 211, 153),
        amber = Color.rgb(229, 165, 75),      // --amber #e5a54b
        amberSoft = Color.argb(36, 229, 165, 75),
        red = Color.rgb(255, 107, 107),       // --red #ff6b6b
        redSoft = Color.argb(36, 255, 107, 107),
        chip = Color.rgb(46, 46, 46),         // --surface-3 #2e2e2e
        shadow = Color.rgb(0, 0, 0),
        bar = BAR, barText = Color.WHITE, barMuted = BAR_MUTED, barLine = BAR_LINE, barChip = BAR_CHIP,
        glass = Color.argb(168, 28, 35, 48),
        glassTop = Color.argb(190, 36, 44, 60),
        glassLine = Color.argb(46, 255, 255, 255),
        glassShadow = Color.argb(120, 0, 0, 0),
        auraA = Color.TRANSPARENT,
        auraB = Color.TRANSPARENT,
        auraC = Color.TRANSPARENT,
        btnBg = Color.argb(18, 255, 255, 255),         // rgba(255,255,255,.07)
        btnLine = Color.argb(41, 237, 237, 237),       // rgba(237,237,237,.16)
        btnSoft = Color.argb(36, 140, 150, 242),       // rgba(140,150,242,.14)
        btnSoftLine = Color.argb(82, 140, 150, 242),   // rgba(140,150,242,.32)
        btnSoftInk = Color.rgb(169, 178, 248),         // #a9b2f8
        btnOffBg = Color.argb(15, 237, 237, 237),      // rgba(237,237,237,.06)
        btnOffInk = Color.rgb(138, 138, 138),          // #8a8a8a
        segTrack = Color.argb(31, 237, 237, 237),      // rgba(237,237,237,.12)
        segOn = Color.rgb(74, 74, 74),                 // #4a4a4a
        hair = Color.argb(23, 237, 237, 237),          // rgba(237,237,237,.09)
        dockBg = Color.rgb(10, 10, 10),                // #0a0a0a
        dockLine = Color.rgb(51, 51, 51),              // #333333
        dockActive = Color.rgb(140, 150, 242),         // #8c96f2
        dockInactive = Color.rgb(158, 158, 158),       // #9e9e9e
        num = Color.rgb(140, 150, 242),                // #8c96f2
        swTrack = Color.rgb(61, 61, 61),               // #3d3d3d
        swKnob = Color.WHITE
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
