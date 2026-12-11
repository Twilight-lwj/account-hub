package com.wbhub.manager

import org.json.JSONArray
import org.json.JSONObject

/**
 * 外部账号导出文件的解析器。
 *
 * 目前主要吃 AllIn 这类账号管理工具导出的 `all-in-accounts` v1：
 *
 *   { "format": "all-in-accounts", "version": 1,
 *     "providers": [ { "id": "workbuddy", "accounts": [ { "uid": ..., "access": ..., ... } ] } ] }
 *
 * 为了兼容后续版本，字段名做了多候选匹配；顶层既可以是对象，也可以直接是账号数组。
 * 这里只做「解析 → 归一化」，不碰存储，方便单独跑测试。
 */
object AccountImporter {

    /** 解析出来的一条账号凭据。uid 为首选唯一键，sourceId 仅作兜底。 */
    data class Imported(
        val uid: String,
        val name: String,
        val accessToken: String,
        val refreshToken: String,
        val tokenType: String,
        val expiresAt: Long,
        val refreshExpiresAt: Long,
        val domain: String,
        val sourceId: String,
        val enabled: Boolean
    ) {
        /** 落库用的账号主键：与扫码登录保持一致，优先 uid。 */
        val key: String get() = uid.ifBlank { sourceId }

        val displayName: String
            get() = name.ifBlank { uid.takeIf { it.isNotBlank() }?.take(12) ?: "未命名账号" }
    }

    data class Result(
        val accounts: List<Imported> = emptyList(),
        val ignoredProviders: List<String> = emptyList(),
        val skippedBlank: Int = 0,
        val error: String = ""
    ) {
        val ok: Boolean get() = error.isBlank() && accounts.isNotEmpty()
    }

    /** 只认这个 provider；其它 provider 的账号结构不同，不做猜测。 */
    private const val PROVIDER_WORKBUDDY = "workbuddy"

    fun parse(raw: String): Result {
        val text = raw.trim().removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return Result(error = "内容为空")

        val root = try {
            when (text.first()) {
                '{' -> JSONObject(text)
                '[' -> JSONArray(text)
                else -> return Result(error = "不是 JSON：开头应为 { 或 [")
            }
        } catch (e: Exception) {
            return Result(error = "JSON 解析失败：${e.message ?: "格式不合法"}")
        }

        val rawAccounts = mutableListOf<JSONObject>()
        val ignored = mutableListOf<String>()
        var hasWorkbuddyProvider = false

        when (root) {
            is JSONArray -> {
                // 纯数组：无法判断 provider，按 workbuddy 结构尝试
                hasWorkbuddyProvider = true
                collect(root, rawAccounts)
            }
            is JSONObject -> {
                val providers = root.optJSONArray("providers")
                if (providers != null) {
                    for (i in 0 until providers.length()) {
                        val provider = providers.optJSONObject(i) ?: continue
                        val pid = provider.optString("id").ifBlank {
                            provider.optString("provider").ifBlank { provider.optString("name") }
                        }
                        val accounts = provider.optJSONArray("accounts")
                        if (pid.equals(PROVIDER_WORKBUDDY, ignoreCase = true)) {
                            hasWorkbuddyProvider = true
                            if (accounts != null) collect(accounts, rawAccounts)
                        } else if (accounts != null && accounts.length() > 0) {
                            ignored.add(pid.ifBlank { "未知 provider" })
                        }
                    }
                    if (!hasWorkbuddyProvider) {
                        return Result(
                            ignoredProviders = ignored,
                            error = "文件里没有 workbuddy 账号" +
                                if (ignored.isNotEmpty()) "（只有 ${ignored.joinToString("、")}）" else ""
                        )
                    }
                } else {
                    // 没有 providers 包装：可能直接给 accounts，或单个账号对象
                    val accounts = root.optJSONArray("accounts")
                    if (accounts != null) collect(accounts, rawAccounts)
                    else if (looksLikeAccount(root)) rawAccounts.add(root)
                    else return Result(error = "没有找到 accounts 数组，也不是单个账号对象")
                }
            }
        }

        val parsed = mutableListOf<Imported>()
        var blank = 0
        rawAccounts.forEach { obj ->
            val item = toImported(obj)
            if (item == null) blank++ else parsed.add(item)
        }

        if (parsed.isEmpty()) {
            return Result(
                ignoredProviders = ignored,
                skippedBlank = blank,
                error = if (blank > 0) "找到 $blank 条记录，但都缺少访问令牌，无法导入" else "没有可导入的账号"
            )
        }
        // 同一份文件内按 uid 去重，保留过期时间更晚的那条（通常是刷新过的）
        val deduped = parsed.groupBy { it.key }.map { (_, list) ->
            list.maxByOrNull { it.expiresAt } ?: list.first()
        }
        return Result(accounts = deduped, ignoredProviders = ignored, skippedBlank = blank)
    }

