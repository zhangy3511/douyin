import SwiftUI

struct FriendsView: View {
    @EnvironmentObject var controller: StreakController
    @State private var editing: EditTarget?

    struct EditTarget: Identifiable {
        let name: String
        var id: String { name }
    }

    var body: some View {
        let ui = controller.ui
        let now = Date()
        let busy = ui.running || ui.syncing
        let selectedCount = ui.friends.filter { $0.selected }.count
        let canSync = !busy && ui.engineAttached

        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("好友")
                        .font(.system(size: 22, weight: .bold))
                        .foregroundColor(FK.textMain)
                    Text("从抖音私信列表同步全部好友，勾选后自动发消息；不限是否有火花")
                        .font(.system(size: 12))
                        .foregroundColor(FK.textSecondary)
                }
                Spacer()
                Button {
                    controller.launchSync()
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "arrow.triangle.2.circlepath")
                            .font(.system(size: 13, weight: .bold))
                        Text(ui.syncing ? "同步中…" : "同步")
                            .font(.system(size: 14, weight: .bold))
                    }
                    .foregroundColor(canSync ? FK.flame : FK.textTertiary)
                }
                .buttonStyle(.plain)
                .disabled(!canSync)
            }
            .padding(.top, 6)

            Spacer().frame(height: 6)

            if !ui.friends.isEmpty {
                Card(padding: 12) {
                    HStack(spacing: 0) {
                        Text("已勾选 \(selectedCount) / \(ui.friends.count)")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(FK.textMain)
                        Spacer()
                        Button {
                            controller.setAllSelected(false)
                        } label: {
                            Text("全不选")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(busy ? FK.textTertiary : FK.textSecondary)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 6)
                        }
                        .buttonStyle(.plain)
                        .disabled(busy)

                        Button {
                            controller.setAllSelected(true)
                        } label: {
                            Text("全选")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(busy ? FK.textTertiary : FK.flame)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 6)
                        }
                        .buttonStyle(.plain)
                        .disabled(busy)
                    }
                }
                .padding(.bottom, 10)
            }

            if ui.friends.isEmpty {
                Card {
                    Text(ui.syncing ? "正在读取抖音私信列表…" : "还没有好友")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(FK.textMain)
                    Spacer().frame(height: 6)
                    Text("先在首页（或右上角）点「登录抖音」完成扫码，再点「同步」从抖音私信列表读取全部好友（有没有火花都会列出）。同步不会发送任何消息。")
                        .font(.system(size: 12))
                        .foregroundColor(FK.textSecondary)
                        .lineSpacing(3)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer().frame(height: 12)
                    PrimaryAction(
                        text: ui.syncing ? "正在同步…" : "同步好友",
                        enabled: canSync,
                        icon: "arrow.triangle.2.circlepath",
                        onClick: { controller.launchSync() }
                    )
                }
                Spacer()
            } else {
                ScrollView(showsIndicators: false) {
                    LazyVStack(spacing: 8) {
                        ForEach(ui.friends.indices, id: \.self) { index in
                            let friend = ui.friends[index]
                            FriendRow(
                                friend: friend,
                                colorIndex: index,
                                doneToday: Planner.isDoneToday(friend, now: now),
                                enabled: !busy,
                                onToggle: { controller.toggleFriend(friend.name) },
                                onEdit: { editing = EditTarget(name: friend.name) }
                            )
                        }
                    }
                    .padding(.bottom, 24)
                }
            }
        }
        .padding(.horizontal, 18)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(FK.pageBg)
        .sheet(item: $editing) { target in
            let current = controller.ui.friends.first { $0.name == target.name }?.customMessage ?? ""
            FriendMessageSheet(
                friendName: target.name,
                initial: current,
                onSave: { controller.setCustomMessage(target.name, $0) }
            )
            .presentationDetents([.height(340)])
            .presentationBackground(FK.cardBg)
        }
    }
}

// MARK: - 好友行

private struct FriendRow: View {
    let friend: Friend
    let colorIndex: Int
    let doneToday: Bool
    let enabled: Bool
    let onToggle: () -> Void
    let onEdit: () -> Void

