import Foundation
import SwiftUI

/// 业务总控：登录态、同步好友、每日自动/手动续火、日志与持久化。
/// 所有状态通过 `ui`（@Published）暴露给 SwiftUI 界面。
@MainActor
final class StreakController: ObservableObject {
    @Published private(set) var ui: AppUi

    let store: JsonStore
    let engine: AutomationEngine

    private var runTask: Task<Void, Never>?
    private var syncTask: Task<Void, Never>?
    private var isTicking = false

    convenience init() {
        self.init(store: JsonStore(), engine: AutomationEngine())
    }

    init(store: JsonStore, engine: AutomationEngine) {
        self.store = store
        self.engine = engine
        var loaded = store.load()
        loaded.engineAttached = engine.attached
        loaded.keepAliveActive = AudioKeepAlive.shared.isRunning
        self.ui = loaded
    }

    // MARK: - 基础状态更新

    private func refreshLoginState() async {
        let logged = await engine.hasSessionCookie()
        let attached = engine.attached
        if ui.loggedIn != logged || ui.engineAttached != attached {
            ui.loggedIn = logged
            ui.engineAttached = attached
            if logged { ui.loginNeeded = false }
        }
    }

    private func updateSettings(_ settings: AppSettings) {
        ui.settings = settings
        store.saveSettings(settings)
    }

    private func updateFriend(_ name: String, _ transform: (Friend) -> Friend) {
        let list = ui.friends.map { $0.name == name ? transform($0) : $0 }
        ui.friends = list
        store.saveFriends(list)
    }

    func addLog(_ text: String, _ level: String = "info") {
        let entry = RunLog(time: Date().timeIntervalSince1970, text: text, level: level)
        let logs = Array(([entry] + ui.logs).prefix(Planner.maxLogs))
        ui.logs = logs
        store.saveLogs(logs)
    }

    // MARK: - 生命周期回调

    /// 根界面出现 / App 回到前台时调用。
    func onAppBecameActive() async {
        syncKeepAlive()
        await onEngineAttached()
        await tick()
    }

    /// 常驻 WebView 已就绪时调用。
    func onEngineAttached() async {
        await refreshLoginState()
        let today = Planner.todayKey()
        let s = ui.settings
        let run = ui.lastRun
        // 之前因为 App 未运行 / 登录失效而错过今天的自动续火 → 条件恢复后自动补跑
        let missedToday = s.autoEnabled && s.lastAutoDate == today && run?.date == today
            && (run?.status == "not_running" || (run?.status == "login_required" && ui.loggedIn))
        if missedToday {
            var ns = s
            ns.lastAutoDate = ""
            updateSettings(ns)
            addLog("App 已就绪，恢复今天的自动续火", "info")
        }
    }

    /// 登录页关闭后调用：重载常驻 WebView、刷新 Cookie 状态。
    func onLoginFinished() async {
        engine.reloadChat()
        var logged = false
        for i in 0..<4 {
            logged = await engine.hasSessionCookie()
            if logged { break }
            if i < 3 { try? await Task.sleep(nanoseconds: 700_000_000) }
        }
        ui.loggedIn = logged
        ui.engineAttached = engine.attached
        if logged {
            ui.loginNeeded = false
            addLog("抖音登录成功", "ok")
            let today = Planner.todayKey()
            let s = ui.settings
            let run = ui.lastRun
            if s.lastAutoDate == today && run?.date == today && (run?.status == "login_required" || run?.status == "not_running") {
                var ns = s
                ns.lastAutoDate = ""
                updateSettings(ns)
                addLog("登录已恢复，今天的自动续火将自动补跑", "info")
            }
        } else {
            ui.loginNeeded = true
            addLog("尚未检测到抖音登录态；如已扫码，请等页面跳转后再点「已完成」", "warn")
        }
    }

    // MARK: - 常驻保活

    func syncKeepAlive() {
        if ui.settings.keepAlive {
            AudioKeepAlive.shared.start()
        } else {
            AudioKeepAlive.shared.stop()
        }
        let running = AudioKeepAlive.shared.isRunning
        if ui.keepAliveActive != running { ui.keepAliveActive = running }
    }

    func setKeepAlive(_ enabled: Bool) {
        var s = ui.settings
        s.keepAlive = enabled
        updateSettings(s)
        syncKeepAlive()
        addLog(enabled ? "已开启常驻模式（后台音频保活）" : "已关闭常驻模式", "info")
    }

    // MARK: - 好友选择与文案

    func toggleFriend(_ name: String) {
        updateFriend(name) { var f = $0; f.selected.toggle(); return f }
    }

    func setAllSelected(_ selected: Bool) {
        let list = ui.friends.map { f -> Friend in var c = f; c.selected = selected; return c }
        ui.friends = list
        store.saveFriends(list)
    }

