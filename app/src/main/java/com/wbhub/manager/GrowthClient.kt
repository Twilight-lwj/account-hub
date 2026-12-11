package com.wbhub.manager

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * WorkBuddy 成长中心增量签到。
 *
 * 协议移植自 hzw190/checkinhub 的 checkin/workbuddy/tasks.py（MIT License），
 * 只保留「接任务 / 领奖 / 抽奖 / 盲盒 / 礼包 / 补签 / 连签兑换」等幂等动作；
 * 不实现依赖 POST /v2/report 构造遥测事件、或调用 webchat 自动对话来计数的一类任务
 * （属于模拟用户行为，账号风控与服务条款风险明显更高）。
 *
 * 本项目扫码登录得到的 Bearer token 与 checkinhub 的「手机号:AT:RT」同属
 * www.workbuddy.cn 的登录态，端点可直接复用，不需要用户再提供一份凭据。
 */
object GrowthClient {
    private const val BASE = "https://www.workbuddy.cn"
    private const val UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) WorkBuddy/5.5.4 Chrome/138.0.7204.251 Safari/537.36")

    data class Summary(
        val total: Int,
        val claimed: Int,
        val level: Int,
        val lines: List<String>
    )

    /** 顺序与 checkinhub 一致，跳过所有需要伪造行为的任务。 */
    fun run(token: TokenBundle, onLine: (String) -> Unit): Summary {
        val lines = mutableListOf<String>()
        val log: (String) -> Unit = { s -> lines.add(s); onLine(s) }

        acceptTasks(token, log)
        lottery(token, log)
        blindbox(token, log)
        giftAndCompensation(token, log)
        makeupCard(token, log)
        redeemTiers(token, log)
        firstBuddy(token, log)
        badges(token, log)
        val (total, claimed) = claimAll(token, log)
        val level = profile(token) ?: 0
        return Summary(total, claimed, level, lines)
    }

    // ---------- 任务列表 ----------

    private fun tasks(token: TokenBundle): List<JSONObject> {
        val payload = get(token, "/v2/activity/growth/tasks") ?: return emptyList()
        val arr = (payload.optJSONObject("data") ?: payload).optJSONArray("tasks") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    private fun acceptTasks(token: TokenBundle, log: (String) -> Unit) {
        val todo = tasks(token).mapNotNull { t ->
            val code = t.optString("task_code")
            code.takeIf { it.isNotBlank() && t.optString("accept_status") == "not_accepted" }
        }
        if (todo.isEmpty()) { log("接任务：无待接任务"); return }
        val body = JSONObject().put("task_codes", JSONArray(todo))
        val res = post(token, "/v2/activity/growth/tasks/accept", body)
        log(if (res != null) "接任务：提交 ${todo.size} 项" else "接任务：请求失败")
    }

    private fun claimAll(token: TokenBundle, log: (String) -> Unit): Pair<Int, Int> {
        val all = tasks(token)
        val done = all.filter { it.optString("accept_status") == "completed" }
        done.forEach { t ->
            post(token, "/v2/activity/growth/tasks/${t.optString("task_code")}/claim", JSONObject())
            try { Thread.sleep(700) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
        val after = tasks(token)
        val finished = after.count { it.optString("accept_status") in setOf("completed", "claimed") }
        log("领奖：${done.size} 项 · 任务进度 $finished/${after.size}")
        return after.size to finished
    }

    // ---------- 抽奖 / 盲盒 ----------

    private fun lottery(token: TokenBundle, log: (String) -> Unit) {
        val d = (get(token, "/v2/activity/growth/lottery/chances")?.optJSONObject("data")) ?: JSONObject()
        val chances = (d.optInt("balance", d.optInt("chances", d.optInt("remaining", 0)))).coerceAtMost(5)
        if (chances <= 0) { log("抽奖：无可用次数"); return }
        repeat(chances) { i ->
            if (i > 0) pause(1500)
            val res = post(token, "/v2/activity/growth/lottery/draw",
                JSONObject().put("client_token", "draw-${UUID.randomUUID()}")) ?: return
            val name = (res.optJSONObject("data") ?: JSONObject()).optString("prize_name", "奖励")
            log("抽奖：${if (res.optInt("code", -1) == 0) name else "未中奖"}")
        }
    }

    private fun blindbox(token: TokenBundle, log: (String) -> Unit) {
        val quota = (get(token, "/v2/activity/growth/buddy/quota")?.optJSONObject("data")) ?: JSONObject()
        val affordable = quota.optInt("affordable", 0).coerceAtMost(5)
        if (affordable <= 0) { log("盲盒：能量不足"); return }
        repeat(affordable) {
            val res = post(token, "/v2/activity/growth/buddy/open", JSONObject().put("count", 1)) ?: return
            val results = (res.optJSONObject("data") ?: JSONObject()).optJSONArray("results")
            val item = results?.optJSONObject(0)?.optJSONObject("instance") ?: JSONObject()
            log("盲盒：${item.optString("name", "开启成功")}")
            pause(1200)
        }
    }

    // ---------- 礼包 / 补偿 / 补签 / 连签兑换 ----------

    private fun giftAndCompensation(token: TokenBundle, log: (String) -> Unit) {
        val gift = post(token, "/billing/meter/claim-gift", JSONObject())
        if (gift?.optInt("code", -1) == 0)
            log("新手礼包：+${(gift.optJSONObject("data") ?: JSONObject()).optString("credit", "0")} 积分")
        val comp = post(token, "/billing/meter/claim-compensation", JSONObject())
        if (comp?.optInt("code", -1) == 0)
            log("补偿礼包：+${(comp.optJSONObject("data") ?: JSONObject()).optString("credit", "0")} 积分")
    }

    private fun makeupCard(token: TokenBundle, log: (String) -> Unit) {
        val cells = (get(token, "/v2/activity/growth/heatmap")?.optJSONObject("data"))?.optJSONArray("cells")
            ?: JSONArray()
        val cards = (get(token, "/v2/activity/growth/streak")?.optJSONObject("data"))
            ?.optJSONObject("makeup_cards") ?: JSONObject()
        val yesterday = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
            .format(Date(System.currentTimeMillis() - 86_400_000L))
        var missed = false
        for (i in 0 until cells.length()) {
            val c = cells.optJSONObject(i) ?: continue
            if (c.optString("date").take(10) == yesterday && c.optInt("score", 0) == 0) { missed = true; break }
        }
        when {
            !missed -> log("补签：昨日无漏签")
            cards.optInt("balance", 0) <= 0 -> log("补签：昨日漏签但无补签卡")
            else -> {
                val res = post(token, "/v2/activity/growth/makeup-cards/use",
                    JSONObject().put("target_date", yesterday))
                log("补签：${if (res?.optInt("code", -1) == 0) "成功，连签保住" else "接口未确认"}")
            }
        }
    }

    private fun redeemTiers(token: TokenBundle, log: (String) -> Unit) {
        listOf("7d" to 7, "14d" to 14, "28d" to 28).forEach { (tier, _) ->
            val res = post(token, "/v2/activity/growth/redeem",
                JSONObject().put("tier", tier).put("client_token", "redeem-$tier-${UUID.randomUUID()}"))
            if (res?.optInt("code", -1) == 0) log("连签兑换 $tier：成功")
            pause(800)
        }
    }

    private fun firstBuddy(token: TokenBundle, log: (String) -> Unit) {
        val done = tasks(token).any {
            it.optString("task_code") == "first_buddy" && it.optString("accept_status") in setOf("completed", "claimed")
        }
        if (done) return
        val res = post(token, "/v2/activity/growth/buddy/first", JSONObject())
        if (res?.optInt("code", -1) == 0) log("首只 Buddy：领取成功")
    }

    private fun badges(token: TokenBundle, log: (String) -> Unit) {
        val d = (get(token, "/v2/activity/growth/badges")?.optJSONObject("data")) ?: JSONObject()
        val arr = d.optJSONArray("badges") ?: d.optJSONArray("list") ?: JSONArray()
        var n = 0
        for (i in 0 until arr.length()) if (arr.optJSONObject(i)?.optBoolean("earned", false) == true) n++
        log("徽章：$n 枚")
    }

    private fun profile(token: TokenBundle): Int? =
        (get(token, "/v2/activity/growth/profile")?.optJSONObject("data"))?.optInt("level")

    // ---------- HTTP ----------

    private fun get(token: TokenBundle, path: String): JSONObject? = request("GET", path, token, null)
    private fun post(token: TokenBundle, path: String, body: JSONObject): JSONObject? =
        request("POST", path, token, body.toString())

    private fun request(method: String, path: String, token: TokenBundle, body: String?): JSONObject? = try {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 20_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("Authorization", "Bearer ${token.accessToken}")
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Accept", "application/json, text/plain, */*")
        conn.setRequestProperty("Origin", BASE)
        conn.setRequestProperty("Referer", "$BASE/profile/growth-center")
        conn.setRequestProperty("User-Agent", UA)
        conn.setRequestProperty("X-Request-ID", UUID.randomUUID().toString().replace("-", ""))
        if (body != null) {
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) null else JSONObject(text)
    } catch (_: Exception) { null }

    private fun pause(ms: Long) {
        try { Thread.sleep(ms) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }
}
