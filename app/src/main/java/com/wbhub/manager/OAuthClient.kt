package com.wbhub.manager

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.UUID

/** 授权已发出但服务端还没落库，稍后重试同一个 state 即可。 */
class LoginPending(val code: Int) : Exception("等待授权：$code")

/** 许可类/席位类终态拒绝，重试无效。 */
class LoginFatal(val code: Int, val reason: String) : Exception("$code $reason")

data class AuthChallenge(val state: String, val authUrl: String)
data class LoginResult(val uid: String, val nickname: String, val domain: String, val token: TokenBundle)

/**
 * 扫码登录客户端。
 *
 * 端点与请求头参照用户提供的 WorkBuddy 自动签到 v1.3.4 模块（bin/wbsign.sh）：
 *   1. POST /v2/plugin/auth/state?platform=workbuddy  取 state + authUrl
 *   2. 二维码内容是 authUrl，用 WorkBuddy App 扫码并在 App 内确认
 *   3. GET  /v2/plugin/auth/token?state=...          取 accessToken
 *   4. GET  /v2/plugin/login/account?state=...       取 uid / nickname / domain
 * 这些是第三方模块使用的非公开端点，不是开放平台 OAuth 2.1 文档接口，稳定性不保证。
 */
object OAuthClient {
    private const val API_BASE = "https://copilot.tencent.com"
    private const val TRAVEL_BASE = "https://www.workbuddy.cn"
    private const val DEFAULT_DOMAIN = "www.codebuddy.cn"
    private const val UA = "WorkBuddy/5.11.3 WorkBuddy/5.11.3 CLI/2.176.0"

    private val noAuthHeaders = mapOf(
        "X-No-User-Id" to "true",
        "X-No-Enterprise-Id" to "true",
        "X-No-Department-Info" to "true",
        "X-No-Authorization" to "true"
    )
    private val accountHeaders = mapOf(
        "X-Domain" to "www.workbuddy.cn",
        "X-No-User-Id" to "true",
        "X-No-Enterprise-Id" to "true",
        "X-No-Department-Info" to "true"
    )

    // ---------- 扫码登录 ----------

    fun requestAuthState(): AuthChallenge {
        val headers = mutableMapOf<String, String>()
        headers["X-Domain"] = "www.workbuddy.cn"
        headers["X-Custom-Channel-Id"] = "unknown"
        headers.putAll(noAuthHeaders)
        val raw = http(
            "POST",
            "$API_BASE/v2/plugin/auth/state?platform=workbuddy",
            body = "{}",
            headers = headers
        )
        val obj = JSONObject(raw)
        val state = firstString(obj, "state")
        val authUrl = firstString(obj, "authUrl")
        if (state.isBlank() || authUrl.isBlank()) {
            throw IllegalStateException(
                "授权端点未返回 state/authUrl：code=${firstLong(obj, "code")} ${firstString(obj, "msg")}".trim()
            )
        }
        return AuthChallenge(state, decorateAuthUrl(authUrl))
    }

    /** 按参考模块做法补齐 version 与 loginSessionId；不伪造设备指纹。 */
    private fun decorateAuthUrl(url: String): String {
        var result = url
        if (!result.contains("version=")) {
            result += (if (result.contains("?")) "&" else "?") + "version=5.11.3"
        }
        if (!result.contains("loginSessionId=")) {
            result += (if (result.contains("?")) "&" else "?") + "loginSessionId=${UUID.randomUUID()}"
        }
        return result
    }

