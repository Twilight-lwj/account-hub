#!/usr/bin/env bash
# 账号管理中枢 构建脚本（release 签名）
# 用法：bash build.sh
# 说明：本机 Gradle 在同一工程目录二次运行会卡住，故每次复制到一个全新临时目录构建，
#      再把 APK 拷回项目 发行版/ 目录。使用 密钥/ 下的独立 release 密钥签名。
# 密钥不入库：构建机本地 密钥/（或 WBHUB_KS_DIR）需放好 wbhub-release.jks 与 keystore.pass，
# 可从私有仓库 Twilight-lwj/keys 的 account-hub/ 取回；末尾校验证书指纹前缀 WBHUB_CERT_SHA。
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
DIST="${WBHUB_DIST:-$PROJ/发行版}"
APK_NAME="账号管理中枢-发行版1.3.3.apk"

JDK="${JAVA_HOME:-}"
if [ -z "$JDK" ]; then
  for d in "$HOME"/android-tools/jdk-*; do
    if [ -x "$d/bin/java" ]; then JDK="$d"; break; fi
  done
fi
if [ -z "$JDK" ] && command -v java >/dev/null 2>&1; then
  JDK="$(cd "$(dirname "$(command -v java)")/.." && pwd)"
fi
if [ -z "$JDK" ] || [ ! -x "$JDK/bin/java" ]; then
  echo "未找到 JDK 17：请设置 JAVA_HOME 指向 JDK 17 目录" >&2; exit 1
fi

GRADLE_BIN="${GRADLE_BIN:-}"
if [ -z "$GRADLE_BIN" ] && command -v gradle >/dev/null 2>&1; then
  GRADLE_BIN="$(command -v gradle)"
fi
if [ -z "$GRADLE_BIN" ]; then
  GRADLE_BIN="$(find "$HOME/.gradle/wrapper/dists" -type f -path '*/gradle-*/bin/gradle' 2>/dev/null | sort -V | tail -1)"
fi
if [ -z "$GRADLE_BIN" ] || [ ! -x "$GRADLE_BIN" ]; then
  echo "未找到 Gradle：请设置 GRADLE_BIN，或把 gradle 加入 PATH，或用 wrapper 下载一次" >&2; exit 1
fi

SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_DIR" ]; then
  for d in "$HOME"/android-tools/android-sdk "$HOME"/Android/Sdk "$HOME"/.android/sdk "$HOME"/WorkBuddy/*/tools/android-sdk; do
    if [ -d "$d/platforms/android-34" ]; then SDK_DIR="$d"; break; fi
  done
fi
if [ -z "$SDK_DIR" ] || [ ! -d "$SDK_DIR/platforms/android-34" ]; then
  echo "未找到 Android SDK 34：请设置 ANDROID_HOME 指向含 platforms/android-34 的 SDK 目录" >&2; exit 1
fi

KS_DIR="${WBHUB_KS_DIR:-$PROJ/密钥}"
if [ ! -f "$KS_DIR/wbhub-release.jks" ]; then
  echo "未找到 release 签名密钥：$KS_DIR/wbhub-release.jks（可用 WBHUB_KS_DIR 指定密钥目录）" >&2; exit 1
fi

BUILD="$(mktemp -d /tmp/wbhub-build-XXXXXX)"
echo "构建目录：$BUILD"
cp -r "$PROJ/app" "$PROJ/build.gradle" "$PROJ/settings.gradle" "$PROJ/gradle.properties" "$BUILD/"
cp -r "$KS_DIR" "$BUILD/密钥"
cat > "$BUILD/local.properties" <<EOF
sdk.dir=$SDK_DIR
EOF

export JAVA_HOME="$JDK"
# 注入 agent：规避环境沙箱对 utimensat 的 EPERM 拦截（AGP COPY_ATTRIBUTES 复制时间戳）
# 通过 GRADLE_OPTS 传递，仅影响 Gradle 启动 JVM；Gradle fork 的 daemon 用 -Dorg.gradle.jvmargs 传递
cd "$BUILD"
AGENT_JAR="${WBHUB_AGENT_JAR:-$PROJ/工具/utimes-patch-agent.jar}"
AGENT_OPTS=""
[ -f "$AGENT_JAR" ] && AGENT_OPTS="-javaagent:$AGENT_JAR"
GRADLE_OPTS="$AGENT_OPTS" "$GRADLE_BIN" --no-daemon -Dorg.gradle.jvmargs="-Xmx2048m -Dfile.encoding=UTF-8 $AGENT_OPTS" assembleRelease

mkdir -p "$DIST"
cp "$BUILD/app/build/outputs/apk/release/app-release.apk" "$DIST/$APK_NAME"
echo "=== 产物 ==="
ls -la "$DIST/$APK_NAME"
sha256sum "$DIST/$APK_NAME"
echo "=== 签名证书 ==="
EXPECT_CERT_SHA="${WBHUB_CERT_SHA:-ad9d2205}"
CERT_FP="$("$JDK/bin/keytool" -list -v -keystore "$KS_DIR/wbhub-release.jks" \
  -storepass "$(cat "$KS_DIR/keystore.pass")" -alias wbhub 2>/dev/null \
  | grep -i 'SHA256:' | head -1 | sed 's/.*SHA256: *//' | tr -d ': ' | tr 'A-F' 'a-f')"
echo "SHA-256 指纹：$CERT_FP"
case "$CERT_FP" in
  "$EXPECT_CERT_SHA"*) echo "指纹前缀 $EXPECT_CERT_SHA 匹配" ;;
  *) echo "签名证书指纹不符：期望前缀 $EXPECT_CERT_SHA，实际 $CERT_FP" >&2; exit 1 ;;
esac
echo "构建完成。临时目录：$BUILD（可手动删除）"