    func setCustomMessage(_ name: String, _ text: String) {
        let cleaned = text.trimmingCharacters(in: .whitespacesAndNewlines)
        updateFriend(name) { var f = $0; f.customMessage = cleaned; return f }
    }

    func clearTodayMarks() {
        let list = ui.friends.map { f -> Friend in
            var c = f
            if c.lastSentAt > 0 || !c.lastStatus.isEmpty {
                c.lastSentAt = 0
                c.lastStatus = ""
                c.lastError = ""
            }
            return c
        }
        ui.friends = list
        store.saveFriends(list)
        addLog("已重置今日已续标记，可手动重新续火（自动任务今天不会重复跑）", "info")
    }

    func clearLogs() {
        ui.logs = []
        store.saveLogs([])
    }

    // MARK: - 设置

    func setAutoEnabled(_ enabled: Bool) {
        var s = ui.settings; s.autoEnabled = enabled; updateSettings(s)
    }

    func setTime(hour: Int, minute: Int) {
        var s = ui.settings
        s.hour = min(23, max(0, hour))
        s.minute = min(59, max(0, minute))
        updateSettings(s)
    }

    func setJitter(_ minutes: Int) {
        var s = ui.settings; s.jitterMinutes = min(180, max(0, minutes)); updateSettings(s)
    }

    /// 允许编辑过程中出现空行；真正发送时由 Planner.effectiveMessages 过滤并回退默认文案。
    func setMessages(_ rawLines: [String]) {
        var s = ui.settings
        s.messages = rawLines.isEmpty ? [""] : rawLines
        updateSettings(s)
    }

    func setGap(minSeconds: Int, maxSeconds: Int) {
        let lo = min(120, max(2, minSeconds))
        let hi = min(180, max(lo, maxSeconds))
        var s = ui.settings
        s.gapMinSeconds = lo
        s.gapMaxSeconds = hi
        updateSettings(s)
    }

    // MARK: - 自动 / 手动续火

    /// 根界面定时（每 15 秒）调用：到点且今天未自动跑过则启动一次自动续火。
    func tick() async {
        let s = ui.settings
        guard s.autoEnabled else { return }
        let now = Date()
        guard Planner.isAutoDue(s, now: now) else { return }
        guard !isTicking else { return }
        isTicking = true
        defer { isTicking = false }

        let today = Planner.todayKey(now)
        // 自动任务每天只尝试一次（无论结果如何；失败后用户可手动「立即续火」）
        var ns = s
        ns.lastAutoDate = today
        updateSettings(ns)
        if ui.running || ui.syncing { return } // 手动任务正在执行，视为已覆盖今天

        let ts = Date().timeIntervalSince1970
        await refreshLoginState()
        if !ui.engineAttached {
            addLog("自动续火未执行：App 未运行（常驻 WebView 已关闭）", "warn")
            finish(RunSummary(
                date: today, kind: "auto", status: "not_running",
                note: "App 未在运行，未能自动续火；打开 App 后会自动补跑今天的续火",
                startedAt: ts, finishedAt: ts
            ))
            return
        }
        if !ui.loggedIn {
            ui.loginNeeded = true
            addLog("自动续火未执行：登录已过期，请重新登录", "warn")
            finish(RunSummary(
                date: today, kind: "auto", status: "login_required",
                note: "登录态已过期，未能自动续火；请重新登录后点「立即续火」",
                startedAt: ts, finishedAt: ts
            ))
            return
        }
        launchRun(manual: false)
    }

    func launchRun(manual: Bool) {
        guard runTask == nil, syncTask == nil else { return }
        runTask = Task { [weak self] in
            guard let self else { return }
            await self.runInternal(manual: manual)
            self.runTask = nil
        }
    }

    private func makeSummary(
        date: String, kind: String, status: String,
        okNames: [String], failed: [String], skipped: Int,
        note: String, startedAt: TimeInterval
    ) -> RunSummary {
        RunSummary(
            date: date, kind: kind, status: status,
            okNames: okNames, failed: failed, skipped: skipped,
            note: note, startedAt: startedAt, finishedAt: Date().timeIntervalSince1970
        )
    }

