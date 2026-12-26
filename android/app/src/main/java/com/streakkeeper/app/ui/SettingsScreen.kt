package com.streakkeeper.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streakkeeper.app.AppSettings
import com.streakkeeper.app.AppUi
import com.streakkeeper.app.Planner

@Composable
fun SettingsScreen(
    ui: AppUi,
    onAutoEnabled: (Boolean) -> Unit,
    onTime: (Int, Int) -> Unit,
    onJitter: (Int) -> Unit,
    onMessages: (List<String>) -> Unit,
    onGap: (Int, Int) -> Unit,
    onRepeatSend: (Boolean) -> Unit,
    onKeepAlive: (Boolean) -> Unit,
    onRequestNotification: () -> Unit,
    onBatterySettings: () -> Unit,
    onAppSettings: () -> Unit,
    onResetToday: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = ui.settings
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 6.dp, bottom = 26.dp),
    ) {
        Text("设置", color = FkTextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("自动续火时间、文案与常驻保活", color = FkTextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))

        // ── 自动续火 ──
        FkCard {
            Text("自动续火", color = FkTextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                title = "每天自动续火",
                subtitle = if (s.autoEnabled) "到点后自动给勾选的好友发送，每日一次" else "已关闭，仅在你点「立即续火」时发送",
                checked = s.autoEnabled,
                onCheckedChange = onAutoEnabled,
            )
            Divider()
            SwitchRow(
                title = "允许重复发送",
                subtitle = if (s.repeatSend) {
                    "已开启：同一天内已续过的好友也会再次发送（点「立即续火」或自动任务再次执行时不再跳过）"
                } else {
                    "已关闭：今天续过的好友当天不会重复发送；开启后每次执行都会重新发给所有已勾选好友"
                },
                checked = s.repeatSend,
                onCheckedChange = onRepeatSend,
            )
            if (s.repeatSend) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "提示：频繁重复发送更容易触发抖音风控，建议只对确实需要补发的少数好友开启。",
                    color = FkOrangeText, fontSize = 11.sp, lineHeight = 16.sp,
                )
            }
            Divider()
            TimeRow(s, enabled = s.autoEnabled, onTime = onTime)
            Divider()
            StepperRow(
                title = "随机延迟",
                subtitle = "设定时间后随机等待 0–${s.jitterMinutes} 分钟再开始",
                valueText = "${s.jitterMinutes} 分钟",
                canMinus = s.jitterMinutes > 0,
                canPlus = s.jitterMinutes < 60,
                onMinus = { onJitter((s.jitterMinutes - 5).coerceAtLeast(0)) },
                onPlus = { onJitter((s.jitterMinutes + 5).coerceAtMost(60)) },
            )
            Divider()
            Text("续火文案", color = FkTextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text("每行一条，每次随机选一条；可用 [日期]、[时间] 作为变量。", color = FkTextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(8.dp))
            FkTextField(
                value = s.messages.joinToString("\n"),
                onValueChange = { onMessages(it.lines()) },
                placeholder = "🔥 续火啦～",
                singleLine = false,
                minLines = 3,
                maxLines = 6,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "预览：${Planner.buildMessage(Planner.effectiveMessages(s), "", java.time.LocalDateTime.now(), kotlin.random.Random(1))}",
                color = FkTextTertiary, fontSize = 11.sp,
            )
            Divider()
            StepperRow(
                title = "发送间隔（最短）",
                subtitle = "两位好友之间随机等待，当前 ${s.gapMinSeconds}–${s.gapMaxSeconds} 秒",
                valueText = "${s.gapMinSeconds} 秒",
                canMinus = s.gapMinSeconds > 2,
                canPlus = s.gapMinSeconds < 60,
                onMinus = { onGap((s.gapMinSeconds - 1).coerceAtLeast(2), s.gapMaxSeconds) },
                onPlus = { onGap((s.gapMinSeconds + 1).coerceAtMost(60), maxOf(s.gapMaxSeconds, s.gapMinSeconds + 1)) },
            )
            StepperRow(
                title = "发送间隔（最长）",
                subtitle = "单人发送失败不会中断整轮（登录失效/风控除外）",
                valueText = "${s.gapMaxSeconds} 秒",
                canMinus = s.gapMaxSeconds > s.gapMinSeconds,
                canPlus = s.gapMaxSeconds < 180,
                onMinus = { onGap(s.gapMinSeconds, (s.gapMaxSeconds - 1).coerceAtLeast(s.gapMinSeconds)) },
                onPlus = { onGap(s.gapMinSeconds, (s.gapMaxSeconds + 1).coerceAtMost(180)) },
            )
        }

        Spacer(Modifier.height(12.dp))

        // ── 常驻与权限 ──
        FkCard {
            Text("常驻与权限", color = FkTextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                title = "常驻模式（锁屏保活）",
                subtitle = "开启后显示前台常驻通知，持有唤醒锁，锁屏后仍会按设定时间自动续火；关闭后仅在 App 打开时调度",
                checked = s.keepAlive,
                onCheckedChange = onKeepAlive,
            )
            Divider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("通知权限", color = FkTextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("用于常驻通知、续火结果与登录失效提醒", color = FkTextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
                }
                SmallPillButton("去开启", FkFlame, Color.White, onRequestNotification)
            }
            Divider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("电池优化白名单", color = FkTextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("加入白名单可显著降低后台被系统冻结的概率", color = FkTextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
                }
                SmallPillButton("去设置", FkFlame, Color.White, onBatterySettings)
            }
            Divider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("后台运行 / 自启动", color = FkTextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("小米、vivo、OPPO、华为等需在系统管家中允许自启动与后台运行", color = FkTextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
                }
                SmallPillButton("应用详情", FkFlame, Color.White, onAppSettings)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    !s.keepAlive -> "当前未开启常驻：请保持常驻模式开启，否则锁屏/退到后台后无法按时续火。"
                    ui.serviceRunning -> "常驻服务运行中：请保留通知栏的「续火常驻运行中」通知，不要从最近任务划掉 App。"
                    else -> "常驻服务尚未运行：回到首页后会自动启动；若仍未运行请重新打开 App。"
                },
                color = if (!s.keepAlive || !ui.serviceRunning) FkOrangeText else FkGreen,
                fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 17.sp,
            )
        }

        Spacer(Modifier.height(12.dp))

        // ── 数据 ──
        FkCard {
            Text("数据与重置", color = FkTextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("好友、登录态（Cookie）、文案、日志都只保存在这台手机上；App 没有自建服务器，也不会向第三方上传。", color = FkTextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryButton(text = "重置今日标记", icon = null, modifier = Modifier.weight(1f), onClick = { confirmReset = true })
                SecondaryButton(text = "清空日志", icon = null, modifier = Modifier.weight(1f), onClick = onClearLogs)
            }
        }

        Spacer(Modifier.height(12.dp))

        // ── 关于 ──
        FkCard {
            Text("关于", color = FkTextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("续火常驻 1.0.0 · 开发者 350_zhangy", color = FkTextSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(2.dp))
            Text("基于 douyin-cloud-streak（MIT，Yuriz132）的页面自动化逻辑移植，不包含其后端服务。", color = FkTextTertiary, fontSize = 11.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                "本应用通过内嵌 WebView 操作抖音网页版私信页，抖音前端改版或风控可能导致发送失败；请用小号先试跑，并遵守平台规则。",
                color = FkTextTertiary, fontSize = 11.sp, lineHeight = 16.sp,
            )
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = FkCardBg,
            title = { Text("重置今日已续标记？", color = FkTextMain, fontWeight = FontWeight.Bold) },
            text = { Text("会把所有好友的「今日已续」状态清空，方便你手动重新发送一次。若已开启「允许重复发送」，无需重置即可再次点「立即续火」；自动任务今天不会因此重复执行；已发出的消息不会被撤回。", color = FkTextSecondary, fontSize = 13.sp, lineHeight = 19.sp) },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; onResetToday() }) { Text("重置", color = FkFlame, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("取消", color = FkTextSecondary) } },
        )
    }
}

