# 更新日志

格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循语义化版本。

## 1.2.5 - 2026-12-18

**平板端落地：底部 Dock 改左侧边栏，总览 / 账号 / 设置三页两列并列**

- **形态断点**：按当前窗口宽度 `screenWidthDp` 分档——`< 600dp` 手机保持底部 Dock + 单列不变；`600–839dp` 左侧边栏 + 单列；`≥ 840dp` 左侧边栏 + 两列并列。清单已声明 `configChanges`，新增 `onConfigurationChanged` 主动重建以切换形态（保留当前页）。
- **左侧边栏（Rail）**：宽 84dp、底色 `dockBg`、右侧 1px `dockLine` 发丝线；导航项高 64dp / 圆角 14dp / 左右 8dp / 顶 12dp / 项距 8dp，24dp 图标 + 12sp 文字；选中态 `btnSoft` 淡底 + `dockActive` 主色图文。
- **两列等高容器**：新增 `PaneGrid`（取两列自然高较大值为行高，二次测量后列内 `weight` 卡片吸收剩余高度）与 `cardColParams`；平板内容区边距 左右 14dp / 上 6dp / 下 30dp，卡片间距 10dp。
- **总览页**：左列「账号总览（自然高）+ 快捷操作（拉高，弹性空白把四键压到底部）」；右列「积分到期提醒（拉满列高，各行 `weight` 等分高度、行内容垂直居中）」。
- **账号页**：工具条与切换键横贯上方；左列账号概览卡采用紧凑规格（`compact`：卡片内距 9/12/10、账号名 16.5sp、有效积分 30sp、KPI 间距 9/8 数值 13.5sp、操作键高 36dp / 圆角 10dp / 字号 12.5sp、文字链 11.5sp / 上下内距 5dp）；右列积分有效期分档卡拉高（各档均分高度、档内垂直居中）+ 猫猫旅行卡（12dp 内距贴底）。
- **设置页**：左列「外观 / 屏幕方向 / 字体」，右列「数据 / 批量风控 / 关于」；两列 3 卡等高均分，新增 `SpaceCard` 让卡片内子项 `space-between` 均布，标题下距收紧至 6dp、说明上距 0。
- 手机端（<600dp）所有既有规格与布局保持不变。
- 版本 1.2.5 / versionCode 18。

## 1.2.4 - 2026-12-18

**状态 pill 移至账号名后方；设置新增「字体」卡片（三档字体方案）**

- **账号卡头排版**：状态 pill（正常 / 异常 / 已停用）从右侧移至**账号名正后方**（账号名 → pill → 弹性留白 → 停用开关），仍在同一横行垂直居中，与「停用」平行对齐；账号名超长时按屏宽设定 `maxWidth` 省略，不挤压 pill 与开关。
- **设置新增「字体」卡片**（位于「屏幕方向」下方）：三档分段控件，与「信息管理中枢」同一套字体方案 —— **系统字体 / 内置字体（默认）/ 墨账字体**；标题右挂「当前 · …」，说明随模式变化；偏好存 `wbhub_font`，切换后 `recreate()` 生效。
  - 系统字体：`sans-serif`（系统默认字族；未显式设字族的文本通过 `AppTheme.SystemFont` 主题切换）
  - 内置字体：`sans-serif-rounded`（圆体，离线默认）
  - 墨账字体：内置 Nunito（`assets/fonts/Nunito-Regular.ttf` / `Nunito-Bold.ttf`，400/700 静态实例）+ 圆体中文回退（API 29+ 用 `Typeface.CustomFallbackBuilder` 指定 `sans-serif-rounded`）
- **字族统一**：新增 `Fonts.kt`；`MainActivity` 内所有显式 `setTypeface(null, …)` 改为 `useFont(bold)`，`bodyText` / `sectionTitle` 元信息显式应用字体方案；`styles.xml` 增加 `AppTheme.SystemFont`，`onCreate` 先 `setTheme(Fonts.themeRes(this))`。
- 第三方声明补 Nunito（SIL OFL 1.1）来源与许可说明。
- 版本 1.2.4 / versionCode 17。

## 1.2.3 - 2026-12-18

