package com.wbhub.manager

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.regex.Pattern

/**
 * WorkBuddy 内置账号登录（手机号 + 短信验证码），协议参考开源项目 xue-y-su/wb2api 的
 * admin/wb_login.py。登录态横跨 www.workbuddy.cn 与 oauth2.account.tencent.com 两个域，
 * 因此必须在整个流程里共用同一个 CookieJar，不能拆成两次独立会话。
 *
 * 重要：这些都是非公开端点，随时可能变更；官方对单个号码有频率风控，
 * 触发图形验证码时纯协议无法通过，需稍后重试或改用扫码登录。
 * 本项目不提供账号密码登录——官方并不存在 password grant，唯一
 * 的免扫码方式就是下面的短信验证码链路。
 */
object PhoneLoginClient {
    private const val HOST = "https://www.workbuddy.cn"
    private const val OAUTH2 = "https://oauth2.account.tencent.com"
    private const val DEFAULT_DOMAIN = "www.codebuddy.cn"
    private const val WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private const val MAX_HOPS = 12

    /** 一次登录会话的全部中间态；一次 sendCode → submitCode 对应一个实例。 */
    class Session {
        internal val cookies = LinkedHashMap<String, String>() // name -> value（按域汇总，本流程两域共用）
        internal var pluginState: String = ""
        internal var kcUrl: String = ""
        internal var brokerUrl: String = ""
        internal var oneidState: String = ""
        internal var smsStateToken: String = ""
        internal var mobile: String = ""
        internal var countryCode: String = "86"
        internal var consumed: Boolean = false
    }

    /** 校验并规范化手机号（仅支持 +86 大陆号，与官方登录页一致）。 */
    fun normalizeMobile(input: String, cc: String = "86"): String {
        val country = cc.trim().trimStart('+')
        if (country != "86") throw IllegalStateException("目前仅支持 +86 中国大陆手机号")
        var digits = input.trim().replace(Regex("[\\s()-]"), "")
        if (digits.startsWith("+86")) digits = digits.removePrefix("+86")
        else if (digits.startsWith("86") && digits.length == 13) digits = digits.removePrefix("86")
        if (!Pattern.matches("1[3-9][0-9]{9}", digits)) {
            throw IllegalStateException("请输入有效的 11 位大陆手机号")
        }
        return digits
    }

    /**
     * 第 1-5 步：建立设备授权 state，铺好 Keycloak / OneID 授权链，创建会话。
     * 必须在发送验证码前调用一次。
     */
    fun start(): Session {
        val s = Session()
        try {
            // 1) 设备授权 state
            val raw = request(s, "POST", "$HOST/v2/plugin/auth/state?platform=workbuddy",
                body = "{}", extra = mapOf(
                    "Content-Type" to "application/json",
                    "X-Requested-With" to "XMLHttpRequest",
                    "X-Domain" to "www.workbuddy.cn"
                ))
            val obj = JSONObject(raw)
            val state = deepString(obj, "state")
            if (state.isBlank()) {
                throw IllegalStateException("授权端点未返回 state：code=${deepString(obj, "code")}")
            }
            s.pluginState = state

            // 2) /console/auth/login → Keycloak（返回 302 location）
            val kcResp = requestRaw(s, "GET",
                "$HOST/console/auth/login?platform=workbuddy&state=$state&domain=www.workbuddy.cn",
                extra = mapOf("X-Domain" to "www.workbuddy.cn"), followRedirects = false)
            val kcLoc = kcResp.location
                ?: throw IllegalStateException("未能取得 Keycloak 授权地址（HTTP ${kcResp.code}）")
            s.kcUrl = absolute(kcResp.url, kcLoc)

            // 3) Keycloak 登录页 HTML 里内嵌 broker/oneid/login 链接
            val kcHtml = request(s, "GET", s.kcUrl,
                extra = mapOf("Accept" to "text/html, */*"))
            val m = Pattern.compile("data-idp=\"oneid\"[^>]*href=\"([^\"]+)\"")
                .matcher(kcHtml)
            if (!m.find()) throw IllegalStateException("登录页未提供 OneID 入口（上游页面可能已调整）")
            s.brokerUrl = absolute(s.kcUrl,
                URLDecoder.decode(m.group(1), "UTF-8").replace("&amp;", "&"))

            // 4) broker/oneid/login → OneID /v1/authorize（302），取 oneid state
            val brResp = requestRaw(s, "GET", s.brokerUrl,
                extra = mapOf("Accept" to "text/html, */*", "Referer" to s.kcUrl),
                followRedirects = false)
            val authorize = brResp.location
                ?: throw IllegalStateException("OneID 未返回授权地址（HTTP ${brResp.code}）")
            val oneidState = queryParam(authorize, "state")
            if (oneidState.isBlank()) throw IllegalStateException("OneID 授权地址缺少 state")
            s.oneidState = oneidState

            // 5) 预访问 OneID 授权页，建立 OneID 侧会话（失败不致命）
            try {
                request(s, "GET", absolute(s.brokerUrl, authorize),
                    extra = mapOf("Accept" to "text/html, */*"))
            } catch (_: Exception) {
                // 有的账号 OneID 已有会话，跳过即可
            }
            return s
        } catch (e: Exception) {
            throw e
        }
    }

