package com.kelolakelas.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.kelolakelas.app.core.auth.EncryptedKeystoreTokenStore
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.auth.SessionUiState
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.deeplink.AppRoute
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.core.push.PushPermissionStatus
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var sessionManager: SessionManager

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        lifecycleScope.launch {
            sessionManager.pushManager.updatePermissionStatus(
                if (granted) PushPermissionStatus.GRANTED else PushPermissionStatus.DENIED,
                isAuthenticated = sessionManager.isAuthenticated(),
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val config = AppConfig()
        val apiClient = KelolaKelasApiClient(
            config = config,
            tokenStore = EncryptedKeystoreTokenStore(applicationContext),
        )
        sessionManager = SessionManager(apiClient = apiClient)

        handleIncomingIntent(intent)

        lifecycleScope.launch {
            sessionManager.bootstrap()
            requestOptionalNotificationPermission()
        }

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    RootScreen(sessionManager = sessionManager)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val rawUrl = intent?.dataString ?: return
        sessionManager.deepLinkRouter.handle(rawUrl, isAuthenticated = sessionManager.isAuthenticated())
    }

    private fun requestOptionalNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch {
                sessionManager.pushManager.updatePermissionStatus(
                    PushPermissionStatus.GRANTED,
                    isAuthenticated = sessionManager.isAuthenticated(),
                )
            }
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            lifecycleScope.launch {
                sessionManager.pushManager.updatePermissionStatus(
                    PushPermissionStatus.GRANTED,
                    isAuthenticated = sessionManager.isAuthenticated(),
                )
            }
        } else {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
fun RootScreen(sessionManager: SessionManager) {
    val state by sessionManager.state.collectAsState()
    val activeRoute by sessionManager.deepLinkRouter.activeRoute.collectAsState()
    val scope = rememberCoroutineScope()

    val route = activeRoute
    if (route is AppRoute.ResetPassword) {
        ResetPasswordScreen(sessionManager = sessionManager, token = route.token)
        return
    }

    when (val current = state) {
        SessionUiState.Booting -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text(
                    text = "Memuat sesi KelolaKelas...",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        is SessionUiState.Unauthenticated -> {
            AuthFlowScreen(sessionManager = sessionManager, initialBanner = current.message)
        }
        is SessionUiState.BootstrapError -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = current.message,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                Button(onClick = { scope.launch { sessionManager.bootstrap() } }) {
                    Text("Coba Lagi")
                }
            }
        }
        is SessionUiState.Parent -> {
            ParentShellScreen(sessionManager = sessionManager, user = current.user)
        }
        is SessionUiState.TenantOps -> {
            TenantOpsShellScreen(
                sessionManager = sessionManager,
                user = current.user,
                memberships = current.memberships,
                activeMembership = current.activeMembership,
                membershipError = current.membershipError,
            )
        }
        is SessionUiState.NoActiveMemberships -> {
            NoActiveMembershipsScreen(sessionManager = sessionManager, user = current.user)
        }
    }
}