**状态与停用对齐修复；设置新增「屏幕方向」卡片**

- **对齐根因与修复**：此前把停用开关贴顶 1dp（内容行 21dp 高），而左侧状态 pill 在「账号名」行（17sp 字高约 20dp）内居中，两者中心线差约 1.5dp，仍可见错位。现改为「账号名 + 状态 pill + 停用开关」放进**同一横行**（`gravity = CENTER_VERTICAL`），三者相对同一条中心线居中，文字严格同一水平线；「平台 · UID」另起一行。停用开关内容行高 21dp，通过 `TouchDelegate` 将纵向点击热区上下各扩 11dp（合计 43dp ≈ 44dp）。
- **设置新增「屏幕方向」卡片**（位于「外观」下方）：三档分段控件 —— 跟随系统 / 竖屏模式 / 横屏模式，标题右挂「当前 · …」，下方说明随模式变化；偏好存 `wbhub_screen` SharedPreferences，`ScreenOrientation.apply()` 在 `onCreate` 与切换时调用（跟随系统 = `SCREEN_ORIENTATION_UNSPECIFIED`，竖屏 = `PORTRAIT`，横屏 = `LANDSCAPE`），清单已声明 `configChanges` 旋转不重建。
- 设置页分段控件抽为 `segmentedControl()`，外观与屏幕方向共用。
- 版本 1.2.3 / versionCode 16。

## 1.2.2 - 2026-12-18

**总览积分主次互换；账号切换栏不再带动整页切换；账号卡头部状态与停用对齐**

- **总览卡积分位置互换**：主视觉改为**有效积分**（当前还可用合计，30sp），底部左「总积分：xxx」（全部账号分档总额度合计，含已用 / 过期 / 未用）、右「有效占比：x.x%」；进度条仍为有效 ÷ 总。
- **账号切换栏滑动不切页**：`SwipeContainer` 在 `ACTION_DOWN` 时判断手势起点是否落在账号切换横向滚动条（`HorizontalScrollView`）内，是则本次手势不拦截，交给切换键横向滚动 / 点击，不再误触发整页切换（左滑下一页 / 右滑上一页）。
- **状态与停用对齐**：账号卡头部改为顶部对齐两列——左列「账号名 + 状态 pill」与「平台 · UID」两行，右列停用开关内容行贴顶 1dp，使「正常 / 异常 / 已停用」与「停用」文案在同一水平线上；停用开关仍保留 44dp 热区。
- 版本 1.2.2 / versionCode 15。

## 1.2.1 - 2026-12-18

**修复启动闪退**

- **闪退根因**：总览「账号总览」卡状态圆点行在把子项加入 `statusRow` 之前，就对未挂载的 `LinearLayout` 强转 `layoutParams as LinearLayout.LayoutParams` 写 `leftMargin`；`View.layoutParams` 在未 `addView` 前为 `null`，`as` 非空类型直接抛 NPE。该调用位于 `buildUi() → showPage() → refreshOverview()` 的启动主链路（不在 `safeUi` 捕获范围内），因此点开即闪退。
- **修复**：`statusItem()` 创建时即赋 `LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)`；状态行循环改用可空转换并为缺省项补默认 `LayoutParams` 后再设 `leftMargin` 与挂载。全文件复查无其他同类未挂载强转。
- 版本 1.2.1 / versionCode 14。

## 1.2.0 - 2026-12-18

**Dock 栏改版 + 三页墨账排版重做；按键四级体系；风控检测与停用开关；总积分口径**

