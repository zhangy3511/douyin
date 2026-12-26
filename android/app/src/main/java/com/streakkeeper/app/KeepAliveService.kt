package com.streakkeeper.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * 常驻前台服务：
 *  - 显示持续通知（含「立即续火」按钮）
 *  - 每 15 秒检查一次是否到达每日续火时间（到点后交给 StreakController 在常驻 WebView 中执行）
 *  - 持有 PARTIAL_WAKE_LOCK，使锁屏 / 息屏后定时仍能触发
 *
 * 注意：本服务不负责创建 WebView。真正的自动化在 MainActivity 的常驻 WebView 中执行，
 * 因此用户需要「不退出 App」（从最近任务划掉 App 会销毁 WebView，服务会提示重新打开）。
 */
class KeepAliveService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastOngoingText: String = ""

    private val app: StreakApp get() = application as StreakApp

    private val ticker = object : Runnable {
        override fun run() {
            app.engine.resumeTimers()
            runCatching { app.controller.tick() }
            updateOngoing(force = false)
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = app.controller.ongoingText()
        try {
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            ServiceCompat.startForeground(this, Notifications.ONGOING_ID, Notifications.buildOngoing(this, text), type)
        } catch (e: Exception) {
            // Android 12+ 在后台（如开机广播）可能拒绝启动前台服务：此时必须停止，否则系统会判定前台服务启动超时
            runCatching { Notifications.updateOngoing(this, text) }
            runCatching { stopSelf() }
            return START_NOT_STICKY
        }
        lastOngoingText = text
        running = true
        app.controller.setServiceRunning(true)

        handler.removeCallbacks(ticker)
        handler.post(ticker)
        if (intent?.action == ACTION_RUN_NOW) {
            app.controller.launchRun(manual = true)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        running = false
        runCatching { app.controller.setServiceRunning(false) }
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateOngoing(force: Boolean) {
        val text = app.controller.ongoingText()
        if (!force && text == lastOngoingText) return
        lastOngoingText = text
        Notifications.updateOngoing(this, text)
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StreakKeeper:keepAlive")
            wl.setReferenceCounted(false)
            wl.acquire()
            wakeLock = wl
        }
    }

    companion object {
        const val ACTION_RUN_NOW = "com.streakkeeper.action.RUN_NOW"
        private const val TICK_MS = 15_000L

        @Volatile
        var running: Boolean = false

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, KeepAliveService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, KeepAliveService::class.java)) }
        }
    }
}
