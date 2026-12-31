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
import android.graphics.Rect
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
import android.content.res.Configuration
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.TouchDelegate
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
import android.widget.HorizontalScrollView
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
    // ===== 尺寸令牌：Inkline 2.2（圆角阶梯 xs6 / sm10 / md14 / lg20 / xl24 / 2xl28 / full999）=====
    // 按键：中按钮高 44dp、圆角 14dp、13sp/500；小按钮圆角 10dp、12sp/500；文字溢出自动降字号（下限 8sp）
    private val BTN_H = 44
    private val BTN_TEXT = 13f
    private val BTN_R = 14
    // 统一圆角：弹层 24（xl）/ 大卡片 20（lg）/ 小件 10（sm）/ 按键与输入 14（md）
    private val R_PANEL = 24
    private val R_CARD = 20
    private val R_SMALL = 10
    // 统一间距：inkline gutter 16 / 卡片间距 12 / 卡片内距 16
    private val GAP_SCREEN = 16
    private val GAP_CARD = 12
    // 平板形态（v1.4.1）：≥600dp 平板左侧侧边导航栏（inkline Rail），≥840dp 内容两列并列；<600dp 手机底部实体导航栏
    private val RAIL_BREAKPOINT = 600
    private val TWO_PANE_BREAKPOINT = 840
    private val TAB_GAP = 12
    private val TAB_PAD_H = 16
    private val TAB_PAD_TOP = 8
    private val TAB_PAD_BOTTOM = 30
    // 平板账号页紧凑规格 / 平板统一按键规格（v1.2.6）：所有矩形操作键高 38dp / 圆角 10dp / 字号 13sp
    private val BTN_H_COMPACT = 38
    private val BTN_R_COMPACT = 10
    private val BTN_TEXT_COMPACT = 13f
    // 实体导航栏（inkline solid）：外高 65dp / 槽最小高 54dp / 图标 22dp / 18×3dp 单下划线滑块
    private val NAV_H = 65
    private val NAV_ICON = 22
    private val NAV_PILL_W = 18
    private val NAV_PILL_H = 3
    private val NAV_LABEL = 11f
    // 侧边导航栏（inkline 2.2 Rail，几何提取自 LedgerSideNav）：栏宽 84dp（左右 8dp 内衬 + 68dp 槽）/ 槽最小高 64dp /
    // 项距 6dp / 圆角 16dp / 图标 24dp / 图标-标签间距 4dp / 标签 11sp 行高 1.2 / 顶内衬 12dp（随后实测对齐标题顶）/ 底内衬 16dp
    private val RAIL_W = 84
    private val RAIL_ITEM_W = 68
    private val RAIL_ITEM_H = 64
    private val RAIL_GAP = 6
    private val RAIL_ICON = 24
    private val RAIL_ICON_GAP = 4
    private val RAIL_RADIUS = 16
    private val RAIL_PAD_H = 8
    private val RAIL_PAD_TOP = 12
    private val RAIL_PAD_BOTTOM = 16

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
    private class DockItem(val root: LinearLayout, val icon: ImageView, val label: TextView)
    private val dockItems = mutableListOf<DockItem>()
    private var dockView: LinearLayout? = null
    /** 实体导航栏单下划线滑块（18×3dp）与其所在的导航行容器。 */
    private var dockPill: View? = null
    private var dockRow: LinearLayout? = null
    /** 侧边导航栏（平板 Rail）：整栏容器 / 项列 / 选中淡底滑块（68×64dp · r16）。 */
    private var railFrame: FrameLayout? = null
    private var railColumn: LinearLayout? = null
    private var railPill: View? = null
    /** 顶栏页面标题（Rail 首键顶部对齐基准）。 */
    private var headerTitle: TextView? = null
    // 平板形态标志（buildUi 按当前窗口宽度判定：≥600dp 左侧侧边导航栏；≥840dp 内容两列）
    private var twoPane = false
    private var railMode = false
    // 账号切换横向滚动容器：SwipeContainer 滑到该区域时不切页（交给它横向滚动 / 点击）
    private var accountSwitchScroll: HorizontalScrollView? = null
    private lateinit var overviewContainer: LinearLayout
    private lateinit var accountContainer: LinearLayout
    private lateinit var settingsContainer: LinearLayout
    // 一键面板在总览与设置页各存在一份：两个页面各持一张登记表，重建时只清自己的，
    // 进度更新时合并广播 —— 避免单页重绘把另一页的引用冲掉（旧实现的真实缺陷）。
    private class BatchViews(val dot: View, val status: TextView, val bar: ProgressBar)
    private val overviewBatch = mutableListOf<BatchViews>()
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
        // 仅支持系统字体（inkline 系统字体栈）：不再读取字体偏好，不打包字体文件
        setTheme(R.style.AppTheme)
        installCrashHandler()
        // 应用屏幕方向偏好（跟随系统 / 竖屏 / 横屏），重建后自动恢复
        ScreenOrientation.apply(this)
        pal = Theme.palette(this)
        lastNight = pal.night
        currentPage = savedInstanceState?.getInt("page", 0) ?: 0
        // 桌面小组件点击：整块打开 App 并定位「总览」页
        if (savedInstanceState == null && intent?.getBooleanExtra(EXTRA_OPEN_OVERVIEW, false) == true) currentPage = 0
        store = SecureStore(this)
        accounts = store.load()
        val active = store.getActiveAccount()
        selectedId = active?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.firstOrNull()?.id
        setContentView(buildUi())
        applyEdgeToEdge()
        addLog("账号管理启动，账号数 ${accounts.size}")
        refreshAll()
        refreshStatesAsync()
        startThemeTick()
    }

    override fun onResume() {
        super.onResume()
        syncAutoTheme()
    }

    /** 桌面小组件点击（Activity 已在栈中时走这里）：切回「总览」页。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_OVERVIEW, false) && ::pages.isInitialized) {
            if (currentPage != 0) showPage(0) else refreshAll()
        }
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
        // 形态判定：≥600dp 平板左侧侧边导航栏（inkline Rail），≥840dp 内容两列并列；<600dp 手机底部实体导航栏
        val wdp = resources.configuration.screenWidthDp
        railMode = wdp >= RAIL_BREAKPOINT
        twoPane = wdp >= TWO_PANE_BREAKPOINT

        root = LinearLayout(this).apply {
            orientation = if (railMode) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(pal.bg)
            layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        val host: LinearLayout
        if (railMode) {
            val rail = railBar()
            railFrame = rail
            root.addView(rail)
            host = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)
            }
            root.addView(host)
        } else {
            railFrame = null
            host = root
        }
        headerBar = headerView(GAP_SCREEN)
        host.addView(headerBar)

        pages = SwipeContainer(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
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
        host.addView(pages)

        // 手机：底部实体导航栏（贴底通栏）；平板：导航在左侧 Rail，不再有底部导航栏
        if (railMode) {
            dockView = null
        } else {
            dockView = dockBar()
            root.addView(dockView)
        }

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
            if (railMode) {
                // 状态栏由顶栏与侧栏底色分别承接；底部手势条由侧栏底色承接、内容区让位
                headerBar?.setPadding(0, top, 0, 0)
                railFrame?.setPadding(0, top, 0, bottom)
                pages.setPadding(0, 0, 0, bottom)
            } else {
                // 状态栏区域由顶栏底色填充；导航条区域由实体导航栏底色填充
                headerBar?.setPadding(0, top, 0, 0)
                dockView?.setPadding(0, 0, 0, bottom)
            }
            insets
        }
        showPage(currentPage)
        return root
    }

    /** 系统配置变化（清单声明 configChanges 旋转不自动重建）：按新宽度重判平板断点并重建页面。 */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        recreate()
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
        private var blockedBySwitch = false

        /** 手势起点是否落在账号切换横向滚动条内（含按钮与空白），是则本次手势不做切页。 */
        private fun inSwitchBar(rawX: Float, rawY: Float): Boolean {
            val v = accountSwitchScroll ?: return false
            if (!v.isShown) return false
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            return rawX >= loc[0] && rawX <= loc[0] + v.width &&
                rawY >= loc[1] && rawY <= loc[1] + v.height
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    tracking = false
                    blockedBySwitch = inSwitchBar(ev.rawX, ev.rawY)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (blockedBySwitch) return false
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
                    blockedBySwitch = false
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
        // 状态栏与导航条全透明，内容延伸到系统栏后方；
        // 顶部由顶栏 padding 避让，底部由 Dock padding 避让（不再用悬浮小灰条）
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

    /** 顶栏：Inkline 一级页头标题（23sp / 600 / 1.3），左右 gutter 16dp。 */
    private fun headerView(padH: Int = GAP_SCREEN): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bg)
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(if (twoPane) 56 else 52))
            setPadding(dp(padH), 0, dp(padH), 0)
        }
        row.addView(TextView(this).apply {
            text = "账号管理"
            textSize = 23f
            useFont(true)
            setTextColor(pal.text)
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        }.also { headerTitle = it })
        header.addView(row)
        return header
    }

    /**
     * 手机底部实体导航栏（inkline solid）：
     * 贴底通栏、顶边 1px 分隔线、无圆角无阴影；图标 22dp 在上、标签 11sp 在下（未选 500 / 选中 600）；
     * 选中项取 accent-text 色，并以 18×3dp 单下划线滑块（r2）横向平滑位移标示当前页。
     */
    private fun dockBar(): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.dockBg)
        }
        // 顶边 1px 分隔线
        wrap.addView(View(this).apply {
            setBackgroundColor(pal.dockLine)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1)
        })
        val rowWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            setPadding(dp(8), dp(6), dp(8), dp(4))
            minimumHeight = dp(NAV_H)
        }
        dockItems.clear()
        val entries = listOf(
            Triple("总览", R.drawable.ic_dock_overview, 0),
            Triple("账号", R.drawable.ic_dock_accounts, 1),
            Triple("设置", R.drawable.ic_dock_settings, 2)
        )
        entries.forEach { (label, iconRes, index) ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(2), dp(4), dp(8))
                minimumHeight = dp(54)
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
                isClickable = true
                setOnClickListener { showPage(index) }
            }
            val icon = ImageView(this).apply {
                setImageResource(iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(NAV_ICON), dp(NAV_ICON))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val text = TextView(this).apply {
                text = label
                textSize = NAV_LABEL
                includeFontPadding = false
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) }
            }
            item.addView(icon)
            item.addView(text)
            row.addView(item)
            dockItems.add(DockItem(item, icon, text))
        }
        rowWrap.addView(row)
        val pill = View(this).apply {
            background = rounded(pal.dockActive, 2)
            visibility = View.INVISIBLE
        }
        rowWrap.addView(pill, FrameLayout.LayoutParams(dp(NAV_PILL_W), dp(NAV_PILL_H)))
        dockRow = row
        dockPill = pill
        // 布局完成后把滑块放到当前页槽位正下方（不播动画）
        row.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionDockPill(animate = false) }
        rowWrap.post { positionDockPill(animate = false) }
        wrap.addView(rowWrap)
        return wrap
    }

    /**
     * 平板左侧侧边导航栏（inkline 2.2 Rail，几何提取自 LedgerSideNav）：
     * 栏宽 84dp（左右 8dp 内衬 + 68dp 槽）、底色同页面画布、无分隔线；槽最小高 64dp、圆角 16dp、项距 6dp；
     * 图标 24dp 在上 + 标签 11sp / 行高 1.2 在下（未选 500 / 选中 600）；选中项由 68×64dp 淡底滑块（r16 · accent-soft）标示，
     * 切页 220ms 纵向平滑位移；第一个槽位顶部与页面标题顶部精确对齐（inkline 2.2 首键对齐契约）。
     */
    private fun railBar(): FrameLayout {
        val frame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(RAIL_W), MATCH_PARENT)
            setBackgroundColor(pal.bg)
        }
        // 滑块先入容器（位于项列之下），选中项自身背景保持透明、不叠双底
        val pill = View(this).apply {
            background = rounded(pal.primarySoft, RAIL_RADIUS)
            visibility = View.INVISIBLE
        }
        frame.addView(pill, FrameLayout.LayoutParams(dp(RAIL_ITEM_W), dp(RAIL_ITEM_H)))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            setPadding(dp(RAIL_PAD_H), dp(RAIL_PAD_TOP), dp(RAIL_PAD_H), dp(RAIL_PAD_BOTTOM))
        }
        dockItems.clear()
        val entries = listOf(
            Triple("总览", R.drawable.ic_dock_overview, 0),
            Triple("账号", R.drawable.ic_dock_accounts, 1),
            Triple("设置", R.drawable.ic_dock_settings, 2)
        )
        entries.forEachIndexed { i, (label, iconRes, index) ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = dp(RAIL_ITEM_H)
                setPadding(dp(4), dp(8), dp(4), dp(8))
                layoutParams = LinearLayout.LayoutParams(dp(RAIL_ITEM_W), WRAP_CONTENT).apply {
                    if (i > 0) topMargin = dp(RAIL_GAP)
                }
                isClickable = true
                setOnClickListener { showPage(index) }
            }
            val icon = ImageView(this).apply {
                setImageResource(iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(RAIL_ICON), dp(RAIL_ICON))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val text = TextView(this).apply {
                text = label
                textSize = NAV_LABEL
                includeFontPadding = false
                gravity = Gravity.CENTER
                setLineSpacing(0f, 1.2f)
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(RAIL_ICON_GAP) }
            }
            item.addView(icon)
            item.addView(text)
            col.addView(item)
            dockItems.add(DockItem(item, icon, text))
        }
        frame.addView(col)
        railColumn = col
        railPill = pill
        col.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionRailPill(animate = false) }
        col.post { positionRailPill(animate = false) }
        frame.post { alignRailToTitle() }
        return frame
    }

    /**
     * Rail 滑块定位：x/y = 当前槽位在项列内的位置 + 项列相对栏外框的偏移（col.left / col.top）。
     * 栏外框承载状态栏 / 手势条内衬，项列整体被内衬推开，若只用 item.left/top 会让滑块上移一个
     * 状态栏高度、错落到上一项上；滑块与项列同为外框子视图，必须换算到外框坐标。
     * 槽实测宽高（基准 68×64dp · r16）；切页 220ms 纵向平滑位移。
     */
    private fun positionRailPill(animate: Boolean) {
        val col = railColumn ?: return
        val pill = railPill ?: return
        val item = dockItems.getOrNull(currentPage)?.root ?: return
        if (col.width == 0 || item.width == 0) return
        if (item.width != pill.width || item.height != pill.height) {
            pill.layoutParams = FrameLayout.LayoutParams(item.width, item.height)
        }
        val targetX = col.left + item.left.toFloat()
        val targetY = col.top + item.top.toFloat()
        if (!animate || pill.visibility != View.VISIBLE) {
            pill.animate().cancel()
            pill.x = targetX
            pill.y = targetY
            pill.visibility = View.VISIBLE
            return
        }
        pill.animate().x(targetX).y(targetY).setDuration(220L)
            .setInterpolator(android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)).start()
    }

    /**
     * inkline 2.2 对齐契约：首个槽位顶部 === 页面标题顶部（误差 < 0.5dp）。
     * 原生布局无法用 CSS 常量表达，这里实测标题与首槽的窗口坐标差，把差值回写到项列顶部内衬；
     * 调整后差值归零，重复调用幂等。
     */
    private fun alignRailToTitle() {
        val col = railColumn ?: return
        val title = headerTitle ?: return
        val first = dockItems.firstOrNull()?.root ?: return
        if (col.width == 0 || first.height == 0 || title.height == 0) return
        val titleLoc = IntArray(2)
        val itemLoc = IntArray(2)
        title.getLocationInWindow(titleLoc)
        first.getLocationInWindow(itemLoc)
        val delta = titleLoc[1] - itemLoc[1]
        if (delta == 0) return
        val newTop = col.paddingTop + delta
        if (newTop < 0) return
        col.setPadding(col.paddingLeft, newTop, col.paddingRight, col.paddingBottom)
    }

    /** 单下划线滑块定位：x = 槽位水平中心 − 9dp，y = 槽位底边 − 5dp；切页时 220ms 横向平滑位移。 */
    private fun positionDockPill(animate: Boolean) {
        val row = dockRow ?: return
        val pill = dockPill ?: return
        val item = dockItems.getOrNull(currentPage)?.root ?: return
        if (row.width == 0 || item.width == 0) return
        val targetX = item.left + (item.width - dp(NAV_PILL_W)) / 2f
        val targetY = (item.top + item.height - dp(5)).toFloat()
        if (!animate || pill.visibility != View.VISIBLE) {
            pill.animate().cancel()
            pill.x = targetX
            pill.y = targetY
            pill.visibility = View.VISIBLE
            return
        }
        pill.animate().x(targetX).y(targetY).setDuration(220L)
            .setInterpolator(android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)).start()
    }

    private fun applyDockItem(item: DockItem, active: Boolean) {
        val color = if (active) pal.dockActive else pal.dockInactive
        item.icon.setColorFilter(color)
        item.label.setTextColor(color)
        // 未选 500 / 选中 600（inkline 导航标签字重分工）
        item.label.typeface = Fonts.typeface(this, if (active) Fonts.WEIGHT_SEMIBOLD else Fonts.WEIGHT_MEDIUM)
        item.root.isSelected = active
    }

    private fun showPage(index: Int) {
        currentPage = index
        overviewPage.visibility = if (index == 0) View.VISIBLE else View.GONE
        accountPage.visibility = if (index == 1) View.VISIBLE else View.GONE
        settingsPage.visibility = if (index == 2) View.VISIBLE else View.GONE
        dockItems.forEachIndexed { i, item -> applyDockItem(item, i == index) }
        if (railMode) positionRailPill(true) else positionDockPill(true)
        when (index) {
            0 -> refreshOverview()
            1 -> refreshAccounts()
            2 -> refreshSettings()
        }
    }

    // ==================== UI 小工具 ====================

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** 平板双列字号（v1.2.6）：twoPane 时用放大后的平板值，手机 / 平板窄幅单列保持原值。 */
    private fun fsz(phone: Float, tablet: Float): Float = if (twoPane) tablet else phone

    /**
     * 全站文字按键统一构造器（TextView 自绘，不用 Button）。
     * 不用 android.widget.Button：它默认带 48dp minHeight、64dp minWidth、内边距与 allCaps，
     * 真机上文字易被裁切；文字溢出时自动降字号（下限 8sp）。
     */
    private fun buttonView(baseText: Float = BTN_TEXT): TextView = TextView(this).apply {
        gravity = Gravity.CENTER
        minHeight = 0
        minimumHeight = 0
        minimumWidth = 0
        includeFontPadding = false
        setPadding(0, 0, 0, 0)
        textSize = baseText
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
            } else if (cur < baseText) {
                var f = baseText
                while (f > 8f && tv.paint.measureText(s) > avail) f -= 0.5f
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, f)
            }
        }
    }

    /** 给实色加透明度：半透明色块在卡片上不闷。 */
    private fun tint(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun rounded(color: Int, radius: Int, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke > 0) setStroke(stroke, strokeColor)
        }

    /** 圆形圆点（状态行 / 到期提示）：6dp / 5dp。 */
    private fun dotView(sizeDp: Int, color: Int): View = View(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    /** 卡片外壳（inkline .ink-card）：surface 卡 + 1dp 描边 + 16dp 内距，卡片间距 12dp。 */
    private fun styleCard(card: LinearLayout): LinearLayout = card.apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = glassSurface(R_CARD)
        elevation = 0f
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(GAP_CARD) }
    }

    private fun cardView(): LinearLayout = styleCard(LinearLayout(this))

    /** 设置页平板卡片：高度被两列拉高时，子项之间均分剩余高度（等效纵向 space-between）。 */
    private fun spaceCard(): LinearLayout = styleCard(SpaceCard(this).apply { spaceOut = true })

    /**
     * 卡片内容纵向 space-between：布局阶段把「内容自然高之外」的多余高度均分到各子项之间。
     * 仅平板设置页卡片启用；内容与手机端一致，不改变自然高度。
     */
    private inner class SpaceCard(context: Context) : LinearLayout(context) {
        var spaceOut = false

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            if (!spaceOut || childCount < 2) {
                super.onLayout(changed, l, t, r, b)
                return
            }
            val innerH = height - paddingTop - paddingBottom
            var visible = 0
            var content = 0
            for (i in 0 until childCount) {
                val c = getChildAt(i)
                if (c.visibility == View.GONE) continue
                visible++
                val lp = c.layoutParams as? MarginLayoutParams
                content += c.measuredHeight + (lp?.topMargin ?: 0) + (lp?.bottomMargin ?: 0)
            }
            val extra = (innerH - content).coerceAtLeast(0)
            val gap = if (visible > 1) extra / (visible - 1) else 0
            var y = paddingTop
            var placed = 0
            for (i in 0 until childCount) {
                val c = getChildAt(i)
                if (c.visibility == View.GONE) continue
                val lp = c.layoutParams as? MarginLayoutParams
                val mt = lp?.topMargin ?: 0
                val mb = lp?.bottomMargin ?: 0
                val ml = lp?.leftMargin ?: 0
                y += mt
                val x = paddingLeft + ml
                c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
                y += c.measuredHeight + mb
                placed++
                if (placed < visible) y += gap
            }
        }
    }

    /**
     * 平板两列等高布局：左右等宽（列间距 gap）；行高取两列自然高的较大值，
     * 两列再按该高度二次测量，列内带 weight 的卡片自动吸收剩余高度，底边严格平行。
     */
    private inner class PaneGrid(context: Context, private val gapPx: Int) : ViewGroup(context) {
        val leftColumn: LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val rightColumn: LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        init {
            addView(leftColumn)
            addView(rightColumn)
        }

        override fun generateDefaultLayoutParams(): ViewGroup.LayoutParams =
            ViewGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val colW = ((w - paddingLeft - paddingRight - gapPx) / 2).coerceAtLeast(0)
            val colWSpec = MeasureSpec.makeMeasureSpec(colW, MeasureSpec.EXACTLY)
            val looseH = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            leftColumn.measure(colWSpec, looseH)
            rightColumn.measure(colWSpec, looseH)
            val rowH = maxOf(leftColumn.measuredHeight, rightColumn.measuredHeight)
            val exactH = MeasureSpec.makeMeasureSpec(rowH, MeasureSpec.EXACTLY)
            leftColumn.measure(colWSpec, exactH)
            rightColumn.measure(colWSpec, exactH)
            setMeasuredDimension(w, rowH)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = r - l
            val h = b - t
            val colW = ((w - paddingLeft - paddingRight - gapPx) / 2).coerceAtLeast(0)
            val x0 = paddingLeft
            leftColumn.layout(x0, paddingTop, x0 + colW, paddingTop + h)
            val x1 = x0 + colW + gapPx
            rightColumn.layout(x1, paddingTop, x1 + colW, paddingTop + h)
        }
    }

    /** 两列内卡片的布局参数：stretch=true 时按权重吸收列剩余高度；bottomMargin 控制列内卡片间距。 */
    private fun cardColParams(stretch: Boolean, bottomMarginPx: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            if (stretch) weight = 1f
            bottomMargin = bottomMarginPx
        }

    /** 页面内容区边距（inkline gutter 16）：手机 16 四周（底 16）；平板（侧边栏形态）左右 16 / 上 8 / 下 30。 */
    private fun setContentPadding(c: LinearLayout) {
        if (railMode) c.setPadding(dp(TAB_PAD_H), dp(TAB_PAD_TOP), dp(TAB_PAD_H), dp(TAB_PAD_BOTTOM))
        else c.setPadding(dp(GAP_SCREEN), dp(GAP_SCREEN), dp(GAP_SCREEN), dp(16))
    }

    /** 卡片面（inkline 灰底白卡 / 夜间正向提亮）：卡片底色 + 1dp 发丝描边，扁平无投影。 */
    private fun glassSurface(radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(pal.card)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1).coerceAtLeast(1), if (pal.night) pal.hair else pal.line)
    }

    /** 卡片头：区块标题 16sp/600（inkline title-card）左，元信息 11/12sp 三级文字右，同一行。 */
    private fun sectionTitle(text: String, meta: String = ""): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(10) }
        }
        row.addView(TextView(this).apply {
            this.text = text
            textSize = 16f
            useFont(true)
            setTextColor(pal.text)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        })
        if (meta.isNotBlank()) row.addView(TextView(this).apply {
            this.text = meta
            textSize = fsz(11f, 12f)
            useFont(false)
            setTextColor(pal.faint)
            includeFontPadding = false
            gravity = Gravity.END
        })
        return row
    }

    /** 仅支持系统字体：按 inkline 字重分工取系统 sans-serif（true = 600 强调，false = 400 正文）。 */
    private fun TextView.useFont(bold: Boolean) {
        setTypeface(Fonts.typeface(this@MainActivity, bold))
    }

    /** 指定字重（400 / 500 / 600）：用于按钮 500、导航未选 500 等中间字重。 */
    private fun TextView.useFontWeight(weight: Int) {
        setTypeface(Fonts.typeface(this@MainActivity, weight))
    }

    private fun bodyText(text: String, size: Float = 12.5f, color: Int = pal.sub): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        useFont(false)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    /** 旧式弹层按键底：白底（深色 7% 白）+ 细描边；仅导出/授权/扫码等弹层沿用。 */
    private fun glassChip(radius: Int): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(pal.btnBg)
        setStroke(dp(1).coerceAtLeast(1), pal.btnLine)
    }

    /** 弹层按键：主操作 = inkline 实色主按钮（主题色底 + 白字），次操作 = 白底细描边。 */
    private fun glassButton(label: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        buttonView().apply {
            text = label
            useFont(primary)
            if (primary) {
                setTextColor(pal.onPrimary)
                background = rounded(pal.primary, BTN_R)
            } else {
                setTextColor(pal.text)
                background = glassChip(BTN_R)
            }
            setOnClickListener { onClick() }
        }

    /** 墨账 v1 按键分级：主操作 / 次操作 / 禁用，主色实心块全部退场。 */
    private enum class BtnStyle { PRIMARY, SECONDARY, DISABLED }

    private fun keyButton(label: String, style: BtnStyle = BtnStyle.SECONDARY, small: Boolean = false, onClick: (() -> Unit)? = null): TextView {
        // 平板双列下所有操作键统一为紧凑统一规格（38dp / 10dp / 13.5sp）；手机保持 44dp / 12dp / 13sp
        val compactKey = small || twoPane
        return buttonView(if (compactKey) BTN_TEXT_COMPACT else BTN_TEXT).apply {
            text = label
            textSize = if (compactKey) BTN_TEXT_COMPACT else BTN_TEXT
            isSingleLine = true
            val radius = if (compactKey) BTN_R_COMPACT else BTN_R
            when (style) {
                BtnStyle.PRIMARY -> {
                    setTextColor(pal.btnSoftInk)
                    useFont(true)
                    background = rounded(pal.btnSoft, radius, dp(1).coerceAtLeast(1), pal.btnSoftLine)
                    isEnabled = true
                }
                BtnStyle.SECONDARY -> {
                    setTextColor(pal.text)
                    useFontWeight(Fonts.WEIGHT_MEDIUM)
                    background = rounded(pal.btnBg, radius, dp(1).coerceAtLeast(1), pal.btnLine)
                    isEnabled = true
                }
                BtnStyle.DISABLED -> {
                    setTextColor(pal.btnOffInk)
                    useFontWeight(Fonts.WEIGHT_MEDIUM)
                    background = rounded(pal.btnOffBg, radius)
                    isEnabled = false
                }
            }
            if (onClick != null) setOnClickListener { onClick() }
        }
    }

    /** 账号切换键：圆角矩形（12dp），手机高 36dp / 平板高 38dp；字号 12.5 / 13.5sp；选中=主色淡底+粗字+前置圆点。 */
    private fun chipButton(label: String, selected: Boolean, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = fsz(12.5f, 13.5f)
            gravity = Gravity.CENTER
            includeFontPadding = false
            isSingleLine = true
            minHeight = 0
            minimumHeight = 0
            minimumWidth = 0
            val padH = if (twoPane) 14 else 13
            setPadding(dp(padH), 0, dp(padH), 0)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, dp(if (twoPane) 38 else 36)).apply { rightMargin = dp(6) }
            if (selected) {
                setTextColor(pal.btnSoftInk)
                useFont(true)
                background = rounded(pal.btnSoft, BTN_R, dp(1).coerceAtLeast(1), pal.btnSoftLine)
                val dot = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(pal.btnSoftInk)
                }
                dot.setBounds(0, 0, dp(5), dp(5))
                setCompoundDrawables(dot, null, null, null)
                compoundDrawablePadding = dp(6)
            } else {
                setTextColor(pal.text)
                background = rounded(pal.btnBg, BTN_R, dp(1).coerceAtLeast(1), pal.btnLine)
            }
            setOnClickListener { onClick() }
        }

    // ==================== 总览页 ====================

    private fun refreshOverview() {
        overviewContainer.removeAllViews()
        setContentPadding(overviewContainer)
        if (twoPane) {
            // 平板双列：左「账号总览 + 快捷操作」｜右「积分到期提醒」，两列等高、底边平行
            val grid = PaneGrid(this, dp(TAB_GAP)).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
            grid.leftColumn.addView(overviewStats(), cardColParams(stretch = false, bottomMarginPx = dp(TAB_GAP)))
            grid.leftColumn.addView(batchCard(stretch = true), cardColParams(stretch = true, bottomMarginPx = 0))
            grid.rightColumn.addView(expiryRiskPanel(stretch = true), cardColParams(stretch = true, bottomMarginPx = 0))
            overviewContainer.addView(grid)
            return
        }
        overviewContainer.addView(overviewStats())
        overviewContainer.addView(batchCard())
        overviewContainer.addView(expiryRiskPanel())
    }

    /** 总览页快捷操作卡片：四键批量操作 + 一键启动 + 运行中进度（结果见日志）；平板双列时拉高、整组在剩余空间垂直居中。 */
    private fun batchCard(stretch: Boolean = false): View {
        val card = cardView()
        card.addView(sectionTitle("快捷操作", "结果见日志"))
        card.addView(batchPanel(stretch))
        return card
    }

    private fun overviewStats(): View {
        val card = cardView()

        // 状态口径：停用 = 账号手动停用；异常 = 风控 / 有效性检测判定异常；其余为可用
        val disabledCount = accounts.count { it.disabled }
        val abnormalCount = accounts.count { !it.disabled && states[it.id]?.abnormal == true }
        val usableCount = accounts.size - disabledCount - abnormalCount

        // 总积分 = 所有账号积分合计（含已用 / 过期 / 未用）；有效积分 = 还可使用的积分合计
        val totalAll = accounts.sumOf { states[it.id]?.totalAllCredits?.takeIf { v -> v >= 0.0 } ?: 0.0 }
        val validSum = accounts.sumOf { states[it.id]?.validCredits?.takeIf { v -> v >= 0.0 } ?: 0.0 }
        val ratio = if (totalAll > 0.0) (validSum / totalAll * 100.0).coerceIn(0.0, 100.0) else 0.0

        card.addView(sectionTitle("账号总览", "更新于 ${nowLabel()}"))

        // 状态行：圆点承载语义色（可用 / 异常 / 停用），文字保持高对比
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val stItems = listOf(
            statusItem("可用", usableCount, pal.green),
            statusItem("异常", abnormalCount, pal.amber),
            statusItem("停用", disabledCount, pal.red)
        )
        stItems.forEachIndexed { i, v ->
            val lp = (v.layoutParams as? LinearLayout.LayoutParams)
                ?: LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            if (i > 0) lp.leftMargin = dp(16)
            v.layoutParams = lp
            statusRow.addView(v)
        }
        card.addView(statusRow)

        // 积分区：总积分（无单位）→ 有效占比进度条 → 左有效积分 / 右有效占比
        val creditsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) }
        }
        // 主视觉 = 有效积分（当前还可用）；总积分（含已用 / 过期 / 未用）放到底部左侧
        creditsBox.addView(TextView(this).apply {
            text = "有效积分"; textSize = 12f; setTextColor(pal.sub); includeFontPadding = false
        })
        creditsBox.addView(TextView(this).apply {
            text = fmtNum(validSum); textSize = 34f; useFont(true)
            setTextColor(pal.text); includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) }
        })
        creditsBox.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = ratio.toInt()
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(6)).apply { topMargin = dp(10) }
            progressTintList = android.content.res.ColorStateList.valueOf(pal.green)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(pal.segTrack)
        })
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        val leftFoot = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        }
        leftFoot.addView(TextView(this).apply {
            text = "总积分："; textSize = fsz(12f, 13f); setTextColor(pal.sub); includeFontPadding = false
        })
        leftFoot.addView(TextView(this).apply {
            text = fmtNum(totalAll); textSize = fsz(12f, 13f); useFont(true)
            setTextColor(pal.text); includeFontPadding = false
        })
        bottom.addView(leftFoot)
        bottom.addView(TextView(this).apply {
            text = "有效占比：${String.format(Locale.getDefault(), "%.1f", ratio)}%"
            textSize = fsz(12f, 13f); setTextColor(pal.green); useFont(true); includeFontPadding = false
        })
        creditsBox.addView(bottom)
        card.addView(creditsBox)
        return card
    }

    /** 状态行单项：6dp 圆点 + 标签（次色）+ 数值（加粗主文字）。 */
    private fun statusItem(label: String, value: Int, color: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        addView(dotView(6, color))
        addView(TextView(this@MainActivity).apply {
            text = label; textSize = fsz(12f, 13f); setTextColor(pal.sub); includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(5) }
        })
        addView(TextView(this@MainActivity).apply {
            text = value.toString(); textSize = fsz(12f, 13f); useFont(true)
            setTextColor(pal.text); includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(3) }
        })
    }

    /**
     * 快捷操作面板（仅总览页）：状态行圆点 + 进度条 + 四键
     * （全部签到 / 全部领奖 / 全部派遣 / 刷新余额）+ 通栏「一键启动」。
     * 运行中：执行中的按键为主操作淡底，其余按键转禁用态；进度实时更新。
     */
    private fun batchPanel(stretch: Boolean = false): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (stretch) weight = 1f
            }
        }
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dot = dotView(5, if (batchRunning) pal.primary else pal.green)
        statusRow.addView(dot)
        val status = TextView(this).apply {
            text = if (batchRunning) batchProgressLine else "就绪 · 共 ${accounts.size} 个账号"
            textSize = fsz(11.5f, 12.5f)
            setTextColor(if (batchRunning) pal.primary else pal.faint)
            includeFontPadding = false
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(6) }
        }
        statusRow.addView(status)
        box.addView(statusRow)

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = batchPercent
            visibility = if (batchRunning) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(6)).apply { topMargin = dp(7) }
            progressTintList = android.content.res.ColorStateList.valueOf(pal.primary)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(pal.segTrack)
        }
        overviewBatch.clear()
        overviewBatch += BatchViews(dot, status, bar)
        box.addView(bar)

        // 平板双列：卡片被拉高时，按键组上方一份弹性空白（下方一份在「一键启动」之后）→ 整组垂直居中
        if (stretch) {
            box.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0).apply { weight = 1f }
            })
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(9) }
        }
        val entries: List<Pair<String, BatchRunner.Action?>> = listOf(
            "全部签到" to BatchRunner.Action.CHECKIN,
            "全部领奖" to BatchRunner.Action.CLAIM,
            "全部派遣" to BatchRunner.Action.DEPART,
            "刷新余额" to null
        )
        entries.forEachIndexed { i, (label, action) ->
            if (i > 0) row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
            val style = when {
                batchRunning && action != null && runningBatch == action -> BtnStyle.PRIMARY
                batchRunning -> BtnStyle.DISABLED
                else -> BtnStyle.SECONDARY
            }
            val b = keyButton(label, style) {
                if (action == null) refreshBalanceAll() else confirmBatch(action)
            }
            if (batchRunning) b.isEnabled = false
            b.layoutParams = LinearLayout.LayoutParams(0, dp(if (twoPane) BTN_H_COMPACT else BTN_H), 1f)
            row.addView(b)
        }
        box.addView(row)

        // v1.2.8：四键正下方整行通栏「一键启动」（PRIMARY 主操作键）：逐账号 签到 → 领奖 → 派遣（START_ALL）
        val startAllStyle = when {
            batchRunning && runningBatch == BatchRunner.Action.START_ALL -> BtnStyle.PRIMARY
            batchRunning -> BtnStyle.DISABLED
            else -> BtnStyle.PRIMARY
        }
        val startAll = keyButton("一键启动", startAllStyle) {
            confirmBatch(BatchRunner.Action.START_ALL)
        }
        if (batchRunning) startAll.isEnabled = false
        startAll.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(if (twoPane) BTN_H_COMPACT else BTN_H)).apply { topMargin = dp(8) }
        box.addView(startAll)

        // 平板双列：弹性空白包住「四键 + 一键启动」整组 → 整组在状态行与卡片底边之间垂直居中（上下留白均分）
        if (stretch) {
            box.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0).apply { weight = 1f }
            })
        }

        val cancel = TextView(this).apply {
            text = "停止当前批次"
            textSize = fsz(12f, 13f)
            setTextColor(pal.red)
            gravity = Gravity.CENTER
            includeFontPadding = false
            visibility = if (batchRunning) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(40)).apply { topMargin = dp(4) }
            setOnClickListener {
                activeRunner?.cancel()
                updateBatchStatus("正在停止…（当前账号处理完后中止）")
            }
        }
        box.addView(cancel)
        return box
    }

    private fun setDotColor(v: View, color: Int) {
        (v.background as? GradientDrawable)?.let { it.setColor(color) } ?: run {
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
        }
    }

    /** 运行中把「进度 x/y · 百分比 · 账号：结果」写入快捷操作面板。 */
    private fun updateBatchProgress(done: Int, total: Int, line: String) {
        batchProgressLine = line
        batchPercent = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)
        overviewBatch.forEach { v ->
            v.status.text = line
            v.status.setTextColor(pal.primary)
            v.bar.progress = batchPercent
            setDotColor(v.dot, pal.primary)
        }
    }

    /** 只改状态文案（如「正在停止…」），不动进度条。 */
    private fun updateBatchStatus(line: String) {
        batchProgressLine = line
        overviewBatch.forEach { v ->
            v.status.text = line
            v.status.setTextColor(pal.primary)
            setDotColor(v.dot, pal.primary)
        }
    }

    private fun expiryRiskPanel(stretch: Boolean = false): View {
        val card = cardView()
        // 刷新动作已移至「快捷操作 → 刷新余额」；标题不带副标题，也不再有刷新键
        // 显示「最近到期日当天实际到期的积分」；逐笔缺失时回退到 30 天累计，避免误显 0。
        val risky = accounts.mapNotNull { acc ->
            val st = states[acc.id] ?: return@mapNotNull null
            val actual = st.nearestExpireCredits
            val shown = if (actual > 0.0) actual else st.expiringSoonCredits
            val nearest = st.nearestExpireAt
            if (shown > 0.0 && nearest > 0L) Triple(acc, shown, nearest) else null
        }.sortedBy { it.third }

        if (risky.isEmpty()) {
            card.addView(sectionTitle("积分到期提醒"))
            card.addView(bodyText("暂无 30 天内到期的积分，或尚未拉取到有效期数据。", fsz(12f, 13f), pal.sub))
            return card
        }
        card.addView(sectionTitle("积分到期提醒", "${risky.size} 笔 · 合计 ${fmtNum(risky.sumOf { it.second })}"))
        risky.forEachIndexed { idx, (acc, soon, nearest) ->
            val urgent = daysLeft(nearest) <= 7
            val color = if (urgent) pal.red else pal.amber
            if (idx > 0) {
                card.addView(View(this).apply {
                    setBackgroundColor(pal.hair)
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1)
                })
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, if (idx == 0) dp(2) else dp(9), 0, if (idx == risky.size - 1) dp(1) else dp(9))
                // 平板双列：到期卡拉高到左列总高，各到期行均分高度（行内已垂直居中）
                if (stretch) layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { weight = 1f }
            }
            // 左侧紧急度色条 3×26dp（平板 28dp；≤7 天红、其余琥珀）
            row.addView(View(this).apply {
                background = rounded(color, 2)
                layoutParams = LinearLayout.LayoutParams(dp(3), dp(if (twoPane) 28 else 26)).apply { rightMargin = dp(10) }
            })
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            }
            left.addView(TextView(this).apply {
                text = acc.alias; textSize = fsz(13f, 14.5f); setTextColor(pal.text); useFont(true)
                includeFontPadding = false
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            left.addView(TextView(this).apply {
                text = "${fmtDate(nearest)} 到期 · ${remainText(nearest)}"
                textSize = fsz(11f, 12f); setTextColor(color)
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) }
            })
            row.addView(left)
            row.addView(TextView(this).apply {
                text = fmtNum(soon); textSize = fsz(15f, 16.5f); useFont(true)
                setTextColor(color)
                includeFontPadding = false
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(8) }
            })
            card.addView(row)
        }
        return card
    }

    // ==================== 账号页 ====================

    private fun refreshAccounts() {
        accountContainer.removeAllViews()
        accountSwitchScroll = null
        setContentPadding(accountContainer)

        // 顶部操作条：扫码添加（主操作）/ 授权页登录 / 刷新
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        val barH = if (twoPane) BTN_H_COMPACT else BTN_H
        val add = keyButton("扫码添加", BtnStyle.PRIMARY) { showScanLoginDialog() }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(barH), 1f) }
        val phone = keyButton("授权页登录", BtnStyle.SECONDARY) { showAuthPageDialog() }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(barH), 1f).apply { leftMargin = dp(6) } }
        val ref = keyButton("刷新", BtnStyle.SECONDARY) { refreshStatesAsync(force = true) }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(barH), 1f).apply { leftMargin = dp(6) } }
        bar.addView(add)
        bar.addView(phone)
        bar.addView(ref)
        accountContainer.addView(bar)

        if (accounts.isEmpty()) {
            val empty = cardView()
            empty.addView(bodyText("还没有账号。点「扫码添加」或「授权页登录」，或在「设置 → 导入数据」里导入。", fsz(13f, 14f), pal.sub))
            accountContainer.addView(empty)
            return
        }

        val current = accounts.firstOrNull { it.id == selectedId } ?: accounts.first()
        // 账号切换：横向滚动圆角矩形键（12dp 圆角 / 高 36dp / 宽随文字不截断）
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, dp(4), 0)
        }
        accounts.forEach { acc ->
            chipRow.addView(chipButton(acc.alias, acc.id == current.id) {
                selectedId = acc.id
                store.setActiveAccount(acc.id)
                showPage(currentPage)
            })
        }
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) }
            addView(chipRow)
        }
        accountContainer.addView(chipScroll)
        accountSwitchScroll = chipScroll

        val live = states[current.id] ?: LiveState()
        if (twoPane) {
            // 平板双列：工具条与切换键横贯上方；左「账号概览（紧凑）」，右「积分分档（拉高）+ 猫猫旅行（贴底）」
            val grid = PaneGrid(this, dp(TAB_GAP)).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
            grid.leftColumn.addView(accountOverviewCard(current, live, compact = true), cardColParams(stretch = false, bottomMarginPx = 0))
            grid.rightColumn.addView(creditCard(live, stretch = true), cardColParams(stretch = true, bottomMarginPx = dp(TAB_GAP)))
            grid.rightColumn.addView(travelCard(current, live, compact = true), cardColParams(stretch = false, bottomMarginPx = 0))
            accountContainer.addView(grid)
            return
        }
        accountContainer.addView(accountOverviewCard(current, live))
        accountContainer.addView(creditCard(live))
        accountContainer.addView(travelCard(current, live))
    }

    /** 账号概览卡：账号头（名称+状态+停用开关）→ 有效积分 → 三列指标 → 三操作键 → 文字链；compact=平板双列紧凑规格。 */
    private fun accountOverviewCard(account: AccountProfile, live: LiveState, compact: Boolean = false): View {
        val card = cardView()
        if (compact) card.setPadding(dp(12), dp(9), dp(12), dp(10))

        // 头行：账号名 → 状态 pill（紧跟名称后方）→ 弹性留白 → 停用开关（靠右），同一横行垂直居中，
        // 「正常 / 异常 / 已停用」与「停用」共享中心线，严格平行对齐；「平台 · UID」另起一行。
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = account.alias; textSize = if (compact) 18f else 17f; useFont(true)
            setTextColor(pal.text)
            includeFontPadding = false
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            // 超长账号名省略，给右侧状态 pill 与停用开关留出固定空间
            // （平板双列按单列卡片内宽计算：屏宽 − 左右页边距 32 − 列间距 12，再减卡片内距与 pill/开关）
            maxWidth = if (compact) {
                (((resources.displayMetrics.widthPixels - dp(TAB_PAD_H * 2 + TAB_GAP)) / 2) - dp(32) - dp(104)).coerceAtLeast(dp(72))
            } else {
                (resources.displayMetrics.widthPixels - dp(200)).coerceAtLeast(dp(96))
            }
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        })
        // 状态口径：停用（手动）优先，其次异常（风控/有效性检测），其余正常
        val statusLabel: String
        val statusColor: Int
        when {
            account.disabled -> { statusLabel = "已停用"; statusColor = pal.red }
            live.abnormal -> { statusLabel = "异常"; statusColor = pal.red }
            else -> { statusLabel = "正常"; statusColor = pal.green }
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(7) }
        }
        pill.addView(dotView(if (compact) 6 else 5, statusColor))
        pill.addView(TextView(this).apply {
            text = statusLabel; textSize = fsz(10.5f, 11.5f); useFont(true); setTextColor(statusColor)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(4) }
        })
        head.addView(pill)
        head.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        val switchView = disableSwitch(account)
        head.addView(switchView)
        card.addView(head)
        card.addView(TextView(this).apply {
            text = "${account.platform} · ${maskUid(account.id)}"
            textSize = fsz(11f, 12f); setTextColor(pal.faint); includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(if (compact) 2 else 3) }
        })
        // 停用开关内容行仅 21dp 高，用 TouchDelegate 把纵向点击热区扩到 44dp
        expandTouchY(card, switchView, dp(11))

        // 异常原因行（风控 / 有效性检测 / 状态拉取错误）
        val reason = when {
            live.abnormal -> live.abnormalReason.ifBlank { live.error }
            live.error.isNotBlank() -> live.error
            else -> ""
        }
        if (reason.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = (if (live.abnormal) "异常原因：" else "状态拉取异常：") + reason
                textSize = fsz(11f, 12f); setTextColor(pal.red); includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }
            })
        }

        // 有效积分主视觉（手机 32sp / 平板双列 34sp，图内不加「积分」单位）
        val bal = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (compact) 8 else 11) }
        }
        bal.addView(TextView(this).apply {
            text = "有效积分"; textSize = 12f; setTextColor(pal.sub); includeFontPadding = false
        })
        bal.addView(TextView(this).apply {
            text = if (live.validCredits >= 0.0) fmtNum(live.validCredits) else "—"
            textSize = 34f; useFont(true); setTextColor(pal.num); includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) }
        })
        if (live.nearestExpireAt > 0L) {
            val urgent = daysLeft(live.nearestExpireAt) <= 7
            val expRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (compact) 4 else 5) }
            }
            if (urgent) expRow.addView(dotView(5, pal.red))
            expRow.addView(TextView(this).apply {
                text = "最近到期 ${fmtDate(live.nearestExpireAt)} · ${remainText(live.nearestExpireAt)}"
                textSize = fsz(11.5f, 12.5f)
                setTextColor(if (urgent) pal.red else pal.sub)
                useFont(urgent)
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                    if (urgent) leftMargin = dp(5)
                }
            })
            bal.addView(expRow)
        }
        card.addView(bal)

        // 三列小指标：不用嵌套小卡片，发丝线分栏
        val kpiWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (compact) 9 else 12) }
        }
        kpiWrap.addView(View(this).apply {
            setBackgroundColor(pal.hair)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1)
        })
        val kpiRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (compact) 8 else 10) }
        }
        fun addKpi(idx: Int, label: String, value: String) {
            if (idx > 0) {
                kpiRow.addView(View(this@MainActivity).apply {
                    setBackgroundColor(pal.hair)
                    layoutParams = LinearLayout.LayoutParams(1, MATCH_PARENT).apply {
                        topMargin = dp(2)
                        bottomMargin = dp(2)
                    }
                })
            }
            kpiRow.addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (idx > 0) leftMargin = dp(10) }
                addView(TextView(this@MainActivity).apply {
                    text = label; textSize = fsz(10.5f, 11.5f); setTextColor(pal.faint); includeFontPadding = false
                })
                addView(TextView(this@MainActivity).apply {
                    text = value; textSize = if (compact) 15f else 14f; useFont(true); setTextColor(pal.text)
                    includeFontPadding = false
                    layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(if (compact) 1 else 2) }
                })
            })
        }
        addKpi(0, "连续签到", "${live.streakDays} 天")
        addKpi(1, "今日获得", live.todayEarned.toString())
        addKpi(2, "30天到期", if (live.expiringSoonCredits > 0.0) fmtNum(live.expiringSoonCredits) else "0")
        kpiWrap.addView(kpiRow)
        card.addView(kpiWrap)

        // 卡内三操作键：已签到/已派遣=禁用，当前可执行的主操作=主色淡底，其余=次操作
        val ops = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (compact) 9 else 12) }
        }
        val opH = if (compact) BTN_H_COMPACT else BTN_H
        val departDone = live.travelRecordsToday > 0 || live.travelState == "travelling" || live.travelState == "ongoing"
        val checkStyle = if (live.todayCheckedIn) BtnStyle.DISABLED else BtnStyle.PRIMARY
        val departStyle = when {
            departDone -> BtnStyle.DISABLED
            live.todayCheckedIn -> BtnStyle.PRIMARY
            else -> BtnStyle.SECONDARY
        }
        val bCheck = keyButton(if (live.todayCheckedIn) "已签到" else "签到", checkStyle, small = compact) { runCheckin(account) }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(opH), 1f) }
        val bDepart = keyButton(if (departDone) "已派遣" else "派遣", departStyle, small = compact) { runDepart(account) }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(opH), 1f).apply { leftMargin = dp(6) } }
        val bClaim = keyButton("领奖", BtnStyle.SECONDARY, small = compact) { runClaim(account) }
            .apply { layoutParams = LinearLayout.LayoutParams(0, dp(opH), 1f).apply { leftMargin = dp(6) } }
        ops.addView(bCheck)
        ops.addView(bDepart)
        ops.addView(bClaim)
        card.addView(ops)

        // 次级文字链：今日获得 / 编辑 / 删除（红）
        val sub = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (compact) 2 else 5) }
        }
        sub.addView(textLink("今日获得", compact = compact) { showEarnDialog(account) })
        sub.addView(textLink("编辑", compact = compact) { showEditDialog(account) })
        sub.addView(textLink("删除", danger = true, compact = compact) { confirmDelete(account) })
        card.addView(sub)
        return card
    }

    private fun textLink(text: String, danger: Boolean = false, compact: Boolean = false, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(if (danger) pal.red else pal.sub)
        gravity = Gravity.CENTER
        includeFontPadding = false
        val padV = dp(if (compact) 5 else 9)
        setPadding(dp(12), padV, dp(12), padV)
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
        setOnClickListener { onClick() }
    }

    /** 积分有效期分档卡：每档「名称 + 剩余/总额 + 剩余占比进度条 + 已用/到期」；stretch=平板双列时拉高、各档均分居中。 */
    private fun creditCard(live: LiveState, stretch: Boolean = false): View {
        val card = cardView()
        if (stretch) card.setPadding(dp(12), dp(12), dp(12), dp(12))
        val slices = live.creditSlices.filter { it.remain > 0.0 }
        val sum = slices.sumOf { it.remain }
        val head = sectionTitle("积分有效期分档", if (slices.isEmpty()) "" else "${slices.size} 档 · 剩余 ${fmtNum(sum)}")
        if (stretch) (head.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = dp(4)
        card.addView(head)
        if (slices.isEmpty()) {
            card.addView(bodyText(if (live.validCredits < 0.0) "尚未拉取到积分数据" else "接口未提供分档明细", fsz(11f, 12f), pal.faint))
            return card
        }
        slices.forEachIndexed { idx, slice ->
            if (idx > 0) {
                card.addView(View(this).apply {
                    setBackgroundColor(pal.hair)
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1).apply {
                        if (!stretch) topMargin = dp(9)
                    }
                })
            }
            card.addView(sliceRow(slice, first = idx == 0, stretch = stretch))
        }
        card.setOnLongClickListener {
            if (live.creditRaw.isNotBlank()) { showTextDialog("积分接口原始返回", live.creditRaw); true } else false
        }
        return card
    }

    private fun sliceRow(slice: CreditSlice, first: Boolean = false, stretch: Boolean = false): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (stretch) {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            } else if (!first) {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(9) }
            } else {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = sliceLabel(slice); textSize = fsz(12.5f, 13.5f); useFont(true); setTextColor(pal.text)
            includeFontPadding = false
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        })
        head.addView(TextView(this).apply {
            text = fmtNum(slice.remain) + " / " + fmtNum(slice.total)
            textSize = fsz(12f, 13f); setTextColor(pal.sub); includeFontPadding = false
        })
        row.addView(head)

        // 进度条填充「剩余占比」：≤7 天到期红，其余主色
        val remainRatio = if (slice.total > 0.0) (slice.remain / slice.total).coerceIn(0.0, 1.0).toFloat() else 0f
        val barBg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(pal.segTrack, 3)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(6)).apply { topMargin = dp(6) }
        }
        val fillColor = if (slice.expireAt > 0L && daysLeft(slice.expireAt) <= 7) pal.red else pal.primary
        if (remainRatio > 0f) {
            barBg.addView(View(this).apply {
                background = rounded(fillColor, 3)
                layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, remainRatio)
            })
        }
        if (remainRatio < 1f) {
            barBg.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f - remainRatio)
            })
        }
        row.addView(barBg)

        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(5) }
        }
        if (slice.used > 0.0) {
            meta.addView(TextView(this).apply {
                text = "已用 ${fmtNum(slice.used)}"; textSize = fsz(10.5f, 11.5f); setTextColor(pal.faint); includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            })
        } else {
            meta.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        }
        if (slice.expireAt > 0L) {
            val expColor = if (daysLeft(slice.expireAt) <= 7) pal.red else pal.amber
            meta.addView(TextView(this).apply {
                text = "${fmtDate(slice.expireAt)} 到期 · ${remainText(slice.expireAt)}"
                textSize = fsz(10.5f, 11.5f); setTextColor(expColor); includeFontPadding = false
                gravity = Gravity.END
            })
        }
        row.addView(meta)
        if (!stretch) return row
        // 平板双列：每档占一份弹性高度，内容在档内垂直居中
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { weight = 1f }
            addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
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

    /** 猫猫旅行：独立一行小卡，左侧标题、右侧状态圆点 + 文案；compact=平板双列 12dp 四边内距。 */
    private fun travelCard(account: AccountProfile, live: LiveState, compact: Boolean = false): View {
        val card = cardView()
        if (compact) card.setPadding(dp(12), dp(12), dp(12), dp(12))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = "猫猫旅行"; textSize = fsz(13.5f, 14.5f); useFont(true); setTextColor(pal.text)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        })
        val (label, color) = travelStatus(live, account)
        val state = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        state.addView(dotView(6, color))
        state.addView(TextView(this).apply {
            text = label; textSize = fsz(12f, 13f); useFont(true); setTextColor(color)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(5) }
        })
        row.addView(state)
        card.addView(row)
        return card
    }

    private fun travelStatus(live: LiveState, account: AccountProfile): Pair<String, Int> {
        if (live.travelState == "arrived") return "待领取" to pal.amber
        if (live.travelState == "travelling" || live.travelState == "ongoing") return "旅行中" to pal.amber
        if (live.travelState == "idle") {
            return if (live.travelLimit) "今日已完成" to pal.faint else "可派遣" to pal.green
        }
        if (account.catTravelStart > 0L) return "待派遣" to pal.sub
        return "可派遣" to pal.green
    }

    /** 账号手动停用开关：文字 + 轨道（不使用系统 Switch，避免主题色不统一）；关=中性灰、开=红。 */
    private fun disableSwitch(account: AccountProfile): View {
        // 内容行直接放进账号卡头行，与账号名 / 状态 pill 同一容器垂直居中，保证文字同一水平线
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setPadding(dp(8), 0, 0, 0)
        }
        row.addView(TextView(this).apply {
            text = "停用"
            textSize = fsz(11.5f, 12.5f)
            useFont(true)
            setTextColor(if (account.disabled) pal.red else pal.sub)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dp(7) }
        })
        val track = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(21))
            background = rounded(if (account.disabled) pal.red else pal.swTrack, 11)
        }
        track.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(pal.swKnob)
            }
            elevation = dp(1).toFloat()
            layoutParams = FrameLayout.LayoutParams(dp(16), dp(16)).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                leftMargin = dp(if (account.disabled) 17 else 3)
            }
        })
        row.addView(track)
        row.setOnClickListener {
            val checked = !account.disabled
            updateAccount(account.copy(disabled = checked))
            addLog("账号 ${account.alias} ${if (checked) "已停用" else "已启用"}")
            row.post { refreshAll() }
        }
        return row
    }

    /** 把 target 在 parent 内的纵向点击热区上下各扩展 extraPx（不改变布局高度；布局完成后写入）。 */
    private fun expandTouchY(parent: View, target: View, extraPx: Int) {
        if (extraPx <= 0) return
        parent.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                if (parent.width <= 0 || target.width <= 0) return
                parent.removeOnLayoutChangeListener(this)
                val rect = Rect()
                (parent as? ViewGroup)?.offsetDescendantRectToMyCoords(target, rect) ?: return
                val area = Rect(rect.left, rect.top - extraPx, rect.right, rect.bottom + extraPx)
                parent.touchDelegate = TouchDelegate(area, target)
            }
        })
    }

    // ==================== 设置页 ====================

    /** 分段控件（inkline .ink-seg）：surface-alt 底槽 r14 + 4dp 内衬；选中段为白色滑块 r10 加粗，13sp。 */
    private fun segmentedControl(options: List<Pair<Int, String>>, selected: Int, onPick: (Int) -> Unit): View {
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(pal.segTrack, BTN_R)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(if (twoPane) 52 else 48))
        }
        options.forEachIndexed { i, (value, label) ->
            val on = value == selected
            seg.addView(TextView(this).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                includeFontPadding = false
                isSingleLine = true
                useFont(on)
                setTextColor(if (on) pal.text else pal.sub)
                if (on) background = rounded(pal.segOn, R_SMALL)
                layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (i > 0) leftMargin = dp(2) }
                setOnClickListener { onPick(value) }
            })
        }
        return seg
    }

    /** 设置卡片标题行：平板双列时下距收紧到 6dp（v2 预览规格），手机保持 9dp。 */
    private fun settingHead(text: String, meta: String = ""): View {
        val v = sectionTitle(text, meta)
        if (twoPane) (v.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = dp(6)
        return v
    }

    private fun refreshSettings() {
        settingsContainer.removeAllViews()
        setContentPadding(settingsContainer)

        // 外观：四档分段控件（中性底槽 + 亮底加粗选中段，不靠主色）
        val look = if (twoPane) spaceCard() else cardView()
        val curMode = Theme.mode(this)
        val modeLabel = when (curMode) {
            Theme.MODE_LIGHT -> "日间模式"
            Theme.MODE_DARK -> "夜间模式"
            Theme.MODE_SYSTEM -> "跟随系统"
            Theme.MODE_SOLAR -> "日出日落"
            else -> "日间模式"
        }
        look.addView(settingHead("外观", "当前 · $modeLabel"))
        look.addView(segmentedControl(
            listOf(
                Theme.MODE_LIGHT to "日间",
                Theme.MODE_DARK to "夜间",
                Theme.MODE_SYSTEM to "跟随系统",
                Theme.MODE_SOLAR to "日出日落"
            ),
            curMode
        ) { setThemeMode(it) })
        look.addView(bodyText(Theme.modeNote(this), fsz(11f, 12f), pal.faint).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        })

        // 屏幕方向：位于外观下方，三档分段（跟随系统 / 竖屏模式 / 横屏模式），切换即时生效并持久化
        val orient = if (twoPane) spaceCard() else cardView()
        val curOrient = ScreenOrientation.mode(this)
        orient.addView(settingHead("屏幕方向", "当前 · ${ScreenOrientation.label(curOrient)}"))
        orient.addView(segmentedControl(
            listOf(
                ScreenOrientation.MODE_SYSTEM to "跟随系统",
                ScreenOrientation.MODE_PORTRAIT to "竖屏模式",
                ScreenOrientation.MODE_LANDSCAPE to "横屏模式"
            ),
            curOrient
        ) { setScreenMode(it) })
        orient.addView(bodyText(ScreenOrientation.note(this, curOrient), fsz(11f, 12f), pal.faint).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        })

        // 数据：四动作列表行（每行 44dp、左文案右箭头、发丝线分隔；清空日志整行红）
        val data = if (twoPane) spaceCard() else cardView()
        data.addView(settingHead("数据", "本机加密存储"))
        data.addView(bodyText("账号与令牌用本机密钥加密存储，不上传。导入 / 导出请妥善保管凭据。", fsz(11.5f, 12.5f), pal.sub))
        val rows: List<Triple<String, Boolean, () -> Unit>> = listOf(
            Triple("导出数据", false) { exportBackup() },
            Triple("导入本应用备份", false) { importBackup() },
            Triple("导入外部账号", false) { showImportDialog() },
            Triple("清空日志", true) { clearCrashLog() }
        )
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (twoPane) 2 else 6) }
        }
        rows.forEach { (label, danger, action) ->
            list.addView(View(this).apply {
                setBackgroundColor(pal.hair)
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1)
            })
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(if (twoPane) 46 else 44))
                isClickable = true
                setOnClickListener { action() }
                addView(TextView(this@MainActivity).apply {
                    text = label; textSize = fsz(13f, 14f)
                    setTextColor(if (danger) pal.red else pal.text)
                    includeFontPadding = false
                    layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "›"
                    textSize = 20f
                    includeFontPadding = false
                    setTextColor(if (danger) pal.red else pal.faint)
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dp(2) }
                })
            })
        }
        data.addView(list)

        // 批量风控：仅说明（按键与状态行已移除，批量入口只保留在总览页「快捷操作」）
        val risk = if (twoPane) spaceCard() else cardView()
        risk.addView(settingHead("批量风控", "串行 · 间隔 3–8 秒"))
        risk.addView(bodyText("一键批量严格串行，相邻账号随机等待 3~8 秒，自动跳过今日已完成项，任一账号失败立即停止。", fsz(11.5f, 12.5f), pal.sub))
        risk.addView(bodyText("不并发、不定时轮询、不修改客户端指纹。", fsz(11.5f, 12.5f), pal.faint).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(2) }
        })

        // 关于：标题右挂版本号、应用名一行、声明淡色小字
        val about = if (twoPane) spaceCard() else cardView()
        about.addView(settingHead("关于", versionNameLabel()))
        about.addView(TextView(this).apply {
            text = "账号管理"; textSize = fsz(13f, 14f); useFont(true); setTextColor(pal.text)
            includeFontPadding = false
        })
        about.addView(bodyText(
            "非官方个人工具，仅用于在本机管理你自己的账号。所调用的登录 / 状态 / 签到 / 派遣接口为第三方公开模块使用的非公开端点，随时可能变更。请自行评估合规性，风险自负。",
            fsz(11f, 12f), pal.faint
        ).apply { layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(5) } })

        if (twoPane) {
            // 平板双列：左「外观 / 屏幕方向 / 关于」，右「数据 / 批量风控」
            // 外观、屏幕方向、数据、批量风控均保持内容自然高度（不再被列高拉成大片留白）；
            // 仅每列最后一张卡片（左「关于」、右「批量风控」）吸收剩余高度，两列底边严格对齐。
            val grid = PaneGrid(this, dp(TAB_GAP)).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
            val leftCards = listOf(look, orient, about)
            val rightCards = listOf(data, risk)
            leftCards.forEachIndexed { i, c ->
                grid.leftColumn.addView(c, cardColParams(stretch = i == leftCards.lastIndex, bottomMarginPx = if (i < leftCards.lastIndex) dp(TAB_GAP) else 0))
            }
            rightCards.forEachIndexed { i, c ->
                grid.rightColumn.addView(c, cardColParams(stretch = i == rightCards.lastIndex, bottomMarginPx = if (i < rightCards.lastIndex) dp(TAB_GAP) else 0))
            }
            settingsContainer.addView(grid)
        } else {
            settingsContainer.addView(look)
            settingsContainer.addView(orient)
            settingsContainer.addView(data)
            settingsContainer.addView(risk)
            settingsContainer.addView(about)
        }
    }

    private fun versionNameLabel(): String = try {
        "v${packageManager.getPackageInfo(packageName, 0).versionName ?: "?"}"
    } catch (e: Throwable) {
        "版本信息不可用"
    }

    private fun setThemeMode(newMode: Int) {
        Theme.setMode(this, newMode)
        lastNight = Theme.isNight(this)
        recreate()
    }

    private fun setScreenMode(newMode: Int) {
        ScreenOrientation.setMode(this, newMode)
        refreshSettings()
    }

    // ==================== 批量操作 ====================

    private fun confirmBatch(action: BatchRunner.Action) {
        if (batchRunning) { toast("已有批次正在执行"); return }
        // 手动停用的账号不参与批量操作
        val targets = accounts.filter { store.loadToken(it.id) != null && !it.disabled }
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
        // 一键启动 = 逐账号依次 签到 → 领奖 → 派遣；标题「一键启动 · N 个账号」/ 正文「将逐个账号执行（签到 → 领奖 → 派遣）」/ 主按钮「开始启动」
        val execLine = if (action == BatchRunner.Action.START_ALL) "将逐个账号执行（签到 → 领奖 → 派遣）：" else "将逐个账号执行${name}："
        val est = if (action == BatchRunner.Action.START_ALL) targets.size * 9 / 60 + 1 else targets.size * 5 / 60 + 1
        AlertDialog.Builder(this)
            .setTitle("一键${name} · ${targets.size} 个账号")
            .setMessage(
                execLine + "\n" +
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
        BatchRunner.Action.START_ALL -> "启动"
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
                // 桌面小组件快照：账号 / 状态每次变化都写一份展示摘要并主动推送 AppWidget
                WidgetData.publish(this, accounts, states)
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

    /** 「刷新余额」：刷新全部账号的实时状态（积分 / 有效期）——原积分到期提醒卡片的刷新动作。 */
    private fun refreshBalanceAll() {
        if (accounts.none { store.loadToken(it.id) != null }) {
            toast("没有已登录账号可刷新")
        } else {
            toast("正在刷新余额…")
            refreshStatesAsync(force = true)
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
            textSize = 17f; useFont(true); setTextColor(pal.text)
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
        return if (exportForAllIn) "账号管理-AllIn账号-$ts.json" else "账号管理-备份-$ts.json"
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
                putExtra(Intent.EXTRA_SUBJECT, "账号管理备份")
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
            background = rounded(pal.cardAlt, BTN_R)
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
            text = "授权页登录"; textSize = 16f; useFont(true); setTextColor(pal.text)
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
            textSize = 17f; useFont(true); setTextColor(pal.text)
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
                    text = "${live.todayEarned} 积分"; textSize = 32f; useFont(true)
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
        if (diff < 86400000L) return "今日到期"
        return "${daysLeft(ms)} 天"
    }

    /** 到期倒计时文案：当天显示「今日到期」，其余显示「剩 N 天」/「已到期」。 */
    private fun remainText(ms: Long): String {
        if (ms <= 0L) return "—"
        val diff = ms - System.currentTimeMillis()
        return when {
            diff <= 0L -> "已到期"
            diff < 86400000L -> "今日到期"
            else -> "剩 ${daysLeft(ms)} 天"
        }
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
                text = value; textSize = 18f; useFont(true); setTextColor(color)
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


    companion object {
        /** 桌面小组件 PendingIntent 附带：打开 App 后直接定位「总览」页。 */
        const val EXTRA_OPEN_OVERVIEW = "open_overview"
    }

}
