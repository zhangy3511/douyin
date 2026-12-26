# iOS 版 · 真机安装与使用指南

iOS 版源码在 `StreakKeeper/`（Swift 5 + SwiftUI + WKWebView，最低 iOS 17）。和安卓不同，iOS 不允许直接安装未签名的 `.ipa`，所以「真机直接用」需要经过 **签名** 这一步。下面三条路径任选其一，装好后用法完全一样。

| 路径 | 需要什么 | 有效期 | 适合谁 |
| --- | --- | --- | --- |
| **A. Xcode 直连安装**（最省事） | 一台 Mac（装 Xcode 15+）、iPhone 数据线 | 免费 Apple ID：7 天；付费开发者账号（$99/年）：1 年 | 有 Mac 或能借到 Mac 的人 |
| **B. 云端出 IPA + 自签**（无 Mac） | GitHub 账号 + 一台 Windows/Mac 电脑（一次性） | 同上；配 AltStore 可每 7 天自动续签 | 没有 Mac 的人 |
| **C. TrollStore 永久签名** | 仅限系统版本在支持范围内的 iPhone | 永久 | 少数系统版本的用户 |

> 免费 Apple ID 的限制：签名 7 天过期、同一账号最多同时签 3 个 App、安装时需要输 Apple ID 密码和双重认证验证码。过期后重新签名/覆盖安装即可，App 内数据（好友、文案、登录态 Cookie）保留。想要 1 年有效期需要 $99/年的 Apple Developer Program。

---

## 路径 A：Xcode 直连安装（有 Mac 推荐）

```bash
cd ios
brew install xcodegen      # 未安装时
xcodegen generate         # 生成 StreakKeeper.xcodeproj
open StreakKeeper.xcodeproj
```

1. Xcode 顶部选 `StreakKeeper` → Signing & Capabilities → 勾选 Automatically manage signing，Team 选你的 Apple ID（Personal Team 也可以，签名 7 天）。
2. iPhone 用数据线连 Mac，解锁并在手机上点「信任此电脑」；Xcode 顶部选择这台 iPhone，点 ▶ Run。
3. 第一次运行后，在 iPhone 上打开 **设置 → 通用 → VPN 与设备管理 → 开发者 App**，点你的 Apple ID → 「信任」。
4. 如果 App 打不开并提示需要开发者模式：**设置 → 隐私与安全性 → 开发者模式** → 打开 → 重启手机（iOS 16+ 侧载常见，重启后生效）。
5. 之后按下面的「真机首次使用」操作。

> 想不连电脑、给别人装：Xcode → Product → Archive → Distribute App → Development（需注册设备 UDID）或 Ad Hoc 导出 `.ipa`，用 Apple Configurator / 爱思助手安装。

## 路径 B：没有 Mac，云端构建 + 自签（推荐没 Mac 的人）

### B1. 让 GitHub 帮你编出 IPA（免费）

1. 在 GitHub 新建一个仓库（公开仓库的 Actions 完全免费；私有仓库会消耗每月免费分钟数，macOS 按 10 倍计费）。
2. 把本项目根目录（`StreakKeeper/`，包含 `.github/`、`ios/`、`tools/`）推上去。用网页上传也行，**注意保留 `.github/workflows/ios-ipa.yml`**：

   ```bash
   cd StreakKeeper
   git init && git add -A && git commit -m "StreakKeeper 1.0.0"
   git branch -M main
   git remote add origin https://github.com/<你的用户名>/StreakKeeper.git
   git push -u origin main
   ```

3. 打开仓库页面 → **Actions** → 左侧「iOS 未签名 IPA」→ 右侧 **Run workflow** → Run。
   约 3–6 分钟后运行完成，在运行记录页底部 **Artifacts** 下载 `StreakKeeper-ios-unsigned-ipa.zip`，解压得到 `StreakKeeper-1.0.0-unsigned.ipa`。
   （也可打标签 `ios-v1.0.0` 推送自动触发。）

> 云端执行的就是 `tools/build_ios_ipa.sh`：XcodeGen 生成工程 → `xcodebuild` 以 Release、arm64、跳过签名方式编译 → 打包 `Payload/StreakKeeper.app` 成 IPA。你若有 Mac，也可以直接在本机跑 `bash tools/build_ios_ipa.sh` 得到同一个 IPA。