    fun pollLogin(state: String): LoginResult {
        val tokenRaw = http(
            "GET",
            "$API_BASE/v2/plugin/auth/token?state=$state",
            headers = noAuthHeaders
        )
        val tokenObj = JSONObject(tokenRaw)
        val tokenCode = firstLong(tokenObj, "code").toInt()
        val accessToken = firstString(tokenObj, "accessToken").ifBlank {
            firstString(tokenObj, "access_token")
        }
        if (accessToken.isBlank()) {
            if (tokenCode == 11217 || tokenCode == 12151) throw LoginPending(tokenCode)
            if (tokenCode == 12005 || tokenCode == 11212 || tokenCode == 11216) {
                throw LoginFatal(tokenCode, firstString(tokenObj, "msg"))
            }
            throw IllegalStateException("取令牌失败 code=$tokenCode ${firstString(tokenObj, "msg")}".trim())
        }

        val accountRaw = http(
            "GET",
            "$API_BASE/v2/plugin/login/account?state=$state",
            token = accessToken,
            headers = accountHeaders
        )
        val accountObj = JSONObject(accountRaw)
        val accountCode = firstLong(accountObj, "code").toInt()
        if (accountCode == 12151 || accountCode == 11217) throw LoginPending(accountCode)
        if (accountCode == 12005 || accountCode == 11212 || accountCode == 11216) {
            throw LoginFatal(accountCode, firstString(accountObj, "msg"))
        }
        val uid = firstString(accountObj, "uid").ifBlank { firstString(tokenObj, "uid") }
        val nickname = firstString(accountObj, "nickname")
            .ifBlank { firstString(accountObj, "nickName") }
            .ifBlank { "WorkBuddy用户" }
        val domain = firstString(tokenObj, "domain").ifBlank { DEFAULT_DOMAIN }
        if (uid.isBlank()) throw IllegalStateException("账号信息未返回 uid")

        val token = TokenBundle(
            accessToken = accessToken,
            refreshToken = "",
            tokenType = "Bearer",
            expiresIn = 0L,
            expiresAt = Long.MAX_VALUE,
            scope = "",
            openId = uid,
            nickname = nickname,
            avatar = "",
            domain = domain
        )
        return LoginResult(uid, nickname, domain, token)
    }

    // ---------- 实时状态 ----------

    fun fetchState(token: TokenBundle): LiveState {
        val domain = token.domain.ifBlank { DEFAULT_DOMAIN }
        var state = LiveState()
        val errors = mutableListOf<String>()
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
            .format(java.util.Date())

        // 签到侧：官方字段是 today_credit，不存在 today_earned。
        // 「今日获得」的签到部分 = today_credit，且仅今日已签时计入。
        var todayCheckedIn = false
        var todayCredit = 0L
        try {
            val obj = JSONObject(
                http(
                    "POST",
                    "https://$domain/v2/billing/meter/checkin-activity-status",
                    token.accessToken,
                    "{}",
                    headers = meterHeaders(token),
                    omitRequestId = true
                )
            )
            todayCheckedIn = firstBool(obj, "today_checked_in")
            todayCredit = firstLong(obj, "today_credit")
            state = state.copy(
                totalCredits = firstLong(obj, "total_credits"),
                streakDays = firstLong(obj, "streak_days"),
                todayCheckedIn = todayCheckedIn,
                todayCredit = todayCredit,
                earnedCheckin = if (todayCheckedIn) todayCredit else 0L
            )
        } catch (e: Exception) {
            errors.add("签到状态：${e.message ?: "未知"}")
        }

        // 积分余额 + 有效期：POST /billing/meter/get-user-resource-summary（路径不带 /v2，带 /v2 会 404）
        // data.TotalCredits 与客户端顶部「剩余积分」一致；data.CreditGroups 给出四类分档。
        // 逐笔到期在 copilot 侧 /v2/billing/meter/get-user-resource 的 data.Response.Data.Accounts。
        try {
            val detail = fetchCreditDetail(token)
            state = state.copy(
                creditBalance = detail.valid,
                validCredits = detail.valid,
                totalAllCredits = detail.totalAll,
                creditSlices = detail.slices,
                nearestExpireAt = detail.nearestExpireAt,
                expiringSoonCredits = detail.expiringSoon,
                nearestExpireCredits = detail.nearestExpireCredits,
                creditRaw = detail.raw
            )
            if (detail.error.isNotBlank()) errors.add("积分有效期：${detail.error}")
        } catch (e: Exception) {
            errors.add("积分余额：${e.message ?: "未知"}")
        }

        try {
            val obj = JSONObject(
                http("GET", "https://$domain/v2/activity/growth/buddy/info", token.accessToken)
            )
            // 参考模块取 name；location/buddy 作为兼容
            state = state.copy(
                buddy = firstString(obj, "name")
                    .ifBlank { firstString(obj, "buddy") }
            )
        } catch (e: Exception) {
            errors.add("猫咪信息：${e.message ?: "未知"}")
        }

        var serverNow = 0L
        try {
            val obj = JSONObject(
                http("GET", "$TRAVEL_BASE/activity/growth/buddy/travel/status", token.accessToken)
            )
            serverNow = firstLong(obj, "server_now")
            val arriveAt = firstLong(obj, "arrive_at")
            // arrive_at 是绝对时间戳，剩余秒数 = arrive_at - server_now（参考模块口径）
            val remaining = if (arriveAt > 0L && serverNow > 0L) (arriveAt - serverNow).coerceAtLeast(0L) else 0L
            // location 可能是嵌套对象 {"id":5,"name":"..."}，firstString 取不到，需下钻 name
            val locObj = findValue(obj, "location")
            val locName = firstString(locObj, "name")
                .ifBlank { firstString(obj, "travel_location") }
                .ifBlank { firstString(obj, "location") }
            state = state.copy(
                travelState = firstString(obj, "state"),
                travelLocation = locName,
                travelRemaining = remaining,
                travelReward = firstLong(obj, "reward_credit"),
                travelLimit = firstBool(obj, "daily_limit_reached")
            )
        } catch (e: Exception) {
            errors.add("旅行状态：${e.message ?: "未知"}")
        }

        // 今日旅行奖励：GET /travel/records，按 travel_date == 今天汇总 reward_credit。
        // 官方无聚合字段、无积分流水接口，这是参考模块验证过的精确口径。
        try {
            val obj = JSONObject(
                http("GET", "$TRAVEL_BASE/activity/growth/buddy/travel/records?page_size=100", token.accessToken)
            )
            val records = travelRecords(obj)
            var sum = 0L
            var count = 0
            records.forEach { rec ->
                val date = firstString(rec, "travel_date")
                if (date == today) {
                    sum += firstLong(rec, "reward_credit")
                    count++
                }
            }
            state = state.copy(earnedTravel = sum, travelRecordsToday = count)
        } catch (e: Exception) {
            errors.add("旅行记录：${e.message ?: "未知"}")
        }

        // 今日获得合计 = 签到积分（今日已签才计入）+ 今日旅行奖励
        val total = state.earnedCheckin + state.earnedTravel
        // 风控 / 账号有效性检测：错误文本命中风控信号，或积分有效性检测失败（未取到有效积分）
        val errText = errors.joinToString("；")
        val abnormalReason = RiskDetector.abnormalReason(errText, state.validCredits < 0.0)
        return state.copy(
            todayEarned = total,
            error = errText,
            abnormal = abnormalReason.isNotBlank(),
            abnormalReason = abnormalReason,
            updatedAt = System.currentTimeMillis()
        )
    }

