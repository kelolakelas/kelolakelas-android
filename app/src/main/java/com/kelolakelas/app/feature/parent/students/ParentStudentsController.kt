package com.kelolakelas.app.feature.parent.students

import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.StudentDto
import com.kelolakelas.app.core.model.StudentUpsertRequest
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

data class ParentStudentsState(
    val isLoading: Boolean = false,
    val students: List<StudentDto> = emptyList(),
    val activeStudentId: String? = null,
    val error: String? = null,
) {
    val activeStudent: StudentDto?
        get() = students.firstOrNull { it.id == activeStudentId } ?: students.firstOrNull()

    val shouldShowStudentPicker: Boolean
        get() = students.size > 1
}

class ParentStudentsController(
    private val api: KelolaKelasApiClient,
    private val todayWibProvider: () -> LocalDate = { LocalDate.now(KelolaKelasFormatters.wibZone) },
) {
    private val _state = MutableStateFlow(ParentStudentsState())
    val state: StateFlow<ParentStudentsState> = _state.asStateFlow()

    fun validateDateOfBirth(dateString: String?): String? {
        if (dateString.isNullOrBlank()) return null
        val parsed = runCatching { LocalDate.parse(dateString.trim()) }.getOrNull()
            ?: return "Format tanggal lahir harus YYYY-MM-DD."
        if (parsed.isAfter(todayWibProvider())) {
            return "Tanggal lahir tidak boleh di masa depan (WIB)."
        }
        return null
    }

    suspend fun loadStudents() {
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching { api.listStudents() }
            .onSuccess { page ->
                val currentActive = _state.value.activeStudentId
                val nextActive = page.items.firstOrNull { it.id == currentActive }?.id
                    ?: page.items.firstOrNull()?.id
                _state.value = ParentStudentsState(
                    isLoading = false,
                    students = page.items,
                    activeStudentId = nextActive,
                )
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
            }
    }

    fun selectActiveStudent(studentId: String) {
        if (_state.value.students.any { it.id == studentId }) {
            _state.value = _state.value.copy(activeStudentId = studentId)
        }
    }

    suspend fun saveStudent(editingId: String?, request: StudentUpsertRequest): Boolean {
        val dobError = validateDateOfBirth(request.dateOfBirth)
        if (dobError != null) {
            _state.value = _state.value.copy(error = dobError)
            return false
        }
        if (request.firstName.isBlank()) {
            _state.value = _state.value.copy(error = "Nama depan anak wajib diisi.")
            return false
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            if (editingId == null) {
                api.createStudent(request)
            } else {
                api.updateStudent(editingId, request)
            }
        }.fold(
            onSuccess = {
                loadStudents()
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun deleteStudent(id: String): Boolean {
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.deleteStudent(id) }.fold(
            onSuccess = {
                loadStudents()
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clear() {
        _state.value = ParentStudentsState()
    }
}