### B2. 把 IPA 签上你的 Apple ID 装进 iPhone

选一个顺手的工具（都需要一台电脑，Windows 或 Mac；只有第一次/续签时需要）：

| 工具 | 平台 | 特点 |
| --- | --- | --- |
| **Sideloadly**（sideloadly.io） | Windows / Mac | 最直接：拖入 IPA、填 Apple ID、输入密码和验证码即可安装 |
| **爱思助手** | Windows | 中文界面：工具箱 → IPA 签名 / 我的设备 → 安装已签名 IPA，或直接用「一键签名」 |
| **AltStore**（altstore.io） | Windows / Mac | 装一次后，电脑上的 AltServer 在同一 Wi‑Fi 下会**每 7 天自动续签**，不用反复手动装 |
| **SideStore** | 仅 iPhone（需一次性电脑辅助） | 类似 AltStore，续签在手机上通过本地 VPN 完成 |

以 **Sideloadly** 为例：

1. 电脑装好 iTunes（Windows 需装 Apple 设备驱动，Sideloadly 官网有说明）；iPhone 用数据线连电脑并「信任此电脑」。
2. 打开 Sideloadly，把 `StreakKeeper-1.0.0-unsigned.ipa` 拖进窗口，Apple ID 填你的免费 Apple ID（不要用别人的）。
3. 点 Start，按提示输入 Apple ID 密码和手机收到的双重认证验证码；等待显示 Done。
4. 在 iPhone 上：**设置 → 通用 → VPN 与设备管理 → 开发者 App → 信任**。
5. 若提示需要「开发者模式」（iOS 16+）：**设置 → 隐私与安全性 → 开发者模式 → 打开 → 重启**。
6. 7 天后 App 会提示无法打开：用同样步骤再签一次覆盖安装（数据保留），或改用 AltStore 自动续签。

**关于 TrollStore（路径 C）**：若你的 iPhone 系统版本在 TrollStore 支持列表内（例如 iOS 17.0 及更早的特定版本），可用 TrollStore 直接打开安装未签名 IPA，永久有效、不掉签、无需 Apple ID；系统版本更高的手机不支持，走路径 A/B。

---

## 真机首次使用

装好并打开「续火常驻」后，按顺序做一遍：

1. **允许通知**：首次启动会弹通知授权，选「允许」；没弹的话到「设置 → 常驻与权限 → 通知权限」点「去开启」。
2. **打开常驻模式**：「设置 → 常驻与权限 → 常驻模式（后台音频保活）」保持开启。这是 iOS 版能在锁屏/后台继续工作的关键（App 在后台循环播放极低音量的音频，让系统不挂起进程）。状态应显示「常驻保活运行中」。
3. **登录抖音**：首页点「登录抖音」（或未登录卡片的「去登录」）→ 在弹出的桌面版抖音私信页里登录：
   - 用**另一台设备**的抖音扫一扫扫描屏幕二维码；
   - 只有一台手机时：把二维码**截图**存到相册 → 打开抖音「扫一扫」→ 右下角「相册」→ 选这张截图，即可识别登录（不同版本入口可能略有差异）；
   - 若页面提供手机号/验证码登录，也可直接使用。
   - 登录成功、页面跳转后，再点右上角「已完成」。App 会保存 Cookie 并重载常驻页面。登录态只在你看得见的时候输密码，App 不经过任何中间服务器。
4. **同步好友**：回到首页点「同步好友」，等待几秒，App 会读取抖音私信列表里的全部会话好友与头像（只读、不发送消息）。**不要求对方有火花**：有没有火花都会列出，勾选即可发送，也可点「全选」；可逐个设置专属文案。
5. **设置时间与文案**：「设置」里设每天触发时间、随机延迟（默认 0–15 分钟，当天固定）、全局文案（每行一条，随机或优先换一条不同的）、好友间发送间隔。
6. **小号试跑**：建议先只勾选自己的小号，点首页「立即续火」，在「记录」页看到「全部成功」且对方确实收到消息，再把要续火的好友全选。
7. **锁屏测试**：开启常驻模式后，把 App 退到后台、锁屏等几分钟（可先把时间调到几分钟后），确认到点仍会自动发送、并收到结果通知。

