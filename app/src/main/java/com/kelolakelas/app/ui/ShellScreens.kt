package com.kelolakelas.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.TenantMembershipChoice
import kotlinx.coroutines.launch

@Composable
fun ParentShellScreen(sessionManager: SessionManager, user: AuthMeResponse) {
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Halo, ${user.fullName}", style = MaterialTheme.typography.headlineMedium)
        Text("Ringkasan jadwal, progres belajar, tagihan VA/QRIS, dan chat akan tersedia di sini.")
        OutlinedButton(onClick = { scope.launch { sessionManager.logout(allDevices = false) } }) {
            Text("Keluar dari Perangkat Ini")
        }
        TextButton(onClick = { scope.launch { sessionManager.logout(allDevices = true) } }) {
            Text("Keluar dari Semua Perangkat")
        }
    }
}

@Composable
fun TenantOpsShellScreen(
    sessionManager: SessionManager,
    user: AuthMeResponse,
    memberships: List<TenantMembershipChoice>,
    activeMembership: OwnMembershipResponse?,
    membershipError: String?,
) {
    val scope = rememberCoroutineScope()
    var showSwitcher by remember { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<TenantMembershipChoice?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Operasional", style = MaterialTheme.typography.headlineMedium)
        Text("Akun: ${user.fullName}")
        Text("Peran: ${activeMembership?.roleName ?: "Menunggu verifikasi izin"}")

        if (!membershipError.isNullOrEmpty()) {
            Text(text = membershipError, color = MaterialTheme.colorScheme.error)
            Button(onClick = { scope.launch { sessionManager.retryMembershipLoad() } }) {
                Text("Muat Ulang Hak Akses")
            }
        }

        if (activeMembership != null) {
            Text("Modul Aktif:", style = MaterialTheme.typography.titleMedium)
            Text("• Sesi Mengajar Saya")
            if (activeMembership.hasPermission("chat:manage")) Text("• Chat & Persetujuan")
            if (activeMembership.hasPermission("report:read")) Text("• Rapor Siswa")
            if (activeMembership.hasPermission("member:read")) Text("• Anggota Organisasi")
        }

        if (memberships.size > 1) {
            Button(onClick = { showSwitcher = true }) {
                Text("Ganti Organisasi")
            }
        }

        OutlinedButton(onClick = { scope.launch { sessionManager.logout(allDevices = false) } }) {
            Text("Keluar dari Perangkat Ini")
        }
        TextButton(onClick = { scope.launch { sessionManager.logout(allDevices = true) } }) {
            Text("Keluar dari Semua Perangkat")
        }
    }

    if (showSwitcher) {
        AlertDialog(
            onDismissRequest = { showSwitcher = false },
            title = { Text("Pilih Organisasi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    memberships.forEach { choice ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSwitcher = false
                                    if (choice.tenantId != user.tenantId) {
                                        candidate = choice
                                    }
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(choice.tenantName, style = MaterialTheme.typography.titleSmall)
                            Text(choice.roleName, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSwitcher = false }) { Text("Tutup") }
            },
        )
    }

    val switchTarget = candidate
    if (switchTarget != null) {
        AlertDialog(
            onDismissRequest = { candidate = null },
            title = { Text("Ganti Organisasi?") },
            text = {
                Text("Semua data sementara organisasi sebelumnya akan ditutup sebelum memuat ${switchTarget.tenantName}.")
            },
            confirmButton = {
                Button(onClick = {
                    candidate = null
                    scope.launch { sessionManager.switchTenant(switchTarget.tenantId) }
                }) {
                    Text("Ganti")
                }
            },
            dismissButton = {
                TextButton(onClick = { candidate = null }) { Text("Batal") }
            },
        )
    }
}

@Composable
fun NoActiveMembershipsScreen(sessionManager: SessionManager, user: AuthMeResponse) {
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Belum Ada Organisasi Aktif", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "Akun ${user.email} belum terhubung dengan organisasi aktif. Terima undangan dari admin atau hubungi pengelola.",
            textAlign = TextAlign.Start,
        )
        OutlinedButton(onClick = { scope.launch { sessionManager.logout() } }) {
            Text("Keluar")
        }
    }
}
