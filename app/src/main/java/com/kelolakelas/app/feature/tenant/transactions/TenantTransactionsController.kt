package com.kelolakelas.app.feature.tenant.transactions

import com.kelolakelas.app.core.model.BillingTransactionDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.ZoneOffset

data class TenantTransactionsState(
    val isLoading: Boolean = false,
    val statusFilter: String = "paid",
    val searchQuery: String = "",
    val dateFrom: String = "",
    val dateTo: String = "",
    val transactions: List<BillingTransactionDto> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val feedbackMessage: String? = null,
    val error: String? = null,
) {
    val dateBy: String get() = if (statusFilter == "paid") "paid_at" else "created_at"

    companion object {
        val STATUS_FILTERS = listOf("paid", "pending", "expired", "failed", "cancelled", "refunded", "all")
    }
}

class TenantTransactionsController(
    private val api: KelolaKelasApiClient,
    private val todayUtcProvider: () -> LocalDate = { LocalDate.now(ZoneOffset.UTC) },
) {
    private val _state = MutableStateFlow(TenantTransactionsState())
    val state: StateFlow<TenantTransactionsState> = _state.asStateFlow()

    suspend fun load(
        gate: PermissionGate,
        statusFilter: String = _state.value.statusFilter,
        searchQuery: String = _state.value.searchQuery,
        dateFrom: String = _state.value.dateFrom.ifBlank { todayUtcProvider().minusDays(29).toString() },
        dateTo: String = _state.value.dateTo.ifBlank { todayUtcProvider().toString() },
        page: Int = 1,
    ) {
        if (!gate.canViewBilling) {
            _state.value = TenantTransactionsState(error = "Anda tidak memiliki izin melihat transaksi.")
            return
        }
        val queryStatus = if (statusFilter == "all") null else statusFilter
        val dateBy = if (statusFilter == "paid") "paid_at" else "created_at"
        _state.value = _state.value.copy(
            isLoading = true,
            error = null,
            statusFilter = statusFilter,
            searchQuery = searchQuery,
            dateFrom = dateFrom,
            dateTo = dateTo,
        )
        runCatching {
            api.listTransactions(
                status = queryStatus,
                search = searchQuery.takeIf { it.isNotBlank() },
                dateBy = dateBy,
                dateFrom = dateFrom.takeIf { it.isNotBlank() },
                dateTo = dateTo.takeIf { it.isNotBlank() },
                page = page,
                pageSize = 20,
            )
        }.onSuccess { result ->
            _state.value = _state.value.copy(
                isLoading = false,
                transactions = if (page <= 1) result.items else (_state.value.transactions + result.items).distinctBy { it.id },
                page = result.pagination.page,
                hasMore = result.pagination.page < result.pagination.totalPages,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun refund(
        transactionId: String,
        reason: String,
        transferReference: String,
        gate: PermissionGate,
    ): Boolean {
        if (!gate.canRefundBilling) return false
        if (reason.isBlank() || transferReference.isBlank()) {
            _state.value = _state.value.copy(error = "Alasan dan nomor referensi transfer wajib diisi.")
            return false
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.refundTransaction(transactionId, reason, transferReference) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Refund manual berhasil dicatat.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun exportCsv(gate: PermissionGate): String? {
        if (!gate.canViewBilling) return null
        val cur = _state.value
        val queryStatus = if (cur.statusFilter == "all") null else cur.statusFilter
        _state.value = cur.copy(isLoading = true, error = null)
        return runCatching {
            api.exportTransactionsCsv(
                status = queryStatus,
                search = cur.searchQuery.takeIf { it.isNotBlank() },
                dateBy = cur.dateBy,
                dateFrom = cur.dateFrom.takeIf { it.isNotBlank() },
                dateTo = cur.dateTo.takeIf { it.isNotBlank() },
            )
        }.fold(
            onSuccess = { csv ->
                _state.value = _state.value.copy(isLoading = false, feedbackMessage = "File CSV siap dibagikan.")
                csv
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                null
            },
        )
    }

    fun clear() {
        _state.value = TenantTransactionsState()
    }
}
