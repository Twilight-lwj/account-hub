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
 * 桌面小组件「账户总览」四个尺寸（v1.2.8 起；v1.2.9 新增 5×2；v1.2.10 新增 3×2）：
 *   5×2 超宽版：左栏 标题 / 有效积分 / 占比条 / 状态行 / 有效占比；右栏 最近到期 3 条
 *   4×2 宽版：左栏同 5×2；右栏 最近到期 2 条
 *   3×2 中宽版：左栏同 4×2（字号收窄）；右栏 最近到期 1 条
 *   2×2 紧凑：标题 / 有效积分 / 状态行 / 底部最近到期 1 条提示块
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

class Widget2x2Provider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetRenderer.render2x2(context.applicationContext, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        WidgetRenderer.render2x2(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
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

        // 右栏：最近到期（最多 2 条）
        views.setTextViewText(R.id.w_expcount, "30 天内 ${expiries.size} 笔")
        if (expiries.isNotEmpty()) {
            bindExpiryRow(views, context, 0, expiries[0], now,
                R.id.w_exp1, R.id.w_ebar1, R.id.w_ename1, R.id.w_emeta1, R.id.w_eamt1)
            val hasSecond = expiries.size >= 2
            if (hasSecond) {
                bindExpiryRow(views, context, 1, expiries[1], now,
                    R.id.w_exp2, R.id.w_ebar2, R.id.w_ename2, R.id.w_emeta2, R.id.w_eamt2)
            }
            views.setViewVisibility(R.id.w_exp2, if (hasSecond) android.view.View.VISIBLE else android.view.View.GONE)
            views.setViewVisibility(R.id.w_exphair, if (hasSecond) android.view.View.VISIBLE else android.view.View.GONE)
            views.setViewVisibility(R.id.w_noexp, android.view.View.GONE)
        } else {
            views.setViewVisibility(R.id.w_exp1, android.view.View.GONE)
            views.setViewVisibility(R.id.w_exp2, android.view.View.GONE)
            views.setViewVisibility(R.id.w_exphair, android.view.View.GONE)
            views.setViewVisibility(R.id.w_noexp, android.view.View.VISIBLE)
            when {
                !hasAccounts -> {
                    views.setTextViewText(R.id.w_noexp, "点按此组件 打开 App 添加账号")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_sub))
                }
                !hasState -> {
                    views.setTextViewText(R.id.w_noexp, "尚未拉取积分")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_sub))
                }
                else -> {
                    views.setTextViewText(R.id.w_noexp, "30 天内无到期")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_green))
                }
            }
        }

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

        // 左栏（同 4×2，字号按 3×2 收窄）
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

        // 右栏：最近到期（最多 1 条）
        views.setTextViewText(R.id.w_expcount, "30 天内 ${expiries.size} 笔")
        if (expiries.isNotEmpty()) {
            bindExpiryRow(views, context, 0, expiries[0], now,
                R.id.w_exp1, R.id.w_ebar1, R.id.w_ename1, R.id.w_emeta1, R.id.w_eamt1)
            views.setViewVisibility(R.id.w_noexp, android.view.View.GONE)
        } else {
            views.setViewVisibility(R.id.w_exp1, android.view.View.GONE)
            views.setViewVisibility(R.id.w_noexp, android.view.View.VISIBLE)
            when {
                !hasAccounts -> {
                    views.setTextViewText(R.id.w_noexp, "点按此组件\n打开 App 添加账号")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_sub))
                }
                !hasState -> {
                    views.setTextViewText(R.id.w_noexp, "尚未拉取积分")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_sub))
                }
                else -> {
                    views.setTextViewText(R.id.w_noexp, "30 天内无到期")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_green))
                }
            }
        }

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

        // 右栏：最近到期（最多 3 条）
        views.setTextViewText(R.id.w_expcount, "30 天内 ${expiries.size} 笔")
        val rowIds = arrayOf(
            intArrayOf(R.id.w_exp1, R.id.w_ebar1, R.id.w_ename1, R.id.w_emeta1, R.id.w_eamt1),
            intArrayOf(R.id.w_exp2, R.id.w_ebar2, R.id.w_ename2, R.id.w_emeta2, R.id.w_eamt2),
            intArrayOf(R.id.w_exp3, R.id.w_ebar3, R.id.w_ename3, R.id.w_emeta3, R.id.w_eamt3)
        )
        if (expiries.isNotEmpty()) {
            for (i in rowIds.indices) {
                val idsRow = rowIds[i]
                if (i < expiries.size) {
                    bindExpiryRow(views, context, i, expiries[i], now, idsRow[0], idsRow[1], idsRow[2], idsRow[3], idsRow[4])
                    views.setViewVisibility(idsRow[0], android.view.View.VISIBLE)
                } else {
                    views.setViewVisibility(idsRow[0], android.view.View.GONE)
                }
            }
            views.setViewVisibility(R.id.w_exphair, if (expiries.size >= 2) android.view.View.VISIBLE else android.view.View.GONE)
            views.setViewVisibility(R.id.w_exphair2, if (expiries.size >= 3) android.view.View.VISIBLE else android.view.View.GONE)
            views.setViewVisibility(R.id.w_noexp, android.view.View.GONE)
        } else {
            for (idsRow in rowIds) views.setViewVisibility(idsRow[0], android.view.View.GONE)
            views.setViewVisibility(R.id.w_exphair, android.view.View.GONE)
            views.setViewVisibility(R.id.w_exphair2, android.view.View.GONE)
            views.setViewVisibility(R.id.w_noexp, android.view.View.VISIBLE)
            when {
                !hasAccounts -> {
                    views.setTextViewText(R.id.w_noexp, "点按此组件 打开 App 添加账号")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_sub))
                }
                !hasState -> {
                    views.setTextViewText(R.id.w_noexp, "尚未拉取积分")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_sub))
                }
                else -> {
                    views.setTextViewText(R.id.w_noexp, "30 天内无到期")
                    views.setTextColor(R.id.w_noexp, context.getColor(R.color.widget_green))
                }
            }
        }

        views.setOnClickPendingIntent(R.id.widget_root, clickIntent(context))
        return views
    }

    // ==================== 2×2 紧凑 ====================

    fun render2x2(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val data = WidgetData.read(context) ?: JSONObject()
        val views = build2x2(context, data)
        ids.forEach { id -> mgr.updateAppWidget(id, views) }
    }

    private fun build2x2(context: Context, data: JSONObject): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_2x2)
        val now = System.currentTimeMillis()

        val hasAccounts = data.optBoolean("hasAccounts", false)
        val hasState = data.optBoolean("hasState", false)
        val validSum = data.optDouble("validSum", 0.0)
        val usable = data.optInt("usable", 0)
        val abnormal = data.optInt("abnormal", 0)
        val disabled = data.optInt("disabled", 0)
        val expiries = expiriesWithinWindow(data.optJSONArray("expiries"), now)

        views.setTextViewText(R.id.w2_title, "账户总览")
        views.setTextViewText(R.id.w2_valid, if (hasAccounts && hasState) fmtNum(validSum) else "—")
        views.setTextViewText(R.id.w2_usable, usable.toString())
        views.setTextViewText(R.id.w2_abnormal, abnormal.toString())
        views.setTextViewText(R.id.w2_disabled, disabled.toString())

        if (!hasAccounts) {
            // 空态：还没有账号（点按添加）
            views.setTextViewText(R.id.w2_lbl, "还没有账号")
            views.setViewVisibility(R.id.w2_strow, android.view.View.GONE)
            views.setInt(R.id.w2_expbox, "setBackgroundResource", R.drawable.widget_expbox_green)
            views.setInt(R.id.w2_ebar, "setBackgroundResource", R.drawable.widget_ebar_green)
            views.setTextViewText(R.id.w2_elbl, "点按此组件")
            views.setTextViewText(R.id.w2_eval, "打开 App 添加账号")
            views.setTextColor(R.id.w2_eval, context.getColor(R.color.widget_green))
        } else {
            views.setTextViewText(R.id.w2_lbl, if (hasState) "有效积分" else "尚未拉取积分")
            views.setViewVisibility(R.id.w2_strow, android.view.View.VISIBLE)
            if (expiries.isNotEmpty()) {
                val first = expiries[0]
                val expireAt = first.optLong("expireAt", 0L)
                val urgent = isUrgent(expireAt, now)
                views.setInt(R.id.w2_expbox, "setBackgroundResource", R.drawable.widget_expbox_amber)
                views.setInt(R.id.w2_ebar, "setBackgroundResource", if (urgent) R.drawable.widget_ebar_red else R.drawable.widget_ebar_amber)
                views.setTextViewText(R.id.w2_elbl, "最近到期 · ${remainLabel(expireAt, now)}")
                views.setTextViewText(R.id.w2_eval, "${first.optString("alias", "—")} · ${fmtNum(first.optDouble("amount", 0.0))}")
                views.setTextColor(R.id.w2_eval, context.getColor(if (urgent) R.color.widget_red else R.color.widget_amber))
            } else if (hasState) {
                views.setInt(R.id.w2_expbox, "setBackgroundResource", R.drawable.widget_expbox_green)
                views.setInt(R.id.w2_ebar, "setBackgroundResource", R.drawable.widget_ebar_green)
                views.setTextViewText(R.id.w2_elbl, "最近到期")
                views.setTextViewText(R.id.w2_eval, "30 天内无到期")
                views.setTextColor(R.id.w2_eval, context.getColor(R.color.widget_green))
            } else {
                views.setInt(R.id.w2_expbox, "setBackgroundResource", R.drawable.widget_expbox_green)
                views.setInt(R.id.w2_ebar, "setBackgroundResource", R.drawable.widget_ebar_green)
                views.setTextViewText(R.id.w2_elbl, "最近到期")
                views.setTextViewText(R.id.w2_eval, "尚未拉取积分")
                views.setTextColor(R.id.w2_eval, context.getColor(R.color.widget_sub))
            }
        }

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
