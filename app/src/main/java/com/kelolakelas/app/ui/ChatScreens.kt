package com.kelolakelas.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.model.ConversationDto
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.feature.chat.WsConnectionState
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.PaginationFooter
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.StatusTone
import com.kelolakelas.app.ui.theme.KelolaKelasColors
import kotlinx.coroutines.launch

@Composable
fun ChatInboxScreen(
    controller: ChatController,
    wsState: WsConnectionState,
    currentUserId: String,
    isTenant: Boolean,
    onCreateStaffChat: (() -> Unit)? = null,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    val active = state.activeConversation

    if (active != null) {
        val listState = rememberLazyListState()
        var composerText by remember(active.id) {
            mutableStateOf(state.draftsByConversation[active.id]?.text.orEmpty())
        }

        LaunchedEffect(state.messages.size) {
            if (state.messages.isNotEmpty()) {
                listState.animateScrollToItem(state.messages.lastIndex)
            }
        }

        Scaffold(
            topBar = {
                KelolaKelasTopBar(
                    title = conversationTitle(active),
                    subtitle = wsStateLabel(wsState),
                    onBack = { controller.closeActiveConversation() },
                    actions = {
                        IconButton(onClick = { scope.launch { controller.openConversation(active.id) } }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Muat ulang")
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.error?.let { FeedbackBanner(it, isError = true) }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.hasMoreOlderMessages) {
                        item {
                            PaginationFooter(
                                hasMore = true,
                                isLoading = state.isLoadingOlder,
                                onLoadMore = { scope.launch { controller.loadOlderMessages() } },
                                label = "Muat pesan lebih lama",
                            )
                        }
                    }
                    items(state.messages, key = { it.id }) { msg ->
                        val isMine = msg.senderUserId == currentUserId && msg.senderKind != "system"
                        val isSystem = msg.senderKind == "system" || msg.senderUserId == null
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                        ) {
                            Surface(
                                color = when {
                                    isSystem -> KelolaKelasColors.WarningBg
                                    isMine -> KelolaKelasColors.LightActiveTint
                                    else -> MaterialTheme.colorScheme.surface
                                },
                                tonalElevation = 1.dp,
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (isSystem) {
                                        Text("Notifikasi Sistem", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = KelolaKelasColors.WarningText)
                                    }
                                    Text(msg.body, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }

                if (active.isReadOnlyNotification) {
                    FeedbackBanner("Ruang notifikasi sistem bersifat satu arah (hanya baca).", isError = false)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = composerText,
                            onValueChange = { composerText = it },
                            label = { Text("Tulis pesan...") },
                            modifier = Modifier.weight(1f),
                            maxLines = 4,
                        )
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                val text = composerText
                                scope.launch {
                                    if (controller.sendText(active.id, text)) {
                                        composerText = ""
                                    }
                                }
                            },
                            enabled = composerText.isNotBlank(),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Kirim")
                        }
                    }
                }
            }
        }
        return
    }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Chat",
                subtitle = wsStateLabel(wsState),
                actions = {
                    if (isTenant && onCreateStaffChat != null) {
                        IconButton(onClick = onCreateStaffChat) {
                            Icon(Icons.Filled.AddComment, contentDescription = "Mulai chat admin")
                        }
                    }
                    IconButton(onClick = { scope.launch { controller.loadInbox(page = 1) } }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Muat ulang")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.error?.let { FeedbackBanner(it, isError = true) }

            if (isTenant && onCreateStaffChat != null) {
                OutlinedButton(onClick = onCreateStaffChat, modifier = Modifier.fillMaxWidth()) {
                    Text("Mulai Chat Admin Internal")
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.conversations.isEmpty() && !state.isLoading) {
                    item { EmptyStateCard("Belum ada percakapan", "Pesan dan notifikasi akan tampil di sini.") }
                } else {
                    items(state.conversations, key = { it.id }) { conv ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { scope.launch { controller.openConversation(conv.id) } },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        conversationTitle(conv),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (conv.unreadCount > 0) {
                                        StatusBadge(
                                            text = if (conv.unreadCount > 99) "99+" else conv.unreadCount.toString(),
                                            tone = StatusTone.WARNING,
                                        )
                                    }
                                }
                                Text(
                                    conv.lastMessage?.body ?: "Belum ada pesan",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                    item {
                        PaginationFooter(
                            hasMore = state.hasMoreConversations,
                            isLoading = state.isLoading,
                            onLoadMore = { scope.launch { controller.loadMoreConversations() } },
                        )
                    }
                }
            }
        }
    }
}

private fun conversationTitle(conv: ConversationDto): String = when (conv.kind) {
    "staff" -> "Chat Admin Internal"
    "schedule_request" -> "Permintaan Jadwal Privat"
    "report" -> "Diskusi Laporan Siswa"
    "notification" -> "Notifikasi Sistem"
    else -> "Percakapan"
}

private fun wsStateLabel(state: WsConnectionState): String = when (state) {
    WsConnectionState.CONNECTED -> "Terhubung (Realtime)"
    WsConnectionState.CONNECTING -> "Menghubungkan..."
    WsConnectionState.FALLBACK_POLLING -> "Sinkronisasi berkala"
    WsConnectionState.DISCONNECTED -> "Offline"
}