- **导航**：顶栏右侧的分段控件（总览 / 账号 / 设置）下线，改为底部 **Dock 栏**（高 49dp、顶部 1px 发丝线、三入口：四格 / 叠卡 / 齿轮，自绘 24dp 线性矢量 `ic_dock_overview / ic_dock_accounts / ic_dock_settings`，选中 `pal.dockActive` 加粗、未选中 `pal.dockInactive`）；顶栏只留居中标题「账号管理中枢」16sp 粗、行高 44dp。`SwipeContainer` 左右滑切页保留，Dock 选中态随 `showPage` 同步。
- **按键四级体系**：主操作 `PRIMARY`（品牌淡底 + 描边 + 品牌字）、次操作 `SECONDARY`（白底/深 7% 白 + 淡描边）、禁用 `DISABLED`（6% 中性底、无描边）、文字链（红/次要色纯文字）。尺寸令牌改为 `BTN_H = 44dp`、`BTN_TEXT = 13sp`、`BTN_R = 12dp`；圆角分级 `R_PANEL = 18` / `R_CARD = 14` / `R_SMALL = 10`。弹层仍沿用 `glassButton / glassChip`。
- **账号总览卡片**：移除「可用 6 / 共 6」。口径改为 **总积分 = 所有账号总额度合计**（`totalAllCredits`，含已用 / 过期 / 未用），**有效积分 = 当前还可用积分合计**（`validCredits`）；总积分 30sp 无单位，进度条（有效÷总）在上，底部「有效积分：xxx」靠左 + 「有效占比：x.x%」靠右并列（绿粗）。新增状态圆点行（可用 / 异常 / 停用），标题右挂「更新于 hh:mm」。
- **快捷操作卡片**：四键改为「全部签到 / 全部领奖 / 全部派遣 / 刷新余额」；「刷新余额」承接原积分到期提醒卡的刷新按钮（该卡刷新键与「· 按最近到期日」副标题移除）；状态行 + 进度条 + 四键在同一卡片，运行中执行者 PRIMARY、其余 DISABLED，下方「停止当前批次」。设置页的批量面板与按键移除，只保留策略说明。
- **账号页**：账号切换改为横向滚动切换键（高 36dp、圆角矩形 12dp，选中淡底 + 粗字 + 5dp 圆点；胶囊样式作废）。账号卡标题行 = 账号名 17sp + 状态 pill（正常绿 / 异常红 / 已停用红）+ **停用开关**（自绘 36×21dp，轨道 `swTrack`，滑块白，开启红；替换原「今日已签」标签）；异常时显示「异常原因：…」，拉取失败显示「状态拉取异常：…」。有效积分 32sp，最近到期 ≤7 天红点 + 红粗（当天显示「今日到期」）。三列 KPI（连续签到 / 今日获得 / 30 天到期）用发丝线分栏。三操作键（签到 / 派遣 / 领奖）按状态分级（已签到或已派遣 → DISABLED，可执行主路径 → PRIMARY，其余 SECONDARY）。积分有效期分档卡进度条改为**剩余占比**（`remain/total`），≤7 天红否则品牌色；meta 行「已用 x」+「到期 · 倒计时」。猫猫旅行状态独立成小卡，右侧圆点 + 文案（待领取 / 旅行中 / 可派遣 / 今日已完成 / 待派遣）。
- **风控检测与停用**：新增 `RiskDetector`（关键词表：验证码 / 风控 / 频率 / 429 / 403 / token 失效 / 未授权等）判定 `live.abnormal` 与原因；「冷却」「暂停」等旧胶囊移除，统一为 可用 / 异常 / 停用。新增 `AccountProfile.disabled`（序列化持久化，手动开关）；停用账号在批量操作 `confirmBatch` 中跳过，刷新余额仍覆盖有凭据账号。
- **总积分数据**：`OAuthClient.CreditDetail` 新增 `totalAll`（`CreditGroups` 各分档总额度求和，缺失回退余额），`fetchState` 写入 `LiveState.totalAllCredits`。
- **设置页**：外观改为分段控件（底槽 40dp、圆角 12dp、四段日间 / 夜间 / 跟随系统 / 日出日落，选中白/`#4A4A4A` 9dp 圆角 + 粗字），标题右挂「当前 · …」；数据区为 44dp 列表行（导出数据 / 导入本应用备份 / 导入外部账号 / 清空日志，发丝线分隔，右「›」）；关于区含应用名与版本号。移除「批量风控」面板与按键。
- **主题 Token**：`Theme.kt` 新增 17 项（`btnBg / btnLine / btnSoft / btnSoftLine / btnSoftInk / btnOffBg / btnOffInk / segTrack / segOn / hair / dockBg / dockLine / dockActive / dockInactive / num / swTrack / swKnob`），浅深各一套。
- 版本 1.2.0 / versionCode 13。