    /** 旅行记录负载形态：{records:[...]} 或 {data:{records:[...]}} 或直接数组。 */
    private fun travelRecords(node: Any?): List<JSONObject> {
        when (node) {
            is JSONArray -> return (0 until node.length()).mapNotNull { node.optJSONObject(it) }
            is JSONObject -> {
                val data = findValue(node, "data")
                val records = findValue(node, "records")
                when (records) {
                    is JSONArray -> return (0 until records.length()).mapNotNull { records.optJSONObject(it) }
                    is JSONObject -> return travelRecords(records)
                }
                if (data != null && data !== node) return travelRecords(data)
            }
        }
        return emptyList()
    }

    // ---------- 积分余额与有效期 ----------

    /** 30 天内到期的积分单独拎出来，用来到期提醒。 */
    private const val SOON_DAYS = 30L

    private const val WB_BASE = "https://www.workbuddy.cn"
    private const val RESOURCE_BASE = "https://copilot.tencent.com"

    /**
     * 积分域结果：有效剩余积分 + 分档 + 最近到期。
     * valid 为 -1 表示余额没拉到；slices 为空表示接口没给分档（余额仍可能是对的）。
     */
    data class CreditDetail(
        val valid: Double = -1.0,
        val totalAll: Double = -1.0,        // 总积分：分档总额度合计（含已用 / 过期 / 未用）
        val slices: List<CreditSlice> = emptyList(),
        val nearestExpireAt: Long = 0L,
        val expiringSoon: Double = 0.0,
        val nearestExpireCredits: Double = 0.0, // 最近到期日当天实际到期的积分（非 30 天累计）
        val raw: String = "",
        val error: String = ""
    )

