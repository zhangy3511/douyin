package com.streakkeeper.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.random.Random

/** 一位从抖音私信列表同步来的好友（是否带火花都算，统一可勾选发送）。 */
data class Friend(
    val name: String,
    val streak: Int = 0,
    val avatar: String = "",
    val selected: Boolean = false,
    val customMessage: String = "",
    val lastStatus: String = "",      // "" 未续 / "ok" 已续 / "failed" 失败
    val lastError: String = "",
    val lastMessage: String = "",
    val lastSentAt: Long = 0L,
) {
    val id: String get() = name

    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("streak", streak)
        .put("avatar", avatar)
        .put("selected", selected)
        .put("customMessage", customMessage)
        .put("lastStatus", lastStatus)
        .put("lastError", lastError)
        .put("lastMessage", lastMessage)
        .put("lastSentAt", lastSentAt)

    companion object {
        fun fromJson(o: JSONObject): Friend = Friend(
            name = o.optString("name").trim(),
            streak = o.optInt("streak", 0),
            avatar = o.optString("avatar", ""),
            selected = o.optBoolean("selected", false),
            customMessage = o.optString("customMessage", ""),
            lastStatus = o.optString("lastStatus", ""),
            lastError = o.optString("lastError", ""),
            lastMessage = o.optString("lastMessage", ""),
            lastSentAt = o.optLong("lastSentAt", 0L),
        )
    }
}

/** 全局设置。messages 每项是一条文案模板，发送时随机选一条。 */
data class AppSettings(
    val autoEnabled: Boolean = true,
    val hour: Int = 9,
    val minute: Int = 0,
    val jitterMinutes: Int = 15,
    val messages: List<String> = listOf("🔥 续火啦～"),
    val gapMinSeconds: Int = 8,
    val gapMaxSeconds: Int = 15,
    val keepAlive: Boolean = true,
    val repeatSend: Boolean = false, // 允许重复发送：同一天内已续过的好友再次执行时照常发送
    val lastAutoDate: String = "",   // yyyy-MM-dd：自动任务今天是否已经尝试过
) {
    fun toJson(): JSONObject = JSONObject()
        .put("autoEnabled", autoEnabled)
        .put("hour", hour)
        .put("minute", minute)
        .put("jitterMinutes", jitterMinutes)
        .put("messages", JSONArray(messages))
        .put("gapMinSeconds", gapMinSeconds)
        .put("gapMaxSeconds", gapMaxSeconds)
        .put("keepAlive", keepAlive)
        .put("repeatSend", repeatSend)
        .put("lastAutoDate", lastAutoDate)

    companion object {
        fun fromJson(o: JSONObject): AppSettings {
            val msgs = mutableListOf<String>()
            o.optJSONArray("messages")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotBlank()) msgs.add(s)
                }
            }
            return AppSettings(
                autoEnabled = o.optBoolean("autoEnabled", true),
                hour = o.optInt("hour", 9).coerceIn(0, 23),
                minute = o.optInt("minute", 0).coerceIn(0, 59),
                jitterMinutes = o.optInt("jitterMinutes", 15).coerceIn(0, 180),
                messages = msgs.ifEmpty { listOf("🔥 续火啦～") },
                gapMinSeconds = o.optInt("gapMinSeconds", 8).coerceIn(2, 120),
                gapMaxSeconds = o.optInt("gapMaxSeconds", 15).coerceIn(2, 180),
                keepAlive = o.optBoolean("keepAlive", true),
                repeatSend = o.optBoolean("repeatSend", false),
                lastAutoDate = o.optString("lastAutoDate", ""),
            )
        }
    }
}

data class RunLog(
    val time: Long,
    val text: String,
    val level: String = "info", // info / ok / warn / error
) {
    fun toJson(): JSONObject = JSONObject().put("time", time).put("text", text).put("level", level)
    companion object {
        fun fromJson(o: JSONObject): RunLog = RunLog(
            time = o.optLong("time", 0L),
            text = o.optString("text", ""),
            level = o.optString("level", "info"),
        )
    }
}