## 1.1.1 - 2026-12-11

**参考 API 中转站源码采纳签到/风控规则；新增页面左右滑动切换**

- **签到/额度固定身份头**：计费/签到类接口只接受固定身份头（中转站源码注释：多传 `X-Request-ID`、`X-Agent-*` 会被上游判非法请求 HTTP 400）。本次对 `checkin-activity-status`、`daily-checkin`、`get-user-resource-summary`、`get-user-resource` 四处补 `X-Domain` + `X-IDE-Type: WorkBuddy`，并省略 `X-Request-ID`。
- **token 自动续期**：新增 `OAuthClient.refreshToken`（`POST /v2/plugin/auth/token/refresh`，头 `X-Refresh-Token` + `X-Auth-Refresh-Source: plugin`、空体 `{}`）与 `needsRefresh`（留 5 分钟余量，与中转站口径一致）。所有走网络的路径改为先 `freshToken()`：临近过期即换新并回写，续期失败保留原 token。
- **页面左右滑动切换**：三页（总览 / 账号 / 设置）支持纯水平滑动切页（左滑下一页、右滑上一页），纵向滚动与按键点击不受影响；实现为自绘 `SwipeContainer`（拦截横向位移超过触摸阈值的手势），不引入额外依赖。
- 版本 1.1.1 / versionCode 12。

## 1.1.0 - 2026-12-11

**界面切到墨账设计系统；下线 checkinhub 异地运行；到期卡加刷新；一键操作显示进程；设置页移除成长中心**

- **配色换到《墨账设计系统》**（与组合收益回测中枢、资产管理中枢同一套令牌）：日间页面 `#ffffff` + 卡片 `#eef0f4`，夜间页面 `#000000` + 卡片 `#242424`；主文字 `#1a2231 / #ededed`；主色由固化蓝改为**墨印靛** `#3f49ad / #5b68d6`；涨红 `#c62828 / #ff6b6b`、跌绿 `#0f8a5f / #34d399`、强调琥珀 `#a86412 / #e5a54b`。圆角统一 面板 18 / 卡片 14 / 小卡 10 / 按键 10，字体族切圆体（`sans-serif-rounded`，Nunito 的离线等效替身）。
- **移除 checkinhub 异地运行**：设置页「批量风控」里的开关、`wbhub_prefs` 的 `checkin_remote` 偏好、总览页配套的「数据刷新」卡片（`refreshPanel`）与一键面板里的异地提示一并下线；总览固定显示「一键操作」四键卡片。导出格式里「供 checkinhub 自动化使用」的说明属于数据格式，保留。
- **积分到期提醒卡新增「刷新」**：标题行右侧挂窄键，点一次刷新全部已登录账号的实时状态（积分 / 有效期），不动账号与设置；标题行因此抽出 `sectionTitle(text, sub, trailing)` 三参形态，其余卡片不受影响。
- **一键操作卡片运行中显示进程**：状态行由「正在执行…」升级为 `进度 3/6 · 50% · 账号名：成功`，进度条 6dp、主色填充、底色随主题；同时修掉一个真实缺陷 —— 状态行与进度条原本是单例 `lateinit`，而总览与设置页各建一份面板，后建的（设置页）覆盖了引用，导致**总览卡片的进度根本不更新**。改为按实例登记 `batchStatusViews / batchProgressViews` 并广播，两处同步。
- **设置页移除「成长中心」**：`growthCard()` / `runGrowthTasks()` / `growthResult` 一并删除；`GrowthClient.kt` 保留但不再挂 UI 入口。
- **预览页重做**：`docs/ui-preview.html` 按墨账令牌与 App 当前结构（总览 / 账号 / 设置）重写，四项改动均可交互点验（含一键操作的双面板同步进度）。
- 版本戳同步：`app/build.gradle` 1.1.0 / versionCode 11；`build.sh` 产物名、README 版本表、features / packaging 文档一并更新。

## 1.0.9 - 2026-12-08

