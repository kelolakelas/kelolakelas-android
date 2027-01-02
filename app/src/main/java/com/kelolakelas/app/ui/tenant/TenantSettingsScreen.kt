package com.kelolakelas.app.ui.tenant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.settings.TenantSettingsController
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import kotlinx.coroutines.launch

@Composable
fun TenantSettingsScreen(
    controller: TenantSettingsController,
    gate: PermissionGate,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()

    var name by remember(state.settings) { mutableStateOf(state.settings?.name.orEmpty()) }
    var phone by remember(state.settings) { mutableStateOf(state.settings?.phone.orEmpty()) }
    var address by remember(state.settings) { mutableStateOf(state.settings?.address.orEmpty()) }
    var about by remember(state.settings) { mutableStateOf(state.settings?.aboutText.orEmpty()) }

    var locAddress by remember(state.location) { mutableStateOf(state.location?.address.orEmpty()) }
    var latitude by remember(state.location) { mutableStateOf(state.location?.latitude?.toString().orEmpty()) }
    var longitude by remember(state.location) { mutableStateOf(state.location?.longitude?.toString().orEmpty()) }

    LaunchedEffect(gate) { controller.load(gate) }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Pengaturan Lembaga", onBack = onBack) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.error?.let { FeedbackBanner(it, isError = true) }
            state.feedbackMessage?.let { FeedbackBanner(it, isError = false) }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Profil Lembaga", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Lembaga") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Nomor Telepon") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Alamat") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = about, onValueChange = { about = it }, label = { Text("Tentang Lembaga") }, modifier = Modifier.fillMaxWidth(), maxLines = 4)
                    if (gate.canUpdateSettings) {
                        Button(
                            onClick = { scope.launch { controller.saveProfile(name, phone, address, about, gate) } },
                            enabled = !state.isLoading && name.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Simpan Profil") }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Lokasi & Koordinat", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(value = locAddress, onValueChange = { locAddress = it }, label = { Text("Alamat Lokasi") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = latitude, onValueChange = { latitude = it }, label = { Text("Latitude (opsional)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = longitude, onValueChange = { longitude = it }, label = { Text("Longitude (opsional)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    if (gate.canUpdateSettings) {
                        Button(
                            onClick = { scope.launch { controller.saveLocation(locAddress, latitude, longitude, gate) } },
                            enabled = !state.isLoading && locAddress.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Simpan Lokasi") }
                    }
                }
            }
        }
    }
}
