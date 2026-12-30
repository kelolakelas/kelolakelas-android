package com.kelolakelas.app.core.auth

import com.kelolakelas.app.core.deeplink.DeepLinkRouter
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.RegisterRequest
import com.kelolakelas.app.core.model.RegisterTenantRequest
import com.kelolakelas.app.core.model.TenantMembershipChoice
import com.kelolakelas.app.core.network.ApiError
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.core.push.ApiPushTokenAdapter
import com.kelolakelas.app.core.push.PushRegistrationManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class SessionUiState {
    data object Booting : SessionUiState()
    data class Unauthenticated(val message: String? = null) : SessionUiState()
    data class BootstrapError(val message: String) : SessionUiState()
    data class Parent(val user: AuthMeResponse) : SessionUiState()
    data class TenantOps(
        val user: AuthMeResponse,
        val memberships: List<TenantMembershipChoice>,
        val activeMembership: OwnMembershipResponse?,
        val membershipError: String?,
    ) : SessionUiState()
    data class NoActiveMemberships(val user: AuthMeResponse) : SessionUiState()
}

class SessionManager(
    val apiClient: KelolaKelasApiClient,
    val pushManager: PushRegistrationManager = PushRegistrationManager(
        api = ApiPushTokenAdapter(apiClient),
        appVersion = apiClient.config.appVersion,
    ),
    val deepLinkRouter: DeepLinkRouter = DeepLinkRouter(),
) {
    val tokenStore: TokenStore = apiClient.tokenStore

    private val _state = MutableStateFlow<SessionUiState>(SessionUiState.Booting)
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val tenantTeardownHandlers = mutableListOf<() -> Unit>()

    init {
        apiClient.refreshCoordinator.onSessionExpired = {
            handleSessionExpired()
        }
    }

    fun registerTenantTeardown(handler: () -> Unit) {
        tenantTeardownHandlers.add(handler)
    }

    fun isAuthenticated(): Boolean = when (_state.value) {
        is SessionUiState.Parent,
        is SessionUiState.TenantOps,
        is SessionUiState.NoActiveMemberships,
        -> true
        else -> false
    }

    suspend fun bootstrap() {
        if (tokenStore.load() == null) {
            _state.value = SessionUiState.Unauthenticated(null)
            return
        }
        _state.value = SessionUiState.Booting
        try {
            val me = apiClient.fetchMe()
            finishBootstrap(me)
        } catch (error: ApiError) {
            if (error.isAuthFailure) {
                handleSessionExpired()
            } else {
                // Network/5xx must NOT wipe encrypted Keystore tokens.
                _state.value = SessionUiState.BootstrapError(ErrorMapper.userMessage(error))
            }
        }
    }

    suspend fun login(email: String, password: String) {
        _isBusy.value = true
        _bannerMessage.value = null
        try {
            val response = apiClient.login(email, password)
            tokenStore.save(
                StoredTokens(
                    accessToken = response.token,
                    refreshToken = response.refreshToken,
                    sessionId = response.sessionId,
                    accessExpiresAt = response.accessExpiresAt,
                    refreshExpiresAt = response.refreshExpiresAt,
                )
            )
            val me = apiClient.fetchMe()
            finishBootstrap(me)
        } catch (error: Throwable) {
            _bannerMessage.value = ErrorMapper.userMessage(error)
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun registerParent(
        email: String,
        password: String,
        firstName: String,
        lastName: String,
        phone: String?,
    ): Boolean {
        _isBusy.value = true
        _bannerMessage.value = null
        return try {
            apiClient.register(
                RegisterRequest(
                    email = email.trim(),
                    password = password,
                    firstName = firstName.trim(),
                    lastName = lastName.trim(),
                    phone = phone?.trim()?.takeIf { it.isNotEmpty() },
                    isParent = true,
                )
            )
            _bannerMessage.value = "Akun berhasil dibuat. Silakan masuk."
            true
        } catch (error: Throwable) {
            _bannerMessage.value = ErrorMapper.userMessage(error)
            false
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun registerTenant(payload: RegisterTenantRequest): Boolean {
        _isBusy.value = true
        _bannerMessage.value = null
        return try {
            val response = apiClient.registerTenant(payload)
            if (!response.refreshToken.isNullOrEmpty()) {
                tokenStore.save(
                    StoredTokens(
                        accessToken = response.token,
                        refreshToken = response.refreshToken,
                        sessionId = response.sessionId,
                        accessExpiresAt = response.accessExpiresAt,
                        refreshExpiresAt = response.refreshExpiresAt,
                    )
                )
                val me = apiClient.fetchMe()
                finishBootstrap(me)
            } else {
                _bannerMessage.value = "Organisasi berhasil dibuat. Silakan masuk."
            }
            true
        } catch (error: Throwable) {
            _bannerMessage.value = ErrorMapper.userMessage(error)
            false
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun requestPasswordReset(email: String): Boolean {
        _isBusy.value = true
        _bannerMessage.value = null
        return try {
            apiClient.requestPasswordReset(email)
            _bannerMessage.value = "Jika email terdaftar, tautan reset kata sandi telah dikirim."
            true
        } catch (error: Throwable) {
            _bannerMessage.value = ErrorMapper.userMessage(error)
            false
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun confirmPasswordReset(token: String, password: String): Boolean {
        _isBusy.value = true
        _bannerMessage.value = null
        return try {
            apiClient.confirmPasswordReset(token, password)
            apiClient.refreshCoordinator.invalidateForLogout()
            runTenantTeardown()
            deepLinkRouter.clearActiveRoute()
            _state.value = SessionUiState.Unauthenticated("Kata sandi berhasil diperbarui. Silakan masuk kembali.")
            true
        } catch (error: Throwable) {
            _bannerMessage.value = ErrorMapper.userMessage(error)
            false
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun switchTenant(tenantId: String) {
        _isBusy.value = true
        _bannerMessage.value = null
        try {
            val switched = apiClient.switchTenant(tenantId)
            val existing = tokenStore.load() ?: run {
                handleSessionExpired()
                return
            }
            // Teardown all old tenant state/caches/sockets BEFORE exposing the new tenant context.
            runTenantTeardown()
            tokenStore.save(
                existing.updatingAccessToken(
                    newAccessToken = switched.token,
                    sessionId = switched.sessionId,
                    accessExpiresAt = switched.accessExpiresAt,
                )
            )
            val me = apiClient.fetchMe()
            finishBootstrap(me)
        } catch (error: Throwable) {
            _bannerMessage.value = ErrorMapper.userMessage(error)
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun retryMembershipLoad() {
        val current = _state.value
        if (current is SessionUiState.TenantOps) {
            loadTenantShell(current.user)
        } else {
            bootstrap()
        }
    }

    suspend fun logout(allDevices: Boolean = false) {
        _isBusy.value = true
        try {
            pushManager.unregisterBeforeLogout()
            runCatching { apiClient.logout(allDevices) }
            apiClient.refreshCoordinator.invalidateForLogout()
            runTenantTeardown()
            deepLinkRouter.clearAll()
            _state.value = SessionUiState.Unauthenticated(null)
        } finally {
            _isBusy.value = false
        }
    }

    private suspend fun handleSessionExpired() {
        apiClient.refreshCoordinator.invalidateForLogout()
        runTenantTeardown()
        deepLinkRouter.clearAll()
        _state.value = SessionUiState.Unauthenticated(ErrorMapper.userMessage(ApiError.SessionExpired))
    }

    private suspend fun finishBootstrap(me: AuthMeResponse) {
        if (me.isParent) {
            // Parents never call /auth/memberships or /members/me/membership (those return 403).
            _state.value = SessionUiState.Parent(me)
        } else {
            loadTenantShell(me)
        }
        deepLinkRouter.consumePendingRouteIfAuthenticated()
        pushManager.syncIfPossible()
    }

    private suspend fun loadTenantShell(me: AuthMeResponse) {
        var memberships: List<TenantMembershipChoice> = emptyList()
        var activeMembership: OwnMembershipResponse? = null
        var membershipError: String? = null

        try {
            memberships = apiClient.fetchMemberships()
        } catch (error: ApiError) {
            if (error.isAuthFailure) {
                handleSessionExpired()
                return
            }
            membershipError = ErrorMapper.userMessage(error)
        }

        if (memberships.isEmpty() && membershipError == null) {
            _state.value = SessionUiState.NoActiveMemberships(me)
            return
        }

        try {
            activeMembership = apiClient.fetchOwnMembership()
        } catch (error: ApiError) {
            if (error.isAuthFailure) {
                handleSessionExpired()
                return
            }
            // Fail-closed: navigation hides permission-gated items until verified.
            activeMembership = null
            membershipError = ErrorMapper.userMessage(error)
        }

        _state.value = SessionUiState.TenantOps(
            user = me,
            memberships = memberships,
            activeMembership = activeMembership,
            membershipError = membershipError,
        )
    }

    private fun runTenantTeardown() {
        tenantTeardownHandlers.forEach { it() }
    }
}
