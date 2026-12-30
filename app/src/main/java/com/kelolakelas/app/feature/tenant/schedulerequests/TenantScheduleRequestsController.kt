package com.kelolakelas.app.feature.tenant.schedulerequests

import com.kelolakelas.app.core.model.ApproveScheduleRequestPayload
import com.kelolakelas.app.core.model.RejectScheduleRequestPayload
import com.kelolakelas.app.core.model.ScheduleRequestDto
import com.kelolakelas.app.core.model.ScheduleSlotDto
import com.kelolakelas.app.core.network.ApiError
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScheduleRequestsState(
    val isLoading: Boolean = false,
    val requests: List<ScheduleRequestDto> = emptyList(),
    val activeRequest: ScheduleRequestDto? = null,
    val selectedSlotIndexes: Set<Int> = emptySet(),
    val sendingPaymentLinkIds: Set<String> = emptySet(),
    val feedbackMessage: String? = null,
    val error: String? = null,
) {
    val pendingCount: Int
        get() = requests.count { it.status.equals("pending", ignoreCase = true) }

    val pendingBadgeText: String?
        get() = formatBadgeCount(pendingCount)

    val isSingleChoiceMode: Boolean
        get() = activeRequest?.privateSlotLimit == 1

    val canSubmitApproval: Boolean
        get() {
            val req = activeRequest ?: return false
            if (!req.status.equals("pending", ignoreCase = true)) return false
            val limit = req.privateSlotLimit
            if (selectedSlotIndexes.isEmpty()) return false
            return limit == null || selectedSlotIndexes.size <= limit
        }

    companion object {
        // KEL-218 parity: cap pending badge at 99+.
        fun formatBadgeCount(count: Int): String? = when {
            count <= 0 -> null
            count > 99 -> "99+"
            else -> count.toString()
        }
    }
}

class TenantScheduleRequestsController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(ScheduleRequestsState())
    val state: StateFlow<ScheduleRequestsState> = _state.asStateFlow()

    suspend fun loadRequests(gate: PermissionGate) {
        if (!gate.canViewScheduleRequests) {
            _state.value = ScheduleRequestsState()
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching { api.listScheduleRequests() }
            .onSuccess { list -> _state.value = _state.value.copy(isLoading = false, requests = list) }
            .onFailure { err -> _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err)) }
    }

    fun openRequest(request: ScheduleRequestDto) {
        _state.value = _state.value.copy(
            activeRequest = request,
            selectedSlotIndexes = emptySet(),
            feedbackMessage = null,
            error = null,
        )
    }

    /**
     * KEL-229 / KEL-230 subset selection:
     * - N == 1 behaves as radio selection (single choice).
     * - N > 1 behaves as multi-select capped at N.
     */
    fun toggleSlotSelection(index: Int) {
        val req = _state.value.activeRequest ?: return
        if (index !in req.slots.indices) return
        val limit = req.privateSlotLimit
        val current = _state.value.selectedSlotIndexes

        val next = when {
            limit == 1 -> setOf(index)
            index in current -> current - index
            limit == null || current.size < limit -> current + index
            else -> current
        }
        _state.value = _state.value.copy(selectedSlotIndexes = next)
    }

    suspend fun approveActiveRequest(gate: PermissionGate): Boolean {
        if (!gate.canDecideScheduleRequests) return false
        val req = _state.value.activeRequest ?: return false
        if (!_state.value.canSubmitApproval) {
            _state.value = _state.value.copy(error = "Pilih slot jadwal yang valid sesuai batas kelas privat.")
            return false
        }
        val payload = ApproveScheduleRequestPayload(
            selectedSlotIndexes = _state.value.selectedSlotIndexes.sorted(),
            proposalSnapshot = req.slots,
            expectedPrivateSlotLimit = req.privateSlotLimit,
        )
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.approveScheduleRequest(req.id, payload) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(isLoading = false, feedbackMessage = "Permintaan jadwal berhasil disetujui.")
                loadRequests(gate)
                true
            },
            onFailure = { err ->
                if (err is ApiError.Conflict) {
                    // KEL-230 stale/conflict recovery: reload the authoritative request state.
                    runCatching { api.getScheduleRequest(req.id) }
                        .onSuccess { fresh ->
                            _state.value = _state.value.copy(
                                isLoading = false,
                                activeRequest = fresh,
                                selectedSlotIndexes = emptySet(),
                                error = "Usulan atau batas slot berubah. Data terbaru telah dimuat ulang.",
                            )
                        }
                        .onFailure {
                            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                        }
                } else {
                    _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                }
                false
            },
        )
    }

    suspend fun rejectActiveRequest(
        reason: String?,
        recommendedSlots: List<ScheduleSlotDto>?,
        gate: PermissionGate,
    ): Boolean {
        if (!gate.canDecideScheduleRequests) return false
        val req = _state.value.activeRequest ?: return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.rejectScheduleRequest(
                req.id,
                RejectScheduleRequestPayload(
                    reason = reason?.trim()?.takeIf { it.isNotEmpty() },
                    recommendedSlots = recommendedSlots?.takeIf { it.isNotEmpty() },
                ),
            )
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(isLoading = false, feedbackMessage = "Permintaan jadwal telah ditolak.")
                loadRequests(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    /**
     * Guards against double-tap while the payment-link request is in flight.
     */
    suspend fun sendPaymentLink(requestId: String, gate: PermissionGate): Boolean {
        if (!gate.canSendPaymentLink) return false
        if (requestId in _state.value.sendingPaymentLinkIds) return false

        _state.value = _state.value.copy(
            sendingPaymentLinkIds = _state.value.sendingPaymentLinkIds + requestId,
            error = null,
        )
        return try {
            api.sendScheduleRequestPaymentLink(requestId)
            _state.value = _state.value.copy(feedbackMessage = "Tautan pembayaran berhasil dikirim ke chat.")
            true
        } catch (err: Throwable) {
            _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
            false
        } finally {
            _state.value = _state.value.copy(
                sendingPaymentLinkIds = _state.value.sendingPaymentLinkIds - requestId,
            )
        }
    }

    fun clear() {
        _state.value = ScheduleRequestsState()
    }
}