/** 一次续火执行的总结。status: ok / partial / failed / login_required / rate_limited / not_running / no_targets / timeout */
data class RunSummary(
    val date: String = "",
    val kind: String = "manual", // auto / manual
    val status: String = "",
    val okNames: List<String> = emptyList(),
    val failed: List<String> = emptyList(), // "name: reason"
    val skipped: Int = 0,
    val note: String = "",
    val startedAt: Long = 0L,
    val finishedAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("date", date)
        .put("kind", kind)
        .put("status", status)
        .put("okNames", JSONArray(okNames))
        .put("failed", JSONArray(failed))
        .put("skipped", skipped)
        .put("note", note)
        .put("startedAt", startedAt)
        .put("finishedAt", finishedAt)

    companion object {
        fun fromJson(o: JSONObject): RunSummary {
            fun strList(key: String): List<String> {
                val out = mutableListOf<String>()
                o.optJSONArray(key)?.let { arr -> for (i in 0 until arr.length()) out.add(arr.optString(i, "")) }
                return out
            }
            return RunSummary(
                date = o.optString("date", ""),
                kind = o.optString("kind", "manual"),
                status = o.optString("status", ""),
                okNames = strList("okNames"),
                failed = strList("failed"),
                skipped = o.optInt("skipped", 0),
                note = o.optString("note", ""),
                startedAt = o.optLong("startedAt", 0L),
                finishedAt = o.optLong("finishedAt", 0L),
            )
        }
    }
}

/** 整个界面渲染所需的不可变状态快照。 */
data class AppUi(
    val friends: List<Friend> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val logs: List<RunLog> = emptyList(),
    val lastRun: RunSummary? = null,
    val loggedIn: Boolean = false,
    val engineAttached: Boolean = false,
    val running: Boolean = false,
    val runningLabel: String = "",
    val syncing: Boolean = false,
    val serviceRunning: Boolean = false,
    val loginNeeded: Boolean = false,
) {
    val selectedCount: Int get() = friends.count { it.selected }
}

/** 一轮续火的目标好友与跳过数量（默认跳过今日已续；开启重复发送后全部发送）。 */
data class TargetPick(val targets: List<Friend>, val skipped: Int)

/** 纯逻辑：时间、随机延迟、文案、今日是否已续。不依赖 Android，可直接单测。 */
object Planner {
    private val clockFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val mdFmt = DateTimeFormatter.ofPattern("MM月dd日")
    private const val DEFAULT_MSG = "🔥 续火啦～"

    fun todayKey(now: LocalDateTime = LocalDateTime.now()): String = now.toLocalDate().toString()

    fun dateKey(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (epochMillis <= 0L) return ""
        return Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toString()
    }

    fun isDoneToday(friend: Friend, now: LocalDateTime = LocalDateTime.now()): Boolean =
        friend.lastSentAt > 0L && friend.lastStatus == "ok" && dateKey(friend.lastSentAt) == todayKey(now)

    /**
     * 选出本轮要发送的好友。
     * - 默认：跳过今天已经续过的好友，避免同一天重复发送。
     * - settings.repeatSend = true：所有已勾选好友都发送，即使今天已经续过。
     */
    fun pickTargets(
        selected: List<Friend>,
        settings: AppSettings,
        now: LocalDateTime = LocalDateTime.now(),
    ): TargetPick {
        if (settings.repeatSend) return TargetPick(selected, 0)
        val skipped = selected.count { isDoneToday(it, now) }
        return TargetPick(selected.filter { !isDoneToday(it, now) }, skipped)
    }