    private func runInternal(manual: Bool) async {
        let kind = manual ? "manual" : "auto"
        let startedAt = Date().timeIntervalSince1970
        let date = Planner.todayKey()
        ui.running = true
        ui.runningLabel = manual ? "正在续火…" : "自动续火中…"
        var okNames: [String] = []
        var failed: [String] = []
        var skipped = 0

        defer {
            ui.running = false
            ui.runningLabel = ""
        }

        if !engine.attached {
            finish(makeSummary(date: date, kind: kind, status: "not_running", okNames: okNames, failed: failed, skipped: skipped,
                               note: "App 未在运行，请打开 App 后点击「立即续火」", startedAt: startedAt))
            return
        }
        await refreshLoginState()
        if !ui.loggedIn {
            ui.loginNeeded = true
            finish(makeSummary(date: date, kind: kind, status: "login_required", okNames: okNames, failed: failed, skipped: skipped,
                               note: "未检测到抖音登录态，请点「登录抖音」扫码登录", startedAt: startedAt))
            return
        }
        addLog(manual ? "手动续火开始" : "自动续火到点，开始执行", "info")

        if !(await engine.prepareChat(timeoutMs: 45)) {
            finish(makeSummary(date: date, kind: kind, status: "failed", okNames: okNames, failed: failed, skipped: skipped,
                               note: "无法打开抖音私信页（网络不可用或页面加载超时）", startedAt: startedAt))
            return
        }

        ui.runningLabel = "正在检查抖音登录态…"
        let probeRes = await engine.call("probe", timeout: 20)
        let pdata: [String: Any] = (probeRes["ok"] as? Bool == true) ? (probeRes["data"] as? [String: Any] ?? [:]) : [:]
        let plogin = pdata["login"] as? [String: Any] ?? [:]
        if plogin["needLogin"] as? Bool == true {
            ui.loginNeeded = true
            let why = plogin["reason"] as? String ?? "页面要求重新登录"
            finish(makeSummary(date: date, kind: kind, status: "login_required", okNames: okNames, failed: failed, skipped: skipped,
                               note: why, startedAt: startedAt))
            return
        }

        let now = Date()
        let allSelected = ui.friends.filter { $0.selected }
        skipped = allSelected.filter { Planner.isDoneToday($0, now: now) }.count
        let targets = allSelected.filter { !Planner.isDoneToday($0, now: now) }
        if targets.isEmpty {
            let note: String
            if allSelected.isEmpty {
                note = "还没有勾选要续火的好友，请到「好友」页同步并勾选"
            } else {
                note = "今日已续 \(skipped) 位，无需重复发送"
            }
            finish(makeSummary(date: date, kind: kind, status: "no_targets", okNames: okNames, failed: failed, skipped: skipped,
                               note: note, startedAt: startedAt))
            return
        }

        let s = ui.settings
        for (index, target) in targets.enumerated() {
            if Task.isCancelled {
                addLog("续火被取消", "warn")
                return
            }
            ui.runningLabel = "正在续火 \(target.name)（\(index + 1)/\(targets.count)）"
            let custom = target.customMessage.trimmingCharacters(in: .whitespacesAndNewlines)
            let msg: String
            if custom.isEmpty {
                msg = Planner.buildMessage(templates: Planner.effectiveMessages(s), lastMessage: target.lastMessage, now: Date())
            } else {
                msg = custom
            }
            let res = await engine.call("sendTo", args: ["name": target.name, "message": msg], timeout: 185)
            let envOk = res["ok"] as? Bool ?? false
            let data: [String: Any] = envOk ? (res["data"] as? [String: Any] ?? [:]) : [:]
            let ok = envOk && (data["ok"] as? Bool ?? false)
            let why: String
            if !envOk {
                why = res["error"] as? String ?? "页面脚本异常"
            } else {
                why = data["why"] as? String ?? (ok ? "ok" : "未知原因")
            }
            let needLogin = envOk && (data["needLogin"] as? Bool ?? false)
            let rateLimited = envOk && (data["rateLimited"] as? Bool ?? false)

            updateFriend(target.name) { cur in
                var f = cur
                if ok {
                    f.lastStatus = "ok"
                    f.lastError = ""
                    f.lastMessage = msg
                    f.lastSentAt = Date().timeIntervalSince1970
                } else {
                    f.lastStatus = "failed"
                    f.lastError = why
                }
                return f
            }
            if ok {
                okNames.append(target.name)
                addLog("✅ \(target.name)：已续火（\(msg)）", "ok")
            } else {
                failed.append("\(target.name): \(why)")
                addLog("❌ \(target.name)：\(why)", "error")
            }
            if needLogin || why.contains("登录态") {
                ui.loginNeeded = true
                finish(makeSummary(date: date, kind: kind, status: "login_required", okNames: okNames, failed: failed, skipped: skipped,
                                   note: "登录态失效，已停止本轮；请重新登录后点「立即续火」", startedAt: startedAt))
                return
            }
            if rateLimited {
                finish(makeSummary(date: date, kind: kind, status: "rate_limited", okNames: okNames, failed: failed, skipped: skipped,
                                   note: "触发抖音风控/验证提示，已停止本轮；建议稍后再试", startedAt: startedAt))
                return
            }
            if index < targets.count - 1 {
                let minS = max(2, s.gapMinSeconds)
                let maxS = max(minS, s.gapMaxSeconds)
                let gap = Int.random(in: minS...maxS)
                if manual { addLog("等待 \(gap) 秒后续下一位…", "info") }
                try? await Task.sleep(nanoseconds: UInt64(gap) * 1_000_000_000)
            }
        }

        let status: String
        if failed.isEmpty && !okNames.isEmpty {
            status = "ok"
        } else if !okNames.isEmpty {
            status = "partial"
        } else {
            status = "failed"
        }
        finish(makeSummary(date: date, kind: kind, status: status, okNames: okNames, failed: failed, skipped: skipped,
                           note: "", startedAt: startedAt))
    }

