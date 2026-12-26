import SwiftUI
import Combine

struct HomeView: View {
    @EnvironmentObject var controller: StreakController
    let onOpenLogin: () -> Void
    let onGoFriends: () -> Void

    @State private var now = Date()
    private let clock = Timer.publish(every: 10, on: .main, in: .common).autoconnect()

    var body: some View {
        let ui = controller.ui
        let done = ui.friends.filter { $0.selected && Planner.isDoneToday($0, now: now) }.count
        let total = ui.selectedCount
        let progress = total == 0 ? 0 : CGFloat(done) / CGFloat(total)
        let busy = ui.running || ui.syncing

        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                // 顶部日期 + 品牌
                HStack {
                    Text(DateText.header(now))
                        .font(.system(size: 13, weight: .medium))
                        .foregroundColor(FK.textSecondary)
                    Spacer()
                    Pill(text: "本机自动化 · 350_zhangy", textColor: FK.textSecondary, background: FK.cardBg)
                }
                .padding(.top, 6)

                Spacer().frame(height: 10)

                heroCard(ui: ui, done: done, total: total, progress: progress)

                Spacer().frame(height: 14)

                if !ui.loggedIn || ui.loginNeeded {
                    loginCard(ui: ui)
                        .padding(.bottom, 12)
                }

                // 主要操作
                Card {
                    PrimaryAction(
                        text: busy ? (ui.running ? (ui.runningLabel.isEmpty ? "正在续火…" : ui.runningLabel) : "正在同步好友…") : "立即续火",
                        enabled: !busy && ui.engineAttached,
                        icon: "flame.fill",
                        onClick: { controller.launchRun(manual: true) }
                    )
                    Spacer().frame(height: 10)
                    HStack(spacing: 10) {
                        SecondaryButton(
                            text: "同步好友",
                            icon: "arrow.triangle.2.circlepath",
                            enabled: !busy && ui.engineAttached,
                            onClick: { controller.launchSync() }
                        )
                        SecondaryButton(
                            text: ui.loggedIn ? "抖音页面" : "登录抖音",
                            icon: "person.crop.circle",
                            enabled: !busy,
                            onClick: onOpenLogin
                        )
                    }
                    Spacer().frame(height: 8)
                    Text("不勾选好友时不会发送。到点后按「设置」里的时间自动续火，每条间隔几秒，模拟真人节奏。")
                        .font(.system(size: 11))
                        .foregroundColor(FK.textTertiary)
                        .lineSpacing(3)
                        .fixedSize(horizontal: false, vertical: true)
                }

                Spacer().frame(height: 12)

                if let run = ui.lastRun {
                    LastRunCard(run: run, onGoFriends: onGoFriends)
                    Spacer().frame(height: 12)
                }

                if !ui.settings.keepAlive {
                    Card(padding: 14) {
                        HStack(alignment: .top, spacing: 8) {
                            Image(systemName: "exclamationmark.triangle")
                                .foregroundColor(FK.orangeText)
                                .font(.system(size: 16, weight: .semibold))
                            Text("常驻模式未开启：锁屏或切到后台后 iOS 会挂起 App，可能无法按时续火。到「设置 → 常驻与权限」打开。")
                                .font(.system(size: 12))
                                .foregroundColor(FK.textSecondary)
                                .lineSpacing(3)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    .padding(.bottom, 12)
                }

                Card {
                    Text("保持自动续火的 3 件事")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(FK.textMain)
                    Spacer().frame(height: 8)
                    TipRow(no: "1", text: "保持「常驻模式」开启：App 会在后台循环播放近乎无声的音频，锁屏 / 切后台后仍能运行")
                    TipRow(no: "2", text: "允许通知；低电量模式会暂停后台音频，请把本 App 加入低电量模式排除或保持充电")
                    TipRow(no: "3", text: "不要上滑划掉 App；系统内存紧张时 iOS 仍可能回收后台进程，可配合「快捷指令 → 自动化 → 打开 App」在设定时间唤起补跑")
                    Spacer().frame(height: 4)
                    Text("原理：App 在内嵌 WKWebView 里打开抖音网页版私信页，到点自动完成「打开会话 → 输入文案 → 发送 → 校验回执」。所有数据仅存本机，不经过第三方服务器。")
                        .font(.system(size: 11))
                        .foregroundColor(FK.textTertiary)
                        .lineSpacing(3)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 26)
        }
        .background(FK.pageBg)
        .onReceive(clock) { now = $0 }
    }

    // MARK: - 英雄卡

    @ViewBuilder
    private func heroCard(ui: AppUi, done: Int, total: Int, progress: CGFloat) -> some View {
        let keepText: String
        if ui.settings.keepAlive && ui.keepAliveActive {
            keepText = "常驻运行中"
        } else if ui.settings.keepAlive {
            keepText = "常驻启动中"
        } else {
            keepText = "未开启常驻"
        }
        let title: String = {
            if ui.running { return ui.runningLabel.isEmpty ? "正在续火…" : ui.runningLabel }
            if ui.syncing { return "正在同步好友…" }
            if !ui.engineAttached { return "等待页面就绪…" }
            if !ui.settings.autoEnabled { return "自动续火已关闭" }
            if !ui.loggedIn || ui.loginNeeded { return "登录已失效，需要重新登录" }
            if total == 0 { return "还没有勾选要给谁续火" }
            if done >= total { return "今天的火花全部点亮 🔥" }
            return "还有 \(total - done) 位好友等今天点亮"
        }()

        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("续火常驻")
                        .font(.system(size: 23, weight: .bold))
                        .foregroundColor(.white)
                    Text(Planner.nextRunText(ui.settings, now: now))
                        .font(.system(size: 13))
                        .foregroundColor(.white.opacity(0.92))
                }
                Spacer(minLength: 8)
                Pill(text: keepText, textColor: FK.flame, background: .white)
            }
            Spacer().frame(height: 18)
            HStack(alignment: .center, spacing: 16) {
                ProgressRing(progress: progress, lineWidth: 8) {
                    VStack(spacing: 1) {
                        Text(ui.running ? "…" : "\(done)/\(total)")
                            .font(.system(size: 22, weight: .bold))
                            .foregroundColor(.white)
                        Text("今日已续")
                            .font(.system(size: 11))
                            .foregroundColor(.white.opacity(0.86))
                    }
                }
                .frame(width: 98, height: 98)

                VStack(alignment: .leading, spacing: 0) {
                    Text(title)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer().frame(height: 6)
                    Text("已勾选 \(total) 位 · 火花好友 \(ui.selectedStreakFriends) 位")
                        .font(.system(size: 12))
                        .foregroundColor(.white.opacity(0.9))
                    Spacer().frame(height: 4)
                    Text(ui.settings.autoEnabled ? "锁屏后也会在设定时间自动执行" : "可在「设置」中重新开启自动续火")
                        .font(.system(size: 11))
                        .foregroundColor(.white.opacity(0.8))
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(FK.hero)
        .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
    }

    // MARK: - 登录提示

    @ViewBuilder
    private func loginCard(ui: AppUi) -> some View {
        Card(padding: 14) {
            HStack(spacing: 8) {
                Image(systemName: "exclamationmark.circle")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundColor(FK.red)
                VStack(alignment: .leading, spacing: 2) {
                    Text(ui.loggedIn ? "抖音页面要求重新验证" : "还没登录抖音")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(FK.textMain)
                    Text("点右侧按钮，在内嵌网页里扫码登录（登录态只保存在本机）")
                        .font(.system(size: 12))
                        .foregroundColor(FK.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 6)
                SmallPillButton(text: "去登录", onClick: onOpenLogin)
            }
        }
    }
}

// MARK: - 最近一次结果

private struct LastRunCard: View {
    let run: RunSummary
    let onGoFriends: () -> Void

    var body: some View {
        let good = Planner.statusIsGood(run.status)
        Card {
            HStack(spacing: 8) {
                Text("最近一次续火")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(FK.textMain)
                Pill(
                    text: Planner.statusLabel(run.status),
                    textColor: good ? FK.green : FK.orangeText,
                    background: good ? FK.greenBg : FK.orangeBg
                )
                Spacer(minLength: 4)
                Text((run.kind == "auto" ? "自动" : "手动") + " · " + Planner.formatClock(run.finishedAt))
                    .font(.system(size: 12))
                    .foregroundColor(FK.textTertiary)
            }
            Spacer().frame(height: 8)
            Text(Planner.summaryLine(run))
                .font(.system(size: 13, weight: .medium))
                .foregroundColor(FK.textMain)
                .fixedSize(horizontal: false, vertical: true)
            if !run.note.isEmpty {
                Spacer().frame(height: 4)
                Text(run.note)
                    .font(.system(size: 12))
                    .foregroundColor(FK.textSecondary)
                    .lineSpacing(2)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if !run.okNames.isEmpty {
                Spacer().frame(height: 6)
                HStack(alignment: .top, spacing: 5) {
                    Image(systemName: "checkmark.circle")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(FK.green)
                    Text(run.okNames.joined(separator: "、"))
                        .font(.system(size: 12))
                        .foregroundColor(FK.textSecondary)
                        .lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            if !run.failed.isEmpty {
                Spacer().frame(height: 6)
                ForEach(Array(run.failed.prefix(3).indices), id: \.self) { idx in
                    HStack(alignment: .top, spacing: 5) {
                        Image(systemName: "exclamationmark.circle")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(FK.red)
                        Text(run.failed[idx])
                            .font(.system(size: 12))
                            .foregroundColor(FK.red)
                            .lineSpacing(2)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(.bottom, 3)
                }
                if run.failed.count > 3 {
                    Text("… 还有 \(run.failed.count - 3) 条失败原因，见「记录」")
                        .font(.system(size: 11))
                        .foregroundColor(FK.textTertiary)
                }
            }
            Spacer().frame(height: 8)
            Button(action: onGoFriends) {
                Text("点「好友」可调整勾选与专属文案")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(FK.flame)
            }
            .buttonStyle(.plain)
        }
    }
}