    fun effectiveMessages(settings: AppSettings): List<String> =
        settings.messages.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(DEFAULT_MSG) }

    /** 模板变量：[日期] → 12月26日，[时间] → 09:00。 */
    fun renderTemplate(template: String, now: LocalDateTime = LocalDateTime.now()): String =
        template.replace("[日期]", now.format(mdFmt)).replace("[时间]", now.format(clockFmt)).trim()

    /** 与云端一致的文案轮换：优先选与上次不同的模板；都不同则随机。 */
    fun buildMessage(
        templates: List<String>,
        lastMessage: String,
        now: LocalDateTime = LocalDateTime.now(),
        random: Random = Random.Default,
    ): String {
        val rendered = templates.map { renderTemplate(it, now) }.filter { it.isNotEmpty() }
            .ifEmpty { listOf(renderTemplate(DEFAULT_MSG, now)) }
        val different = rendered.filter { it != lastMessage }
        return if (different.isNotEmpty()) different[random.nextInt(different.size)] else rendered[random.nextInt(rendered.size)]
    }

    /**
     * 每天在设定时间之后随机延迟 0..jitter 分钟触发。用日期做种子，结果当天固定：
     * 服务重启、进程重建后仍知道今天的准确目标时间，不会重复随机。
     */
    fun dailyJitter(date: LocalDate, jitterMinutes: Int): Int {
        if (jitterMinutes <= 0) return 0
        val seed = date.toEpochDay() * 7919L + 104729L
        val mixed = seed xor (seed ushr 17) xor (seed * 31L)
        return (abs(mixed) % (jitterMinutes + 1L)).toInt()
    }

    fun targetTime(settings: AppSettings, date: LocalDate): LocalDateTime =
        date.atTime(settings.hour, settings.minute).plusMinutes(dailyJitter(date, settings.jitterMinutes).toLong())

    /** 今天是否到点且今天还没自动跑过。错过时间（如 App 后开）当天仍会补跑。 */
    fun isAutoDue(settings: AppSettings, now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (!settings.autoEnabled) return false
        if (settings.lastAutoDate == todayKey(now)) return false
        return !now.isBefore(targetTime(settings, now.toLocalDate()))
    }

    /** 时间窗文案：无延迟 → "09:00"；有延迟 → "09:00–09:15"。 */
    fun timeRangeLabel(settings: AppSettings): String {
        val start = LocalDate.now().atTime(settings.hour, settings.minute)
        return if (settings.jitterMinutes > 0) {
            "${settings.hour.toString().padStart(2, '0')}:${settings.minute.toString().padStart(2, '0')}–" +
                start.plusMinutes(settings.jitterMinutes.toLong()).format(clockFmt)
        } else {
            start.format(clockFmt)
        }
    }

    /** 首页副标题：下一次自动续火时间。 */
    fun nextRunText(settings: AppSettings, now: LocalDateTime = LocalDateTime.now()): String {
        if (!settings.autoEnabled) return "自动续火已关闭"
        val today = now.toLocalDate()
        val range = timeRangeLabel(settings)
        val target = targetTime(settings, today)
        val ranToday = settings.lastAutoDate == todayKey(now)
        return if (!ranToday && now.isBefore(target)) {
            "今天 $range 自动续火"
        } else {
            val tomorrow = today.plusDays(1)
            val t2 = targetTime(settings, tomorrow)
            "明天 ${t2.format(clockFmt)} 自动续火"
        }
    }

    fun nextRunShort(settings: AppSettings, now: LocalDateTime = LocalDateTime.now()): String {
        if (!settings.autoEnabled) return "自动续火已关闭"
        val today = now.toLocalDate()
        val target = targetTime(settings, today)
        if (settings.lastAutoDate == todayKey(now) || !now.isBefore(target)) {
            val t2 = targetTime(settings, today.plusDays(1))
            return "下次 ${t2.format(clockFmt)}"
        }
        return "下次 ${target.format(clockFmt)}"
    }

    fun formatClock(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        return Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDateTime().format(timeFmt)
    }

    fun formatTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        return Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDateTime().format(clockFmt)
    }

    fun statusLabel(status: String): String = when (status) {
        "ok" -> "全部成功"
        "partial" -> "部分失败"
        "failed" -> "执行失败"
        "login_required" -> "登录已失效"
        "rate_limited" -> "触发风控，已停止"
        "not_running" -> "App 未运行"
        "no_targets" -> "今日已全部续过"
        "timeout" -> "执行超时"
        else -> if (status.isBlank()) "尚未执行" else status
    }

    fun statusIsGood(status: String): Boolean = status == "ok" || status == "no_targets"

    fun summaryLine(run: RunSummary): String {
        val parts = mutableListOf<String>()
        if (run.okNames.isNotEmpty()) parts.add("成功 ${run.okNames.size} 位")
        if (run.failed.isNotEmpty()) parts.add("失败 ${run.failed.size} 位")
        if (run.skipped > 0) parts.add("今日已续 ${run.skipped} 位")
        return parts.joinToString(" · ").ifEmpty { statusLabel(run.status) }
    }
}