@Composable
private fun Divider() {
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(FkDivider))
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, color = FkTextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = FkTextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = FkFlame,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = FkFieldBorder,
                uncheckedBorderColor = FkFieldBorder,
            ),
        )
    }
}

@Composable
private fun TimeRow(s: AppSettings, enabled: Boolean, onTime: (Int, Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("发送时间", color = FkTextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("每天 ${s.hour.toString().padStart(2, '0')}:${s.minute.toString().padStart(2, '0')} 起，随机延迟 0–${s.jitterMinutes} 分钟", color = FkTextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(6.dp))
        SmallStepper(
            value = s.hour.toString().padStart(2, '0'),
            enabled = enabled,
            onMinus = { onTime((s.hour + 23) % 24, s.minute) },
            onPlus = { onTime((s.hour + 1) % 24, s.minute) },
        )
        Text(":", color = FkTextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 2.dp))
        SmallStepper(
            value = s.minute.toString().padStart(2, '0'),
            enabled = enabled,
            onMinus = { onTime(s.hour, (s.minute + 55) % 60) },
            onPlus = { onTime(s.hour, (s.minute + 5) % 60) },
        )
    }
}

@Composable
private fun StepperRow(
    title: String, subtitle: String, valueText: String,
    canMinus: Boolean, canPlus: Boolean, onMinus: () -> Unit, onPlus: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, color = FkTextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = FkTextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(8.dp))
        SmallStepper(value = valueText, enabled = true, canMinus = canMinus, canPlus = canPlus, onMinus = onMinus, onPlus = onPlus, width = 98.dp)
    }
}

@Composable
private fun SmallStepper(
    value: String,
    enabled: Boolean,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    canMinus: Boolean = true,
    canPlus: Boolean = true,
    width: androidx.compose.ui.unit.Dp = 104.dp,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(width)
            .padding(2.dp),
    ) {
        IconButton(
            onClick = onMinus,
            enabled = enabled && canMinus,
            modifier = Modifier.size(24.dp),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "减少", tint = if (enabled && canMinus) FkTextMain else FkTextTertiary, modifier = Modifier.size(16.dp))
        }
        Text(
            value, color = FkTextMain, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1, softWrap = false,
        )
        IconButton(
            onClick = onPlus,
            enabled = enabled && canPlus,
            modifier = Modifier.size(24.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "增加", tint = if (enabled && canPlus) FkTextMain else FkTextTertiary, modifier = Modifier.size(16.dp))
        }
    }
}
