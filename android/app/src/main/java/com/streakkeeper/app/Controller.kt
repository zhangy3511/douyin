package com.streakkeeper.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * 业务总控：登录态、同步好友、每日自动/手动续火、日志与持久化。
 * 所有状态通过 [ui] 暴露给 Compose 界面与前台服务。
 */
class StreakController(private val app: StreakApp) {
    private val store: PrefsStore = app.store
    private val engine: AutomationEngine = app.engine
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _ui = MutableStateFlow(store.load())
    val ui: StateFlow<AppUi> = _ui.asStateFlow()

    private var runJob: Job? = null
    private var syncJob: Job? = null
    private val ticking = AtomicBoolean(false)
    private var serviceRunning = KeepAliveService.running

    init {
        _ui.update { it.copy(serviceRunning = serviceRunning) }
    }

    // ───────────────────────── 基础状态更新 ─────────────────────────

    private fun refreshLoginState() {
        val logged = engine.hasSessionCookie()
        val attached = engine.isAttached
        val cur = _ui.value
        if (cur.loggedIn != logged || cur.engineAttached != attached || cur.serviceRunning != serviceRunning) {
            _ui.update {
                it.copy(
                    loggedIn = logged,
                    engineAttached = attached,
                    serviceRunning = serviceRunning,
                    loginNeeded = if (logged) false else it.loginNeeded,
                )
            }
        }
    }

    fun setServiceRunning(running: Boolean) {
        serviceRunning = running
        _ui.update { it.copy(serviceRunning = running) }
    }

    private fun updateSettings(newSettings: AppSettings) {
        _ui.update { it.copy(settings = newSettings) }
        store.saveSettings(newSettings)
    }

    private fun updateFriend(name: String, transform: (Friend) -> Friend) {
        val list = _ui.value.friends.map { if (it.name == name) transform(it) else it }
        _ui.update { it.copy(friends = list) }
        store.saveFriends(list)
    }

    fun addLog(text: String, level: String = "info") {
        val logs = (listOf(RunLog(System.currentTimeMillis(), text, level)) + _ui.value.logs)
            .take(PrefsStore.MAX_LOGS)
        _ui.update { it.copy(logs = logs) }
        store.saveLogs(logs)
    }

    fun ongoingText(): String {
        val u = _ui.value
        val now = LocalDateTime.now()
        return when {
            u.running -> u.runningLabel.ifBlank { "正在续火…" }
            u.syncing -> "正在同步好友…"
            !u.settings.autoEnabled -> "自动续火已关闭 · 点击打开 App"
            !u.loggedIn -> "登录已过期 · 请打开 App 重新登录"
            !engine.isAttached -> "等待打开 App 执行今天的续火"
            else -> {
                val done = u.friends.count { it.selected && Planner.isDoneToday(it, now) }
                "今日已续 $done/${u.selectedCount} · ${Planner.nextRunShort(u.settings, now)}"
            }
        }
    }

    // ───────────────────────── 生命周期回调 ─────────────────────────

    /** MainActivity 的常驻 WebView 已创建且页面可见时调用。 */
    fun onEngineAttached() {
        refreshLoginState()
        val u = _ui.value
        val today = Planner.todayKey()
        val run = u.lastRun
        val s = u.settings
        // 之前因为 App 未运行 / 登录失效而错过今天的自动续火 → 条件恢复后自动补跑
        val missedToday = s.autoEnabled && s.lastAutoDate == today && run?.date == today &&
            (run.status == "not_running" || (run.status == "login_required" && u.loggedIn))
        if (missedToday) {
            updateSettings(s.copy(lastAutoDate = ""))
            addLog("App 已就绪，恢复今天的自动续火", "info")
        }
    }

