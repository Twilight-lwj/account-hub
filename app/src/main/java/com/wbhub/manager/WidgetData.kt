package com.wbhub.manager

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 桌面小组件数据层（v1.2.8）：
 * 把 App 内的账号 + 实时状态压成一份「展示摘要」存进普通 SharedPreferences（wbhub_widget），
 * 并主动推送给已添加的 AppWidget（无需网络、不依赖 Activity 内存）。
 *
 * 摘要只含展示所需汇总与账号别名，不含任何令牌 / 凭据 / openId / UID。
 * 写入时机：MainActivity.refreshAll()（账号 / 状态每次变化后）。
 */
object WidgetData {
    private const val PREFS = "wbhub_widget"
    private const val KEY_SNAPSHOT = "snapshot"

    /** 一天的毫秒数：到期着色与「30 天内」口径共用。 */
    const val DAY_MS = 86_400_000L
    /** 「30 天内到期」窗口。 */
    const val WINDOW_MS = 30L * DAY_MS

    fun publish(context: Context, accounts: List<AccountProfile>, states: Map<String, LiveState>) {
        val ctx = context.applicationContext
        val snapshot = buildSnapshot(accounts, states)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SNAPSHOT, snapshot.toString())
            .apply()
        updateAll(ctx)
    }

    fun read(context: Context): JSONObject? = try {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SNAPSHOT, null)
            ?.let { JSONObject(it) }
    } catch (e: Exception) {
        null
    }

    private fun buildSnapshot(accounts: List<AccountProfile>, states: Map<String, LiveState>): JSONObject {
        // 状态口径与总览页一致：停用 = 手动停用；异常 = 未停用且状态判定异常；其余为可用
        val disabledCount = accounts.count { it.disabled }
        val abnormalCount = accounts.count { !it.disabled && states[it.id]?.abnormal == true }
        val usableCount = accounts.size - disabledCount - abnormalCount

        // 积分口径与总览页一致：总积分（含已用 / 过期 / 未用）与有效剩余积分
        val totalAll = accounts.sumOf { states[it.id]?.totalAllCredits?.takeIf { v -> v >= 0.0 } ?: 0.0 }
        val validSum = accounts.sumOf { states[it.id]?.validCredits?.takeIf { v -> v >= 0.0 } ?: 0.0 }
        val hasState = accounts.any { (states[it.id]?.validCredits ?: -1.0) >= 0.0 }

        // 最近到期：同总览「积分到期提醒」（最近到期日当天实际到期，缺失时回退 30 天累计），按到期时间升序
        val expiries = accounts.mapNotNull { acc ->
            val st = states[acc.id] ?: return@mapNotNull null
            val actual = st.nearestExpireCredits
            val shown = if (actual > 0.0) actual else st.expiringSoonCredits
            val nearest = st.nearestExpireAt
            if (shown > 0.0 && nearest > 0L) Triple(acc.alias, shown, nearest) else null
        }.sortedBy { it.third }.map { (alias, amount, expireAt) ->
            JSONObject().apply {
                put("alias", alias)
                put("amount", amount)
                put("expireAt", expireAt)
            }
        }

        return JSONObject().apply {
            put("savedAt", System.currentTimeMillis())
            put("hasAccounts", accounts.isNotEmpty())
            put("hasState", hasState)
            put("validSum", validSum)
            put("totalAll", totalAll)
            put("usable", usableCount)
            put("abnormal", abnormalCount)
            put("disabled", disabledCount)
            put("expiries", JSONArray().apply { expiries.forEach { put(it) } })
        }
    }

    /** 主动推送：对四个尺寸的已添加组件逐个重绘（只读本地快照，不触网）。 */
    fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids5 = mgr.getAppWidgetIds(ComponentName(context, Widget5x2Provider::class.java))
        if (ids5.isNotEmpty()) WidgetRenderer.render5x2(context, mgr, ids5)
        val ids4 = mgr.getAppWidgetIds(ComponentName(context, Widget4x2Provider::class.java))
        if (ids4.isNotEmpty()) WidgetRenderer.render4x2(context, mgr, ids4)
        val ids3 = mgr.getAppWidgetIds(ComponentName(context, Widget3x2Provider::class.java))
        if (ids3.isNotEmpty()) WidgetRenderer.render3x2(context, mgr, ids3)
        val ids2 = mgr.getAppWidgetIds(ComponentName(context, Widget2x2Provider::class.java))
        if (ids2.isNotEmpty()) WidgetRenderer.render2x2(context, mgr, ids2)
    }
}