    /**
     * 拉取积分的余额与到期结构。三段取数，逐段容错：
     *   1. 余额概要（www 侧）→ TotalCredits + CreditGroups 四类分档
     *   2. 逐笔资源（copilot 侧）→ Accounts[].CycleCapacityRemain / ExpiredTime，按到期日聚合
     *   3. 企业席位账号个人接口返回空包，退到 get-enterprise-user-usage 取 credit / cycleEndTime
     * 任一段失败只记 error，不影响其它段；字段名做多候选匹配，服务端改名不会直接崩。
     */
    fun fetchCreditDetail(token: TokenBundle): CreditDetail {
        val uidHeaders = mutableMapOf<String, String>()
        if (token.openId.isNotBlank()) uidHeaders["X-Account-Uid"] = token.openId
        uidHeaders.putAll(meterHeaders(token))
        val problems = mutableListOf<String>()

        var rawSummary = ""
        var total = -1.0
        var groups: List<JSONObject> = emptyList()
        try {
            rawSummary = http(
                "POST",
                "$WB_BASE/billing/meter/get-user-resource-summary",
                token.accessToken,
                "{}",
                uidHeaders,
                omitRequestId = true
            )
            val obj = JSONObject(rawSummary)
            total = firstDouble(obj, "TotalCredits")
            groups = objectList(obj, "CreditGroups")
        } catch (e: Exception) {
            problems.add("余额概要 ${e.message ?: "未知错误"}")
        }

        var rawResource = ""
        var accounts: List<JSONObject> = emptyList()
        try {
            rawResource = http(
                "POST",
                "$RESOURCE_BASE/v2/billing/meter/get-user-resource",
                token.accessToken,
                "{}",
                uidHeaders,
                omitRequestId = true
            )
            accounts = objectList(JSONObject(rawResource), "Accounts")
        } catch (e: Exception) {
            problems.add("逐笔到期 ${e.message ?: "未知错误"}")
        }

        // 分档以 summary 的 CreditGroups 为准（服务端唯一带 Kind 的地方），逐笔只在没有分档时兜底
        var slices = slicesFromGroups(groups, accounts)
        if (slices.isEmpty()) slices = slicesFromAccounts(accounts)

        if (slices.isEmpty() && total <= 0.0) {
            // 企业版（ultimate）账号个人接口只回空包，额度在企业用量接口上
            try {
                val raw = http(
                    "POST",
                    "$RESOURCE_BASE/v2/billing/meter/get-enterprise-user-usage",
                    token.accessToken,
                    "{}",
                    uidHeaders
                )
                if (rawResource.isBlank()) rawResource = raw
                val obj = JSONObject(raw)
                val remain = pickDouble(obj, "credit", "Credit", "RemainCredits")
                val limit = pickDouble(obj, "limitNum", "LimitNum", "Total")
                val end = parseTime(pickString(obj, "cycleEndTime", "cycleResetTime", "CycleEndTime"))
                if (remain != null && remain >= 0.0) {
                    val cap = limit ?: remain
                    slices = listOf(
                        CreditSlice(
                            kind = "enterprise",
                            remain = remain,
                            total = cap,
                            used = (cap - remain).coerceAtLeast(0.0),
                            expireAt = end
                        )
                    )
                    if (total < 0.0) total = remain
                }
            } catch (e: Exception) {
                // 非企业账号本来就没有这个接口，不当作错误上报
            }
        }

        val valid = when {
            total >= 0.0 -> total
            slices.isNotEmpty() -> slices.sumOf { it.remain }
            else -> -1.0
        }
        if (slices.isEmpty() && valid < 0.0) problems.add("未拿到积分分档与余额")

        val now = System.currentTimeMillis()
        val edge = now + SOON_DAYS * 24L * 3600L * 1000L
        // 到期优先用逐笔真实日期（分档只有总量），逐笔缺失时才退回按档推算
        val tx = expiryStats(accounts, now, edge)
        val nearest = if (tx.first > 0L) tx.first
        else slices.filter { it.remain > 0.0 && it.expireAt > 0L }.minOfOrNull { it.expireAt } ?: 0L
        val soon = if (tx.first > 0L) tx.second
        else slices.filter { it.remain > 0.0 && it.expireAt in now..edge }.sumOf { it.remain }
        // 到期提醒显示「最近到期日当天真正到期的积分」，而不是 30 天累计总和。
        val nearestDayCredits = if (tx.first > 0L) tx.third
        else slices.filter { it.remain > 0.0 && it.expireAt == nearest }.sumOf { it.remain }

        val raw = buildString {
            if (rawSummary.isNotBlank()) append("summary: ").append(rawSummary.trim()).append('\n')
            if (rawResource.isNotBlank()) append("resource: ").append(rawResource.trim())
        }.take(8000)

        // 总积分 = 各分档总额度合计（含已用 / 过期 / 未用）；分档缺失时退回余额，避免恒为 0。
        val totalAll = when {
            slices.isNotEmpty() -> slices.sumOf { if (it.total > 0.0) it.total else it.remain }
            valid >= 0.0 -> valid
            else -> -1.0
        }

        return CreditDetail(
            valid = valid,
            totalAll = totalAll,
            slices = slices,
            nearestExpireAt = nearest,
            expiringSoon = soon,
            nearestExpireCredits = nearestDayCredits,
            raw = raw,
            error = problems.joinToString("；")
        )
    }

