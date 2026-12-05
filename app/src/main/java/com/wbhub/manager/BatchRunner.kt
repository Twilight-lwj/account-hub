package com.wbhub.manager

import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 一键批量操作的风控执行器。
 *
 * 设计目标：模拟「人逐个账号手动点击」的节奏，避免并发/定时规律触发服务端风控。
 * 约束：
 *   1. 严格串行——同一时刻只处理一个账号，上一个结束后才进入下一个。
 *   2. 随机间隔——相邻账号之间 sleep [minGapMs, maxGapMs] 的随机毫秒数（SecureRandom）。
 *   3. 跳过已完成——签到前查 todayCheckedIn，派遣前查「今日已派遣/旅行中」，不重复请求。
 *   4. 失败即停——任一账号失败立刻中止整批，不继续冲击服务端；保留已成功的结果。
 *   5. 可随时取消——cancel() 后在当前账号处理完即停。
 *
 * 本类不碰 UI、不碰存储，只依赖注入的函数，便于单独测试。
 */
class BatchRunner(
    private val minGapMs: Long = 3000L,
    private val maxGapMs: Long = 8000L,
    private val stopOnFailure: Boolean = true,
    private val loadToken: (String) -> TokenBundle?,
    private val readState: (String) -> LiveState,
    private val doCheckin: (TokenBundle) -> String,
    private val doDepart: (TokenBundle) -> String,
    private val doClaim: (TokenBundle) -> String,
    private val refreshState: (String) -> Unit
) {
    /** START_ALL：对单个账号依次执行 签到→领奖→派遣，每步独立判定是否跳过。 */
    enum class Action { CHECKIN, DEPART, CLAIM, START_ALL }

    data class ItemResult(
        val account: AccountProfile,
        val status: Status,
        val detail: String = ""
    ) {
        enum class Status { SUCCESS, SKIPPED, FAILED, NO_TOKEN }
    }

    data class Summary(
        val action: Action,
        val results: List<ItemResult>,
        val aborted: Boolean,
        val cancelled: Boolean
    ) {
        val success: Int get() = results.count { it.status == ItemResult.Status.SUCCESS }
        val skipped: Int get() = results.count { it.status == ItemResult.Status.SKIPPED }
        val failed: Int get() = results.count { it.status == ItemResult.Status.FAILED }
    }

    private val rng = SecureRandom()
    private val cancelled = AtomicBoolean(false)

    fun cancel() { cancelled.set(true) }

    fun isCancelled(): Boolean = cancelled.get()

    /** 下一个随机间隔（毫秒）。 */
    fun nextGap(): Long {
        if (maxGapMs <= minGapMs) return minGapMs.coerceAtLeast(0L)
        return minGapMs + (rng.nextInt((maxGapMs - minGapMs).toInt() + 1)).toLong()
    }

    /**
     * 串行执行一个动作。onProgress 在每个账号处理完后回调（含跳过项）。
     * 整批在后台线程执行时，调用方负责把 onProgress 切回 UI 线程。
     */
    fun run(
        action: Action,
        targets: List<AccountProfile>,
        onProgress: (Int, Int, ItemResult) -> Unit
    ): Summary {
        cancelled.set(false)
        val results = mutableListOf<ItemResult>()
        var aborted = false
        val total = targets.size

        for ((index, account) in targets.withIndex()) {
            if (cancelled.get()) break

            // 相邻账号之间的随机间隔：第 0 个不等待，之后每个都等待。
            if (index > 0) {
                val gap = nextGap()
                sleepInterruptible(gap)
                if (cancelled.get()) break
            }

            val result = processOne(action, account)
            results.add(result)
            onProgress(index + 1, total, result)

            if (result.status == ItemResult.Status.FAILED && stopOnFailure) {
                aborted = true
                break
            }
        }

        return Summary(action, results, aborted, cancelled.get())
    }

    private fun processOne(action: Action, account: AccountProfile): ItemResult {
        val token = loadToken(account.id)
            ?: return ItemResult(account, ItemResult.Status.NO_TOKEN, "未登录/凭据缺失")

        // 跳过判定：优先读缓存实时状态，避免重复请求；缓存为空则先刷新一次再判定。
        val cached = readState(account.id)
        val state = if (cached.updatedAt <= 0L) {
            refreshState(account.id)
            readState(account.id)
        } else cached

        if (action == Action.START_ALL) return processFull(account, token, state)

        when (action) {
            Action.CHECKIN -> {
                if (state.todayCheckedIn) {
                    return ItemResult(account, ItemResult.Status.SKIPPED, "今日已签到")
                }
            }
            Action.CLAIM -> {
                // 领奖只在有旅行已到达、尚未领取时才有意义
                if (state.travelState != "arrived") {
                    return ItemResult(account, ItemResult.Status.SKIPPED, "无待领奖励")
                }
            }
            Action.DEPART -> {
                val dispatchedToday = state.travelRecordsToday > 0
                val inTravel = state.travelState == "travelling" || state.travelState == "ongoing"
                if (dispatchedToday || inTravel || state.travelLimit) {
                    val why = when {
                        dispatchedToday -> "今日已派遣"
                        inTravel -> "旅行进行中"
                        else -> "今日已达上限"
                    }
                    return ItemResult(account, ItemResult.Status.SKIPPED, why)
                }
            }
            Action.CLAIM -> { /* 已在上方判定 */ }
            Action.START_ALL -> { /* 已在上面处理 */ }
        }

        return try {
            val code = when (action) {
                Action.CHECKIN -> doCheckin(token)
                Action.DEPART -> doDepart(token)
                Action.CLAIM -> doClaim(token)
                Action.START_ALL -> "" // unreachable
            }
            val ok = isOkCode(code)
            // 操作成功后刷新该账号状态，供后续账号判定与总览展示使用。
            if (ok) refreshState(account.id)
            if (ok) {
                ItemResult(account, ItemResult.Status.SUCCESS, code)
            } else {
                ItemResult(account, ItemResult.Status.FAILED, code)
            }
        } catch (e: Exception) {
            ItemResult(account, ItemResult.Status.FAILED, e.message ?: "未知错误")
        }
    }

    private fun isOkCode(code: String): Boolean = when (code) {
        "checked_in", "skipped", "departed", "claimed", "no_travel", "already_traveling" -> true
        else -> false
    }

    /**
     * 一键启动：对同一账号依次执行 签到 → 领奖 → 派遣。
     * 每步基于最新缓存状态独立判定，已完成的步骤跳过；三步均无需操作则记为 SKIPPED。
     * 任一步硬失败即记为 FAILED（触发整批失败即停）。
     */
    private fun processFull(account: AccountProfile, token: TokenBundle, initial: LiveState): ItemResult {
        val steps = mutableListOf<String>()
        var failed = false
        try {
            var state = initial

            // 1) 签到
            if (state.todayCheckedIn) {
                steps.add("签到:跳过")
            } else {
                val code = doCheckin(token)
                steps.add("签到:${if (isOkCode(code)) "成功" else code}")
                if (!isOkCode(code)) failed = true
                refreshState(account.id)
                state = readState(account.id)
                // 账号内写操作之间也留一个短随机间隔（账号间隔的 1/4），更像真人连续操作
                sleepInterruptible(nextGap() / 4)
            }

            // 2) 领奖（仅在有到达的旅行待领取时）
            if (state.travelState == "arrived") {
                val code = doClaim(token)
                steps.add("领奖:${if (isOkCode(code)) "成功" else code}")
                if (!isOkCode(code)) failed = true
                refreshState(account.id)
                state = readState(account.id)
                sleepInterruptible(nextGap() / 4)
            } else {
                steps.add("领奖:无待领")
            }

            // 3) 派遣
            val dispatchedToday = state.travelRecordsToday > 0
            val inTravel = state.travelState == "travelling" || state.travelState == "ongoing"
            if (dispatchedToday || inTravel || state.travelLimit) {
                steps.add("派遣:跳过")
            } else {
                val code = doDepart(token)
                steps.add("派遣:${if (isOkCode(code)) "成功" else code}")
                if (!isOkCode(code)) failed = true
                refreshState(account.id)
            }
        } catch (e: Exception) {
            steps.add("异常:${e.message ?: "未知错误"}")
            failed = true
        }

        val detail = steps.joinToString(" · ")
        val anyAction = steps.any { it.endsWith("成功") }
        return when {
            failed -> ItemResult(account, ItemResult.Status.FAILED, detail)
            anyAction -> ItemResult(account, ItemResult.Status.SUCCESS, detail)
            else -> ItemResult(account, ItemResult.Status.SKIPPED, detail)
        }
    }

    private fun sleepInterruptible(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (!cancelled.get() && System.currentTimeMillis() < end) {
            try {
                Thread.sleep(Math.min(200L, end - System.currentTimeMillis()))
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
    }
}
