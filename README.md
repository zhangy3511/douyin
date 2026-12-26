# 续火常驻 · StreakKeeper（Android + iOS）

把 [douyin-cloud-streak](https://github.com/Yuriz132/douyin-cloud-streak) 的**云端自动续火花**逻辑，做成**手机本机运行**的 App（Android 与 iOS 各一套）：

> 手机不关机、App 不被划掉，App 就会在每天设定的时间，自动在内嵌的抖音网页版私信页里给勾选的好友发续火消息。**同步和发送不要求对方有火花：只要是抖音私信列表里的好友，有没有火花都可以勾选，也可以一键全选。**
> 不需要电脑、不需要服务器、不经过任何第三方后端。

- 开发者：**350_zhangy**
- 版本：1.0.0
- 平台：Android 8.0+（minSdk 26，已构建 APK 并跑通测试） / iOS 17+（Xcode 15+，源码完整，需在 Mac 上生成工程并编译）

## 与云端版、提醒版的区别

| 方案 | 运行位置 | 需要电脑/服务器 | 自动发送 | 说明 |
| --- | --- | --- | --- | --- |
| douyin-cloud-streak | 云端 / Linux + Playwright | 需要 | 是（每日） | 浏览器自动化，适合 24 小时在线的机器 |
| FireKeeper 提醒版（前作） | 手机本地 | 不需要 | 否（半自动） | 本地通知提醒 → 复制文案 → 跳转抖音 → 手动确认 |
| **StreakKeeper 本应用** | **手机本机内嵌 WebView** | **不需要** | **是（每日定时，需 App 常驻）** | 同一份页面自动化脚本在手机里跑，原生负责常驻保活与调度 |

## 截图（Android）

| 首页 | 未登录 | 好友 | 设置 |
| --- | --- | --- | --- |
| ![首页](docs/screenshots/android_home.png) | ![登录提示](docs/screenshots/android_home_login.png) | ![好友](docs/screenshots/android_friends.png) | ![设置](docs/screenshots/android_settings.png) |

更多截图见 `docs/screenshots/`（记录页、设置页更多/底部，以及开启「允许重复发送」后的首页/好友/设置页 `*_repeat.png`）。iOS 版沿用同一套视觉与信息结构（暖白底 `#F7F2EC` + 火焰橙 `#FF6B33`），但本环境没有 macOS，未生成 iOS 截图。

## 工作原理

```
┌──────────────────────────── 手机 App（本机，无后端） ────────────────────────────┐
│  原生 UI（Compose / SwiftUI）                                                    │
│    ├─ 常驻保活：前台服务+唤醒锁（Android） / 后台音频（iOS）                     │
│    ├─ 每日调度：设定时间 + 日期种子随机延迟，当天只自动尝试一次                   │
│    └─ 业务逻辑：登录态、好友选择、逐条 sendTo、日志、通知、本机持久化            │
│  常驻 WebView（桌面 UA，1280×900 视口，置底 0.01 透明度，不接收触摸）             │
│    └─ 打开 https://www.douyin.com/chat                                          │
│         └─ shared/automation.js（同一份脚本，Android/iOS 共用）                  │
│              ├─ collectContacts：滚动虚拟列表提取昵称 / 火花天数 / 头像          │
│              ├─ sendTo：定位会话 → 校验右侧会话头 → 输入 → Enter/发送 → 三重校验  │
│              └─ 风控 / 登录失效 / 重名会话 等安全短路                             │
└──────────────────────────────────────────────────────────────────────────────────┘
```

**自动化引擎（`shared/automation.js`）** 从上游 `core/automation.py` 移植，保留其核心判定：

1. **找对人**：在左侧虚拟会话列表滚动定位（最多 70 轮，每行最多点 2 次避免 `scrollIntoView` 回弹），找不到时退到搜索框输入昵称再点开；点击后校验右侧会话标题确实切换为目标好友，避免错发。
2. **发出去**：写入输入框（`execCommand` 优先）→ 合成 Enter 键，失败时点发送按钮；最多重试 1 次。
3. **三重发送校验**（绝不假成功）：
   - 网络回执：包装 `fetch` / `XMLHttpRequest`，匹配 `/v1/message/send`、`imapi*/message/send`、`/aweme/v1/web/im/message/send` 等路径；`status_code=0` 为成功，`1` 不在会话中、`3` 内容被拦截、`5` 被拉黑/删除；其他视为失败。
   - 输入框被清空。
   - 右侧聊天区出现与文案一致的新气泡。
   - 无回执但「输入框已清空 + 新气泡出现」→ 记弱成功；无回执也无新气泡 → 判定未发出。
4. **安全短路**：出现「操作频繁 / 安全验证 / 验证码…」→ `rateLimited`，立即停止本轮；出现「扫码登录 / 验证码登录 / 登录后查看」或登录二维码容器 → `needLogin`；聊天列表存在多个同名会话 → 拒绝发送；弹窗关闭只用「我知道了 / 知道了 / 稍后再说 / 不再提示」与小关闭按钮，**从不点「确定/确认」**。

**调度与状态**：

- 每日目标时间 = 设置时间 + 以日期为种子的随机延迟（0–15 分钟可调，当天固定、重启不变），避免整点机械发送。
- 当天自动只尝试一次（`lastAutoDate`）；若因「App 未运行 / 登录失效」错过，下次就绪（打开 App、重新登录）会自动补跑。
- 同一好友当天已成功则跳过；可单独为某位好友设置专属文案（≤80 字，留空则从全局文案随机选，优先选与上次不同的模板，支持 `[日期]`、`[时间]` 变量）。
- 好友之间默认随机等待 8–15 秒。单人失败不中断整轮；登录失效或风控才中止。
- 数据（好友、设置、日志、最近一次结果）只存本机；登录 Cookie 只在系统 WebView 内。

**Android 实现**（`android/`，Kotlin + Jetpack Compose）：

- `AppRoot` 最底层放常驻 `WebView`（1280×900dp、`alpha(0.01f)`、不接收触摸），上层是不透明的 Compose 界面；`WebViewCompat.addDocumentStartJavaScript` 在文档开始阶段注入脚本，`@JavascriptInterface` 对象 `SkNative` 回传结果。
- `KeepAliveService`：`specialUse` 类型前台服务 + 常驻通知（含「立即续火」动作）+ `PARTIAL_WAKE_LOCK`，每 15 秒 `resumeTimers()` 并调用 `controller.tick()`；`BootReceiver` 开机/应用更新后拉起。
- 登录：全屏可见 `WebView`（桌面 UA、可缩放、共享 CookieManager），完成后刷新 Cookie 并重载常驻页。

**iOS 实现**（`ios/`，Swift 5 + SwiftUI + WKWebView）：

- `AutomationEngine` 持有常驻 `WKWebView`（1280×900、置底 0.01 透明度），`WKUserScript` 在 `.atDocumentStart` 注入脚本，`WKScriptMessageHandler`（`skBridge`）回传；`ResidentStage` 把它放进视图层级。
- `AudioKeepAlive`：`AVAudioSession.playback` + 循环播放一段极低振幅（约 -84 dB）的 20 Hz WAV，让 App 在锁屏/切后台后继续运行；处理音频中断与路由变化自动恢复。
- `StreakController`（`@MainActor`）与 Android `StreakController` 逻辑一一对应；`JsonStore` 把数据写到 `Application Support/StreakKeeper/*.json`。
- 通知用 `UNUserNotificationCenter`，前台也会显示横幅。

**桥接协议**（两端一致）：

- 原生 → JS：`window.__sk.invoke(id, method, argsJsonString)`
- JS → 原生：结果以 `{ id, ok, data, error }` JSON 字符串回传
  - Android：`window.SkNative.onResult(id, json)`
  - iOS：`window.webkit.messageHandlers.skBridge.postMessage(json)`
- 方法：`collectContacts`、`sendTo`、`sendMessage`、`probe`、`diagnose`、`dismiss`、`reloadChat`、`ping`

## 仓库结构

```
StreakKeeper/
├─ .github/workflows/ios-ipa.yml # 云端 macOS 构建未签名 IPA（无需自己的 Mac）
├─ shared/automation.js          # 唯一源脚本（复制到 Android assets 与 iOS 资源）
├─ tools/
│  ├─ mock_chat.html             # 高仿真抖音私信页（82 会话、搜索兜底、风控、失败注入等）
│  ├─ test_automation.py         # Playwright 引擎测试（20 项）
│  ├─ build_ios_ipa.sh           # macOS 本机 / CI 构建未签名 IPA
│  └─ check_swift_syntax.py      # Swift 语法校验（tree-sitter）
├─ android/                      # Android 工程（AGP 8.7 / Kotlin 2.0 / Compose）
├─ ios/                          # iOS 工程（XcodeGen project.yml + SwiftUI 源码 + README 安装指南）
├─ docs/screenshots/             # Android 界面截图
├─ dist/
│  ├─ StreakKeeper-1.0.0-debug.apk         # 已构建的 Android 调试包（约 16 MB）
│  ├─ StreakKeeper-1.0.0-ios-source.zip    # iOS 源码包
│  └─ StreakKeeper-1.0.0-source.zip        # 全量源码（不含 build 缓存）
└─ README.md
```

## 快速开始 · Android

**直接安装（推荐先试）**

1. 把 `dist/StreakKeeper-1.0.0-debug.apk` 传到手机安装（需允许「安装未知来源应用」）。包名 `com.streakkeeper.app`，debug 签名，仅自用。
2. 打开「续火常驻」→ 允许通知。
3. 首页点「登录抖音」（或「抖音页面」）→ 在内嵌网页里扫码/验证码登录 → 返回点「已完成」。检测到登录态后会提示「抖音登录成功」。
4. 首页点「同步好友」→ 到「好友」页勾选要发送的好友（会列出全部会话好友，不要求有火花；可点「全选」，也可点右侧铅笔设专属文案）。
5. 到「设置」确认发送时间、随机延迟、文案、发送间隔；确认「常驻模式」开启。
6. 建议先点一次「立即续火」用小号验证整条链路；之后每天到点会自动执行，结果写入「记录」并推送通知。

**重复发送（Android 设置页 · 可选）**

- 「设置 → 允许重复发送」默认关闭：当天已续过的好友会被跳过，不会重复发送。
- 开启后，同一天内每次点「立即续火」都会重新发给全部已勾选好友（已续过的也照常发送；首页与好友页会显示「可再次发送」）。自动任务仍保持每天触发一次，需要再发一次时手动点「立即续火」即可。
- 随机延迟、发送间隔、文案轮换与发送校验逻辑不变。频繁重复发送更容易触发抖音风控，建议只在确实需要补发时开启。

**自己构建**

```bash
cd android
# 需要 JDK 17、Android SDK（platform 35 + build-tools）
./gradlew assembleDebug          # 产物：app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # 15 项 Robolectric 单测（逻辑 + 冒烟 + 截图）
```

**保活清单（决定能否锁屏自动续火）**

- 「设置 → 常驻与权限」：通知权限开启；常驻模式开启；点「电池优化白名单」把本 App 设为不优化；点「应用详情」允许自启动/后台运行。
- 保留通知栏「续火常驻运行中」通知；不要把 App 从最近任务里划掉（划掉后常驻 WebView 被销毁，自动任务记为 `not_running`，重新打开 App 会补跑当天）。
- 小米/红米（HyperOS/MIUI）：省电策略设为「无限制」、允许自启动、在最近任务里锁定；OPPO/一加/realme、vivo/iQOO、华为/荣耀同理，在系统管家里允许后台与自启动。
- 手机需保持开机、联网，并关闭针对本 App 的省电/深度睡眠限制。

## 快速开始 · iOS

> 本仓库的 iOS 源码是在 Linux 环境里写的：没有 macOS/Xcode，**未在本地真机编译**（已做全部 Swift 文件的 tree-sitter 语法检查）。iOS 装到真机必须经过签名，完整步骤见 **[ios/README.md](ios/README.md)**；这里给三条路径：

| 路径 | 需要 | 说明 |
| --- | --- | --- |
| **A. Xcode 直连** | 一台 Mac + Xcode 15+ | 打开工程 → 选 Team → 连 iPhone 点 Run；免费 Apple ID 签名 7 天 |
| **B. 云端出 IPA + 自签**（无 Mac） | GitHub 账号 + 一台 Windows/Mac 电脑 | 推上 GitHub → Actions 跑「iOS 未签名 IPA」→ 下载产物 → 用 Sideloadly / 爱思助手 / AltStore 签你的 Apple ID 后安装 |
| **C. TrollStore** | 仅限支持的系统版本 | 直接装未签名 IPA，永久不掉签 |

**路径 A：Xcode 直连**

```bash
cd ios
brew install xcodegen     # 若未安装
xcodegen generate         # 生成 StreakKeeper.xcodeproj
open StreakKeeper.xcodeproj
```

1. 选 `StreakKeeper` target → Signing & Capabilities → 选你的 Team（免费 Apple ID 也可，7 天有效）。
2. 连接 iPhone（iOS 17+），点 ▶ Run；首次运行后在手机「设置 → 通用 → VPN 与设备管理」信任开发者证书（iOS 16+ 如提示还需打开「开发者模式」）。
3. 首次打开允许通知；首页「登录抖音」扫码 → 「已完成」→「同步好友」→ 勾选好友 → 确认「设置」里的时间与常驻模式。
4. 可先点「立即续火」用小号试跑。

**路径 B：没有 Mac，用 GitHub Actions 云端编 IPA**

1. 把本目录推到 GitHub 仓库（**保留 `.github/workflows/ios-ipa.yml`**）。
2. 仓库页面 → Actions → 「iOS 未签名 IPA」→ Run workflow；约 3–6 分钟后在运行记录底部下载 `StreakKeeper-ios-unsigned-ipa`，解压得 `StreakKeeper-1.0.0-unsigned.ipa`。
3. 在 Windows/Mac 上用 **Sideloadly** 或 **爱思助手** 把 IPA 签上你的 Apple ID 并装到 iPhone；装完在手机「设置 → 通用 → VPN 与设备管理」信任证书。7 天到期重新签装即可（数据保留）；用 **AltStore** 可让电脑上的 AltServer 在同 Wi‑Fi 下每 7 天自动续签。
4. 也可在本机（Mac）直接产出同一个 IPA：`bash tools/build_ios_ipa.sh`。

> 免 Mac 构建的细节、截图扫码登录技巧、首次真机设置清单与常见问题，都写在 **[ios/README.md](ios/README.md)** 里。

**iOS 保活说明（与 Android 的差异）**

- iOS 不允许普通 App 长期后台运行。本应用采用**后台音频保活**：开启「常驻模式」后循环播放一段几乎无声的音频（`UIBackgroundModes: audio`），锁屏/切后台后 App 仍存活，常驻 `WKWebView` 与定时调度继续工作。
- 请保持：常驻模式开启；**关闭低电量模式**（低电量模式会暂停后台音频）；不要上滑划掉 App；保持通知权限开启。
- 系统内存紧张时 iOS 仍可能回收后台进程；如遇漏跑，可加一条「快捷指令 → 自动化 → 特定时间 → 打开 App（取消运行前询问）」兜底——回到 App 会自动补跑当天。
- 该保活方式定位为**本机自用/侧载**，不保证通过 App Store 审核。
- 若 Xcode 对 WebKit 代理方法的 `@MainActor` 隔离报错（不同 SDK 版本注解有差异），把 `Engine.swift` / `LoginView.swift` 里对应代理方法标成 `nonisolated` 并跳回主线程即可；工程使用 Swift 5 语言模式。

## 修改自动化脚本

`shared/automation.js` 是唯一源文件，改完复制到两处并跑测试：

```bash
cp shared/automation.js android/app/src/main/assets/automation.js
cp shared/automation.js ios/StreakKeeper/automation.js
python3 tools/test_automation.py     # 需要 playwright 与 chromium
```

## 测试与验证

| 范围 | 结果 | 命令 |
| --- | --- | --- |
| 共享 JS 引擎（Playwright + 本地 mock 私信页） | **20 / 20 通过** | `python3 tools/test_automation.py` |
| Android 单元测试（Robolectric：逻辑 12 + 冒烟 1 + 截图 1） | **14 / 14 通过**，`assembleDebug` 成功 | `cd android && ./gradlew testDebugUnitTest assembleDebug` |
| Android 界面截图（Robolectric 原生图形渲染） | 7 张，已人工核对 | 同上（或 `-Dstreak.shots=<目录>`） |
| iOS Swift 语法（tree-sitter） | 15 个文件全部通过；**本地未编译** | `python3 tools/check_swift_syntax.py` |
| iOS 云端构建 | GitHub Actions 工作流已配置（`.github/workflows/ios-ipa.yml` + `tools/build_ios_ipa.sh`，YAML/脚本语法已校验），首次运行在推上 GitHub 后触发 | Actions → iOS 未签名 IPA → Run workflow |

引擎测试覆盖（20 项）：82 位会话同步（含大量无火花好友）与火花/头像解析、常规发送与回执、连发第二位好友、**无火花好友也能正常定位并发送**、列表里找不到时走搜索并校验会话头、XHR 回执、`status_code=3` 失败判定、HTTP 500 无回执无气泡判失败、有回执无气泡（弱成功）、风控关键词立即停止、同名会话拒绝、未登录同步返回 `needLogin`、发送中途登录失效拦截、`probe` 诊断。

iOS 语法检查（Linux 上可复现）：

```bash
pip install tree_sitter tree_sitter_swift
python3 tools/check_swift_syntax.py        # 15 个 Swift 文件，0 错误
```

真机构建：在 Mac 上执行 `bash tools/build_ios_ipa.sh` 产出未签名 IPA；没有 Mac 时推送到 GitHub 用 Actions（`.github/workflows/ios-ipa.yml`）云端产出。签名安装步骤见 `ios/README.md`。

## 已知限制与风险

- **依赖抖音网页版**：私信页的 DOM class（如 `conversationConversationItemwrapper`）、接口路径或登录方式改版都可能导致同步/发送失败；应用会如实报错（回执校验），不会把没发出的消息记成成功。遇到失败可看「记录」页日志，或用页面的 `diagnose` 方法取诊断信息。
- **登录态会过期**：Cookie 失效后自动任务记为 `login_required` 并推送提醒，重新登录后会自动补跑当天。
- **风控**：出现验证码/操作频繁等提示时立即停止本轮，不自动重试、不绕过验证。发送间隔与随机延迟就是为了降低触发概率，请勿调到过小。
- **常驻不是绝对的**：Android 各厂商 ROM 杀后台策略不同，iOS 低电量模式/内存回收/重启都会中断；手机必须开机且 App 未被强行停止。重启手机后 Android 会由 `BootReceiver` 尝试拉起，iOS 需要手动打开 App。
- **仅限自用**：请只对自己账号的私信好友使用，遵守抖音用户协议；建议先用小号验证。因使用本工具导致的账号风控、限流或消息误发，风险由使用者自负。

## 致谢与许可

- 自动化逻辑移植自 [douyin-cloud-streak](https://github.com/Yuriz132/douyin-cloud-streak)（MIT License，作者 Yuriz132）；本仓库不包含其后端服务。
- 续火常驻 StreakKeeper 1.0.0 · 开发者 **350_zhangy**；Android / iOS 客户端与共享脚本采用 MIT License。
