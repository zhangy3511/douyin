package com.streakkeeper.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 开机 / 应用更新后，若用户开启了常驻模式则恢复前台服务。
 *  此时 App 的 WebView 尚未创建，到点只能提示用户打开 App 执行续火。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) return
        val app = context.applicationContext as? StreakApp ?: return
        if (app.controller.ui.value.settings.keepAlive) {
            KeepAliveService.start(app)
        }
    }
}