    /** 登录页关闭后调用：刷新 Cookie、重载常驻 WebView。 */
    fun onLoginFinished() {
        runCatching { android.webkit.CookieManager.getInstance().flush() }
        engine.reloadChat()
        val logged = engine.hasSessionCookie()
        _ui.update {
            it.copy(
                loggedIn = logged,
                engineAttached = engine.isAttached,
                serviceRunning = serviceRunning,
                loginNeeded = if (logged) false else it.loginNeeded,
            )
        }
        if (logged) {
            addLog("抖音登录成功", "ok")
            val today = Planner.todayKey()
            val s = _ui.value.settings
            val run = _ui.value.lastRun
            if (s.lastAutoDate == today && run?.date == today && (run.status == "login_required" || run.status == "not_running")) {
                updateSettings(s.copy(lastAutoDate = ""))
                addLog("登录已恢复，今天的自动续火将自动补跑", "info")
            }
        } else {
            _ui.update { it.copy(loginNeeded = true) }
            addLog("尚未检测到抖音登录态；如已扫码，请等页面跳转后再点「已完成」", "warn")
        }
    }

    // ───────────────────────── 好友选择与文案 ─────────────────────────

    fun toggleFriend(name: String) {
        updateFriend(name) { it.copy(selected = !it.selected) }
    }

    fun setAllSelected(selected: Boolean) {
        val list = _ui.value.friends.map { it.copy(selected = selected) }
        _ui.update { it.copy(friends = list) }
        store.saveFriends(list)
    }

    fun setCustomMessage(name: String, text: String) {
        updateFriend(name) { it.copy(customMessage = text.trim()) }
    }

    fun clearTodayMarks() {
        val list = _ui.value.friends.map {
            if (it.lastSentAt > 0L || it.lastStatus.isNotEmpty()) it.copy(lastSentAt = 0L, lastStatus = "", lastError = "") else it
        }
        _ui.update { it.copy(friends = list) }
        store.saveFriends(list)
        addLog("已重置今日已续标记，可手动重新续火（自动任务今天不会重复跑）", "info")
    }

    fun clearLogs() {
        _ui.update { it.copy(logs = emptyList()) }
        store.saveLogs(emptyList())
    }

    // ───────────────────────── 设置 ─────────────────────────

    fun setAutoEnabled(enabled: Boolean) = updateSettings(_ui.value.settings.copy(autoEnabled = enabled))

    fun setTime(hour: Int, minute: Int) = updateSettings(
        _ui.value.settings.copy(hour = hour.coerceIn(0, 23), minute = minute.coerceIn(0, 59))
    )

    fun setJitter(minutes: Int) = updateSettings(_ui.value.settings.copy(jitterMinutes = minutes.coerceIn(0, 180)))

    fun setMessages(rawLines: List<String>) {
        // 允许编辑过程中出现空行；真正发送时由 Planner.effectiveMessages 过滤并回退默认文案
        updateSettings(_ui.value.settings.copy(messages = rawLines.ifEmpty { listOf("") }))
    }

    fun setGap(minSeconds: Int, maxSeconds: Int) {
        val min = minSeconds.coerceIn(2, 120)
        val max = maxSeconds.coerceIn(min, 180)
        updateSettings(_ui.value.settings.copy(gapMinSeconds = min, gapMaxSeconds = max))
    }

    /** 切换「允许重复发送」：开启后同一天内已续过的好友也会再次发送。 */
    fun setRepeatSend(enabled: Boolean) {
        updateSettings(_ui.value.settings.copy(repeatSend = enabled))
        addLog(
            if (enabled) "已开启重复发送：同一天内可以再次发给已续过的好友"
            else "已关闭重复发送：今日已续的好友当天不再重复发送",
            "info",
        )
    }

    /** 切换常驻模式：持久化并立即启动/停止前台服务。 */
    fun setKeepAlive(enabled: Boolean) {
        updateSettings(_ui.value.settings.copy(keepAlive = enabled))
        if (enabled) KeepAliveService.start(app) else KeepAliveService.stop(app)
        addLog(if (enabled) "已开启常驻模式" else "已关闭常驻模式", "info")
    }

    // ───────────────────────── 自动/手动续火 ─────────────────────────

