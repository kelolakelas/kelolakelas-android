package com.kelolakelas.app.feature.tenant.roles

import com.kelolakelas.app.core.model.CreateRoleRequest
import com.kelolakelas.app.core.model.PermissionDto
import com.kelolakelas.app.core.model.RoleDto
import com.kelolakelas.app.core.model.UpdateRoleRequest
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TenantRolesState(
    val isLoading: Boolean = false,
    val roles: List<RoleDto> = emptyList(),
    val permissions: List<PermissionDto> = emptyList(),
    val feedbackMessage: String? = null,
    val error: String? = null,
)

class TenantRolesController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(TenantRolesState())
    val state: StateFlow<TenantRolesState> = _state.asStateFlow()

    suspend fun load(gate: PermissionGate) {
        if (!gate.canViewRoles) {
            _state.value = TenantRolesState(error = "Anda tidak memiliki izin melihat daftar role.")
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching {
            val roles = api.listRoles()
            val perms = runCatching { api.listPermissions() }.getOrDefault(emptyList())
            roles to perms
        }.onSuccess { (roles, perms) ->
            _state.value = _state.value.copy(isLoading = false, roles = roles, permissions = perms)
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun createRole(name: String, description: String, permissionIds: List<String>, gate: PermissionGate): Boolean {
        if (!gate.canCreateRoles) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.createRole(CreateRoleRequest(name.trim(), description.trim(), permissionIds))
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Role baru berhasil dibuat.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun updateRole(id: String, name: String, description: String, permissionIds: List<String>, gate: PermissionGate): Boolean {
        if (!gate.canUpdateRoles) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.updateRole(id, UpdateRoleRequest(name.trim(), description.trim(), permissionIds))
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Role berhasil diperbarui.")
                load(gate)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun deleteRole(id: String, gate: PermissionGate): Boolean {
        if (!gate.canDeleteRoles) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.deleteRole(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Role berhasil dihapus.")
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
        _state.value = TenantRolesState()
    }
}
