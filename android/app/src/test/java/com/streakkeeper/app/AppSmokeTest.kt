package com.streakkeeper.app

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 冒烟：MainActivity 能正常创建（含常驻 WebView 舞台）、布局并销毁，不崩溃。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class AppSmokeTest {
    @Test
    fun launchMainActivity_doesNotCrash() {
        val app = ApplicationProvider.getApplicationContext<StreakApp>()
        // 关闭自动任务与常驻服务，避免测试期间真的到点触发网络请求
        app.controller.setAutoEnabled(false)
        app.controller.setKeepAlive(false)

        val activityController = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = activityController.get()
        assertFalse(activity.isFinishing)

        activityController.pause().stop().destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