    /** 前台服务与界面定时调用：到点且今天未自动跑过则启动一次自动续火。 */
    fun tick() {
        val s = _ui.value.settings
        if (!s.autoEnabled) return
        val now = LocalDateTime.now()
        if (!Planner.isAutoDue(s, now)) return
        if (!ticking.compareAndSet(false, true)) return
        try {
            val today = Planner.todayKey(now)
            // 自动任务每天只尝试一次（无论结果如何；失败后用户可手动「立即续火」）
            updateSettings(s.copy(lastAutoDate = today))
            if (_ui.value.running || _ui.value.syncing) return // 手动任务正在执行，视为已覆盖今天
            val ts = System.currentTimeMillis()
            if (!engine.isAttached) {
                val summary = RunSummary(
                    date = today, kind = "auto", status = "not_running",
                    note = "App 未在运行，未能自动续火；打开 App 后会自动补跑今天的续火",
                    startedAt = ts, finishedAt = ts,
                )
                _ui.update { it.copy(lastRun = summary) }
                store.saveLastRun(summary)
                addLog("自动续火未执行：App 未运行（常驻 WebView 已关闭）", "warn")
                Notifications.notifyResult(app, "自动续火未执行", "请打开「续火常驻」App；打开后会自动补跑今天的续火")
                return
            }
            refreshLoginState()
            if (!_ui.value.loggedIn) {
                val summary = RunSummary(
                    date = today, kind = "auto", status = "login_required",
                    note = "登录态已过期，未能自动续火；请重新登录后点「立即续火」",
                    startedAt = ts, finishedAt = ts,
                )
                _ui.update { it.copy(lastRun = summary, loginNeeded = true) }
                store.saveLastRun(summary)
                addLog("自动续火未执行：登录已过期，请重新登录", "warn")
                Notifications.notifyResult(app, "需要重新登录抖音", "登录态已过期，今日自动续火未执行；打开 App 扫码登录后点「立即续火」")
                return
            }
            launchRun(manual = false)
        } finally {
            ticking.set(false)
        }
    }

    fun launchRun(manual: Boolean) {
        if (runJob?.isActive == true || syncJob?.isActive == true) return
        runJob = scope.launch { runInternal(manual) }
    }

