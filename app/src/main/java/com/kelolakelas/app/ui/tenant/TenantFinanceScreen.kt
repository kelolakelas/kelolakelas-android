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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.finance.TenantFinanceController
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.StatusTone
import com.kelolakelas.app.ui.components.statusToneFor
import kotlinx.coroutines.launch

@Composable
fun TenantFinanceScreen(
    controller: TenantFinanceController,
    gate: PermissionGate,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showBankDialog by remember { mutableStateOf(false) }
    var showWithdrawDialog by remember { mutableStateOf(false) }

    LaunchedEffect(gate) { controller.load(gate) }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Keuangan & Penarikan", onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.error?.let { item { FeedbackBanner(it, isError = true) } }
            state.feedbackMessage?.let { item { FeedbackBanner(it, isError = false) } }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Saldo Wallet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Tersedia: ${KelolaKelasFormatters.formatRupiah(state.wallet?.availableBalance ?: 0)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Tertahan: ${KelolaKelasFormatters.formatRupiah(state.wallet?.pendingBalance ?: 0)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (gate.canWithdrawBilling) {
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = { showWithdrawDialog = true },
                                enabled = state.primaryBankAccount != null,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Ajukan Penarikan Dana") }
                        }
                    }
                }
            }

            if (gate.canWithdrawBilling) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Rekening Bank Pencairan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = { showBankDialog = true }) { Text("Tambah Rekening") }
                    }
                }
                if (state.bankAccounts.isEmpty()) {
                    item { EmptyStateCard("Belum ada rekening bank") }
                } else {
                    items(state.bankAccounts, key = { it.id }) { bank ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${bank.bankCode} • ${bank.accountNumber}", fontWeight = FontWeight.SemiBold)
                                    Text(bank.accountName, style = MaterialTheme.typography.bodySmall)
                                }
                                if (bank.isPrimary) {
                                    StatusBadge("Utama", StatusTone.SUCCESS)
                                } else {
                                    TextButton(onClick = { scope.launch { controller.setPrimaryBankAccount(bank.id, gate) } }) {
                                        Text("Jadikan Utama")
                                    }
                                    IconButton(onClick = { scope.launch { controller.deleteBankAccount(bank.id, gate) } }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Hapus rekening")
                                    }
                                }
                            }
                        }
                    }
                }

                item { Text("Riwayat Penarikan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
                if (state.withdrawals.isEmpty()) {
                    item { EmptyStateCard("Belum ada riwayat penarikan") }
                } else {
                    items(state.withdrawals, key = { it.id }) { w ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(KelolaKelasFormatters.formatRupiah(w.amount), fontWeight = FontWeight.SemiBold)
                                    StatusBadge(w.status, statusToneFor(w.status))
                                }
                                Text("${w.bankCode} ${w.accountNumber} (${w.accountName})", style = MaterialTheme.typography.bodySmall)
                                if (w.status.equals("requested", ignoreCase = true)) {
                                    TextButton(onClick = { scope.launch { controller.cancelWithdrawal(w.id, gate) } }) {
                                        Text("Batalkan Penarikan")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Text("Mutasi / Ledger", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
            if (state.ledger.isEmpty()) {
                item { EmptyStateCard("Belum ada mutasi") }
            } else {
                items(state.ledger, key = { it.id }) { entry ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.entryType, fontWeight = FontWeight.Medium)
                                entry.description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                            Text(
                                KelolaKelasFormatters.formatRupiah(entry.amount),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBankDialog) {
        var bankCode by remember { mutableStateOf("") }
        var number by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var isPrimary by remember { mutableStateOf(state.bankAccounts.isEmpty()) }
        AlertDialog(
            onDismissRequest = { showBankDialog = false },
            title = { Text("Tambah Rekening Bank") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bankCode, onValueChange = { bankCode = it.uppercase() }, label = { Text("Kode Bank (mis. BCA)") }, singleLine = true)
                    OutlinedTextField(value = number, onValueChange = { number = it }, label = { Text("Nomor Rekening") }, singleLine = true)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Pemilik Rekening") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isPrimary, onCheckedChange = { isPrimary = it })
                        Text("Jadikan rekening utama")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBankDialog = false
                        scope.launch { controller.addBankAccount(bankCode, number, name, isPrimary, gate) }
                    },
                    enabled = bankCode.isNotBlank() && number.isNotBlank() && name.isNotBlank(),
                ) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showBankDialog = false }) { Text("Batal") } },
        )
    }

    if (showWithdrawDialog) {
        var amountText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showWithdrawDialog = false },
            title = { Text("Ajukan Penarikan Dana") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.primaryBankAccount?.let {
                        Text("Tujuan: ${it.bankCode} ${it.accountNumber} (${it.accountName})", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("Nominal (min. 50000)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = amountText.trim().toLongOrNull() ?: 0L
                        showWithdrawDialog = false
                        scope.launch { controller.requestWithdrawal(amt, gate) }
                    },
                    enabled = (amountText.trim().toLongOrNull() ?: 0L) >= 50_000L,
                ) { Text("Ajukan") }
            },
            dismissButton = { TextButton(onClick = { showWithdrawDialog = false }) { Text("Batal") } },
        )
    }
}
