import Foundation

/// 本机 JSON 持久化（Application Support/StreakKeeper），不做任何联网上传。
final class JsonStore {
    private let fm = FileManager.default
    private let dir: URL

    init() {
        let base = fm.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory())
        dir = base.appendingPathComponent("StreakKeeper", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
    }

    private func url(_ name: String) -> URL { dir.appendingPathComponent(name) }

    private func read<T: Decodable>(_ type: T.Type, _ name: String) -> T? {
        guard let data = try? Data(contentsOf: url(name)) else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }

    private func write<T: Encodable>(_ value: T, _ name: String) {
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        guard let data = try? enc.encode(value) else { return }
        try? data.write(to: url(name), options: .atomic)
    }

    func load() -> AppUi {
        var ui = AppUi()
        let storedFriends: [Friend] = read([Friend].self, "friends.json") ?? []
        var seen = Set<String>()
        ui.friends = storedFriends.filter { !$0.name.isEmpty && seen.insert($0.name).inserted }
        if let s: AppSettings = read(AppSettings.self, "settings.json") { ui.settings = s }
        ui.logs = read([RunLog].self, "logs.json") ?? []
        ui.lastRun = read(RunSummary.self, "last_run.json")
        return ui
    }

    func saveFriends(_ friends: [Friend]) { write(friends, "friends.json") }
    func saveSettings(_ settings: AppSettings) { write(settings, "settings.json") }
    func saveLogs(_ logs: [RunLog]) { write(Array(logs.prefix(Planner.maxLogs)), "logs.json") }

    func saveLastRun(_ run: RunSummary?) {
        if let run {
            write(run, "last_run.json")
        } else {
            try? fm.removeItem(at: url("last_run.json"))
        }
    }
}