    private suspend fun runInternal(manual: Boolean) {
        val kind = if (manual) "manual" else "auto"
        val startedAt = System.currentTimeMillis()
        val date = Planner.todayKey()
        _ui.update { it.copy(running = true, runningLabel = if (manual) "正在续火…" else "自动续火中…") }
        val okNames = mutableListOf<String>()
        val failed = mutableListOf<String>()
        var skipped = 0
        try {
            if (!engine.isAttached) {
                finish(summary(date, kind, "not_running", okNames, failed, skipped, "App 未在运行，请打开 App 后点击「立即续火」", startedAt), manual)
                return
            }
            refreshLoginState()
            if (!_ui.value.loggedIn) {
                _ui.update { it.copy(loginNeeded = true) }
                finish(summary(date, kind, "login_required", okNames, failed, skipped, "未检测到抖音登录态，请点「登录抖音」扫码登录", startedAt), manual)
                return
            }
            addLog(if (manual) "手动续火开始" else "自动续火到点，开始执行", "info")

            if (!engine.prepareChat(45_000)) {
                finish(summary(date, kind, "failed", okNames, failed, skipped, "无法打开抖音私信页（网络不可用或页面加载超时）", startedAt), manual)
                return
            }
            _ui.update { it.copy(runningLabel = "正在检查抖音登录态…") }
            val probeRes = engine.call("probe", JSONObject(), 20_000)
            val pdata = if (probeRes.optBoolean("ok", false)) probeRes.optJSONObject("data") ?: JSONObject() else JSONObject()
            val plogin = pdata.optJSONObject("login") ?: JSONObject()
            if (plogin.optBoolean("needLogin", false)) {
                _ui.update { it.copy(loginNeeded = true) }
                val why = plogin.optString("reason", "页面要求重新登录")
                finish(summary(date, kind, "login_required", okNames, failed, skipped, why, startedAt), manual)
                return
            }

            val now = LocalDateTime.now()
            val allSelected = _ui.value.friends.filter { it.selected }
            val pick = Planner.pickTargets(allSelected, _ui.value.settings, now)
            skipped = pick.skipped
            val targets = pick.targets
            if (targets.isEmpty()) {
                val note = when {
                    allSelected.isEmpty() -> "还没有勾选要续火的好友，请到「好友」页同步并勾选"
                    else -> "今日已续 $skipped 位，无需重复发送"
                }
                finish(summary(date, kind, "no_targets", okNames, failed, skipped, note, startedAt), manual)
                return
            }
            if (_ui.value.settings.repeatSend && skipped > 0) {
                addLog("已开启重复发送：本轮仍会发给今日已续的 $skipped 位好友", "info")
            }

            val s = _ui.value.settings
            for ((index, target) in targets.withIndex()) {
                _ui.update { it.copy(runningLabel = "正在续火 ${target.name}（${index + 1}/${targets.size}）") }
                val msg = target.customMessage.trim().ifEmpty {
                    Planner.buildMessage(Planner.effectiveMessages(s), target.lastMessage, LocalDateTime.now())
                }
                val res = engine.call(
                    "sendTo",
                    JSONObject().put("name", target.name).put("message", msg),
                    185_000,
                )
                val envOk = res.optBoolean("ok", false)
                val data = if (envOk) res.optJSONObject("data") ?: JSONObject() else JSONObject()
                val ok = envOk && data.optBoolean("ok", false)
                val why = when {
                    !envOk -> res.optString("error", "页面脚本异常")
                    else -> data.optString("why", if (ok) "ok" else "未知原因")
                }
                val needLogin = envOk && data.optBoolean("needLogin", false)
                val rateLimited = envOk && data.optBoolean("rateLimited", false)
                updateFriend(target.name) { cur ->
                    if (ok) {
                        cur.copy(lastStatus = "ok", lastError = "", lastMessage = msg, lastSentAt = System.currentTimeMillis())
                    } else {
                        cur.copy(lastStatus = "failed", lastError = why)
                    }
                }
                if (ok) {
                    okNames.add(target.name)
                    addLog("✅ ${target.name}：已续火（$msg）", "ok")
                } else {
                    failed.add("${target.name}: $why")
                    addLog("❌ ${target.name}：$why", "error")
                }
                if (needLogin || why.contains("登录态")) {
                    _ui.update { it.copy(loginNeeded = true) }
                    finish(summary(date, kind, "login_required", okNames, failed, skipped, "登录态失效，已停止本轮；请重新登录后点「立即续火」", startedAt), manual)
                    return
                }
                if (rateLimited) {
                    finish(summary(date, kind, "rate_limited", okNames, failed, skipped, "触发抖音风控/验证提示，已停止本轮；建议稍后再试", startedAt), manual)
                    return
                }
                if (index < targets.lastIndex) {
                    val minS = s.gapMinSeconds.coerceAtLeast(2)
                    val maxS = s.gapMaxSeconds.coerceAtLeast(minS)
                    val gap = minS + Random.nextInt(maxS - minS + 1)
                    if (manual) addLog("等待 $gap 秒后续下一位…", "info")
                    delay(gap * 1000L)
                }
            }
            val status = when {
                failed.isEmpty() && okNames.isNotEmpty() -> "ok"
                okNames.isNotEmpty() -> "partial"
                else -> "failed"
            }
            finish(summary(date, kind, status, okNames, failed, skipped, "", startedAt), manual)
        } catch (e: CancellationException) {
            addLog("续火被取消", "warn")
            throw e
        } catch (e: Exception) {
            addLog("续火异常：${e.message ?: e.javaClass.simpleName}", "error")
            finish(
                summary(date, kind, "failed", okNames, failed + listOf("_系统: ${e.message ?: "未知异常"}"), skipped, "执行异常", startedAt),
                manual,
            )
        } finally {
            _ui.update { it.copy(running = false, runningLabel = "") }
            refreshLoginState()
        }
    }

    private fun summary(
        date: String, kind: String, status: String,
        okNames: List<String>, failed: List<String>, skipped: Int, note: String, startedAt: Long,
    ): RunSummary = RunSummary(
        date = date, kind = kind, status = status,
        okNames = okNames.toList(), failed = failed.toList(), skipped = skipped,
        note = note, startedAt = startedAt, finishedAt = System.currentTimeMillis(),
    )

