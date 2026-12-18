package com.wbhub.manager

import org.json.JSONObject

data class OAuthConfig(
    val clientId: String,
    val clientSecret: String,
    val redirectUri: String,
    val scope: String,
    val authorizeUrl: String,
    val tokenUrl: String,
    val profileUrl: String,
    val proxyUrl: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("clientId", clientId)
        put("clientSecret", clientSecret)
        put("redirectUri", redirectUri)
        put("scope", scope)
        put("authorizeUrl", authorizeUrl)
        put("tokenUrl", tokenUrl)
        put("profileUrl", profileUrl)
        put("proxyUrl", proxyUrl)
    }

    companion object {
        fun defaults(): OAuthConfig = OAuthConfig(
            clientId = "",
            clientSecret = "",
            redirectUri = "wbaccount://oauth/callback",
            scope = "user.profile.readable",
            authorizeUrl = "https://www.workbuddy.cn/openapi/v2/authorize",
            tokenUrl = "https://www.workbuddy.cn/openapi/v2/token",
            profileUrl = "https://www.workbuddy.cn/openapi/v2/user/profile",
            proxyUrl = ""
        )

        fun fromJson(obj: JSONObject): OAuthConfig {
            val d = defaults()
            return OAuthConfig(
                clientId = obj.optString("clientId", d.clientId),
                clientSecret = obj.optString("clientSecret", d.clientSecret),
                redirectUri = obj.optString("redirectUri", d.redirectUri),
                scope = obj.optString("scope", d.scope),
                authorizeUrl = obj.optString("authorizeUrl", d.authorizeUrl),
                tokenUrl = obj.optString("tokenUrl", d.tokenUrl),
                profileUrl = obj.optString("profileUrl", d.profileUrl),
                proxyUrl = obj.optString("proxyUrl", d.proxyUrl)
            )
        }
    }
}

data class TokenBundle(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String,
    val expiresIn: Long,
    val expiresAt: Long,
    val scope: String,
    val openId: String,
    val nickname: String,
    val avatar: String,
    val domain: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("accessToken", accessToken)
        put("refreshToken", refreshToken)
        put("tokenType", tokenType)
        put("expiresIn", expiresIn)
        put("expiresAt", expiresAt)
        put("scope", scope)
        put("openId", openId)
        put("nickname", nickname)
        put("avatar", avatar)
        put("domain", domain)
    }

    companion object {
        fun fromJson(obj: JSONObject): TokenBundle = TokenBundle(
            accessToken = obj.optString("accessToken", ""),
            refreshToken = obj.optString("refreshToken", ""),
            tokenType = obj.optString("tokenType", "Bearer"),
            expiresIn = obj.optLong("expiresIn", 0L),
            expiresAt = obj.optLong("expiresAt", 0L),
            scope = obj.optString("scope", ""),
            openId = obj.optString("openId", ""),
            nickname = obj.optString("nickname", ""),
            avatar = obj.optString("avatar", ""),
            domain = obj.optString("domain", "")
        )
    }
}

/**
 * 一档积分的余额与到期口径。
 *
 * 服务端把积分分四类发放，到期规则完全不同，混成一个总额会误判：
 *   plan_base / plan_bonus  套餐基础 / 赠送积分，每月 1 号重置、月底清零
 *   addon                   加量包，购买后 1 个月到期
 *   benefit                 平台奖励（签到 / 任务 / 活动），逐笔到期
 *
 * remain 是这档还剩多少，total 是本期发放总量，expireAt 为 0 表示接口没给可解析的到期时间。
 */
data class CreditSlice(
    val kind: String = "",
    val remain: Double = 0.0,
    val total: Double = 0.0,
    val used: Double = 0.0,
    val expireAt: Long = 0L,
    val count: Int = 1,
    val label: String = "" // 服务端下发的中文档位名（如「平台奖励积分」），优先于本地 kind 映射
)

/**
 * 账号实时状态。取自官方接口，不落盘；刷新失败时 error 给出原因。
 */
