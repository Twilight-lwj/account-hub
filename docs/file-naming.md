# 文件命名规范（FILE_NAMING）

> 适用于本仓库的所有目录与文件。新增文件前请先阅读本规范。

## 1. 基本原则

- 全仓库统一使用小写字母，单词间用连字符 `-` 分隔（kebab-case），如 `user-service.js`，不使用下划线或驼峰命名文件名。
- 名称只使用 ASCII 字符：字母、数字、连字符、点、下划线（仅代码内部符号允许）；禁止中文、空格、全角字符。
- 名称应能自解释：见名知内容、见名知用途，避免 `test1.py`、`final_final2.docx`、`新建文件夹` 这类名称。
- 名称不超过 50 个字符，避免在 GitHub 网页界面和部分工具中被截断。

## 2. 各类文件命名规则

| 类型 | 规则 | 示例 |
|---|---|---|
| 源码文件 | 与内部主要类/模块名一致，扩展名小写 | `http_client.py`、`app.component.ts` |
| 配置文件 | 遵循工具生态的固定名称，不擅自改名 | `.gitignore`、`package.json`、`Makefile`、`Dockerfile` |
| 测试文件 | `test_` 前缀或 `_test`/`.test.`/`.spec.` 后缀 | `test_parser.py`、`parser.spec.ts` |
| 文档 | 大写名词 + `.md`，如 `README.md`、`CHANGELOG.md`、`CONTRIBUTING.md`；子文档放 `docs/` 下用 kebab-case | `docs/file-naming.md` |
| 脚本 | 动词开头表明动作 | `build.sh`、`run_tests.sh` |
| 资源/静态文件 | 语义化命名，图片可带尺寸或用途 | `banner-1920x600.png`、`logo-dark.svg` |
| 版本化文件 | 用语义化版本号，不用 `v2_final` | `schema-v1.2.0.json` |
| 数据/日志 | 带日期时用 ISO 格式 `YYYYMMDD` 或 `YYYY-MM-DD` | `backup-20260214.sql` |

## 3. 目录命名

- 目录同样使用 kebab-case，如 `docs/`、`src/`、`scripts/`、`examples/`、`tests/`。
- 一个目录只承载一类内容；超过 15 个文件的目录建议按功能拆子目录。
- 禁止出现空目录（Git 不跟踪空目录，需要占位时用 `.gitkeep`）。

## 4. 禁止事项

- 禁止 `~`、`.bak`、`.old`、`.orig`、`copy` 等备份后缀——历史版本交给 Git 管理。
- 禁止在同一目录内出现仅大小写不同的文件名（跨平台大小写不敏感文件系统会冲突）。
- 禁止文件名中包含个人姓名缩写、日期时间戳以外的身份信息（如 `zhangsan_backup.py`）。