    /**
     * 逐笔资源 → 按「档位 + 到期日」合并，避免几十笔 benefit 撑爆卡片。
     *
     * 实测逐笔记录里**没有 Kind 字段**（ResourceType 只是资源类型编号，全是 "2"），
     * 所以档位靠 grantSource / 产品包名推断；金额和日期都有精确版字段，优先取精确版。
     */
    private fun slicesFromAccounts(accounts: List<JSONObject>): List<CreditSlice> {
        if (accounts.isEmpty()) return emptyList()
        val merged = LinkedHashMap<String, CreditSlice>()
        accounts.forEach { node ->
            val remain = fieldDouble(
                node,
                "CycleCapacityRemainPrecise", "CycleCapacityRemain",
                "CapacityRemainPrecise", "CapacityRemain",
                "Remain", "RemainCredits", "RemainingCredits", "AvailableCredits", "Balance"
            )
            val total = fieldDouble(
                node,
                "CycleCapacitySizePrecise", "CycleCapacitySize",
                "CapacitySizePrecise", "CapacitySize",
                "CycleCapacity", "Total", "TotalCredits", "Capacity", "Quota"
            )
            if (remain == null && total == null) return@forEach
            val used = fieldDouble(
                node,
                "CycleCapacityUsedPrecise", "CycleCapacityUsed",
                "CapacityUsedPrecise", "CapacityUsed",
                "Used", "UsedCredits"
            ) ?: 0.0
            val left = (remain ?: ((total ?: 0.0) - used)).coerceAtLeast(0.0)
            if (left <= 0.0) return@forEach
            val expireAt = expiryOf(node)
            val kind = inferKind(node)
            val key = "$kind|$expireAt"
            val prev = merged[key]
            merged[key] = if (prev == null) {
                CreditSlice(kind, left, total ?: left, used, expireAt, 1)
            } else {
                // used 必须一起累加，否则「已用」会停在第一笔
                prev.copy(
                    remain = prev.remain + left,
                    total = prev.total + (total ?: left),
                    used = prev.used + used,
                    count = prev.count + 1
                )
            }
        }
        return merged.values.toList()
    }

    /**
     * 分档以 summary 的 CreditGroups 为准：它是服务端唯一带 Kind 和中文名的权威分类
     * （逐笔记录里既没有 Kind，也无法可靠反推四类）。逐笔只用来补到期时间。
     */
    private fun slicesFromGroups(groups: List<JSONObject>, accounts: List<JSONObject>): List<CreditSlice> {
        if (groups.isEmpty()) return emptyList()
        // 平台奖励逐笔到期：只取「平台奖励」类型的逐笔（有 grantSource 等发放来源）。
        // 不能取所有逐笔的最早到期——套餐基础分的逐笔是「月底清零」（如 11-30），
        // 会被误套到平台奖励档上，显示成「最早 11-30 到期」，与官方的 12-12 不符。
        val benefitExpire = accounts.asSequence()
            .filter { inferKind(it) == "benefit" }
            .mapNotNull { node ->
                val remain = fieldDouble(
                    node, "CycleCapacityRemainPrecise", "CycleCapacityRemain", "CapacityRemain"
                ) ?: return@mapNotNull null
                if (remain <= 0.0) return@mapNotNull null
                val exp = expiryOf(node)
                if (exp > 0L) exp else null
            }
            .minOrNull() ?: 0L

        return groups.mapNotNull { node ->
            val remain = fieldDouble(
                node,
                "CycleRemainCapacity", "CycleCapacityRemain", "CycleCapacityRemainPrecise",
                "Remain", "RemainCredits", "RemainingCredits", "AvailableCredits"
            )
            val total = fieldDouble(
                node,
                "CycleTotalCapacity", "CycleCapacitySize", "CycleCapacitySizePrecise",
                "Total", "TotalCredits", "Capacity", "CycleCapacity"
            )
            val used = fieldDouble(
                node,
                "CycleUsedCapacity", "CycleCapacityUsed", "CycleCapacityUsedPrecise",
                "Used", "UsedCredits"
            ) ?: 0.0
            val left = remain ?: if (total != null) (total - used).coerceAtLeast(0.0) else null
            if (left == null && total == null) return@mapNotNull null
            val kind = normalizeKind(fieldString(node, "Kind", "KindName"))
            val label = fieldString(node, "Name", "GroupName")
            val count = fieldDouble(node, "TotalCount")?.toInt() ?: 1
            val explicit = parseTime(
                fieldString(node, "ExpiredTime", "ExpireTime", "ExpiredAt", "ExpireAt", "CycleEndTime", "EndTime")
            )
            val expireAt = when {
                explicit > 0L -> explicit
                kind == "plan_base" || kind == "plan_bonus" -> monthEnd()
                kind == "benefit" -> benefitExpire
                else -> 0L
            }
            CreditSlice(
                kind = kind,
                remain = (left ?: 0.0).coerceAtLeast(0.0),
                total = total ?: (left ?: 0.0),
                used = used,
                expireAt = expireAt,
                count = count.coerceAtLeast(1),
                label = label
            )
        }
    }