    /**
     * 第 6 步：发送短信验证码。返回验证码有效期（秒）。
     * 触发 need_captcha 时抛异常，提示用户稍后重试或改用扫码。
     */
    fun sendCode(s: Session, mobileInput: String, cc: String = "86"): Int {
        val mobile = normalizeMobile(mobileInput, cc)
        s.mobile = mobile
        s.countryCode = cc.trim().trimStart('+')

        val body = JSONObject().apply {
            put("client_code", "codebuddy")
            put("mobile", "+${s.countryCode} $mobile")
            put("scopes", org.json.JSONArray().put("openid").put("mobile").put("profile"))
        }.toString()
        val raw = request(s, "POST", "$OAUTH2/v1/auth/sms/code/send",
            body = body,
            extra = mapOf(
                "Content-Type" to "application/json",
                "X-TOA-LANG" to "zh-CN",
                "Referer" to "$HOST/"
            ))
        val obj = JSONObject(raw)
        val err = deepString(obj, "errCode")
        if (err.isNotBlank() && err != "0") {
            throw IllegalStateException(deepString(obj, "errMessage").ifBlank { "发送验证码失败" })
        }
        val token = deepString(obj, "state_token")
        if (token.isBlank()) {
            val captcha = deepString(obj, "captcha")
            val status = deepString(obj, "status")
            if (captcha.isNotBlank() || status.equals("need_captcha", true)) {
                throw IllegalStateException("该手机号短时间请求验证码过于频繁，需要安全验证。请稍后再试，或改用扫码登录。")
            }
            throw IllegalStateException("上游未返回 state_token")
        }
        s.smsStateToken = token
        val expire = deepString(obj, "expires_in").ifBlank { deepString(obj, "expire") }
        return expire.toIntOrNull() ?: 60
    }

