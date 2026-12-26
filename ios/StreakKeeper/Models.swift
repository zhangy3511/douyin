import Foundation

// MARK: - 数据模型

struct Friend: Codable, Identifiable, Equatable {
    var name: String
    var streak: Int = 0
    var avatar: String = ""
    var selected: Bool = false
    var customMessage: String = ""
    var lastStatus: String = ""      // "" / "ok" / "failed"
    var lastError: String = ""
    var lastMessage: String = ""
    var lastSentAt: TimeInterval = 0 // 秒（1970 起）
    var id: String { name }
}

struct AppSettings: Codable, Equatable {
    var autoEnabled: Bool = true
    var hour: Int = 9
    var minute: Int = 0
    var jitterMinutes: Int = 15
    var messages: [String] = ["🔥 续火啦～"]
    var gapMinSeconds: Int = 8
    var gapMaxSeconds: Int = 15
    var keepAlive: Bool = true
    var lastAutoDate: String = ""    // yyyy-MM-dd：自动任务当天是否已尝试

    init() {}

    enum CodingKeys: String, CodingKey {
        case autoEnabled, hour, minute, jitterMinutes, messages, gapMinSeconds, gapMaxSeconds, keepAlive, lastAutoDate
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        autoEnabled = try c.decodeIfPresent(Bool.self, forKey: .autoEnabled) ?? true
        hour = min(23, max(0, try c.decodeIfPresent(Int.self, forKey: .hour) ?? 9))
        minute = min(59, max(0, try c.decodeIfPresent(Int.self, forKey: .minute) ?? 0))
        jitterMinutes = min(180, max(0, try c.decodeIfPresent(Int.self, forKey: .jitterMinutes) ?? 15))
        let decoded = try c.decodeIfPresent([String].self, forKey: .messages) ?? []
        let cleaned = decoded.filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        messages = cleaned.isEmpty ? ["🔥 续火啦～"] : cleaned
        gapMinSeconds = min(120, max(2, try c.decodeIfPresent(Int.self, forKey: .gapMinSeconds) ?? 8))
        gapMaxSeconds = min(180, max(gapMinSeconds, try c.decodeIfPresent(Int.self, forKey: .gapMaxSeconds) ?? 15))
        keepAlive = try c.decodeIfPresent(Bool.self, forKey: .keepAlive) ?? true
        lastAutoDate = try c.decodeIfPresent(String.self, forKey: .lastAutoDate) ?? ""
    }
}

struct RunLog: Codable, Identifiable, Equatable {
    var time: TimeInterval
    var text: String
    var level: String = "info" // info / ok / warn / error
    var id: String { "\(time)-\(text.hashValue)" }
}

struct RunSummary: Codable, Equatable {
    var date: String = ""
    var kind: String = "manual"      // auto / manual
    var status: String = ""          // ok / partial / failed / login_required / rate_limited / not_running / no_targets
    var okNames: [String] = []
    var failed: [String] = []        // "name: reason"
    var skipped: Int = 0
    var note: String = ""
    var startedAt: TimeInterval = 0
    var finishedAt: TimeInterval = 0
}

struct AppUi {
    var friends: [Friend] = []
    var settings = AppSettings()
    var logs: [RunLog] = []
    var lastRun: RunSummary? = nil
    var loggedIn = false
    var engineAttached = false
    var running = false
    var runningLabel = ""
    var syncing = false
    var keepAliveActive = false
    var loginNeeded = false

    var selectedCount: Int { friends.filter { $0.selected }.count }
    var selectedStreakFriends: Int { friends.filter { $0.selected && $0.streak > 0 }.count }
}

// MARK: - 纯逻辑（可单测）

enum Planner {
    static let defaultMessage = "🔥 续火啦～"
    static let maxLogs = 200

    private static func makeFormatter(_ format: String) -> DateFormatter {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.timeZone = TimeZone.current
        f.dateFormat = format
        return f
    }
    private static let dayKeyFormatter = makeFormatter("yyyy-MM-dd")
    private static let mdFormatter = makeFormatter("MM月dd日")
    private static let hmFormatter = makeFormatter("HH:mm")
    private static let clockFormatter = makeFormatter("HH:mm:ss")

    static func todayKey(_ now: Date = Date()) -> String { dayKeyFormatter.string(from: now) }

    static func dateKey(fromEpoch seconds: TimeInterval) -> String {
        guard seconds > 0 else { return "" }
        return dayKeyFormatter.string(from: Date(timeIntervalSince1970: seconds))
    }

    static func isDoneToday(_ friend: Friend, now: Date = Date()) -> Bool {
        friend.lastSentAt > 0 && friend.lastStatus == "ok" && dateKey(fromEpoch: friend.lastSentAt) == todayKey(now)
    }

    static func effectiveMessages(_ settings: AppSettings) -> [String] {
        let cleaned = settings.messages.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        return cleaned.isEmpty ? [defaultMessage] : cleaned
    }

