package com.kelolakelas.app.feature.tenant.reports

import com.kelolakelas.app.core.model.CreateReportRequest
import com.kelolakelas.app.core.model.ReportDto
import com.kelolakelas.app.core.model.UpdateReportRequest
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EnrollmentOption(
    val enrollmentId: String,
    val label: String,
)

data class TeacherReportsState(
    val isLoading: Boolean = false,
    val reports: List<ReportDto> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val searchQuery: String = "",
    val dateFrom: String = "",
    val dateTo: String = "",
    val enrollmentOptions: List<EnrollmentOption> = emptyList(),
    val feedbackMessage: String? = null,
    val error: String? = null,
)

class TeacherReportsController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(TeacherReportsState())
    val state: StateFlow<TeacherReportsState> = _state.asStateFlow()

    suspend fun loadReports(
        gate: PermissionGate,
        search: String = _state.value.searchQuery,
        dateFrom: String = _state.value.dateFrom,
        dateTo: String = _state.value.dateTo,
        page: Int = 1,
    ) {
        if (!gate.canViewReports) {
            _state.value = TeacherReportsState()
            return
        }
        _state.value = _state.value.copy(
            isLoading = true,
            error = null,
            searchQuery = search,
            dateFrom = dateFrom,
            dateTo = dateTo,
        )
        runCatching {
            api.listReports(
                search = search.takeIf { it.isNotBlank() },
                dateFrom = dateFrom.takeIf { it.isNotBlank() },
                dateTo = dateTo.takeIf { it.isNotBlank() },
                page = page,
                pageSize = 20,
            )
        }.onSuccess { result ->
            _state.value = _state.value.copy(
                isLoading = false,
                reports = if (page <= 1) result.items else (_state.value.reports + result.items).distinctBy { it.id },
                page = result.pagination.page,
                hasMore = result.pagination.page < result.pagination.totalPages,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    /**
     * On-demand enrollment picker: prefers direct enrollment listing when `enrollment:read`
     * is granted, and falls back to taught-session attendees for tutors.
     */
    suspend fun loadEnrollmentOptions(gate: PermissionGate) {
        val options = mutableListOf<EnrollmentOption>()
        if (gate.canViewEnrollments) {
            runCatching { api.listEnrollments(page = 1, pageSize = 50) }
                .onSuccess { page ->
                    page.items.forEach { e ->
                        val studentName = e.student?.fullName?.takeIf { it.isNotBlank() } ?: e.studentId.take(8)
                        val className = e.classInfo?.name?.takeIf { it.isNotBlank() } ?: e.classId.take(8)
                        options.add(EnrollmentOption(e.id, "$studentName — $className (${e.status})"))
                    }
                }
        }
        if (options.isEmpty() && gate.canViewSessions) {
            runCatching { api.listSessions(mine = true, page = 1, pageSize = 20) }
                .onSuccess { sessionsPage ->
                    val seen = mutableSetOf<String>()
                    sessionsPage.items.take(8).forEach { session ->
                        runCatching { api.listSessionAttendees(session.id) }
                            .onSuccess { attendees ->
                                attendees.forEach { att ->
                                    if (seen.add(att.enrollmentId)) {
                                        val className = session.classInfo?.name.orEmpty()
                                        options.add(EnrollmentOption(att.enrollmentId, "${att.fullName} — $className"))
                                    }
                                }
                            }
                    }
                }
        }
        _state.value = _state.value.copy(enrollmentOptions = options.distinctBy { it.enrollmentId })
    }

    suspend fun createReport(request: CreateReportRequest, gate: PermissionGate): Boolean {
        if (!gate.canCreateReports) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.createReport(request) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Laporan evaluasi berhasil dibuat.")
                loadReports(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun updateReport(id: String, request: UpdateReportRequest, gate: PermissionGate): Boolean {
        if (!gate.canUpdateReports) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.updateReport(id, request) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Laporan evaluasi berhasil diperbarui.")
                loadReports(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun deleteReport(id: String, gate: PermissionGate): Boolean {
        if (!gate.canDeleteReports) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.deleteReport(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Laporan evaluasi berhasil dihapus.")
                loadReports(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clear() {
        _state.value = TeacherReportsState()
    }
}
