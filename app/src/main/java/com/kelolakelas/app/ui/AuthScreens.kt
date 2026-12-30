package com.kelolakelas.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.model.RegisterTenantRequest
import kotlinx.coroutines.launch

private enum class AuthSubScreen {
    LOGIN,
    REGISTER,
    FORGOT_PASSWORD,
}

@Composable
fun AuthFlowScreen(sessionManager: SessionManager, initialBanner: String?) {
    var screen by remember { mutableStateOf(AuthSubScreen.LOGIN) }

    when (screen) {
        AuthSubScreen.LOGIN -> LoginScreen(
            sessionManager = sessionManager,
            initialBanner = initialBanner,
            onOpenRegister = { screen = AuthSubScreen.REGISTER },
            onOpenForgotPassword = { screen = AuthSubScreen.FORGOT_PASSWORD },
        )
        AuthSubScreen.REGISTER -> RegisterScreen(
            sessionManager = sessionManager,
            onBack = { screen = AuthSubScreen.LOGIN },
        )
        AuthSubScreen.FORGOT_PASSWORD -> ForgotPasswordScreen(
            sessionManager = sessionManager,
            onBack = { screen = AuthSubScreen.LOGIN },
        )
    }
}

@Composable
fun LoginScreen(
    sessionManager: SessionManager,
    initialBanner: String?,
    onOpenRegister: () -> Unit,
    onOpenForgotPassword: () -> Unit,
) {
    val isBusy by sessionManager.isBusy.collectAsState()
    val banner by sessionManager.bannerMessage.collectAsState()
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text("KelolaKelas", style = MaterialTheme.typography.headlineLarge)
        Text(
            "Satu aplikasi untuk Orang Tua, Pengajar, dan Admin.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val message = banner ?: initialBanner
        if (!message.isNullOrEmpty()) {
            Text(text = message, color = MaterialTheme.colorScheme.error)
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Email") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Kata sandi") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = { scope.launch { sessionManager.login(email, password) } },
            enabled = !isBusy && email.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isBusy) "Memproses..." else "Masuk")
        }

        TextButton(onClick = onOpenForgotPassword) {
            Text("Lupa kata sandi?")
        }
        TextButton(onClick = onOpenRegister) {
            Text("Belum punya akun? Daftar")
        }
    }
}

@Composable
fun RegisterScreen(sessionManager: SessionManager, onBack: () -> Unit) {
    val isBusy by sessionManager.isBusy.collectAsState()
    val banner by sessionManager.bannerMessage.collectAsState()
    val scope = rememberCoroutineScope()

    var isParent by remember { mutableStateOf(true) }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var tenantName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Daftar Akun", style = MaterialTheme.typography.headlineMedium)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isParent) "Akun Orang Tua" else "Akun Organisasi / Les")
            Switch(checked = !isParent, onCheckedChange = { isParent = !it })
        }

        if (!banner.isNullOrEmpty()) {
            Text(text = banner.orEmpty(), color = MaterialTheme.colorScheme.primary)
        }

        OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("Nama depan") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Nama belakang") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Nomor HP (opsional)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Kata sandi (min. 6 karakter)") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )

        if (!isParent) {
            OutlinedTextField(
                value = tenantName,
                onValueChange = { tenantName = it },
                label = { Text("Nama organisasi / bimbel") },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Button(
            onClick = {
                scope.launch {
                    val ok = if (isParent) {
                        sessionManager.registerParent(email, password, firstName, lastName, phone.ifBlank { null })
                    } else {
                        sessionManager.registerTenant(
                            RegisterTenantRequest(
                                email = email.trim(),
                                password = password,
                                firstName = firstName.trim(),
                                lastName = lastName.trim(),
                                phone = phone.trim().ifBlank { null },
                                tenantName = tenantName.trim(),
                            )
                        )
                    }
                    if (ok) onBack()
                }
            },
            enabled = !isBusy && firstName.isNotBlank() && lastName.isNotBlank() && email.isNotBlank() && password.length >= 6 && (isParent || tenantName.isNotBlank()),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isBusy) "Mendaftar..." else "Daftar")
        }

        TextButton(onClick = onBack) {
            Text("Kembali ke Masuk")
        }
    }
}

@Composable
fun ForgotPasswordScreen(sessionManager: SessionManager, onBack: () -> Unit) {
    val isBusy by sessionManager.isBusy.collectAsState()
    val banner by sessionManager.bannerMessage.collectAsState()
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text("Lupa Kata Sandi", style = MaterialTheme.typography.headlineMedium)
        Text("Masukkan email akun Anda. Jika terdaftar, kami akan mengirim tautan reset kata sandi.")
        if (!banner.isNullOrEmpty()) {
            Text(text = banner.orEmpty(), color = MaterialTheme.colorScheme.primary)
        }
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { scope.launch { sessionManager.requestPasswordReset(email) } },
            enabled = !isBusy && email.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Kirim Tautan Reset")
        }
        TextButton(onClick = onBack) { Text("Kembali") }
    }
}

@Composable
fun ResetPasswordScreen(sessionManager: SessionManager, token: String) {
    val isBusy by sessionManager.isBusy.collectAsState()
    val banner by sessionManager.bannerMessage.collectAsState()
    val scope = rememberCoroutineScope()
    var newPassword by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text("Atur Ulang Kata Sandi", style = MaterialTheme.typography.headlineMedium)
        if (!banner.isNullOrEmpty()) {
            Text(text = banner.orEmpty(), color = MaterialTheme.colorScheme.error)
        }
        OutlinedTextField(
            value = newPassword,
            onValueChange = { newPassword = it },
            label = { Text("Kata sandi baru (min. 6 karakter)") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { scope.launch { sessionManager.confirmPasswordReset(token, newPassword) } },
            enabled = !isBusy && newPassword.length >= 6,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Simpan Kata Sandi Baru")
        }
        TextButton(onClick = { sessionManager.deepLinkRouter.clearActiveRoute() }) {
            Text("Batal")
        }
    }
}
