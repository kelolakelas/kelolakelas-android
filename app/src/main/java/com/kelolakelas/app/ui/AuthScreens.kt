package com.kelolakelas.app.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.RegisterTenantRequest
import com.kelolakelas.app.feature.auth.InvitationController
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.KelolaKelasBrandHeader
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import kotlinx.coroutines.launch

private enum class AuthSubScreen { LOGIN, REGISTER, FORGOT }

@Composable
fun AuthFlowScreen(
    sessionManager: SessionManager,
    initialMessage: String?,
    onOpenCatalog: () -> Unit,
) {
    var subScreen by remember { mutableStateOf(AuthSubScreen.LOGIN) }

    fun navigateTo(target: AuthSubScreen) {
        sessionManager.clearBanner()
        subScreen = target
    }

    when (subScreen) {
        AuthSubScreen.LOGIN -> LoginScreen(
            sessionManager = sessionManager,
            initialMessage = initialMessage,
            onNavigateRegister = { navigateTo(AuthSubScreen.REGISTER) },
            onNavigateForgot = { navigateTo(AuthSubScreen.FORGOT) },
            onOpenCatalog = onOpenCatalog,
        )
        AuthSubScreen.REGISTER -> RegisterScreen(
            sessionManager = sessionManager,
            onBackToLogin = { subScreen = AuthSubScreen.LOGIN },
        )
        AuthSubScreen.FORGOT -> ForgotPasswordScreen(
            sessionManager = sessionManager,
            onBackToLogin = { subScreen = AuthSubScreen.LOGIN },
        )
    }
}

@Composable
private fun LoginScreen(
    sessionManager: SessionManager,
    initialMessage: String?,
    onNavigateRegister: () -> Unit,
    onNavigateForgot: () -> Unit,
    onOpenCatalog: () -> Unit,
) {
    val isBusy by sessionManager.isBusy.collectAsState()
    val banner by sessionManager.bannerMessage.collectAsState()
    val bannerIsError by sessionManager.bannerIsError.collectAsState()
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        KelolaKelasBrandHeader(subtitle = "Masuk ke akun Anda")

        val activeBanner = banner ?: initialMessage
        if (!activeBanner.isNullOrBlank()) {
            FeedbackBanner(
                message = activeBanner,
                isError = if (banner != null) bannerIsError else false,
            )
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
            label = { Text("Kata Sandi") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = { scope.launch { sessionManager.login(email, password) } },
            enabled = !isBusy && email.isNotBlank() && password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (isBusy) CircularProgressIndicator(modifier = Modifier.height(20.dp))
            else Text("Masuk")
        }

        TextButton(onClick = onNavigateForgot, modifier = Modifier.fillMaxWidth()) {
            Text("Lupa Kata Sandi?")
        }
        OutlinedButton(onClick = onNavigateRegister, modifier = Modifier.fillMaxWidth()) {
            Text("Daftar Akun Baru")
        }
        OutlinedButton(onClick = onOpenCatalog, modifier = Modifier.fillMaxWidth()) {
            Text("Jelajahi Katalog Kelas")
        }
    }
}

@Composable
private fun RegisterScreen(
    sessionManager: SessionManager,
    onBackToLogin: () -> Unit,
) {
    val isBusy by sessionManager.isBusy.collectAsState()
    val banner by sessionManager.bannerMessage.collectAsState()
    val bannerIsError by sessionManager.bannerIsError.collectAsState()
    val scope = rememberCoroutineScope()

    var isTenantMode by remember { mutableStateOf(false) }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var tenantName by remember { mutableStateOf("") }
    var tenantPhone by remember { mutableStateOf("") }
    var tenantAddress by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Daftar Akun",
                onBack = {
                    sessionManager.clearBanner()
                    onBackToLogin()
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !isTenantMode,
                    onClick = { isTenantMode = false },
                    label = { Text("Orang Tua") },
                )
                FilterChip(
                    selected = isTenantMode,
                    onClick = { isTenantMode = true },
                    label = { Text("Lembaga / Tenant") },
                )
            }

            if (!banner.isNullOrBlank()) {
                FeedbackBanner(message = banner.orEmpty(), isError = bannerIsError)
            }

            if (isTenantMode) {
                OutlinedTextField(
                    value = tenantName,
                    onValueChange = { tenantName = it },
                    label = { Text("Nama Lembaga") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tenantPhone,
                    onValueChange = { tenantPhone = it },
                    label = { Text("Telepon Lembaga (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tenantAddress,
                    onValueChange = { tenantAddress = it },
                    label = { Text("Alamat Lembaga (opsional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                value = firstName,
                onValueChange = { firstName = it },
                label = { Text("Nama Depan") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = lastName,
                onValueChange = { lastName = it },
                label = { Text("Nama Belakang") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Nomor HP (opsional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Kata Sandi (min. 6 karakter)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = {
                    scope.launch {
                        val ok = if (isTenantMode) {
                            sessionManager.registerTenant(
                                RegisterTenantRequest(
                                    email = email.trim(),
                                    password = password,
                                    firstName = firstName.trim(),
                                    lastName = lastName.trim(),
                                    phone = phone.trim().takeIf { it.isNotEmpty() },
                                    tenantName = tenantName.trim(),
                                    tenantPhone = tenantPhone.trim().takeIf { it.isNotEmpty() },
                                    tenantAddress = tenantAddress.trim().takeIf { it.isNotEmpty() },
                                )
                            )
                        } else {
                            sessionManager.registerParent(email, password, firstName, lastName, phone)
                        }
                        if (ok && !isTenantMode) {
                            onBackToLogin()
                        }
                    }
                },
                enabled = !isBusy && firstName.isNotBlank() && email.isNotBlank() && password.length >= 6 &&
                    (!isTenantMode || tenantName.isNotBlank()),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Daftar")
            }
        }
    }
}

@Composable
private fun ForgotPasswordScreen(
    sessionManager: SessionManager,
    onBackToLogin: () -> Unit,
) {
    val isBusy by sessionManager.isBusy.collectAsState()
    val banner by sessionManager.bannerMessage.collectAsState()
    val bannerIsError by sessionManager.bannerIsError.collectAsState()
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Lupa Kata Sandi",
                onBack = {
                    sessionManager.clearBanner()
                    onBackToLogin()
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!banner.isNullOrBlank()) {
                FeedbackBanner(message = banner.orEmpty(), isError = bannerIsError)
            }
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email terdaftar") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { scope.launch { sessionManager.requestPasswordReset(email) } },
                enabled = !isBusy && email.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Kirim Tautan Reset")
            }
        }
    }
}

@Composable
fun ResetPasswordScreen(
    token: String,
    sessionManager: SessionManager,
    onDone: () -> Unit,
) {
    val isBusy by sessionManager.isBusy.collectAsState()
    val banner by sessionManager.bannerMessage.collectAsState()
    val bannerIsError by sessionManager.bannerIsError.collectAsState()
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Atur Ulang Kata Sandi", onBack = onDone) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!banner.isNullOrBlank()) {
                FeedbackBanner(message = banner.orEmpty(), isError = bannerIsError)
            }
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Kata Sandi Baru") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = confirm,
                onValueChange = { confirm = it },
                label = { Text("Konfirmasi Kata Sandi") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    scope.launch {
                        if (sessionManager.confirmPasswordReset(token, password)) onDone()
                    }
                },
                enabled = !isBusy && password.length >= 6 && password == confirm,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Simpan Kata Sandi")
            }
        }
    }
}

