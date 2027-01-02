package com.kelolakelas.app.feature.parent.progress

import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.AttendanceDto
import com.kelolakelas.app.core.model.ReportDto
import com.kelolakelas.app.core.model.SessionDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

data class AttendanceSummary(
    val present: Int = 0,
    val late: Int = 0,
    val excused: Int = 0,
    val absent: Int = 0,
) {
    val total: Int get() = present + late + excused + absent
}

data class ParentProgressState(
    val isLoading: Boolean = false,
    val activeStudentId: String? = null,
    val sessions: List<SessionDto> = emptyList(),
    val sessionsPage: Int = 1,
    val attendances: List<AttendanceDto> = emptyList(),
    val attendanceSummary: AttendanceSummary = AttendanceSummary(),
    val reports: List<ReportDto> = emptyList(),
    val reportsPage: Int = 1,
    val activeReportDetail: ReportDto? = null,
    val hasMoreSessions: Boolean = false,
    val hasMoreReports: Boolean = false,
    val error: String? = null,
)

class ParentProgressController(
    private val api: KelolaKelasApiClient,
    private val todayWibProvider: () -> LocalDate = { LocalDate.now(KelolaKelasFormatters.wibZone) },
) {
    private val _state = MutableStateFlow(ParentProgressState())
    val state: StateFlow<ParentProgressState> = _state.asStateFlow()

    suspend fun loadProgress(studentId: String, page: Int = 1) {
        val today = todayWibProvider()
        val from = today.toString()
        val to = today.plusDays(13).toString()

        _state.value = _state.value.copy(isLoading = true, error = null, activeStudentId = studentId)
        try {
            val sessionsPage = api.listSessions(from = from, to = to, studentId = studentId, page = page, pageSize = 50)
            val attendancePage = api.listAttendance(studentId = studentId, page = 1, pageSize = 100)
            val reportsPage = api.listReports(studentId = studentId, page = page, pageSize = 50)

            _state.value = _state.value.copy(
                isLoading = false,
                activeStudentId = studentId,
                sessions = sessionsPage.items,
                sessionsPage = sessionsPage.pagination.page,
                attendances = attendancePage.items,
                attendanceSummary = summarizeAttendance(attendancePage.items),
                reports = reportsPage.items,
                reportsPage = reportsPage.pagination.page,
                hasMoreSessions = sessionsPage.pagination.page < sessionsPage.pagination.totalPages,
                hasMoreReports = reportsPage.pagination.page < reportsPage.pagination.totalPages,
            )
        } catch (err: Throwable) {
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun loadMoreSessions() {
        val studentId = _state.value.activeStudentId ?: return
        if (!_state.value.hasMoreSessions || _state.value.isLoading) return
        val today = todayWibProvider()
        val nextPage = _state.value.sessionsPage + 1
        runCatching {
            api.listSessions(
                from = today.toString(),
                to = today.plusDays(13).toString(),
                studentId = studentId,
                page = nextPage,
                pageSize = 50,
            )
        }.onSuccess { page ->
            _state.value = _state.value.copy(
                sessions = (_state.value.sessions + page.items).distinctBy { it.id },
                sessionsPage = page.pagination.page,
                hasMoreSessions = page.pagination.page < page.pagination.totalPages,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun loadMoreReports() {
        val studentId = _state.value.activeStudentId ?: return
        if (!_state.value.hasMoreReports || _state.value.isLoading) return
        val nextPage = _state.value.reportsPage + 1
        runCatching {
            api.listReports(studentId = studentId, page = nextPage, pageSize = 50)
        }.onSuccess { page ->
            _state.value = _state.value.copy(
                reports = (_state.value.reports + page.items).distinctBy { it.id },
                reportsPage = page.pagination.page,
                hasMoreReports = page.pagination.page < page.pagination.totalPages,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun openReportDetail(reportId: String) {
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching { api.getReport(reportId) }
            .onSuccess { report ->
                _state.value = _state.value.copy(isLoading = false, activeReportDetail = report)
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
            }
    }

    fun closeReportDetail() {
        _state.value = _state.value.copy(activeReportDetail = null)
    }

    fun clear() {
        _state.value = ParentProgressState()
    }

    companion object {
        fun summarizeAttendance(items: List<AttendanceDto>): AttendanceSummary {
            var present = 0
            var late = 0
            var excused = 0
            var absent = 0
            items.forEach { item ->
                when (item.status.lowercase()) {
                    "present" -> present += 1
                    "late" -> late += 1
                    "excused" -> excused += 1
                    "absent" -> absent += 1
                }
            }
            return AttendanceSummary(present = present, late = late, excused = excused, absent = absent)
        }
    }
}
