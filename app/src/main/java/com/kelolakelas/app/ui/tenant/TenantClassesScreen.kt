package com.kelolakelas.app.ui.tenant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.CategoryDto
import com.kelolakelas.app.core.model.ClassEntityDto
import com.kelolakelas.app.core.model.CreateCategoryRequest
import com.kelolakelas.app.core.model.CreateClassWithCategoryRequest
import com.kelolakelas.app.core.model.FlexibleText
import com.kelolakelas.app.core.model.NewClassPayload
import com.kelolakelas.app.core.model.PermanentScheduleUpdateRequest
import com.kelolakelas.app.core.model.ScheduleItemRequest
import com.kelolakelas.app.core.model.UpdateClassRequest
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.classes.TenantClassesController
import com.kelolakelas.app.ui.components.ConfirmDialog
import com.kelolakelas.app.ui.components.EmptyStateCard
import com.kelolakelas.app.ui.components.FeedbackBanner
import com.kelolakelas.app.ui.components.FilterChipRow
import com.kelolakelas.app.ui.components.KelolaKelasTopBar
import com.kelolakelas.app.ui.components.StatusBadge
import com.kelolakelas.app.ui.components.StatusTone
import com.kelolakelas.app.ui.components.dayOfWeekLabel
import com.kelolakelas.app.ui.normalizeTime
import kotlinx.coroutines.launch

