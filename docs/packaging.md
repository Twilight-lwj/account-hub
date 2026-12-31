# 打包说明 · 账号管理

本文件说明：**从一个干净的克隆出发，如何构建出可安装的 APK**，以及工具链、签名、版本号怎么管。
仓库只保存构建输入与脚本；APK 与源码归档落在仓库根的 `发行版/`，`*.apk`、`发行版/` 均在 `.gitignore` 内，不入库。

**仓库内没有任何 APK。** APK 由 `app/` 下的 Kotlin 源码、清单与资源现场编译，`classes.dex` 与 `resources.arsc` 全部由本工程生成，不复用外部二进制外壳。本项目是 Kotlin 原生 View 应用，没有内嵌 HTML 页，也没有 AppImage。

---

## 一、产物与前置条件

| 产物 | 文件名 | 位置 | 生成者 |
|---|---|---|---|
| 安卓包 | `发行版/账号管理-发行版1.4.1.apk` | 本地构建产物 | `build.sh` → Gradle `assembleRelease`（独立 release 密钥签名） |

| 依赖 | 用途 | 版本要求 | 探测 / 指定方式 |
|---|---|---|---|
| JDK | Kotlin / Java 编译 | **17** | `JAVA_HOME`，否则探测 `~/android-tools/jdk-*`，再用 PATH 里的 `java` |
| Gradle | 构建工具 | **9.3.1** | `GRADLE_BIN`，否则用 PATH 里的 `gradle`，再扫描 `~/.gradle/wrapper/dists/` 下已缓存的 gradle |
| Android SDK Platform | `android.jar`（compileSdk 34） | **API 34** | `ANDROID_HOME` / `ANDROID_SDK_ROOT`，否则探测 `~/android-tools/android-sdk`、`~/Android/Sdk`、`~/.android/sdk`、`~/WorkBuddy/*/tools/android-sdk` |
| Android SDK Build-Tools | `aapt2` / `d8` / `zipalign` 等 | **36.0.0** | 位于上述 SDK 的 `build-tools/36.0.0/`，由 AGP 自动调用 |
| 网络 | 首次解析 Gradle 插件与依赖 | 可访问 Maven 仓库 | 首次构建需联网；`--offline` 会因缺插件元数据失败 |

> `build.sh` 不含任何写死的本机路径，全部通过环境变量或通用位置探测。若探测不到，按报错提示设置对应环境变量即可。

## 二、构建输入清单（缺一不可）

| 输入 | 位置 | 说明 |
|---|---|---|
| Kotlin 源码 | `app/src/main/java/com/wbhub/manager/` | 9 个文件：MainActivity / OAuthClient / PhoneLoginClient / BatchRunner / GrowthClient / Models / SecureStore / AccountImporter / Theme |
| Android 清单 | `app/src/main/AndroidManifest.xml` | 包名 `com.wbhub.manager`、网络权限、启动 Activity |
| Android 资源 | `app/src/main/res/` | 应用名、主题、五密度图标与自适应图标 |
| 模块配置 | `app/build.gradle` | namespace / applicationId / minSdk 24 / targetSdk 34 / versionCode 33 / versionName 1.4.1 / 依赖 |
| 工程配置 | `build.gradle` / `settings.gradle` / `gradle.properties` | AGP 8.13.1、Kotlin 2.2.21、Gradle 特性开关 |
| 构建脚本 | `build.sh` | 临时目录编译 → 拷回 `发行版/` → 打印 SHA256 |

## 三、签名密钥

**已使用本项目独立生成的 release 密钥签名**，不沿用 Android Debug 签名，也不沿用任何其它仓库的签名。

> **2026-12-25 安全轮换**：旧签名密钥曾随公开仓库泄露，已更换为全新密钥（新证书见下表）。旧证书（前缀 `719225a7`）作废；**旧版用户须先导出数据备份、卸载旧版，再安装本版**（签名不同，无法覆盖安装）。

