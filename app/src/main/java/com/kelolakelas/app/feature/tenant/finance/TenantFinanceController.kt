package com.kelolakelas.app.feature.tenant.finance

import com.kelolakelas.app.core.model.BankAccountDto
import com.kelolakelas.app.core.model.CreateBankAccountRequest
import com.kelolakelas.app.core.model.CreateWithdrawalRequest
import com.kelolakelas.app.core.model.LedgerEntryDto
import com.kelolakelas.app.core.model.UpdateBankAccountRequest
import com.kelolakelas.app.core.model.WalletDto
import com.kelolakelas.app.core.model.WithdrawalDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class TenantFinanceState(
    val isLoading: Boolean = false,
    val wallet: WalletDto? = null,
    val ledger: List<LedgerEntryDto> = emptyList(),
    val ledgerPage: Int = 1,
    val hasMoreLedger: Boolean = false,
    val bankAccounts: List<BankAccountDto> = emptyList(),
    val withdrawals: List<WithdrawalDto> = emptyList(),
    val withdrawalsPage: Int = 1,
    val hasMoreWithdrawals: Boolean = false,
    val feedbackMessage: String? = null,
    val error: String? = null,
) {
    val primaryBankAccount: BankAccountDto? get() = bankAccounts.firstOrNull { it.isPrimary }
}

class TenantFinanceController(
    private val api: KelolaKelasApiClient,
    private val idempotencyKeyGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private val _state = MutableStateFlow(TenantFinanceState())
    val state: StateFlow<TenantFinanceState> = _state.asStateFlow()

    suspend fun load(gate: PermissionGate) {
        if (!gate.canViewBilling) {
            _state.value = TenantFinanceState(error = "Anda tidak memiliki izin melihat keuangan.")
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching {
            val wallet = api.getWallet()
            val ledger = api.listLedger(page = 1, pageSize = 20)
            val bankAccounts = if (gate.canWithdrawBilling) api.listBankAccounts() else emptyList()
            val withdrawals = if (gate.canWithdrawBilling) api.listWithdrawals(page = 1, pageSize = 20) else null
            arrayOf(wallet, ledger, bankAccounts, withdrawals)
        }.onSuccess { results ->
            val wallet = results[0] as WalletDto
            @Suppress("UNCHECKED_CAST")
            val ledger = results[1] as com.kelolakelas.app.core.model.PaginatedResponse<LedgerEntryDto>
            @Suppress("UNCHECKED_CAST")
            val bankAccounts = results[2] as List<BankAccountDto>
            @Suppress("UNCHECKED_CAST")
            val withdrawals = results[3] as com.kelolakelas.app.core.model.PaginatedResponse<WithdrawalDto>?
            _state.value = _state.value.copy(
                isLoading = false,
                wallet = wallet,
                ledger = ledger.items,
                ledgerPage = ledger.pagination.page,
                hasMoreLedger = ledger.pagination.page < ledger.pagination.totalPages,
                bankAccounts = bankAccounts,
                withdrawals = withdrawals?.items.orEmpty(),
                withdrawalsPage = withdrawals?.pagination?.page ?: 1,
                hasMoreWithdrawals = withdrawals != null && withdrawals.pagination.page < withdrawals.pagination.totalPages,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun addBankAccount(
        bankCode: String,
        accountNumber: String,
        accountName: String,
        isPrimary: Boolean,
        gate: PermissionGate,
    ): Boolean {
        if (!gate.canWithdrawBilling) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.createBankAccount(
                CreateBankAccountRequest(
                    bankCode = bankCode.trim(),
                    accountNumber = accountNumber.trim(),
                    accountName = accountName.trim(),
                    isPrimary = isPrimary,
                )
            )
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Rekening bank berhasil ditambahkan.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun updateBankAccount(
        id: String,
        bankCode: String,
        accountNumber: String,
        accountName: String,
        gate: PermissionGate,
    ): Boolean {
        if (!gate.canWithdrawBilling) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.updateBankAccount(
                id,
                UpdateBankAccountRequest(
                    bankCode = bankCode.trim().takeIf { it.isNotEmpty() },
                    accountNumber = accountNumber.trim().takeIf { it.isNotEmpty() },
                    accountName = accountName.trim().takeIf { it.isNotEmpty() },
                ),
            )
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Rekening bank berhasil diperbarui.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun setPrimaryBankAccount(id: String, gate: PermissionGate): Boolean {
        if (!gate.canWithdrawBilling) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.setPrimaryBankAccount(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Rekening utama diperbarui.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun deleteBankAccount(id: String, gate: PermissionGate): Boolean {
        if (!gate.canWithdrawBilling) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.deleteBankAccount(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Rekening bank dihapus.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun requestWithdrawal(amount: Long, gate: PermissionGate): Boolean {
        if (!gate.canWithdrawBilling) return false
        val primary = _state.value.primaryBankAccount
        if (primary == null) {
            _state.value = _state.value.copy(error = "Tambahkan dan pilih rekening utama terlebih dahulu.")
            return false
        }
        if (amount < 50_000L) {
            _state.value = _state.value.copy(error = "Nominal penarikan minimal Rp 50.000.")
            return false
        }
        val available = _state.value.wallet?.availableBalance ?: 0L
        if (amount > available) {
            _state.value = _state.value.copy(error = "Saldo tersedia tidak mencukupi.")
            return false
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.createWithdrawal(
                CreateWithdrawalRequest(
                    amount = amount,
                    idempotencyKey = idempotencyKeyGenerator(),
                    bankAccountId = primary.id,
                )
            )
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Pengajuan penarikan dana berhasil dikirim.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun cancelWithdrawal(id: String, gate: PermissionGate): Boolean {
        if (!gate.canWithdrawBilling) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.cancelWithdrawal(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Penarikan dana dibatalkan.")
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
        _state.value = TenantFinanceState()
    }
}
