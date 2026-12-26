package com.streakkeeper.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLogicTest {

    private val now = LocalDateTime.of(2026, 12, 26, 8, 30, 0)

    private fun millis(dt: LocalDateTime): Long =
        dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun renderTemplate_replacesDateAndTimeVariables() {
        val out = Planner.renderTemplate("【[日期] [时间]】续火啦🔥", LocalDateTime.of(2026, 12, 26, 9, 5))
        assertEquals("【12月26日 09:05】续火啦🔥", out)
    }

    @Test
    fun buildMessage_avoidsRepeatingLastMessage() {
        val templates = listOf("A", "B", "C")
        repeat(50) { seed ->
            val picked = Planner.buildMessage(templates, lastMessage = "B", now = now, random = Random(seed))
            assertTrue(picked != "B")
        }
        // 只有一条文案时只能重复
        assertEquals("A", Planner.buildMessage(listOf("A"), "A", now))
    }

    @Test
    fun buildMessage_fallsBackToDefaultWhenEmpty() {
        val picked = Planner.buildMessage(listOf("", "   "), "", now)
        assertEquals("🔥 续火啦～", picked)
    }

    @Test
    fun dailyJitter_isDeterministicAndWithinRange() {
        val d = LocalDate.of(2026, 12, 26)
        val j1 = Planner.dailyJitter(d, 15)
        val j2 = Planner.dailyJitter(d, 15)
        assertEquals(j1, j2)
        assertTrue(j1 in 0..15)
        assertEquals(0, Planner.dailyJitter(d, 0))
        assertEquals(0, Planner.dailyJitter(d, -5))
        // 跨日期不应永远相同
        val distinct = (1..20).map { Planner.dailyJitter(d.plusDays(it.toLong()), 15) }.toSet()
        assertTrue(distinct.size > 3)
    }

    @Test
    fun isAutoDue_beforeTargetAfterTargetAndOncePerDay() {
        val s = AppSettings(autoEnabled = true, hour = 9, minute = 0, jitterMinutes = 15, lastAutoDate = "")
        val target = Planner.targetTime(s, now.toLocalDate())
        assertTrue(target >= LocalDateTime.of(2026, 12, 26, 9, 0) && target <= LocalDateTime.of(2026, 12, 26, 9, 15))
        assertFalse(Planner.isAutoDue(s, target.minusSeconds(1)))
        assertTrue(Planner.isAutoDue(s, target))
        // 当天已自动尝试过 → 不再触发
        assertFalse(Planner.isAutoDue(s.copy(lastAutoDate = "2026-12-26"), target.plusMinutes(5)))
        // 关闭自动续火 → 永不触发
        assertFalse(Planner.isAutoDue(s.copy(autoEnabled = false), target.plusMinutes(5)))
        // 第二天到点 → 再次触发
        val nextDayTarget = Planner.targetTime(s, now.toLocalDate().plusDays(1))
        assertTrue(Planner.isAutoDue(s.copy(lastAutoDate = "2026-12-26"), nextDayTarget))
    }

    @Test
    fun isAutoDue_catchesUpLaterSameDay() {
        val s = AppSettings(autoEnabled = true, hour = 9, minute = 0, jitterMinutes = 0, lastAutoDate = "")
        assertTrue(Planner.isAutoDue(s, LocalDateTime.of(2026, 12, 26, 22, 50)))
    }

    @Test
    fun nextRunText_handlesTodayTomorrowAndDisabled() {
        val s = AppSettings(autoEnabled = true, hour = 9, minute = 0, jitterMinutes = 0, lastAutoDate = "")
        assertTrue(Planner.nextRunText(s, now).startsWith("今天 "))
        assertTrue(Planner.nextRunText(s.copy(lastAutoDate = "2026-12-26"), now).startsWith("明天 "))
        assertTrue(Planner.nextRunText(s, LocalDateTime.of(2026, 12, 26, 10, 0)).startsWith("明天 "))
        assertEquals("自动续火已关闭", Planner.nextRunText(s.copy(autoEnabled = false), now))
        assertEquals("09:00", Planner.timeRangeLabel(s))
        assertEquals("09:00–09:15", Planner.timeRangeLabel(s.copy(jitterMinutes = 15)))
    }

    @Test
    fun isDoneToday_requiresOkStatusAndSameLocalDay() {
        val sentToday = millis(LocalDateTime.of(2026, 12, 26, 0, 1))
        val sentYesterday = millis(LocalDateTime.of(2026, 12, 25, 23, 59))
        val f = Friend(name = "小满", selected = true, lastStatus = "ok", lastSentAt = sentToday)
        assertTrue(Planner.isDoneToday(f, now))
        assertFalse(Planner.isDoneToday(f.copy(lastSentAt = sentYesterday), now))
        assertFalse(Planner.isDoneToday(f.copy(lastStatus = "failed"), now))
        assertFalse(Planner.isDoneToday(f.copy(lastSentAt = 0L), now))
    }

    @Test
    fun pickTargets_skipsDoneToday_unlessRepeatSend() {
        val sentToday = millis(LocalDateTime.of(2026, 12, 26, 0, 5))
        val sentYesterday = millis(LocalDateTime.of(2026, 12, 25, 23, 0))
        val done = Friend("小满", selected = true, lastStatus = "ok", lastSentAt = sentToday)
        val pending = Friend("阿凯", selected = true)
        val old = Friend("老周", selected = true, lastStatus = "ok", lastSentAt = sentYesterday)

        val normal = Planner.pickTargets(listOf(done, pending, old), AppSettings(repeatSend = false), now)
        assertEquals(listOf("阿凯", "老周"), normal.targets.map { it.name })
        assertEquals(1, normal.skipped)

        val repeat = Planner.pickTargets(listOf(done, pending, old), AppSettings(repeatSend = true), now)
        assertEquals(listOf("小满", "阿凯", "老周"), repeat.targets.map { it.name })
        assertEquals(0, repeat.skipped)

        val none = Planner.pickTargets(emptyList(), AppSettings(repeatSend = true), now)
        assertTrue(none.targets.isEmpty())
        assertEquals(0, none.skipped)
    }

    @Test
    fun summaryLine_andStatusLabels() {
        val run = RunSummary(
            status = "partial",
            okNames = listOf("小满", "阿凯"),
            failed = listOf("柚子: 找不到会话"),
            skipped = 1,
        )
        assertEquals("成功 2 位 · 失败 1 位 · 今日已续 1 位", Planner.summaryLine(run))
        assertEquals("部分失败", Planner.statusLabel("partial"))
        assertTrue(Planner.statusIsGood("ok"))
        assertTrue(Planner.statusIsGood("no_targets"))
        assertFalse(Planner.statusIsGood("failed"))
        assertEquals("尚未执行", Planner.statusLabel(""))
    }

    @Test
    fun models_roundTripJson() {
        val f = Friend(
            name = "小满", streak = 81, avatar = "https://a/b.jpg", selected = true,
            customMessage = "早安", lastStatus = "ok", lastError = "", lastMessage = "🔥",
            lastSentAt = 123456789L,
        )
        val f2 = Friend.fromJson(f.toJson())
        assertEquals(f, f2)

        val s = AppSettings(
            autoEnabled = false, hour = 21, minute = 35, jitterMinutes = 30,
            messages = listOf("A", "B"), gapMinSeconds = 6, gapMaxSeconds = 12,
            keepAlive = false, repeatSend = true, lastAutoDate = "2026-12-26",
        )
        assertEquals(s, AppSettings.fromJson(s.toJson()))

        val run = RunSummary(
            date = "2026-12-26", kind = "auto", status = "ok", okNames = listOf("小满"),
            failed = listOf("阿凯: 超时"), skipped = 2, note = "n", startedAt = 1L, finishedAt = 2L,
        )
        assertEquals(run, RunSummary.fromJson(run.toJson()))

        val l = RunLog(time = 99L, text = "hello", level = "ok")
        assertEquals(l, RunLog.fromJson(l.toJson()))
    }

    @Test
    fun prefsStore_roundTripsEverything() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = PrefsStore(ctx)
        val friends = listOf(
            Friend("小满", 81, selected = true, lastStatus = "ok", lastSentAt = 1234L),
            Friend("阿凯", 0, selected = false),
        )
        val settings = AppSettings(
            autoEnabled = false, hour = 21, minute = 35, jitterMinutes = 30,
            messages = listOf("A", "B"), gapMinSeconds = 6, gapMaxSeconds = 12,
            keepAlive = false, repeatSend = true, lastAutoDate = "2026-12-26",
        )
        val logs = listOf(RunLog(100L, "hello", "ok"), RunLog(200L, "world", "error"))
        val run = RunSummary(date = "2026-12-26", kind = "auto", status = "partial", okNames = listOf("小满"), failed = listOf("阿凯: 超时"), skipped = 1, finishedAt = 999L)
        store.saveFriends(friends)
        store.saveSettings(settings)
        store.saveLogs(logs)
        store.saveLastRun(run)
        val loaded = PrefsStore(ctx).load()
        assertEquals(friends, loaded.friends)
        assertEquals(settings, loaded.settings)
        assertEquals(logs, loaded.logs)
        assertEquals(run, loaded.lastRun)
    }

    @Test
    fun settingsFromJson_toleratesGarbageAndClamps() {
        val s = AppSettings.fromJson(JSONObject().put("hour", 99).put("minute", -3).put("messages", JSONArray().put("x")))
        assertEquals(23, s.hour)
        assertEquals(0, s.minute)
        assertEquals(listOf("x"), s.messages)
        val empty = AppSettings.fromJson(JSONObject().put("messages", JSONArray()))
        assertEquals(listOf("🔥 续火啦～"), empty.messages)
        assertFalse(AppSettings.fromJson(JSONObject()).repeatSend)
        assertTrue(AppSettings.fromJson(JSONObject().put("repeatSend", true)).repeatSend)
    }
}
