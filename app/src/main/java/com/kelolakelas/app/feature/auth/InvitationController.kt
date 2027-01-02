package com.kelolakelas.app.feature.auth

import com.kelolakelas.app.core.model.InvitationAcceptResponse
import com.kelolakelas.app.core.model.InvitationRegisterRequest
import com.kelolakelas.app.core.model.InvitationVerifyDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class InvitationState(
    val isLoading: Boolean = false,
    val token: String = "",
    val invitation: InvitationVerifyDto? = null,
    val acceptedResult: InvitationAcceptResponse? = null,
    val registeredSuccess: Boolean = false,
    val feedbackMessage: String? = null,
    val error: String? = null,
)

class InvitationController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(InvitationState())
    val state: StateFlow<InvitationState> = _state.asStateFlow()

    suspend fun verify(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            _state.value = InvitationState(error = "Token undangan tidak valid.")
            return
        }
        _state.value = InvitationState(isLoading = true, token = trimmed)
        runCatching { api.verifyInvitation(trimmed) }
            .onSuccess { info ->
                _state.value = _state.value.copy(isLoading = false, invitation = info)
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
            }
    }

    suspend fun registerNewAccount(firstName: String, lastName: String, password: String): Boolean {
        val token = _state.value.token
        if (token.isEmpty()) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.registerWithInvitation(
                InvitationRegisterRequest(
                    token = token,
                    firstName = firstName.trim(),
                    lastName = lastName.trim(),
                    password = password,
                )
            )
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(
                    isLoading = false,
                    registeredSuccess = true,
                    feedbackMessage = "Akun berhasil dibuat dan undangan diterima. Silakan masuk.",
                )
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun acceptExistingAccount(): InvitationAcceptResponse? {
        val token = _state.value.token
        if (token.isEmpty()) return null
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.acceptInvitation(token) }.fold(
            onSuccess = { result ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    acceptedResult = result,
                    feedbackMessage = "Undangan berhasil diterima.",
                )
                result
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                null
            },
        )
    }

    fun clear() {
        _state.value = InvitationState()
    }
}
