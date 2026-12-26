package com.streakkeeper.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.streakkeeper.app.ui.AppRoot
import com.streakkeeper.app.ui.StreakTheme

class MainActivity : ComponentActivity() {
    private val app: StreakApp get() = application as StreakApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            StreakTheme {
                AppRoot(app)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // 用户要求「不关机 + 不退出 App」：打开 App 即恢复常驻前台服务
        if (app.controller.ui.value.settings.keepAlive) KeepAliveService.start(this) else KeepAliveService.stop(this)
    }

    override fun onDestroy() {
        if (isFinishing) {
            // 常驻 WebView 随 Activity 销毁；服务会提示用户重新打开 App
            app.engine.detach()
        }
        super.onDestroy()
    }
}
