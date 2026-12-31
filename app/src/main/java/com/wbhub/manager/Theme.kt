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
 * 主题色板与外观模式（Inkline 2.2 设计令牌）。
 * 四档：日间 / 夜间 / 跟随系统 / 日出日落。
 * 色值对齐 inkline：日间灰底白卡（画布 #F5F6F7 → 卡片 #FFFFFF → 卡内软面 #F3F4F5），
 * 夜间纯黑底正向提亮（画布 #000000 → 卡片 #242424 → 软面 #2E2E2E）；
 * 主题色默认墨线靛蓝 #3F49AD，文字用 accent-text（日 #3F49AD / 夜 #878ED3）。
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
        // 表面体系：画布 / 卡片 / 卡内软面 / 分隔发丝线
        val bg: Int,
        val bgAlt: Int,
        val card: Int,
        val cardAlt: Int,
        val text: Int,
        val sub: Int,
        val faint: Int,
        val line: Int,
        // 主题色（墨线靛蓝）与文字色、通用语义色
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
        // 按键分级（inkline 按钮：浅底主操作 / 白底次操作 / 中性禁用）
        val btnBg: Int,
        val btnLine: Int,
        val btnSoft: Int,
        val btnSoftLine: Int,
        val btnSoftInk: Int,
        val btnOffBg: Int,
        val btnOffInk: Int,
        // 分段控件 / 发丝线 / 数值
        val segTrack: Int,
        val segOn: Int,
        val hair: Int,
        val num: Int,
        // 实体导航栏（inkline solid）：底 / 顶边线 / 选中（accent-text） / 未选
        val dockBg: Int,
        val dockLine: Int,
        val dockActive: Int,
        val dockInactive: Int,
        // 停用开关
        val swTrack: Int,
        val swKnob: Int
    )

    /** 日间：灰底白卡（inkline 2.x · 默认墨线靛蓝） */
    val light = Palette(
        night = false,
        bg = Color.rgb(245, 246, 247),          // --ink-canvas #F5F6F7
        bgAlt = Color.rgb(255, 255, 255),       // --ink-surface #FFFFFF
        card = Color.rgb(255, 255, 255),        // --ink-surface #FFFFFF
        cardAlt = Color.rgb(243, 244, 245),     // --ink-surface-alt #F3F4F5
        text = Color.rgb(26, 34, 49),           // --ink-text-primary #1A2231
        sub = Color.rgb(64, 76, 96),            // --ink-text-secondary #404C60
        faint = Color.rgb(90, 103, 124),        // --ink-text-tertiary #5A677C
        line = Color.rgb(228, 230, 232),        // --ink-border #E4E6E8
        primary = Color.rgb(63, 73, 173),       // --ink-accent #3F49AD
        primarySoft = Color.argb(31, 63, 73, 173), // --ink-accent-soft 12%
        onPrimary = Color.WHITE,                // --ink-on-accent #FFFFFF
        green = Color.rgb(15, 138, 95),         // --ink-success #0F8A5F
        greenSoft = Color.rgb(227, 242, 236),   // --ink-success-soft #E3F2EC
        amber = Color.rgb(168, 100, 18),        // --ink-warning #A86412
        amberSoft = Color.rgb(248, 239, 223),   // --ink-warning-soft #F8EFDF
        red = Color.rgb(198, 40, 40),           // --ink-danger #C62828
        redSoft = Color.rgb(251, 234, 234),     // --ink-danger-soft #FBEAEA
        chip = Color.rgb(243, 244, 245),        // --ink-fill #F3F4F5
        shadow = Color.rgb(26, 34, 49),
        btnBg = Color.WHITE,                    // --ink-btn-bg
        btnLine = Color.argb(36, 26, 34, 49),   // --ink-btn-line rgba(26,34,49,.14)
        btnSoft = Color.argb(31, 63, 73, 173),  // --ink-accent-soft 12%
        btnSoftLine = Color.argb(66, 63, 73, 173), // --ink-accent-soft-line 26%
        btnSoftInk = Color.rgb(63, 73, 173),    // --ink-accent-text #3F49AD
        btnOffBg = Color.argb(15, 26, 34, 49),  // --ink-btn-off-bg rgba(26,34,49,.06)
        btnOffInk = Color.rgb(139, 150, 168),   // --ink-btn-off-ink #8B96A8
        segTrack = Color.rgb(243, 244, 245),    // --ink-surface-alt #F3F4F5
        segOn = Color.WHITE,                    // --ink-seg-thumb #FFFFFF
        hair = Color.rgb(236, 238, 239),        // --ink-hairline #ECEEEF
        num = Color.rgb(63, 73, 173),           // --ink-accent-text #3F49AD
        dockBg = Color.WHITE,                   // --ink-nav-bg #FFFFFF
        dockLine = Color.argb(26, 26, 34, 49),  // --ink-nav-line rgba(26,34,49,.10)
        dockActive = Color.rgb(63, 73, 173),    // --ink-nav-on = accent-text #3F49AD
        dockInactive = Color.rgb(90, 103, 124), // --ink-nav-off #5A677C
        swTrack = Color.rgb(213, 218, 228),
        swKnob = Color.WHITE
    )

    /** 夜间：纯黑画布 + 正向提亮卡片（inkline dark · 主题色文字 #878ED3） */
    val dark = Palette(
        night = true,
        bg = Color.rgb(0, 0, 0),                // --ink-canvas #000000
        bgAlt = Color.rgb(10, 10, 10),
        card = Color.rgb(36, 36, 36),           // --ink-surface #242424
        cardAlt = Color.rgb(46, 46, 46),        // --ink-surface-alt #2E2E2E
        text = Color.rgb(237, 237, 237),        // --ink-text-primary #EDEDED
        sub = Color.rgb(180, 188, 200),         // --ink-text-secondary #B4BCC8
        faint = Color.rgb(166, 166, 166),       // --ink-text-tertiary #A6A6A6
        line = Color.rgb(69, 69, 74),           // --ink-border #45454A
        primary = Color.rgb(63, 73, 173),       // --ink-accent #3F49AD
        primarySoft = Color.argb(41, 63, 73, 173), // --ink-accent-soft 16%
        onPrimary = Color.WHITE,                // --ink-on-accent #FFFFFF
        green = Color.rgb(52, 211, 153),        // --ink-success #34D399
        greenSoft = Color.argb(31, 52, 211, 153), // 12%
        amber = Color.rgb(229, 165, 75),        // --ink-warning #E5A54B
        amberSoft = Color.argb(31, 229, 165, 75),
        red = Color.rgb(255, 107, 107),         // --ink-danger #FF6B6B
        redSoft = Color.argb(31, 255, 107, 107),
        chip = Color.rgb(46, 46, 46),           // --ink-fill #2E2E2E
        shadow = Color.rgb(0, 0, 0),
        btnBg = Color.argb(18, 255, 255, 255),  // rgba(255,255,255,.07)
        btnLine = Color.argb(41, 237, 237, 237), // rgba(237,237,237,.16)
        btnSoft = Color.argb(41, 63, 73, 173),  // --ink-accent-soft 16%
        btnSoftLine = Color.argb(82, 63, 73, 173), // --ink-accent-soft-line 32%
        btnSoftInk = Color.rgb(135, 142, 211),  // --ink-accent-text-dark #878ED3
        btnOffBg = Color.argb(15, 237, 237, 237), // rgba(237,237,237,.06)
        btnOffInk = Color.rgb(138, 138, 138),   // --ink-btn-off-ink #8A8A8A
        segTrack = Color.rgb(46, 46, 46),       // --ink-surface-alt #2E2E2E
        segOn = Color.rgb(58, 58, 60),          // --ink-seg-thumb #3A3A3C
        hair = Color.argb(23, 237, 237, 237),   // --ink-hairline rgba(237,237,237,.09)
        num = Color.rgb(135, 142, 211),         // --ink-accent-text-dark #878ED3
        dockBg = Color.rgb(28, 29, 33),         // --ink-nav-bg #1C1D21
        dockLine = Color.argb(20, 237, 237, 237), // --ink-nav-line rgba(237,237,237,.08)
        dockActive = Color.rgb(135, 142, 211),  // --ink-nav-on = accent-text-dark #878ED3
        dockInactive = Color.rgb(166, 166, 166), // --ink-nav-off #A6A6A6
        swTrack = Color.rgb(69, 69, 74),        // #45454A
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