    private func finish(_ summary: RunSummary) {
        ui.lastRun = summary
        ui.running = false
        ui.runningLabel = ""
        if summary.status == "login_required" { ui.loginNeeded = true }
        store.saveLastRun(summary)

        let detail = Planner.summaryLine(summary) + (summary.note.isEmpty ? "" : "（\(summary.note)）")
        addLog("本轮结束：\(Planner.statusLabel(summary.status)) · \(detail)", Planner.statusIsGood(summary.status) ? "ok" : "warn")

        let title: String
        switch summary.status {
        case "ok": title = "今日续火完成 🔥"
        case "no_targets": title = "今日无需续火"
        case "login_required": title = "需要重新登录抖音"
        case "rate_limited": title = "触发风控，续火已停止"
        case "not_running": title = "续火未执行"
        default: title = "续火未完成"
        }
        var text = Planner.summaryLine(summary)
        if !summary.note.isEmpty { text += " · " + summary.note }
        if let first = summary.failed.first { text += " · " + first }
        Notifications.shared.notifyResult(title: title, body: text)
    }

    // MARK: - 同步好友

    func launchSync() {
        guard runTask == nil, syncTask == nil else { return }
        syncTask = Task { [weak self] in
            guard let self else { return }
            await self.syncInternal()
            self.syncTask = nil
        }
    }

    private func syncInternal() async {
        ui.syncing = true
        ui.runningLabel = "正在同步好友…"
        defer {
            ui.syncing = false
            ui.runningLabel = ""
        }
        if !engine.attached {
            addLog("同步失败：App 未在运行，请打开 App 后重试", "error")
            return
        }
        await refreshLoginState()
        if !ui.loggedIn {
            ui.loginNeeded = true
            addLog("同步失败：未检测到抖音登录态，请先点「登录抖音」", "error")
            return
        }
        addLog("正在打开抖音私信页并同步好友…", "info")
        if !(await engine.prepareChat(timeoutMs: 45)) {
            addLog("同步失败：无法打开抖音私信页（网络不可用或页面加载超时）", "error")
            return
        }
        let res = await engine.call("collectContacts", args: ["maxRounds": 80], timeout: 190)
        let envOk = res["ok"] as? Bool ?? false
        let data: [String: Any] = envOk ? (res["data"] as? [String: Any] ?? [:]) : [:]
        if !envOk || !(data["ok"] as? Bool ?? false) {
            if data["needLogin"] as? Bool == true { ui.loginNeeded = true }
            let err: String
            if !envOk {
                err = res["error"] as? String ?? "页面脚本异常"
            } else {
                err = data["error"] as? String ?? "未读取到好友"
            }
            addLog("同步失败：\(err)", "error")
            return
        }

        let items = data["items"] as? [[String: Any]] ?? []
        var oldByName: [String: Friend] = [:]
        for f in ui.friends { oldByName[f.name] = f }

        var fresh: [Friend] = []
        var seen = Set<String>()
        for o in items {
            let name = (o["name"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            if name.isEmpty || seen.contains(name) { continue }
            seen.insert(name)
            let old = oldByName[name]
            fresh.append(Friend(
                name: name,
                streak: o["streak"] as? Int ?? 0,
                avatar: o["avatar"] as? String ?? "",
                selected: old?.selected ?? false,
                customMessage: old?.customMessage ?? "",
                lastStatus: old?.lastStatus ?? "",
                lastError: old?.lastError ?? "",
                lastMessage: old?.lastMessage ?? "",
                lastSentAt: old?.lastSentAt ?? 0
            ))
        }
        ui.friends = fresh
        ui.loginNeeded = false
        store.saveFriends(fresh)
        addLog("已同步 \(fresh.count) 位好友，其中火花好友 \(fresh.filter { $0.streak > 0 }.count) 位；已勾选 \(fresh.filter { $0.selected }.count) 位", "ok")
        if fresh.isEmpty {
            addLog("同步结果为空：请确认抖音私信列表有会话，或稍后重试", "warn")
        }
    }
}
