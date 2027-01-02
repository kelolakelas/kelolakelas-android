package com.kelolakelas.app.feature.tenant.overview

import com.kelolakelas.app.core.model.SalesSummaryDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.ZoneOffset

data class TenantOverviewState(
    val isLoading: Boolean = false,
    val memberCount: Int? = null,
    val roleCount: Int? = null,
    val pendingInvitationCount: Int? = null,
    val salesSummary: SalesSummaryDto? = null,
    val salesSummaryError: String? = null,
    val error: String? = null,
)

class TenantOverviewController(
    private val api: KelolaKelasApiClient,
    private val todayUtcProvider: () -> LocalDate = { LocalDate.now(ZoneOffset.UTC) },
) {
    private val _state = MutableStateFlow(TenantOverviewState())
    val state: StateFlow<TenantOverviewState> = _state.asStateFlow()

    suspend fun load(gate: PermissionGate) {
        _state.value = _state.value.copy(isLoading = true, error = null, salesSummaryError = null)
        var memberCount: Int? = null
        var roleCount: Int? = null
        var pendingInviteCount: Int? = null
        var salesSummary: SalesSummaryDto? = null
        var salesError: String? = null

        if (gate.canViewMembers) {
            runCatching { api.listMembers(page = 1, pageSize = 1) }
                .onSuccess { memberCount = it.pagination.totalItems }
        }
        if (gate.canViewRoles) {
            runCatching { api.listRoles() }
                .onSuccess { roleCount = it.size }
        }
        if (gate.canInviteMembers) {
            runCatching { api.listInvitations() }
                .onSuccess { list -> pendingInviteCount = list.count { it.status.equals("active", ignoreCase = true) } }
        }
        if (gate.canViewBilling) {
            val today = todayUtcProvider()
            val from = today.minusDays(29).toString()
            val to = today.toString()
            runCatching { api.getSalesSummary(from = from, to = to) }
                .onSuccess { salesSummary = it }
                .onFailure { salesError = ErrorMapper.userMessage(it) }
        }

        _state.value = TenantOverviewState(
            isLoading = false,
            memberCount = memberCount,
            roleCount = roleCount,
            pendingInvitationCount = pendingInviteCount,
            salesSummary = salesSummary,
            salesSummaryError = salesError,
        )
    }

    fun clear() {
        _state.value = TenantOverviewState()
    }
}
