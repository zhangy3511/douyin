import SwiftUI
import UIKit
import Combine
import UserNotifications

struct SettingsView: View {
    @EnvironmentObject var controller: StreakController
    @State private var confirmReset = false
    @State private var lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
    @State private var notifStatus: UNAuthorizationStatus = .notDetermined

    var body: some View {
        let ui = controller.ui
        let s = ui.settings

        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                Text("设置")
                    .font(.system(size: 22, weight: .bold))
                    .foregroundColor(FK.textMain)
                    .padding(.top, 6)
                Text("自动续火时间、文案与常驻保活")
                    .font(.system(size: 12))
                    .foregroundColor(FK.textSecondary)
                Spacer().frame(height: 12)

                Card { autoCard(s: s) }
                Spacer().frame(height: 12)
                Card { keepAliveCard(ui: ui, s: s) }
                Spacer().frame(height: 12)
                Card { dataCard() }
                Spacer().frame(height: 12)
                Card { aboutCard() }
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 26)
        }
        .background(FK.pageBg)
        .onAppear {
            lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
            refreshNotificationStatus()
        }
        .onReceive(NotificationCenter.default.publisher(for: Notification.Name.NSProcessInfoPowerStateDidChange)) { _ in
            lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
        }
        .alert("重置今日已续标记？", isPresented: $confirmReset) {
            Button("重置", role: .destructive) { controller.clearTodayMarks() }
            Button("取消", role: .cancel) {}
        } message: {
            Text("会把所有好友的「今日已续」状态清空，方便你手动重新发送一次。自动任务今天不会因此重复执行；已发出的消息不会被撤回。")
        }
    }

    // MARK: - 自动续火

    @ViewBuilder
    private func autoCard(s: AppSettings) -> some View {
        Group {
            Text("自动续火")
                .font(.system(size: 14, weight: .bold))
                .foregroundColor(FK.textMain)
            Spacer().frame(height: 6)
            ToggleRow(
                title: "每天自动续火",
                subtitle: s.autoEnabled ? "到点后自动给勾选的好友发送，每日一次" : "已关闭，仅在你点「立即续火」时发送",
                isOn: Binding(get: { s.autoEnabled }, set: { controller.setAutoEnabled($0) })
            )
        }
        SectionDivider()

        // 发送时间
        HStack(alignment: .center, spacing: 0) {
            VStack(alignment: .leading, spacing: 3) {
                Text("发送时间")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(s.autoEnabled ? FK.textMain : FK.textSecondary)
                Text("每天 \(pad(s.hour)):\(pad(s.minute)) 起，随机延迟 \(s.jitterMinutes) 分钟内触发")
                    .font(.system(size: 11))
                    .foregroundColor(FK.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 4)
            StepperControl(
                value: pad(s.hour), width: 72, enabled: s.autoEnabled,
                onMinus: { controller.setTime(hour: (s.hour + 23) % 24, minute: s.minute) },
                onPlus: { controller.setTime(hour: (s.hour + 1) % 24, minute: s.minute) }
            )
            Text(":")
                .font(.system(size: 15, weight: .bold))
                .foregroundColor(FK.textMain)
                .padding(.horizontal, 2)
            StepperControl(
                value: pad(s.minute), width: 72, enabled: s.autoEnabled,
                onMinus: { controller.setTime(hour: s.hour, minute: (s.minute + 50) % 60) },
                onPlus: { controller.setTime(hour: s.hour, minute: (s.minute + 5) % 60) }
            )
        }
        SectionDivider()

        StepperRow(
            title: "随机延迟",
            subtitle: "在设定时间后随机等待 0–\(s.jitterMinutes) 分钟再开始（避免整点机械发送）",
            valueText: "\(s.jitterMinutes) 分钟",
            canMinus: s.jitterMinutes > 0,
            canPlus: s.jitterMinutes < 60,
            onMinus: { controller.setJitter(s.jitterMinutes - 5) },
            onPlus: { controller.setJitter(s.jitterMinutes + 5) }
        )
        SectionDivider()

        Group {
            Text("续火文案")
                .font(.system(size: 14, weight: .bold))
                .foregroundColor(FK.textMain)
            Spacer().frame(height: 3)
            Text("每行一条，每次随机选一条；可用 [日期]、[时间] 作为变量。")
                .font(.system(size: 12))
                .foregroundColor(FK.textSecondary)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
            Spacer().frame(height: 8)
            SoftTextField(
                placeholder: "🔥 续火啦～",
                text: Binding(
                    get: { s.messages.joined(separator: "\n") },
                    set: { controller.setMessages($0.components(separatedBy: "\n")) }
                ),
                singleLine: false,
                minLines: 3,
                maxLines: 6
            )
            Spacer().frame(height: 6)
            Text("预览：\(Planner.buildMessage(templates: Planner.effectiveMessages(s), lastMessage: "", now: Date(), randomIndex: 1))")
                .font(.system(size: 11))
                .foregroundColor(FK.textTertiary)
        }
        SectionDivider()

        Group {
            StepperRow(
                title: "发送间隔（最短）",
                subtitle: "两位好友之间随机等待，当前 \(s.gapMinSeconds)–\(s.gapMaxSeconds) 秒",
                valueText: "\(s.gapMinSeconds) 秒",
                canMinus: s.gapMinSeconds > 2,
                canPlus: s.gapMinSeconds < 60,
                onMinus: { controller.setGap(minSeconds: s.gapMinSeconds - 1, maxSeconds: s.gapMaxSeconds) },
                onPlus: { controller.setGap(minSeconds: s.gapMinSeconds + 1, maxSeconds: max(s.gapMaxSeconds, s.gapMinSeconds + 1)) }
            )
            StepperRow(
                title: "发送间隔（最长）",
                subtitle: "单人发送失败不会中断整轮（登录失效/风控除外）",
                valueText: "\(s.gapMaxSeconds) 秒",
                canMinus: s.gapMaxSeconds > s.gapMinSeconds,
                canPlus: s.gapMaxSeconds < 180,
                onMinus: { controller.setGap(minSeconds: s.gapMinSeconds, maxSeconds: s.gapMaxSeconds - 1) },
                onPlus: { controller.setGap(minSeconds: s.gapMinSeconds, maxSeconds: s.gapMaxSeconds + 1) }
            )
        }
    }

    // MARK: - 常驻与权限

    @ViewBuilder
    private func keepAliveCard(ui: AppUi, s: AppSettings) -> some View {
        Group {
            Text("常驻与权限")
                .font(.system(size: 14, weight: .bold))
                .foregroundColor(FK.textMain)
            Spacer().frame(height: 6)
            ToggleRow(
                title: "常驻模式（后台音频保活）",
                subtitle: "开启后在后台循环播放近乎无声的音频，锁屏/切后台仍会按设定时间自动续火；关闭后仅在 App 处于前台时调度",
                isOn: Binding(get: { s.keepAlive }, set: { controller.setKeepAlive($0) })
            )
        }
        SectionDivider()

        HStack(alignment: .center, spacing: 8) {
            VStack(alignment: .leading, spacing: 3) {
                Text("通知权限")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(FK.textMain)
                Text("用于续火结果与登录失效提醒；\(notifSubtitle)")
                    .font(.system(size: 11))
                    .foregroundColor(FK.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            SmallPillButton(text: notifButtonText, onClick: handleNotificationTap)
        }
        SectionDivider()

        HStack(alignment: .center, spacing: 8) {
            VStack(alignment: .leading, spacing: 3) {
                Text("低电量模式")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(FK.textMain)
                Text("低电量模式会暂停后台音频与定时器，续火前请在控制中心关闭")
                    .font(.system(size: 11))
                    .foregroundColor(FK.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            Pill(text: lowPower ? "已开启" : "未开启", textColor: lowPower ? FK.red : FK.green, background: lowPower ? FK.orangeBg : FK.greenBg)
        }
        SectionDivider()

        HStack(alignment: .center, spacing: 8) {
            VStack(alignment: .leading, spacing: 3) {
                Text("系统设置")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(FK.textMain)
                Text("可在 设置 → 通用 → 后台 App 刷新 中允许本 App；如被系统回收，可配合「快捷指令 → 自动化 → 打开 App」在设定时间唤起补跑")
                    .font(.system(size: 11))
                    .foregroundColor(FK.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            SmallPillButton(text: "去设置", onClick: openSystemSettings)
        }
        Spacer().frame(height: 8)
        Group {
            Text(keepAliveStatusText(ui: ui, s: s))
                .font(.system(size: 12, weight: .medium))
                .foregroundColor(!s.keepAlive || !ui.keepAliveActive ? FK.orangeText : FK.green)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func keepAliveStatusText(ui: AppUi, s: AppSettings) -> String {
        if !s.keepAlive {
            return "当前未开启常驻：请保持常驻模式开启，否则锁屏/退到后台后无法按时续火。"
        }
        if ui.keepAliveActive {
            return "常驻保活运行中：正在后台循环播放近乎无声的音频，请把本 App 留在后台，不要上滑划掉。"
        }
        return "常驻保活尚未运行：请确认已允许音频播放且没有被其他 App 占用音频会话，或重新打开本 App。"
    }

    private var notifButtonText: String {
        switch notifStatus {
        case .authorized, .provisional, .ephemeral: return "已授权"
        case .denied: return "去设置"
        default: return "去开启"
        }
    }

    private var notifSubtitle: String {
        switch notifStatus {
        case .authorized, .provisional, .ephemeral: return "已授权，续火结果会推送通知"
        case .denied: return "已拒绝，结果只在 App 内显示，可去系统设置重新开启"
        default: return "尚未授权"
        }
    }

    private func refreshNotificationStatus() {
        Task {
            notifStatus = await Notifications.shared.authorizationStatus()
        }
    }

    private func handleNotificationTap() {
        Task {
            let status = await Notifications.shared.authorizationStatus()
            if status == .notDetermined {
                _ = await Notifications.shared.requestPermission()
                notifStatus = await Notifications.shared.authorizationStatus()
            } else if status == .denied {
                openSystemSettings()
            } else {
                notifStatus = status
            }
        }
    }

    private func openSystemSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) {
            UIApplication.shared.open(url)
        }
    }

    // MARK: - 数据与关于

    @ViewBuilder
    private func dataCard() -> some View {
        Text("数据与重置")
            .font(.system(size: 14, weight: .bold))
            .foregroundColor(FK.textMain)
        Spacer().frame(height: 4)
        Text("好友、登录态（Cookie）、文案、日志都只保存在这台手机上；App 没有自建服务器，也不会向第三方上传。")
            .font(.system(size: 12))
            .foregroundColor(FK.textSecondary)
            .lineSpacing(3)
            .fixedSize(horizontal: false, vertical: true)
        Spacer().frame(height: 10)
        HStack(spacing: 8) {
            SecondaryButton(text: "重置今日标记", onClick: { confirmReset = true })
            SecondaryButton(text: "清空日志", onClick: { controller.clearLogs() })
        }
    }

    @ViewBuilder
    private func aboutCard() -> some View {
        Text("关于")
            .font(.system(size: 14, weight: .bold))
            .foregroundColor(FK.textMain)
        Spacer().frame(height: 4)
        Text("续火常驻 1.0.0 · 开发者 350_zhangy")
            .font(.system(size: 12))
            .foregroundColor(FK.textSecondary)
        Spacer().frame(height: 2)
        Text("基于 douyin-cloud-streak（MIT，Yuriz132）的页面自动化逻辑移植，不包含其后端服务。")
            .font(.system(size: 11))
            .foregroundColor(FK.textTertiary)
            .lineSpacing(3)
            .fixedSize(horizontal: false, vertical: true)
        Spacer().frame(height: 4)
        Text("本应用通过内嵌 WKWebView 操作抖音网页版私信页，抖音前端改版或风控可能导致发送失败；请用小号先试跑，并遵守平台规则。iOS 的后台音频保活仅用于本机自用，不保证通过 App Store 审核。")
            .font(.system(size: 11))
            .foregroundColor(FK.textTertiary)
            .lineSpacing(3)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func pad(_ n: Int) -> String {
        String(format: "%02d", n)
    }
}

// MARK: - 行内组件

private struct ToggleRow: View {
    let title: String
    let subtitle: String
    @Binding var isOn: Bool

    var body: some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(FK.textMain)
                Text(subtitle)
                    .font(.system(size: 11))
                    .foregroundColor(FK.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            Toggle("", isOn: $isOn)
                .labelsHidden()
                .tint(FK.flame)
        }
    }
}

private struct StepperRow: View {
    let title: String
    let subtitle: String
    let valueText: String
    var width: CGFloat = 104
    let canMinus: Bool
    let canPlus: Bool
    let onMinus: () -> Void
    let onPlus: () -> Void

    var body: some View {
        HStack(alignment: .center, spacing: 8) {
            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(FK.textMain)
                Text(subtitle)
                    .font(.system(size: 11))
                    .foregroundColor(FK.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            StepperControl(value: valueText, width: width, canMinus: canMinus, canPlus: canPlus, onMinus: onMinus, onPlus: onPlus)
        }
    }
}
