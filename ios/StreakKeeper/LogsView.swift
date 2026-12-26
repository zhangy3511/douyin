import SwiftUI

struct LogsView: View {
    @EnvironmentObject var controller: StreakController

    var body: some View {
        let ui = controller.ui
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("运行记录")
                        .font(.system(size: 22, weight: .bold))
                        .foregroundColor(FK.textMain)
                    Text("每次同步、续火与错误都会记录在本机")
                        .font(.system(size: 12))
                        .foregroundColor(FK.textSecondary)
                }
                Spacer()
                Button {
                    controller.clearLogs()
                } label: {
                    Text("清空")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(ui.logs.isEmpty ? FK.textTertiary : FK.textSecondary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.plain)
                .disabled(ui.logs.isEmpty)
            }
            .padding(.top, 6)

            Spacer().frame(height: 6)

            if ui.logs.isEmpty {
                Card {
                    Text("暂无记录")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(FK.textMain)
                    Spacer().frame(height: 6)
                    Text("点首页「立即续火」或「同步好友」后，这里会显示每一步的详细日志与失败原因。")
                        .font(.system(size: 12))
                        .foregroundColor(FK.textSecondary)
                        .lineSpacing(3)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer()
            } else {
                ScrollView(showsIndicators: false) {
                    LazyVStack(spacing: 6) {
                        ForEach(ui.logs.indices, id: \.self) { index in
                            LogRow(log: ui.logs[index])
                        }
                    }
                    .padding(.bottom, 24)
                }
            }
        }
        .padding(.horizontal, 18)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(FK.pageBg)
    }
}

private struct LogRow: View {
    let log: RunLog

    var body: some View {
        let dot: Color = {
            switch log.level {
            case "ok": return FK.green
            case "warn": return FK.orangeText
            case "error": return FK.red
            default: return FK.textTertiary
            }
        }()
        Card(padding: 12) {
            HStack(alignment: .top, spacing: 8) {
                Circle()
                    .fill(dot)
                    .frame(width: 7, height: 7)
                    .padding(.top, 5)
                VStack(alignment: .leading, spacing: 2) {
                    Text(log.text)
                        .font(.system(size: 12))
                        .foregroundColor(FK.textMain)
                        .lineSpacing(3)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(Planner.formatClock(log.time))
                        .font(.system(size: 10))
                        .foregroundColor(FK.textTertiary)
                }
                Spacer(minLength: 0)
            }
        }
    }
}
