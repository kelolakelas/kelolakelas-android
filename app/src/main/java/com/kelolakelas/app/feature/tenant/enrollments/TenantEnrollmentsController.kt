package com.kelolakelas.app.feature.tenant.enrollments

import com.kelolakelas.app.core.model.BillingTransactionDto
import com.kelolakelas.app.core.model.EnrollmentDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TenantEnrollmentRow(
    val enrollment: EnrollmentDto,
    val latestTransaction: BillingTransactionDto?,
)

data class TenantEnrollmentsState(
    val isLoading: Boolean = false,
    val statusFilter: String = "all",
    val rows: List<TenantEnrollmentRow> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val error: String? = null,
) {
    companion object {
        val STATUS_FILTERS = listOf("all", "pending", "active", "suspended", "completed", "dropped")
    }
}

class TenantEnrollmentsController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(TenantEnrollmentsState())
    val state: StateFlow<TenantEnrollmentsState> = _state.asStateFlow()

    suspend fun load(
        gate: PermissionGate,
        statusFilter: String = _state.value.statusFilter,
        page: Int = 1,
    ) {
        if (!gate.canViewEnrollments) {
            _state.value = TenantEnrollmentsState(error = "Anda tidak memiliki izin melihat pendaftaran.")
            return
        }
        val queryStatus = if (statusFilter == "all") null else statusFilter
        _state.value = _state.value.copy(isLoading = true, error = null, statusFilter = statusFilter)
        runCatching {
            val enrollments = api.listEnrollments(status = queryStatus, page = page, pageSize = 25)
            val txByEnrollment = if (gate.canViewBilling) {
                runCatching { api.listTransactions(page = 1, pageSize = 100).items }
                    .getOrDefault(emptyList())
                    .groupBy { it.enrollmentId }
            } else {
                emptyMap()
            }
            val rows = enrollments.items.map { e ->
                TenantEnrollmentRow(
                    enrollment = e,
                    latestTransaction = txByEnrollment[e.id]?.maxByOrNull { it.updatedAt ?: it.createdAt.orEmpty() },
                )
            }
            rows to enrollments.pagination
        }.onSuccess { (rows, pagination) ->
            _state.value = _state.value.copy(
                isLoading = false,
                rows = if (page <= 1) rows else (_state.value.rows + rows).distinctBy { it.enrollment.id },
                page = pagination.page,
                hasMore = pagination.page < pagination.totalPages,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    fun clear() {
        _state.value = TenantEnrollmentsState()
    }
}
