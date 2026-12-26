package com.streakkeeper.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streakkeeper.app.AppUi
import com.streakkeeper.app.Planner
import com.streakkeeper.app.RunLog

@Composable
fun LogsScreen(
    ui: AppUi,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("运行记录", color = FkTextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("每次同步、续火与错误都会记录在本机", color = FkTextSecondary, fontSize = 12.sp)
            }
            TextButton(onClick = onClearLogs, enabled = ui.logs.isNotEmpty()) {
                Text("清空", color = if (ui.logs.isNotEmpty()) FkTextSecondary else FkTextTertiary)
            }
        }
        Spacer(Modifier.height(6.dp))
        if (ui.logs.isEmpty()) {
            FkCard {
                Text("暂无记录", color = FkTextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("点首页「立即续火」或「同步好友」后，这里会显示每一步的详细日志与失败原因。", color = FkTextSecondary, fontSize = 12.sp, lineHeight = 18.sp)
            }
            return
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(ui.logs, key = { it.time.toString() + it.text.hashCode().toString() }) { log ->
                LogRow(log)
            }
        }
    }
}

@Composable
private fun LogRow(log: RunLog) {
    val dotColor = when (log.level) {
        "ok" -> FkGreen
        "warn" -> FkOrangeText
        "error" -> FkRed
        else -> FkTextTertiary
    }
    FkCard(contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(log.text, color = FkTextMain, fontSize = 12.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(2.dp))
                Text(Planner.formatClock(log.time), color = FkTextTertiary, fontSize = 10.sp)
            }
        }
    }
}
