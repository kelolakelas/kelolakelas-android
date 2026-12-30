package com.kelolakelas.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.StudentUpsertRequest
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.feature.chat.ChatWebSocketManager
import com.kelolakelas.app.feature.chat.OkHttpChatWsTransport
import com.kelolakelas.app.feature.parent.billing.ParentBillingController
import com.kelolakelas.app.feature.parent.billing.QrCodeRenderer
import com.kelolakelas.app.feature.parent.progress.ParentProgressController
import com.kelolakelas.app.feature.parent.students.ParentStudentsController
import kotlinx.coroutines.launch

private enum class ParentTab(val label: String) {
    PROGRESS("Progres"),
    BILLING("Tagihan"),
    CHAT("Chat"),
    STUDENTS("Anak"),
    ACCOUNT("Akun"),
}

@Composable
fun ParentShellViewContent(sessionManager: SessionManager, user: AuthMeResponse) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val studentsController = remember(sessionManager) { ParentStudentsController(sessionManager.apiClient) }
    val progressController = remember(sessionManager) { ParentProgressController(sessionManager.apiClient) }
    val billingController = remember(sessionManager) { ParentBillingController(sessionManager.apiClient) }
    val chatController = remember(sessionManager) { ChatController(sessionManager.apiClient) }
    val wsManager = remember(sessionManager) {
        ChatWebSocketManager(
            apiBaseUrl = sessionManager.apiClient.config.apiBaseUrl,
            mintTicket = { sessionManager.apiClient.mintChatWsTicket().ticket },
            restCatchUp = { chatController.catchUpActiveConversation() },
            transport = OkHttpChatWsTransport(KelolaKelasApiClient.defaultHttpClient()),
        )
    }

    var tab by remember { mutableStateOf(ParentTab.PROGRESS) }
    val studentsState by studentsController.state.collectAsState()
    val progressState by progressController.state.collectAsState()
    val billingState by billingController.state.collectAsState()
    val chatState by chatController.state.collectAsState()

    LaunchedEffect(Unit) {
        sessionManager.registerTenantTeardown {
            wsManager.teardown()
            studentsController.clear()
            progressController.clear()
            billingController.clear()
            chatController.clear()
        }
        studentsController.loadStudents()
        chatController.loadInbox()
    }

    LaunchedEffect(studentsState.activeStudent?.id) {
        val activeId = studentsState.activeStudent?.id ?: return@LaunchedEffect
        progressController.loadProgress(activeId)
        billingController.loadBilling(activeId)
    }

    LaunchedEffect(wsManager) {
        wsManager.events.collect { event -> chatController.applyWsEvent(event) }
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
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            wsManager.teardown()
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                ParentTab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        label = { Text(item.label) },
                        icon = {
                            if (item == ParentTab.CHAT && chatState.totalUnreadCount > 0) {
                                BadgedBox(badge = { Badge { Text(chatState.totalUnreadCount.coerceAtMost(99).toString()) } }) {
                                    Text("C")
                                }
                            } else {
                                Text(item.label.first().toString())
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (studentsState.shouldShowStudentPicker && tab in setOf(ParentTab.PROGRESS, ParentTab.BILLING)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    studentsState.students.forEach { child ->
                        OutlinedButton(onClick = { studentsController.selectActiveStudent(child.id) }) {
                            Text(child.firstName)
                        }
                    }
                }
            }

            when (tab) {
                ParentTab.PROGRESS -> {
                    Text("Progres ${studentsState.activeStudent?.fullName ?: "Anak"}", style = MaterialTheme.typography.titleLarge)
                    if (studentsState.students.isEmpty()) {
                        Text("Belum ada profil anak. Tambahkan anak di tab Anak.")
                        Button(onClick = { tab = ParentTab.STUDENTS }) { Text("Tambah Anak") }
                    } else {
                        Text(
                            "Absensi: Hadir ${progressState.attendanceSummary.present} • Terlambat ${progressState.attendanceSummary.late} • Izin ${progressState.attendanceSummary.excused} • Alpha ${progressState.attendanceSummary.absent}"
                        )
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(progressState.sessions) { session ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(session.classInfo?.name ?: "Sesi Belajar", style = MaterialTheme.typography.titleSmall)
                                        Text("${session.sessionDate} • ${session.startTime}–${session.endTime} WIB")
                                    }
                                }
                            }
                            items(progressState.reports) { report ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { tab = ParentTab.CHAT }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("Rapor: ${report.title}", style = MaterialTheme.typography.titleSmall)
                                        Text(report.evaluationNotes ?: "Ketuk untuk membuka Inbox Chat")
                                    }
                                }
                            }
                        }
                    }
                }
                ParentTab.BILLING -> {
                    var cancelTargetId by remember { mutableStateOf<String?>(null) }
                    Text("Kelas & Tagihan", style = MaterialTheme.typography.titleLarge)
                    billingState.lastVerifiedStatus?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(billingState.items) { item ->
                            val tx = item.latestTransaction
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${item.label} • ${item.enrollment.status}", style = MaterialTheme.typography.titleSmall)
                                    if (tx != null) {
                                        Text("${KelolaKelasFormatters.formatRupiah(tx.grossAmount)} • Status: ${tx.status}")
                                        if (item.hasNativeVa) {
                                            Text("Nomor VA: ${tx.vaNumber}")
                                            OutlinedButton(onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(ClipData.newPlainText("VA", tx.vaNumber))
                                            }) { Text("Salin VA") }
                                        }
                                        if (item.hasNativeQris) {
                                            val bitmap = remember(tx.qrString) { QrCodeRenderer.toBitmap(tx.qrString.orEmpty(), 280) }
                                            Image(
                                                bitmap = bitmap.asImageBitmap(),
                                                contentDescription = "QRIS",
                                                modifier = Modifier.size(160.dp),
                                            )
                                            OutlinedButton(onClick = {
                                                QrCodeRenderer.saveToGallery(context, bitmap, "kelolakelas-qris-${tx.id}")
                                            }) { Text("Simpan QRIS") }
                                        }
                                        if (item.hasHostedCardCheckout) {
                                            Button(onClick = {
                                                val intent = CustomTabsIntent.Builder().build()
                                                intent.launchUrl(context, Uri.parse(tx.checkoutSessionUrl))
                                            }) { Text("Bayar dengan Kartu") }
                                        }
                                        TextButton(onClick = { scope.launch { billingController.refreshTransactionStatus(tx.id) } }) {
                                            Text("Cek Status Pembayaran")
                                        }
                                    }
                                    if (item.enrollment.status == "pending") {
                                        TextButton(onClick = { cancelTargetId = item.enrollment.id }) {
                                            Text("Batalkan Pendaftaran Pending")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val target = cancelTargetId
                    if (target != null) {
                        AlertDialog(
                            onDismissRequest = { cancelTargetId = null },
                            title = { Text("Batalkan Pendaftaran?") },
                            text = { Text("Tindakan ini membatalkan enrollment pending dan tagihan yang belum dibayar.") },
                            confirmButton = {
                                Button(onClick = {
                                    cancelTargetId = null
                                    scope.launch { billingController.cancelPendingEnrollment(target) }
                                }) { Text("Ya, Batalkan") }
                            },
                            dismissButton = {
                                TextButton(onClick = { cancelTargetId = null }) { Text("Kembali") }
                            },
                        )
                    }
                }
                ParentTab.CHAT -> {
                    var composer by remember { mutableStateOf("") }
                    Text("Pesan & Notifikasi", style = MaterialTheme.typography.titleLarge)
                    chatState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    val active = chatState.activeConversation
                    if (active == null) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(chatState.conversations) { conv ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { scope.launch { chatController.openConversation(conv.id) } }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("${conv.kind} (${conv.unreadCount} belum dibaca)", style = MaterialTheme.typography.titleSmall)
                                        Text(conv.lastMessage?.body ?: "Belum ada pesan")
                                    }
                                }
                            }
                        }
                    } else {
                        TextButton(onClick = { scope.launch { chatController.loadInbox() } }) { Text("Muat Ulang") }
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(chatState.messages) { msg ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(msg.senderKind, style = MaterialTheme.typography.labelSmall)
                                        Text(msg.body)
                                    }
                                }
                            }
                        }
                        if (chatState.canComposeInActiveConversation) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = composer,
                                    onValueChange = { composer = it },
                                    label = { Text("Tulis pesan...") },
                                    modifier = Modifier.weight(1f),
                                )
                                Button(onClick = {
                                    scope.launch {
                                        if (chatController.sendText(active.id, composer)) {
                                            composer = ""
                                        }
                                    }
                                }) { Text("Kirim") }
                            }
                        } else {
                            Text("Percakapan notifikasi sistem hanya dapat dibaca.")
                        }
                    }
                }
                ParentTab.STUDENTS -> {
                    var firstName by remember { mutableStateOf("") }
                    var lastName by remember { mutableStateOf("") }
                    var dob by remember { mutableStateOf("") }
                    Text("Profil Anak", style = MaterialTheme.typography.titleLarge)
                    studentsState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("Nama depan") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Nama belakang") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = dob, onValueChange = { dob = it }, label = { Text("Tanggal lahir (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        scope.launch {
                            val ok = studentsController.saveStudent(
                                editingId = null,
                                request = StudentUpsertRequest(firstName, lastName, dateOfBirth = dob.ifBlank { null }),
                            )
                            if (ok) {
                                firstName = ""
                                lastName = ""
                                dob = ""
                            }
                        }
                    }) { Text("Tambah Anak") }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(studentsState.students) { child ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(child.fullName)
                                    TextButton(onClick = { scope.launch { studentsController.deleteStudent(child.id) } }) {
                                        Text("Hapus")
                                    }
                                }
                            }
                        }
                    }
                }
                ParentTab.ACCOUNT -> {
                    Text("Akun: ${user.fullName}", style = MaterialTheme.typography.titleLarge)
                    Text(user.email)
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
}