    private fun finish(summary: RunSummary, manual: Boolean) {
        _ui.update {
            it.copy(
                lastRun = summary,
                running = false,
                runningLabel = "",
                loginNeeded = it.loginNeeded || summary.status == "login_required",
            )
        }
        store.saveLastRun(summary)
        val detail = Planner.summaryLine(summary) + if (summary.note.isNotBlank()) "（${summary.note}）" else ""
        addLog("本轮结束：${Planner.statusLabel(summary.status)} · $detail", if (Planner.statusIsGood(summary.status)) "ok" else "warn")
        val title = when (summary.status) {
            "ok" -> "今日续火完成 🔥"
            "no_targets" -> "今日无需续火"
            "login_required" -> "需要重新登录抖音"
            "rate_limited" -> "触发风控，续火已停止"
            "not_running" -> "续火未执行"
            else -> "续火未完成"
        }
        val text = buildString {
            append(Planner.summaryLine(summary))
            if (summary.note.isNotBlank()) append(" · ").append(summary.note)
            if (summary.failed.isNotEmpty()) append(" · ").append(summary.failed.first())
        }
        Notifications.notifyResult(app, title, text)
    }

    // ───────────────────────── 同步好友 ─────────────────────────

    fun launchSync() {
        if (runJob?.isActive == true || syncJob?.isActive == true) return
        syncJob = scope.launch { syncInternal() }
    }

    private suspend fun syncInternal() {
        _ui.update { it.copy(syncing = true, runningLabel = "正在同步好友…") }
        try {
            if (!engine.isAttached) {
                addLog("同步失败：App 未在运行，请打开 App 后重试", "error")
                return
            }
            refreshLoginState()
            if (!_ui.value.loggedIn) {
                _ui.update { it.copy(loginNeeded = true) }
                addLog("同步失败：未检测到抖音登录态，请先点「登录抖音」", "error")
                return
            }
            addLog("正在打开抖音私信页并同步好友…", "info")
            if (!engine.prepareChat(45_000)) {
                addLog("同步失败：无法打开抖音私信页（网络不可用或页面加载超时）", "error")
                return
            }
            val res = engine.call("collectContacts", JSONObject().put("maxRounds", 80), 190_000)
            val envOk = res.optBoolean("ok", false)
            val data = if (envOk) res.optJSONObject("data") ?: JSONObject() else JSONObject()
            if (!envOk || !data.optBoolean("ok", false)) {
                val needLogin = data.optBoolean("needLogin", false)
                val err = when {
                    !envOk -> res.optString("error", "页面脚本异常")
                    else -> data.optString("error", "未读取到好友")
                }
                if (needLogin) _ui.update { it.copy(loginNeeded = true) }
                addLog("同步失败：$err", "error")
                return
            }
            val arr: JSONArray = data.optJSONArray("items") ?: JSONArray()
            val oldByName = _ui.value.friends.associateBy { it.name }
            val fresh = mutableListOf<Friend>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name").trim()
                if (name.isEmpty()) continue
                val old = oldByName[name]
                fresh.add(
                    Friend(
                        name = name,
                        streak = o.optInt("streak", 0),
                        avatar = o.optString("avatar", ""),
                        selected = old?.selected ?: false,
                        customMessage = old?.customMessage ?: "",
                        lastStatus = old?.lastStatus ?: "",
                        lastError = old?.lastError ?: "",
                        lastMessage = old?.lastMessage ?: "",
                        lastSentAt = old?.lastSentAt ?: 0L,
                    )
                )
            }
            val merged = fresh.distinctBy { it.name }
            _ui.update { it.copy(friends = merged, loginNeeded = false) }
            store.saveFriends(merged)
            addLog("已同步 ${merged.size} 位好友（不限火花，全部可勾选）；已勾选 ${merged.count { it.selected }} 位", "ok")
            if (merged.isEmpty()) {
                addLog("同步结果为空：请确认抖音私信列表有会话，或稍后重试", "warn")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            addLog("同步异常：${e.message ?: e.javaClass.simpleName}", "error")
        } finally {
            _ui.update { it.copy(syncing = false, runningLabel = "") }
            refreshLoginState()
        }
    }
}