    var body: some View {
        Card(padding: 12) {
            HStack(spacing: 0) {
                HStack(spacing: 0) {
                    ZStack {
                        Circle()
                            .fill(friend.selected ? FK.flame : Color.clear)
                        Circle()
                            .stroke(friend.selected ? FK.flame : FK.fieldBorder, lineWidth: 1.5)
                        if friend.selected {
                            Image(systemName: "checkmark")
                                .font(.system(size: 10, weight: .heavy))
                                .foregroundColor(.white)
                        }
                    }
                    .frame(width: 22, height: 22)

                    Spacer().frame(width: 9)
                    Avatar(name: friend.name, colorIndex: colorIndex, size: 40)
                    Spacer().frame(width: 10)

                    VStack(alignment: .leading, spacing: 0) {
                        HStack(spacing: 6) {
                            Text(friend.name)
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(FK.textMain)
                                .lineLimit(1)
                            if friend.streak > 0 {
                                Pill(text: "🔥 \(friend.streak)天", textColor: FK.flame, background: FK.flameBg)
                            } else {
                                Pill(text: "好友", textColor: FK.textSecondary, background: FK.softFill)
                            }
                            Spacer(minLength: 0)
                        }
                        Spacer().frame(height: 3)
                        Text(statusText)
                            .font(.system(size: 11, weight: .medium))
                            .foregroundColor(statusColor)
                        Spacer().frame(height: 2)
                        Text(friend.customMessage.isEmpty ? "使用全局文案（每次随机选一条）" : "专属文案：\(friend.customMessage)")
                            .font(.system(size: 11))
                            .foregroundColor(friend.customMessage.isEmpty ? FK.textTertiary : FK.textSecondary)
                            .lineLimit(1)
                        if !doneToday && friend.lastStatus == "failed" && !friend.lastError.isEmpty {
                            Spacer().frame(height: 2)
                            Text(friend.lastError)
                                .font(.system(size: 11))
                                .foregroundColor(FK.red)
                                .lineLimit(2)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
                .contentShape(Rectangle())
                .onTapGesture {
                    if enabled { onToggle() }
                }

                Button(action: onEdit) {
                    Image(systemName: "square.and.pencil")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(FK.textTertiary)
                        .frame(width: 36, height: 36)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(!enabled)
            }
        }
    }

    private var statusText: String {
        if doneToday {
            return "今日已续" + (friend.lastSentAt > 0 ? " · " + Planner.formatTime(friend.lastSentAt) : "")
        }
        if friend.lastStatus == "failed" { return "今天还没续上 · 上次失败" }
        return "今天还没续"
    }

    private var statusColor: Color {
        if doneToday { return FK.green }
        if friend.lastStatus == "failed" { return FK.red }
        return FK.textTertiary
    }
}

// MARK: - 专属文案编辑

private struct FriendMessageSheet: View {
    let friendName: String
    let initial: String
    let onSave: (String) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var text: String

    init(friendName: String, initial: String, onSave: @escaping (String) -> Void) {
        self.friendName = friendName
        self.initial = initial
        self.onSave = onSave
        _text = State(initialValue: initial)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("「\(friendName)」的专属文案")
                .font(.system(size: 17, weight: .bold))
                .foregroundColor(FK.textMain)
                .lineLimit(1)
            Spacer().frame(height: 8)
            Text("留空则每次从全局文案里随机选一条。专属文案只会发给这一位好友。")
                .font(.system(size: 12))
                .foregroundColor(FK.textSecondary)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
            Spacer().frame(height: 10)
            SoftTextField(
                placeholder: "例如：🔥 火不能断！",
                text: Binding(
                    get: { text },
                    set: { if $0.count <= 80 { text = $0 } }
                ),
                singleLine: false,
                minLines: 2,
                maxLines: 3
            )
            Spacer().frame(height: 6)
            Text("\(text.count)/80")
                .font(.system(size: 11))
                .foregroundColor(FK.textTertiary)
            Spacer(minLength: 8)
            HStack(spacing: 18) {
                if !initial.isEmpty {
                    Button {
                        onSave("")
                        dismiss()
                    } label: {
                        Text("清除")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundColor(FK.textSecondary)
                    }
                    .buttonStyle(.plain)
                }
                Button {
                    dismiss()
                } label: {
                    Text("取消")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(FK.textSecondary)
                }
                .buttonStyle(.plain)
                Spacer()
                Button {
                    onSave(text)
                    dismiss()
                } label: {
                    Text("保存")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(FK.flame)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(FK.cardBg)
    }
}