- 界面：色板对齐三中枢统一色卡（与组合收益回测中枢 1.0.8 同一套令牌）。
- 日间：`bg` `#f7f7f8 → #e4e4ea`（页面底色加深一档，白卡分离度提升），`bgAlt` `#f1f1f2 → #dcdce2`。文本与线不变（`text #18181b` / `sub #71717a` / `line #e6e6e8`）。
- 夜间：`bg` `#0a0a0b → #020203`（近纯黑页底），`card` `#131315 → #252527`（卡片深灰，与页底拉开明度差），`cardAlt` `#1a1a1d → #2c2c30`，`chip` `#222226 → #36363a`，`line` `#232326 → #323236`，`bgAlt` `#0f0f10 → #0c0c0e`。文本层级不变（`text #ececee` / `sub #8f8f96` / `faint #71717a`）。
- 未改动（保持本产品识别度）：深蓝灰顶栏 `BAR #1e2733`、玻璃面板 `glass/glassTop/glassLine`、光晕字段、固化蓝（日 `#2f6fed` / 夜 `#3d7bfd`）与涨红跌绿等语义色。
- 版本：`versionName 1.0.9` / `versionCode 10`；`build.sh` 产物文件名同步为 1.0.9；README 与 docs 版本表、产物名、安装说明同步。
- 验证：`bash build.sh` → Gradle `assembleRelease` 构建成功；Release 签名证书 `719225a7…` 不变，versionCode 10 > 9，可直接覆盖安装 1.0.8，应用内数据保留。

## 1.0.8 - 2026-12-06

- 界面：数据刷新卡内间距拉开——状态行距标题 2dp → 6dp，状态行与「数据刷新」按键之间 0 → 12dp（对应预览的 `tiny margin-top:6` / `btnrow margin-top:12`）。
- 界面：顶栏标题 18sp → 16sp，与资产管理中枢、组合收益回测中枢统一（三中枢标题同规格）。
- 版本：`versionName 1.0.8` / `versionCode 9`；`build.sh` 产物文件名同步为 1.0.8。

## 1.0.7 - 2026-12-06

- 界面：与极简令牌预览 v12 对齐——色板切换为 zinc 中性令牌（日间 #f7f7f8 底/#18181b 字、夜间 #0a0a0b 底/#ececee 字，固化蓝日 #2f6fed / 夜 #3d7bfd）；按键统一 28dp 高、10dp 圆角、12sp 字号；顶栏标题加大到 18sp；卡片去投影改纯面色 + 发丝描边；按键文字溢出自动降字号（下限 8sp）。

## 1.0.6 - 2026-12-06

- 新增 All-in 账号格式导出：导出弹层加「All-in 格式 · 保存到下载目录 / 选择保存位置」，生成 `all-in-accounts` v1 JSON（provider `workbuddy`，access/refresh/uid/expiresAt 按 All-in `AccountTransferCodec` 规则映射），可被 All-in App「导入账号」直接识别；原有明文 JSON v2 与加密备份不受影响。
- 修复导出弹层在夜间模式白底白字：App 主题由自绘 `pal` 色板切换、Activity 系统主题恒为 Material Light，系统 AlertDialog 的背景不跟随夜间模式。导出弹层改为完全自绘 `Dialog`（背景 `pal.card`、标题 `pal.text`、说明 `pal.sub`、按钮 `glassChip`、取消键同款），日间黑字白底、夜间白字黑底，并去掉系统窗口白底避免圆角露白。

## 1.0.5 - 2026-12-06

- 修复「导出数据」弹层在真机上只显示「取消」、四个选项都看不到的问题：根因是系统 AlertDialog 同时设置长 `setMessage` 与 4 个 `setItems`，小屏 / 大字体下列表区被测量成 0 高。改为自定义 View 逐项铺全宽按钮，选项始终可见可点，并跟随明暗主题配色。
- 新增「明文 JSON · 选择保存位置」：走系统 `ACTION_CREATE_DOCUMENT`，可自选目录与文件名（默认文件名仍为 `账号管理中枢-备份-YYYYMMDD-HHmmss.json`），写入成功后回显路径与凭据数量提示。
- 文档纠正：`README` / `docs/features.md` 中「明文 JSON 不含登录凭据」的旧描述改为「默认携带登录凭据（格式 v2）」，与 v1.0.4 实际行为一致。

