package com.kelolakelas.app.ui.tenant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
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
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.CreateVoucherRequest
import com.kelolakelas.app.core.model.UpdateVoucherRequest
import com.kelolakelas.app.core.model.VoucherDto
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.vouchers.TenantVouchersController
import com.kelolakelas.app.ui.components.ConfirmDialog
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.PaginationFooter
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.StatusTone
import kotlinx.coroutines.launch

@Composable
fun TenantVouchersScreen(
    controller: TenantVouchersController,
    gate: PermissionGate,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showCreateDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<VoucherDto?>(null) }

    LaunchedEffect(gate) { controller.load(gate) }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Voucher Diskon",
                onBack = onBack,
                actions = {
                    if (gate.canCreateVouchers) {
                        IconButton(onClick = { showCreateDialog = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "Tambah voucher")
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.error?.let { item { FeedbackBanner(it, isError = true) } }
            state.feedbackMessage?.let { item { FeedbackBanner(it, isError = false) } }

            if (state.vouchers.isEmpty() && !state.isLoading) {
                item { EmptyStateCard("Belum ada voucher diskon") }
            } else {
                items(state.vouchers, key = { it.id }) { v ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(v.code, fontWeight = FontWeight.Bold)
                                StatusBadge(
                                    if (v.isActive) "Aktif" else "Nonaktif",
                                    if (v.isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL,
                                )
                            }
                            val discountText = if (v.discountType == "percentage") "${v.discountValue}%" else KelolaKelasFormatters.formatRupiah(v.discountValue.toLong())
                            Text("Diskon: $discountText • Pakai: ${v.currentUses}/${v.maxUses ?: "∞"}", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (gate.canUpdateVouchers) {
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            controller.update(v.id, UpdateVoucherRequest(isActive = !v.isActive), gate)
                                        }
                                    }) { Text(if (v.isActive) "Nonaktifkan" else "Aktifkan") }
                                }
                                if (gate.canDeleteVouchers && v.currentUses == 0) {
                                    IconButton(onClick = { deleteTarget = v }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Hapus")
                                    }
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

    if (showCreateDialog) {
        var code by remember { mutableStateOf("") }
        var discountType by remember { mutableStateOf("percentage") }
        var discountValue by remember { mutableStateOf("") }
        var minTx by remember { mutableStateOf("0") }
        var maxUses by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Buat Voucher Baru") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = code, onValueChange = { code = it.uppercase() }, label = { Text("Kode Voucher") }, singleLine = true)
                    FilterChipRow(
                        listOf("percentage" to "Persen", "fixed_amount" to "Nominal"),
                        if (discountType == "percentage") "percentage" to "Persen" else "fixed_amount" to "Nominal",
                        { it.second },
                    ) { discountType = it.first }
                    OutlinedTextField(value = discountValue, onValueChange = { discountValue = it }, label = { Text("Nilai Diskon") }, singleLine = true)
                    OutlinedTextField(value = minTx, onValueChange = { minTx = it }, label = { Text("Min. Transaksi (IDR)") }, singleLine = true)
                    OutlinedTextField(value = maxUses, onValueChange = { maxUses = it }, label = { Text("Maks. Pemakaian (opsional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        scope.launch {
                            controller.create(
                                CreateVoucherRequest(
                                    code = code.trim(),
                                    discountType = discountType,
                                    discountValue = discountValue.toDoubleOrNull() ?: 0.0,
                                    minTransactionAmount = minTx.toLongOrNull() ?: 0L,
                                    maxUses = maxUses.toIntOrNull(),
                                    isActive = true,
                                ),
                                gate,
                            )
                        }
                    },
                    enabled = code.isNotBlank() && (discountValue.toDoubleOrNull() ?: 0.0) > 0,
                ) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Batal") } },
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "Hapus Voucher?",
            message = "Voucher ${target.code} akan dihapus permanen.",
            confirmLabel = "Hapus",
            isDestructive = true,
            onConfirm = {
                deleteTarget = null
                scope.launch { controller.delete(target.id, gate) }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}
