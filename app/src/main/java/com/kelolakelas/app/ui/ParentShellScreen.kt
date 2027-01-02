package com.kelolakelas.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.deeplink.AppRoute
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.StudentDto
import com.kelolakelas.app.core.model.StudentUpsertRequest
import com.kelolakelas.app.feature.catalog.PublicCatalogController
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.feature.chat.ChatWebSocketManager
import com.kelolakelas.app.feature.chat.OkHttpChatWsTransport
import com.kelolakelas.app.feature.chat.PushDeepLinkTarget
import com.kelolakelas.app.feature.parent.billing.ParentBillingController
import com.kelolakelas.app.feature.parent.billing.QrCodeRenderer
import com.kelolakelas.app.feature.parent.progress.ParentProgressController
import com.kelolakelas.app.feature.parent.students.ParentStudentsController
import com.kelolakelas.app.ui.components.ConfirmDialog
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.PaginationFooter
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.StatusTone
import com.kelolakelas.app.ui.components.attendanceStatusLabel
import com.kelolakelas.app.ui.components.dayOfWeekLabel
import com.kelolakelas.app.ui.components.statusToneFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ParentTab(val label: String, val icon: ImageVector) {
    CATALOG("Katalog", Icons.Filled.School),
    PROGRESS("Progres", Icons.Filled.Timeline),
    BILLING("Tagihan", Icons.Filled.ReceiptLong),
    CHAT("Chat", Icons.Filled.ChatBubble),
    ACCOUNT("Akun", Icons.Filled.AccountCircle),
}

@Composable
fun ParentShellScreen(
    user: AuthMeResponse,
    sessionManager: SessionManager,
) {
    val api = sessionManager.apiClient
    val catalogController = remember(api) { PublicCatalogController(api) }
    val studentsController = remember(api) { ParentStudentsController(api) }
    val progressController = remember(api) { ParentProgressController(api) }
    val billingController = remember(api) { ParentBillingController(api) }
    val chatController = remember(api) { ChatController(api) }
    val wsManager = remember(api) {
        ChatWebSocketManager(
            apiBaseUrl = api.config.apiBaseUrl,
            mintTicket = { api.mintChatWsTicket().ticket },
            restCatchUp = { chatController.catchUpActiveConversation() },
            transport = OkHttpChatWsTransport(api.newWebSocketHttpClient()),
        )
    }

    val studentsState by studentsController.state.collectAsState()
    val chatState by chatController.state.collectAsState()
    val wsState by wsManager.connectionState.collectAsState()
    val activeRoute by sessionManager.deepLinkRouter.activeRoute.collectAsState()
    val pendingPush by sessionManager.pendingPushTarget.collectAsState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableStateOf(ParentTab.PROGRESS) }
    var selectedStudentId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(sessionManager, wsManager) {
        val unregister = sessionManager.registerTenantTeardown {
            wsManager.teardown()
            catalogController.clear()
            studentsController.clear()
            progressController.clear()
            billingController.clear()
            chatController.clear()
        }
        onDispose {
            unregister()
            wsManager.teardown()
        }
    }

    LaunchedEffect(Unit) {
        studentsController.loadStudents()
        scope.launch {
            wsManager.events.collect { event -> chatController.applyWsEvent(event) }
        }
    }

    LaunchedEffect(studentsState.students) {
        if (selectedStudentId == null && studentsState.students.isNotEmpty()) {
            selectedStudentId = studentsState.students.first().id
        }
    }

    LaunchedEffect(selectedStudentId) {
        val id = selectedStudentId ?: return@LaunchedEffect
        progressController.loadProgress(id)
        billingController.loadBilling(id)
    }

    LaunchedEffect(activeRoute) {
        when (val route = activeRoute) {
            is AppRoute.ParentEnrollments -> {
                selectedTab = ParentTab.BILLING
                sessionManager.deepLinkRouter.clearActiveRoute()
            }
            is AppRoute.ParentChat -> {
                selectedTab = ParentTab.CHAT
                if (!route.conversationId.isNullOrBlank()) {
                    chatController.openConversation(route.conversationId)
                }
                sessionManager.deepLinkRouter.clearActiveRoute()
            }
            is AppRoute.CatalogClass -> {
                selectedTab = ParentTab.CATALOG
                catalogController.openClassDetail(route.classId)
                sessionManager.deepLinkRouter.clearActiveRoute()
            }
            is AppRoute.TenantPublic -> {
                selectedTab = ParentTab.CATALOG
                catalogController.openPublicTenant(route.tenantId)
                sessionManager.deepLinkRouter.clearActiveRoute()
            }
            else -> Unit
        }
    }

    LaunchedEffect(pendingPush) {
        val target = sessionManager.consumePendingPushTarget() ?: return@LaunchedEffect
        when (target) {
            is PushDeepLinkTarget.ChatConversation -> {
                selectedTab = ParentTab.CHAT
                chatController.openConversation(target.conversationId)
            }
            is PushDeepLinkTarget.EnrollmentDetail, is PushDeepLinkTarget.TransactionDetail -> {
                selectedTab = ParentTab.BILLING
                billingController.loadBilling(selectedStudentId)
            }
            else -> Unit
        }
    }

    DisposableEffect(lifecycleOwner, wsManager) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> scope.launch { wsManager.onForeground() }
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
                ParentTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = {
                            if (tab == ParentTab.CHAT && chatState.unreadBadgeText != null) {
                                BadgedBox(badge = { Badge { Text(chatState.unreadBadgeText!!) } }) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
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
                ParentTab.CATALOG -> CatalogFlowContent(
                    controller = catalogController,
                    students = studentsState.students,
                    isAuthenticatedParent = true,
                    onCheckoutCompleted = {
                        scope.launch { billingController.loadBilling(selectedStudentId) }
                    },
                )
                ParentTab.PROGRESS -> ParentProgressTab(
                    controller = progressController,
                    students = studentsState.students,
                    selectedStudentId = selectedStudentId,
                    onSelectStudent = { selectedStudentId = it },
                    onOpenReportChat = { reportId ->
                        selectedTab = ParentTab.CHAT
                        scope.launch { chatController.createOrOpenConversation("report", reportId) }
                    },
                )
                ParentTab.BILLING -> ParentBillingTab(
                    controller = billingController,
                    students = studentsState.students,
                    selectedStudentId = selectedStudentId,
                    onSelectStudent = { selectedStudentId = it },
                    onOpenRequestChat = { requestId ->
                        selectedTab = ParentTab.CHAT
                        scope.launch { chatController.createOrOpenConversation("schedule_request", requestId) }
                    },
                )
                ParentTab.CHAT -> ChatInboxScreen(
                    controller = chatController,
                    wsState = wsState,
                    currentUserId = user.userId,
                    isTenant = false,
                )
                ParentTab.ACCOUNT -> ParentAccountTab(
                    user = user,
                    studentsController = studentsController,
                    sessionManager = sessionManager,
                )
            }
        }
    }
}

