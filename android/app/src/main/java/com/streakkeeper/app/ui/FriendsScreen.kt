package com.streakkeeper.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streakkeeper.app.AppUi
import com.streakkeeper.app.Friend
import com.streakkeeper.app.Planner
import java.time.LocalDateTime

@Composable
fun FriendsScreen(
    ui: AppUi,
    onToggle: (String) -> Unit,
    onAll: (Boolean) -> Unit,
    onSync: () -> Unit,
    onEditMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = LocalDateTime.now()
    val busy = ui.running || ui.syncing
    val selected = ui.friends.count { it.selected }
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("好友", color = FkTextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("从抖音私信列表同步全部好友，勾选后自动发消息；不限是否有火花", color = FkTextSecondary, fontSize = 12.sp)
            }
            TextButton(onClick = onSync, enabled = !busy && ui.engineAttached) {
                Icon(Icons.Rounded.Sync, contentDescription = null, tint = if (busy) FkTextTertiary else FkFlame, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (ui.syncing) "同步中…" else "同步", color = if (busy) FkTextTertiary else FkFlame, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(6.dp))
        if (ui.friends.isNotEmpty()) {
            FkCard(contentPadding = 12.dp, modifier = Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("已勾选 $selected / ${ui.friends.size}", color = FkTextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(
                        "全不选", color = if (busy) FkTextTertiary else FkTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(enabled = !busy) { onAll(false) }.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                    Text(
                        "全选", color = if (busy) FkTextTertiary else FkFlame, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(enabled = !busy) { onAll(true) }.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                if (ui.settings.repeatSend) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "已开启重复发送：再次点「立即续火」会重新发给全部已勾选好友",
                        color = FkOrangeText, fontSize = 11.sp, lineHeight = 16.sp,
                    )
                }
            }
        }
        if (ui.friends.isEmpty()) {
            FkCard {
                Text(if (ui.syncing) "正在读取抖音私信列表…" else "还没有好友", color = FkTextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "先在首页（或右上角）点「登录抖音」完成扫码，再点「同步」从抖音私信列表读取全部好友（有没有火花都会列出）。同步不会发送任何消息。",
                    color = FkTextSecondary, fontSize = 12.sp, lineHeight = 18.sp,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryAction(
                    text = if (ui.syncing) "正在同步…" else "同步好友",
                    enabled = !busy && ui.engineAttached,
                    icon = Icons.Rounded.Sync,
                    onClick = onSync,
                )
            }
            return
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            itemsIndexed(ui.friends, key = { _, f -> f.name }) { index, friend ->
                FriendRow(
                    friend = friend,
                    colorIndex = index,
                    doneToday = Planner.isDoneToday(friend, now),
                    repeatSend = ui.settings.repeatSend,
                    enabled = !busy,
                    onToggle = { onToggle(friend.name) },
                    onEdit = { onEditMessage(friend.name) },
                )
            }
        }
    }
}

@Composable
private fun FriendRow(
    friend: Friend,
    colorIndex: Int,
    doneToday: Boolean,
    repeatSend: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
) {
    FkCard(contentPadding = 12.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onToggle),
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (friend.selected) FkFlame else Color.Transparent)
                    .border(1.5.dp, if (friend.selected) FkFlame else FkFieldBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (friend.selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(9.dp))
            Avatar(friend.name, colorIndex, 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        friend.name, color = FkTextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    if (friend.streak > 0) {
                        Pill("🔥 ${friend.streak}天", FkFlame, Color(0xFFFFE9DA))
                    } else {
                        Pill("好友", FkTextSecondary, FkSoftFill)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    when {
                        doneToday -> "今日已续" + (if (friend.lastSentAt > 0) " · " + Planner.formatTime(friend.lastSentAt) else "") +
                            (if (repeatSend) " · 可再次发送" else "")
                        friend.lastStatus == "failed" -> "今天还没续上 · 上次失败"
                        else -> "今天还没续"
                    },
                    color = when {
                        doneToday -> FkGreen
                        friend.lastStatus == "failed" -> FkRed
                        else -> FkTextTertiary
                    },
                    fontSize = 11.sp, fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (friend.customMessage.isNotBlank()) "专属文案：${friend.customMessage}" else "使用全局文案（每次随机选一条）",
                    color = if (friend.customMessage.isNotBlank()) FkTextSecondary else FkTextTertiary,
                    fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (!doneToday && friend.lastStatus == "failed" && friend.lastError.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(friend.lastError, color = FkRed, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                }
            }
            IconButton(onClick = onEdit, enabled = enabled, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "设置专属文案", tint = FkTextTertiary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun FriendMessageDialog(friend: Friend, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(friend.name) { mutableStateOf(friend.customMessage) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FkCardBg,
        title = { Text("「${friend.name}」的专属文案", color = FkTextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("留空则每次从全局文案里随机选一条。专属文案只会发给这一位好友。", color = FkTextSecondary, fontSize = 12.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(10.dp))
                FkTextField(
                    value = text,
                    onValueChange = { if (it.length <= 80) text = it },
                    placeholder = "例如：🔥 火不能断！",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 3,
                )
                Spacer(Modifier.height(6.dp))
                Text("${text.length}/80", color = FkTextTertiary, fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text); onDismiss() }) {
                Text("保存", color = FkFlame, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                if (friend.customMessage.isNotBlank()) {
                    TextButton(onClick = { onSave(""); onDismiss() }) {
                        Text("清除", color = FkTextSecondary)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消", color = FkTextSecondary) }
            }
        },
    )
}
