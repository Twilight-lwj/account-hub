#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""版本号一致性校验。

一个仓库里的版本号分散在「源码常量 / 页面标识 / 文档产物名 / CHANGELOG」多处，
发版时漏同步一处就会出现「本地领先一版、线上还是旧版」的情况。本脚本把这些
位置一次性全查出来：任何一处与真相源（源码版本常量）不一致就报错。

用法：
    python3 tools/check-version.py            # 检查，有不一致则退出码 1
    python3 tools/check-version.py --list     # 只列出检查项，不做校验

真相源（版本号只在这两处定义，其余位置都从它推导）：
    app/build.gradle             versionName / versionCode     ← Android 原生项目
    src/android/build-apk.py     VERSION_NAME / VERSION_CODE   ← 网页 + WebView 壳项目

规则按仓库形态自动选择，同一个脚本放在三个仓库里都能跑。
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

GREEN = "\033[32m"
RED = "\033[31m"
YELLOW = "\033[33m"
DIM = "\033[2m"
RESET = "\033[0m"


def read(path: str) -> str | None:
    p = ROOT / path
    if not p.is_file():
        return None
    return p.read_text(encoding="utf-8", errors="replace")


def grab(text: str, pattern: str) -> list:
    """返回正则抓到的全部值（去重保序），单组模式返回字符串列表。"""
    out, seen = [], set()
    for m in re.findall(pattern, text, re.M):
        v = m if isinstance(m, str) else m[0]
        if v not in seen:
            seen.add(v)
            out.append(v)
    return out


class Report:
    def __init__(self, quiet: bool = False):
        self.rows: list[tuple[str, str, str, str | None]] = []  # ok, where, what, found
        self.quiet = quiet
        self.fail = 0
        self.pass_ = 0

    def add(self, ok: bool, where: str, what: str, found: str | None = None):
        self.rows.append(("ok" if ok else "bad", where, what, found))
        if ok:
            self.pass_ += 1
        else:
            self.fail += 1
        if not self.quiet:
            mark = f"{GREEN}✓{RESET}" if ok else f"{RED}✗{RESET}"
            tail = f"  {DIM}{found}{RESET}" if found else ""
            print(f"  {mark} {where} · {what}{tail}")

    def note(self, text: str):
        if not self.quiet:
            print(f"  {YELLOW}!{RESET} {text}")

    def section(self, title: str):
        if not self.quiet:
            print(f"\n{title}")


def check_value(rep: Report, path: str, what: str, pattern: str, want: str,
                required: bool = True):
    """某文件里 pattern 抓到的每个值都必须等于 want。"""
    text = read(path)
    if text is None:
        if required:
            rep.add(False, path, what, "文件不存在")
        return
    want = str(want)
    found = grab(text, pattern)
    if not found:
        if required:
            rep.add(False, path, what, "未匹配到版本号（格式可能被改过）")
        return
    bad = [v for v in found if v != want]
    if bad:
        rep.add(False, path, what, "发现 " + "、".join(bad) + f"，应为 {want}")
    else:
        rep.add(True, path, what, "" if len(found) == 1 else f"共 {len(found)} 处")


def check_first(rep: Report, path: str, what: str, pattern: str, want: str,
                required: bool = True):
    """只校验文件里第一处匹配（用于 CHANGELOG 这类「最新一条在前」的场景）。"""
    text = read(path)
    if text is None:
        if required:
            rep.add(False, path, what, "文件不存在")
        return
    m = re.search(pattern, text, re.M)
    if not m:
        rep.add(False, path, what, "未匹配到版本号")
        return
    v = m.group(1)
    if v != want:
        rep.add(False, path, what, f"发现 {v}，应为 {want}")
    else:
        rep.add(True, path, what)


