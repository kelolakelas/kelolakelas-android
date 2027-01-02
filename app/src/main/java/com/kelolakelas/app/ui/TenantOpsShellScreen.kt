package com.kelolakelas.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Class
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.RescheduleSessionRequest
import com.kelolakelas.app.core.model.ScheduleSlotDto
import com.kelolakelas.app.core.model.TenantMembershipChoice
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.feature.chat.ChatWebSocketManager
import com.kelolakelas.app.feature.chat.OkHttpChatWsTransport
import com.kelolakelas.app.feature.chat.PushDeepLinkTarget
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.classes.TenantClassesController
import com.kelolakelas.app.feature.tenant.enrollments.TenantEnrollmentsController
import com.kelolakelas.app.feature.tenant.finance.TenantFinanceController
import com.kelolakelas.app.feature.tenant.members.TenantMembersController
import com.kelolakelas.app.feature.tenant.overview.TenantOverviewController
import com.kelolakelas.app.feature.tenant.reports.TeacherReportsController
import com.kelolakelas.app.feature.tenant.roles.TenantRolesController
import com.kelolakelas.app.feature.tenant.schedulerequests.ScheduleRequestsState
import com.kelolakelas.app.feature.tenant.schedulerequests.TenantScheduleRequestsController
import com.kelolakelas.app.feature.tenant.sessions.SessionDateRangeFilter
import com.kelolakelas.app.feature.tenant.sessions.TeacherSessionsController
import com.kelolakelas.app.feature.tenant.settings.TenantSettingsController
import com.kelolakelas.app.feature.tenant.transactions.TenantTransactionsController
import com.kelolakelas.app.feature.tenant.vouchers.TenantVouchersController
import com.kelolakelas.app.ui.components.ConfirmDialog
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.StatusTone
import com.kelolakelas.app.ui.components.attendanceStatusLabel
import com.kelolakelas.app.ui.components.dayOfWeekLabel
import com.kelolakelas.app.ui.components.statusToneFor
import com.kelolakelas.app.ui.tenant.TenantClassesScreen
import com.kelolakelas.app.ui.tenant.TenantEnrollmentsScreen
import com.kelolakelas.app.ui.tenant.TenantFinanceScreen
import com.kelolakelas.app.ui.tenant.TenantMembersScreen
import com.kelolakelas.app.ui.tenant.TenantReportsScreen
import com.kelolakelas.app.ui.tenant.TenantRolesScreen
import com.kelolakelas.app.ui.tenant.TenantSettingsScreen
import com.kelolakelas.app.ui.tenant.TenantTransactionsScreen
import com.kelolakelas.app.ui.tenant.TenantVouchersScreen
import kotlinx.coroutines.launch

private enum class TenantTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Beranda", Icons.Filled.Home),
    SESSIONS("Sesi", Icons.Filled.CalendarMonth),
    REQUESTS("Usulan", Icons.Filled.Inbox),
    CHAT("Chat", Icons.Filled.ChatBubble),
    MANAGE("Kelola", Icons.Filled.MoreHoriz),
}

private enum class ManageDestination {
    HUB,
    REPORTS,
    CLASSES,
    ENROLLMENTS,
    VOUCHERS,
    TRANSACTIONS,
    FINANCE,
    MEMBERS,
    ROLES,
    SETTINGS,
}