    /**
     * 档位推断：逐笔记录没有 Kind，只能靠「有没有 grantSource」和产品包名判断。
     * 有发放来源（签到 / 旅行 / 活动 / 兑换）就是平台奖励，赠送包是 plan_bonus，其余按套餐基础。
     */
    private fun inferKind(node: JSONObject): String {
        val direct = fieldString(node, "Kind", "ResourceKind")
        if (direct.isNotBlank()) return normalizeKind(direct)

        val attrs = node.optJSONArray("AccountAttributes")
        if (attrs != null) {
            for (i in 0 until attrs.length()) {
                val item = attrs.optJSONObject(i) ?: continue
                if (item.optString("Key") == "grantSource" && item.optString("Value").isNotBlank()) {
                    return "benefit"
                }
            }
        }
        val product = fieldString(node, "SubProductCode", "SubProductName", "PackageName")
        return when {
            product.contains("bonus", true) || product.contains("赠送", true) -> "plan_bonus"
            product.contains("addon", true) || product.contains("加量", true) -> "addon"
            else -> "plan_base"
        }
    }

    /** 逐笔记录的到期时间：ExpiredTime 常为空串，真实日期在 CycleEndTime。 */
    private fun expiryOf(node: JSONObject): Long = parseTime(
        fieldString(node, "ExpiredTime", "CycleEndTime", "ExpireTime", "ExpiredAt", "ExpireAt", "EndTime", "ExpireDate")
    )

    /**
     * 从逐笔算「最近到期」与「30 天内到期合计」。
     * 比按档推算准确：分档只有总量，逐笔才有每笔的真实日期。
     */
    private fun expiryStats(accounts: List<JSONObject>, now: Long, edge: Long): Triple<Long, Double, Double> {
        var nearest = 0L
        var soon = 0.0
        var nearestDay = 0.0
        accounts.forEach { node ->
            val remain = fieldDouble(
                node,
                "CycleCapacityRemainPrecise", "CycleCapacityRemain",
                "CapacityRemainPrecise", "CapacityRemain"
            ) ?: return@forEach
            if (remain <= 0.0) return@forEach
            val exp = expiryOf(node)
            if (exp <= now) return@forEach
            if (nearest == 0L || exp < nearest) {
                nearest = exp
                nearestDay = remain
            } else if (exp == nearest) {
                nearestDay += remain
            }
            if (exp <= edge) soon += remain
        }
        return Triple(nearest, soon, nearestDay)
    }

    /** 只读当前节点自身的字段，且空字符串不算命中——递归查找会被空值挡掉后续候选。 */
    private fun fieldString(node: JSONObject, vararg keys: String): String {
        keys.forEach { key ->
            if (!node.has(key)) return@forEach
            when (val value = node.opt(key)) {
                null, JSONObject.NULL -> return@forEach
                is String -> if (value.isNotBlank()) return value
                is Number -> return value.toString()
            }
        }
        return ""
    }

    private fun fieldDouble(node: JSONObject, vararg keys: String): Double? {
        keys.forEach { key ->
            if (!node.has(key)) return@forEach
            when (val value = node.opt(key)) {
                is Number -> return value.toDouble()
                is String -> value.toDoubleOrNull()?.let { return it }
            }
        }
        return null
    }

    /** 服务端 Kind 命名可能变体，统一收敛到四类 + 企业。 */
    private fun normalizeKind(raw: String): String {
        val v = raw.trim().lowercase()
        if (v.isEmpty()) return ""
        return when {
            v.contains("plan_base") || v == "planbase" || v == "base" -> "plan_base"
            v.contains("plan_bonus") || v.contains("bonus") -> "plan_bonus"
            v.contains("addon") || v.contains("add_on") || v.contains("package") -> "addon"
            v.contains("benefit") || v.contains("reward") || v.contains("gift") -> "benefit"
            v.contains("enterprise") || v.contains("team") -> "enterprise"
            else -> v
        }
    }

