package com.wbhub.manager

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.content.ContentValues
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.util.TypedValue
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.UUID
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

class MainActivity : Activity() {
    // ===== 尺寸令牌：全站按键统一（2026-12-06 v1.0.7：按键降高 34→28，字号 11→12sp，圆角 8→10）
    // 按键文字溢出自动降字号（下限 8sp），与极简令牌预览 v12 同口径
    private val BTN_H = 28
    private val BTN_TEXT = 12f
    private val BTN_R = 10
    // 统一四层圆角（墨账设计包）：面板/弹层 18 / 大卡片 14 / 小卡片 10 / 按键 10
    private val R_PANEL = 18
    private val R_CARD = 14
    private val R_SMALL = 10
    // 统一间距：卡片距屏幕 10dp，卡片间距 8dp，卡片内距上下10/左右12（同回测中枢基准）
    private val GAP_SCREEN = 10
    private val GAP_CARD = 8

    private lateinit var store: SecureStore
    private var accounts: MutableList<AccountProfile> = mutableListOf()
    private var selectedId: String? = null
    private var pendingState: String = ""
    private val states = java.util.concurrent.ConcurrentHashMap<String, LiveState>()
    private val logs = mutableListOf<String>()
    private val logLock = Any()

    private lateinit var pal: Theme.Palette
    private lateinit var root: LinearLayout
    private var headerBar: View? = null
    private lateinit var pages: FrameLayout
    private lateinit var overviewPage: ScrollView
    private lateinit var accountPage: ScrollView
    private lateinit var settingsPage: ScrollView
    private lateinit var navItems: MutableList<View>
    private lateinit var overviewContainer: LinearLayout
    private lateinit var accountContainer: LinearLayout
    private lateinit var settingsContainer: LinearLayout
    // 一键面板在总览与设置页各存在一份：两个页面各持一张登记表，重建时只清自己的，
    // 进度更新时合并广播 —— 避免单页重绘把另一页的引用冲掉（旧实现的真实缺陷）。
    private class BatchViews(val status: TextView, val bar: ProgressBar)
    private val overviewBatch = mutableListOf<BatchViews>()
    private val settingsBatch = mutableListOf<BatchViews>()
    private var batchProgressLine = "正在执行…"
    private var batchPercent = 0


    private var batchRunning = false
    private var runningBatch: BatchRunner.Action? = null
    private var currentPage = 0
    private var activeRunner: BatchRunner? = null

