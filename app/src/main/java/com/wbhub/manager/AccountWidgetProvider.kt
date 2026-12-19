package com.wbhub.manager

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 桌面小组件「账户总览」三个尺寸（v1.2.8 起；v1.2.9 新增 5×2；v1.2.10 新增 3×2；v1.2.13 移除 2×2）：
 *   5×2 超宽版：左栏 标题 / 有效积分（标签 13.5sp）/ 占比条 / 状态行 / 有效占比；右栏 最近到期最多 3 张到期卡（v1.3.0 积分 16sp 放大；v1.3.1 卡片上下撑满均分高度）
 *   4×2 宽版：同 5×2（左栏字号 13.5sp 档，右栏字号略小；v1.2.12 实机「刚刚好」，v1.2.13 起不变）
 *   3×2 中宽版（v1.3.0 改上下两栏；v1.3.1 下半改 2 张积分卡；v1.3.2 积分条三列对齐 26:23:11 + 字号放大 12/9.5/15sp）：上半 标题 / 有效积分 + 全宽进度条 / 状态行 + 有效占比；水平发丝线；下半 最近到期 2 张全宽单行积分卡
 *
 * 纯展示（RemoteViews），整块点击 → PendingIntent 打开 App 并定位「总览」页；
 * 不发网络请求，只读 WidgetData 本地快照；深浅色跟随系统（values / values-night 资源）。
 */
class Widget4x2Provider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetRenderer.render4x2(context.applicationContext, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        WidgetRenderer.render4x2(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
    }
}

class Widget3x2Provider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetRenderer.render3x2(context.applicationContext, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        WidgetRenderer.render3x2(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
    }
}

class Widget5x2Provider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetRenderer.render5x2(context.applicationContext, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        WidgetRenderer.render5x2(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
    }
}

object WidgetRenderer {
    private const val CLICK_REQUEST = 1001

    /** 整块点击 → 打开 MainActivity 并定位「总览」页（无局部点击区）。 */
    private fun clickIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = "com.wbhub.manager.action.OPEN_OVERVIEW"
            putExtra(MainActivity.EXTRA_OPEN_OVERVIEW, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context, CLICK_REQUEST, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // ==================== 4×2 宽版 ====================

    fun render4x2(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val data = WidgetData.read(context) ?: JSONObject()
        val views = build4x2(context, data)
        ids.forEach { id -> mgr.updateAppWidget(id, views) }
    }

    private fun build4x2(context: Context, data: JSONObject): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_4x2)
        val now = System.currentTimeMillis()

        val hasAccounts = data.optBoolean("hasAccounts", false)
        val hasState = data.optBoolean("hasState", false)
        val validSum = data.optDouble("validSum", 0.0)
        val totalAll = data.optDouble("totalAll", 0.0)
        val usable = data.optInt("usable", 0)
        val abnormal = data.optInt("abnormal", 0)
        val disabled = data.optInt("disabled", 0)
        val savedAt = data.optLong("savedAt", 0L)
        val expiries = expiriesWithinWindow(data.optJSONArray("expiries"), now)

        // 左栏
        views.setTextViewText(R.id.w_meta, if (savedAt > 0L) "更新于 ${hourMinute(savedAt)}" else "")
        views.setTextViewText(R.id.w_valid, if (hasAccounts && hasState) fmtNum(validSum) else "—")
        val percent = if (hasAccounts && hasState && totalAll > 0.0) {
            (validSum / totalAll * 100.0).coerceIn(0.0, 100.0).roundToInt()
        } else 0
        views.setProgressBar(R.id.w_bar, 100, percent, false)
        views.setTextViewText(R.id.w_usable, usable.toString())
        views.setTextViewText(R.id.w_abnormal, abnormal.toString())
        views.setTextViewText(R.id.w_disabled, disabled.toString())
        views.setTextViewText(
            R.id.w_ratio,
            if (hasAccounts && hasState && totalAll > 0.0) String.format(Locale.getDefault(), "%.1f%%", validSum / totalAll * 100.0) else "—"
        )

        bindExpiryPanel(views, context, expiries, now, expiryRowIdsWide, hasAccounts, hasState)