    /** 到期时间可能是 10 位秒、13 位毫秒或 "yyyy-MM-dd HH:mm:ss" 字符串，统一转毫秒。 */
    private fun parseTime(raw: String): Long {
        val text = raw.trim()
        if (text.isEmpty() || text == "0" || text.equals("null", true)) return 0L
        if (text.all { it.isDigit() }) {
            val v = text.toLongOrNull() ?: return 0L
            if (v <= 0L) return 0L
            return if (v < 100_000_000_000L) v * 1000L else v
        }
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy-MM-dd",
            "yyyy/MM/dd",
            "yyyyMMdd"
        )
        patterns.forEach { pattern ->
            try {
                val fmt = java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault())
                fmt.isLenient = false
                val parsed = fmt.parse(text) ?: return@forEach
                return parsed.time
            } catch (_: Exception) {
                // 换下一个格式
            }
        }
        return 0L
    }

    /** 本月最后一天 23:59:59，套餐积分月底清零的口径。 */
    private fun monthEnd(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.DAY_OF_MONTH, cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH))
        cal.set(java.util.Calendar.HOUR_OF_DAY, 23)
        cal.set(java.util.Calendar.MINUTE, 59)
        cal.set(java.util.Calendar.SECOND, 59)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun pickRaw(node: Any?, vararg keys: String): Any? {
        keys.forEach { key ->
            val found = findValue(node, key)
            if (found != null) return found
        }
        return null
    }

    private fun pickString(node: Any?, vararg keys: String): String = when (val value = pickRaw(node, *keys)) {
        is String -> value
        is Number -> value.toString()
        else -> ""
    }

    private fun pickDouble(node: Any?, vararg keys: String): Double? = when (val value = pickRaw(node, *keys)) {
        is Number -> value.toDouble()
        is String -> value.toDoubleOrNull()
        else -> null
    }

    private fun objectList(node: Any?, key: String): List<JSONObject> = when (val value = findValue(node, key)) {
        is JSONArray -> (0 until value.length()).mapNotNull { value.optJSONObject(it) }
        is JSONObject -> listOf(value)
        else -> emptyList()
    }

    // ---------- 写操作 ----------

    fun doCheckin(token: TokenBundle): String {
        val domain = token.domain.ifBlank { DEFAULT_DOMAIN }
        val obj = JSONObject(
            http(
                "POST",
                "https://$domain/v2/billing/meter/daily-checkin",
                token.accessToken,
                "{}",
                headers = meterHeaders(token),
                omitRequestId = true
            )
        )
        return when (firstLong(obj, "code").toInt()) {
            0 -> "checked_in"
            10001 -> "skipped"
            else -> "failed:${firstLong(obj, "code")}"
        }
    }

    /** access 是否临近过期（留 5 分钟余量），与中转站 needsRefresh 口径一致。 */
    fun needsRefresh(token: TokenBundle): Boolean {
        val exp = token.expiresAt
        return exp > 0L && System.currentTimeMillis() > exp - 300_000L
    }

    /**
     * 用 refresh token 换新 access token（`POST /v2/plugin/auth/token/refresh`）。
     * 请求头与中转站一致：`X-Refresh-Token` + `X-Auth-Refresh-Source: plugin`，空体 `{}`。
     * 失败（无 refresh / 网络错误 / 响应缺 token）返回 null，调用方保留原 token。
     */
    fun refreshToken(account: TokenBundle): TokenBundle? {
        val refresh = account.refreshToken
        if (refresh.isBlank()) return null
        return try {
            val raw = http(
                "POST",
                "$API_BASE/v2/plugin/auth/token/refresh",
                body = "{}",
                headers = mapOf(
                    "X-Refresh-Token" to refresh,
                    "X-Auth-Refresh-Source" to "plugin"
                ),
                omitRequestId = true
            )
            val obj = JSONObject(raw)
            val ans = if (obj.has("data") && obj.opt("data") is JSONObject) obj.optJSONObject("data") else obj
            val access = pickString(ans, "accessToken", "access_token", "access", "token")
            if (access.isBlank()) return null
            val newRefresh = pickString(ans, "refreshToken", "refresh_token", "refresh").ifBlank { refresh }
            val expMs = normalizeMs(pickRaw(ans, "expiresAt", "expires_at", "accessExpiresAt"))
            val expiresInSec = (pickRaw(ans, "expiresIn", "expires_in", "expireIn") as? Number)?.toLong() ?: 0L
            val expiresAt = when {
                expMs > 0L -> expMs
                expiresInSec > 0L -> System.currentTimeMillis() + expiresInSec * 1000L
                else -> account.expiresAt
            }
            account.copy(
                accessToken = access,
                refreshToken = newRefresh,
                expiresIn = if (expiresInSec > 0L) expiresInSec else account.expiresIn,
                expiresAt = expiresAt
            )
        } catch (e: Exception) {
            null
        }
    }

    /** 秒/毫秒时间戳统一转成毫秒（>1e12 视为毫秒，>1e9 视为秒，否则 0）。 */
    private fun normalizeMs(raw: Any?): Long {
        val n = when (raw) {
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull() ?: 0L
            else -> 0L
        }
        return when {
            n > 1_000_000_000_000L -> n
            n > 1_000_000_000L -> n * 1000L
            else -> 0L
        }
    }

    fun claimTravel(token: TokenBundle): String {
        val obj = JSONObject(
            http("POST", "$TRAVEL_BASE/activity/growth/buddy/travel/claim", token.accessToken, "{}")
        )
        val code = firstLong(obj, "code").toInt()
        return if (code == 0) "claimed" else "failed:$code"
    }

    fun departTravel(token: TokenBundle, locationId: Int): String {
        // 服务端对「已在旅行中」返回 HTTP 403 + {"code":403,"msg":"already traveling"}，
        // 这是业务状态而非失败：转成 already_traveling，让批量流程按「跳过」处理。
        try {
            val obj = JSONObject(
                http(
                    "POST",
                    "$TRAVEL_BASE/activity/growth/buddy/travel/depart",
                    token.accessToken,
                    "{\"location_id\":$locationId}"
                )
            )
            val code = firstLong(obj, "code").toInt()
            return if (code == 0) "departed" else "failed:$code"
        } catch (e: IllegalStateException) {
            val msg = e.message.orEmpty()
            if (msg.contains("already traveling", ignoreCase = true) ||
                msg.contains("already_traveling", ignoreCase = true) ||
                (msg.contains("HTTP 403") && msg.contains("travel", ignoreCase = true))
            ) {
                return "already_traveling"
            }
            throw e
        }
    }

    // ---------- HTTP ----------

    /**
     * 计费/签到类接口只接受固定的身份头（参考中转站源码注释：仅复制这 7 个），
     * 多传 X-Request-ID、X-Agent-* 等会被上游判为非法请求（HTTP 400）。
     * 故 meter 请求补 X-Domain / X-IDE-Type，并省略 X-Request-ID。
     */
    private fun meterHeaders(token: TokenBundle): Map<String, String> {
        val domain = token.domain.ifBlank { DEFAULT_DOMAIN }
        return mapOf(
            "X-Domain" to domain,
            "X-IDE-Type" to "WorkBuddy"
        )
    }

    private fun http(
        method: String,
        url: String,
        token: String = "",
        body: String = "",
        headers: Map<String, String> = emptyMap(),
        omitRequestId: Boolean = false
    ): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 20000
        connection.readTimeout = 20000
        connection.setRequestProperty("Accept", "application/json, text/plain, */*")
        connection.setRequestProperty("User-Agent", UA)
        connection.setRequestProperty("X-Product", "SaaS")
        if (!omitRequestId) connection.setRequestProperty("X-Request-ID", UUID.randomUUID().toString().replace("-", ""))
        headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
        if (token.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $token")
        if (body.isNotBlank()) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IllegalStateException("HTTP $code: ${text.take(200)}")
        return text
    }

    // ---------- JSON 取值：顶层优先，兼容 data 包裹 ----------

    private fun findValue(node: Any?, key: String): Any? {
        when (node) {
            is JSONObject -> {
                if (node.has(key)) {
                    val value = node.opt(key)
                    if (value != null && value != JSONObject.NULL) return value
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findValue(node.opt(keys.next()), key)
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findValue(node.opt(i), key)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun firstString(node: Any?, key: String): String = when (val value = findValue(node, key)) {
        is String -> value
        is Number -> value.toString()
        else -> ""
    }

    private fun firstLong(node: Any?, key: String): Long = when (val value = findValue(node, key)) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull() ?: 0L
        else -> 0L
    }

    private fun firstDouble(node: Any?, key: String): Double = when (val value = findValue(node, key)) {
        is Number -> value.toDouble()
        is String -> value.toDoubleOrNull() ?: -1.0
        else -> -1.0
    }

    private fun firstBool(node: Any?, key: String): Boolean = when (val value = findValue(node, key)) {
        is Boolean -> value
        is Number -> value.toInt() == 1
        is String -> value.equals("true", ignoreCase = true) || value == "1"
        else -> false
    }
}
