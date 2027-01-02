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
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.enrollments.TenantEnrollmentsController
import com.kelolakelas.app.feature.tenant.enrollments.TenantEnrollmentsState
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.PaginationFooter
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.statusToneFor
import kotlinx.coroutines.launch

@Composable
fun TenantEnrollmentsScreen(
    controller: TenantEnrollmentsController,
    gate: PermissionGate,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(gate) { controller.load(gate) }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Daftar Pendaftaran", onBack = onBack) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            FilterChipRow(
                items = TenantEnrollmentsState.STATUS_FILTERS,
                selected = state.statusFilter,
                label = { it.replaceFirstChar(Char::uppercase) },
                onSelect = { status -> scope.launch { controller.load(gate, statusFilter = status, page = 1) } },
            )
            state.error?.let { FeedbackBanner(it, isError = true) }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.rows.isEmpty() && !state.isLoading) {
                    item { EmptyStateCard("Belum ada pendaftaran siswa") }
                } else {
                    items(state.rows, key = { it.enrollment.id }) { row ->
                        val e = row.enrollment
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(e.student?.fullName ?: "Siswa #${e.studentId.take(6)}", fontWeight = FontWeight.SemiBold)
                                    StatusBadge(e.status, statusToneFor(e.status))
                                }
                                Text(e.classInfo?.name ?: "Kelas #${e.classId.take(6)}", style = MaterialTheme.typography.bodySmall)
                                row.latestTransaction?.let { tx ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(KelolaKelasFormatters.formatRupiah(tx.grossAmount), style = MaterialTheme.typography.bodySmall)
                                        StatusBadge("Bayar: ${tx.status}", statusToneFor(tx.status))
                                    }
                                }
                            }
                        }
                    }
                    item {
                        PaginationFooter(
                            hasMore = state.hasMore,
                            isLoading = state.isLoading,
                            onLoadMore = { scope.launch { controller.load(gate, page = state.page + 1) } },
                        )
                    }
                }
            }
        }
    }
}
