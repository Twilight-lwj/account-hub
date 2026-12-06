# 账号管理中枢

一个非官方的 Android 本机工具，集中管理 **WorkBuddy** 账号：积分余额与有效期、每日签到、成长中心任务、猫猫旅行派遣与领奖，内置带风控的串行批量执行器。界面为纯白底 + 玻璃质感卡片与按键。

> **免责声明**：本项目不是 WorkBuddy 官方产品，与官方无任何关联。所调用的登录 / 状态 / 签到 / 派遣接口来自第三方公开模块使用的非公开端点，随时可能变更或失效；自动签到可能触发平台风控。请自行评估合规风险，本项目仅供个人学习与技术研究使用。

## 当前版本

| 项 | 值 |
|---|---|
| 版本 | **v1.0.8**（versionCode 9） |
| 发布形态 | 纯 Android 原生应用（Kotlin），无网页版与 AppImage |
| 许可证 | 木兰宽松许可证，第 2 版，见仓库根 `LICENSE` |

逐版变更见 [CHANGELOG.md](CHANGELOG.md)。

## 快速开始

- 从源码构建：`bash build.sh`（探测 JDK / Gradle / Android SDK，临时目录编译 release 签名 APK，拷回 `发行版/`），详见 [docs/packaging.md](docs/packaging.md)
- 界面设计稿（HTML mock）：[docs/ui-preview.html](docs/ui-preview.html)

## 功能

### 总览
- **账号总数**：本机已添加的账号数量。
- **有效积分合计**：所有拉取成功账号的积分余额之和；拉取失败的账号以 `—` 计，不按 0 混入合计。
- **30 天内到期**：未来 30 天会失效的积分合计；「积分到期提醒」按账号列出最近到期日当天**实际到期的积分**（非 30 天累计）与剩余天数（7 天内标红）。
- **一键操作 / 数据刷新**：默认显示四键一键卡片（一键运行「签到 → 领奖 → 派遣」完整流程 / 一键签到 / 一键领奖 / 一键派遣）；在设置页打开「checkinhub 异地运行」后，该卡片换成「数据刷新」（一键刷新全部已登录账号状态，显示上次更新时间），本地不重复提交任务。

### 账号
- 顶部「账号切换」卡片：一行三个账号按键，点哪个看哪个（超过三个自动换行）。
- 显示当前账号：备注名、脱敏 ID、积分余额主视觉、有效期分档与消耗比例条、连续签到 / 今日获得 / 30 天到期、猫猫旅行状态。
- 单账号操作：签到、派遣、领奖、查看今日获得、编辑备注、删除。
- 添加账号：**扫码授权** 或 **手机号内置登录**（手机号 + 短信验证码免扫码登录；单号触发风控时需稍后重试或改用扫码）；导入：支持 `all-in-accounts` v1 JSON（剪贴板 / 文件 / 粘贴），按 uid 去重。

### 成长中心
- 总览页「执行成长任务」补做接任务、逐项领奖、抽奖、盲盒、新手 / 补偿礼包、补签卡与连签兑换。
- 刻意不移植依赖构造遥测事件、或调用自动对话来计数的一类任务（模拟用户行为，风控与条款风险高）。
- 端点属非公开接口，参数随前端版本变化；协议来源见 [docs/third-party-notices.md](docs/third-party-notices.md)。

### 外观
- **纯白底 + 玻璃材质**：所有页面底色为纯白，只有卡片与按键使用玻璃材质（半透明渐变面 + 发丝描边 + 柔和投影 + 磨砂）。
- **按键统一磨砂灰**：全站按键同一套灰渐变；「当前选中」只用更深一档灰 + 加粗区分。
- **顶栏**：半透明玻璃条，右侧为 iOS 风格分段控件（总览 / 账号 / 设置），选中项为白色药丸。
- **四档主题**：日间 / 夜间 / 跟随系统 / 日出日落；跟随系统随系统深浅色同步，日出日落按东八区基准自动切换。
- **手势条适配**：edge-to-edge，内容延伸到导航条后方，底部按 inset 避让。

### 设置
- **登录凭据**：WB 令牌数量与账号列表；令牌用本机 Keystore 加密。
- **导入数据 / 导出数据**：两种可跨设备格式——① 本应用明文 JSON（格式 v2，携带登录凭据，供 checkinhub 自动化与跨设备恢复）；② **All-in 账号格式**（`all-in-accounts` v1，provider `workbuddy`，可直接被 [All-in](https://github.com/xunianooo/All-in)「导入账号」识别）；均可保存到下载目录或自选位置，明文 JSON 另可复制/分享。凭据敏感请勿公开分享。另有加密备份（仅本机同安装可恢复）与外部账号导入。
- **checkinhub 异地运行开关**：已部署 GitHub checkinhub 自动化时打开，避免本地重复提交；总览一键卡片随之切换。
- **运行签到任务 / 一键操作**：批量风控卡内含一键面板（与总览共用），带进度条与「停止当前批次」。
- **批量风控说明**：串行、随机间隔、跳过已完成、失败即停的策略说明。

## 积分有效期口径

积分分档取自 `get-user-resource-summary` 的 `data.CreditGroups`（服务端唯一带档位类型与中文名的接口）：

| 档位 | 说明 | 到期规则 |
| --- | --- | --- |
| 套餐基础 / 赠送 | 每月发放 | 月底清零（无逐笔日期时以此兜底） |
| 加量包 | 单独购买 | 购买后约 1 个月 |
| 平台奖励 | 签到 / 任务 / 活动 | 逐笔到期，取逐笔 `CycleEndTime` 最近日期 |

「积分到期提醒」显示的是**最近到期日当天实际到期的积分**（同日到期的逐笔求和），不是 30 天累计总和。

## 一键批量风控

入口：总览「一键操作」卡片，或「设置 → 批量风控」的一键面板（两者共用）。若已打开「checkinhub 异地运行」开关，总览入口被「数据刷新」替代，本地不重复提交。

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
- [docs/packaging.md](docs/packaging.md) — 构建步骤、签名密钥与校验
- [docs/third-party-notices.md](docs/third-party-notices.md) — 上游协议来源与许可
- [docs/file-naming.md](docs/file-naming.md) / [docs/privacy-security.md](docs/privacy-security.md) / [docs/upload-checklist.md](docs/upload-checklist.md) — 仓库规范

## 贡献与许可

欢迎 Issue 与 PR，约定见 [CONTRIBUTING.md](CONTRIBUTING.md)。本项目以木兰宽松许可证第 2 版发布，见 [LICENSE](LICENSE)。

## 免责声明

本项目按「现状」提供，不附带任何明示或默示的担保。非公开端点随时可能变更或失效，自动操作存在触发平台风控的可能；使用本项目产生的一切后果由使用者自行承担。
