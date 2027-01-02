package com.kelolakelas.app.ui.tenant

import android.content.Intent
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
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.BillingTransactionDto
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.transactions.TenantTransactionsController
import com.kelolakelas.app.feature.tenant.transactions.TenantTransactionsState
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.PaginationFooter
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.statusToneFor
import kotlinx.coroutines.launch

@Composable
fun TenantTransactionsScreen(
    controller: TenantTransactionsController,
    gate: PermissionGate,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchText by remember { mutableStateOf(state.searchQuery) }
    var refundTarget by remember { mutableStateOf<BillingTransactionDto?>(null) }

    LaunchedEffect(gate) { controller.load(gate) }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Transaksi & Refund",
                onBack = onBack,
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            val csv = controller.exportCsv(gate) ?: return@launch
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_SUBJECT, "transactions-${state.dateFrom}_to_${state.dateTo}.csv")
                                putExtra(Intent.EXTRA_TEXT, csv)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Bagikan CSV Transaksi"))
                        }
                    }) {
                        Icon(Icons.Filled.Download, contentDescription = "Ekspor CSV")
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
                    label = { Text("Cari Order ID...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { scope.launch { controller.load(gate, searchQuery = searchText, page = 1) } }) {
                    Icon(Icons.Filled.Search, contentDescription = "Cari")
                }
            }
            FilterChipRow(
                items = TenantTransactionsState.STATUS_FILTERS,
                selected = state.statusFilter,
                label = { it.replaceFirstChar(Char::uppercase) },
                onSelect = { status -> scope.launch { controller.load(gate, statusFilter = status, searchQuery = searchText, page = 1) } },
            )
            state.error?.let { FeedbackBanner(it, isError = true) }
            state.feedbackMessage?.let { FeedbackBanner(it, isError = false) }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.transactions.isEmpty() && !state.isLoading) {
                    item { EmptyStateCard("Belum ada transaksi") }
                } else {
                    items(state.transactions, key = { it.id }) { tx ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(tx.merchantOrderId ?: tx.id.take(8), fontWeight = FontWeight.SemiBold)
                                    StatusBadge(tx.status, statusToneFor(tx.status))
                                }
                                Text(
                                    "Kotor ${KelolaKelasFormatters.formatRupiah(tx.grossAmount)} • Bersih ${KelolaKelasFormatters.formatRupiah(tx.netAmount)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                (tx.paidAt ?: tx.createdAt)?.let {
                                    Text(it.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (gate.canRefundBilling && tx.status.equals("paid", ignoreCase = true)) {
                                    OutlinedButton(onClick = { refundTarget = tx }) { Text("Catat Refund Manual") }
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

    refundTarget?.let { tx ->
        var reason by remember { mutableStateOf("") }
        var ref by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { refundTarget = null },
            title = { Text("Refund Manual") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Transaksi: ${tx.merchantOrderId ?: tx.id.take(8)}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Alasan Refund") })
                    OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("No. Referensi Transfer") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        refundTarget = null
                        scope.launch { controller.refund(tx.id, reason, ref, gate) }
                    },
                    enabled = reason.isNotBlank() && ref.isNotBlank(),
                ) { Text("Konfirmasi Refund") }
            },
            dismissButton = { TextButton(onClick = { refundTarget = null }) { Text("Batal") } },
        )
    }
}
