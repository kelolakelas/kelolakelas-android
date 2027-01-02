package com.kelolakelas.app.core.auth

import com.kelolakelas.app.core.cache.InMemoryLocalCacheStore
import com.kelolakelas.app.core.cache.LocalCacheStore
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
import com.kelolakelas.app.feature.chat.PushDeepLinkTarget
import com.kelolakelas.app.feature.tenant.CrossTenantPushHandler
import com.kelolakelas.app.feature.tenant.CrossTenantPushOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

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
    data class PlatformAdminWebOnly(val user: AuthMeResponse) : SessionUiState()
    data class NoActiveMemberships(val user: AuthMeResponse) : SessionUiState()
}

class SessionManager(
    val apiClient: KelolaKelasApiClient,
    val pushManager: PushRegistrationManager = PushRegistrationManager(
        api = ApiPushTokenAdapter(apiClient),
        appVersion = apiClient.config.appVersion,
    ),
    val deepLinkRouter: DeepLinkRouter = DeepLinkRouter(),
    val cacheStore: LocalCacheStore = InMemoryLocalCacheStore(),
) {
    val tokenStore: TokenStore = apiClient.tokenStore

    private val _state = MutableStateFlow<SessionUiState>(SessionUiState.Booting)
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _bannerIsError = MutableStateFlow(true)
    val bannerIsError: StateFlow<Boolean> = _bannerIsError.asStateFlow()

    private val _pendingPushTarget = MutableStateFlow<PushDeepLinkTarget?>(null)
    val pendingPushTarget: StateFlow<PushDeepLinkTarget?> = _pendingPushTarget.asStateFlow()

    private val _pendingCrossTenantSwitch = MutableStateFlow<CrossTenantPushOutcome.RequireTenantSwitch?>(null)
    val pendingCrossTenantSwitch: StateFlow<CrossTenantPushOutcome.RequireTenantSwitch?> =
        _pendingCrossTenantSwitch.asStateFlow()

    private val tenantTeardownHandlers = linkedMapOf<String, () -> Unit>()

    init {
        apiClient.refreshCoordinator.onSessionExpired = {
            handleSessionExpired()
        }
    }

    /**
     * Registers a teardown callback executed on tenant switch or logout.
     * Returns an unregister lambda to prevent handler accumulation across recompositions.
     */
    fun registerTenantTeardown(handler: () -> Unit): () -> Unit {
        val key = UUID.randomUUID().toString()
        synchronized(tenantTeardownHandlers) {
            tenantTeardownHandlers[key] = handler
        }
        return {
            synchronized(tenantTeardownHandlers) {
                tenantTeardownHandlers.remove(key)
            }
        }
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun setInfoBanner(message: String) {
        _bannerIsError.value = false
        _bannerMessage.value = message
    }

    fun setErrorBanner(message: String) {
        _bannerIsError.value = true
        _bannerMessage.value = message
    }

    fun isAuthenticated(): Boolean = when (_state.value) {
        is SessionUiState.Parent,
        is SessionUiState.TenantOps,
        is SessionUiState.PlatformAdminWebOnly,
        is SessionUiState.NoActiveMemberships,
        -> true
        else -> false
    }

    fun activeTenantId(): String? = when (val current = _state.value) {
        is SessionUiState.TenantOps -> current.user.tenantId
        else -> null
    }

    fun handlePushTarget(target: PushDeepLinkTarget) {
        when (val outcome = CrossTenantPushHandler.evaluate(target, activeTenantId())) {
            CrossTenantPushOutcome.OpenDirectly -> {
                _pendingCrossTenantSwitch.value = null
                _pendingPushTarget.value = target
            }
            is CrossTenantPushOutcome.RequireTenantSwitch -> {
                _pendingCrossTenantSwitch.value = outcome
            }
        }
    }

    fun consumePendingPushTarget(): PushDeepLinkTarget? {
        val target = _pendingPushTarget.value
        _pendingPushTarget.value = null
        return target
    }

    fun dismissCrossTenantSwitch() {
        _pendingCrossTenantSwitch.value = null
    }

    suspend fun confirmCrossTenantSwitch() {
        val pending = _pendingCrossTenantSwitch.value ?: return
        _pendingCrossTenantSwitch.value = null
        switchTenant(pending.targetTenantId)
        if (_state.value is SessionUiState.TenantOps && activeTenantId() == pending.targetTenantId) {
            _pendingPushTarget.value = pending.target
        }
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
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiError) {
            if (error.isAuthFailure) {
                handleSessionExpired()
            } else {
                // Network/5xx must NOT wipe encrypted Keystore tokens.
                _state.value = SessionUiState.BootstrapError(ErrorMapper.userMessage(error))
            }
        }
    }

    suspend fun login(email: String, password: String): Boolean {
        _isBusy.value = true
        clearBanner()
        return try {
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
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            setErrorBanner(ErrorMapper.userMessage(error))
            false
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
        clearBanner()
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
            setInfoBanner("Akun berhasil dibuat. Silakan masuk.")
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            setErrorBanner(ErrorMapper.userMessage(error))
            false
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun registerTenant(payload: RegisterTenantRequest): Boolean {
        _isBusy.value = true
        clearBanner()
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
                setInfoBanner("Organisasi berhasil dibuat. Silakan masuk.")
            }
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            setErrorBanner(ErrorMapper.userMessage(error))
            false
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun requestPasswordReset(email: String): Boolean {
        _isBusy.value = true
        clearBanner()
        return try {
            apiClient.requestPasswordReset(email)
            setInfoBanner("Jika email terdaftar, tautan reset kata sandi telah dikirim.")
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            setErrorBanner(ErrorMapper.userMessage(error))
            false
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun confirmPasswordReset(token: String, password: String): Boolean {
        _isBusy.value = true
        clearBanner()
        return try {
            apiClient.confirmPasswordReset(token, password)
            pushManager.unregisterBeforeLogout()
            apiClient.refreshCoordinator.invalidateForLogout()
            runTenantTeardown()
            cacheStore.clearAll()
            deepLinkRouter.clearAll()
            _state.value = SessionUiState.Unauthenticated("Kata sandi berhasil diperbarui. Silakan masuk kembali.")
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            setErrorBanner(ErrorMapper.userMessage(error))
            false
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun switchTenant(tenantId: String) {
        _isBusy.value = true
        clearBanner()
        var tokenSwapped = false
        try {
            val switched = apiClient.switchTenant(tenantId)
            val existing = tokenStore.load() ?: run {
                handleSessionExpired()
                return
            }
            // Teardown old tenant state/caches/sockets BEFORE exposing the new tenant context.
            runTenantTeardown()
            cacheStore.clearAll()
            tokenStore.save(
                existing.updatingAccessToken(
                    newAccessToken = switched.token,
                    sessionId = switched.sessionId,
                    accessExpiresAt = switched.accessExpiresAt,
                )
            )
            tokenSwapped = true
            val me = apiClient.fetchMe()
            finishBootstrap(me)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (error is ApiError && error.isAuthFailure) {
                handleSessionExpired()
            } else if (tokenSwapped) {
                // Token already points to the new tenant; move to BootstrapError so UI never desyncs.
                _state.value = SessionUiState.BootstrapError(ErrorMapper.userMessage(error))
            } else {
                setErrorBanner(ErrorMapper.userMessage(error))
            }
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

    suspend fun refreshAfterInvitationAccepted(tenantId: String? = null) {
        if (!tenantId.isNullOrBlank()) {
            switchTenant(tenantId)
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
            cacheStore.clearAll()
            deepLinkRouter.clearAll()
            _pendingPushTarget.value = null
            _pendingCrossTenantSwitch.value = null
            clearBanner()
            _state.value = SessionUiState.Unauthenticated(null)
        } finally {
            _isBusy.value = false
        }
    }

    private suspend fun handleSessionExpired() {
        apiClient.refreshCoordinator.invalidateForLogout()
        runTenantTeardown()
        cacheStore.clearAll()
        deepLinkRouter.clearAll()
        _pendingPushTarget.value = null
        _pendingCrossTenantSwitch.value = null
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
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiError) {
            if (error.isAuthFailure) {
                handleSessionExpired()
                return
            }
            membershipError = ErrorMapper.userMessage(error)
        }

        if (memberships.isEmpty() && membershipError == null) {
            _state.value = if (me.isPlatformAdmin) {
                SessionUiState.PlatformAdminWebOnly(me)
            } else {
                SessionUiState.NoActiveMemberships(me)
            }
            return
        }

        if (membershipError == null) {
            try {
                activeMembership = apiClient.fetchOwnMembership()
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiError) {
                if (error.isAuthFailure) {
                    handleSessionExpired()
                    return
                }
                // Fail-closed: navigation hides permission-gated items until verified.
                activeMembership = null
                membershipError = ErrorMapper.userMessage(error)
            }
        }

        _state.value = SessionUiState.TenantOps(
            user = me,
            memberships = memberships,
            activeMembership = activeMembership,
            membershipError = membershipError,
        )
    }

    private fun runTenantTeardown() {
        val handlers = synchronized(tenantTeardownHandlers) {
            tenantTeardownHandlers.values.toList()
        }
        handlers.forEach { it() }
    }
}
