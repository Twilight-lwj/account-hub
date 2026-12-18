# 第三方许可

本项目的 WorkBuddy 成长中心模块参考并重写了 [hzw190/checkinhub](https://github.com/hzw190/checkinhub) 的协议实现：

| 本仓库文件 | 上游文件 | 用途 |
|---|---|---|
| `app/src/main/java/com/wbhub/manager/GrowthClient.kt` | `checkin/workbuddy/tasks.py`、`checkin/workbuddy/client.py` | WorkBuddy 成长中心任务、领奖、抽奖、盲盒、礼包与补签的端点与参数 |

上游项目以 MIT License 发布。按许可证要求，保留其版权声明与许可全文如下。本仓库只移植了协议逻辑（Python → Kotlin 重写），未复制上游源代码文件、未引入其 Python 依赖，也未使用其 GitHub Actions 工作流。v2.0.0 起已移除淘宝闪购幸运星（`LuckyClient.kt`）相关实现，故不再涉及 `checkin/eleme.py`。

---

MIT License

Copyright (c) 2026 hzw190

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

---

上游 `checkinhub` 的部分任务流程另参考了 gdemoni/workbuddy-Auto、LuoSue/TiebaSignIn-1、yu-echo/bilibili-medal-optimized、NeteaseCloudMusicApiEnhanced/NCMAutoDaily 等项目；本仓库未使用贴吧 / B站 / 网易云相关代码，故不受其许可影响。

---

## 字体

「字体 → 墨账字体」内置 Nunito 字体的拉丁 / 数字子集（`app/src/main/assets/fonts/Nunito-Regular.ttf`、`Nunito-Bold.ttf`），由可变字体实例化出 400 / 700 两档静态字重；中文由系统圆体（`sans-serif-rounded`）回退。

- 版权：Copyright 2014 The Nunito Project Authors (https://github.com/googlefonts/nunito)
- 许可：SIL Open Font License, Version 1.1（https://scripts.sil.org/OFL），许可全文见 font 元数据 `name` 表及上述地址；可自由使用、修改与再分发，不得单独出售字体文件。
