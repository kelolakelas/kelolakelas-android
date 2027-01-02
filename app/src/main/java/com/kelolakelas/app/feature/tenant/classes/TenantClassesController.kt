package com.kelolakelas.app.feature.tenant.classes

import com.kelolakelas.app.core.model.CategoryDto
import com.kelolakelas.app.core.model.ClassEntityDto
import com.kelolakelas.app.core.model.ClassScheduleDto
import com.kelolakelas.app.core.model.CreateCategoryRequest
import com.kelolakelas.app.core.model.CreateClassWithCategoryRequest
import com.kelolakelas.app.core.model.CreateSchedulesRequest
import com.kelolakelas.app.core.model.FlexibleText
import com.kelolakelas.app.core.model.MemberDto
import com.kelolakelas.app.core.model.PermanentScheduleUpdateRequest
import com.kelolakelas.app.core.model.PermanentTutorUpdateRequest
import com.kelolakelas.app.core.model.ScheduleItemRequest
import com.kelolakelas.app.core.model.UpdateCategoryRequest
import com.kelolakelas.app.core.model.UpdateClassRequest
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class TenantClassesState(
    val isLoading: Boolean = false,
    val categories: List<CategoryDto> = emptyList(),
    val classes: List<ClassEntityDto> = emptyList(),
    val teachers: List<MemberDto> = emptyList(),
    val activeClass: ClassEntityDto? = null,
    val activeClassSchedules: List<ClassScheduleDto> = emptyList(),
    val feedbackMessage: String? = null,
    val error: String? = null,
)

class TenantClassesController(
    private val api: KelolaKelasApiClient,
    private val idempotencyKeyGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private val _state = MutableStateFlow(TenantClassesState())
    val state: StateFlow<TenantClassesState> = _state.asStateFlow()

    suspend fun loadAll(gate: PermissionGate) {
        if (!gate.canViewClasses) {
            _state.value = TenantClassesState(error = "Anda tidak memiliki izin melihat daftar kelas.")
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching {
            val categories = api.listCategories(page = 1, pageSize = 100).items
            val classes = api.listClasses(page = 1, pageSize = 100).items
            val teachers = if (gate.canViewMembers) {
                api.listMembers(page = 1, pageSize = 100, status = "active").items
                    .filter {
                        val role = it.role?.name.orEmpty()
                        role.equals("Teacher", ignoreCase = true) || role.equals("Creator", ignoreCase = true)
                    }
            } else {
                emptyList()
            }
            Triple(categories, classes, teachers)
        }.onSuccess { (categories, classes, teachers) ->
            _state.value = _state.value.copy(
                isLoading = false,
                categories = categories,
                classes = classes,
                teachers = teachers,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun openClassEditor(classId: String, gate: PermissionGate) {
        _state.value = _state.value.copy(isLoading = true, error = null, feedbackMessage = null)
        runCatching {
            val detail = api.getClassDetail(classId)
            val schedules = if (gate.canViewSessions) {
                api.listClassSchedules(classId, page = 1, pageSize = 100).items
            } else {
                emptyList()
            }
            detail to schedules
        }.onSuccess { (detail, schedules) ->
            _state.value = _state.value.copy(
                isLoading = false,
                activeClass = detail,
                activeClassSchedules = schedules,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    fun closeClassEditor() {
        _state.value = _state.value.copy(activeClass = null, activeClassSchedules = emptyList())
    }

    suspend fun createCategory(name: String, description: String, gate: PermissionGate): Boolean {
        if (!gate.canCreateCategories) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.createCategory(CreateCategoryRequest(name.trim(), FlexibleText.toJsonElement(description)))
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Kategori berhasil dibuat.")
                loadAll(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun updateCategory(id: String, name: String, description: String, gate: PermissionGate): Boolean {
        if (!gate.canUpdateCategories) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.updateCategory(id, UpdateCategoryRequest(name.trim(), FlexibleText.toJsonElement(description)))
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Kategori berhasil diperbarui.")
                loadAll(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun deleteCategory(id: String, gate: PermissionGate): Boolean {
        if (!gate.canDeleteCategories) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.deleteCategory(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Kategori berhasil dihapus.")
                loadAll(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun createClassWithCategory(
        request: CreateClassWithCategoryRequest,
        gate: PermissionGate,
    ): Boolean {
        if (!gate.canCreateClasses) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.createClassWithCategory(request, idempotencyKey = idempotencyKeyGenerator())
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Kelas baru berhasil dibuat.")
                loadAll(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun updateClass(id: String, request: UpdateClassRequest, gate: PermissionGate): Boolean {
        if (!gate.canUpdateClasses) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.updateClass(id, request) }.fold(
            onSuccess = { updated ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    activeClass = updated,
                    feedbackMessage = "Kelas berhasil diperbarui.",
                )
                loadAll(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun togglePublished(classEntity: ClassEntityDto, gate: PermissionGate): Boolean {
        if (!gate.canUpdateClasses) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.setClassPublished(classEntity.id, !classEntity.isPublished) }.fold(
            onSuccess = { updated ->
                val label = if (updated.isPublished) "dipublikasikan" else "disembunyikan"
                _state.value = _state.value.copy(feedbackMessage = "Kelas berhasil $label.")
                loadAll(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun deleteClass(id: String, gate: PermissionGate): Boolean {
        if (!gate.canDeleteClasses) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.deleteClass(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(activeClass = null, feedbackMessage = "Kelas berhasil dihapus.")
                loadAll(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun addSchedule(classId: String, item: ScheduleItemRequest, gate: PermissionGate): Boolean {
        if (!gate.canCreateSchedules) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.createSchedules(CreateSchedulesRequest(classId = classId, schedules = listOf(item)))
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Jadwal berhasil ditambahkan.")
                openClassEditor(classId, gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun updateSchedulePermanent(
        classId: String,
        payload: PermanentScheduleUpdateRequest,
        gate: PermissionGate,
    ): Boolean {
        if (!gate.canUpdateSchedules) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.updateSchedulePermanent(payload) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Perubahan jadwal permanen tersimpan.")
                openClassEditor(classId, gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun updateScheduleTutorPermanent(
        classId: String,
        payload: PermanentTutorUpdateRequest,
        gate: PermissionGate,
    ): Boolean {
        if (!gate.canUpdateSchedules) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.updateScheduleTutorPermanent(payload) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Guru jadwal permanen diperbarui.")
                openClassEditor(classId, gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun deleteSchedule(classId: String, scheduleId: String, gate: PermissionGate): Boolean {
        if (!gate.canDeleteSchedules) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.deleteSchedule(scheduleId) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Jadwal berhasil dihapus.")
                openClassEditor(classId, gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clear() {
        _state.value = TenantClassesState()
    }
}
