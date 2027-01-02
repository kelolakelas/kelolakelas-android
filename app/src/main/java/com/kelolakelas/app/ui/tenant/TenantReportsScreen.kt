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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.model.CreateReportRequest
import com.kelolakelas.app.core.model.ReportDto
import com.kelolakelas.app.core.model.UpdateReportRequest
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.reports.TeacherReportsController
import com.kelolakelas.app.ui.components.ConfirmDialog
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.PaginationFooter
import kotlinx.coroutines.launch

@Composable
fun TenantReportsScreen(
    controller: TeacherReportsController,
    gate: PermissionGate,
    onBack: () -> Unit,
    onOpenReportChat: (String) -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var searchText by remember { mutableStateOf(state.searchQuery) }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ReportDto?>(null) }
    var deleteTarget by remember { mutableStateOf<ReportDto?>(null) }

    LaunchedEffect(gate) {
        controller.loadReports(gate)
        if (gate.canCreateReports) controller.loadEnrollmentOptions(gate)
    }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Laporan Evaluasi",
                onBack = onBack,
                actions = {
                    if (gate.canCreateReports) {
                        IconButton(onClick = {
                            editing = null
                            showForm = true
                        }) {
                            Icon(Icons.Filled.Add, contentDescription = "Tambah laporan")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    label = { Text("Cari laporan...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { scope.launch { controller.loadReports(gate, search = searchText, page = 1) } }) {
                    Icon(Icons.Filled.Search, contentDescription = "Cari")
                }
            }
            state.error?.let { FeedbackBanner(it, isError = true) }
            state.feedbackMessage?.let { FeedbackBanner(it, isError = false) }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.reports.isEmpty() && !state.isLoading) {
                    item { EmptyStateCard("Belum ada laporan evaluasi") }
                } else {
                    items(state.reports, key = { it.id }) { report ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(report.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    if (gate.canManageChat) {
                                        IconButton(onClick = { onOpenReportChat(report.id) }) {
                                            Icon(Icons.Filled.ChatBubble, contentDescription = "Chat laporan")
                                        }
                                    }
                                    if (gate.canUpdateReports) {
                                        IconButton(onClick = {
                                            editing = report
                                            showForm = true
                                        }) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit")
                                        }
                                    }
                                    if (gate.canDeleteReports) {
                                        IconButton(onClick = { deleteTarget = report }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Hapus")
                                        }
                                    }
                                }
                                report.score?.let { Text("Skor: $it", style = MaterialTheme.typography.bodySmall) }
                                if (!report.evaluationNotes.isNullOrBlank()) {
                                    Text(report.evaluationNotes, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    item {
                        PaginationFooter(
                            hasMore = state.hasMore,
                            isLoading = state.isLoading,
                            onLoadMore = { scope.launch { controller.loadReports(gate, page = state.page + 1) } },
                        )
                    }
                }
            }
        }
    }

    if (showForm) {
        ReportFormDialog(
            initial = editing,
            enrollmentOptions = state.enrollmentOptions,
            onSave = { enrollmentId, title, notes, score ->
                showForm = false
                scope.launch {
                    val target = editing
                    if (target == null) {
                        controller.createReport(
                            CreateReportRequest(enrollmentId, title, notes, score),
                            gate,
                        )
                    } else {
                        controller.updateReport(
                            target.id,
                            UpdateReportRequest(title, notes, score),
                            gate,
                        )
                    }
                }
            },
            onDismiss = { showForm = false },
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "Hapus Laporan?",
            message = "Laporan \"${target.title}\" akan dihapus permanen.",
            confirmLabel = "Hapus",
            isDestructive = true,
            onConfirm = {
                deleteTarget = null
                scope.launch { controller.deleteReport(target.id, gate) }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun ReportFormDialog(
    initial: ReportDto?,
    enrollmentOptions: List<com.kelolakelas.app.feature.tenant.reports.EnrollmentOption>,
    onSave: (String, String, String?, Double?) -> Unit,
    onDismiss: () -> Unit,
) {
    var enrollmentId by remember(initial) { mutableStateOf(initial?.enrollmentId ?: enrollmentOptions.firstOrNull()?.enrollmentId.orEmpty()) }
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var notes by remember(initial) { mutableStateOf(initial?.evaluationNotes.orEmpty()) }
    var scoreText by remember(initial) { mutableStateOf(initial?.score?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Buat Laporan Evaluasi" else "Edit Laporan Evaluasi") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (initial == null) {
                    if (enrollmentOptions.isNotEmpty()) {
                        val selected = enrollmentOptions.firstOrNull { it.enrollmentId == enrollmentId } ?: enrollmentOptions.first()
                        FilterChipRow(enrollmentOptions, selected, { it.label }) { enrollmentId = it.enrollmentId }
                    } else {
                        OutlinedTextField(value = enrollmentId, onValueChange = { enrollmentId = it }, label = { Text("ID Enrollment") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Judul Laporan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = scoreText, onValueChange = { scoreText = it }, label = { Text("Skor (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan Evaluasi") }, modifier = Modifier.fillMaxWidth(), maxLines = 4)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        enrollmentId.trim(),
                        title.trim(),
                        notes.trim().takeIf { it.isNotEmpty() },
                        scoreText.trim().toDoubleOrNull(),
                    )
                },
                enabled = title.isNotBlank() && (initial != null || enrollmentId.isNotBlank()),
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
