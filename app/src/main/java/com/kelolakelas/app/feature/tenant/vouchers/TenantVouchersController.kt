package com.kelolakelas.app.feature.tenant.vouchers

import com.kelolakelas.app.core.model.CreateVoucherRequest
import com.kelolakelas.app.core.model.UpdateVoucherRequest
import com.kelolakelas.app.core.model.VoucherDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TenantVouchersState(
    val isLoading: Boolean = false,
    val vouchers: List<VoucherDto> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = false,
    val feedbackMessage: String? = null,
    val error: String? = null,
)

class TenantVouchersController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(TenantVouchersState())
    val state: StateFlow<TenantVouchersState> = _state.asStateFlow()

    suspend fun load(gate: PermissionGate, page: Int = 1) {
        if (!gate.canViewVouchers) {
            _state.value = TenantVouchersState(error = "Anda tidak memiliki izin melihat voucher.")
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching { api.listVouchers(page = page, pageSize = 20) }
            .onSuccess { result ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    vouchers = if (page <= 1) result.items else (_state.value.vouchers + result.items).distinctBy { it.id },
                    page = result.pagination.page,
                    hasMore = result.pagination.page < result.pagination.totalPages,
                )
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
            }
    }

    suspend fun create(request: CreateVoucherRequest, gate: PermissionGate): Boolean {
        if (!gate.canCreateVouchers) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.createVoucher(request) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Voucher berhasil dibuat.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun update(id: String, request: UpdateVoucherRequest, gate: PermissionGate): Boolean {
        if (!gate.canUpdateVouchers) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.updateVoucher(id, request) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Voucher berhasil diperbarui.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun delete(id: String, gate: PermissionGate): Boolean {
        if (!gate.canDeleteVouchers) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.deleteVoucher(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Voucher berhasil dihapus.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clear() {
        _state.value = TenantVouchersState()
    }
}
