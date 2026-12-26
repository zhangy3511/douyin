import SwiftUI

/// 暖白底 + 火焰橙：与安卓版 / 云端控制台同一套视觉语言。
enum FK {
    static let flame = Color(hex: 0xFF6B33)
    static let ember = Color(hex: 0xF43F2E)
    static let amber = Color(hex: 0xFFB347)
    static let pageBg = Color(hex: 0xF7F2EC)
    static let cardBg = Color(hex: 0xFFFBF6)
    static let textMain = Color(hex: 0x2B1A12)
    static let textSecondary = Color(hex: 0x7A5F4D)
    static let textTertiary = Color(hex: 0xA18A7A)
    static let divider = Color(hex: 0xF0E4D8)
    static let fieldBorder = Color(hex: 0xE8D9CA)
    static let softFill = Color(hex: 0xF4EBE1)
    static let orangeText = Color(hex: 0xE08A00)
    static let green = Color(hex: 0x15803D)
    static let red = Color(hex: 0xDC2626)
    static let greenBg = Color(hex: 0xE7F6EC)
    static let orangeBg = Color(hex: 0xFFF0DE)
    static let flameBg = Color(hex: 0xFFFFE9DA)
    static let cardStroke = Color(hex: 0xE8DBCB)

    static let hero = LinearGradient(
        colors: [Color(hex: 0xFF9A3D), Color(hex: 0xFF5A2E), Color(hex: 0xED2A34)],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )
    static let heroDisabled = LinearGradient(
        colors: [Color(hex: 0xD9CCC0), Color(hex: 0xCDBFB2)],
        startPoint: .leading,
        endPoint: .trailing
    )

    private static let avatarPalettes: [[Color]] = [
        [Color(hex: 0xFF8C47), Color(hex: 0xFA4533)],
        [Color(hex: 0xFFB84D), Color(hex: 0xFA732E)],
        [Color(hex: 0xFC6B7A), Color(hex: 0xEB3D73)],
        [Color(hex: 0x8F8FFA), Color(hex: 0x615CE0)],
        [Color(hex: 0x4DC9B8), Color(hex: 0x299CA8)],
        [Color(hex: 0xFA9E5C), Color(hex: 0xE6664D)],
        [Color(hex: 0x6BABFA), Color(hex: 0x4075E0)],
        [Color(hex: 0xB885F5), Color(hex: 0x8557D6)],
    ]

    static func avatarColors(_ index: Int) -> [Color] {
        let n = avatarPalettes.count
        return avatarPalettes[((index % n) + n) % n]
    }
}

extension Color {
    init(hex: Int) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: 1.0)
    }
}

enum DateText {
    private static let headerFormatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.dateFormat = "M月d日 EEEE"
        return f
    }()

    static func header(_ date: Date = Date()) -> String {
        headerFormatter.string(from: date)
    }
}
