package com.kelolakelas.app.ui.tenant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.model.PermissionDto
import com.kelolakelas.app.core.model.RoleDto
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.roles.TenantRolesController
import com.kelolakelas.app.ui.components.ConfirmDialog
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.StatusTone
import kotlinx.coroutines.launch

@Composable
fun TenantRolesScreen(
    controller: TenantRolesController,
    gate: PermissionGate,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RoleDto?>(null) }
    var deleteTarget by remember { mutableStateOf<RoleDto?>(null) }

    LaunchedEffect(gate) { controller.load(gate) }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Role & Hak Akses",
                onBack = onBack,
                actions = {
                    if (gate.canCreateRoles) {
                        IconButton(onClick = {
                            editing = null
                            showForm = true
                        }) { Icon(Icons.Filled.Add, contentDescription = "Buat role") }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.error?.let { item { FeedbackBanner(it, isError = true) } }
            state.feedbackMessage?.let { item { FeedbackBanner(it, isError = false) } }

            if (state.roles.isEmpty() && !state.isLoading) {
                item { EmptyStateCard("Belum ada role") }
            } else {
                items(state.roles, key = { it.id }) { role ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(role.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                StatusBadge(
                                    if (role.isSystemRole) "Sistem" else "Kustom",
                                    if (role.isSystemRole) StatusTone.NEUTRAL else StatusTone.SUCCESS,
                                )
                                if (!role.isSystemRole && gate.canUpdateRoles) {
                                    IconButton(onClick = {
                                        editing = role
                                        showForm = true
                                    }) { Icon(Icons.Filled.Edit, contentDescription = "Edit") }
                                }
                                if (!role.isSystemRole && gate.canDeleteRoles) {
                                    IconButton(onClick = { deleteTarget = role }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Hapus")
                                    }
                                }
                            }
                            if (!role.description.isNullOrBlank()) {
                                Text(role.description, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                "${role.permissions.size} izin aktif",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        RoleFormDialog(
            initial = editing,
            allPermissions = state.permissions,
            onSave = { name, desc, permIds ->
                showForm = false
                val target = editing
                scope.launch {
                    if (target == null) controller.createRole(name, desc, permIds, gate)
                    else controller.updateRole(target.id, name, desc, permIds, gate)
                }
            },
            onDismiss = { showForm = false },
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "Hapus Role?",
            message = "Role \"${target.name}\" akan dihapus jika tidak sedang dipakai anggota aktif.",
            confirmLabel = "Hapus",
            isDestructive = true,
            onConfirm = {
                deleteTarget = null
                scope.launch { controller.deleteRole(target.id, gate) }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun RoleFormDialog(
    initial: RoleDto?,
    allPermissions: List<PermissionDto>,
    onSave: (String, String, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember(initial) { mutableStateOf(initial?.description.orEmpty()) }
    val selectedIds = remember(initial) {
        mutableStateListOf<String>().apply {
            addAll(initial?.permissions?.map { it.id }.orEmpty())
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Buat Role Kustom" else "Edit Role") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Role") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Deskripsi (opsional)") })
                Text("Pilih Izin (${selectedIds.size})", style = MaterialTheme.typography.labelMedium)
                Column(
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    allPermissions.forEach { perm ->
                        val checked = perm.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(perm.id) else selectedIds.add(perm.id)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (it) {
                                        if (perm.id !in selectedIds) selectedIds.add(perm.id)
                                    } else {
                                        selectedIds.remove(perm.id)
                                    }
                                },
                            )
                            Text(perm.name, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), description.trim(), selectedIds.toList()) },
                enabled = name.isNotBlank(),
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