| 项 | 值 |
|---|---|
| 密钥库 | `密钥/wbhub-release.jks`（PKCS12，RSA 3072，有效期 10000 天）；可用 `WBHUB_KS_DIR` 指定仓库外的密钥目录 |
| 别名 | `wbhub` |
| 证书 DN | `CN=Wbhub Release, OU=AccountHub, O=Wbhub, C=CN` |
| 证书 SHA-256 | `ad9d2205f12409e0f051870babe6cf375dc931580a2cd27f6f521270c0a7d2ba`（前缀 `ad9d2205`） |
| 口令 | 本地 `密钥/keystore.pass`，不写进脚本 |

- **密钥不入库**：`密钥/`、`*.jks`、`*.keystore`、`keystore.pass` 均在 `.gitignore` 内。密钥与口令只保存在私有仓库 `Twilight-lwj/keys` 的 `account-hub/` 目录和构建机本地 `密钥/`；克隆公开仓库后需从私有 keys 仓库取回密钥（或用 `WBHUB_KS_DIR` 指向密钥目录）再构建。
- `app/build.gradle` 的 `signingConfigs.release` 在密钥与口令文件都存在时启用，`buildTypes.release` 应用该签名；`build.sh` 会先把 `密钥/` 复制进临时构建目录，并在末尾校验密钥库证书 SHA-256 前缀（`WBHUB_CERT_SHA`，默认 `ad9d2205`），不符直接失败。
- **证书一旦发布就不要更换**：换钥等于换血统，已装机用户只能卸载重装（本地数据请先导出备份）。升级前用 `apksigner verify --print-certs` 核对指纹前缀 `ad9d2205`。
- 仓库源码与文档不写任何真实账号、令牌或凭据。

生成命令（仅**首次建钥或安全轮换**时执行；轮换后需同步更新私有 keys 仓库与本文件的指纹）：

```bash
cd account-hub
mkdir -p 密钥 && chmod 700 密钥
keytool -genkeypair \
  -keystore 密钥/wbhub-release.jks -storetype PKCS12 \
  -alias wbhub -keyalg RSA -keysize 3072 -validity 10000 \
  -dname "CN=Wbhub Release, OU=AccountHub, O=Wbhub, C=CN"
printf '%s' '你的口令' > 密钥/keystore.pass && chmod 600 密钥/keystore.pass
```

## 四、构建步骤（顺序不可颠倒）

```bash
cd account-hub

# 一键构建：探测工具链 → 复制工程+密钥到全新临时目录 → assembleRelease → 拷回 发行版/
bash build.sh
#    产出 发行版/账号管理-发行版1.4.1.apk，并在末尾打印 SHA256
```

`build.sh` 每次复制工程到 `mktemp -d` 的全新目录再构建，是为了规避本机 Gradle 在同一工程目录二次运行会卡住的问题；构建完成后临时目录保留在 `/tmp/wbhub-build-*`，可手动删除。

如果需要手动构建（例如验证环境问题）：

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
cat > local.properties <<EOF
sdk.dir=$ANDROID_HOME
EOF
/path/to/gradle --no-daemon assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
# 注意：手动构建需先把 密钥/ 放在工程根，且 local.properties 指向 SDK
```

> 首次构建必须联网解析 AGP / Kotlin 插件元数据；`--offline` 会报 `Plugin [id: 'com.android.application', version: '8.13.1', apply: false] was not found`。联网解析过一次后，后续可离线。

## 五、构建后校验

```bash
cd account-hub
sha256sum 发行版/*.apk 发行版/*.zip
apksigner verify --print-certs 发行版/账号管理-发行版1.4.1.apk | head -8
aapt dump badging 发行版/账号管理-发行版1.4.1.apk | head -3
```

## 六、版本号同步点

版本号在 `app/build.gradle` 的 `versionName` / `versionCode` 定义，其余位置必须与之相同：

| 位置 | 字段 |
|---|---|
| `app/build.gradle` | `versionName`、`versionCode`（每次发布 +1） |
| `build.sh` | `APK_NAME` 里的产物版本 |
| `README.md` | 当前版本表 |
| `docs/features.md` | 当前版本行、产物名、`versionCode` / `versionName` 常量 |
| `docs/packaging.md` | 产物名、模块配置行 |
| `CHANGELOG.md` | 最新一条 |

发版前跑一次版本一致性校验（`tools/check-version.py`），上表任一位置与 `versionName` 不一致即退出码 1：

```bash
python3 tools/check-version.py
```