    /**
     * 第 7-11 步：校验验证码 → OneID 授权 → console 会话 → 换取客户端凭证 → 账号信息。
     * 一个会话只允许成功一次；state_token 是一次性的，重复提交会失败。
     */
    fun submitCode(s: Session, codeInput: String): LoginResult {
        if (s.consumed) throw IllegalStateException("本次会话已完成登录，请重新获取验证码")
        val code = codeInput.trim().replace(Regex("\\D"), "")
        if (code.length != 6) throw IllegalStateException("请输入 6 位数字验证码")
        if (s.smsStateToken.isBlank()) throw IllegalStateException("请先获取验证码")

        // 7) 校验验证码
        val verifyBody = JSONObject().apply {
            put("state_token", s.smsStateToken)
            put("code", code)
        }.toString()
        val verifyRaw = request(s, "POST", "$OAUTH2/v1/auth/sms/code/verify",
            body = verifyBody,
            extra = mapOf("Content-Type" to "application/json", "X-TOA-LANG" to "zh-CN",
                "Referer" to "$HOST/"))
        val verifyObj = JSONObject(verifyRaw)
        val err = deepString(verifyObj, "errCode")
        if (err.isNotBlank() && err != "0") {
            throw IllegalStateException(deepString(verifyObj, "errMessage").ifBlank { "验证码校验失败" })
        }
        deepString(verifyObj, "state_token").takeIf { it.isNotBlank() }?.let {
            s.smsStateToken = it
        }

        // 8) 取账号 + OneID 授权 code（消耗 state_token，只能调一次）
        var oneidCode = ""
        var accounts = org.json.JSONArray()
        try {
            val accRaw = request(s, "GET", "$OAUTH2/v1/auth/accounts?state_token=${s.smsStateToken}",
                extra = mapOf("Referer" to "$HOST/"))
            val accObj = JSONObject(accRaw)
            if (deepString(accObj, "errCode").let { it.isBlank() || it == "0" }) {
                accounts = accObj.optJSONArray("accounts") ?: org.json.JSONArray()
                oneidCode = deepString(accObj, "code")
            }
        } catch (_: Exception) {
            // 走 select_account 兜底
        }
        if (oneidCode.isBlank()) {
            val accId = if (accounts.length() > 0) {
                accounts.optJSONObject(0)?.optString("id", "") ?: ""
            } else ""
            val selBody = JSONObject().apply {
                put("state_token", s.smsStateToken)
                put("account_id", accId.ifBlank { "codebuddy@" })
            }.toString()
            val selRaw = request(s, "POST", "$OAUTH2/v1/auth/select_account",
                body = selBody, extra = mapOf("Content-Type" to "application/json",
                    "Referer" to "$HOST/"))
            val selObj = JSONObject(selRaw)
            if (deepString(selObj, "errCode").let { it.isNotBlank() && it != "0" }) {
                throw IllegalStateException(deepString(selObj, "errMessage").ifBlank { "账号选择失败" })
            }
            oneidCode = deepString(selObj, "code")
        }
        if (oneidCode.isBlank()) throw IllegalStateException("未能取得 OneID 授权码")

        // 9) 用 code 完成 broker 登录，落到 console 会话（建立 KEYCLOAK_* cookie）
        val endpoint = "$HOST/auth/realms/copilot/broker/oneid/endpoint?code=$oneidCode&state=${s.oneidState}"
        follow(s, endpoint, s.brokerUrl)
        val hasConsoleCookie = s.cookies.keys.any {
            it == "KEYCLOAK_SESSION" || it == "KEYCLOAK_IDENTITY"
        }
        if (!hasConsoleCookie) {
            throw IllegalStateException("未能建立登录会话（上游可能拒绝了本次授权）")
        }

        // 10) 让 console 会话认领设备 state
        follow(s, "$HOST/console/auth/login?platform=workbuddy&state=${s.pluginState}&domain=www.workbuddy.cn",
            "$HOST/")

        // 11) 换取客户端凭证
        val tokenRaw = request(s, "GET", "$HOST/v2/plugin/auth/token?state=${s.pluginState}",
            extra = mapOf("X-No-Authorization" to "true", "Referer" to "$HOST/"))
        val tokenObj = JSONObject(tokenRaw)
        if (deepString(tokenObj, "code").let { it.isNotBlank() && it != "0" }) {
            throw IllegalStateException("换取凭证失败：${deepString(tokenObj, "msg")}")
        }
        val data = tokenObj.optJSONObject("data") ?: tokenObj
        val accessToken = deepString(data, "accessToken")
        if (accessToken.isBlank()) throw IllegalStateException("上游未返回 accessToken")

        // 拉账号信息（uid / nickname）
        var uid = ""
        var nickname = ""
        val domain = deepString(data, "domain").ifBlank { DEFAULT_DOMAIN }
        try {
            val accRaw = request(s, "GET", "$HOST/v2/plugin/accounts",
                token = accessToken,
                extra = mapOf(
                    "X-Domain" to domain,
                    "X-No-User-Id" to "true",
                    "X-No-Enterprise-Id" to "true",
                    "X-No-Department-Info" to "true",
                    "Referer" to "$HOST/"
                ))
            val accObj = JSONObject(accRaw)
            val accounts = accObj.optJSONObject("data")?.optJSONArray("accounts")
                ?: accObj.optJSONArray("accounts") ?: org.json.JSONArray()
            if (accounts.length() > 0) {
                val first = accounts.optJSONObject(0) ?: JSONObject()
                uid = deepString(first, "uid")
                nickname = deepString(first, "nickname")
            }
        } catch (_: Exception) {
            // 账号信息拉取失败不阻断登录，uid 留空下面兜底
        }
        if (uid.isBlank()) uid = deepString(data, "uid").ifBlank { s.mobile }
        if (nickname.isBlank()) nickname = "手机号 ${s.mobile}"

        s.consumed = true
        val expiresIn = deepString(data, "expiresIn").toLongOrNull() ?: 0L
        val token = TokenBundle(
            accessToken = accessToken,
            refreshToken = deepString(data, "refreshToken"),
            tokenType = deepString(data, "tokenType").ifBlank { "Bearer" },
            expiresIn = expiresIn,
            expiresAt = if (expiresIn > 0L) System.currentTimeMillis() + expiresIn * 1000L
                        else Long.MAX_VALUE,
            scope = deepString(data, "scope"),
            openId = uid,
            nickname = nickname,
            avatar = "",
            domain = domain
        )
        return LoginResult(uid, nickname, domain, token)
    }

