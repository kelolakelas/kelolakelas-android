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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.CatalogItemDto
import com.kelolakelas.app.core.model.EnrollmentPaymentDto
import com.kelolakelas.app.core.model.ScheduleSlotDto
import com.kelolakelas.app.core.model.StudentDto
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.catalog.PublicCatalogController
import com.kelolakelas.app.feature.parent.billing.QrCodeRenderer
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.PaginationFooter
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.StatusTone
import com.kelolakelas.app.ui.components.dayOfWeekLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GuestCatalogScreen(
    apiClient: KelolaKelasApiClient,
    initialClassId: String?,
    initialTenantId: String?,
    onClose: () -> Unit,
    onRequireLogin: () -> Unit,
) {
    val controller = remember(apiClient) { PublicCatalogController(apiClient) }
    CatalogFlowContent(
        controller = controller,
        students = emptyList(),
        isAuthenticatedParent = false,
        initialClassId = initialClassId,
        initialTenantId = initialTenantId,
        onBackRoot = onClose,
        onRequireLogin = onRequireLogin,
        onCheckoutCompleted = {},
    )
}

@Composable
fun CatalogFlowContent(
    controller: PublicCatalogController,
    students: List<StudentDto>,
    isAuthenticatedParent: Boolean,
    initialClassId: String? = null,
    initialTenantId: String? = null,
    onBackRoot: (() -> Unit)? = null,
    onRequireLogin: () -> Unit = {},
    onCheckoutCompleted: () -> Unit = {},
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(initialClassId, initialTenantId) {
        when {
            !initialClassId.isNullOrBlank() -> controller.openClassDetail(initialClassId)
            !initialTenantId.isNullOrBlank() -> controller.openPublicTenant(initialTenantId)
            state.items.isEmpty() -> controller.loadCatalog(page = 1)
        }
    }

    val tenant = state.publicTenant
    val detail = state.activeDetail

    when {
        detail != null -> CatalogClassDetailScreen(
            detail = detail,
            reviews = state.reviews,
            hasMoreReviews = state.hasMoreReviews,
            isLoading = state.isLoading,
            error = state.error,
            feedbackMessage = state.feedbackMessage,
            voucherPreview = state.voucherPreview?.let {
                "Diskon ${KelolaKelasFormatters.formatRupiah(it.discountAmount)} • Total ${KelolaKelasFormatters.formatRupiah(it.grossAmount)}"
            },
            voucherError = state.voucherError,
            lastCheckoutPayment = state.lastCheckout?.payment,
            students = students,
            isAuthenticatedParent = isAuthenticatedParent,
            onBack = { controller.closeClassDetail() },
            onOpenTenant = { scope.launch { controller.openPublicTenant(detail.tenantId) } },
            onLoadMoreReviews = { scope.launch { controller.loadMoreReviews() } },
            onPreviewVoucher = { code -> scope.launch { controller.previewVoucher(detail.id, code) } },
            onCheckoutGroup = { studentId, scheduleId, cycle, method, voucher ->
                scope.launch {
                    val result = controller.checkoutGroupClass(detail.id, studentId, scheduleId, cycle, method, voucher)
                    if (result != null) onCheckoutCompleted()
                }
            },
            onSubmitPrivateRequest = { studentId, cycle, method, slots, note ->
                scope.launch {
                    val result = controller.submitPrivateScheduleRequest(detail.id, studentId, cycle, method, slots, note)
                    if (result != null) onCheckoutCompleted()
                }
            },
            onRequireLogin = onRequireLogin,
        )
        tenant != null -> Scaffold(
            topBar = {
                KelolaKelasTopBar(title = tenant.name, onBack = { controller.closePublicTenant() })
            },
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
                            Text(tenant.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (!tenant.address.isNullOrBlank()) {
                                Text(tenant.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Kelas yang Dibuka", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                if (state.tenantClasses.isEmpty()) {
                    item { EmptyStateCard("Belum ada kelas terpublikasi") }
                } else {
                    items(state.tenantClasses, key = { it.id }) { item ->
                        CatalogItemCard(item = item, onClick = { scope.launch { controller.openClassDetail(item.id) } })
                    }
                }
            }
        }
        else -> Scaffold(
            topBar = {
                KelolaKelasTopBar(title = "Katalog Kelas", onBack = onBackRoot)
            },
        ) { innerPadding ->
            var searchText by remember { mutableStateOf(state.search) }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        label = { Text("Cari kelas atau lembaga") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { scope.launch { controller.loadCatalog(page = 1, search = searchText) } }) {
                        Icon(Icons.Filled.Search, contentDescription = "Cari")
                    }
                }

                FilterChipRow(
                    items = listOf(null to "Semua", "group" to "Grup", "private" to "Privat"),
                    selected = state.typeFilter to (when (state.typeFilter) {
                        "group" -> "Grup"
                        "private" -> "Privat"
                        else -> "Semua"
                    }),
                    label = { it.second },
                    onSelect = { pair ->
                        scope.launch { controller.loadCatalog(page = 1, search = searchText, typeFilter = pair.first) }
                    },
                )

                FilterChipRow(
                    items = listOf(
                        "newest" to "Terbaru",
                        "price_asc" to "Termurah",
                        "price_desc" to "Termahal",
                        "name_asc" to "A–Z",
                    ),
                    selected = state.sort to (when (state.sort) {
                        "price_asc" -> "Termurah"
                        "price_desc" -> "Termahal"
                        "name_asc" -> "A–Z"
                        else -> "Terbaru"
                    }),
                    label = { it.second },
                    onSelect = { pair ->
                        scope.launch { controller.loadCatalog(page = 1, search = searchText, sort = pair.first) }
                    },
                )

                state.error?.let { FeedbackBanner(it, isError = true) }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!state.catalogOpen) {
                        item { EmptyStateCard("Katalog sedang ditutup sementara") }
                    } else if (state.items.isEmpty() && !state.isLoading) {
                        item { EmptyStateCard("Tidak ada kelas ditemukan", "Coba ubah kata kunci atau filter.") }
                    } else {
                        items(state.items, key = { it.id }) { item ->
                            CatalogItemCard(item = item, onClick = { scope.launch { controller.openClassDetail(item.id) } })
                        }
                    }
                    item {
                        PaginationFooter(
                            hasMore = state.hasMore,
                            isLoading = state.isLoading,
                            onLoadMore = { scope.launch { controller.loadCatalog(page = state.page + 1) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogItemCard(item: CatalogItemDto, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusBadge(
                    text = if (item.isPrivate) "Privat" else "Grup",
                    tone = if (item.isPrivate) StatusTone.WARNING else StatusTone.SUCCESS,
                )
                Text(
                    KelolaKelasFormatters.formatRupiah(item.price),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "${item.tenantName} • ${item.categoryName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.descriptionText.isNotBlank()) {
                Text(
                    item.descriptionText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun CatalogClassDetailScreen(
    detail: CatalogItemDto,
    reviews: List<com.kelolakelas.app.core.model.ClassReviewDto>,
    hasMoreReviews: Boolean,
    isLoading: Boolean,
    error: String?,
    feedbackMessage: String?,
    voucherPreview: String?,
    voucherError: String?,
    lastCheckoutPayment: EnrollmentPaymentDto?,
    students: List<StudentDto>,
    isAuthenticatedParent: Boolean,
    onBack: () -> Unit,
    onOpenTenant: () -> Unit,
    onLoadMoreReviews: () -> Unit,
    onPreviewVoucher: (String) -> Unit,
    onCheckoutGroup: (String, String, String, String, String?) -> Unit,
    onSubmitPrivateRequest: (String, String, String, List<ScheduleSlotDto>, String?) -> Unit,
    onRequireLogin: () -> Unit,
) {
    val context = LocalContext.current
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var showPrivateRequestDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { KelolaKelasTopBar(title = detail.name, onBack = onBack) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            error?.let { FeedbackBanner(it, isError = true) }
            feedbackMessage?.let { FeedbackBanner(it, isError = false) }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusBadge(if (detail.isPrivate) "Privat" else "Grup", if (detail.isPrivate) StatusTone.WARNING else StatusTone.SUCCESS)
                        StatusBadge(detail.categoryName, StatusTone.NEUTRAL)
                    }
                    Text(detail.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(KelolaKelasFormatters.formatRupiah(detail.price), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onOpenTenant) {
                        Text("Lembaga: ${detail.tenantName} →")
                    }
                    if (!detail.tenantAddress.isNullOrBlank()) {
                        Text(detail.tenantAddress, style = MaterialTheme.typography.bodySmall)
                    }
                    if (detail.descriptionText.isNotBlank()) {
                        Text(detail.descriptionText, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (detail.ratingCount > 0 && detail.ratingAverage != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(String.format("%.1f (%d ulasan)", detail.ratingAverage, detail.ratingCount), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (lastCheckoutPayment != null) {
                CheckoutPaymentResultCard(payment = lastCheckoutPayment, context = context)
            }

            if (!detail.isPrivate) {
                Text("Jadwal Tersedia", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (detail.schedules.isEmpty()) {
                    EmptyStateCard("Belum ada jadwal tersedia")
                } else {
                    detail.schedules.forEach { s ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text("${dayOfWeekLabel(s.dayOfWeek)} • ${s.startTime.take(5)}–${s.endTime.take(5)}", fontWeight = FontWeight.Medium)
                                    if (!s.location.isNullOrBlank()) Text(s.location, style = MaterialTheme.typography.bodySmall)
                                }
                                StatusBadge(
                                    if (s.isAvailable) "Sisa ${s.availableSlots}" else "Penuh",
                                    if (s.isAvailable) StatusTone.SUCCESS else StatusTone.DANGER,
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    "Kelas privat: ajukan slot jadwal mingguan pilihan Anda (maks. ${detail.privateSlotLimit ?: 1} slot disetujui).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isAuthenticatedParent) {
                if (students.isEmpty()) {
                    FeedbackBanner("Tambahkan data anak di tab Akun terlebih dahulu untuk mendaftar.", isError = true)
                } else if (detail.isPrivate) {
                    Button(
                        onClick = { showPrivateRequestDialog = true },
                        enabled = !isLoading && detail.isEnrollable,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Ajukan Jadwal Privat")
                    }
                } else {
                    Button(
                        onClick = { showCheckoutDialog = true },
                        enabled = !isLoading && detail.isEnrollable && detail.schedules.any { it.isAvailable },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Daftar & Bayar")
                    }
                }
            } else {
                Button(onClick = onRequireLogin, modifier = Modifier.fillMaxWidth()) {
                    Text("Masuk sebagai Orang Tua untuk Mendaftar")
                }
            }

            Text("Ulasan Kelas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (reviews.isEmpty()) {
                EmptyStateCard("Belum ada ulasan")
            } else {
                reviews.forEach { review ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("★".repeat(review.rating.coerceIn(1, 5)), style = MaterialTheme.typography.labelMedium)
                            if (review.comment.isNotBlank()) Text(review.comment, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                PaginationFooter(hasMore = hasMoreReviews, isLoading = isLoading, onLoadMore = onLoadMoreReviews)
            }
        }
    }

    if (showCheckoutDialog && detail.schedules.isNotEmpty() && students.isNotEmpty()) {
        GroupCheckoutDialog(
            detail = detail,
            students = students,
            voucherPreview = voucherPreview,
            voucherError = voucherError,
            onPreviewVoucher = onPreviewVoucher,
            onSubmit = { studentId, scheduleId, cycle, method, voucher ->
                showCheckoutDialog = false
                onCheckoutGroup(studentId, scheduleId, cycle, method, voucher)
            },
            onDismiss = { showCheckoutDialog = false },
        )
    }

    if (showPrivateRequestDialog && students.isNotEmpty()) {
        PrivateScheduleRequestDialog(
            students = students,
            onSubmit = { studentId, cycle, method, slots, note ->
                showPrivateRequestDialog = false
                onSubmitPrivateRequest(studentId, cycle, method, slots, note)
            },
            onDismiss = { showPrivateRequestDialog = false },
        )
    }
}

@Composable
private fun CheckoutPaymentResultCard(payment: EnrollmentPaymentDto, context: Context) {
    var qrBitmap by remember(payment.qrString) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(payment.qrString) {
        val raw = payment.qrString ?: return@LaunchedEffect
        qrBitmap = withContext(Dispatchers.Default) { QrCodeRenderer.toBitmap(raw, 420) }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Instruksi Pembayaran", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Total: ${KelolaKelasFormatters.formatRupiah(payment.grossAmount)}")
            if (!payment.vaNumber.isNullOrBlank()) {
                Text("Virtual Account: ${payment.vaNumber}", fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("VA", payment.vaNumber))
                }) {
                    Text("Salin Nomor VA")
                }
            }
            qrBitmap?.let { bmp ->
                Image(bitmap = bmp.asImageBitmap(), contentDescription = "QRIS", modifier = Modifier.size(200.dp))
            }
            if (payment.paymentMethod.equals("VC", ignoreCase = true) && !payment.checkoutSessionUrl.isNullOrBlank()) {
                Button(onClick = {
                    try {
                        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(payment.checkoutSessionUrl))
                    } catch (_: ActivityNotFoundException) {
                    }
                }) {
                    Text("Lanjutkan Pembayaran Kartu")
                }
            }
        }
    }
}

@Composable
private fun GroupCheckoutDialog(
    detail: CatalogItemDto,
    students: List<StudentDto>,
    voucherPreview: String?,
    voucherError: String?,
    onPreviewVoucher: (String) -> Unit,
    onSubmit: (String, String, String, String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val availableSchedules = detail.schedules.filter { it.isAvailable }
    var studentId by remember { mutableStateOf(students.first().id) }
    var scheduleId by remember { mutableStateOf(availableSchedules.firstOrNull()?.id ?: detail.schedules.first().id) }
    var cycle by remember { mutableStateOf("monthly") }
    var paymentMethod by remember { mutableStateOf("VA") }
    var voucher by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Daftar Kelas Grup") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Pilih Anak", style = MaterialTheme.typography.labelMedium)
                FilterChipRow(students, students.firstOrNull { it.id == studentId } ?: students.first(), { it.fullName }) {
                    studentId = it.id
                }
                Text("Pilih Jadwal", style = MaterialTheme.typography.labelMedium)
                availableSchedules.forEach { s ->
                    FilterChip(
                        selected = scheduleId == s.id,
                        onClick = { scheduleId = s.id },
                        label = { Text("${dayOfWeekLabel(s.dayOfWeek)} ${s.startTime.take(5)}–${s.endTime.take(5)}") },
                    )
                }
                Text("Siklus Tagihan", style = MaterialTheme.typography.labelMedium)
                FilterChipRow(
                    listOf("monthly" to "Bulanan", "quarterly" to "Triwulan", "yearly" to "Tahunan"),
                    listOf("monthly" to "Bulanan", "quarterly" to "Triwulan", "yearly" to "Tahunan").first { it.first == cycle },
                    { it.second },
                ) { cycle = it.first }
                Text("Metode Pembayaran", style = MaterialTheme.typography.labelMedium)
                FilterChipRow(listOf("VA", "SP", "NQ", "VC"), paymentMethod, { it }) { paymentMethod = it }
                OutlinedTextField(
                    value = voucher,
                    onValueChange = { voucher = it },
                    label = { Text("Kode Voucher (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { onPreviewVoucher(voucher) }) {
                    Text("Cek Voucher")
                }
                voucherPreview?.let { FeedbackBanner(it, isError = false) }
                voucherError?.let { FeedbackBanner(it, isError = true) }
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(studentId, scheduleId, cycle, paymentMethod, voucher.takeIf { it.isNotBlank() }) }) {
                Text("Buat Tagihan")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun PrivateScheduleRequestDialog(
    students: List<StudentDto>,
    onSubmit: (String, String, String, List<ScheduleSlotDto>, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var studentId by remember { mutableStateOf(students.first().id) }
    var cycle by remember { mutableStateOf("monthly") }
    var paymentMethod by remember { mutableStateOf("VA") }
    var note by remember { mutableStateOf("") }
    var dayOfWeek by remember { mutableIntStateOf(1) }
    var startTime by remember { mutableStateOf("16:00:00") }
    var endTime by remember { mutableStateOf("17:00:00") }
    val slots = remember { mutableStateListOf<ScheduleSlotDto>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajukan Jadwal Privat") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Pilih Anak", style = MaterialTheme.typography.labelMedium)
                FilterChipRow(students, students.firstOrNull { it.id == studentId } ?: students.first(), { it.fullName }) {
                    studentId = it.id
                }
                Text("Hari", style = MaterialTheme.typography.labelMedium)
                FilterChipRow((1..7).toList(), dayOfWeek, { dayOfWeekLabel(it).take(3) }) { dayOfWeek = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("Mulai (HH:MM:SS)") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("Selesai") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedButton(onClick = {
                    val s = normalizeTime(startTime)
                    val e = normalizeTime(endTime)
                    if (s != null && e != null && e > s) {
                        slots.add(ScheduleSlotDto(dayOfWeek, s, e))
                    }
                }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(" Tambah Slot")
                }
                slots.forEachIndexed { idx, slot ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${dayOfWeekLabel(slot.dayOfWeek)} ${slot.startTime.take(5)}–${slot.endTime.take(5)}", style = MaterialTheme.typography.bodySmall)
                        IconButton(onClick = { slots.removeAt(idx) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Hapus slot")
                        }
                    }
                }
                Text("Metode Pembayaran", style = MaterialTheme.typography.labelMedium)
                FilterChipRow(listOf("VA", "SP", "NQ", "VC"), paymentMethod, { it }) { paymentMethod = it }
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Catatan (opsional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(studentId, cycle, paymentMethod, slots.toList(), note.takeIf { it.isNotBlank() }) },
                enabled = slots.isNotEmpty(),
            ) {
                Text("Kirim Pengajuan")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

internal fun normalizeTime(raw: String): String? {
    val t = raw.trim()
    return when {
        Regex("^\\d{2}:\\d{2}:\\d{2}$").matches(t) -> t
        Regex("^\\d{2}:\\d{2}$").matches(t) -> "$t:00"
        else -> null
    }
}