@Composable
fun InvitationScreen(
    token: String,
    sessionManager: SessionManager,
    onDone: () -> Unit,
) {
    val controller = remember(sessionManager.apiClient) { InvitationController(sessionManager.apiClient) }
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    val isAuthenticated = sessionManager.isAuthenticated()

    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    LaunchedEffect(token) {
        controller.verify(token)
    }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Undangan Lembaga", onBack = onDone) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isLoading) {
                CircularProgressIndicator()
            }
            state.error?.let { FeedbackBanner(message = it, isError = true) }
            state.feedbackMessage?.let { FeedbackBanner(message = it, isError = false) }

            val inv = state.invitation
            if (inv != null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(inv.tenantName.ifBlank { "Lembaga" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Role: ${inv.roleName}", style = MaterialTheme.typography.bodyMedium)
                        Text("Email diundang: ${inv.email}", style = MaterialTheme.typography.bodySmall)
                    }
                }

                if (state.acceptedResult != null) {
                    Button(
                        onClick = {
                            scope.launch {
                                sessionManager.refreshAfterInvitationAccepted(state.acceptedResult?.tenantId)
                                onDone()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Masuk ke Lembaga")
                    }
                } else if (state.registeredSuccess) {
                    Button(
                        onClick = {
                            sessionManager.setInfoBanner("Akun berhasil dibuat. Silakan masuk.")
                            onDone()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Ke Halaman Masuk")
                    }
                } else if (inv.existingAccount) {
                    if (isAuthenticated) {
                        Text("Akun Anda sudah terdaftar. Terima undangan ini menggunakan sesi yang sedang aktif.")
                        Button(
                            onClick = { scope.launch { controller.acceptExistingAccount() } },
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Terima Undangan")
                        }
                    } else {
                        Text("Email ini sudah memiliki akun KelolaKelas. Masuk terlebih dahulu untuk menerima undangan.")
                        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                            Text("Masuk Terlebih Dahulu")
                        }
                    }
                } else {
                    Text("Buat akun baru untuk bergabung dengan ${inv.tenantName}.")
                    OutlinedTextField(
                        value = firstName,
                        onValueChange = { firstName = it },
                        label = { Text("Nama Depan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = lastName,
                        onValueChange = { lastName = it },
                        label = { Text("Nama Belakang") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Kata Sandi (min. 6 karakter)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { scope.launch { controller.registerNewAccount(firstName, lastName, password) } },
                        enabled = !state.isLoading && firstName.isNotBlank() && password.length >= 6,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Buat Akun & Terima Undangan")
                    }
                }
            }
        }
    }
}

@Composable
fun PlatformAdminWebOnlyScreen(
    user: AuthMeResponse,
    sessionManager: SessionManager,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val url = "${sessionManager.apiClient.config.webBaseUrl.trimEnd('/')}/platform/login"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KelolaKelasBrandHeader(subtitle = "Portal Admin Platform")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Halo, ${user.fullName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Pengelolaan Admin Platform (2FA TOTP, konfigurasi biaya, persetujuan Creator & penarikan) hanya tersedia melalui aplikasi Web.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Button(
            onClick = {
                try {
                    CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
                } catch (_: ActivityNotFoundException) {
                    sessionManager.setErrorBanner("Browser tidak tersedia untuk membuka portal web.")
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Buka Portal Platform di Web")
        }
        OutlinedButton(
            onClick = { scope.launch { sessionManager.logout(allDevices = false) } },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Keluar")
        }
    }
}