@Composable
fun TenantClassesScreen(
    controller: TenantClassesController,
    gate: PermissionGate,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()

    var showCreateClassDialog by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<CategoryDto?>(null) }
    var deleteClassTarget by remember { mutableStateOf<ClassEntityDto?>(null) }
    var deleteCategoryTarget by remember { mutableStateOf<CategoryDto?>(null) }

    LaunchedEffect(gate) { controller.loadAll(gate) }

    val activeClass = state.activeClass
    if (activeClass != null) {
        var name by remember(activeClass.id) { mutableStateOf(activeClass.name) }
        var price by remember(activeClass.id) { mutableStateOf(activeClass.price.toString()) }
        var description by remember(activeClass.id) { mutableStateOf(activeClass.descriptionText) }
        var enrollmentStatus by remember(activeClass.id) { mutableStateOf(activeClass.enrollmentStatus) }
        var showAddSchedule by remember { mutableStateOf(false) }
        var editingScheduleId by remember { mutableStateOf<String?>(null) }

        Scaffold(
            topBar = {
                KelolaKelasTopBar(
                    title = activeClass.name,
                    subtitle = if (activeClass.isPrivate) "Kelas Privat" else "Kelas Grup",
                    onBack = { controller.closeClassEditor() },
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

                item {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Kelas") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text("Harga (IDR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Deskripsi") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                    Spacer(Modifier.height(6.dp))
                    FilterChipRow(listOf("open", "closed", "full", "archived"), enrollmentStatus, { it }) { enrollmentStatus = it }
                    Spacer(Modifier.height(8.dp))
                    if (gate.canUpdateClasses) {
                        Button(
                            onClick = {
                                scope.launch {
                                    controller.updateClass(
                                        activeClass.id,
                                        UpdateClassRequest(
                                            name = name.trim(),
                                            price = price.trim().toLongOrNull(),
                                            description = FlexibleText.toJsonElement(description),
                                            enrollmentStatus = enrollmentStatus,
                                        ),
                                        gate,
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Simpan Perubahan Kelas") }
                    }
                }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Jadwal Kelas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (gate.canCreateSchedules && !activeClass.isPrivate) {
                            OutlinedButton(onClick = { showAddSchedule = true }) { Text("Tambah Jadwal") }
                        }
                    }
                }
                if (state.activeClassSchedules.isEmpty()) {
                    item { EmptyStateCard("Belum ada jadwal") }
                } else {
                    items(state.activeClassSchedules, key = { it.id }) { s ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${dayOfWeekLabel(s.dayOfWeek)} • ${s.startTime.take(5)}–${s.endTime.take(5)}", fontWeight = FontWeight.Medium)
                                    Text("Kapasitas: ${s.capacity} • ${s.location.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (gate.canUpdateSchedules) {
                                    IconButton(onClick = { editingScheduleId = s.id }) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Ubah jadwal permanen")
                                    }
                                }
                                if (gate.canDeleteSchedules) {
                                    IconButton(onClick = { scope.launch { controller.deleteSchedule(activeClass.id, s.id, gate) } }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Hapus jadwal")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddSchedule) {
            var dayOfWeek by remember { mutableIntStateOf(1) }
            var startTime by remember { mutableStateOf("16:00:00") }
            var endTime by remember { mutableStateOf("17:00:00") }
            var capacity by remember { mutableStateOf("10") }
            var location by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showAddSchedule = false },
                title = { Text("Tambah Jadwal Grup") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChipRow((1..7).toList(), dayOfWeek, { dayOfWeekLabel(it).take(3) }) { dayOfWeek = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("Mulai") }, modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("Selesai") }, modifier = Modifier.weight(1f), singleLine = true)
                        }
                        OutlinedTextField(value = capacity, onValueChange = { capacity = it }, label = { Text("Kapasitas") }, singleLine = true)
                        OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Lokasi (opsional)") }, singleLine = true)
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        showAddSchedule = false
                        scope.launch {
                            controller.addSchedule(
                                activeClass.id,
                                ScheduleItemRequest(
                                    dayOfWeek = dayOfWeek,
                                    startTime = normalizeTime(startTime) ?: "16:00:00",
                                    endTime = normalizeTime(endTime) ?: "17:00:00",
                                    capacity = (capacity.toIntOrNull() ?: 1).coerceAtLeast(1),
                                    location = location.trim().takeIf { it.isNotEmpty() },
                                ),
                                gate,
                            )
                        }
                    }) { Text("Simpan") }
                },
                dismissButton = { TextButton(onClick = { showAddSchedule = false }) { Text("Batal") } },
            )
        }

        editingScheduleId?.let { schedId ->
            var dayOfWeek by remember { mutableIntStateOf(1) }
            var startTime by remember { mutableStateOf("16:00:00") }
            var endTime by remember { mutableStateOf("17:00:00") }
            var effectiveDate by remember { mutableStateOf("2027-01-10") }
            AlertDialog(
                onDismissRequest = { editingScheduleId = null },
                title = { Text("Ubah Jadwal Permanen") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChipRow((1..7).toList(), dayOfWeek, { dayOfWeekLabel(it).take(3) }) { dayOfWeek = it }
                        OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("Mulai (HH:MM:SS)") }, singleLine = true)
                        OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("Selesai (HH:MM:SS)") }, singleLine = true)
                        OutlinedTextField(value = effectiveDate, onValueChange = { effectiveDate = it }, label = { Text("Tanggal Efektif (YYYY-MM-DD)") }, singleLine = true)
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        editingScheduleId = null
                        scope.launch {
                            controller.updateSchedulePermanent(
                                activeClass.id,
                                PermanentScheduleUpdateRequest(
                                    oldScheduleId = schedId,
                                    newDayOfWeek = dayOfWeek,
                                    newStartTime = normalizeTime(startTime) ?: "16:00:00",
                                    newEndTime = normalizeTime(endTime) ?: "17:00:00",
                                    effectiveDate = "${effectiveDate.trim()}T00:00:00Z",
                                ),
                                gate,
                            )
                        }
                    }) { Text("Simpan") }
                },
                dismissButton = { TextButton(onClick = { editingScheduleId = null }) { Text("Batal") } },
            )
        }
        return
    }

    Scaffold(
        topBar = {
            KelolaKelasTopBar(
                title = "Kelas, Kategori & Jadwal",
                onBack = onBack,
                actions = {
                    if (gate.canCreateClasses) {
                        IconButton(onClick = { showCreateClassDialog = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "Buat kelas")
                        }
                    }
                },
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

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Kategori", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (gate.canCreateCategories) {
                        OutlinedButton(onClick = {
                            editingCategory = null
                            showCategoryDialog = true
                        }) { Text("Tambah Kategori") }
                    }
                }
            }
            if (state.categories.isEmpty()) {
                item { EmptyStateCard("Belum ada kategori") }
            } else {
                items(state.categories, key = { it.id }) { cat ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cat.name, fontWeight = FontWeight.Medium)
                                if (cat.descriptionText.isNotBlank()) Text(cat.descriptionText, style = MaterialTheme.typography.bodySmall)
                            }
                            if (gate.canUpdateCategories) {
                                IconButton(onClick = {
                                    editingCategory = cat
                                    showCategoryDialog = true
                                }) { Icon(Icons.Filled.Edit, contentDescription = "Edit kategori") }
                            }
                            if (gate.canDeleteCategories) {
                                IconButton(onClick = { deleteCategoryTarget = cat }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Hapus kategori")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text("Daftar Kelas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            if (state.classes.isEmpty()) {
                item { EmptyStateCard("Belum ada kelas") }
            } else {
                items(state.classes, key = { it.id }) { cls ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { scope.launch { controller.openClassEditor(cls.id, gate) } },
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(cls.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                StatusBadge(
                                    if (cls.isPublished) "Publik" else "Draf",
                                    if (cls.isPublished) StatusTone.SUCCESS else StatusTone.NEUTRAL,
                                )
                            }
                            Text("${if (cls.isPrivate) "Privat" else "Grup"} • ${KelolaKelasFormatters.formatRupiah(cls.price)}", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (gate.canUpdateClasses) {
                                    OutlinedButton(onClick = { scope.launch { controller.togglePublished(cls, gate) } }) {
                                        Text(if (cls.isPublished) "Sembunyikan" else "Publikasikan")
                                    }
                                }
                                if (gate.canDeleteClasses) {
                                    TextButton(onClick = { deleteClassTarget = cls }) { Text("Hapus") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCategoryDialog) {
        var name by remember(editingCategory) { mutableStateOf(editingCategory?.name.orEmpty()) }
        var desc by remember(editingCategory) { mutableStateOf(editingCategory?.descriptionText.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text(if (editingCategory == null) "Tambah Kategori" else "Edit Kategori") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Kategori") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Deskripsi (opsional)") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCategoryDialog = false
                        val target = editingCategory
                        scope.launch {
                            if (target == null) controller.createCategory(name, desc, gate)
                            else controller.updateCategory(target.id, name, desc, gate)
                        }
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showCategoryDialog = false }) { Text("Batal") } },
        )
    }

    if (showCreateClassDialog) {
        CreateClassWizardDialog(
            categories = state.categories,
            teachers = state.teachers,
            onCreate = { req ->
                showCreateClassDialog = false
                scope.launch { controller.createClassWithCategory(req, gate) }
            },
            onDismiss = { showCreateClassDialog = false },
        )
    }

    deleteClassTarget?.let { target ->
        ConfirmDialog(
            title = "Hapus Kelas?",
            message = "Kelas \"${target.name}\" akan dihapus jika tidak memiliki pendaftaran aktif.",
            confirmLabel = "Hapus",
            isDestructive = true,
            onConfirm = {
                deleteClassTarget = null
                scope.launch { controller.deleteClass(target.id, gate) }
            },
            onDismiss = { deleteClassTarget = null },
        )
    }

    deleteCategoryTarget?.let { target ->
        ConfirmDialog(
            title = "Hapus Kategori?",
            message = "Kategori \"${target.name}\" akan dihapus jika tidak dipakai kelas aktif.",
            confirmLabel = "Hapus",
            isDestructive = true,
            onConfirm = {
                deleteCategoryTarget = null
                scope.launch { controller.deleteCategory(target.id, gate) }
            },
            onDismiss = { deleteCategoryTarget = null },
        )
    }
}

@Composable
private fun CreateClassWizardDialog(
    categories: List<CategoryDto>,
    teachers: List<com.kelolakelas.app.core.model.MemberDto>,
    onCreate: (CreateClassWithCategoryRequest) -> Unit,
    onDismiss: () -> Unit,
) {
    var useNewCategory by remember { mutableStateOf(categories.isEmpty()) }
    var selectedCategoryId by remember { mutableStateOf(categories.firstOrNull()?.id.orEmpty()) }
    var newCategoryName by remember { mutableStateOf("") }
    var className by remember { mutableStateOf("") }
    var classType by remember { mutableStateOf("group") }
    var price by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var privateSlotLimit by remember { mutableStateOf("1") }
    var selectedTeacherId by remember { mutableStateOf(teachers.firstOrNull()?.id.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buat Kelas Baru") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !useNewCategory, onClick = { useNewCategory = false }, label = { Text("Kategori Lama") }, enabled = categories.isNotEmpty())
                    FilterChip(selected = useNewCategory, onClick = { useNewCategory = true }, label = { Text("Kategori Baru") })
                }
                if (useNewCategory) {
                    OutlinedTextField(value = newCategoryName, onValueChange = { newCategoryName = it }, label = { Text("Nama Kategori Baru") }, singleLine = true)
                } else if (categories.isNotEmpty()) {
                    FilterChipRow(categories, categories.firstOrNull { it.id == selectedCategoryId } ?: categories.first(), { it.name }) {
                        selectedCategoryId = it.id
                    }
                }
                OutlinedTextField(value = className, onValueChange = { className = it }, label = { Text("Nama Kelas") }, singleLine = true)
                FilterChipRow(listOf("group" to "Grup", "private" to "Privat"), if (classType == "private") "private" to "Privat" else "group" to "Grup", { it.second }) {
                    classType = it.first
                }
                OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text("Harga (IDR)") }, singleLine = true)
                if (classType == "private") {
                    OutlinedTextField(value = privateSlotLimit, onValueChange = { privateSlotLimit = it }, label = { Text("Batas Slot Disetujui") }, singleLine = true)
                }
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Deskripsi (opsional)") }, maxLines = 3)
                if (teachers.isNotEmpty()) {
                    Text("Pengajar Utama", style = MaterialTheme.typography.labelMedium)
                    FilterChipRow(teachers, teachers.firstOrNull { it.id == selectedTeacherId } ?: teachers.first(), { it.fullName }) {
                        selectedTeacherId = it.id
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val priceVal = price.trim().toLongOrNull() ?: 0L
                    onCreate(
                        CreateClassWithCategoryRequest(
                            categoryId = if (useNewCategory) null else selectedCategoryId,
                            category = if (useNewCategory) CreateCategoryRequest(newCategoryName.trim()) else null,
                            classPayload = NewClassPayload(
                                name = className.trim(),
                                type = classType,
                                price = priceVal,
                                description = FlexibleText.toJsonElement(description),
                                privateSlotLimit = if (classType == "private") privateSlotLimit.toIntOrNull()?.coerceAtLeast(1) ?: 1 else null,
                                isPublished = false,
                                enrollmentStatus = "open",
                            ),
                            teacherIds = if (selectedTeacherId.isNotBlank()) listOf(selectedTeacherId) else emptyList(),
                        )
                    )
                },
                enabled = className.isNotBlank() && (price.trim().toLongOrNull() ?: -1) >= 0 &&
                    selectedTeacherId.isNotBlank() &&
                    (if (useNewCategory) newCategoryName.isNotBlank() else selectedCategoryId.isNotBlank()),
            ) { Text("Buat") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
