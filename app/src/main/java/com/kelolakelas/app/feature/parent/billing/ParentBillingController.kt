package com.kelolakelas.app.feature.parent.billing

import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.BillingTransactionDto
import com.kelolakelas.app.core.model.EnrollmentDto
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
}

data class ParentBillingState(
    val isLoading: Boolean = false,
    val items: List<EnrollmentBillingItem> = emptyList(),
    val error: String? = null,
    val lastVerifiedStatus: String? = null,
)

class ParentBillingController(
    private val api: KelolaKelasApiClient,
    private val nowProvider: () -> Instant = { Instant.now() },
) {
    private val _state = MutableStateFlow(ParentBillingState())
    val state: StateFlow<ParentBillingState> = _state.asStateFlow()

    suspend fun loadBilling(studentId: String? = null) {
        _state.value = _state.value.copy(isLoading = true, error = null)
        try {
            val enrollments = api.listEnrollments(studentId = studentId, page = 1, pageSize = 50).items
            val transactions = api.listTransactions(studentId = studentId, page = 1, pageSize = 100).items
            val now = nowProvider()
            _state.value = ParentBillingState(
                isLoading = false,
                items = combine(enrollments, transactions, now),
            )
        } catch (err: Throwable) {
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    /**
     * Never assume payment succeeded from a browser redirect URL; always re-fetch backend status.
     */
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
                _state.value = _state.value.copy(lastVerifiedStatus = message)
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
                loadBilling()
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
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
                // KEL-151 parity: always select the latest transaction by updated_at (fallback created_at).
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