    static func renderTemplate(_ template: String, now: Date = Date()) -> String {
        template
            .replacingOccurrences(of: "[日期]", with: mdFormatter.string(from: now))
            .replacingOccurrences(of: "[时间]", with: hmFormatter.string(from: now))
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// 优先选与上次不同的模板；都相同则随机。randomIndex 便于单测。
    static func buildMessage(templates: [String], lastMessage: String, now: Date = Date(), randomIndex: Int? = nil) -> String {
        var rendered = templates.map { renderTemplate($0, now: now) }.filter { !$0.isEmpty }
        if rendered.isEmpty { rendered = [renderTemplate(defaultMessage, now: now)] }
        let different = rendered.filter { $0 != lastMessage }
        let pool = different.isEmpty ? rendered : different
        let idx: Int
        if let ri = randomIndex {
            idx = ((ri % pool.count) + pool.count) % pool.count
        } else {
            idx = Int.random(in: 0..<pool.count)
        }
        return pool[idx]
    }

    /// 每日随机延迟 0...jitter 分钟，以日期为种子：当天固定，重启后仍是同一个目标时间。
    static func dailyJitter(date: Date, jitterMinutes: Int) -> Int {
        guard jitterMinutes > 0 else { return 0 }
        let day = Int64((Calendar.current.startOfDay(for: date).timeIntervalSince1970 / 86400).rounded())
        var seed: Int64 = day &* 7919 &+ 104729
        seed = seed ^ (seed >> 17) ^ (seed &* 31)
        let mod = Int64(jitterMinutes + 1)
        return Int((seed % mod + mod) % mod)
    }

    static func startOfDay(_ date: Date) -> Date { Calendar.current.startOfDay(for: date) }

    static func targetTime(_ settings: AppSettings, date: Date) -> Date {
        let cal = Calendar.current
        let start = cal.startOfDay(for: date)
        let minutes = settings.hour * 60 + settings.minute + dailyJitter(date: date, jitterMinutes: settings.jitterMinutes)
        return cal.date(byAdding: .minute, value: minutes, to: start) ?? start
    }

    static func isAutoDue(_ settings: AppSettings, now: Date = Date()) -> Bool {
        guard settings.autoEnabled else { return false }
        if settings.lastAutoDate == todayKey(now) { return false }
        return now >= targetTime(settings, date: now)
    }

    static func timeRangeLabel(_ settings: AppSettings) -> String {
        let start = Calendar.current.startOfDay(for: Date())
        let base = Calendar.current.date(byAdding: .minute, value: settings.hour * 60 + settings.minute, to: start) ?? start
        if settings.jitterMinutes > 0 {
            let end = Calendar.current.date(byAdding: .minute, value: settings.jitterMinutes, to: base) ?? base
            return "\(hmFormatter.string(from: base))–\(hmFormatter.string(from: end))"
        }
        return hmFormatter.string(from: base)
    }

    static func nextRunText(_ settings: AppSettings, now: Date = Date()) -> String {
        guard settings.autoEnabled else { return "自动续火已关闭" }
        let today = startOfDay(now)
        let target = targetTime(settings, date: today)
        let ranToday = settings.lastAutoDate == todayKey(now)
        if !ranToday && now < target {
            return "今天 \(timeRangeLabel(settings)) 自动续火"
        }
        let tomorrow = Calendar.current.date(byAdding: .day, value: 1, to: today) ?? today
        let t2 = targetTime(settings, date: tomorrow)
        return "明天 \(hmFormatter.string(from: t2)) 自动续火"
    }

    static func nextRunShort(_ settings: AppSettings, now: Date = Date()) -> String {
        guard settings.autoEnabled else { return "自动续火已关闭" }
        let today = startOfDay(now)
        let target = targetTime(settings, date: today)
        if settings.lastAutoDate == todayKey(now) || now >= target {
            let tomorrow = Calendar.current.date(byAdding: .day, value: 1, to: today) ?? today
            return "下次 \(hmFormatter.string(from: targetTime(settings, date: tomorrow)))"
        }
        return "下次 \(hmFormatter.string(from: target))"
    }

    static func formatClock(_ epoch: TimeInterval) -> String {
        guard epoch > 0 else { return "" }
        return clockFormatter.string(from: Date(timeIntervalSince1970: epoch))
    }

    static func formatTime(_ epoch: TimeInterval) -> String {
        guard epoch > 0 else { return "" }
        return hmFormatter.string(from: Date(timeIntervalSince1970: epoch))
    }

    static func statusLabel(_ status: String) -> String {
        switch status {
        case "ok": return "全部成功"
        case "partial": return "部分失败"
        case "failed": return "执行失败"
        case "login_required": return "登录已失效"
        case "rate_limited": return "触发风控，已停止"
        case "not_running": return "App 未运行"
        case "no_targets": return "今日已全部续过"
        case "timeout": return "执行超时"
        case "": return "尚未执行"
        default: return status
        }
    }

    static func statusIsGood(_ status: String) -> Bool { status == "ok" || status == "no_targets" }

    static func summaryLine(_ run: RunSummary) -> String {
        var parts: [String] = []
        if !run.okNames.isEmpty { parts.append("成功 \(run.okNames.count) 位") }
        if !run.failed.isEmpty { parts.append("失败 \(run.failed.count) 位") }
        if run.skipped > 0 { parts.append("今日已续 \(run.skipped) 位") }
        return parts.isEmpty ? statusLabel(run.status) : parts.joined(separator: " · ")
    }
}
