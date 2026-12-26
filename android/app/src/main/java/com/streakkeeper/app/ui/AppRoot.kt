package com.streakkeeper.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.streakkeeper.app.AutomationEngine
import com.streakkeeper.app.Notifications
import com.streakkeeper.app.StreakApp
import kotlinx.coroutines.delay

/**
 * 根界面：
 *  - 最底层是常驻自动化 WebView（1280×900dp 桌面视口，几乎透明、不接收触摸），承载抖音私信页
 *  - 上层是正常的 Compose 界面（不透明，遮住 WebView）
 *  - 登录时全屏覆盖一个独立的可见 WebView（共享 CookieManager）
 */
@Composable
fun AppRoot(app: StreakApp) {
    val ui by app.controller.ui.collectAsState()
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var loginOpen by rememberSaveable { mutableStateOf(false) }
    var editName by remember { mutableStateOf<String?>(null) }
    var askedNotification by rememberSaveable { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        if (!askedNotification && Build.VERSION.SDK_INT >= 33 && !Notifications.hasPermission(ctx)) {
            askedNotification = true
            runCatching { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        app.controller.onEngineAttached()
        while (true) {
            app.controller.tick()
            delay(15_000L)
        }
    }

    Box(Modifier.fillMaxSize().background(FkPageBg)) {
        // 常驻自动化舞台：桌面视口，透明置底
        AndroidView(
            factory = { c -> app.engine.createEngineWebView(c) },
            modifier = Modifier
                .requiredSize(1280.dp, 900.dp)
                .alpha(0.01f),
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = FkPageBg,
            bottomBar = {
                NavigationBar(containerColor = FkCardBg, tonalElevation = 0.dp) {
                    val items = listOf(
                        Triple("首页", Icons.Rounded.Home, 0),
                        Triple("好友", Icons.Rounded.People, 1),
                        Triple("记录", Icons.Rounded.ReceiptLong, 2),
                        Triple("设置", Icons.Rounded.Settings, 3),
                    )
                    items.forEach { (label, icon, idx) ->
                        NavigationBarItem(
                            selected = tab == idx,
                            onClick = { tab = idx },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = FkFlame,
                                selectedTextColor = FkFlame,
                                indicatorColor = Color(0xFFFFE3D3),
                                unselectedIconColor = FkTextTertiary,
                                unselectedTextColor = FkTextTertiary,
                            ),
                        )
                    }
                }
            },
        ) { inner ->
            Box(Modifier.fillMaxSize().padding(inner)) {
                when (tab) {
                    0 -> HomeScreen(
                        ui = ui,
                        onRunNow = { app.controller.launchRun(manual = true) },
                        onSync = { app.controller.launchSync() },
                        onOpenLogin = { loginOpen = true },
                        onGoFriends = { tab = 1 },
                        modifier = Modifier.fillMaxSize(),
                    )
                    1 -> FriendsScreen(
                        ui = ui,
                        onToggle = { app.controller.toggleFriend(it) },
                        onAll = { app.controller.setAllSelected(it) },
                        onSync = { app.controller.launchSync() },
                        onEditMessage = { editName = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                    2 -> LogsScreen(
                        ui = ui,
                        onClearLogs = { app.controller.clearLogs() },
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> SettingsScreen(
                        ui = ui,
                        onAutoEnabled = { app.controller.setAutoEnabled(it) },
                        onTime = { h, m -> app.controller.setTime(h, m) },
                        onJitter = { app.controller.setJitter(it) },
                        onMessages = { app.controller.setMessages(it) },
                        onGap = { a, b -> app.controller.setGap(a, b) },
                        onRepeatSend = { app.controller.setRepeatSend(it) },
                        onKeepAlive = { app.controller.setKeepAlive(it) },
                        onRequestNotification = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                runCatching { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            } else {
                                openNotificationSettings(ctx)
                            }
                        },
                        onBatterySettings = { openBatterySettings(ctx) },
                        onAppSettings = { openAppDetails(ctx) },
                        onResetToday = { app.controller.clearTodayMarks() },
                        onClearLogs = { app.controller.clearLogs() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val editing = ui.friends.firstOrNull { it.name == editName }
        if (editName != null && editing != null) {
            FriendMessageDialog(
                friend = editing,
                onDismiss = { editName = null },
                onSave = { app.controller.setCustomMessage(editing.name, it) },
            )
        }

        if (loginOpen) {
            LoginOverlay(
                onClose = {
                    loginOpen = false
                    app.controller.onLoginFinished()
                },
            )
        }
    }
}

/** 全屏登录页：独立可见 WebView，桌面 UA + 缩放显示，与常驻 WebView 共享 Cookie。 */
@Composable
private fun LoginOverlay(onClose: () -> Unit) {
    var webRef by remember { mutableStateOf<WebView?>(null) }
    BackHandler(onBack = onClose)
    DisposableEffect(Unit) {
        onDispose {
            webRef?.let { w ->
                runCatching { (w.parent as? ViewGroup)?.removeView(w) }
                runCatching { w.destroy() }
            }
            webRef = null
        }
    }
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(FkCardBg)
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { webRef?.reload() }) { Text("刷新", color = FkTextSecondary) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("登录抖音", color = FkTextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("扫码或验证码登录，完成后点右侧「已完成」", color = FkTextTertiary, fontSize = 10.sp, textAlign = TextAlign.Center)
            }
            TextButton(onClick = onClose) { Text("已完成", color = FkFlame, fontWeight = FontWeight.Bold) }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.userAgentString = AutomationEngine.DESKTOP_UA
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    loadUrl(AutomationEngine.CHAT_URL)
                    webRef = this
                }
            },
        )
    }
}

private fun openAppDetails(ctx: Context) {
    runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun openNotificationSettings(ctx: Context) {
    runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure { openAppDetails(ctx) }
}

private fun openBatterySettings(ctx: Context) {
    val direct = runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)
    if (!direct) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { openAppDetails(ctx) }
    }
}
