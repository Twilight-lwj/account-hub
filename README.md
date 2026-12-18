# 账号管理中枢

一个非官方的 Android 本机工具，集中管理 **WorkBuddy** 账号：积分余额与有效期、每日签到、猫猫旅行派遣与领奖，内置带风控的串行批量执行器。界面为墨账设计系统（页面纯白/纯黑、淡灰蓝卡片、墨印靛主色、圆体字）。

> **免责声明**：本项目不是 WorkBuddy 官方产品，与官方无任何关联。所调用的登录 / 状态 / 签到 / 派遣接口来自第三方公开模块使用的非公开端点，随时可能变更或失效；自动签到可能触发平台风控。请自行评估合规风险，本项目仅供个人学习与技术研究使用。

## 当前版本

| 项 | 值 |
|---|---|
| 版本 | **v1.2.2**（versionCode 15） |
| 发布形态 | 纯 Android 原生应用（Kotlin），无网页版与 AppImage |
| 许可证 | 木兰宽松许可证，第 2 版，见仓库根 `LICENSE` |

逐版变更见 [CHANGELOG.md](CHANGELOG.md)；安装包发布见 [Releases](https://github.com/Twilight-lwj/account-hub/releases)（当前 [v1.2.2](https://github.com/Twilight-lwj/account-hub/releases/tag/v1.2.2)）。

## 快速开始

- 从源码构建：`bash build.sh`（探测 JDK / Gradle / Android SDK，临时目录编译 release 签名 APK，拷回 `发行版/`），详见 [docs/packaging.md](docs/packaging.md)
- 界面设计稿（HTML mock）：[docs/ui-preview.html](docs/ui-preview.html)

## 功能

### 总览
- **账号总览卡**：标题右挂「更新于 hh:mm」；有效积分（当前还可用合计）为主视觉，下方进度条 = 有效÷总；底部「总积分：xxx」（全部账号分档总额度合计，含已用 / 过期 / 未用）+「有效占比：x.x%」；状态圆点行（可用 / 异常 / 停用）。
- **快捷操作卡**：四键「全部签到 / 全部领奖 / 全部派遣 / 刷新余额」；运行中在卡片内实时显示状态行 + 进度条 + 百分比，可「停止当前批次」；刷新余额对全部有凭据账号强刷状态。
- **积分到期提醒卡**：按账号列出最近到期日当天**实际到期的积分**与倒计时（≤7 天标红，当天显示「今日到期」），标题右挂笔数与合计。

### 账号
- **账号切换**：横向滚动切换键（圆角矩形 12dp，选中淡底 + 粗字 + 圆点）。
- **账号卡**：账号名 + 状态 pill（正常 / 异常 / 已停用）+ 手动停用开关；异常时显示原因；有效积分主视觉、最近到期（≤7 天红点）、三列 KPI（连续签到 / 今日获得 / 30 天到期）；三操作键按状态分级。
- **积分有效期分档卡**：各档剩余占比进度条（≤7 天红），meta 行「已用 x」+「到期 · 倒计时」。
- **猫猫旅行卡**：独立小卡，右侧状态圆点与文案。
- **添加账号**：**扫码授权** 或 **手机号内置登录**（手机号 + 短信验证码免扫码登录；单号触发风控时需稍后重试或改用扫码）；导入：支持 `all-in-accounts` v1 JSON（剪贴板 / 文件 / 粘贴），按 uid 去重。

### 外观
- **墨账设计系统**：日间纯白底 + 淡灰蓝卡片（`#EEF0F4`），夜间纯黑底 + `#242424` 卡片；墨印靛主色 `#3F49AD` / `#5B68D6`；圆体字。
- **底部 Dock 栏**：三个入口（总览 / 账号 / 设置），49dp 内容区 + 1px 发丝线 + 24dp 自绘图标；顶栏只留标题，支持左右滑动切页。
- **按键四级体系**：主操作（品牌淡底 + 描边）、次操作（白底 + 淡描边）、禁用（中性淡底）、文字链。
- **四档主题**：日间 / 夜间 / 跟随系统 / 日出日落；跟随系统随系统深浅色同步，日出日落按东八区基准自动切换。
- **手势条适配**：edge-to-edge，Dock 栏与页面按 inset 避让。

### 设置
- **外观**：分段控件四档主题；标题右挂当前档位。
- **数据**：列表行入口 —— 导出数据 / 导入本应用备份 / 导入外部账号 / 清空日志。
- **批量风控说明**：串行、随机间隔、跳过已完成（含停用账号）、失败即停的策略说明。
- **关于**：应用名与版本号。
- **登录凭据**：WB 令牌数量与账号列表；令牌用本机 Keystore 加密。
- **导入数据 / 导出数据**：两种可跨设备格式——① 本应用明文 JSON（格式 v2，携带登录凭据，供 checkinhub 自动化与跨设备恢复）；② **All-in 账号格式**（`all-in-accounts` v1，provider `workbuddy`，可直接被 [All-in](https://github.com/xunianooo/All-in)「导入账号」识别）；均可保存到下载目录或自选位置，明文 JSON 另可复制/分享。凭据敏感请勿公开分享。另有加密备份（仅本机同安装可恢复）与外部账号导入。

## 积分有效期口径

积分分档取自 `get-user-resource-summary` 的 `data.CreditGroups`（服务端唯一带档位类型与中文名的接口）：

| 档位 | 说明 | 到期规则 |
| --- | --- | --- |
| 套餐基础 / 赠送 | 每月发放 | 月底清零（无逐笔日期时以此兜底） |
| 加量包 | 单独购买 | 购买后约 1 个月 |
| 平台奖励 | 签到 / 任务 / 活动 | 逐笔到期，取逐笔 `CycleEndTime` 最近日期 |

「积分到期提醒」显示的是**最近到期日当天实际到期的积分**（同日到期的逐笔求和），不是 30 天累计总和。

## 一键批量风控

入口：总览「一键操作」卡片，或「设置 → 批量风控」的一键面板（两者共用同一份实现，运行进度两处同步）。

1. **严格串行**：同一时刻只处理一个账号。
2. **随机间隔**：相邻账号之间等待 3~8 秒的随机时长（SecureRandom），无固定周期。
3. **跳过已完成**：签到前查 `today_checked_in`，派遣前查「今日已派遣 / 旅行中 / 达上限」，领奖前查是否有待领取旅行；不重复请求。
4. **失败即停**：任一账号失败立即中止整批，保留已完成结果，并弹窗提示。
5. **可随时取消**：执行中点「停止当前批次」，当前账号处理完后中止。

不会并发、不做定时轮询、不修改任何客户端指纹。

## 隐私与安全

- WorkBuddy 令牌与账号档案均用 Android Keystore + AES-GCM 加密后存本机，不上传第三方服务器。
- 备份为密文文本，解密密钥只在本机 Keystore；换机 / 清除应用数据后可能无法恢复。
- 项目源码不含任何真实账号、令牌或用户数据。

## 仓库结构

```text
.
├── app/                          # Kotlin 原生 View 工程
│   ├── build.gradle              # 模块配置（包名 / SDK / 版本 / 依赖 / 签名）
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/wbhub/manager/  # 9 个 Kotlin 源文件
│       └── res/                     # 应用名 / 主题 / 图标
├── .github/                      # Issue / PR 模板
├── build.gradle / settings.gradle / gradle.properties  # 工程配置
├── build.sh                      # 一键构建脚本
├── README.md / CHANGELOG.md / LICENSE / SECURITY.md / CONTRIBUTING.md
├── .gitignore
├── docs/
│   ├── file-naming.md            # 文件命名规范
│   ├── privacy-security.md       # 源码隐私与安全规范
│   ├── upload-checklist.md       # 上传清单与推送前自检
│   ├── features.md               # 功能 / 数据口径 / 技术说明
│   ├── packaging.md              # 克隆 → 出包的可复跑步骤
│   ├── third-party-notices.md    # 上游协议与许可声明
│   └── ui-preview.html           # 界面设计稿（HTML mock）
└── tools/
    └── check-version.py          # 版本号一致性校验（发版前跑一次）
```

## 文档索引

- [docs/features.md](docs/features.md) — 功能说明与数据口径
- **UI 设计文档**：独立私有仓库 `Twilight-lwj/Design` → `accounthub.v1/`（设计思路 / 设计规范 / 色彩尺寸 Token / 页面规格，对应本应用 v1.2.2）
- [docs/packaging.md](docs/packaging.md) — 构建步骤、签名密钥与校验
- [docs/third-party-notices.md](docs/third-party-notices.md) — 上游协议来源与许可
- [docs/file-naming.md](docs/file-naming.md) / [docs/privacy-security.md](docs/privacy-security.md) / [docs/upload-checklist.md](docs/upload-checklist.md) — 仓库规范

## 贡献与许可

欢迎 Issue 与 PR，约定见 [CONTRIBUTING.md](CONTRIBUTING.md)。本项目以木兰宽松许可证第 2 版发布，见 [LICENSE](LICENSE)。

## 免责声明

本项目按「现状」提供，不附带任何明示或默示的担保。非公开端点随时可能变更或失效，自动操作存在触发平台风控的可能；使用本项目产生的一切后果由使用者自行承担。