### 让 iOS 尽量不杀它（重要）

- 保持 **常驻模式开启**；**关闭低电量模式**（低电量模式会暂停后台音频与定时器）。设置页会实时显示低电量状态。
- 不要上滑把 App 从多任务里划掉；重启手机后需要手动打开一次 App（iOS 不像安卓能开机自启）。
- 接上电源可以让「低电量模式」自动关闭，夜间充电时最稳。
- 系统内存特别紧张时仍可能回收后台进程。兜底方案：**快捷指令 → 自动化 → 特定时间 → 打开 App（关闭「运行前询问」）**，在设定时间前把 App 唤起；App 回到前台会自动补跑当天未完成的任务（若已过设定时间也会立刻执行）。
- 如果某天没跑成，记录页会写明原因（`App 未运行` / `登录已失效` / `触发风控`）。打开 App 会自动补跑；登录失效则重新扫码后再点「立即续火」即可。

### 已知限制

- 本应用通过内嵌 `WKWebView` 操作**抖音网页版私信页**，抖音前端改版、触发风控/验证码、登录态过期都可能让发送失败——App 会如实报错，不会把没发出的消息记为成功。
- 后台音频保活是自用/侧载方案，**不保证通过 App Store 审核**，也不适合上架分发。
- 免费签名 7 天到期是 Apple 的限制，不是 App 的问题；到期前续签/覆盖安装即可，数据不会丢。

## 常见问题

| 现象 | 处理 |
| --- | --- |
| 点图标提示「无法验证应用」/闪退 | 没有信任开发者证书：设置 → 通用 → VPN 与设备管理 → 信任你的 Apple ID |
| 首次打开白屏或提示「不受信任的开发者」 | 打开开发者模式：设置 → 隐私与安全性 → 开发者模式 → 打开并重启 |
| 7 天后打不开 | 免费签名到期：用 Sideloadly 重新签装覆盖，或用 AltStore 自动续签 |
| 锁屏后没到点续火 | 检查常驻模式是否开启且显示运行中、是否开了低电量模式、App 是否被上滑划掉；配「快捷指令 → 打开 App」兜底 |
| 提示「未检测到抖音登录态」 | 到首页点「登录抖音」重新扫码，等页面跳转后点「已完成」，再点「立即续火」 |
| 提示「触发风控/验证提示」 | 停止本轮，间隔数小时再试；降低频率、避免整点机械发送（保留随机延迟）、只给真正的好友续火 |
| 同步为空 | 确认登录的是要用的抖音账号、私信列表有会话且网络正常；在抖音里手动打开一次私信列表再同步 |
| 登录页二维码扫不出来 | 截图后用抖音扫一扫的「相册」识别；或用另一台设备扫码；注意别把二维码截图发给别人 |
| 云端构建失败 | 看 Actions 日志报错行；若是 Xcode SDK 版本差异（例如 WebKit 代理方法的 `@MainActor` 注解），把 `Engine.swift` / `LoginView.swift` 对应代理方法标成 `nonisolated` 并跳回主线程即可，把日志发给我也可帮你改 |

## 构建与校验

```bash
# 有 Mac：本机生成未签名 IPA（Release / arm64）
bash tools/build_ios_ipa.sh            # 输出 dist/StreakKeeper-1.0.0-unsigned.ipa

# 无 Mac：GitHub Actions 云端构建
# 仓库 Actions → iOS 未签名 IPA → Run workflow（.github/workflows/ios-ipa.yml）

# Swift 语法检查（Linux 可跑，不含类型检查）
pip install tree_sitter tree_sitter_swift
python3 tools/check_swift_syntax.py
```

> 说明：源码在 Linux 沙箱编写，本地没有 macOS/Xcode，因此**未在本地实机编译**；15 个 Swift 文件通过 tree-sitter 语法校验，共享 JS 引擎通过 18 项自动化测试，Android 端 14 项测试通过。iOS 首次编译在 Xcode / GitHub Actions 完成，如遇 SDK 差异按上表处理。
