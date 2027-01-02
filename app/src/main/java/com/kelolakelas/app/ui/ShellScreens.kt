package com.kelolakelas.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.ui.components.KelolaKelasBrandHeader
import kotlinx.coroutines.launch

@Composable
fun NoActiveMembershipsScreen(
    user: AuthMeResponse,
    sessionManager: SessionManager,
) {
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KelolaKelasBrandHeader(subtitle = "Tidak Ada Keanggotaan Aktif")
        Text("Halo, ${user.fullName}", style = MaterialTheme.typography.titleMedium)
        Text(
            "Akun Anda saat ini belum terhubung ke lembaga aktif mana pun. Minta undangan dari admin lembaga atau coba muat ulang.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { scope.launch { sessionManager.bootstrap() } },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Muat Ulang")
        }
        OutlinedButton(
            onClick = { scope.launch { sessionManager.logout(allDevices = false) } },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Keluar")
        }
    }
}
