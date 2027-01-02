package com.kelolakelas.app.feature.parent.billing

import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.BillingTransactionDto
import com.kelolakelas.app.core.model.EnrollmentCheckoutResponse
import com.kelolakelas.app.core.model.EnrollmentDto
import com.kelolakelas.app.core.model.ScheduleRequestDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

data class EnrollmentBillingItem(
    val enrollment: EnrollmentDto,
    val latestTransaction: BillingTransactionDto?,
    val isRenewal: Boolean,
    val isInstructionActive: Boolean,
) {
    val label: String
        get() = if (isRenewal) "Tagihan perpanjangan" else "Tagihan pendaftaran"

    val hasNativeVa: Boolean
        get() = isInstructionActive && !latestTransaction?.vaNumber.isNullOrBlank()

    val hasNativeQris: Boolean
        get() = isInstructionActive && !latestTransaction?.qrString.isNullOrBlank()

    val hasHostedCardCheckout: Boolean
        get() = isInstructionActive &&
            latestTransaction?.paymentMethod.equals("VC", ignoreCase = true) &&
            !latestTransaction?.checkoutSessionUrl.isNullOrBlank()

    val canReview: Boolean
        get() = enrollment.status.lowercase() in setOf("active", "completed")
}

data class ParentBillingState(
    val isLoading: Boolean = false,
    val items: List<EnrollmentBillingItem> = emptyList(),
    val scheduleRequests: List<ScheduleRequestDto> = emptyList(),
    val activeStudentId: String? = null,
    val error: String? = null,
    val lastVerifiedStatus: String? = null,
    val feedbackMessage: String? = null,
)

class ParentBillingController(
    private val api: KelolaKelasApiClient,
    private val nowProvider: () -> Instant = { Instant.now() },
) {
    private val _state = MutableStateFlow(ParentBillingState())
    val state: StateFlow<ParentBillingState> = _state.asStateFlow()

    suspend fun loadBilling(studentId: String? = _state.value.activeStudentId) {
        _state.value = _state.value.copy(isLoading = true, error = null, activeStudentId = studentId)
        try {
            val enrollments = api.listEnrollments(studentId = studentId, page = 1, pageSize = 50).items
            val transactions = api.listTransactions(studentId = studentId, page = 1, pageSize = 100).items
            val requests = runCatching { api.listScheduleRequests() }.getOrDefault(emptyList())
            val filteredRequests = if (studentId.isNullOrBlank()) requests else requests.filter { it.studentId == studentId }
            val now = nowProvider()
            _state.value = _state.value.copy(
                isLoading = false,
                items = combine(enrollments, transactions, now),
                scheduleRequests = filteredRequests,
                activeStudentId = studentId,
            )
        } catch (err: Throwable) {
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun refreshTransactionStatus(transactionId: String): BillingTransactionDto? {
        return runCatching { api.getTransaction(transactionId) }
            .onSuccess { tx ->
                val message = when (tx.status.lowercase()) {
                    "paid" -> "Pembayaran berhasil dikonfirmasi."
                    "pending" -> "Menunggu konfirmasi pembayaran."
                    "expired" -> "Tagihan telah kedaluwarsa."
                    "failed" -> "Pembayaran gagal."
                    "cancelled" -> "Tagihan dibatalkan."
                    else -> "Status terbaru: ${tx.status}"
                }
                val now = nowProvider()
                val updatedItems = _state.value.items.map { item ->
                    if (item.latestTransaction?.id == tx.id) {
                        item.copy(
                            latestTransaction = tx,
                            isInstructionActive = isInstructionActive(tx, now),
                        )
                    } else {
                        item
                    }
                }
                _state.value = _state.value.copy(items = updatedItems, lastVerifiedStatus = message)
            }
            .onFailure { err ->
                _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
            }
            .getOrNull()
    }

    suspend fun cancelPendingEnrollment(enrollmentId: String): Boolean {
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.cancelEnrollment(enrollmentId) }.fold(
            onSuccess = {
                loadBilling(_state.value.activeStudentId)
                _state.value = _state.value.copy(feedbackMessage = "Pendaftaran tertunda berhasil dibatalkan.")
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun submitReview(enrollmentId: String, rating: Int, comment: String): Boolean {
        if (rating !in 1..5) {
            _state.value = _state.value.copy(error = "Rating harus antara 1 hingga 5 bintang.")
            return false
        }
        val trimmed = comment.trim()
        if (trimmed.codePointCount(0, trimmed.length) > 2000) {
            _state.value = _state.value.copy(error = "Ulasan maksimal 2000 karakter.")
            return false
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.submitEnrollmentReview(enrollmentId, rating, trimmed) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(isLoading = false, feedbackMessage = "Ulasan kelas berhasil disimpan.")
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun cancelScheduleRequest(requestId: String): Boolean {
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.cancelScheduleRequest(requestId) }.fold(
            onSuccess = {
                loadBilling(_state.value.activeStudentId)
                _state.value = _state.value.copy(feedbackMessage = "Pengajuan jadwal privat berhasil dibatalkan.")
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun acceptRecommendation(requestId: String): EnrollmentCheckoutResponse? {
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.acceptScheduleRecommendation(requestId) }.fold(
            onSuccess = { checkout ->
                loadBilling(_state.value.activeStudentId)
                _state.value = _state.value.copy(feedbackMessage = "Rekomendasi jadwal diterima. Lanjutkan pembayaran.")
                checkout
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                null
            },
        )
    }

    suspend fun declineRecommendation(requestId: String): Boolean {
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.declineScheduleRecommendation(requestId) }.fold(
            onSuccess = {
                loadBilling(_state.value.activeStudentId)
                _state.value = _state.value.copy(feedbackMessage = "Rekomendasi jadwal ditolak.")
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clearMessages() {
        _state.value = _state.value.copy(error = null, feedbackMessage = null, lastVerifiedStatus = null)
    }

    fun clear() {
        _state.value = ParentBillingState()
    }

    companion object {
        fun isInstructionActive(tx: BillingTransactionDto?, now: Instant): Boolean {
            if (tx == null) return false
            if (!tx.status.equals("pending", ignoreCase = true)) return false
            val expiresRaw = tx.invoiceExpiresAt ?: return true
            val expiresAt = KelolaKelasFormatters.parseRfc3339(expiresRaw) ?: return false
            return expiresAt.isAfter(now)
        }

        fun combine(
            enrollments: List<EnrollmentDto>,
            transactions: List<BillingTransactionDto>,
            now: Instant,
        ): List<EnrollmentBillingItem> {
            val grouped = transactions.groupBy { it.enrollmentId }
            return enrollments.map { enrollment ->
                val txs = grouped[enrollment.id].orEmpty()
                val latest = txs.maxByOrNull { tx ->
                    val ts = tx.updatedAt ?: tx.createdAt
                    ts?.let { KelolaKelasFormatters.parseRfc3339(it) } ?: Instant.EPOCH
                }
                val isRenewal = txs.size > 1 || enrollment.status in setOf("active", "suspended")
                EnrollmentBillingItem(
                    enrollment = enrollment,
                    latestTransaction = latest,
                    isRenewal = isRenewal,
                    isInstructionActive = isInstructionActive(latest, now),
                )
            }
        }
    }
}