data class LiveState(
    val totalCredits: Long = 0L,      // 签到侧累计积分（checkin-activity-status.total_credits），不是余额
    val creditBalance: Double = -1.0, // 积分余额（get-user-resource-summary.data.TotalCredits），-1 表示拉取失败
    val validCredits: Double = -1.0,  // 有效剩余积分：与 creditBalance 同源，单独留一份便于汇总时区分「失败」与「0」
    val totalAllCredits: Double = -1.0, // 账号总积分：分档总额度合计（含已用 / 过期 / 未用），-1 表示未取到
    val abnormal: Boolean = false,      // 风控 / 有效性检测判定为异常
    val abnormalReason: String = "",    // 异常原因（命中风控信号或有效性检测失败）
    val creditSlices: List<CreditSlice> = emptyList(), // 分档余额 + 各自到期时间
    val nearestExpireAt: Long = 0L,   // 最近一笔到期时间，0 表示接口未给出
    val expiringSoonCredits: Double = 0.0, // 30 天内会失效的积分合计
    val nearestExpireCredits: Double = 0.0, // 最近到期日当天实际到期的积分（非 30 天累计）
    val creditRaw: String = "",       // 积分接口原始返回，长按卡片排查字段用
    val todayEarned: Long = 0L,
    val todayCredit: Long = 0L,        // 签到侧今日积分（today_credit）
    val earnedCheckin: Long = 0L,      // 今日已签才计入的签到积分
    val earnedTravel: Long = 0L,       // 今日旅行奖励合计（travel/records 按日期汇总）
    val travelRecordsToday: Int = 0,   // 今日出行次数
    val streakDays: Long = 0L,
    val todayCheckedIn: Boolean = false,
    val buddy: String = "",
    val travelState: String = "",
    val travelLocation: String = "",
    val travelRemaining: Long = 0L,
    val travelReward: Long = 0L,
    val travelLimit: Boolean = false,
    val error: String = "",
    val updatedAt: Long = 0L
)

/**
 * 风控 / 账号有效性检测。
 * 从状态拉取错误文本中识别风控或失效信号（验证码、频率限制、401/403/429、封禁等），
 * 以及积分有效性检测失败（未取到积分余额）。命中任一即判定账号为「异常」。
 */
object RiskDetector {
    private val RISK_KEYWORDS = listOf(
        "captcha", "验证码", "风控", "risk", "频率", "频繁", "限流", "too many",
        "429", "403", "封禁", "冻结", "banned", "forbidden", "need_captcha",
        "invalid", "unauthorized", "401", "已失效", "登录过期", "token expired",
        "未授权"
    )

    fun detect(errorText: String): String? {
        if (errorText.isBlank()) return null
        val lower = errorText.lowercase()
        val hit = RISK_KEYWORDS.firstOrNull { lower.contains(it) } ?: return null
        return "风控/异常信号（$hit）"
    }

    fun abnormalReason(errorText: String, invalidCredits: Boolean): String {
        detect(errorText)?.let { return it }
        if (invalidCredits) return "账号有效性检测未通过（未取到积分余额）"
        return ""
    }
}

data class AccountProfile(
    val id: String,
    val alias: String,
    val platform: String,
    val note: String,
    val plan: String,
    val credits: String,
    val renewalDate: String,
    val orderNote: String,
    val checkinDate: String = "",
    val streak: Int = 0,
    val catTravelStart: Long = 0L,
    val catTravelHours: Int = 4,
    val openId: String = "",
    val disabled: Boolean = false   // 账号手动停用：停用后总览计入「停用」，批量操作跳过
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("alias", alias)
        put("platform", platform)
        put("note", note)
        put("plan", plan)
        put("credits", credits)
        put("renewalDate", renewalDate)
        put("orderNote", orderNote)
        put("checkinDate", checkinDate)
        put("streak", streak)
        put("catTravelStart", catTravelStart)
        put("catTravelHours", catTravelHours)
        put("openId", openId)
        put("disabled", disabled)
    }

    companion object {
        fun fromJson(obj: JSONObject): AccountProfile = AccountProfile(
            id = obj.optString("id", ""),
            alias = obj.optString("alias", ""),
            platform = obj.optString("platform", ""),
            note = obj.optString("note", ""),
            plan = obj.optString("plan", ""),
            credits = obj.optString("credits", ""),
            renewalDate = obj.optString("renewalDate", ""),
            orderNote = obj.optString("orderNote", ""),
            checkinDate = obj.optString("checkinDate", ""),
            streak = obj.optInt("streak", 0),
            catTravelStart = obj.optLong("catTravelStart", 0L),
            catTravelHours = obj.optInt("catTravelHours", 4),
            openId = obj.optString("openId", ""),
            disabled = obj.optBoolean("disabled", false)
        )
    }
}
