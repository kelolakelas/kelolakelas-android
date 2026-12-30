package com.kelolakelas.app.ui

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.TenantMembershipChoice
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.feature.chat.ChatWebSocketManager
import com.kelolakelas.app.feature.chat.OkHttpChatWsTransport
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.reports.TeacherReportsController
import com.kelolakelas.app.feature.tenant.schedulerequests.TenantScheduleRequestsController
import com.kelolakelas.app.feature.tenant.sessions.TeacherSessionsController
import kotlinx.coroutines.launch

private enum class TenantTab(val label: String) {
    SESSIONS("Sesi"),
    REPORTS("Rapor"),
    REQUESTS("Privat"),
    CHAT("Chat"),
    MORE("Web"),
}

@Composable
fun TenantOpsShellContent(
    sessionManager: SessionManager,
    user: AuthMeResponse,
    memberships: List<TenantMembershipChoice>,
    activeMembership: OwnMembershipResponse?,
    membershipError: String?,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val gate = remember(activeMembership) { PermissionGate.from(activeMembership) }

    val sessionsController = remember(sessionManager) { TeacherSessionsController(sessionManager.apiClient) }
    val reportsController = remember(sessionManager) { TeacherReportsController(sessionManager.apiClient) }
    val requestsController = remember(sessionManager) { TenantScheduleRequestsController(sessionManager.apiClient) }
    val chatController = remember(sessionManager) { ChatController(sessionManager.apiClient) }
    val wsManager = remember(sessionManager) {
        ChatWebSocketManager(
            apiBaseUrl = sessionManager.apiClient.config.apiBaseUrl,
            mintTicket = { sessionManager.apiClient.mintChatWsTicket().ticket },
            restCatchUp = { chatController.catchUpActiveConversation() },
            transport = OkHttpChatWsTransport(KelolaKelasApiClient.defaultHttpClient()),
        )
    }

    val visibleTabs = remember(gate) {
        buildList {
            if (gate.canViewSessions) add(TenantTab.SESSIONS)
            if (gate.canViewReports) add(TenantTab.REPORTS)
            if (gate.canViewScheduleRequests) add(TenantTab.REQUESTS)
            if (gate.canManageChat) add(TenantTab.CHAT)
            add(TenantTab.MORE)
        }
    }

    var selectedTab by remember(visibleTabs) { mutableStateOf(visibleTabs.first()) }
    var showSwitcher by remember { mutableStateOf(false) }
    var switchCandidate by remember { mutableStateOf<TenantMembershipChoice?>(null) }

    val sessionsState by sessionsController.state.collectAsState()
    val reportsState by reportsController.state.collectAsState()
    val requestsState by requestsController.state.collectAsState()
    val chatState by chatController.state.collectAsState()

    LaunchedEffect(user.tenantId, activeMembership) {
        sessionManager.registerTenantTeardown {
            wsManager.teardown()
            sessionsController.clear()
            reportsController.clear()
            requestsController.clear()
            chatController.clear()
        }
        if (gate.canViewSessions) sessionsController.loadMySessions(gate)
        if (gate.canViewReports) reportsController.loadReports(gate)
        if (gate.canViewScheduleRequests) requestsController.loadRequests(gate)
        if (gate.canManageChat) chatController.loadInbox()
    }

    LaunchedEffect(wsManager) {
        wsManager.events.collect { chatController.applyWsEvent(it) }
    }

    DisposableEffect(lifecycleOwner, wsManager) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (gate.canManageChat) scope.launch { wsManager.onForeground() }
                Lifecycle.Event.ON_STOP -> wsManager.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            wsManager.teardown()
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                visibleTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) },
                        icon = {
                            val badge = when (tab) {
                                TenantTab.REQUESTS -> requestsState.pendingBadgeText
                                TenantTab.CHAT -> chatState.totalUnreadCount.takeIf { it > 0 }?.coerceAtMost(99)?.toString()
                                else -> null
                            }
                            if (badge != null) {
                                BadgedBox(badge = { Badge { Text(badge) } }) {
                                    Text(tab.label.first().toString())
                                }
                            } else {
                                Text(tab.label.first().toString())
                            }
                        },
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!membershipError.isNullOrEmpty()) {
                Text(membershipError, color = MaterialTheme.colorScheme.error)
                Button(onClick = { scope.launch { sessionManager.retryMembershipLoad() } }) {
                    Text("Muat Ulang Hak Akses")
                }
            }

            when (selectedTab) {
                TenantTab.SESSIONS -> {
                    Text("Sesi Mengajar Saya", style = MaterialTheme.typography.titleLarge)
                    if (gate.missingMemberReadForSubstitute) {
                        Text(
                            "Aksi guru pengganti membutuhkan izin tambahan member:read.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    sessionsState.feedbackMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    sessionsState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    val activeSession = sessionsState.activeSession
                    if (activeSession == null) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(sessionsState.sessions) { session ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { scope.launch { sessionsController.openSession(session, gate) } }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(session.classInfo?.name ?: "Sesi", style = MaterialTheme.typography.titleSmall)
                                        Text("${session.sessionDate} • ${session.startTime}–${session.endTime} WIB (${session.status})")
                                    }
                                }
                            }
                        }
                    } else {
                        if (gate.canRecordAttendance) {
                            OutlinedButton(onClick = { sessionsController.markAllPresent() }) {
                                Text("Tandai Semua Hadir")
                            }
                        }
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(sessionsState.attendees) { attendee ->
                                val status = sessionsState.draftStatuses[attendee.enrollmentId] ?: "present"
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(attendee.fullName, style = MaterialTheme.typography.titleSmall)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf("present" to "Hadir", "late" to "Izin", "excused" to "Sakit", "absent" to "Alpha").forEach { (code, label) ->
                                                TextButton(onClick = { sessionsController.setDraftStatus(attendee.enrollmentId, code) }) {
                                                    Text(if (status == code) "[$label]" else label)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (gate.canRecordAttendance) {
                            Button(
                                onClick = { scope.launch { sessionsController.submitBulkAttendance(gate) } },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Simpan Absensi") }
                        }
                    }
                }
                TenantTab.REPORTS -> {
                    Text("Rapor Siswa", style = MaterialTheme.typography.titleLarge)
                    reportsState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(reportsState.reports) { report ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(report.title, style = MaterialTheme.typography.titleSmall)
                                    Text(report.evaluationNotes.orEmpty())
                                }
                            }
                        }
                    }
                }
                TenantTab.REQUESTS -> {
                    Text("Permintaan Jadwal Privat", style = MaterialTheme.typography.titleLarge)
                    requestsState.feedbackMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    requestsState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    val req = requestsState.activeRequest
                    if (req == null) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(requestsState.requests) { item ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { requestsController.openRequest(item) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("${item.status.uppercase()} • ${item.slots.size} usulan slot", style = MaterialTheme.typography.titleSmall)
                                        Text(item.note ?: "Tanpa catatan")
                                    }
                                }
                            }
                        }
                    } else {
                        Text("Pilih slot (maks: ${req.privateSlotLimit ?: "bebas"}):")
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(req.slots) { idx, slot ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { requestsController.toggleSlotSelection(idx) }
                                        .padding(4.dp),
                                ) {
                                    val selected = idx in requestsState.selectedSlotIndexes
                                    if (requestsState.isSingleChoiceMode) {
                                        RadioButton(selected = selected, onClick = { requestsController.toggleSlotSelection(idx) })
                                    } else {
                                        Checkbox(checked = selected, onCheckedChange = { requestsController.toggleSlotSelection(idx) })
                                    }
                                    Text("Hari ${slot.dayOfWeek} • ${slot.startTime}–${slot.endTime} WIB")
                                }
                            }
                        }
                        if (gate.canDecideScheduleRequests && req.status.equals("pending", ignoreCase = true)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { scope.launch { requestsController.approveActiveRequest(gate) } },
                                    enabled = requestsState.canSubmitApproval,
                                ) { Text("Setujui") }
                                OutlinedButton(
                                    onClick = { scope.launch { requestsController.rejectActiveRequest("Jadwal penuh", null, gate) } },
                                ) { Text("Tolak") }
                            }
                        }
                        if (gate.canSendPaymentLink) {
                            OutlinedButton(
                                onClick = { scope.launch { requestsController.sendPaymentLink(req.id, gate) } },
                                enabled = req.id !in requestsState.sendingPaymentLinkIds,
                            ) { Text("Kirim Tautan Pembayaran") }
                        }
                    }
                }
                TenantTab.CHAT -> {
                    Text("Chat Operasional", style = MaterialTheme.typography.titleLarge)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(chatState.conversations) { conv ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("${conv.kind} (${conv.unreadCount} belum dibaca)", style = MaterialTheme.typography.titleSmall)
                                    Text(conv.lastMessage?.body ?: "Belum ada pesan")
                                }
                            }
                        }
                    }
                }
                TenantTab.MORE -> {
                    Text("Operasional Web & Akun", style = MaterialTheme.typography.titleLarge)
                    Text("${user.fullName} • ${activeMembership?.roleName ?: "Izin belum terverifikasi"}")
                    if (memberships.size > 1) {
                        Button(onClick = { showSwitcher = true }) { Text("Ganti Organisasi") }
                    }
                    Text("Fitur admin berat tersedia di Web Dashboard:", style = MaterialTheme.typography.titleSmall)
                    val webBase = sessionManager.apiClient.configurationWebBaseUrl()
                    listOf(
                        "Class Wizard & Jadwal Massal" to "$webBase/dashboard/tenant/classes",
                        "Manajemen Anggota & RBAC" to "$webBase/dashboard/tenant/members",
                        "Voucher & Keuangan / Refund / Penarikan" to "$webBase/dashboard/tenant/finance",
                    ).forEach { (label, url) ->
                        OutlinedButton(
                            onClick = { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url)) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(label) }
                    }
                    OutlinedButton(onClick = { scope.launch { sessionManager.logout(allDevices = false) } }) {
                        Text("Keluar dari Perangkat Ini")
                    }
                    TextButton(onClick = { scope.launch { sessionManager.logout(allDevices = true) } }) {
                        Text("Keluar dari Semua Perangkat")
                    }
                }
            }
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
                                    if (choice.tenantId != user.tenantId) switchCandidate = choice
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(choice.tenantName, style = MaterialTheme.typography.titleSmall)
                            Text(choice.roleName, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSwitcher = false }) { Text("Tutup") } },
        )
    }

    val candidate = switchCandidate
    if (candidate != null) {
        AlertDialog(
            onDismissRequest = { switchCandidate = null },
            title = { Text("Ganti Organisasi?") },
            text = { Text("Semua data sementara organisasi sebelumnya akan ditutup sebelum memuat ${candidate.tenantName}.") },
            confirmButton = {
                Button(onClick = {
                    switchCandidate = null
                    scope.launch { sessionManager.switchTenant(candidate.tenantId) }
                }) { Text("Ganti") }
            },
            dismissButton = { TextButton(onClick = { switchCandidate = null }) { Text("Batal") } },
        )
    }
}

private fun KelolaKelasApiClient.configurationWebBaseUrl(): String = config.webBaseUrl.trimEnd('/')
