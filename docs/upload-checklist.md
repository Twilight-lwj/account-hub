# 仓库上传文件清单（UPLOAD_CHECKLIST）

> 每次推送与发布 Release 前对照本清单检查。

## 1. 应当上传的文件

| 文件/目录 | 说明 |
|---|---|
| `README.md` | 必备：项目简介、安装方法、快速上手、联系方式 |
| `LICENSE` | 必备：开源许可证全文 |
| 源码目录 `src/` 或包根 | 仅源码本身 |
| `docs/` | 设计文档、命名规范、隐私规范等 |
| `tests/` | 测试代码与测试数据（虚拟数据） |
| `.gitignore` | 必备，首次提交前就位 |
| `.env.example` | 必备（若有配置）：列出变量名，值全部为占位符 |
| `CHANGELOG.md` | 版本变更记录（可选但推荐） |
| `CONTRIBUTING.md` | 贡献指南（接受 PR 时必备） |
| `package.json` / `requirements.txt` / `go.mod` 等 | 依赖声明文件，只声明不锁本地路径 |
| CI 配置（`.github/workflows/`） | 构建、测试、密钥扫描流水线 |

## 2. 不应当上传的文件

| 类别 | 例子 | 原因 |
|---|---|---|
| 依赖与构建产物 | `node_modules/`、`venv/`、`__pycache__/`、`dist/`、`build/`、`*.class` | 可由依赖声明重建，体积大且污染 diff |
| 密钥与凭证 | `.env`、`*.pem`、`*.key`、`credentials.json`、`service-account.json` | 泄露风险 |
| 本地 IDE/系统文件 | `.idea/`、`.vscode/`、`.DS_Store`、`Thumbs.db` | 个人环境差异，无通用价值 |
| 日志与缓存 | `*.log`、`tmp/`、`cache/`、`.pytest_cache/` | 运行时产生，可能含敏感信息 |
| 备份与临时文件 | `*.bak`、`*.orig`、`*~`、`desktop.ini` | 应由 Git 历史管理 |
| 媒体与二进制大文件 | `*.psd`、`*.mp4`、设计源文件、>50MB 的任意文件 | 应使用 Git LFS 或外部存储；GitHub 单文件上限 100MB |
| 个人数据 | 真实用户数据导出、通讯录、截图（含个人信息）、数据库 dump | 法律与隐私风险 |
| 编译中间产物 | `*.o`、`*.a`、`target/`、`.gradle/` | 可重建 |

## 3. 灰色地带（按判断决定）

- `lock 文件`（`package-lock.json`、`poetry.lock`）：**应用类项目上传**，保证可复现；**发布为库时**可自行决定。
- 大数据集：不直接入库，放 Release 附件、对象存储或 DVC，README 中给出获取方式。
- 图片资源：小图标可入库，海报/相册类走 LFS。

## 4. 每次推送前的自检清单

- [ ] `git status` 无意外出现的未跟踪文件
- [ ] `gitleaks detect` 无告警
- [ ] diff 中无密钥、真实邮箱、本机绝对路径
- [ ] 新增目录/文件命名符合 [FILE_NAMING.md](./FILE_NAMING.md)
- [ ] Release 附件已解包抽查
