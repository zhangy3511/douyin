import SwiftUI

// MARK: - 头像

struct Avatar: View {
    let name: String
    let colorIndex: Int
    var size: CGFloat = 44

    var body: some View {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let initial = trimmed.first.map { String($0) } ?? "火"
        let colors = FK.avatarColors(colorIndex)
        ZStack {
            Circle().fill(
                LinearGradient(colors: colors, startPoint: .topLeading, endPoint: .bottomTrailing)
            )
            Text(initial)
                .font(.system(size: size * 0.40, weight: .bold))
                .foregroundColor(.white)
        }
        .frame(width: size, height: size)
    }
}

// MARK: - 进度环

struct ProgressRing<Content: View>: View {
    let progress: CGFloat
    var lineWidth: CGFloat = 8
    @ViewBuilder var content: () -> Content

    var body: some View {
        let clamped = min(1, max(0, progress))
        ZStack {
            Circle()
                .stroke(Color.white.opacity(0.24), lineWidth: lineWidth)
            if clamped > 0.001 {
                Circle()
                    .trim(from: 0, to: clamped)
                    .stroke(Color.white, style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .animation(.easeOut(duration: 0.35), value: clamped)
            }
            content()
        }
        .padding(lineWidth / 2)
    }
}

// MARK: - 卡片

struct Card<Content: View>: View {
    var padding: CGFloat = 18
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(padding)
        .background(FK.cardBg)
        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .stroke(FK.cardStroke, lineWidth: 1)
        )
    }
}

struct SectionDivider: View {
    var body: some View {
        Rectangle()
            .fill(FK.divider)
            .frame(height: 1)
            .padding(.vertical, 10)
    }
}

// MARK: - 胶囊标签

struct Pill: View {
    let text: String
    var textColor: Color = FK.flame
    var background: Color = .white

    var body: some View {
        Text(text)
            .font(.system(size: 12, weight: .bold))
            .foregroundColor(textColor)
            .lineLimit(1)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(Capsule().fill(background))
    }
}

// MARK: - 按钮

struct PrimaryAction: View {
    let text: String
    var enabled: Bool = true
    var icon: String? = "flame.fill"
    let onClick: () -> Void

    var body: some View {
        Button(action: onClick) {
            HStack(spacing: 8) {
                if let icon {
                    Image(systemName: icon)
                        .font(.system(size: 17, weight: .semibold))
                }
                Text(text)
                    .font(.system(size: 16, weight: .bold))
                    .lineLimit(1)
            }
            .foregroundColor(.white)
            .frame(maxWidth: .infinity)
            .frame(height: 54)
            .background(
                Group {
                    if enabled { FK.hero } else { FK.heroDisabled }
                }
            )
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }
}

struct SecondaryButton: View {
    let text: String
    var icon: String? = nil
    var enabled: Bool = true
    let onClick: () -> Void

    var body: some View {
        Button(action: onClick) {
            HStack(spacing: 6) {
                if let icon {
                    Image(systemName: icon)
                        .font(.system(size: 13, weight: .semibold))
                }
                Text(text)
                    .font(.system(size: 13, weight: .bold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
            }
            .foregroundColor(enabled ? FK.textMain : FK.textTertiary)
            .frame(maxWidth: .infinity)
            .frame(height: 46)
            .background(FK.softFill)
            .clipShape(RoundedRectangle(cornerRadius: 15, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 15, style: .continuous)
                    .stroke(FK.fieldBorder, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }
}

struct SmallPillButton: View {
    let text: String
    var textColor: Color = .white
    var background: Color = FK.flame
    let onClick: () -> Void

    var body: some View {
        Button(action: onClick) {
            Text(text)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(textColor)
                .lineLimit(1)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(Capsule().fill(background))
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 步进器

struct StepperControl: View {
    let value: String
    var width: CGFloat = 104
    var enabled: Bool = true
    var canMinus: Bool = true
    var canPlus: Bool = true
    let onMinus: () -> Void
    let onPlus: () -> Void

    var body: some View {
        HStack(spacing: 0) {
            stepButton("minus", active: enabled && canMinus, action: onMinus)
            Text(value)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(enabled ? FK.textMain : FK.textTertiary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .frame(maxWidth: .infinity)
            stepButton("plus", active: enabled && canPlus, action: onPlus)
        }
        .frame(width: width, height: 34)
    }

    private func stepButton(_ systemName: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 11, weight: .bold))
                .foregroundColor(active ? FK.textMain : FK.textTertiary)
                .frame(width: 30, height: 34)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!active)
    }
}

// MARK: - 输入框

struct SoftTextField: View {
    let placeholder: String
    @Binding var text: String
    var singleLine: Bool = false
    var minLines: Int = 2
    var maxLines: Int = 4

    var body: some View {
        Group {
            if singleLine {
                TextField(placeholder, text: $text)
            } else {
                TextField(placeholder, text: $text, axis: .vertical)
                    .lineLimit(minLines...maxLines)
            }
        }
        .font(.system(size: 15))
        .foregroundColor(FK.textMain)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(Color.white.opacity(0.72))
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .stroke(FK.fieldBorder, lineWidth: 1)
        )
    }
}

// MARK: - 提示行

struct TipRow: View {
    let no: String
    let text: String

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            ZStack {
                Circle().fill(FK.softFill)
                Text(no)
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(FK.flame)
            }
            .frame(width: 18, height: 18)
            Text(text)
                .font(.system(size: 12))
                .foregroundColor(FK.textSecondary)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(.vertical, 4)
    }
}