## 1.0.4 - 2026-12-06

- 修复「导出数据」无法落文件的问题：新增「明文 JSON（保存到下载目录）」为首选项，直接写入公共 `Download/` 目录（API 29+ 走 MediaStore，无需存储权限），文件名 `账号管理中枢-备份-YYYYMMDD-HHmmss.json`；旧系统回退应用私有外部目录。复制到剪贴板 / 系统分享保留为备选。
- 明文 JSON 默认携带登录凭据：每个账号附带 `token`（accessToken / refreshToken / domain 等完整 TokenBundle），`credentialCount` 记录凭据数，格式版本升至 2——供 checkinhub 自动化运行与跨设备恢复使用。
- 导入侧同步支持凭据恢复：识别到 `token` 字段时随账号一并写回本机加密存储，导入确认弹窗显示恢复的凭据数量。
- 安全提示：导出弹窗与保存成功弹窗均明示「凭据等同账号口令，请勿公开分享」。

## 1.0.3 - 2026-12-05

- 修复：圆角令牌此前被当作像素直接写入（`cornerRadius = radius.toFloat()`），真机上 16px 仅约 5~6dp，「圆角过渡」调参看不到变化；`rounded()` / `glassSurface()` / `glassChip()` 三处统一改为内部按 dp 换算，面板 20 / 卡片 16 / 小卡片 12 / 按键 8dp 全部真实生效。
- 顶栏：移除标题左侧「↗」图标按键，「账号管理中枢」文本直接靠左。
- 总览：未选 checkinhub 时，四个一键按键（运行 / 签到 / 领奖 / 派遣）包进「一键操作」卡片，与下方「积分到期提醒」卡片保持标准间距。
- 导航条：页面 viewport 不再吃导航条 inset，滚动时内容从小白条后方穿过（悬浮），末屏避让由容器 56dp 内距负责。

## 1.0.2 - 2026-12-05

- 新增「checkinhub 异地运行」开关（设置 → 批量风控，持久保存）：已部署 GitHub checkinhub 自动化时打开，总览「一键操作」卡片换成「数据刷新」卡片，本地不再重复提交签到任务；关闭后总览恢复原四键一键卡片（一键运行 / 一键签到 / 一键领奖 / 一键派遣）。
- 总览页数据刷新卡片仅在开启开关后显示；开关开启时设置页的本地运行键同步隐藏（运行中的批次不受影响，可随时停止）。
- 按键加高 28→34dp（触控更舒适）；卡片圆角加大：面板 16→20 / 大卡片 12→16 / 小卡片 10→12（按键圆角 8 不变）。

## 1.0.1 - 2026-12-05

- 新增：导出「明文 JSON」备份（复制剪贴板或系统分享另存），内容为账号元数据（不含登录凭据），可跨设备导入；导入入口自动识别 `wbhub-accounts` v1 格式，按 id 合并并给出新增 / 覆盖清单确认。原「加密备份」保留，但明确提示仅限本机同一次安装恢复（密钥绑定本机 Keystore，换机 / 卸载 / 清数据后不可解密）。
- 变更：总览页「一键操作」卡片替换为「数据刷新」卡片（一键刷新全部已登录账号状态，显示上次更新时间）。
- 变更：批量签到任务入口移至「设置 → 批量风控」：新增「运行签到任务」按键（逐账号「签到 → 领奖 → 派遣」完整流程，串行 + 随机间隔 + 失败即停），含进度条与「停止当前批次」。

## 1.0.0 - 2026-12-05

首个公开发布。

- 功能：账号管理（扫码授权 / 手机号登录 / JSON 导入）、积分余额与有效期分档、每日签到、猫猫旅行派遣与领奖、成长中心任务补做、一键串行批量操作（随机间隔 + 失败即停 + 可取消）。
- 安全：令牌与账号档案 Android Keystore + AES-GCM 本机加密，备份为密文。
- 界面：纯白底 + 玻璃材质，日间 / 夜间 / 跟随系统 / 日出日落四档主题，手势条 edge-to-edge 适配。