@Composable
private fun ParentProgressTab(
    controller: ParentProgressController,
    students: List<StudentDto>,
    selectedStudentId: String?,
    onSelectStudent: (String) -> Unit,
    onOpenReportChat: (String) -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    val activeReport = state.activeReportDetail

    if (activeReport != null) {
        Scaffold(
            topBar = {
                KelolaKelasTopBar(title = "Detail Laporan", onBack = { controller.closeReportDetail() })
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(activeReport.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        activeReport.score?.let {
                            StatusBadge("Skor: $it", StatusTone.SUCCESS)
                        }
                        if (!activeReport.evaluationNotes.isNullOrBlank()) {
                            Text(activeReport.evaluationNotes, style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Text("Belum ada catatan evaluasi.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Button(onClick = { onOpenReportChat(activeReport.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Diskusikan Laporan via Chat")
                }
            }
        }
        return
    }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Jadwal & Progres") },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (students.isEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    EmptyStateCard("Belum ada data anak", "Tambahkan anak di tab Akun untuk memantau jadwal dan progres.")
                }
            } else {
                item {
                    Spacer(Modifier.height(4.dp))
                    val selected = students.firstOrNull { it.id == selectedStudentId } ?: students.first()
                    FilterChipRow(students, selected, { it.fullName }) { onSelectStudent(it.id) }
                }
                state.error?.let { item { FeedbackBanner(it, isError = true) } }

                item {
                    val summary = state.attendanceSummary
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Ringkasan Kehadiran", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Hadir: ${summary.present}")
                                Text("Terlambat: ${summary.late}")
                                Text("Izin: ${summary.excused}")
                                Text("Alpa: ${summary.absent}")
                            }
                        }
                    }
                }

                item { Text("Sesi 14 Hari ke Depan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
                if (state.sessions.isEmpty()) {
                    item { EmptyStateCard("Belum ada sesi mendatang") }
                } else {
                    items(state.sessions, key = { it.id }) { session ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(session.classInfo?.name ?: "Sesi Kelas", fontWeight = FontWeight.SemiBold)
                                Text("${session.sessionDate.take(10)} • ${session.startTime.take(5)}–${session.endTime.take(5)}", style = MaterialTheme.typography.bodySmall)
                                StatusBadge(session.status, statusToneFor(session.status))
                            }
                        }
                    }
                    item {
                        PaginationFooter(
                            hasMore = state.hasMoreSessions,
                            isLoading = state.isLoading,
                            onLoadMore = { scope.launch { controller.loadMoreSessions() } },
                        )
                    }
                }

                item { Text("Riwayat Kehadiran", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
                items(state.attendances.take(10), key = { it.id }) { att ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(att.date.take(10), style = MaterialTheme.typography.bodySmall)
                        StatusBadge(attendanceStatusLabel(att.status), statusToneFor(att.status))
                    }
                }

                item { Text("Laporan Evaluasi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
                if (state.reports.isEmpty()) {
                    item { EmptyStateCard("Belum ada laporan evaluasi") }
                } else {
                    items(state.reports, key = { it.id }) { report ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { scope.launch { controller.openReportDetail(report.id) } },
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(report.title, fontWeight = FontWeight.SemiBold)
                                report.score?.let { Text("Skor: $it", style = MaterialTheme.typography.bodySmall) }
                                if (!report.evaluationNotes.isNullOrBlank()) {
                                    Text(report.evaluationNotes, maxLines = 2, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    item {
                        PaginationFooter(
                            hasMore = state.hasMoreReports,
                            isLoading = state.isLoading,
                            onLoadMore = { scope.launch { controller.loadMoreReports() } },
                        )
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun ParentBillingTab(
    controller: ParentBillingController,
    students: List<StudentDto>,
    selectedStudentId: String?,
    onSelectStudent: (String) -> Unit,
    onOpenRequestChat: (String) -> Unit,
) {
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var cancelTargetId by remember { mutableStateOf<String?>(null) }
    var reviewTargetId by remember { mutableStateOf<String?>(null) }
    var cancelRequestTargetId by remember { mutableStateOf<String?>(null) }
    var feedbackToast by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Kelas & Tagihan") },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (students.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    val selected = students.firstOrNull { it.id == selectedStudentId } ?: students.first()
                    FilterChipRow(students, selected, { it.fullName }) { onSelectStudent(it.id) }
                }
            }
            state.error?.let { item { FeedbackBanner(it, isError = true) } }
            state.feedbackMessage?.let { item { FeedbackBanner(it, isError = false) } }
            state.lastVerifiedStatus?.let { item { FeedbackBanner(it, isError = false) } }
            feedbackToast?.let { item { FeedbackBanner(it, isError = false) } }

            item { Text("Pendaftaran & Tagihan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
            if (state.items.isEmpty() && !state.isLoading) {
                item { EmptyStateCard("Belum ada pendaftaran", "Daftar kelas melalui tab Katalog.") }
            } else {
                items(state.items, key = { it.enrollment.id }) { item ->
                    val tx = item.latestTransaction
                    var qrBitmap by remember(tx?.qrString) { mutableStateOf<android.graphics.Bitmap?>(null) }
                    LaunchedEffect(tx?.qrString) {
                        val raw = tx?.qrString ?: return@LaunchedEffect
                        if (item.hasNativeQris) {
                            qrBitmap = withContext(Dispatchers.Default) { QrCodeRenderer.toBitmap(raw, 420) }
                        }
                    }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(item.enrollment.classInfo?.name ?: item.label, fontWeight = FontWeight.SemiBold)
                                StatusBadge(item.enrollment.status, statusToneFor(item.enrollment.status))
                            }
                            if (tx != null) {
                                Text(
                                    "${item.label}: ${KelolaKelasFormatters.formatRupiah(tx.grossAmount)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                StatusBadge("Pembayaran: ${tx.status}", statusToneFor(tx.status))
                            }

                            if (item.hasNativeVa && tx?.vaNumber != null) {
                                Text("VA: ${tx.vaNumber}", fontWeight = FontWeight.Medium)
                                OutlinedButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("VA", tx.vaNumber))
                                    feedbackToast = "Nomor VA disalin."
                                }) {
                                    Text("Salin VA")
                                }
                            }
                            if (item.hasNativeQris && qrBitmap != null && tx?.qrString != null) {
                                Image(bitmap = qrBitmap!!.asImageBitmap(), contentDescription = "QRIS", modifier = Modifier.size(180.dp))
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            QrCodeRenderer.saveToGallery(context, qrBitmap!!, "qris-${tx.id.take(8)}")
                                        }
                                        feedbackToast = if (ok) "QRIS disimpan ke galeri." else "Gagal menyimpan QRIS."
                                    }
                                }) {
                                    Text("Simpan QRIS")
                                }
                            }
                            if (item.hasHostedCardCheckout && tx?.checkoutSessionUrl != null) {
                                Button(onClick = {
                                    try {
                                        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(tx.checkoutSessionUrl))
                                    } catch (_: ActivityNotFoundException) {
                                        feedbackToast = "Browser tidak tersedia untuk membuka pembayaran."
                                    }
                                }) {
                                    Text("Lanjutkan Bayar Kartu")
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (tx != null) {
                                    OutlinedButton(onClick = { scope.launch { controller.refreshTransactionStatus(tx.id) } }) {
                                        Text("Cek Status")
                                    }
                                }
                                if (item.enrollment.status.equals("pending", ignoreCase = true)) {
                                    TextButton(onClick = { cancelTargetId = item.enrollment.id }) {
                                        Text("Batalkan")
                                    }
                                }
                                if (item.canReview) {
                                    OutlinedButton(onClick = { reviewTargetId = item.enrollment.id }) {
                                        Text("Beri Ulasan")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.scheduleRequests.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text("Pengajuan Jadwal Privat Saya", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                items(state.scheduleRequests, key = { it.id }) { req ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Pengajuan #${req.id.take(6)}", fontWeight = FontWeight.SemiBold)
                                StatusBadge(req.status, statusToneFor(req.status))
                            }
                            req.slots.forEach { slot ->
                                Text("Usulan: ${dayOfWeekLabel(slot.dayOfWeek)} ${slot.startTime.take(5)}–${slot.endTime.take(5)}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (!req.rejectionReason.isNullOrBlank()) {
                                Text("Alasan: ${req.rejectionReason}", style = MaterialTheme.typography.bodySmall)
                            }
                            val recommended = req.recommendedSlots.orEmpty()
                            if (recommended.isNotEmpty()) {
                                Text("Rekomendasi Lembaga:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                recommended.forEach { slot ->
                                    Text("• ${dayOfWeekLabel(slot.dayOfWeek)} ${slot.startTime.take(5)}–${slot.endTime.take(5)}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (req.status.equals("rejected", ignoreCase = true)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { scope.launch { controller.acceptRecommendation(req.id) } }) {
                                            Text("Terima Rekomendasi")
                                        }
                                        OutlinedButton(onClick = { scope.launch { controller.declineRecommendation(req.id) } }) {
                                            Text("Tolak")
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onOpenRequestChat(req.id) }) {
                                    Text("Chat")
                                }
                                if (req.status.equals("pending", ignoreCase = true)) {
                                    TextButton(onClick = { cancelRequestTargetId = req.id }) {
                                        Text("Batalkan")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    cancelTargetId?.let { targetId ->
        ConfirmDialog(
            title = "Batalkan Pendaftaran?",
            message = "Tagihan tertunda akan dibatalkan dan kuota kelas dilepaskan.",
            isDestructive = true,
            onConfirm = {
                cancelTargetId = null
                scope.launch { controller.cancelPendingEnrollment(targetId) }
            },
            onDismiss = { cancelTargetId = null },
        )
    }

    cancelRequestTargetId?.let { reqId ->
        ConfirmDialog(
            title = "Batalkan Pengajuan Jadwal?",
            message = "Pengajuan jadwal privat ini akan dibatalkan.",
            isDestructive = true,
            onConfirm = {
                cancelRequestTargetId = null
                scope.launch { controller.cancelScheduleRequest(reqId) }
            },
            onDismiss = { cancelRequestTargetId = null },
        )
    }

    reviewTargetId?.let { enrollmentId ->
        ReviewDialog(
            onSubmit = { rating, comment ->
                reviewTargetId = null
                scope.launch { controller.submitReview(enrollmentId, rating, comment) }
            },
            onDismiss = { reviewTargetId = null },
        )
    }
}

@Composable
private fun ReviewDialog(
    onSubmit: (Int, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var rating by remember { mutableIntStateOf(5) }
    var comment by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ulasan Kelas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Rating", style = MaterialTheme.typography.labelMedium)
                FilterChipRow((1..5).toList(), rating, { "$it ★" }) { rating = it }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text("Komentar (opsional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4,
                )
            }
        },
        confirmButton = { Button(onClick = { onSubmit(rating, comment) }) { Text("Simpan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun ParentAccountTab(
    user: AuthMeResponse,
    studentsController: ParentStudentsController,
    sessionManager: SessionManager,
) {
    val state by studentsController.state.collectAsState()
    val scope = rememberCoroutineScope()

    var editingStudent by remember { mutableStateOf<StudentDto?>(null) }
    var showStudentDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<StudentDto?>(null) }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = "Akun & Data Anak") },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(user.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Data Anak", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = {
                        editingStudent = null
                        showStudentDialog = true
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Tambah")
                    }
                }
            }

            state.error?.let { item { FeedbackBanner(it, isError = true) } }

            if (state.students.isEmpty()) {
                item { EmptyStateCard("Belum ada profil anak") }
            } else {
                items(state.students, key = { it.id }) { student ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(student.fullName, fontWeight = FontWeight.SemiBold)
                                val meta = listOfNotNull(
                                    student.nickname?.takeIf { it.isNotBlank() }?.let { "Panggilan: $it" },
                                    student.gender?.let { if (it == "male") "Laki-laki" else "Perempuan" },
                                    student.dateOfBirth?.take(10),
                                ).joinToString(" • ")
                                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = {
                                editingStudent = student
                                showStudentDialog = true
                            }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit anak")
                            }
                            IconButton(onClick = { deleteTarget = student }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Hapus anak")
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { scope.launch { sessionManager.logout(allDevices = false) } },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Keluar (Perangkat Ini)")
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { scope.launch { sessionManager.logout(allDevices = true) } },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Keluar dari Semua Perangkat")
                }
            }
        }
    }

    if (showStudentDialog) {
        StudentFormDialog(
            initial = editingStudent,
            onSave = { first, last, nickname, gender, dob ->
                showStudentDialog = false
                scope.launch {
                    studentsController.saveStudent(
                        editingId = editingStudent?.id,
                        request = StudentUpsertRequest(
                            firstName = first,
                            lastName = last,
                            nickname = nickname,
                            gender = gender,
                            dateOfBirth = dob,
                        ),
                    )
                }
            },
            onDismiss = { showStudentDialog = false },
        )
    }

    deleteTarget?.let { student ->
        ConfirmDialog(
            title = "Hapus Data Anak?",
            message = "Profil ${student.fullName} akan dihapus jika tidak memiliki pendaftaran aktif.",
            confirmLabel = "Hapus",
            isDestructive = true,
            onConfirm = {
                deleteTarget = null
                scope.launch { studentsController.deleteStudent(student.id) }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun StudentFormDialog(
    initial: StudentDto?,
    onSave: (String, String, String?, String?, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var firstName by remember(initial) { mutableStateOf(initial?.firstName.orEmpty()) }
    var lastName by remember(initial) { mutableStateOf(initial?.lastName.orEmpty()) }
    var nickname by remember(initial) { mutableStateOf(initial?.nickname.orEmpty()) }
    var gender by remember(initial) { mutableStateOf(initial?.gender ?: "") }
    var dob by remember(initial) { mutableStateOf(initial?.dateOfBirth?.take(10).orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Anak" else "Edit Data Anak") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("Nama Depan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Nama Belakang") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("Nama Panggilan (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FilterChipRow(
                    listOf("" to "Tidak dipilih", "male" to "Laki-laki", "female" to "Perempuan"),
                    listOf("" to "Tidak dipilih", "male" to "Laki-laki", "female" to "Perempuan").firstOrNull { it.first == gender } ?: ("" to "Tidak dipilih"),
                    { it.second },
                ) { gender = it.first }
                OutlinedTextField(value = dob, onValueChange = { dob = it }, label = { Text("Tanggal Lahir (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        firstName,
                        lastName,
                        nickname.takeIf { it.isNotBlank() },
                        gender.takeIf { it.isNotBlank() },
                        dob.takeIf { it.isNotBlank() },
                    )
                },
                enabled = firstName.isNotBlank(),
            ) {
                Text("Simpan")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