    // ---------- HTTP with a shared cookie jar ----------

    private data class RawResp(val code: Int, val url: String, val location: String?, val text: String)

    private fun request(
        s: Session, method: String, url: String,
        token: String = "", body: String = "", extra: Map<String, String> = emptyMap()
    ): String = requestRaw(s, method, url, token, body, extra, true).text

    private fun requestRaw(
        s: Session, method: String, url: String,
        token: String = "", body: String = "", extra: Map<String, String> = emptyMap(),
        followRedirects: Boolean = true
    ): RawResp {
        var current = url
        var hops = 0
        while (true) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = 20000
            conn.readTimeout = 20000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", WEB_UA)
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
            conn.setRequestProperty("Accept", "application/json, text/plain, */*")
            conn.setRequestProperty("Origin", HOST)
            conn.setRequestProperty("Referer", "$HOST/")
            extra.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
            if (s.cookies.isNotEmpty()) {
                conn.setRequestProperty("Cookie", s.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
            }
            if (body.isNotBlank() && method != "GET") {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = conn.responseCode
            // 记录 Set-Cookie（本流程两域共用同一 jar）
            conn.headerFields.filterKeys { it?.equals("Set-Cookie", true) == true }
                .values.flatten().forEach { parseSetCookie(it, s.cookies) }
            val location = conn.getHeaderField("Location")
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val effectiveUrl = conn.url?.toString() ?: current
            conn.disconnect()

            if (followRedirects && code in setOf(301, 302, 303, 307, 308) && !location.isNullOrBlank()) {
                val next = absolute(current, location)
                if (hops++ >= MAX_HOPS) throw IllegalStateException("重定向次数过多")
                current = next
                continue
            }
            if (code !in 200..299 && code !in setOf(301, 302, 303, 307, 308)) {
                throw IllegalStateException("HTTP $code: ${text.take(200)}")
            }
            return RawResp(code, effectiveUrl, location, text)
        }
    }

    /** 手动跟随重定向链，返回最终响应体（不允许跳到站外）。 */
    private fun follow(s: Session, url: String, referer: String): String {
        var current = url
        var ref = referer
        for (i in 0 until MAX_HOPS) {
            val resp = requestRaw(s, "GET", current,
                extra = mapOf("Accept" to "text/html, application/json, */*", "Referer" to ref),
                followRedirects = false)
            val loc = resp.location ?: return resp.text
            val next = absolute(current, loc)
            val host = URL(next).host.lowercase(Locale.ROOT)
            if (!(host.endsWith("workbuddy.cn") || host.endsWith("tencent.com"))) return resp.text
            ref = current
            current = next
        }
        return ""
    }

    private fun parseSetCookie(header: String, jar: MutableMap<String, String>) {
        val first = header.substringBefore(";").trim()
        val eq = first.indexOf('=')
        if (eq > 0) jar[first.substring(0, eq).trim()] = first.substring(eq + 1).trim()
    }

    private fun absolute(base: String, rel: String): String = when {
        rel.startsWith("http://") || rel.startsWith("https://") -> rel
        rel.startsWith("/") -> {
            val u = URL(base)
            "${u.protocol}://${u.authority}$rel"
        }
        else -> {
            val u = URL(base)
            val path = u.path.substringBeforeLast('/')
            "${u.protocol}://${u.authority}${if (path.isBlank()) "" else "$path/"}$rel"
        }
    }

    private fun queryParam(url: String, key: String): String {
        val q = url.substringAfter('?', "").substringBefore('#')
        for (pair in q.split('&')) {
            val k = pair.substringBefore('=')
            if (k == key) return URLDecoder.decode(pair.substringAfter('='), "UTF-8")
        }
        return ""
    }

    /** 顶层优先、兼容 data 包裹的递归字符串取值。 */
    private fun deepString(node: Any?, key: String): String {
        when (node) {
            is JSONObject -> {
                if (node.has(key) && node.opt(key) != JSONObject.NULL) {
                    return node.opt(key).toString()
                }
                val it = node.keys()
                while (it.hasNext()) {
                    val v = deepString(node.opt(it.next()), key)
                    if (v.isNotBlank()) return v
                }
            }
            is org.json.JSONArray -> {
                for (i in 0 until node.length()) {
                    val v = deepString(node.opt(i), key)
                    if (v.isNotBlank()) return v
                }
            }
        }
        return ""
    }
}
