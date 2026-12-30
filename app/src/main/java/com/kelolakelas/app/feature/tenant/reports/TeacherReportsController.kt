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

data class TeacherReportsState(
    val isLoading: Boolean = false,
    val reports: List<ReportDto> = emptyList(),
    val error: String? = null,
)

class TeacherReportsController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(TeacherReportsState())
    val state: StateFlow<TeacherReportsState> = _state.asStateFlow()

    suspend fun loadReports(gate: PermissionGate) {
        if (!gate.canViewReports) {
            _state.value = TeacherReportsState()
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching { api.listReports(page = 1, pageSize = 50) }
            .onSuccess { page -> _state.value = TeacherReportsState(isLoading = false, reports = page.items) }
            .onFailure { err -> _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err)) }
    }

    suspend fun createReport(request: CreateReportRequest, gate: PermissionGate): Boolean {
        if (!gate.canCreateReports) return false
        return runCatching { api.createReport(request) }.fold(
            onSuccess = {
                loadReports(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun updateReport(id: String, request: UpdateReportRequest, gate: PermissionGate): Boolean {
        if (!gate.canUpdateReports) return false
        return runCatching { api.updateReport(id, request) }.fold(
            onSuccess = {
                loadReports(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun deleteReport(id: String, gate: PermissionGate): Boolean {
        if (!gate.canDeleteReports) return false
        return runCatching { api.deleteReport(id) }.fold(
            onSuccess = {
                loadReports(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clear() {
        _state.value = TeacherReportsState()
    }
}