        views.setOnClickPendingIntent(R.id.widget_root, clickIntent(context))
        return views
    }

    private fun bindExpiryRow(
        views: RemoteViews, context: Context, index: Int, item: JSONObject, now: Long,
        rowId: Int, barId: Int, nameId: Int, metaId: Int, amountId: Int
    ) {
        val expireAt = item.optLong("expireAt", 0L)
        val amount = item.optDouble("amount", 0.0)
        val alias = item.optString("alias", "—")
        val urgent = isUrgent(expireAt, now)
        val color = context.getColor(if (urgent) R.color.widget_red else R.color.widget_amber)
        views.setViewVisibility(rowId, android.view.View.VISIBLE)
        views.setInt(barId, "setBackgroundResource", if (urgent) R.drawable.widget_ebar_red else R.drawable.widget_ebar_amber)
        views.setTextViewText(nameId, alias)
        views.setTextViewText(metaId, "${monthDay(expireAt)} · ${remainLabel(expireAt, now)}")
        views.setTextColor(metaId, color)
        views.setTextViewText(amountId, fmtNum(amount))
        views.setTextColor(amountId, color)
    }

    /** 4×2 / 5×2：最多 3 张到期卡 */
    private val expiryRowIdsWide: Array<IntArray> = arrayOf(
        intArrayOf(R.id.w_exp1, R.id.w_ebar1, R.id.w_ename1, R.id.w_emeta1, R.id.w_eamt1),
        intArrayOf(R.id.w_exp2, R.id.w_ebar2, R.id.w_ename2, R.id.w_emeta2, R.id.w_eamt2),
        intArrayOf(R.id.w_exp3, R.id.w_ebar3, R.id.w_ename3, R.id.w_emeta3, R.id.w_eamt3)
    )

    /** 3×2：v1.3.1 起下半只显示 2 张积分卡（全宽单行）；v1.3.2 起卡内三列对齐（账号 / 时间 / 积分右对齐）+ 字号放大 */
    private val expiryRowIds3x2: Array<IntArray> = arrayOf(
        intArrayOf(R.id.w_exp1, R.id.w_ebar1, R.id.w_ename1, R.id.w_emeta1, R.id.w_eamt1),
        intArrayOf(R.id.w_exp2, R.id.w_ebar2, R.id.w_ename2, R.id.w_emeta2, R.id.w_eamt2)
    )

    /**
     * 「最近到期」面板：4×2 / 5×2 最多 3 张到期卡（rowIds = expiryRowIdsWide）；
     * 3×2 v1.3.1 起只显示 2 张积分卡（rowIds = expiryRowIds3x2）。
     * 每张套琥珀圆角高亮框；无到期 / 空态 / 尚未拉取时隐藏到期项，改显示绿色高亮框提示（v1.2.12）。
     */
    private fun bindExpiryPanel(
        views: RemoteViews, context: Context, expiries: List<JSONObject>, now: Long,
        rowIds: Array<IntArray>, hasAccounts: Boolean, hasState: Boolean
    ) {
        views.setTextViewText(R.id.w_expcount, "30 天内 ${expiries.size} 笔")
        if (expiries.isNotEmpty()) {
            for (i in rowIds.indices) {
                val ids = rowIds[i]
                if (i < expiries.size) {
                    bindExpiryRow(views, context, i, expiries[i], now, ids[0], ids[1], ids[2], ids[3], ids[4])
                    views.setViewVisibility(ids[0], android.view.View.VISIBLE)
                } else {
                    views.setViewVisibility(ids[0], android.view.View.GONE)
                }
            }
            views.setViewVisibility(R.id.w_noexp, android.view.View.GONE)
        } else {
            for (ids in rowIds) views.setViewVisibility(ids[0], android.view.View.GONE)
            views.setViewVisibility(R.id.w_noexp, android.view.View.VISIBLE)
            when {
                !hasAccounts -> {
                    views.setTextViewText(R.id.w_noexp_text, "点按此组件\n打开 App 添加账号")
                    views.setTextColor(R.id.w_noexp_text, context.getColor(R.color.widget_sub))
                }
                !hasState -> {
                    views.setTextViewText(R.id.w_noexp_text, "尚未拉取积分")
                    views.setTextColor(R.id.w_noexp_text, context.getColor(R.color.widget_sub))
                }
                else -> {
                    views.setTextViewText(R.id.w_noexp_text, "30 天内无到期")
                    views.setTextColor(R.id.w_noexp_text, context.getColor(R.color.widget_green))
                }
            }
        }
    }

    // ==================== 3×2 中宽版 ====================

    fun render3x2(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val data = WidgetData.read(context) ?: JSONObject()
        val views = build3x2(context, data)
        ids.forEach { id -> mgr.updateAppWidget(id, views) }
    }

    private fun build3x2(context: Context, data: JSONObject): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_3x2)
        val now = System.currentTimeMillis()

        val hasAccounts = data.optBoolean("hasAccounts", false)
        val hasState = data.optBoolean("hasState", false)
        val validSum = data.optDouble("validSum", 0.0)
        val totalAll = data.optDouble("totalAll", 0.0)
        val usable = data.optInt("usable", 0)
        val abnormal = data.optInt("abnormal", 0)
        val disabled = data.optInt("disabled", 0)
        val savedAt = data.optLong("savedAt", 0L)
        val expiries = expiriesWithinWindow(data.optJSONArray("expiries"), now)

        // 上半（v1.3.0 上下两栏：标题 / 有效积分 / 全宽进度条 / 状态行 + 有效占比）；下半 v1.3.1 起最近到期 2 张积分卡（v1.3.2 三列对齐 + 字号放大）
        views.setTextViewText(R.id.w_meta, if (savedAt > 0L) "更新于 ${hourMinute(savedAt)}" else "")
        views.setTextViewText(R.id.w_valid, if (hasAccounts && hasState) fmtNum(validSum) else "—")
        val percent = if (hasAccounts && hasState && totalAll > 0.0) {
            (validSum / totalAll * 100.0).coerceIn(0.0, 100.0).roundToInt()
        } else 0
        views.setProgressBar(R.id.w_bar, 100, percent, false)
        views.setTextViewText(R.id.w_usable, usable.toString())
        views.setTextViewText(R.id.w_abnormal, abnormal.toString())
        views.setTextViewText(R.id.w_disabled, disabled.toString())
        views.setTextViewText(
            R.id.w_ratio,
            if (hasAccounts && hasState && totalAll > 0.0) String.format(Locale.getDefault(), "%.1f%%", validSum / totalAll * 100.0) else "—"
        )

        bindExpiryPanel(views, context, expiries, now, expiryRowIds3x2, hasAccounts, hasState)

        views.setOnClickPendingIntent(R.id.widget_root, clickIntent(context))
        return views
    }

    // ==================== 5×2 超宽版 ====================

    fun render5x2(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val data = WidgetData.read(context) ?: JSONObject()
        val views = build5x2(context, data)
        ids.forEach { id -> mgr.updateAppWidget(id, views) }
    }

    private fun build5x2(context: Context, data: JSONObject): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_5x2)
        val now = System.currentTimeMillis()

        val hasAccounts = data.optBoolean("hasAccounts", false)
        val hasState = data.optBoolean("hasState", false)
        val validSum = data.optDouble("validSum", 0.0)
        val totalAll = data.optDouble("totalAll", 0.0)
        val usable = data.optInt("usable", 0)
        val abnormal = data.optInt("abnormal", 0)
        val disabled = data.optInt("disabled", 0)
        val savedAt = data.optLong("savedAt", 0L)
        val expiries = expiriesWithinWindow(data.optJSONArray("expiries"), now)

        // 左栏（同 4×2）
        views.setTextViewText(R.id.w_meta, if (savedAt > 0L) "更新于 ${hourMinute(savedAt)}" else "")
        views.setTextViewText(R.id.w_valid, if (hasAccounts && hasState) fmtNum(validSum) else "—")
        val percent = if (hasAccounts && hasState && totalAll > 0.0) {
            (validSum / totalAll * 100.0).coerceIn(0.0, 100.0).roundToInt()
        } else 0
        views.setProgressBar(R.id.w_bar, 100, percent, false)
        views.setTextViewText(R.id.w_usable, usable.toString())
        views.setTextViewText(R.id.w_abnormal, abnormal.toString())
        views.setTextViewText(R.id.w_disabled, disabled.toString())
        views.setTextViewText(
            R.id.w_ratio,
            if (hasAccounts && hasState && totalAll > 0.0) String.format(Locale.getDefault(), "%.1f%%", validSum / totalAll * 100.0) else "—"
        )

        bindExpiryPanel(views, context, expiries, now, expiryRowIdsWide, hasAccounts, hasState)

        views.setOnClickPendingIntent(R.id.widget_root, clickIntent(context))
        return views
    }

    // ==================== 取数与格式化 ====================

    /** 快照里的到期列表 → 30 天内（含今日到期 / 已到期），按到期时间升序。 */
    private fun expiriesWithinWindow(arr: JSONArray?, now: Long): List<JSONObject> {
        if (arr == null) return emptyList()
        val out = ArrayList<JSONObject>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val expireAt = o.optLong("expireAt", 0L)
            if (expireAt > 0L && expireAt - now <= WidgetData.WINDOW_MS) out.add(o)
        }
        out.sortBy { it.optLong("expireAt", 0L) }
        return out
    }

    /** 今日到期（或已到期）→ 红；其余 30 天内 → 琥珀。 */
    private fun isUrgent(expireAt: Long, now: Long): Boolean = expireAt - now < WidgetData.DAY_MS

    private fun remainLabel(expireAt: Long, now: Long): String {
        val diff = expireAt - now
        return when {
            diff <= 0L -> "已到期"
            diff < WidgetData.DAY_MS -> "今日到期"
            else -> "剩 ${diff / WidgetData.DAY_MS} 天"
        }
    }

    private fun monthDay(ms: Long): String = SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(ms))

    private fun hourMinute(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

    /** 千分位 + 最多两位小数（与预览一致：15,197.44 / 1,200 / 860）；负值显示「—」。 */
    private fun fmtNum(value: Double): String {
        if (value < 0.0) return "—"
        val rounded = Math.round(value * 100.0) / 100.0
        return DecimalFormat("#,##0.##").format(rounded)
    }
}
