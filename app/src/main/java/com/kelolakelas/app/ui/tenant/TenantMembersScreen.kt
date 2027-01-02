package com.kelolakelas.app.ui.tenant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.kelolakelas.app.core.model.MemberDto
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.members.TenantMembersController
import com.kelolakelas.app.ui.components.ConfirmDialog
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.statusToneFor
import kotlinx.coroutines.launch

@Composable
fun TenantMembersScreen(
    controller: TenantMembersController,
    gate: PermissionGate,
    isCreator: Boolean,
    currentMemberId: String?,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var searchText by remember { mutableStateOf(state.searchQuery) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var showCreatorRequestDialog by remember { mutableStateOf(false) }
    var roleChangeTarget by remember { mutableStateOf<MemberDto?>(null) }
    var removeTarget by remember { mutableStateOf<MemberDto?>(null) }

    LaunchedEffect(gate, isCreator) { controller.load(gate, isCreator) }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Anggota & Undangan",
                onBack = onBack,
                actions = {
                    if (gate.canInviteMembers && state.roles.isNotEmpty()) {
                        IconButton(onClick = { showInviteDialog = true }) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = "Undang anggota")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        label = { Text("Cari nama atau email...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { scope.launch { controller.load(gate, isCreator, search = searchText) } }) {
                        Icon(Icons.Filled.Search, contentDescription = "Cari")
                    }
                }
            }
            state.error?.let { item { FeedbackBanner(it, isError = true) } }
            state.feedbackMessage?.let { item { FeedbackBanner(it, isError = false) } }

            item { Text("Anggota Aktif", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
            if (state.members.isEmpty()) {
                item { EmptyStateCard("Belum ada anggota ditemukan") }
            } else {
                items(state.members, key = { it.id }) { member ->
                    val isSelf = member.id == currentMemberId
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(member.fullName, fontWeight = FontWeight.SemiBold)
                                StatusBadge(member.role?.name ?: "-")
                            }
                            Text(member.email, style = MaterialTheme.typography.bodySmall)
                            if (!isSelf) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (gate.canUpdateMembers && state.roles.isNotEmpty()) {
                                        OutlinedButton(onClick = { roleChangeTarget = member }) { Text("Ubah Role") }
                                    }
                                    if (gate.canDeleteMembers) {
                                        TextButton(onClick = { removeTarget = member }) { Text("Hapus") }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (gate.canInviteMembers) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text("Undangan Tertunda", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                if (state.invitations.isEmpty()) {
                    item { EmptyStateCard("Tidak ada undangan tertunda") }
                } else {
                    items(state.invitations, key = { it.id }) { inv ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(inv.email, fontWeight = FontWeight.Medium)
                                    Text(
                                        if (inv.emailSent) "Email terkirim • ${inv.status}" else "Email gagal • ${inv.status}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                TextButton(onClick = { scope.launch { controller.invite(inv.email, inv.roleId, gate, isCreator) } }) {
                                    Text("Kirim Ulang")
                                }
                                IconButton(onClick = { scope.launch { controller.revokeInvitation(inv.id, gate, isCreator) } }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Cabut")
                                }
                            }
                        }
                    }
                }
            }

            if (isCreator) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Pengajuan Akun Owner", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = { showCreatorRequestDialog = true }) { Text("Ajukan Owner") }
                    }
                }
                items(state.creatorRequests, key = { it.id }) { req ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(req.targetEmail, fontWeight = FontWeight.Medium)
                                StatusBadge(req.status, statusToneFor(req.status))
                            }
                            Text(req.reason, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (showInviteDialog && state.roles.isNotEmpty()) {
        var email by remember { mutableStateOf("") }
        var roleId by remember { mutableStateOf(state.roles.first().id) }
        AlertDialog(
            onDismissRequest = { showInviteDialog = false },
            title = { Text("Undang Anggota Baru") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                    FilterChipRow(state.roles, state.roles.firstOrNull { it.id == roleId } ?: state.roles.first(), { it.name }) {
                        roleId = it.id
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showInviteDialog = false
                        scope.launch { controller.invite(email, roleId, gate, isCreator) }
                    },
                    enabled = email.isNotBlank(),
                ) { Text("Kirim Undangan") }
            },
            dismissButton = { TextButton(onClick = { showInviteDialog = false }) { Text("Batal") } },
        )
    }

    roleChangeTarget?.let { member ->
        var roleId by remember(member.id) { mutableStateOf(member.role?.id ?: state.roles.firstOrNull()?.id.orEmpty()) }
        AlertDialog(
            onDismissRequest = { roleChangeTarget = null },
            title = { Text("Ubah Role ${member.fullName}") },
            text = {
                FilterChipRow(state.roles, state.roles.firstOrNull { it.id == roleId } ?: state.roles.first(), { it.name }) {
                    roleId = it.id
                }
            },
            confirmButton = {
                Button(onClick = {
                    roleChangeTarget = null
                    scope.launch { controller.changeMemberRole(member.id, roleId, gate, isCreator) }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { roleChangeTarget = null }) { Text("Batal") } },
        )
    }

    if (showCreatorRequestDialog) {
        var email by remember { mutableStateOf("") }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatorRequestDialog = false },
            title = { Text("Ajukan Akun Owner / Creator") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Target") }, singleLine = true)
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Alasan Pengajuan") }, maxLines = 3)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreatorRequestDialog = false
                        scope.launch { controller.submitCreatorRequest(email, reason, gate, isCreator) }
                    },
                    enabled = email.isNotBlank() && reason.isNotBlank(),
                ) { Text("Kirim") }
            },
            dismissButton = { TextButton(onClick = { showCreatorRequestDialog = false }) { Text("Batal") } },
        )
    }

    removeTarget?.let { member ->
        ConfirmDialog(
            title = "Hapus Anggota?",
            message = "Akses ${member.fullName} ke lembaga ini akan dicabut.",
            confirmLabel = "Hapus",
            isDestructive = true,
            onConfirm = {
                removeTarget = null
                scope.launch { controller.removeMember(member.id, gate, isCreator) }
            },
            onDismiss = { removeTarget = null },
        )
    }
}
