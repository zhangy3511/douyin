package com.streakkeeper.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.streakkeeper.app.ui.FkPageBg
import com.streakkeeper.app.ui.FriendsScreen
import com.streakkeeper.app.ui.HomeScreen
import com.streakkeeper.app.ui.LogsScreen
import com.streakkeeper.app.ui.SettingsScreen
import com.streakkeeper.app.ui.StreakTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.ZoneId

/** Robolectric 原生渲染截图：检查各页面排版（不依赖模拟器）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File(System.getProperty("streak.shots") ?: "build/screenshots")

    private fun millis(dt: LocalDateTime): Long = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun fakeUi(): AppUi {
        val now = LocalDateTime.now()
        val today = Planner.todayKey(now)
        val friends = listOf(
            Friend("小满", 81, "", selected = true, customMessage = "早安，今天也要一起续火🔥", lastStatus = "ok", lastMessage = "早安，今天也要一起续火🔥", lastSentAt = millis(now.minusMinutes(95))),
            Friend("阿凯", 66, "", selected = true, lastStatus = "failed", lastError = "未能切换到该好友会话（名字不在聊天列表，或页面结构变化）"),
            Friend("柚子", 45, "", selected = true),
            Friend("老周", 120, "", selected = true, lastStatus = "ok", lastMessage = "🔥 续火啦～", lastSentAt = millis(now.minusMinutes(94))),
            Friend("团子", 7, "", selected = true),
            Friend("阿哲", 15, "", selected = true),
            Friend("大鹏", 0, "", selected = false),
            Friend("小鹿", 33, "", selected = false),
        )
        val logs = listOf(
            RunLog(System.currentTimeMillis() - 1_000L, "本轮结束：部分失败 · 成功 2 位 · 失败 1 位 · 今日已续 1 位", "warn"),
            RunLog(System.currentTimeMillis() - 4_000L, "❌ 阿凯：未能切换到该好友会话（名字不在聊天列表，或页面结构变化）", "error"),
            RunLog(System.currentTimeMillis() - 20_000L, "✅ 老周：已续火（🔥 续火啦～）", "ok"),
            RunLog(System.currentTimeMillis() - 40_000L, "✅ 小满：已续火（早安，今天也要一起续火🔥）", "ok"),
            RunLog(System.currentTimeMillis() - 90_000L, "自动续火到点，开始执行", "info"),
            RunLog(System.currentTimeMillis() - 7_200_000L, "已同步 8 位好友（不限火花，全部可勾选）；已勾选 6 位", "ok"),
        )
        val run = RunSummary(
            date = today, kind = "auto", status = "partial",
            okNames = listOf("小满", "老周"),
            failed = listOf("阿凯: 未能切换到该好友会话（名字不在聊天列表，或页面结构变化）"),
            skipped = 1,
            startedAt = System.currentTimeMillis() - 120_000L,
            finishedAt = System.currentTimeMillis() - 60_000L,
        )
        return AppUi(
            friends = friends,
            settings = AppSettings(
                autoEnabled = true, hour = 9, minute = 0, jitterMinutes = 15,
                messages = listOf("🔥 续火啦～", "早安，今天也要一起续火～", "[日期] 的火花不能断🔥"),
                gapMinSeconds = 8, gapMaxSeconds = 15, keepAlive = true, lastAutoDate = today,
            ),
            logs = logs,
            lastRun = run,
            loggedIn = true,
            engineAttached = true,
            serviceRunning = true,
            loginNeeded = false,
        )
    }

    @Test
    fun renderScreens() {
        val ui = fakeUi()
        val repeatUi = ui.copy(settings = ui.settings.copy(repeatSend = true))
        var screen by mutableStateOf("home")
        composeRule.setContent {
            StreakTheme {
                Box(Modifier.fillMaxSize().background(FkPageBg)) {
                    key(screen) {
                        when (screen) {
                            "home" -> HomeScreen(ui, {}, {}, {}, {}, Modifier.fillMaxSize())
                            "home_repeat" -> HomeScreen(repeatUi, {}, {}, {}, {}, Modifier.fillMaxSize())
                            "home_login" -> HomeScreen(ui.copy(loggedIn = false, loginNeeded = true, lastRun = null), {}, {}, {}, {}, Modifier.fillMaxSize())
                            "friends" -> FriendsScreen(ui, {}, {}, {}, {}, Modifier.fillMaxSize())
                            "friends_repeat" -> FriendsScreen(repeatUi, {}, {}, {}, {}, Modifier.fillMaxSize())
                            "logs" -> LogsScreen(ui, {}, Modifier.fillMaxSize())
                            "settings" -> SettingsScreen(
                                ui = ui,
                                onAutoEnabled = {}, onTime = { _, _ -> }, onJitter = {}, onMessages = {}, onGap = { _, _ -> },
                                onRepeatSend = {}, onKeepAlive = {}, onRequestNotification = {}, onBatterySettings = {}, onAppSettings = {},
                                onResetToday = {}, onClearLogs = {}, modifier = Modifier.fillMaxSize(),
                            )
                            "settings_repeat" -> SettingsScreen(
                                ui = repeatUi,
                                onAutoEnabled = {}, onTime = { _, _ -> }, onJitter = {}, onMessages = {}, onGap = { _, _ -> },
                                onRepeatSend = {}, onKeepAlive = {}, onRequestNotification = {}, onBatterySettings = {}, onAppSettings = {},
                                onResetToday = {}, onClearLogs = {}, modifier = Modifier.fillMaxSize(),
                            )
                            else -> Box(Modifier.fillMaxSize().background(FkPageBg))
                        }
                    }
                }
            }
        }

        capture("android_home")
        screen = "home_repeat"; capture("android_home_repeat")
        screen = "home_login"; capture("android_home_login")
        screen = "friends"; capture("android_friends")
        screen = "friends_repeat"; capture("android_friends_repeat")
        screen = "logs"; capture("android_logs")
        screen = "settings"; capture("android_settings")
        composeRule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 100f, durationMillis = 400) }
        capture("android_settings_more")
        composeRule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 100f, durationMillis = 400) }
        capture("android_settings_bottom")
        screen = "settings_repeat"; capture("android_settings_repeat")
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        var bitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val view = composeRule.activity.window.decorView
            if (view.width <= 0 || view.height <= 0) {
                val width = 1170
                val height = 2532
                view.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, width, height)
            }
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(AndroidColor.rgb(247, 242, 236))
            view.draw(canvas)
            bitmap = bmp
        }
        val result = bitmap ?: error("capture failed: $name")
        outDir.mkdirs()
        FileOutputStream(File(outDir, "$name.png")).use { out ->
            result.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        println("saved $name ${result.width}x${result.height}")
    }
}
