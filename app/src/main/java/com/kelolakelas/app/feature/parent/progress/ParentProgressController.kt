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
    val sessions: List<SessionDto> = emptyList(),
    val attendances: List<AttendanceDto> = emptyList(),
    val attendanceSummary: AttendanceSummary = AttendanceSummary(),
    val reports: List<ReportDto> = emptyList(),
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

        _state.value = _state.value.copy(isLoading = true, error = null)
        try {
            val sessionsPage = api.listSessions(from = from, to = to, studentId = studentId, page = page, pageSize = 50)
            val attendancePage = api.listAttendance(studentId = studentId, page = 1, pageSize = 100)
            val reportsPage = api.listReports(studentId = studentId, page = page, pageSize = 50)

            _state.value = ParentProgressState(
                isLoading = false,
                sessions = sessionsPage.items,
                attendances = attendancePage.items,
                attendanceSummary = summarizeAttendance(attendancePage.items),
                reports = reportsPage.items,
                hasMoreSessions = sessionsPage.pagination.page < sessionsPage.pagination.totalPages,
                hasMoreReports = reportsPage.pagination.page < reportsPage.pagination.totalPages,
            )
        } catch (err: Throwable) {
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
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