    private fun collect(arr: JSONArray, out: MutableList<JSONObject>) {
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { out.add(it) }
        }
    }

    private fun looksLikeAccount(obj: JSONObject): Boolean =
        obj.has("access") || obj.has("accessToken") || obj.has("token") || obj.has("refresh")

    private fun toImported(obj: JSONObject): Imported? {
        val access = firstString(obj, "access", "accessToken", "access_token", "token")
        val refresh = firstString(obj, "refresh", "refreshToken", "refresh_token")
        // 只有 refresh 没有 access 时仍可导入：刷新流程会换出新的 access
        if (access.isBlank() && refresh.isBlank()) return null

        val uid = firstString(obj, "uid", "openId", "open_id", "userId", "user_id")
        val sourceId = firstString(obj, "id", "accountId", "account_id")
        val key = uid.ifBlank { sourceId }
        if (key.isBlank()) return null

        // 注意：AllIn 的 type 是 "oauth"（授权方式），不是 tokenType，不能当候选
        val tokenType = firstString(obj, "tokenType", "token_type").ifBlank { "Bearer" }

        return Imported(
            uid = uid,
            name = firstString(obj, "name", "nickname", "alias", "displayName"),
            accessToken = access,
            refreshToken = refresh,
            tokenType = tokenType,
            expiresAt = normalizeTime(firstLong(obj, "expires", "expiresAt", "expires_at", "expiredAt")),
            refreshExpiresAt = normalizeTime(firstLong(obj, "refreshExpiresAt", "refresh_expires_at")),
            domain = firstString(obj, "domain", "baseUrl", "base_url"),
            sourceId = sourceId,
            enabled = if (obj.has("enabled")) obj.optBoolean("enabled", true) else true
        )
    }

    private fun firstString(obj: JSONObject, vararg keys: String): String {
        keys.forEach { k ->
            if (obj.has(k) && !obj.isNull(k)) {
                val v = obj.optString(k, "")
                if (v.isNotBlank()) return v.trim()
            }
        }
        return ""
    }

    private fun firstLong(obj: JSONObject, vararg keys: String): Long {
        keys.forEach { k ->
            if (!obj.has(k) || obj.isNull(k)) return@forEach
            val direct = obj.optLong(k, 0L)
            if (direct > 0L) return direct
            // 少数导出把时间写成字符串
            val asText = obj.optString(k, "")
            val parsed = asText.toLongOrNull() ?: parseDateLike(asText)
            if (parsed > 0L) return parsed
        }
        return 0L
    }

    /** 兼容 10 位秒、13 位毫秒，以及 yyyy-MM-dd HH:mm:ss 这类字符串。 */
    private fun normalizeTime(value: Long): Long = when {
        value <= 0L -> 0L
        value < 100_000_000_000L -> value * 1000L // 秒级
        else -> value
    }

    private fun parseDateLike(text: String): Long {
        val t = text.trim().replace('T', ' ').removeSuffix("Z")
        if (t.length < 19) return 0L
        return try {
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
            fmt.isLenient = false
            fmt.parse(t.substring(0, 19))?.time ?: 0L
        } catch (e: Exception) {
            0L
        }
    }
}