@Composable
fun TenantOpsShellScreen(
    user: AuthMeResponse,
    memberships: List<TenantMembershipChoice>,
    activeMembership: OwnMembershipResponse?,
    membershipError: String?,
    sessionManager: SessionManager,
) {
    val api = sessionManager.apiClient
    val gate = remember(activeMembership) { PermissionGate.from(activeMembership) }
    val isCreator = remember(activeMembership) { PermissionGate.isCreatorRole(activeMembership) }

    val overviewController = remember(api) { TenantOverviewController(api) }
    val sessionsController = remember(api) { TeacherSessionsController(api) }
    val reportsController = remember(api) { TeacherReportsController(api) }
    val requestsController = remember(api) { TenantScheduleRequestsController(api) }
    val classesController = remember(api) { TenantClassesController(api) }
    val enrollmentsController = remember(api) { TenantEnrollmentsController(api) }
    val vouchersController = remember(api) { TenantVouchersController(api) }
    val transactionsController = remember(api) { TenantTransactionsController(api) }
    val financeController = remember(api) { TenantFinanceController(api) }
    val membersController = remember(api) { TenantMembersController(api) }
    val rolesController = remember(api) { TenantRolesController(api) }
    val settingsController = remember(api) { TenantSettingsController(api) }
    val chatController = remember(api) { ChatController(api) }
    val wsManager = remember(api) {
        ChatWebSocketManager(
            apiBaseUrl = api.config.apiBaseUrl,
            mintTicket = { api.mintChatWsTicket().ticket },
            restCatchUp = { chatController.catchUpActiveConversation() },
            transport = OkHttpChatWsTransport(api.newWebSocketHttpClient()),
        )
    }

    val requestsState by requestsController.state.collectAsState()
    val chatState by chatController.state.collectAsState()
    val wsState by wsManager.connectionState.collectAsState()
    val pendingPush by sessionManager.pendingPushTarget.collectAsState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableStateOf(TenantTab.OVERVIEW) }
    var manageDestination by remember { mutableStateOf(ManageDestination.HUB) }

    DisposableEffect(sessionManager, wsManager) {
        val unregister = sessionManager.registerTenantTeardown {
            wsManager.teardown()
            overviewController.clear()
            sessionsController.clear()
            reportsController.clear()
            requestsController.clear()
            classesController.clear()
            enrollmentsController.clear()
            vouchersController.clear()
            transactionsController.clear()
            financeController.clear()
            membersController.clear()
            rolesController.clear()
            settingsController.clear()
            chatController.clear()
        }
        onDispose {
            unregister()
            wsManager.teardown()
        }
    }

    LaunchedEffect(user.tenantId, gate) {
        overviewController.load(gate)
        if (gate.canViewSessions) sessionsController.loadMySessions(gate)
        if (gate.canViewScheduleRequests) requestsController.loadRequests(gate)
        if (gate.canManageChat) chatController.loadInbox(page = 1)
    }

    LaunchedEffect(wsManager) {
        wsManager.events.collect { event -> chatController.applyWsEvent(event) }
    }

    LaunchedEffect(pendingPush) {
        val target = sessionManager.consumePendingPushTarget() ?: return@LaunchedEffect
        when (target) {
            is PushDeepLinkTarget.ChatConversation -> {
                selectedTab = TenantTab.CHAT
                chatController.openConversation(target.conversationId)
            }
            is PushDeepLinkTarget.ScheduleRequestDetail -> {
                selectedTab = TenantTab.REQUESTS
                requestsController.loadRequests(gate)
            }
            else -> Unit
        }
    }

    DisposableEffect(lifecycleOwner, wsManager, gate) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (gate.canManageChat) scope.launch { wsManager.onForeground() }
                Lifecycle.Event.ON_STOP -> wsManager.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                TenantTab.entries.forEach { tab ->
                    val enabled = when (tab) {
                        TenantTab.SESSIONS -> gate.canViewSessions
                        TenantTab.REQUESTS -> gate.canViewScheduleRequests
                        TenantTab.CHAT -> gate.canManageChat
                        else -> true
                    }
                    if (!enabled) return@forEach
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = {
                            selectedTab = tab
                            if (tab == TenantTab.MANAGE) manageDestination = ManageDestination.HUB
                        },
                        icon = {
                            when {
                                tab == TenantTab.CHAT && chatState.unreadBadgeText != null -> {
                                    BadgedBox(badge = { Badge { Text(chatState.unreadBadgeText!!) } }) {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                }
                                tab == TenantTab.REQUESTS && requestsState.pendingBadgeText != null -> {
                                    BadgedBox(badge = { Badge { Text(requestsState.pendingBadgeText!!) } }) {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                }
                                else -> Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label, maxLines = 1) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (selectedTab) {
                TenantTab.OVERVIEW -> TenantOverviewTab(
                    user = user,
                    activeMembership = activeMembership,
                    membershipError = membershipError,
                    controller = overviewController,
                    gate = gate,
                    onRetryMembership = { scope.launch { sessionManager.retryMembershipLoad() } },
                    onNavigateManage = { dest ->
                        selectedTab = TenantTab.MANAGE
                        manageDestination = dest
                    },
                )
                TenantTab.SESSIONS -> TeacherSessionsTab(controller = sessionsController, gate = gate)
                TenantTab.REQUESTS -> TenantScheduleRequestsTab(
                    controller = requestsController,
                    gate = gate,
                    onOpenChat = { requestId ->
                        selectedTab = TenantTab.CHAT
                        scope.launch { chatController.createOrOpenConversation("schedule_request", requestId) }
                    },
                )
                TenantTab.CHAT -> ChatInboxScreen(
                    controller = chatController,
                    wsState = wsState,
                    currentUserId = user.userId,
                    isTenant = true,
                    onCreateStaffChat = {
                        scope.launch { chatController.createOrOpenConversation("staff") }
                    },
                )
                TenantTab.MANAGE -> when (manageDestination) {
                    ManageDestination.HUB -> TenantManageHub(
                        user = user,
                        memberships = memberships,
                        activeMembership = activeMembership,
                        gate = gate,
                        sessionManager = sessionManager,
                        onOpen = { manageDestination = it },
                    )
                    ManageDestination.REPORTS -> TenantReportsScreen(
                        controller = reportsController,
                        gate = gate,
                        onBack = { manageDestination = ManageDestination.HUB },
                        onOpenReportChat = { reportId ->
                            selectedTab = TenantTab.CHAT
                            scope.launch { chatController.createOrOpenConversation("report", reportId) }
                        },
                    )
                    ManageDestination.CLASSES -> TenantClassesScreen(
                        controller = classesController,
                        gate = gate,
                        onBack = { manageDestination = ManageDestination.HUB },
                    )
                    ManageDestination.ENROLLMENTS -> TenantEnrollmentsScreen(
                        controller = enrollmentsController,
                        gate = gate,
                        onBack = { manageDestination = ManageDestination.HUB },
                    )
                    ManageDestination.VOUCHERS -> TenantVouchersScreen(
                        controller = vouchersController,
                        gate = gate,
                        onBack = { manageDestination = ManageDestination.HUB },
                    )
                    ManageDestination.TRANSACTIONS -> TenantTransactionsScreen(
                        controller = transactionsController,
                        gate = gate,
                        onBack = { manageDestination = ManageDestination.HUB },
                    )
                    ManageDestination.FINANCE -> TenantFinanceScreen(
                        controller = financeController,
                        gate = gate,
                        onBack = { manageDestination = ManageDestination.HUB },
                    )
                    ManageDestination.MEMBERS -> TenantMembersScreen(
                        controller = membersController,
                        gate = gate,
                        isCreator = isCreator,
                        currentMemberId = activeMembership?.memberId,
                        onBack = { manageDestination = ManageDestination.HUB },
                    )
                    ManageDestination.ROLES -> TenantRolesScreen(
                        controller = rolesController,
                        gate = gate,
                        onBack = { manageDestination = ManageDestination.HUB },
                    )
                    ManageDestination.SETTINGS -> TenantSettingsScreen(
                        controller = settingsController,
                        gate = gate,
                        onBack = { manageDestination = ManageDestination.HUB },
                    )
                }
            }
        }
    }
}

@Composable
private fun TenantOverviewTab(
    user: AuthMeResponse,
    activeMembership: OwnMembershipResponse?,
    membershipError: String?,
    controller: TenantOverviewController,
    gate: PermissionGate,
    onRetryMembership: () -> Unit,
    onNavigateManage: (ManageDestination) -> Unit,
) {
    val state by controller.state.collectAsState()
    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Ringkasan Lembaga", subtitle = activeMembership?.roleName ?: user.fullName) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Selamat datang kembali, ${activeMembership?.roleName ?: user.fullName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (!membershipError.isNullOrBlank()) {
                item {
                    FeedbackBanner(membershipError, isError = true)
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = onRetryMembership) { Text("Muat Ulang Hak Akses") }
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.memberCount?.let {
                        MetricCard("Anggota Aktif", it.toString(), Modifier.weight(1f))
                    }
                    state.roleCount?.let {
                        MetricCard("Role", it.toString(), Modifier.weight(1f))
                    }
                    state.pendingInvitationCount?.let {
                        MetricCard("Undangan", it.toString(), Modifier.weight(1f))
                    }
                }
            }
            if (gate.canViewBilling) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Ringkasan Penjualan 30 Hari", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            state.salesSummaryError?.let { FeedbackBanner(it, isError = true) }
                            val totals = state.salesSummary?.totals.orEmpty()
                            if (totals.isEmpty() && state.salesSummaryError == null) {
                                Text("Belum ada transaksi lunas pada 30 hari terakhir.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                totals.forEach { t ->
                                    Text("${t.transactionCount} transaksi • Kotor ${KelolaKelasFormatters.formatRupiah(t.grossAmount)}")
                                    Text("Bersih: ${KelolaKelasFormatters.formatRupiah(t.netAmount)}", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text("Aksi Cepat", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (gate.canViewClasses) {
                        OutlinedButton(onClick = { onNavigateManage(ManageDestination.CLASSES) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Kelola Kelas & Jadwal")
                        }
                    }
                    if (gate.canViewMembers) {
                        OutlinedButton(onClick = { onNavigateManage(ManageDestination.MEMBERS) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Direktori & Undangan Anggota")
                        }
                    }
                    if (gate.canViewSettings) {
                        OutlinedButton(onClick = { onNavigateManage(ManageDestination.SETTINGS) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Pengaturan Lembaga")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TeacherSessionsTab(
    controller: TeacherSessionsController,
    gate: PermissionGate,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showRescheduleDialog by remember { mutableStateOf(false) }
    var showSubstituteDialog by remember { mutableStateOf(false) }

    val active = state.activeSession
    if (active != null) {
        Scaffold(
            topBar = {
                KelolaKelasTopBar(
                    title = active.classInfo?.name ?: "Detail Sesi",
                    subtitle = "${active.sessionDate.take(10)} • ${active.startTime.take(5)}–${active.endTime.take(5)}",
                    onBack = { controller.closeSession() },
                )
            },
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

                if (gate.canEditSession(active)) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showRescheduleDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("Reschedule")
                            }
                            OutlinedButton(onClick = { showSubstituteDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("Tutor Pengganti")
                            }
                        }
                    }
                } else if (gate.missingMemberReadForSubstitute) {
                    item {
                        FeedbackBanner("Tutor pengganti membutuhkan izin member:read.", isError = false)
                    }
                }

                if (gate.canRecordAttendance) {
                    item {
                        OutlinedButton(onClick = { controller.markAllPresent() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Tandai Semua Hadir")
                        }
                    }
                }

                items(state.attendees, key = { it.enrollmentId }) { attendee ->
                    val chosen = state.draftStatuses[attendee.enrollmentId] ?: "present"
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(attendee.fullName, fontWeight = FontWeight.SemiBold)
                            // Fixed labels: late = Terlambat, excused = Izin
                            FilterChipRow(
                                items = listOf("present", "late", "excused", "absent"),
                                selected = chosen,
                                label = { attendanceStatusLabel(it) },
                                onSelect = { status -> controller.setDraftStatus(attendee.enrollmentId, status) },
                            )
                        }
                    }
                }

                if (gate.canRecordAttendance && state.attendees.isNotEmpty()) {
                    item {
                        Button(
                            onClick = { scope.launch { controller.submitBulkAttendance(gate) } },
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Simpan Absensi")
                        }
                    }
                }
            }
        }

        if (showRescheduleDialog) {
            var newDate by remember { mutableStateOf(active.sessionDate.take(10)) }
            var startTime by remember { mutableStateOf(active.startTime) }
            var endTime by remember { mutableStateOf(active.endTime) }
            var reason by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showRescheduleDialog = false },
                title = { Text("Reschedule Sesi") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = newDate, onValueChange = { newDate = it }, label = { Text("Tanggal Baru (YYYY-MM-DD)") }, singleLine = true)
                        OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("Mulai (HH:MM:SS)") }, singleLine = true)
                        OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("Selesai (HH:MM:SS)") }, singleLine = true)
                        OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Alasan (opsional)") })
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        showRescheduleDialog = false
                        val s = normalizeTime(startTime) ?: active.startTime
                        val e = normalizeTime(endTime) ?: active.endTime
                        scope.launch {
                            controller.reschedule(
                                active,
                                RescheduleSessionRequest(
                                    newDate = newDate.trim(),
                                    newStartTime = s,
                                    newEndTime = e,
                                    reason = reason.trim().takeIf { it.isNotEmpty() },
                                ),
                                gate,
                            )
                        }
                    }) { Text("Simpan") }
                },
                dismissButton = { TextButton(onClick = { showRescheduleDialog = false }) { Text("Batal") } },
            )
        }

        if (showSubstituteDialog) {
            var chosenTutorId by remember { mutableStateOf(state.tutors.firstOrNull()?.id.orEmpty()) }
            AlertDialog(
                onDismissRequest = { showSubstituteDialog = false },
                title = { Text("Pilih Tutor Pengganti") },
                text = {
                    if (state.tutors.isEmpty()) {
                        Text("Daftar tutor belum tersedia.")
                    } else {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            state.tutors.forEach { tutor ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { chosenTutorId = tutor.id }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = chosenTutorId == tutor.id, onClick = { chosenTutorId = tutor.id })
                                    Text(tutor.fullName)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showSubstituteDialog = false
                            scope.launch { controller.assignSubstitute(active, chosenTutorId, gate) }
                        },
                        enabled = chosenTutorId.isNotBlank(),
                    ) { Text("Tetapkan") }
                },
                dismissButton = { TextButton(onClick = { showSubstituteDialog = false }) { Text("Batal") } },
            )
        }
        return
    }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Sesi Mengajar") },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            FilterChipRow(
                items = SessionDateRangeFilter.entries,
                selected = state.dateFilter,
                label = { it.label },
                onSelect = { filter -> scope.launch { controller.loadMySessions(gate, filter) } },
            )
            state.error?.let { FeedbackBanner(it, isError = true) }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.sessions.isEmpty() && !state.isLoading) {
                    item { EmptyStateCard("Belum ada sesi pada rentang ini") }
                } else {
                    items(state.sessions, key = { it.id }) { session ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { scope.launch { controller.openSession(session, gate) } },
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(session.classInfo?.name ?: "Sesi Kelas", fontWeight = FontWeight.SemiBold)
                                Text("${session.sessionDate.take(10)} • ${session.startTime.take(5)}–${session.endTime.take(5)}", style = MaterialTheme.typography.bodySmall)
                                StatusBadge(session.status, statusToneFor(session.status))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TenantScheduleRequestsTab(
    controller: TenantScheduleRequestsController,
    gate: PermissionGate,
    onOpenChat: (String) -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showRejectDialog by remember { mutableStateOf(false) }

    val active = state.activeRequest
    if (active != null) {
        Scaffold(
            topBar = {
                KelolaKelasTopBar(
                    title = "Detail Usulan Jadwal",
                    subtitle = "Status: ${active.status}",
                    onBack = { controller.closeRequest() },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.error?.let { FeedbackBanner(it, isError = true) }
                state.feedbackMessage?.let { FeedbackBanner(it, isError = false) }
                Text("Batas slot disetujui: ${active.privateSlotLimit ?: "Bebas"}", style = MaterialTheme.typography.bodySmall)
                active.slots.forEachIndexed { index, slot ->
                    val selected = index in state.selectedSlotIndexes
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { controller.toggleSlotSelection(index) },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state.isSingleChoiceMode) {
                                RadioButton(selected = selected, onClick = { controller.toggleSlotSelection(index) })
                            } else {
                                Checkbox(checked = selected, onCheckedChange = { controller.toggleSlotSelection(index) })
                            }
                            Text("${dayOfWeekLabel(slot.dayOfWeek)} • ${slot.startTime.take(5)}–${slot.endTime.take(5)}")
                        }
                    }
                }

                if (gate.canDecideScheduleRequests && active.status.equals("pending", ignoreCase = true)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { scope.launch { controller.approveActiveRequest(gate) } },
                            enabled = state.canSubmitApproval && !state.isLoading,
                            modifier = Modifier.weight(1f),
                        ) { Text("Setujui") }
                        OutlinedButton(
                            onClick = { showRejectDialog = true },
                            enabled = !state.isLoading,
                            modifier = Modifier.weight(1f),
                        ) { Text("Tolak") }
                    }
                }
                if (gate.canSendPaymentLink && active.status.equals("approved", ignoreCase = true)) {
                    OutlinedButton(
                        onClick = { scope.launch { controller.sendPaymentLink(active.id, gate) } },
                        enabled = active.id !in state.sendingPaymentLinkIds,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Kirim Tautan Pembayaran ke Chat") }
                }
                if (gate.canManageChat) {
                    OutlinedButton(onClick = { onOpenChat(active.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Buka Chat Permintaan")
                    }
                }
            }
        }

        if (showRejectDialog) {
            RejectScheduleRequestDialog(
                onSubmit = { reason, recommended ->
                    showRejectDialog = false
                    scope.launch { controller.rejectActiveRequest(reason, recommended, gate) }
                },
                onDismiss = { showRejectDialog = false },
            )
        }
        return
    }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Permintaan Jadwal Privat") },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            FilterChipRow(
                items = ScheduleRequestsState.STATUS_FILTERS,
                selected = state.statusFilter,
                label = { it.replaceFirstChar(Char::uppercase) },
                onSelect = { status -> scope.launch { controller.loadRequests(gate, status) } },
            )
            state.error?.let { FeedbackBanner(it, isError = true) }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.requests.isEmpty() && !state.isLoading) {
                    item { EmptyStateCard("Tidak ada permintaan jadwal") }
                } else {
                    items(state.requests, key = { it.id }) { req ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { controller.openRequest(req) },
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Usulan #${req.id.take(6)}", fontWeight = FontWeight.SemiBold)
                                    StatusBadge(req.status, statusToneFor(req.status))
                                }
                                Text("${req.slots.size} slot • ${req.billingCycle} • ${req.paymentMethod}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RejectScheduleRequestDialog(
    onSubmit: (String?, List<ScheduleSlotDto>?) -> Unit,
    onDismiss: () -> Unit,
) {
    var reason by remember { mutableStateOf("") }
    var dayOfWeek by remember { mutableIntStateOf(1) }
    var startTime by remember { mutableStateOf("16:00:00") }
    var endTime by remember { mutableStateOf("17:00:00") }
    val recommended = remember { mutableStateListOf<ScheduleSlotDto>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tolak Permintaan Jadwal") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Alasan penolakan (opsional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
                Text("Rekomendasi Slot Alternatif (opsional)", style = MaterialTheme.typography.labelMedium)
                FilterChipRow((1..7).toList(), dayOfWeek, { dayOfWeekLabel(it).take(3) }) { dayOfWeek = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("Mulai") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("Selesai") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedButton(onClick = {
                    val s = normalizeTime(startTime)
                    val e = normalizeTime(endTime)
                    if (s != null && e != null && e > s) {
                        recommended.add(ScheduleSlotDto(dayOfWeek, s, e))
                    }
                }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(" Tambah Rekomendasi")
                }
                recommended.forEachIndexed { idx, slot ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${dayOfWeekLabel(slot.dayOfWeek)} ${slot.startTime.take(5)}–${slot.endTime.take(5)}", style = MaterialTheme.typography.bodySmall)
                        IconButton(onClick = { recommended.removeAt(idx) }) { Icon(Icons.Filled.Delete, contentDescription = "Hapus") }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(reason.takeIf { it.isNotBlank() }, recommended.toList().takeIf { it.isNotEmpty() }) }) {
                Text("Tolak Usulan")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun TenantManageHub(
    user: AuthMeResponse,
    memberships: List<TenantMembershipChoice>,
    activeMembership: OwnMembershipResponse?,
    gate: PermissionGate,
    sessionManager: SessionManager,
    onOpen: (ManageDestination) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var showSwitchPicker by remember { mutableStateOf(false) }
    var confirmSwitchTarget by remember { mutableStateOf<TenantMembershipChoice?>(null) }

    val items = buildList {
        if (gate.canViewReports) add(Triple(ManageDestination.REPORTS, "Laporan Evaluasi", Icons.Filled.Assessment))
        if (gate.canViewClasses) add(Triple(ManageDestination.CLASSES, "Kelas, Kategori & Jadwal", Icons.Filled.School))
        if (gate.canViewEnrollments) add(Triple(ManageDestination.ENROLLMENTS, "Daftar Pendaftaran", Icons.Filled.Class))
        if (gate.canViewVouchers) add(Triple(ManageDestination.VOUCHERS, "Voucher Diskon", Icons.Filled.ConfirmationNumber))
        if (gate.canViewBilling) add(Triple(ManageDestination.TRANSACTIONS, "Transaksi, Refund & CSV", Icons.Filled.ReceiptLong))
        if (gate.canViewBilling) add(Triple(ManageDestination.FINANCE, "Keuangan, Rekening & Penarikan", Icons.Filled.AccountBalanceWallet))
        if (gate.canViewMembers) add(Triple(ManageDestination.MEMBERS, "Anggota, Undangan & Owner", Icons.Filled.Groups))
        if (gate.canViewRoles) add(Triple(ManageDestination.ROLES, "Role & Hak Akses", Icons.Filled.AdminPanelSettings))
        if (gate.canViewSettings) add(Triple(ManageDestination.SETTINGS, "Pengaturan & Lokasi Lembaga", Icons.Filled.Settings))
    }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Kelola Lembaga", subtitle = "${user.fullName} • ${activeMembership?.roleName.orEmpty()}") },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { it.first.name }) { (dest, label, icon) ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(dest) },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(icon, contentDescription = null)
                        Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    }
                }
            }
            if (memberships.size > 1) {
                item {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showSwitchPicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Ganti Lembaga Aktif (${memberships.size})")
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { scope.launch { sessionManager.logout(allDevices = false) } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Keluar (Perangkat Ini)") }
                TextButton(
                    onClick = { scope.launch { sessionManager.logout(allDevices = true) } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Keluar dari Semua Perangkat") }
            }
        }
    }

    if (showSwitchPicker) {
        AlertDialog(
            onDismissRequest = { showSwitchPicker = false },
            title = { Text("Pilih Lembaga") },
            text = {
                Column {
                    memberships.forEach { m ->
                        TextButton(onClick = {
                            showSwitchPicker = false
                            confirmSwitchTarget = m
                        }) {
                            Text("${m.tenantName} (${m.roleName})")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSwitchPicker = false }) { Text("Tutup") } },
        )
    }

    confirmSwitchTarget?.let { target ->
        ConfirmDialog(
            title = "Ganti ke ${target.tenantName}?",
            message = "Sesi aktif akan beralih ke ${target.tenantName} sebagai ${target.roleName}.",
            confirmLabel = "Beralih",
            onConfirm = {
                confirmSwitchTarget = null
                scope.launch { sessionManager.switchTenant(target.tenantId) }
            },
            onDismiss = { confirmSwitchTarget = null },
        )
    }
}
