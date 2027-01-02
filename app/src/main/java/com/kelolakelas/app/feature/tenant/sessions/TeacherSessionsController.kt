package com.kelolakelas.app.feature.tenant.sessions

import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.BulkAttendanceItem
import com.kelolakelas.app.core.model.BulkAttendanceRequest
import com.kelolakelas.app.core.model.RescheduleSessionRequest
import com.kelolakelas.app.core.model.SessionAttendeeDto
import com.kelolakelas.app.core.model.SessionDto
import com.kelolakelas.app.core.model.TutorOptionDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

enum class SessionDateRangeFilter(val label: String) {
    ALL("Semua"),
    TODAY("Hari Ini"),
    WEEK("7 Hari"),
}

data class TeacherSessionsState(
    val isLoading: Boolean = false,
    val sessions: List<SessionDto> = emptyList(),
    val dateFilter: SessionDateRangeFilter = SessionDateRangeFilter.ALL,
    val activeSession: SessionDto? = null,
    val attendees: List<SessionAttendeeDto> = emptyList(),
    val draftStatuses: Map<String, String> = emptyMap(),
    val tutors: List<TutorOptionDto> = emptyList(),
    val feedbackMessage: String? = null,
    val error: String? = null,
)

class TeacherSessionsController(
    private val api: KelolaKelasApiClient,
    private val todayWibProvider: () -> LocalDate = { LocalDate.now(KelolaKelasFormatters.wibZone) },
) {
    private val _state = MutableStateFlow(TeacherSessionsState())
    val state: StateFlow<TeacherSessionsState> = _state.asStateFlow()

    suspend fun loadMySessions(
        gate: PermissionGate,
        dateFilter: SessionDateRangeFilter = _state.value.dateFilter,
    ) {
        if (!gate.canViewSessions) {
            _state.value = TeacherSessionsState(error = "Anda tidak memiliki izin melihat jadwal sesi.")
            return
        }
        val today = todayWibProvider()
        val (from, to) = when (dateFilter) {
            SessionDateRangeFilter.ALL -> null to null
            SessionDateRangeFilter.TODAY -> today.toString() to today.toString()
            SessionDateRangeFilter.WEEK -> today.toString() to today.plusDays(6).toString()
        }
        _state.value = _state.value.copy(isLoading = true, error = null, dateFilter = dateFilter)
        runCatching { api.listSessions(from = from, to = to, mine = true, page = 1, pageSize = 50) }
            .onSuccess { page ->
                _state.value = _state.value.copy(isLoading = false, sessions = page.items)
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
            }
    }

    suspend fun openSession(session: SessionDto, gate: PermissionGate) {
        _state.value = _state.value.copy(
            isLoading = true,
            activeSession = session,
            attendees = emptyList(),
            draftStatuses = emptyMap(),
            feedbackMessage = null,
            error = null,
        )
        runCatching { api.listSessionAttendees(session.id) }
            .onSuccess { attendees ->
                val initialDraft = attendees.associate { it.enrollmentId to (it.attendanceStatus ?: "present") }
                _state.value = _state.value.copy(
                    isLoading = false,
                    attendees = attendees,
                    draftStatuses = initialDraft,
                )
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
            }
        if (gate.canRescheduleOrSubstitute && _state.value.tutors.isEmpty()) {
            runCatching { api.listTutors() }
                .onSuccess { page -> _state.value = _state.value.copy(tutors = page.items) }
        }
    }

    fun closeSession() {
        _state.value = _state.value.copy(
            activeSession = null,
            attendees = emptyList(),
            draftStatuses = emptyMap(),
            feedbackMessage = null,
            error = null,
        )
    }

    fun setDraftStatus(enrollmentId: String, status: String) {
        if (status !in VALID_STATUSES) return
        _state.value = _state.value.copy(draftStatuses = _state.value.draftStatuses + (enrollmentId to status))
    }

    fun markAllPresent() {
        val allPresent = _state.value.attendees.associate { it.enrollmentId to "present" }
        _state.value = _state.value.copy(draftStatuses = allPresent)
    }

    suspend fun submitBulkAttendance(gate: PermissionGate): Boolean {
        if (!gate.canRecordAttendance) {
            _state.value = _state.value.copy(error = "Anda tidak memiliki izin mencatat absensi.")
            return false
        }
        val session = _state.value.activeSession ?: return false
        val items = _state.value.draftStatuses.entries.map { BulkAttendanceItem(it.key, it.value) }
        if (items.isEmpty()) return false

        _state.value = _state.value.copy(isLoading = true, error = null, feedbackMessage = null)
        return runCatching {
            api.submitBulkAttendance(BulkAttendanceRequest(sessionId = session.id, items = items))
        }.fold(
            onSuccess = { response ->
                val recorded = response.attendances.size
                _state.value = _state.value.copy(
                    isLoading = false,
                    feedbackMessage = "Absensi tersimpan: $recorded/${items.size} siswa.",
                )
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = ErrorMapper.userMessage(err),
                )
                false
            },
        )
    }

    suspend fun reschedule(session: SessionDto, request: RescheduleSessionRequest, gate: PermissionGate): Boolean {
        if (!gate.canEditSession(session)) {
            _state.value = _state.value.copy(error = "Aksi reschedule tidak tersedia untuk sesi atau izin Anda.")
            return false
        }
        _state.value = _state.value.copy(isLoading = true, error = null, feedbackMessage = null)
        return runCatching { api.rescheduleSession(session.id, request) }.fold(
            onSuccess = { updated ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    activeSession = updated,
                    feedbackMessage = "Jadwal sesi berhasil diperbarui.",
                )
                loadMySessions(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun assignSubstitute(session: SessionDto, tutorId: String, gate: PermissionGate): Boolean {
        if (!gate.canEditSession(session)) {
            _state.value = _state.value.copy(error = "Aksi guru pengganti membutuhkan izin schedule:update dan member:read.")
            return false
        }
        _state.value = _state.value.copy(isLoading = true, error = null, feedbackMessage = null)
        return runCatching { api.assignSubstituteTutor(session.id, tutorId) }.fold(
            onSuccess = { updated ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    activeSession = updated,
                    feedbackMessage = "Guru pengganti berhasil diperbarui.",
                )
                loadMySessions(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clear() {
        _state.value = TeacherSessionsState()
    }

    companion object {
        val VALID_STATUSES = setOf("present", "late", "excused", "absent")
    }
}