def check_release_apk(rep: Report, label: str, version: str):
    """本地 发行版/ 目录里最新一个 APK 的文件名版本应与当前版本一致。"""
    dist = ROOT / "发行版"
    if not dist.is_dir():
        rep.note("发行版/ 目录不存在（未在本地构建过），跳过产物文件名校验")
        return
    # 按版本号数值排序（字符串排序会把 1.2.10 排在 1.2.9 前面）
    def ver_key(p: Path):
        m = re.search(r"发行版([\d.]+)\.apk$", p.name)
        return tuple(int(x) for x in m.group(1).split(".")) if m else (0,)

    apks = sorted(dist.glob("*-发行版*.apk"), key=ver_key)
    if not apks:
        rep.note("发行版/ 内暂无 APK，跳过")
        return
    latest = apks[-1]
    m = re.search(r"发行版([\d.]+)\.apk$", latest.name)
    ok = bool(m) and m.group(1) == version
    rep.add(ok, "发行版/", "最新 APK 文件名",
            latest.name if not ok else latest.name)
    if not ok:
        rep.note(f"最新的 {latest.name} 不是当前版本 {version} 的产物，可能还没重新编译")


def main() -> int:
    ap = argparse.ArgumentParser(description="版本号一致性校验")
    ap.add_argument("--quiet", action="store_true", help="只输出失败项")
    ap.add_argument("--list", action="store_true", help="只列出检查项")
    args = ap.parse_args()

    gradle = read("app/build.gradle")
    build_apk = read("src/android/build-apk.py")

    if gradle is not None:
        flavor = "android"
        name_m = re.search(r"versionName\s+['\"]([\d.]+)['\"]", gradle)
        code_m = re.search(r"versionCode\s+(\d+)", gradle)
        src_desc = "app/build.gradle"
        if not (name_m and code_m):
            print(f"{RED}✗ 无法从 app/build.gradle 解析 versionName / versionCode{RESET}")
            return 1
        version, code = name_m.group(1), int(code_m.group(1))
    elif build_apk is not None:
        flavor = "webview"
        name_m = re.search(r'VERSION_NAME\s*=\s*"([\d.]+)"', build_apk)
        code_m = re.search(r"VERSION_CODE\s*=\s*(\d+)", build_apk)
        src_desc = "src/android/build-apk.py"
        if not (name_m and code_m):
            print(f"{RED}✗ 无法从 src/android/build-apk.py 解析 VERSION_NAME / VERSION_CODE{RESET}")
            return 1
        version, code = name_m.group(1), int(code_m.group(1))
    else:
        print(f"{RED}✗ 找不到版本真相源（app/build.gradle 或 src/android/build-apk.py）{RESET}")
        return 1

    print(f"版本真相源  {src_desc}")
    print(f"  VERSION_NAME  = {version}")
    print(f"  VERSION_CODE  = {code}")

    rep = Report(quiet=args.quiet)

    # ---------- 文档：版本表 / 产物名 / 导出标记 ----------
    rep.section("文档")
    if flavor == "android":
        check_value(rep, "README.md", "版本表",
                    r"^\|\s*版本\s*\|\s*\*\*v([\d.]+)\*\*", version)
        check_value(rep, "docs/features.md", "当前版本行",
                    r"当前版本：\*\*v([\d.]+)", version)
        check_value(rep, "docs/features.md", "versionCode 常量",
                    r"`versionCode (\d+)`", code)
        check_value(rep, "docs/features.md", "versionName 常量",
                    r"`versionName '([\d.]+)'`", version)
        check_value(rep, "docs/features.md", "产物名 versionCode",
                    r"versionCode (\d+)，versionName", code)
        check_value(rep, "docs/features.md", "产物名 versionName",
                    r"versionCode \d+，versionName ([\d.]+)", version)
        check_value(rep, "docs/packaging.md", "versionCode 描述",
                    r"versionCode (\d+) / versionName", code)
        check_value(rep, "docs/packaging.md", "versionName 描述",
                    r"versionCode \d+ / versionName ([\d.]+)", version)
        check_value(rep, "build.sh", "APK 产物文件名", r"发行版([\d.]+)\.apk", version)
    else:
        check_value(rep, "README.md", "版本表",
                    r"^\|\s*版本\s*\|\s*\*\*v([\d.]+)\*\*", version)

    for path in ("README.md", "docs/features.md", "docs/packaging.md"):
        # README 未必写产物名（Android 原生仓库只有版本表），存在才校验
        check_value(rep, path, "APK 产物名", r"发行版([\d.]+)\.apk", version,
                    required=(path != "README.md"))

    check_first(rep, "CHANGELOG.md", "最新条目版本",
                r"^##\s+([\d.]+)", version)

    # ---------- 页面内版本标识 ----------
    # 两种仓库形态：
    #   A 模板 + 构建产物（am）：src/index-template.html 是源码，src/index.html 由它生成，两处都必须带版本
    #   B 页面即源码（pnl）：src/index.html 就是本体；该仓库页面本身不含版本标识，
    #     版本只由构建脚本定义，此时跳过页面校验（不算错误）
    PAGE_PATTERNS = [
        ("<title> 版本", r"<title>[^<]*?v([\d.]+)</title>"),
        ("data-version", r'data-version="([\d.]+)"'),
        ("__ver 导出标记", r"__ver\s*=\s*'v([\d.]+)'"),
    ]
    if flavor == "webview":
        rep.section("页面标识")
        template = read("src/index-template.html")
        page_src = read("src/index.html")
        if template is not None:
            for what, pat in PAGE_PATTERNS:
                check_value(rep, "src/index-template.html", what, pat, version)
            if page_src is None:
                rep.note("src/index.html 未生成（构建产物不入库），跳过产物一致性校验")
            else:
                for what, pat in PAGE_PATTERNS:
                    check_value(rep, "src/index.html", what, pat, version)
        elif page_src is not None:
            if not any(re.search(pat, page_src) for _, pat in PAGE_PATTERNS):
                rep.note("该仓库页面本体不含版本标识（版本只由构建脚本定义），跳过页面校验")
            else:
                for what, pat in PAGE_PATTERNS:
                    check_value(rep, "src/index.html", what, pat, version)
        else:
            rep.note("找不到页面源码（src/index-template.html 或 src/index.html）")

        check_value(rep, "docs/features.md", "导出标记 __ver",
                    r"__ver='v([\d.]+)'", version, required=False)

    # ---------- 独立版本线：只要求内部自洽 ----------
    linux_app = read("src/linux/ledger-app.py")
    linux_sh = read("src/linux/build-linux.sh")
    if linux_app is not None and linux_sh is not None:
        rep.section("独立线（Linux 壳，不随页面版本走，只要求内部自洽）")
        app_ver = grab(linux_app, r'^VERSION\s*=\s*"([\d.]+)"')
        sh_ver = grab(linux_sh, r"^VER=([\d.]+)")
        if app_ver and sh_ver:
            ok = app_ver[0] == sh_ver[0]
            rep.add(ok, "src/linux/", "build-linux.sh VER == ledger-app.py VERSION", sh_ver[0])
            if not ok:
                rep.note(f"启动器写 {app_ver[0]}、构建脚本写 {sh_ver[0]}，"
                         f"会导致产物名与 --version 输出不一致")
        if app_ver and app_ver[0] != version:
            rep.note(f"Linux 壳停在 {app_ver[0]}，页面已是 {version}（已知的独立线，不算错误）")

    # ---------- 本地发行版产物 ----------
    rep.section("发行版产物")
    label_m = re.search(r'LABEL\s*=\s*"([^"]+)"', build_apk or "")
    check_release_apk(rep, label_m.group(1) if label_m else "", version)

    # ---------- 汇总 ----------
    total = rep.pass_ + rep.fail
    print()
    if rep.fail:
        print(f"{RED}✗ {rep.fail} 项不一致{RESET}（共 {total} 项检查）")
        print(f"  {DIM}修正后重跑；网页项目改完模板记得跑构建脚本重新生成产物{RESET}")
        return 1
    print(f"{GREEN}✓ 全部一致{RESET}（共 {total} 项检查）  v{version} / code {code}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
