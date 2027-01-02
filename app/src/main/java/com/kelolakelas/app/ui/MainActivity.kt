package com.kelolakelas.app.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.kelolakelas.app.core.auth.EncryptedKeystoreTokenStore
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.auth.SessionUiState
import com.kelolakelas.app.core.cache.FileLocalCacheStore
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.deeplink.AppRoute
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.core.push.NotificationChannels
import com.kelolakelas.app.core.push.PushNotificationBridge
import com.kelolakelas.app.core.push.PushPayloadIntentParser
import com.kelolakelas.app.core.push.PushPermissionStatus
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.ui.components.ConfirmDialog
import com.kelolakelas.app.ui.theme.KelolaKelasTheme
import kotlinx.coroutines.launch

class AppSessionViewModel(application: Application) : AndroidViewModel(application) {
    val sessionManager: SessionManager

    init {
        val config = AppConfig.fromBuildConfig()
        val tokenStore = EncryptedKeystoreTokenStore(application.applicationContext)
        val cacheStore = FileLocalCacheStore(application.cacheDir)
        val apiClient = KelolaKelasApiClient(config = config, tokenStore = tokenStore)
        sessionManager = SessionManager(
            apiClient = apiClient,
            cacheStore = cacheStore,
        )
        PushNotificationBridge.attach(sessionManager)
        NotificationChannels.ensureCreated(application.applicationContext)
        viewModelScope.launch {
            sessionManager.bootstrap()
        }
    }
}

class MainActivity : ComponentActivity() {
    private val appViewModel: AppSessionViewModel by viewModels()
    private val sessionManager: SessionManager get() = appViewModel.sessionManager
    private var requestedNotificationPrompt = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        lifecycleScope.launch {
            sessionManager.pushManager.updatePermissionStatus(
                if (granted) PushPermissionStatus.GRANTED else PushPermissionStatus.DENIED,
                isAuthenticated = sessionManager.isAuthenticated(),
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleIncomingIntent(intent)

        setContent {
            KelolaKelasTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val state by sessionManager.state.collectAsState()
                    LaunchedEffect(state) {
                        if (!requestedNotificationPrompt && (state is SessionUiState.Parent || state is SessionUiState.TenantOps)) {
                            requestedNotificationPrompt = true
                            requestNotificationPermissionIfNeeded()
                        }
                    }
                    RootScreen(sessionManager = sessionManager)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val rawUrl = intent?.dataString
        if (!rawUrl.isNullOrBlank()) {
            sessionManager.deepLinkRouter.handle(rawUrl, isAuthenticated = sessionManager.isAuthenticated())
        }
        val extras = PushPayloadIntentParser.parseExtras(intent)
        if (extras.isNotEmpty()) {
            val target = ChatController.routeFromPushPayload(extras)
            if (target != null) {
                sessionManager.handlePushTarget(target)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
        } else {
            lifecycleScope.launch {
                sessionManager.pushManager.updatePermissionStatus(
                    PushPermissionStatus.GRANTED,
                    isAuthenticated = sessionManager.isAuthenticated(),
                )
            }
        }
    }
}

@Composable
fun RootScreen(sessionManager: SessionManager) {
    val state by sessionManager.state.collectAsState()
    val activeRoute by sessionManager.deepLinkRouter.activeRoute.collectAsState()
    val pendingSwitch by sessionManager.pendingCrossTenantSwitch.collectAsState()
    val scope = rememberCoroutineScope()

    var guestCatalogOpen by remember { mutableStateOf(false) }
    var guestInitialClassId by remember { mutableStateOf<String?>(null) }
    var guestInitialTenantId by remember { mutableStateOf<String?>(null) }

    if (pendingSwitch != null) {
        ConfirmDialog(
            title = "Ganti Lembaga?",
            message = "Notifikasi ini berasal dari lembaga lain. Beralih ke lembaga tersebut untuk membuka detailnya?",
            confirmLabel = "Ya, Beralih",
            onConfirm = {
                scope.launch { sessionManager.confirmCrossTenantSwitch() }
            },
            onDismiss = { sessionManager.dismissCrossTenantSwitch() },
        )
    }

    when (val route = activeRoute) {
        is AppRoute.ResetPassword -> {
            ResetPasswordScreen(
                token = route.token,
                sessionManager = sessionManager,
                onDone = { sessionManager.deepLinkRouter.clearActiveRoute() },
            )
            return
        }
        is AppRoute.Invitation -> {
            InvitationScreen(
                token = route.token,
                sessionManager = sessionManager,
                onDone = { sessionManager.deepLinkRouter.clearActiveRoute() },
            )
            return
        }
        is AppRoute.CatalogClass -> {
            if (!sessionManager.isAuthenticated()) {
                guestInitialClassId = route.classId
                guestCatalogOpen = true
                sessionManager.deepLinkRouter.clearActiveRoute()
            }
        }
        is AppRoute.TenantPublic -> {
            if (!sessionManager.isAuthenticated()) {
                guestInitialTenantId = route.tenantId
                guestCatalogOpen = true
                sessionManager.deepLinkRouter.clearActiveRoute()
            }
        }
        else -> Unit
    }

    when (val current = state) {
        SessionUiState.Booting -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Memuat sesi KelolaKelas...")
                }
            }
        }
        is SessionUiState.BootstrapError -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Gagal Memuat Sesi", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(current.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { scope.launch { sessionManager.bootstrap() } },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Coba Lagi")
                }
            }
        }
        is SessionUiState.Unauthenticated -> {
            if (guestCatalogOpen) {
                GuestCatalogScreen(
                    apiClient = sessionManager.apiClient,
                    initialClassId = guestInitialClassId,
                    initialTenantId = guestInitialTenantId,
                    onClose = {
                        guestCatalogOpen = false
                        guestInitialClassId = null
                        guestInitialTenantId = null
                    },
                    onRequireLogin = {
                        guestCatalogOpen = false
                        guestInitialClassId = null
                        guestInitialTenantId = null
                    },
                )
            } else {
                AuthFlowScreen(
                    sessionManager = sessionManager,
                    initialMessage = current.message,
                    onOpenCatalog = {
                        guestInitialClassId = null
                        guestInitialTenantId = null
                        guestCatalogOpen = true
                    },
                )
            }
        }
        is SessionUiState.Parent -> {
            ParentShellScreen(user = current.user, sessionManager = sessionManager)
        }
        is SessionUiState.TenantOps -> {
            TenantOpsShellScreen(
                user = current.user,
                memberships = current.memberships,
                activeMembership = current.activeMembership,
                membershipError = current.membershipError,
                sessionManager = sessionManager,
            )
        }
        is SessionUiState.PlatformAdminWebOnly -> {
            PlatformAdminWebOnlyScreen(
                user = current.user,
                sessionManager = sessionManager,
            )
        }
        is SessionUiState.NoActiveMemberships -> {
            NoActiveMembershipsScreen(user = current.user, sessionManager = sessionManager)
        }
    }
}
