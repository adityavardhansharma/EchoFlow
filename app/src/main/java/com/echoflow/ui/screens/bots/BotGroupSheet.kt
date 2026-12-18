@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.echoflow.ui.screens.bots

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.echoflow.bots.Bot
import com.echoflow.bots.BotChat
import com.echoflow.bots.BotRepository
import com.echoflow.ui.theme.Spacing

/** Pick 2–6 bots and a name for a group chat. Members are kept in the order they're picked: the first is the lead. */
@Composable
internal fun BotGroupSheet(
    bots: List<Bot>,
    onCreate: (title: String, botIds: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    val max = BotRepository.MAX_GROUP

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.l).padding(bottom = Spacing.l),
        ) {
            Text("New group", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Bots in a group see each other's replies and can hand work to one another. " +
                    "Mention one with @name, or everyone with @everyone; otherwise the first bot you pick leads.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(40) },
                label = { Text("Group name") }, placeholder = { Text("Trip crew") },
                singleLine = true, shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.base).testTag("bot_group_title"),
            )
            Text(
                "Members · ${picked.size} of $max",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = Spacing.l, bottom = Spacing.xs),
            )
            bots.forEach { bot ->
                val index = picked.indexOf(bot.id)
                val selected = index >= 0
                val enabled = selected || picked.size < max
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .combinedClickable(enabled = enabled, onClick = {
                            picked = if (selected) picked - bot.id else picked + bot.id
                        })
                        .padding(horizontal = Spacing.s, vertical = Spacing.s)
                        .testTag("bot_group_pick_${bot.name}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BotAvatar(bot, size = 40.dp)
                    Spacer(Modifier.width(Spacing.m))
                    Column(Modifier.weight(1f)) {
                        Text(bot.name, style = MaterialTheme.typography.titleMedium)
                        if (index == 0 && picked.size > 1) {
                            Text("Leads the group", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        } else {
                            Text(bot.job, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Checkbox(checked = selected, onCheckedChange = null, enabled = enabled)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = Spacing.l), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(Spacing.s))
                Button(
                    onClick = { onCreate(title.ifBlank { picked.mapNotNull { id -> bots.firstOrNull { it.id == id }?.name }.joinToString(", ") }, picked) },
                    enabled = picked.size in 2..max,
                    modifier = Modifier.testTag("bot_group_create"),
                ) { Text("Create group") }
            }
        }
    }
}

/** A group conversation in the hub: overlapping avatars, its name and the latest line. */
@Composable
internal fun GroupRow(
    chat: BotChat,
    members: List<Bot>,
    working: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
            .padding(horizontal = Spacing.s, vertical = Spacing.m)
            .testTag("bot_group_${chat.title}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(48.dp), contentAlignment = Alignment.CenterStart) { GroupAvatars(members) }
        Spacer(Modifier.width(Spacing.base))
        Column(Modifier.weight(1f)) {
            Text(chat.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    working -> "Working…"
                    chat.preview.isNotBlank() -> chat.preview
                    else -> members.joinToString { it.name }
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (chat.unread) Badge(containerColor = MaterialTheme.colorScheme.primary)
    }
}

/** The "start a group" row, shown once there are at least two bots to put in one. */
@Composable
internal fun NewGroupRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().testTag("bots_new_group"),
    ) {
        Row(Modifier.padding(horizontal = Spacing.base, vertical = Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.GroupAdd, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(Spacing.base))
            Column {
                Text("New group chat", style = MaterialTheme.typography.titleMedium)
                Text("Put bots together so they can split up a task", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