    private val REQ_IMPORT_FILE = 1001
    private val REQ_EXPORT_FILE = 1002
    // 导出目标格式：false = 本应用中明文备份(v2)，true = All-in 账号格式(all-in-accounts v1)
    private var exportForAllIn = false
    private val themeTick = Handler(Looper.getMainLooper())
    private var lastNight: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashHandler()
        pal = Theme.palette(this)
        lastNight = pal.night
        currentPage = savedInstanceState?.getInt("page", 0) ?: 0
        store = SecureStore(this)
        accounts = store.load()
        val active = store.getActiveAccount()
        selectedId = active?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.firstOrNull()?.id
        setContentView(buildUi())
        applyEdgeToEdge()
        addLog("账号管理中枢启动，账号数 ${accounts.size}")
        refreshAll()
        refreshStatesAsync()
        startThemeTick()
    }

    override fun onResume() {
        super.onResume()
        syncAutoTheme()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("page", currentPage)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        themeTick.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** 跟随系统 / 日出日落模式下，解析结果变化时重建界面。 */
    private fun syncAutoTheme() {
        val m = Theme.mode(this)
        if (m == Theme.MODE_LIGHT || m == Theme.MODE_DARK) return
        if (Theme.isNight(this) != lastNight) recreate()
    }

    private fun startThemeTick() {
        themeTick.postDelayed(object : Runnable {
            override fun run() {
                syncAutoTheme()
                themeTick.postDelayed(this, 60_000L)
            }
        }, 60_000L)
    }

    // ==================== 主框架 ====================

    private fun buildUi(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // 页面底色保持纯色（浅色=纯白），只有卡片与按键用玻璃材质
            setBackgroundColor(pal.bg)
            layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        headerBar = headerView()
        root.addView(headerBar)

        pages = SwipeContainer(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            // 不留底部 viewport 空白：ScrollView 直接延伸到屏幕底（含手势条后方），
            // 滚动时内容从小白条底下穿过（悬浮）；末屏避让由各容器 56dp 内距负责
        }
        overviewPage = pageScroll()
        accountPage = pageScroll()
        settingsPage = pageScroll()
        overviewContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        accountContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        settingsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        overviewPage.addView(overviewContainer)
        accountPage.addView(accountContainer)
        settingsPage.addView(settingsContainer)
        pages.addView(overviewPage)
        pages.addView(accountPage)
        pages.addView(settingsPage)
        root.addView(pages)
        // 小白条（手势导航条）适配：header 顶部避让状态栏，pages 底部避让导航条，
        // 内容从小白条底下穿过（edge-to-edge，窗口透明、内容延伸到系统栏后方）
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                top = insets.getInsets(android.view.WindowInsets.Type.statusBars()).top
                bottom = insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            headerBar?.setPadding(0, dp(6) + top, 0, dp(10))
            // 页面 viewport 不吃导航条 inset：内容延伸到手势条后方滚动（悬浮）
            pages.setPadding(0, 0, 0, 0)
            insets
        }
        showPage(currentPage)
        return root
    }

    private fun pageScroll(): ScrollView = ScrollView(this).apply {
        layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        setBackgroundColor(pal.bg)
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    /**
     * 页面容器：拦截「纯水平」滑动做左右切页（左滑下一页、右滑上一页）。
     * 纵向滑动不拦截（交还给子 ScrollView），按键点击不受影响。
     */
    private inner class SwipeContainer(context: Context) : FrameLayout(context) {
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var tracking = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    tracking = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    // 只有明显「横向」且超过触摸阈值才拦截，避免抢走纵向滚动与点击
                    if (!tracking && Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > touchSlop) {
                        tracking = true
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val was = tracking
                    tracking = false
                    if (was) return true
                }
            }
            return false
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_MOVE && tracking) return true
            if (ev.actionMasked == MotionEvent.ACTION_UP && tracking) {
                tracking = false
                val dx = ev.x - downX
                if (Math.abs(dx) > dp(60)) {
                    if (dx < 0 && currentPage < 2) showPage(currentPage + 1)
                    else if (dx > 0 && currentPage > 0) showPage(currentPage - 1)
                }
                return true
            }
            return super.onTouchEvent(ev)
        }
    }

    private fun applyEdgeToEdge() {
        // 小白条（手势导航条）适配：状态栏与导航条全透明，内容延伸到系统栏后方，
        // 顶部/底部避让由 buildUi 里的 insets 监听注入 padding。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        val lightIcons = if (pal.night) 0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
        val lightNav = if (pal.night) 0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.setSystemBarsAppearance(
                lightIcons or lightNav,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                (if (pal.night) 0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) or
                (if (!pal.night && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        }
        if (this::root.isInitialized) root.requestApplyInsets()
    }

    private fun headerView(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // 顶栏与页面同底色，无分隔线/阴影
            setBackgroundColor(pal.bg)
            setPadding(0, dp(6), 0, dp(10))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            setPadding(dp(12), 0, dp(12), 0)
        }
        row.addView(TextView(this).apply {
            text = "账号管理中枢"
            // v1.0.8：顶栏标题对齐三中枢统一规格（与 am / pnl 同为 16px）
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(pal.text)
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        })
        navItems = mutableListOf()
        // 三个独立导航键：白键 + 选中蓝，无外层轨道
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(10) }
        }
        listOf("总览", "账号", "设置").forEachIndexed { i, label ->
            val b = buttonView().apply {
                text = label
                applyActive(this, i == 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f).apply { if (i > 0) leftMargin = dp(6) }
                setOnClickListener { showPage(i) }
            }
            nav.addView(b)
            navItems.add(b)
        }
        row.addView(nav)
        header.addView(row)
        return header
    }

    /** 全站按键：白键（深色半透明白）+ 发丝描边；selected = 选中/运行中，蓝底。 */
    private fun glassChip(radius: Int, selected: Boolean = false): GradientDrawable =
        GradientDrawable().apply {
            // 传入值一律按 dp 解释（此前直接当 px 用，真机上圆角几乎不可见）
            cornerRadius = dp(radius).toFloat()
            if (selected) {
                setColor(pal.primary)
            } else {
                setColor(if (pal.night) Color.argb(26, 255, 255, 255) else Color.WHITE)
                setStroke(dp(1).coerceAtLeast(1), tint(pal.text, if (pal.night) 46 else 41))
            }
        }

    /** 选中/运行中统一态：蓝底白字加粗；否则恢复普通白键。 */
    private fun applyActive(b: TextView, active: Boolean) {
        b.background = glassChip(BTN_R, selected = active)
        b.setTextColor(if (active) pal.onPrimary else pal.text)
        b.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
    }

    /** 全站按键构造：平时统一白键，primary 只加粗；蓝底只用于选中/运行中（applyActive）。 */
    private fun glassButton(label: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        buttonView().apply {
            text = label
            setTextColor(pal.text)
            background = glassChip(BTN_R)
            if (primary) setTypeface(null, Typeface.BOLD)
            setOnClickListener { onClick() }
        }

    private fun showPage(index: Int) {
        currentPage = index
        overviewPage.visibility = if (index == 0) View.VISIBLE else View.GONE
        accountPage.visibility = if (index == 1) View.VISIBLE else View.GONE
        settingsPage.visibility = if (index == 2) View.VISIBLE else View.GONE
        navItems.forEachIndexed { i, item -> applyActive(item as TextView, i == index) }
        when (index) {
            0 -> refreshOverview()
            1 -> refreshAccounts()
            2 -> refreshSettings()
        }
    }

    // ==================== UI 小工具 ====================

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * 全站按键统一构造器。
     * 不用 android.widget.Button：它默认带 48dp minHeight、64dp minWidth、内边距与 allCaps，
     * 在 28dp 高度下会把文字基线推到视口之外，真机上表现为文字上半截被裁掉。
     */
    private fun buttonView(): TextView = TextView(this).apply {
        gravity = Gravity.CENTER
        minHeight = 0
        minimumHeight = 0
        minimumWidth = 0
        includeFontPadding = false
        setPadding(0, 0, 0, 0)
        textSize = BTN_TEXT
        // v1.0.7：按键文字溢出时自动降字号（下限 8sp，与预览 fitBtnText 同口径）
        addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val tv = v as TextView
            val s = tv.text?.toString() ?: return@addOnLayoutChangeListener
            val avail = tv.width - tv.paddingLeft - tv.paddingRight
            if (avail <= 0) return@addOnLayoutChangeListener
            val cur = tv.textSize / resources.displayMetrics.scaledDensity
            if (tv.paint.measureText(s) > avail) {
                var f = cur
                var guard = 24
                while (guard-- > 0 && f > 8f && tv.paint.measureText(s) > avail) {
                    f -= 0.5f
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, f)
                }
            } else if (cur < BTN_TEXT) {
                var f = BTN_TEXT
                while (f > 8f && tv.paint.measureText(s) > avail) f -= 0.5f
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, f)
            }
        }
    }

    /** 给实色加透明度：玻璃卡片里的色块用半透明才不闷。 */
    private fun tint(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun rounded(color: Int, radius: Int, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            // 传入值按 dp 解释
            cornerRadius = dp(radius).toFloat()
            if (stroke > 0) setStroke(stroke, strokeColor)
        }

    private fun cardView(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(10), dp(12), dp(10))
        // v1.0.7：扁平卡片，去投影（与预览一致，靠面色 + 发丝描边分层）
        background = glassSurface(R_CARD)
        elevation = 0f
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(GAP_CARD) }
    }

    /** 卡片面：纯色卡（浅色纯白 / 深色纯深）+ 发丝描边，配合 elevation 出投影。 */
    private fun glassSurface(radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(pal.card)
        // 传入值按 dp 解释
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1).coerceAtLeast(1), tint(pal.text, if (pal.night) 40 else 26))
    }

    /**
     * 卡片标题行。trailing 不为空时右侧挂一个动作键（如「积分到期提醒」的刷新），
     * 标题占满剩余宽度、按键右对齐；不传则维持原来的单行 TextView。
     */
    private fun sectionTitle(text: String, sub: String = "", trailing: View? = null): View {
        val label = if (sub.isBlank()) text else "$text   $sub"
        if (trailing == null) return TextView(this).apply {
            this.text = label
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(pal.text)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(7) }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(7) }
        }
        row.addView(TextView(this).apply {
            this.text = label
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(pal.text)
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        })
        row.addView(trailing)
        return row
    }

    /** 卡片标题右侧的小动作键：与全站按键同高同圆角，只做窄键（不撑满）。 */
    private fun titleAction(label: String, onClick: () -> Unit): TextView =
        glassButton(label, onClick = onClick).apply {
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, dp(BTN_H)).apply { leftMargin = dp(8) }
            setPadding(dp(10), 0, dp(10), 0)
        }

    private fun bodyText(text: String, size: Float = 12.5f, color: Int = pal.sub): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun primaryButton(text: String, onClick: () -> Unit): TextView =
        glassButton(text, true, onClick).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(BTN_H))
        }

    private fun outlineButton(text: String, onClick: () -> Unit): TextView =
        glassButton(text, false, onClick).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f)
        }

    // ==================== 总览页 ====================

    private fun refreshOverview() {
        overviewContainer.removeAllViews()
        overviewContainer.setPadding(dp(GAP_SCREEN), dp(GAP_SCREEN), dp(GAP_SCREEN), dp(56))
        overviewContainer.addView(overviewStats())
        overviewContainer.addView(batchCard())
        overviewContainer.addView(expiryRiskPanel())
    }

    /** 总览页一键操作卡片：cardView 包裹批量面板，与下方卡片保持 GAP_CARD 间距。 */
    private fun batchCard(): View {
        val card = cardView()
        card.addView(sectionTitle("一键操作"))
        card.addView(batchPanel(overviewBatch))
        return card
    }

    private fun overviewStats(): View {
        val card = cardView()
        card.addView(sectionTitle("账号总览", "· ${nowLabel()}"))

        val validAccounts = accounts.filter { states[it.id]?.validCredits?.let { v -> v >= 0.0 } == true }
        val totalAccounts = accounts.size
        val totalCredits = validAccounts.sumOf { states[it.id]?.validCredits ?: 0.0 }
        val soonCredits = validAccounts.sumOf { states[it.id]?.expiringSoonCredits ?: 0.0 }
        val nearest = validAccounts.mapNotNull { states[it.id]?.nearestExpireAt?.takeIf { t -> t > 0L } }.minOrNull()

        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        grid.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statBox("账号总数", totalAccounts.toString(), pal.primary))
            addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
            addView(statBox("有效积分合计", fmtNum(totalCredits), pal.green))
        })
        grid.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
            addView(statBox("30天内到期", fmtNum(soonCredits), pal.amber))
            addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
            addView(statBox("最近到期日", nearest?.let { fmtDate(it) } ?: "—", pal.text))
        })
        card.addView(grid)
        return card
    }

    /** 小卡片统一淡蓝底（与积分余额卡同色系），数字仍保留语义色。 */
    private fun statBox(label: String, value: String, color: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        setPadding(dp(9), dp(9), dp(8), dp(9))
        background = rounded(pal.card, R_SMALL, 1, tint(pal.text, if (pal.night) 28 else 26))
        addView(TextView(this@MainActivity).apply {
            text = label; textSize = 11f; setTextColor(pal.sub)
        })
        addView(TextView(this@MainActivity).apply {
            text = value; textSize = 18f; setTypeface(null, Typeface.BOLD); setTextColor(color)
            setSingleLine()
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(5) }
        })
    }

    /**
     * 一键操作面板：总览卡片与设置页「批量风控」共用同一份实现。
     * 运行中在卡片内实时显示进程（进度条 + 百分比 + 当前账号与结果），
     * 两个入口各自持有自己的 TextView / ProgressBar，分别登记到 overviewBatch / settingsBatch，
     * 由 updateBatchProgress 合并广播 —— 避免此前只更新最后创建的那一份（设置页），总览卡片进度不动。
     */
    private fun batchPanel(registry: MutableList<BatchViews>): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }
        val status = TextView(this).apply {
            text = if (batchRunning) batchProgressLine else "就绪 · 共 ${accounts.size} 个账号"
            textSize = 11f
            setTextColor(if (batchRunning) pal.primary else pal.faint)
            setSingleLine()
        }
        registry.clear()
        box.addView(status)

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = batchPercent
            visibility = if (batchRunning) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(6)).apply { topMargin = dp(7) }
            progressTintList = android.content.res.ColorStateList.valueOf(pal.primary)
            progressBackgroundTintList =
                android.content.res.ColorStateList.valueOf(tint(pal.text, if (pal.night) 30 else 22))
        }
        registry += BatchViews(status, bar)
        box.addView(bar)

        // 一行四个：一键运行（签到→领奖→派遣）/ 一键签到 / 一键领奖 / 一键派遣
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(9) }
        }
        listOf(
            "一键运行" to BatchRunner.Action.START_ALL,
            "一键签到" to BatchRunner.Action.CHECKIN,
            "一键领奖" to BatchRunner.Action.CLAIM,
            "一键派遣" to BatchRunner.Action.DEPART
        ).forEachIndexed { i, (label, action) ->
            if (i > 0) row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
            val b = glassButton(label) { confirmBatch(action) }
            // 运行中的那个批次动作：主色实心表示「运作中」，其余按键同时禁点
            if (runningBatch == action) applyActive(b, true)
            b.isEnabled = !batchRunning
            b.layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f)
            row.addView(b)
        }
        box.addView(row)

        val cancel = TextView(this).apply {
            text = "停止当前批次"
            textSize = BTN_TEXT
            setTextColor(pal.red)
            gravity = Gravity.CENTER
            visibility = if (batchRunning) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(BTN_H)).apply { topMargin = dp(8) }
            setOnClickListener {
                activeRunner?.cancel()
                updateBatchStatus("正在停止…（当前账号处理完后中止）")
            }
        }
        box.addView(cancel)
        return box
    }

    /** 运行中把「进度 x/y · 百分比 · 账号：结果」广播到所有一键面板（总览 + 设置）。 */
    private fun updateBatchProgress(done: Int, total: Int, line: String) {
        batchProgressLine = line
        batchPercent = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)
        (overviewBatch + settingsBatch).forEach { v ->
            v.status.text = line
            v.status.setTextColor(pal.primary)
            v.bar.progress = batchPercent
        }
    }

    /** 只改状态文案（如「正在停止…」），不动进度条。 */
    private fun updateBatchStatus(line: String) {
        batchProgressLine = line
        (overviewBatch + settingsBatch).forEach { v ->
            v.status.text = line
            v.status.setTextColor(pal.primary)
        }
    }

    private fun expiryRiskPanel(): View {
        val card = cardView()
        // 标题右侧「刷新」：只刷实时状态（积分 / 有效期），不动账号与设置
        card.addView(sectionTitle("积分到期提醒", "· 按最近到期日", titleAction("刷新") {
            if (accounts.none { store.loadToken(it.id) != null }) {
                toast("没有已登录账号可刷新")
            } else {
                toast("正在刷新实时状态…")
                refreshStatesAsync(force = true)
            }
        }))
        // 显示「最近到期日当天实际到期的积分」；逐笔缺失时回退到 30 天累计，避免误显 0。
        val risky = accounts.mapNotNull { acc ->
            val st = states[acc.id] ?: return@mapNotNull null
            val actual = st.nearestExpireCredits
            val shown = if (actual > 0.0) actual else st.expiringSoonCredits
            val nearest = st.nearestExpireAt
            if (shown > 0.0 && nearest > 0L) Triple(acc, shown, nearest) else null
        }.sortedBy { it.third }

        if (risky.isEmpty()) {
            card.addView(bodyText("暂无 30 天内到期的积分，或尚未拉取到有效期数据。"))
            return card
        }
        risky.forEach { (acc, soon, nearest) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(7), 0, dp(7))
            }
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            }
            left.addView(TextView(this).apply {
                text = acc.alias; textSize = 13f; setTextColor(pal.text); setTypeface(null, Typeface.BOLD)
            })
            left.addView(TextView(this).apply {
                text = "${fmtDate(nearest)} 到期 · 剩 ${leftText(nearest)}"
                textSize = 11f; setTextColor(if (daysLeft(nearest) <= 7) pal.red else pal.amber)
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) }
            })
            row.addView(left)
            row.addView(TextView(this).apply {
                text = fmtNum(soon); textSize = 15f; setTypeface(null, Typeface.BOLD)
                setTextColor(if (daysLeft(nearest) <= 7) pal.red else pal.amber)
                gravity = Gravity.END
            })
            card.addView(row)
        }
        return card
    }

    // ==================== 账号页 ====================

    private fun refreshAccounts() {
        accountContainer.removeAllViews()
        accountContainer.setPadding(dp(GAP_SCREEN), dp(GAP_SCREEN), dp(GAP_SCREEN), dp(56))

        // 顶部操作条：三个独立键一行均分（导入已合并进设置页）
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(9) }
        }
        val add = glassButton("扫码添加") { showScanLoginDialog() }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f) }
        val phone = glassButton("授权页登录") { showAuthPageDialog() }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f).apply { leftMargin = dp(8) } }
        val ref = glassButton("刷新") { refreshStatesAsync(force = true) }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f).apply { leftMargin = dp(8) } }
        bar.addView(add)
        bar.addView(phone)
        bar.addView(ref)
        accountContainer.addView(bar)

        if (accounts.isEmpty()) {
            val empty = cardView()
            empty.addView(bodyText("还没有账号。点「扫码添加」或「授权页登录」，或在「设置 → 导入数据」里导入。", 13f, pal.sub))
            accountContainer.addView(empty)
            return
        }

        // 账号切换：一行三个账号按键，点哪个看哪个
        val current = accounts.firstOrNull { it.id == selectedId } ?: accounts.first()
        val sw = cardView()
        sw.addView(sectionTitle("账号切换"))
        accounts.chunked(3).forEachIndexed { r, chunk ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    .apply { if (r > 0) topMargin = dp(6) }
            }
            chunk.forEachIndexed { i, acc ->
                if (i > 0) row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
                val b = glassButton(acc.alias) {
                    selectedId = acc.id
                    store.setActiveAccount(acc.id)
                    showPage(currentPage)
                }
                applyActive(b, acc.id == current.id)
                b.isSingleLine = true
                b.ellipsize = android.text.TextUtils.TruncateAt.END
                b.layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f)
                row.addView(b)
            }
            // 不足三个时补占位，保持三等分对齐
            repeat(3 - chunk.size) {
                row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
                row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f) })
            }
            sw.addView(row)
        }
        accountContainer.addView(sw)

        accountContainer.addView(accountModule(current))
    }

    private fun accountModule(account: AccountProfile): View {
        val live = states[account.id] ?: LiveState()
        val card = cardView()

        // 标题行
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        }
        titleBox.addView(TextView(this).apply {
            text = account.alias; textSize = 16f; setTypeface(null, Typeface.BOLD)
            setTextColor(pal.text)
        })
        titleBox.addView(TextView(this).apply {
            text = "${account.platform} · ${maskUid(account.id)}"
            textSize = 11.5f; setTextColor(pal.faint)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) }
        })
        head.addView(titleBox)
        head.addView(tag(
            if (live.todayCheckedIn) "今日已签" else "今日未签",
            if (live.todayCheckedIn) pal.greenSoft else pal.amberSoft,
            if (live.todayCheckedIn) pal.green else pal.amber
        ))
        card.addView(head)

        if (live.error.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = "状态拉取异常：${live.error}"
                textSize = 11f; setTextColor(pal.red)
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }
            })
        }

        // 积分余额主视觉
        val bal = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(pal.card, R_CARD, 1, tint(pal.text, if (pal.night) 28 else 26))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(9) }
        }
        bal.addView(TextView(this).apply {
            text = "积分余额"; textSize = 11.5f; setTextColor(pal.sub)
        })
        bal.addView(TextView(this).apply {
            text = if (live.validCredits >= 0.0) fmtNum(live.validCredits) else "—"
            textSize = 30f; setTypeface(null, Typeface.BOLD); setTextColor(pal.primary)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) }
        })
        if (live.nearestExpireAt > 0L) {
            bal.addView(TextView(this).apply {
                text = "最近到期 ${fmtDate(live.nearestExpireAt)} · 剩 ${leftText(live.nearestExpireAt)}"
                textSize = 11.5f
                setTextColor(if (daysLeft(live.nearestExpireAt) <= 7) pal.red else pal.sub)
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(3) }
            })
        }
        card.addView(bal)

        // 有效期分档
        card.addView(creditPanel(live))

        // 三个小指标
        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }
        stats.addView(miniStat("连续签到", "${live.streakDays}天"))
        stats.addView(miniStat("今日获得", live.todayEarned.toString()))
        stats.addView(miniStat("30天到期", if (live.expiringSoonCredits > 0.0) fmtNum(live.expiringSoonCredits) else "0"))
        card.addView(stats)

        // 旅行状态
        card.addView(TextView(this).apply {
            text = "猫猫旅行 · ${travelLine(live, account)}"
            textSize = 11.5f; setTextColor(pal.sub)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        })

        // 操作按钮
        val ops = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }
        val bCheck = glassButton(if (live.todayCheckedIn) "已签到" else "签到", !live.todayCheckedIn) { runCheckin(account) }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f); isEnabled = !live.todayCheckedIn }
        val departDone = live.travelRecordsToday > 0 || live.travelState == "travelling" || live.travelState == "ongoing"
        val bDepart = glassButton(if (departDone) "已派遣" else "派遣", !departDone) { runDepart(account) }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f); isEnabled = !departDone }
        val bClaim = glassButton("领奖") { runClaim(account) }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f) }
        ops.addView(bCheck); ops.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        ops.addView(bDepart); ops.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        ops.addView(bClaim)
        card.addView(ops)

        // 次级操作
        val sub = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }
        }
        sub.addView(textLink("今日获得") { showEarnDialog(account) })
        sub.addView(textLink("编辑") { showEditDialog(account) })
        sub.addView(textLink("删除") { confirmDelete(account) })
        card.addView(sub)
        return card
    }

    private fun textLink(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text; textSize = BTN_TEXT; setTextColor(pal.sub)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        setOnClickListener { onClick() }
    }

    private fun creditPanel(live: LiveState): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(pal.card, R_CARD, 1, tint(pal.text, if (pal.night) 28 else 26))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }
        box.addView(TextView(this).apply {
            text = "积分有效期分档"; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(pal.text)
        })
        if (live.creditSlices.isEmpty()) {
            box.addView(TextView(this).apply {
                text = if (live.validCredits < 0.0) "尚未拉取到积分数据" else "接口未提供分档明细"
                textSize = 11f; setTextColor(pal.faint)
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(5) }
            })
            return box
        }
        live.creditSlices.filter { it.remain > 0.0 }.forEach { slice ->
            box.addView(sliceRow(slice))
        }
        box.setOnLongClickListener {
            if (live.creditRaw.isNotBlank()) { showTextDialog("积分接口原始返回", live.creditRaw); true } else false
        }
        return box
    }

    private fun sliceRow(slice: CreditSlice): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(4))
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = sliceLabel(slice); textSize = 12f; setTextColor(pal.text)
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        })
        head.addView(TextView(this).apply {
            text = "${fmtNum(slice.remain)} / ${fmtNum(slice.total)}"
            textSize = 11.5f; setTextColor(pal.sub)
        })
        row.addView(head)

        val barBg = LinearLayout(this).apply {
            background = rounded(pal.line, 12)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(6)).apply { topMargin = dp(5) }
        }
        val usedRatio = if (slice.total > 0.0) (slice.used / slice.total).coerceIn(0.0, 1.0).toFloat() else 0f
        val barFill = View(this).apply {
            background = rounded(
                if (slice.expireAt > 0L && daysLeft(slice.expireAt) <= 7) pal.red else pal.primary, 16
            )
            layoutParams = LinearLayout.LayoutParams((usedRatio * 100).toInt(), MATCH_PARENT, 0f)
        }
        barBg.addView(barFill)
        row.addView(barBg)

        val detail = sliceDetail(slice)
        if (detail.isNotBlank()) {
            row.addView(TextView(this).apply {
                text = detail; textSize = 10.5f; setTextColor(pal.faint)
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(3) }
            })
        }
        return row
    }

    private fun sliceLabel(slice: CreditSlice): String {
        val name = slice.label.ifBlank { kindLabel(slice.kind) }
        return if (slice.count > 1) "$name（${slice.count}笔）" else name
    }

    private fun kindLabel(kind: String): String = when (kind) {
        "plan_base" -> "套餐基础积分"
        "plan_bonus" -> "套餐赠送积分"
        "addon" -> "加量包积分"
        "benefit" -> "平台奖励积分"
        "enterprise" -> "企业额度"
        else -> if (kind.isBlank()) "积分" else kind
    }

    private fun sliceDetail(slice: CreditSlice): String {
        val parts = mutableListOf<String>()
        if (slice.used > 0.0) parts.add("已用 ${fmtNum(slice.used)}")
        if (slice.expireAt > 0L) parts.add("${fmtDate(slice.expireAt)} 到期 · 剩 ${leftText(slice.expireAt)}")
        return parts.joinToString(" · ")
    }

    private fun miniStat(label: String, value: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        setPadding(dp(8), dp(8), dp(8), dp(8))
        background = rounded(pal.card, R_CARD, 1, tint(pal.text, if (pal.night) 28 else 26))
        addView(TextView(this@MainActivity).apply { text = label; textSize = 10.5f; setTextColor(pal.faint) })
        addView(TextView(this@MainActivity).apply {
            text = value; textSize = 14f; setTypeface(null, Typeface.BOLD); setTextColor(pal.text)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) }
        })
    }

    private fun tag(text: String, bg: Int, fg: Int): TextView = TextView(this).apply {
        this.text = text; textSize = 11f; setTextColor(fg)
        setPadding(dp(9), dp(4), dp(9), dp(4))
        background = rounded(tint(bg, if (pal.night) 150 else 170), BTN_R, 1, pal.glassLine)
    }

    private fun travelLine(live: LiveState, account: AccountProfile): String {
        if (live.travelState == "arrived") {
            return "${live.travelLocation.ifBlank { "—" }} · 待领取 ${live.travelReward} 积分"
        }
        if (live.travelState == "travelling" || live.travelState == "ongoing") {
            val mins = (live.travelRemaining / 60).coerceAtLeast(0)
            return "${live.travelLocation.ifBlank { "旅行中" }} · 剩 ${mins} 分钟"
        }
        if (live.travelState == "idle") {
            return if (live.travelLimit) "今日已完成" else "可派遣"
        }
        if (account.catTravelStart <= 0L) return "可派遣"
        return "待派遣"
    }

    // ==================== 设置页 ====================

    private fun refreshSettings() {
        settingsContainer.removeAllViews()
        settingsContainer.setPadding(dp(GAP_SCREEN), dp(GAP_SCREEN), dp(GAP_SCREEN), dp(56))

        // 外观：四档一行，纯文本
        val look = cardView()
        look.addView(sectionTitle("外观"))
        val lookRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }
        val modes = listOf(
            Theme.MODE_LIGHT to "日间模式",
            Theme.MODE_DARK to "夜间模式",
            Theme.MODE_SYSTEM to "跟随系统",
            Theme.MODE_SOLAR to "日出日落"
        )
        val curMode = Theme.mode(this)
        modes.forEachIndexed { i, (m, label) ->
            if (i > 0) lookRow.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(5), 1)
            })
            lookRow.addView(glassButton(label) { setThemeMode(m) }
                .apply {
                    applyActive(this, m == curMode)
                    layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f)
                })
        }
        look.addView(lookRow)
        look.addView(bodyText(Theme.modeNote(this), 11f, pal.faint).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }
        })
        settingsContainer.addView(look)

        // 数据
        val data = cardView()
        data.addView(sectionTitle("数据"))
        data.addView(bodyText("账号与令牌用本机密钥加密存储，不上传。导入/导出请妥善保管凭据。"))
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }
        row1.addView(outlineButton("导出数据") { exportBackup() })
        row1.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        row1.addView(outlineButton("导入本应用备份") { importBackup() })
        data.addView(row1)
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        row2.addView(outlineButton("导入外部账号") { showImportDialog() })
        row2.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        row2.addView(outlineButton("清空日志") { clearCrashLog() })
        data.addView(row2)
        settingsContainer.addView(data)

        // 风控
        val risk = cardView()
        risk.addView(sectionTitle("批量风控"))
        risk.addView(bodyText("一键签到/派遣：严格串行，相邻账号之间随机等待 3~8 秒，自动跳过今日已完成项，任一账号失败立即停止。"))
        risk.addView(bodyText("该设计用于降低触发服务端频率风控的概率；不会并发、不做定时轮询、不修改任何客户端指纹。", 11f, pal.faint).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }
        })
        risk.addView(batchPanel(settingsBatch))
        settingsContainer.addView(risk)

        // 关于
        val about = cardView()
        about.addView(sectionTitle("关于"))
        about.addView(bodyText("账号管理中枢 ${appVersionLabel()}"))
        about.addView(bodyText(
            "非官方个人工具，仅用于在本机管理你自己的账号。所调用的登录/状态/签到/派遣接口为第三方公开模块使用的非公开端点，随时可能变更。请自行评估合规性，风险自负。",
            11f, pal.faint
        ).apply { layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) } })
        settingsContainer.addView(about)
    }

    private fun setThemeMode(newMode: Int) {
        Theme.setMode(this, newMode)
        lastNight = Theme.isNight(this)
        recreate()
    }

    // ==================== 批量操作 ====================

    private fun confirmBatch(action: BatchRunner.Action) {
        if (batchRunning) { toast("已有批次正在执行"); return }
        val targets = accounts.filter { store.loadToken(it.id) != null }
        if (targets.isEmpty()) {
            AlertDialog.Builder(this).setTitle("没有可执行账号")
                .setMessage("请先添加账号或导入数据，且确保账号已登录（有本地凭据）。")
                .setPositiveButton("知道了", null).show()
            return
        }
        val name = batchName(action)
        val skipNote = when (action) {
            BatchRunner.Action.CHECKIN -> "今日已签到的账号会自动跳过"
            BatchRunner.Action.DEPART -> "今日已派遣/旅行中的账号会自动跳过"
            BatchRunner.Action.CLAIM -> "没有待领旅行奖励的账号会自动跳过"
            BatchRunner.Action.START_ALL -> "每步已完成的自动跳过（签到→领奖→派遣）"
        }
        val est = if (action == BatchRunner.Action.START_ALL) targets.size * 9 / 60 + 1 else targets.size * 5 / 60 + 1
        AlertDialog.Builder(this)
            .setTitle("一键${name} · ${targets.size} 个账号")
            .setMessage(
                "将逐个账号执行${name}：\n" +
                    "· 严格串行，不并发\n" +
                    "· 相邻账号随机间隔 3~8 秒\n" +
                    "· $skipNote\n" +
                    "· 任一账号失败立即停止\n\n" +
                    "预计耗时约 $est 分钟内。执行中可随时点「停止当前批次」。"
            )
            .setPositiveButton("开始$name") { _, _ -> runBatch(action, targets) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun batchName(action: BatchRunner.Action): String = when (action) {
        BatchRunner.Action.CHECKIN -> "签到"
        BatchRunner.Action.DEPART -> "派遣"
        BatchRunner.Action.CLAIM -> "领奖"
        BatchRunner.Action.START_ALL -> "运行"
    }

    private fun runBatch(action: BatchRunner.Action, targets: List<AccountProfile>) {
        batchRunning = true
        runningBatch = action
        // 重置进程：新批次从 0% 起算，卡片上先显示「准备中」
        batchPercent = 0
        batchProgressLine = "准备中 · 共 ${targets.size} 个账号"
        refreshAll()
        val runner = BatchRunner(
            minGapMs = 3000L,
            maxGapMs = 8000L,
            stopOnFailure = true,
            loadToken = { id -> freshToken(id) },
            readState = { id -> states[id] ?: LiveState() },
            doCheckin = { token -> OAuthClient.doCheckin(token) },
            doDepart = { token -> OAuthClient.departTravel(token, Random.nextInt(1, 5)) },
            doClaim = { token -> OAuthClient.claimTravel(token) },
            refreshState = { id -> refreshOneState(id) }
        )
        activeRunner = runner
        Thread {
            val summary = runner.run(action, targets) { done, total, result ->
                runOnUiThread {
                    val pct = (done * 100 / total.coerceAtLeast(1))
                    updateBatchProgress(
                        done, total,
                        "进度 $done/$total · $pct% · ${result.account.alias}：${statusText(result.status)}"
                    )
                    addLog("批量${batchName(action)} ${result.account.alias}: ${result.status} ${result.detail}")
                }
            }
            runOnUiThread {
                batchRunning = false
                runningBatch = null
                activeRunner = null
                refreshAll()
                val name = batchName(action)
                val msg = buildString {
                    append("${name}完成：成功 ${summary.success}，跳过 ${summary.skipped}，失败 ${summary.failed}")
                    if (summary.aborted) append("\n⚠ 因失败已自动停止，请检查失败账号后重试")
                    if (summary.cancelled) append("\n已手动停止")
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("一键${name}结果")
                    .setMessage(msg)
                    .setPositiveButton("知道了", null)
                    .show()
            }
        }.start()
    }

    private fun statusText(s: BatchRunner.ItemResult.Status): String = when (s) {
        BatchRunner.ItemResult.Status.SUCCESS -> "成功"
        BatchRunner.ItemResult.Status.SKIPPED -> "跳过"
        BatchRunner.ItemResult.Status.FAILED -> "失败"
        BatchRunner.ItemResult.Status.NO_TOKEN -> "未登录"
    }

    // ==================== 刷新与实时状态 ====================

    private fun refreshAll() {
        if (!::overviewContainer.isInitialized) return
        runOnUiThread {
            safeUi("刷新界面") {
                refreshOverview()
                refreshAccounts()
                refreshSettings()
            }
        }
    }

    private fun safeUi(step: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) {
            appendCrash("UI-$step", e)
            addLog("界面刷新异常($step)：${e.message}")
        }
    }

    /**
     * 取账号凭据，若 access 临近过期（留 5 分钟余量）则先用 refresh token 换新并回写。
     * 与中转站「needsRefresh → refresh 再使用」的口径一致；续期失败保留原 token。
     */
    private fun freshToken(id: String): TokenBundle? {
        var token = store.loadToken(id) ?: return null
        if (OAuthClient.needsRefresh(token)) {
            val updated = OAuthClient.refreshToken(token)
            if (updated != null) {
                store.saveToken(id, updated)
                token = updated
                addLog("账号凭据已自动续期")
            }
        }
        return token
    }

    /** 同步刷新单个账号状态（批量操作内使用），失败写入 error 状态。 */
    private fun refreshOneState(id: String) {
        val token = freshToken(id) ?: return
        try {
            states[id] = OAuthClient.fetchState(token)
        } catch (e: Exception) {
            appendCrash("批量刷新-${id.take(6)}", e)
            states[id] = LiveState(error = e.message ?: "未知错误", updatedAt = System.currentTimeMillis())
        }
    }

    private fun refreshStatesAsync(force: Boolean = false) {
        val snapshot = accounts.toList()
        val targets = snapshot.filter { account ->
            store.loadToken(account.id) != null &&
                (force || System.currentTimeMillis() - (states[account.id]?.updatedAt ?: 0L) >= 30000L)
        }
        if (targets.isEmpty()) {
            if (force) toast("没有已登录账号可刷新")
            return
        }
        addLog("刷新 ${targets.size} 个账号状态")
        val doneLock = Any()
        var remaining = targets.size
        val done = {
            synchronized(doneLock) {
                remaining -= 1
                if (remaining <= 0) runOnUiThread {
                    safeUi("刷新结果") { refreshAll() }
                }
            }
        }
        targets.forEach { account ->
            Thread {
                try {
                    val token = freshToken(account.id)
                    if (token == null) { done(); return@Thread }
                    states[account.id] = OAuthClient.fetchState(token)
                    addLog("状态 ${account.alias} 完成")
                } catch (e: Exception) {
                    appendCrash("状态刷新-${account.alias}", e)
                    states[account.id] = LiveState(error = e.message ?: "未知错误", updatedAt = System.currentTimeMillis())
                    addLog("状态 ${account.alias} 失败：${e.message}")
                } finally { done() }
            }.start()
        }
    }

    private fun runCheckin(account: AccountProfile) {
        val token = freshToken(account.id) ?: return
        toast("签到中…")
        Thread {
            try {
                val result = OAuthClient.doCheckin(token)
                addLog("签到 ${account.alias}: $result")
                val ok = result == "checked_in" || result == "skipped"
                states[account.id] = OAuthClient.fetchState(token)
                runOnUiThread {
                    if (ok) {
                        val live = states[account.id]
                        val streak = live?.streakDays?.toInt()?.takeIf { it > 0 } ?: account.streak
                        updateAccount(account.copy(checkinDate = todayStr(), streak = streak))
                    }
                    toast("签到：${if (ok) "成功" else result}")
                    refreshAll()
                }
            } catch (e: Exception) {
                addLog("签到失败 ${account.alias}: ${e.message}")
                runOnUiThread { toast("签到失败：${e.message ?: "未知错误"}") }
            }
        }.start()
    }

    private fun runClaim(account: AccountProfile) {
        val token = freshToken(account.id) ?: return
        toast("领取中…")
        Thread {
            try {
                val result = OAuthClient.claimTravel(token)
                addLog("领奖 ${account.alias}: $result")
                states[account.id] = OAuthClient.fetchState(token)
                runOnUiThread { toast("领取：${if (result == "claimed") "成功" else result}"); refreshAll() }
            } catch (e: Exception) {
                runOnUiThread { toast("领取失败：${e.message ?: "未知错误"}") }
            }
        }.start()
    }

    private fun runDepart(account: AccountProfile) {
        val token = freshToken(account.id) ?: return
        toast("派遣中…")
        Thread {
            try {
                val result = OAuthClient.departTravel(token, Random.nextInt(1, 5))
                addLog("派遣 ${account.alias}: $result")
                states[account.id] = OAuthClient.fetchState(token)
                runOnUiThread {
                    if (result == "departed") updateAccount(account.copy(catTravelStart = System.currentTimeMillis()))
                    val label = when (result) {
                        "departed" -> "成功"
                        "already_traveling" -> "已在旅行中，已跳过"
                        else -> result
                    }
                    toast("派遣：$label")
                    refreshAll()
                }
            } catch (e: Exception) {
                runOnUiThread { toast("派遣失败：${e.message ?: "未知错误"}") }
            }
        }.start()
    }

    // ==================== 账号档案 ====================

    private fun showEditDialog(account: AccountProfile) {
        val alias = EditText(this).apply {
            setText(account.alias); textSize = 14f; setTextColor(pal.text)
            hint = "账号备注名"
        }
        val note = EditText(this).apply {
            setText(account.note); textSize = 13f; setTextColor(pal.text)
            hint = "备注（选填）"
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
            addView(alias)
            addView(note)
        }
        AlertDialog.Builder(this)
            .setTitle("编辑账号")
            .setView(container)
            .setPositiveButton("保存") { _, _ ->
                updateAccount(account.copy(
                    alias = alias.text.toString().ifBlank { account.alias },
                    note = note.text.toString()
                ))
                toast("已保存")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDelete(account: AccountProfile) {
        AlertDialog.Builder(this)
            .setTitle("删除账号")
            .setMessage("确定删除「${account.alias}」？本机凭据会一并移除，此操作不可撤销。")
            .setPositiveButton("删除") { _, _ ->
                store.deleteToken(account.id)
                if (selectedId == account.id) store.setActiveAccount(null)
                accounts.removeAll { it.id == account.id }
                states.remove(account.id)
                selectedId = accounts.firstOrNull()?.id
                store.setActiveAccount(selectedId)
                persist()
                addLog("删除账号：${account.alias}")
                refreshAll()
                toast("已删除")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun updateAccount(updated: AccountProfile) {
        val index = accounts.indexOfFirst { it.id == updated.id }
        if (index >= 0) accounts[index] = updated
        persist()
    }

    private fun persist() { store.save(accounts) }

    // ==================== 数据导入导出 ====================

    /**
     * 导出弹层：用自定义 View 逐项铺按钮。
     * 不用 setItems —— 系统 AlertDialog 同时设长 setMessage + 4 个 setItems 时，
     * 小屏/大字体下列表区会被测量成 0 高，真机表现为「只有取消按键」，选项完全点不到。
     */
    private fun exportBackup() {
        if (accounts.isEmpty()) { toast("还没有数据"); return }
        // 完全自绘：标题/说明/按钮/取消全部用 pal 着色。
        // 若用系统 AlertDialog，背景由系统主题（恒 Material.Light）决定，夜间模式会出现白底白字。
        val dialog = Dialog(this)
        val rootL = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(14))
            background = rounded(pal.card, R_PANEL)
            layoutParams = LinearLayout.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.92f).toInt(), WRAP_CONTENT
            )
        }
        rootL.addView(TextView(this).apply {
            text = "导出数据"
            textSize = 17f; setTypeface(null, Typeface.BOLD); setTextColor(pal.text)
        })
        rootL.addView(TextView(this).apply {
            text = "明文 JSON 含登录凭据（accessToken / refreshToken），供 checkinhub 自动化与跨设备导入；" +
                "凭据等同账号口令，请勿公开分享。\n加密备份与本机密钥绑定，换机 / 卸载 / 清数据后不可恢复。"
            textSize = 11.5f
            setTextColor(pal.sub)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        })
        fun addOption(label: String, action: () -> Unit) {
            rootL.addView(buttonView().apply {
                text = label
                setTextColor(pal.text)
                background = glassChip(BTN_R)
                setPadding(dp(10), 0, dp(10), 0)
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(BTN_H)).apply {
                    topMargin = dp(9)
                }
                setOnClickListener { dialog.dismiss(); action() }
            })
        }
        addOption("明文 JSON · 保存到下载目录") { exportForAllIn = false; savePlainJsonToDownloads() }
        addOption("明文 JSON · 选择保存位置") { exportForAllIn = false; pickExportFile() }
        addOption("明文 JSON · 复制到剪贴板") { copyToClipboard(buildPlainJson()); toast("明文 JSON 已复制") }
        addOption("明文 JSON · 分享") { sharePlainJson() }
        addOption("All-in 格式 · 保存到下载目录") { exportForAllIn = true; savePlainJsonToDownloads() }
        addOption("All-in 格式 · 选择保存位置") { exportForAllIn = true; pickExportFile() }
        addOption("加密备份 · 复制剪贴板（仅本机）") { exportEncrypted() }
        rootL.addView(glassButton("取消") { dialog.dismiss() }.apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(BTN_H)).apply { topMargin = dp(12) }
        })
        val scroll = ScrollView(this).apply { addView(rootL) }
        dialog.setContentView(scroll)
        // 去掉系统窗口默认白底，避免夜间模式圆角外露出白色边框
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
    }

    /** 系统文件选择器（ACTION_CREATE_DOCUMENT）：让用户自选保存位置与文件名。 */
    private fun pickExportFile() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, exportFileName())
        }
        try { startActivityForResult(intent, REQ_EXPORT_FILE) }
        catch (e: Exception) { toast("没有可用的文件选择器") }
    }

    /** 导出文件名：按目标格式区分，避免两类文件混淆。 */
    private fun exportFileName(): String {
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault()).format(Date())
        return if (exportForAllIn) "账号管理中枢-AllIn账号-$ts.json" else "账号管理中枢-备份-$ts.json"
    }

    /** 按当前目标格式生成导出内容。 */
    private fun buildExportJson(): String = if (exportForAllIn) buildAllInJson() else buildPlainJson()

    /** 把导出的 JSON 写入用户通过系统选择器指定的 Uri。 */
    private fun writePlainJsonToUri(uri: Uri) {
        try {
            val body = buildExportJson()
            if (body.isBlank()) return
            contentResolver.openOutputStream(uri)?.use { os ->
                os.write(body.toByteArray(Charsets.UTF_8))
                os.flush()
            } ?: throw IllegalStateException("无法写入所选位置")
            AlertDialog.Builder(this)
                .setTitle("已保存")
                .setMessage(
                    "已保存到你选择的位置。\n包含 ${accounts.size} 个账号与登录凭据（accessToken / refreshToken）。\n" +
                    "凭据等同账号口令，请勿公开分享。"
                )
                .setPositiveButton("知道了", null)
                .show()
        } catch (e: Exception) {
            toast("保存失败：${e.message ?: "未知错误"}")
        }
    }

    /** 明文备份 JSON：账号元数据 + 登录凭据（token），可跨设备导入 / 供 checkinhub 自动化使用。 */
    private fun buildPlainJson(): String {
        val arr = JSONArray()
        var credCount = 0
        accounts.forEach {
            val obj = it.toJson()
            val token = store.loadToken(it.id)
            if (token != null) {
                obj.put("token", token.toJson())
                credCount++
            }
            arr.put(obj)
        }
        val root = JSONObject().apply {
            put("format", "wbhub-accounts")
            put("version", 2)
            put("exportedAt", nowLabel())
            put("credentialCount", credCount)
            put("accounts", arr)
        }
        return root.toString(2)
    }

    /**
     * All-in（xunianooo/All-in）账号导入格式：all-in-accounts v1。
     * 依据 All-in AccountTransferCodec：
     *  - format="all-in-accounts" / version=1 / providers:[{id:"workbuddy",accounts,keys}]
     *  - token 必须是字符串（嵌套对象会被判「凭据字段类型不正确」）；
     *    access/refresh 由别名规则归一，这里直接写全，避免歧义。
     *  - uid = 账号身份；type=oauth；enabled 为布尔；expiresAt 必须非负整数。
     *  - 只有拿到凭据的账号才导出（All-in 缺 token 会判「缺少访问凭据」）。
     */
    private fun buildAllInJson(): String {
        val accountsArr = JSONArray()
        var count = 0
        accounts.forEach { acc ->
            val token = store.loadToken(acc.id) ?: return@forEach
            val access = token.accessToken.trim()
            if (access.isBlank()) return@forEach
            val uid = acc.openId.ifBlank { token.openId }
            val entry = JSONObject().apply {
                put("id", acc.id)
                put("name", acc.alias.ifBlank { "WorkBuddy 账号 ${acc.id.take(8)}" })
                put("type", "oauth")
                put("token", access)
                put("access", access)
                if (token.refreshToken.isNotBlank()) put("refresh", token.refreshToken)
                if (uid.isNotBlank()) put("uid", uid)
                if (token.tokenType.isNotBlank()) put("tokenType", token.tokenType)
                if (token.expiresAt > 0) put("expiresAt", token.expiresAt)
                if (token.domain.isNotBlank()) put("domain", token.domain)
                put("enabled", true)
            }
            accountsArr.put(entry)
            count++
        }
        if (count == 0) { toast("没有可导出的登录凭据，请先添加已登录账号"); return "" }
        val provider = JSONObject().apply {
            put("id", "workbuddy")
            put("accounts", accountsArr)
            put("keys", JSONArray())
        }
        val utc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        utc.timeZone = TimeZone.getTimeZone("UTC")
        val root = JSONObject().apply {
            put("format", "all-in-accounts")
            put("version", 1)
            put("exportedAt", utc.format(Date()))
            put("notice", "包含登录凭据；仅保存到可信位置。导入不代表凭据仍有效。")
            put("providers", JSONArray().put(provider))
        }
        return root.toString(2) + "\n"
    }

    /** 按当前格式直接写入公共下载目录（API 29+ 走 MediaStore，无需存储权限）。 */
    private fun savePlainJsonToDownloads() {
        val body = buildExportJson()
        if (body.isBlank()) return
        val fileName = exportFileName()
        var savedPath: String? = null
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("系统拒绝了下载目录写入")
                contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(body.toByteArray(Charsets.UTF_8))
                    os.flush()
                } ?: throw IllegalStateException("无法打开输出流")
                savedPath = "Download/$fileName"
            } else {
                throw UnsupportedOperationException("旧系统走应用目录兜底")
            }
        } catch (e: Exception) {
            // 兜底：写应用私有外部文件目录（无需权限，但用户不可直接浏览）
            try {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: throw IllegalStateException("外部存储不可用")
                val f = java.io.File(dir, fileName)
                f.writeText(body)
                savedPath = f.absolutePath
            } catch (e2: Exception) {
                toast("保存失败：${e2.message ?: e.message ?: "未知错误"}")
                return
            }
        }
        AlertDialog.Builder(this)
            .setTitle("已保存")
            .setMessage(
                "文件已保存：$savedPath\n\n" +
                "包含 ${accounts.size} 个账号与登录凭据（含 accessToken / refreshToken）。\n" +
                "凭据等同账号口令：供 checkinhub 自动化或跨设备导入使用，请勿公开分享。"
            )
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun exportEncrypted() {
        val backup = store.exportBackup()
        if (backup.isBlank()) { toast("还没有数据"); return }
        copyToClipboard(backup)
        AlertDialog.Builder(this)
            .setTitle("备份已复制")
            .setMessage("加密备份已复制到剪贴板。请在同一台设备、同一次安装的「导入本应用备份」中粘贴恢复。\n\n注意：备份与本机密钥绑定，换机/卸载/清除应用数据后无法恢复；跨设备请用「明文 JSON」导出。")
            .setPositiveButton("知道了", null)
            .show()
    }

    /** 明文 JSON 用系统分享面板发出（微信/坚果云/文件管理器等均可另存）。 */
    private fun sharePlainJson() {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "账号管理中枢备份")
                putExtra(Intent.EXTRA_TEXT, buildPlainJson())
            }
            startActivity(Intent.createChooser(intent, "分享明文 JSON"))
        } catch (e: Exception) {
            toast("分享失败：${e.message ?: "无可用应用"}")
        }
    }

    private fun importBackup() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
        if (text.isNullOrBlank()) { toast("剪贴板没有备份"); return }
        try {
            store.importBackup(text)
            accounts = store.load()
            states.clear()
            selectedId = store.getActiveAccount()?.takeIf { id -> accounts.any { it.id == id } }
                ?: accounts.firstOrNull()?.id
            refreshAll()
            refreshStatesAsync(force = true)
            toast("导入成功，账号数 ${accounts.size}")
        } catch (e: Exception) {
            toast("备份无效或密钥不匹配")
        }
    }

    private fun showImportDialog() {
        val options = arrayOf("从剪贴板导入", "选择 JSON 文件", "手动粘贴内容")
        AlertDialog.Builder(this)
            .setTitle("导入外部账号")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val t = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        if (t.isBlank()) toast("剪贴板里没有内容") else previewImport(t, "剪贴板")
                    }
                    1 -> pickImportFile()
                    else -> showPasteDialog()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showPasteDialog() {
        val input = EditText(this).apply {
            hint = "把 all-in-accounts JSON 粘贴到这里"
            textSize = 12f; setTextColor(pal.text); setHintTextColor(pal.faint)
            gravity = Gravity.TOP or Gravity.START
            minLines = 6; maxLines = 12
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(pal.cardAlt, R_CARD)
        }
        val container = FrameLayout(this).apply {
            setPadding(dp(14), dp(6), dp(14), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("粘贴导入内容")
            .setView(container)
            .setPositiveButton("解析") { _, _ -> previewImport(input.text.toString(), "粘贴") }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pickImportFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try { startActivityForResult(intent, REQ_IMPORT_FILE) }
        catch (e: Exception) { toast("没有可用的文件选择器") }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT_FILE -> writePlainJsonToUri(uri)
            REQ_IMPORT_FILE -> {
                try {
                    val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                    if (text.isNullOrBlank()) toast("文件内容为空") else previewImport(text, "文件")
                } catch (e: Exception) {
                    toast("读取失败：${e.message ?: "无法打开文件"}")
                }
            }
        }
    }

    private fun findExisting(item: AccountImporter.Imported): AccountProfile? =
        accounts.firstOrNull { it.id == item.key }
            ?: accounts.firstOrNull { item.uid.isNotBlank() && it.openId == item.uid }

    private fun previewImport(raw: String, source: String) {
        val trimmed = raw.trim().removePrefix("\uFEFF").trim()
        // 内部明文备份：{"format":"wbhub-accounts","accounts":[…]}
        if (trimmed.startsWith("{")) {
            val root = try { JSONObject(trimmed) } catch (e: Exception) { null }
            val arr = root?.optJSONArray("accounts")
            if (root != null && arr != null && arr.length() > 0 &&
                root.optString("format", "wbhub-accounts") == "wbhub-accounts" &&
                arr.optJSONObject(0)?.has("alias") == true
            ) {
                previewInternalImport(root, source)
                return
            }
        }
        val result = try { AccountImporter.parse(raw) }
        catch (e: Exception) { toast("解析失败：${e.message}"); return }
        if (!result.ok) {
            AlertDialog.Builder(this).setTitle("无法导入")
                .setMessage(result.error.ifBlank { "没有识别到可导入的账号" })
                .setPositiveButton("知道了", null).show()
            return
        }
        val fresh = result.accounts.filter { findExisting(it) == null }
        val exist = result.accounts.size - fresh.size
        val message = buildString {
            append("来源：$source\n识别到 ${result.accounts.size} 个 workbuddy 账号\n")
            append("· 新增 ${fresh.size} 个\n")
            if (exist > 0) append("· 已存在，将更新授权 $exist 个\n")
            if (result.skippedBlank > 0) append("· 跳过 ${result.skippedBlank} 条缺令牌记录\n")
            if (result.ignoredProviders.isNotEmpty()) append("· 已忽略其它平台：${result.ignoredProviders.joinToString("、")}\n")
            append("\n")
            append(result.accounts.take(8).joinToString("\n") { item ->
                "· [${if (findExisting(item) == null) "新增" else "更新"}] ${item.displayName}  ${maskUid(item.key)}"
            })
            if (result.accounts.size > 8) append("\n…另有 ${result.accounts.size - 8} 个账号")
            append("\n\n凭据用本机密钥加密保存。导入不代表凭据仍有效，可点「刷新」验证。")
        }
        AlertDialog.Builder(this).setTitle("确认导入").setMessage(message)
            .setPositiveButton("导入 ${result.accounts.size} 个") { _, _ -> applyImport(result.accounts) }
            .setNegativeButton("取消", null).show()
    }

    /** 内部明文备份导入：按 id 合并（新增/覆盖），不含凭据。 */
    private fun previewInternalImport(root: JSONObject, source: String) {
        val arr = root.optJSONArray("accounts") ?: JSONArray()
        val incoming = mutableListOf<AccountProfile>()
        val tokens = mutableMapOf<String, TokenBundle>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val profile = AccountProfile.fromJson(obj)
            if (profile.id.isBlank() && profile.alias.isBlank()) continue
            incoming += profile
            obj.optJSONObject("token")?.let { tok ->
                try { tokens[profile.id] = TokenBundle.fromJson(tok) } catch (_: Exception) {}
            }
        }
        if (incoming.isEmpty()) {
            AlertDialog.Builder(this).setTitle("无法导入")
                .setMessage("JSON 里没有可导入的账号记录")
                .setPositiveButton("知道了", null).show()
            return
        }
        val added = incoming.count { item -> accounts.none { it.id == item.id } }
        val updated = incoming.size - added
        val message = buildString {
            append("来源：$source\n识别到 ${incoming.size} 个账号（内部备份格式）\n")
            append("· 新增 $added 个\n")
            if (updated > 0) append("· 覆盖更新 $updated 个\n")
            if (tokens.isNotEmpty()) append("· 随导入恢复登录凭据 ${tokens.size} 个\n")
            append("\n")
            append(incoming.take(8).joinToString("\n") { "· ${it.alias.ifBlank { it.id }}  ${it.platform}" })
            if (incoming.size > 8) append("\n…另有 ${incoming.size - 8} 个账号")
            if (tokens.isEmpty()) append("\n\n备份不含登录凭据，导入后请在对应账号上重新授权。")
        }
        AlertDialog.Builder(this).setTitle("确认导入").setMessage(message)
            .setPositiveButton("导入 ${incoming.size} 个") { _, _ -> applyInternalImport(incoming, tokens) }
            .setNegativeButton("取消", null).show()
    }

    private fun applyInternalImport(items: List<AccountProfile>, tokens: Map<String, TokenBundle> = emptyMap()) {
        var added = 0; var updated = 0
        items.forEach { item ->
            val i = accounts.indexOfFirst { it.id == item.id }
            if (i >= 0) { accounts[i] = item; updated++ } else { accounts.add(item); added++ }
            tokens[item.id]?.let { store.saveToken(item.id, it) }
 }
        if (selectedId == null || accounts.none { it.id == selectedId }) selectedId = accounts.firstOrNull()?.id
        persist()
        states.clear()
        refreshAll()
        addLog("导入内部备份：新增 $added，更新 $updated")
        toast("已导入：新增 $added，更新 $updated")
    }

    private fun applyImport(items: List<AccountImporter.Imported>) {
        var added = 0; var updated = 0
        items.forEach { item ->
            val token = TokenBundle(
                accessToken = item.accessToken, refreshToken = item.refreshToken,
                tokenType = item.tokenType, expiresIn = 0L, expiresAt = item.expiresAt,
                scope = "", openId = item.uid.ifBlank { item.key },
                nickname = item.displayName, avatar = "", domain = item.domain
            )
            val existing = findExisting(item)
            if (existing != null) {
                val i = accounts.indexOf(existing)
                accounts[i] = existing.copy(
                    alias = item.name.takeIf { it.isNotBlank() } ?: existing.alias,
                    platform = "WorkBuddy",
                    openId = item.uid.takeIf { it.isNotBlank() } ?: existing.openId
                )
                store.saveToken(existing.id, token); updated++
            } else {
                val id = item.key
                accounts.add(AccountProfile(
                    id = id, alias = item.displayName, platform = "WorkBuddy",
                    note = "导入", plan = "", credits = "", renewalDate = "", orderNote = "",
                    openId = item.uid.ifBlank { id }
                ))
                store.saveToken(id, token); added++
            }
        }
        if (selectedId == null || accounts.none { it.id == selectedId }) selectedId = accounts.firstOrNull()?.id
        persist()
        states.clear()
        refreshAll()
        addLog("导入账号：新增 $added，更新 $updated")
        toast("已导入：新增 $added，更新 $updated")
        refreshStatesAsync(force = true)
    }

    // ==================== 授权页登录（内置 WebView + 降级跳转） ====================

    /**
     * 内置官方授权页登录：用 requestAuthState() 取 state，WebView 顶层加载 authUrl，
     * 用户完成授权后复用 pollLogin(state) 轮询取凭据。若 WebView 加载失败或用户选择，
     * 降级为系统浏览器打开同一个 authUrl（state 相同，轮询逻辑不变）。
     */
    private fun showAuthPageDialog() {
        val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.card)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(pal.card)
        }
        bar.addView(TextView(this).apply {
            text = "授权页登录"; textSize = 16f; setTypeface(null, Typeface.BOLD); setTextColor(pal.text)
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        })
        val btnBrowser = TextView(this).apply {
            text = "在浏览器打开"; textSize = BTN_TEXT; setTextColor(pal.primary)
            setPadding(dp(8), dp(4), dp(4), dp(4))
        }
        val btnClose = TextView(this).apply {
            text = "关闭"; textSize = BTN_TEXT; setTextColor(pal.sub)
            setPadding(dp(8), dp(4), dp(4), dp(4))
        }
        bar.addView(btnBrowser)
        bar.addView(btnClose)
        root.addView(bar)

        val tvStep = TextView(this).apply {
            text = "正在获取授权页…"
            textSize = 11.5f; setTextColor(pal.sub)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setBackgroundColor(pal.cardAlt)
        }
        root.addView(tvStep, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val web = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        }
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            // 官方登录页在桌面 UA 下表现稳定
            userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            WebView.setWebContentsDebuggingEnabled(false)
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                tvStep.text = "授权页已载入：完成登录后点「我已登录」"
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                super.onReceivedError(view, request, error)
                // 只对主框架的真实加载失败提示，忽略广告/统计等子资源的错误误报
                if (request?.isForMainFrame == true && error != null) {
                    tvStep.text = "授权页载入失败，可点「在浏览器打开」降级"
                }
            }
        }
        root.addView(web)

        val btnDone = glassButton("我已登录", true) {}.apply {
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(BTN_H)).apply {
                setMargins(dp(14), dp(8), dp(14), dp(14))
            }
        }
        root.addView(btnDone)

        var authState = ""
        var authUrl = ""
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()

        btnClose.setOnClickListener { try { dialog.dismiss() } catch (_: Throwable) {} }
        btnBrowser.setOnClickListener {
            if (authUrl.isNotBlank()) {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl))) }
                catch (e: Exception) { toast("无法打开浏览器：${e.message ?: "未知错误"}") }
                btnDone.isEnabled = true
                tvStep.text = "已跳转浏览器，完成登录后点「我已登录」"
            } else {
                toast("授权页尚未就绪，请稍候")
            }
        }

        Thread {
            try {
                val challenge = OAuthClient.requestAuthState()
                authState = challenge.state
                authUrl = challenge.authUrl
                pendingState = challenge.state
                runOnUiThread {
                    web.loadUrl(authUrl)
                    btnDone.isEnabled = true
                    tvStep.text = "授权页已载入：完成登录后点「我已登录」"
                }
            } catch (e: Exception) {
                appendCrash("授权页登录-取state", e)
                runOnUiThread { tvStep.text = "获取授权页失败：${e.message ?: "未知错误"}（可改用扫码添加）" }
            }
        }.start()

        btnDone.setOnClickListener {
            btnDone.isEnabled = false
            tvStep.text = "正在获取账号…"
            val state = authState
            Thread {
                var finished = false
                var attempt = 0
                while (!finished && state.isNotBlank() && attempt < 12) {
                    attempt++
                    try {
                        val result = OAuthClient.pollLogin(state)
                        val duplicate = accounts.firstOrNull { other ->
                            other.id != result.uid &&
                                store.loadToken(other.id)?.accessToken == result.token.accessToken
                        }
                        if (duplicate != null) {
                            runOnUiThread {
                                tvStep.text = "凭据与已有账号「${duplicate.alias}」相同，请在 App 退出旧账号后重试"
                                btnDone.isEnabled = true
                            }
                            finished = true; continue
                        }
                        runOnUiThread {
                            val saved = try {
                                addLoginResult(result, "授权页登录添加"); true
                            } catch (e: Throwable) {
                                appendCrash("授权页登录-保存", e)
                                tvStep.text = "账号保存失败：${e.message}；请重试"
                                btnDone.isEnabled = true; false
                            }
                            if (saved) {
                                try { dialog.dismiss() } catch (_: Throwable) {}
                                refreshAll(); refreshStatesAsync()
                                toast("已添加：${result.nickname}")
                            }
                        }
                        finished = true
                    } catch (e: LoginPending) {
                        runOnUiThread { tvStep.text = "授权确认中（${e.code}），请稍候…" }
                        Thread.sleep(3000)
                    } catch (e: LoginFatal) {
                        runOnUiThread { tvStep.text = "授权被拒绝（${e.code}）：${e.reason}" }
                        finished = true
                    } catch (e: Exception) {
                        runOnUiThread { tvStep.text = "获取失败：${e.message ?: "未知错误"}" }
                        Thread.sleep(2000)
                    }
                }
                if (!finished) runOnUiThread {
                    tvStep.text = "仍未完成，请确认授权后重试"
                    btnDone.isEnabled = true
                }
            }.start()
        }
    }

    // ==================== 扫码登录 ====================

    private fun showScanLoginDialog() {
        val dialog = Dialog(this)
        val rootL = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            setBackgroundColor(pal.card)
            layoutParams = LinearLayout.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.92f).toInt(), WRAP_CONTENT
            )
        }
        rootL.addView(TextView(this).apply {
            text = "添加 WorkBuddy 账号"
            textSize = 17f; setTypeface(null, Typeface.BOLD); setTextColor(pal.text)
        })
        val tvStep = TextView(this).apply {
            text = "正在获取授权二维码…"
            textSize = 13f; setTextColor(pal.sub)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }
        rootL.addView(tvStep)
        val qr = ImageView(this).apply {
            visibility = View.GONE
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.WHITE)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(230), dp(230)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(9)
            }
        }
        rootL.addView(qr)
        val link = TextView(this).apply {
            visibility = View.GONE; textSize = 12f; setTextColor(pal.primary); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) }
        }
        rootL.addView(link)
        rootL.addView(TextView(this).apply {
            text = "请用 WorkBuddy App 扫码，在 App 内确认登录，再点下方按钮。"
            textSize = 12f; setTextColor(pal.sub)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        })
        val btnDone = glassButton("我已登录", true) {}.apply {
            isEnabled = false; visibility = View.GONE
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, dp(BTN_H)).apply {
                gravity = Gravity.END; topMargin = dp(9)
            }
        }
        rootL.addView(btnDone)
        dialog.setContentView(rootL)
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()

        Thread {
            try {
                val challenge = OAuthClient.requestAuthState()
                pendingState = challenge.state
                val bitmap = encodeQr(challenge.authUrl)
                runOnUiThread {
                    qr.setImageBitmap(bitmap); qr.visibility = View.VISIBLE
                    link.visibility = View.VISIBLE
                    link.text = "扫不出来？点此打开授权页 →"
                    link.setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(challenge.authUrl))) }
                    tvStep.text = "请用 WorkBuddy App 扫描二维码完成授权"
                    btnDone.visibility = View.VISIBLE; btnDone.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread { tvStep.text = "获取授权二维码失败：${e.message ?: "未知错误"}" }
            }
        }.start()

        btnDone.setOnClickListener {
            btnDone.isEnabled = false
            tvStep.text = "正在获取账号…"
            val state = pendingState
            Thread {
                var finished = false
                var attempt = 0
                while (!finished && state.isNotBlank() && attempt < 12) {
                    attempt++
                    try {
                        val result = OAuthClient.pollLogin(state)
                        val duplicate = accounts.firstOrNull { other ->
                            other.id != result.uid &&
                                store.loadToken(other.id)?.accessToken == result.token.accessToken
                        }
                        if (duplicate != null) {
                            runOnUiThread {
                                tvStep.text = "凭据与已有账号「${duplicate.alias}」相同，请在 App 退出旧账号后重试"
                                btnDone.isEnabled = true
                            }
                            finished = true; continue
                        }
                        runOnUiThread {
                            val saved = try { addLoginResult(result); true }
                            catch (e: Throwable) {
                                appendCrash("保存登录结果", e)
                                tvStep.text = "账号保存失败：${e.message}；请重新扫码"
                                btnDone.isEnabled = true; false
                            }
                            if (saved) {
                                try { dialog.dismiss() } catch (_: Throwable) {}
                                refreshAll(); refreshStatesAsync()
                                toast("已添加：${result.nickname}")
                            }
                        }
                        finished = true
                    } catch (e: LoginPending) {
                        runOnUiThread { tvStep.text = "授权确认中（${e.code}），请稍候…" }
                        Thread.sleep(3000)
                    } catch (e: LoginFatal) {
                        runOnUiThread { tvStep.text = "授权被拒绝（${e.code}）：${e.reason}" }
                        finished = true
                    } catch (e: Exception) {
                        runOnUiThread { tvStep.text = "获取失败：${e.message ?: "未知错误"}" }
                        Thread.sleep(2000)
                    }
                }
                if (!finished) runOnUiThread {
                    tvStep.text = "仍未完成，请在 App 内确认后重试"
                    btnDone.isEnabled = true
                }
            }.start()
        }
    }

    private fun addLoginResult(result: LoginResult, source: String = "扫码授权添加") {
        val existing = accounts.firstOrNull { it.id == result.uid }
        if (existing == null) {
            accounts.add(AccountProfile(
                id = result.uid, alias = result.nickname, platform = "WorkBuddy",
                note = source, plan = "", credits = "", renewalDate = "", orderNote = "",
                openId = result.uid
            ))
        } else {
            val i = accounts.indexOf(existing)
            accounts[i] = existing.copy(alias = result.nickname, platform = "WorkBuddy", openId = result.uid)
        }
        selectedId = result.uid
        store.saveToken(result.uid, result.token)
        addLog("$source：${result.nickname} (${maskUid(result.uid)})")
        persist()
    }

    // ==================== 今日获得 ====================

    private fun showEarnDialog(account: AccountProfile) {
        val token = freshToken(account.id)
        if (token == null) { toast("该账号未登录"); return }
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(6))
            addView(TextView(this@MainActivity).apply {
                text = "正在拉取「${account.alias}」的今日数据…"; textSize = 13f; setTextColor(pal.sub)
            })
        }
        AlertDialog.Builder(this).setTitle("${account.alias} · 今日获得")
            .setView(holder).setPositiveButton("关闭", null).show()
        Thread {
            val live: LiveState
            try {
                live = OAuthClient.fetchState(token)
                states[account.id] = live
            } catch (e: Exception) {
                runOnUiThread {
                    holder.removeAllViews()
                    holder.addView(TextView(this).apply {
                        text = "拉取失败：${e.message}"; textSize = 13f; setTextColor(pal.red)
                    })
                }
                return@Thread
            }
            runOnUiThread {
                holder.removeAllViews()
                holder.addView(TextView(this).apply {
                    text = "${live.todayEarned} 积分"; textSize = 32f; setTypeface(null, Typeface.BOLD)
                    setTextColor(pal.primary); gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                })
                holder.addView(TextView(this).apply {
                    text = "今日获得 · ${todayStr()}"; textSize = 12f; setTextColor(pal.sub); gravity = Gravity.CENTER
                })
                val lines = listOf(
                    "签到获得" to "${live.earnedCheckin}（${if (live.todayCheckedIn) "今日已签" else "今日未签"}）",
                    "旅行奖励" to "${live.earnedTravel} 积分（${live.travelRecordsToday} 次出行）",
                    "积分余额" to (if (live.validCredits >= 0.0) fmtNum(live.validCredits) else "—"),
                    "连续签到" to "${live.streakDays} 天"
                )
                lines.forEach { (k, v) ->
                    val r = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
                    }
                    r.addView(TextView(this).apply { text = k; textSize = 12.5f; setTextColor(pal.sub); layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f) })
                    r.addView(TextView(this).apply { text = v; textSize = 12.5f; setTextColor(pal.text) })
                    holder.addView(r)
                }
                refreshAll()
            }
        }.start()
    }

    // ==================== 对话框与工具 ====================

    private fun showTextDialog(title: String, content: String) {
        val scroll = ScrollView(this).apply {
            setPadding(dp(18), dp(8), dp(18), dp(8))
            addView(TextView(this@MainActivity).apply { text = content; textSize = 11f; setTextColor(pal.text) })
        }
        AlertDialog.Builder(this).setTitle(title).setView(scroll)
            .setPositiveButton("复制") { _, _ -> copyToClipboard(content) }
            .setNegativeButton("关闭", null).show()
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("wbhub", text))
    }

    private fun encodeQr(content: String): Bitmap {
        val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 1)
        val bits = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, 420, 420, hints)
        val w = bits.width; val h = bits.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            pixels[y * w + x] = if (bits[x, y]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun maskUid(u: String): String = when {
        u.length <= 8 -> u
        else -> "${u.take(4)}…${u.takeLast(4)}"
    }

    private fun dateFormat(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    private fun todayStr(): String = dateFormat().format(Date())

    /** 总览标题旁的「M月d日 HH:mm」实时标签。 */
    private fun nowLabel(): String =
        SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date())

    /** 时间戳 → 「M月d日 HH:mm」。 */
    private fun timeLabel(ts: Long): String =
        SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(ts))

    /** 从已安装包读取版本，避免硬编码漏更新。 */
    private fun appVersionLabel(): String = try {
        val info = packageManager.getPackageInfo(packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION") info.versionCode.toLong()
        }
        "v${info.versionName ?: "?"}（versionCode $code）"
    } catch (e: Throwable) {
        "版本信息不可用"
    }

    private fun fmtDate(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(ms))

    private fun daysLeft(ms: Long): Long {
        if (ms <= 0L) return -1L
        val diff = ms - System.currentTimeMillis()
        if (diff <= 0L) return 0L
        return Math.floor(diff / 86400000.0).toLong()
    }

    private fun leftText(ms: Long): String {
        if (ms <= 0L) return "—"
        val diff = ms - System.currentTimeMillis()
        if (diff <= 0L) return "已到期"
        if (diff < 86400000L) return "今天到期"
        return "${daysLeft(ms)} 天"
    }

    private fun fmtNum(value: Double): String {
        if (value <= 0.0 && value != 0.0) return "—"
        val rounded = Math.round(value * 100.0) / 100.0
        return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(Locale.getDefault(), "%.2f", rounded)
    }

    // ==================== 日志与崩溃 ====================

    private fun addLog(message: String) {
        synchronized(logLock) {
            val ts = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            logs.add("[$ts] $message")
            if (logs.size > 300) logs.removeAt(0)
        }
    }

    private fun toast(message: String) {
        runOnUiThread { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
    }

    private fun installCrashHandler() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { appendCrash("未捕获-${t.name}", e) } catch (_: Throwable) {}
            prev?.uncaughtException(t, e)
        }
    }

    private fun appendCrash(tag: String, e: Throwable) {
        try {
            val sw = java.io.StringWriter()
            e.printStackTrace(java.io.PrintWriter(sw))
            addLog("异常[$tag]：${sw.toString().take(600)}")
        } catch (_: Throwable) {}
    }

    private fun clearCrashLog() {
        synchronized(logLock) { logs.clear() }
        toast("日志已清空")
    }

    // ==================== 双平台：WB / 淘宝闪购幸运星 ====================
    private fun actionButton(label: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        glassButton(label, primary, onClick)

    private fun buttonRow(vararg buttons: TextView): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        buttons.forEachIndexed { i, b ->
            if (i > 0) addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
            b.layoutParams = LinearLayout.LayoutParams(0, dp(BTN_H), 1f)
            addView(b)
        }
    }

    private fun statRow(l1: String, v1: String, l2: String, v2: String, color2: Int = pal.text): LinearLayout {
        fun cell(label: String, value: String, color: Int): LinearLayout = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(pal.card, R_CARD, 1, tint(pal.text, if (pal.night) 28 else 26))
            setPadding(dp(10), dp(9), dp(10), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            addView(TextView(this@MainActivity).apply { text = label; textSize = 11f; setTextColor(pal.sub) })
            addView(TextView(this@MainActivity).apply {
                text = value; textSize = 18f; setTypeface(null, Typeface.BOLD); setTextColor(color)
            })
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(6) }
            addView(cell(l1, v1, pal.text))
            addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
            addView(cell(l2, v2, color2))
        }
    }

}
