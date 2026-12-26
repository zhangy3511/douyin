package com.streakkeeper.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streakkeeper.app.AppUi
import com.streakkeeper.app.Planner
import com.streakkeeper.app.RunSummary
import kotlinx.coroutines.delay
import java.time.LocalDateTime

@Composable
fun HomeScreen(
    ui: AppUi,
    onRunNow: () -> Unit,
    onSync: () -> Unit,
    onOpenLogin: () -> Unit,
    onGoFriends: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(10_000)
        }
    }

    val done = ui.friends.count { it.selected && Planner.isDoneToday(it, now) }
    val total = ui.selectedCount
    val progress = if (total == 0) 0f else done.toFloat() / total.toFloat()
    val running = ui.running || ui.syncing

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 6.dp, bottom = 26.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(DateText.header(now.toLocalDate()), color = FkTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Pill("本机自动化 · 350_zhangy", FkTextSecondary, FkCardBg)
        }
        Spacer(Modifier.height(10.dp))

        // ── 英雄卡：今日进度 ──
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(HeroBrush)
                .padding(20.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("续火常驻", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            Planner.nextRunText(ui.settings, now),
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 13.sp,
                        )
                    }
                    Pill(
                        text = when {
                            ui.settings.keepAlive && ui.serviceRunning -> "常驻运行中"
                            ui.settings.keepAlive -> "常驻启动中"
                            else -> "未开启常驻"
                        },
                        textColor = FkFlame,
                        background = Color.White,
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(
                        progress = progress,
                        modifier = Modifier.size(98.dp),
                        strokeWidth = 8.dp,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                when {
                                    ui.running -> "…"
                                    else -> "$done/$total"
                                },
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text("今日已续", color = Color.White.copy(alpha = 0.86f), fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                ui.running -> ui.runningLabel.ifBlank { "正在续火…" }
                                ui.syncing -> "正在同步好友…"
                                !ui.engineAttached -> "等待页面就绪…"
                                !ui.settings.autoEnabled -> "自动续火已关闭"
                                !ui.loggedIn || ui.loginNeeded -> "登录已失效，需要重新登录"
                                total == 0 -> "还没有勾选要给谁续火"
                                ui.settings.repeatSend && done >= total -> "已开启重复发送 · 可再次发送"
                                done >= total -> "今天选中的好友都已发送 🔥"
                                else -> "还有 ${total - done} 位好友等今天发送"
                            },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "已勾选 $total 位 · 好友共 ${ui.friends.size} 位",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (ui.settings.autoEnabled) "锁屏后也会在设定时间自动执行" else "可在「设置」中重新开启自动续火",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── 登录失效提示 ──
        if (!ui.loggedIn || ui.loginNeeded) {
            FkCard(modifier = Modifier.padding(bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = FkRed, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (ui.loggedIn) "抖音页面要求重新验证" else "还没登录抖音", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = FkTextMain)
                        Text("点右侧按钮，在内嵌网页里扫码登录（登录态只保存在本机）", fontSize = 12.sp, color = FkTextSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    SmallPillButton("去登录", FkFlame, Color.White, onOpenLogin)
                }
            }
        }

        // ── 主要操作 ──
        FkCard {
            PrimaryAction(
                text = when {
                    ui.running -> ui.runningLabel.ifBlank { "正在续火…" }
                    ui.syncing -> "正在同步好友…"
                    else -> "立即续火"
                },
                enabled = !running && ui.engineAttached,
                icon = Icons.Rounded.LocalFireDepartment,
                onClick = onRunNow,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = "同步好友",
                    icon = Icons.Rounded.Sync,
                    modifier = Modifier.weight(1f),
                    enabled = !running && ui.engineAttached,
                    onClick = onSync,
                )
                SecondaryButton(
                    text = if (ui.loggedIn) "抖音页面" else "登录抖音",
                    icon = Icons.Rounded.Login,
                    modifier = Modifier.weight(1f),
                    enabled = !running,
                    onClick = onOpenLogin,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "不勾选好友时不会发送。到点后按「设置」里的时间自动续火，每条间隔几秒，模拟真人节奏。",
                color = FkTextTertiary,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
        }

        Spacer(Modifier.height(12.dp))

        // ── 最近一次结果 ──
        val run = ui.lastRun
        if (run != null) {
            LastRunCard(run, onGoFriends)
            Spacer(Modifier.height(12.dp))
        }

        // ── 常驻提示 ──
        if (!ui.settings.keepAlive) {
            FkCard(modifier = Modifier.padding(bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = FkOrangeText, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "常驻模式未开启：锁屏或切到后台后可能无法按时续火。到「设置 → 常驻与权限」打开。",
                        fontSize = 12.sp, color = FkTextSecondary, lineHeight = 18.sp,
                    )
                }
            }
        }

        FkCard {
            Text("保持自动续火的 3 件事", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = FkTextMain)
            Spacer(Modifier.height(8.dp))
            TipRow("1", "保持「常驻模式」开启，通知栏会有一条常驻通知")
            TipRow("2", "允许通知，并把本 App 加入电池优化白名单（设置页有一键入口）")
            TipRow("3", "不要从最近任务里划掉 App；锁屏、切后台都没问题，部分机型需额外允许「后台运行/自启动」")
            Spacer(Modifier.height(4.dp))
            Text(
                "原理：App 在内嵌 WebView 里打开抖音网页版私信页，到点自动完成「打开会话 → 输入文案 → 发送 → 校验回执」。所有数据仅存本机，不经过第三方服务器。",
                color = FkTextTertiary, fontSize = 11.sp, lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun LastRunCard(run: RunSummary, onGoFriends: () -> Unit) {
    FkCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("最近一次续火", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = FkTextMain)
            Spacer(Modifier.width(8.dp))
            Pill(
                text = Planner.statusLabel(run.status),
                textColor = if (Planner.statusIsGood(run.status)) FkGreen else FkOrangeText,
                background = if (Planner.statusIsGood(run.status)) Color(0xFFE7F6EC) else Color(0xFFFFF0DE),
            )
            Spacer(Modifier.weight(1f))
            Text(
                (if (run.kind == "auto") "自动" else "手动") + " · " + Planner.formatClock(run.finishedAt),
                color = FkTextTertiary,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(Planner.summaryLine(run), color = FkTextMain, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (run.note.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(run.note, color = FkTextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (run.okNames.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = FkGreen, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    run.okNames.joinToString("、"),
                    color = FkTextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp,
                )
            }
        }
        if (run.failed.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            run.failed.take(3).forEach { line ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = FkRed, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(line, color = FkRed, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
            if (run.failed.size > 3) {
                Text("… 还有 ${run.failed.size - 3} 条失败原因，见「记录」", color = FkTextTertiary, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "点「好友」可调整勾选与专属文案",
            color = FkFlame, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onGoFriends),
        )
    }
}

@Composable
private fun TipRow(no: String, text: String) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 4.dp)) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(FkSoftFill),
            contentAlignment = Alignment.Center,
        ) {
            Text(no, color = FkFlame, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(8.dp))
        Text(text, color = FkTextSecondary, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
fun PrimaryAction(
    text: String,
    enabled: Boolean,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (enabled) HeroBrush else BrushOf(Color(0xFFD9CCC0), Color(0xFFCDBFB2)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun BrushOf(a: Color, b: Color) = androidx.compose.ui.graphics.Brush.linearGradient(listOf(a, b))

@Composable
fun SecondaryButton(
    text: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(FkSoftFill)
            .border(1.dp, FkFieldBorder, RoundedCornerShape(15.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (enabled) FkTextMain else FkTextTertiary, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text, color = if (enabled) FkTextMain else FkTextTertiary,
            fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SmallPillButton(text: String, textColor: Color, background: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
