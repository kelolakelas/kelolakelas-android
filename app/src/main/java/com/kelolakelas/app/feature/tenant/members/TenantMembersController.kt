package com.kelolakelas.app.feature.tenant.members

import com.kelolakelas.app.core.model.CreateCreatorRequestPayload
import com.kelolakelas.app.core.model.CreatorRequestDto
import com.kelolakelas.app.core.model.MemberDto
import com.kelolakelas.app.core.model.RoleDto
import com.kelolakelas.app.core.model.TenantInvitationDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TenantMembersState(
    val isLoading: Boolean = false,
    val searchQuery: String = "",
    val members: List<MemberDto> = emptyList(),
    val roles: List<RoleDto> = emptyList(),
    val invitations: List<TenantInvitationDto> = emptyList(),
    val creatorRequests: List<CreatorRequestDto> = emptyList(),
    val feedbackMessage: String? = null,
    val error: String? = null,
)

class TenantMembersController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(TenantMembersState())
    val state: StateFlow<TenantMembersState> = _state.asStateFlow()

    suspend fun load(
        gate: PermissionGate,
        isCreator: Boolean,
        search: String = _state.value.searchQuery,
    ) {
        if (!gate.canViewMembers) {
            _state.value = TenantMembersState(error = "Anda tidak memiliki izin melihat daftar anggota.")
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null, searchQuery = search)
        runCatching {
            val members = api.listMembers(page = 1, pageSize = 50, search = search.takeIf { it.isNotBlank() }).items
            val roles = if (gate.canViewRoles) runCatching { api.listRoles() }.getOrDefault(emptyList()) else emptyList()
            val invitations = if (gate.canInviteMembers) runCatching { api.listInvitations() }.getOrDefault(emptyList()) else emptyList()
            val creatorRequests = if (isCreator) runCatching { api.listCreatorRequests() }.getOrDefault(emptyList()) else emptyList()
            listOf(members, roles, invitations, creatorRequests)
        }.onSuccess { result ->
            @Suppress("UNCHECKED_CAST")
            _state.value = _state.value.copy(
                isLoading = false,
                members = result[0] as List<MemberDto>,
                roles = result[1] as List<RoleDto>,
                invitations = result[2] as List<TenantInvitationDto>,
                creatorRequests = result[3] as List<CreatorRequestDto>,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun invite(email: String, roleId: String, gate: PermissionGate, isCreator: Boolean): Boolean {
        if (!gate.canInviteMembers) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.createInvitation(email, roleId) }.fold(
            onSuccess = { inv ->
                val msg = if (inv.emailSent) {
                    "Undangan terkirim ke ${inv.email}."
                } else {
                    "Undangan dibuat, namun email gagal terkirim. Coba kirim ulang."
                }
                _state.value = _state.value.copy(feedbackMessage = msg)
                load(gate, isCreator)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun revokeInvitation(id: String, gate: PermissionGate, isCreator: Boolean): Boolean {
        if (!gate.canInviteMembers) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.revokeInvitation(id) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Undangan berhasil dicabut.")
                load(gate, isCreator)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun changeMemberRole(memberId: String, roleId: String, gate: PermissionGate, isCreator: Boolean): Boolean {
        if (!gate.canUpdateMembers) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.updateMemberRole(memberId, roleId) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Role anggota berhasil diperbarui.")
                load(gate, isCreator)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun removeMember(memberId: String, gate: PermissionGate, isCreator: Boolean): Boolean {
        if (!gate.canDeleteMembers) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.removeMember(memberId) }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Anggota berhasil dihapus.")
                load(gate, isCreator)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun submitCreatorRequest(targetEmail: String, reason: String, gate: PermissionGate, isCreator: Boolean): Boolean {
        if (!isCreator) return false
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.createCreatorRequest(CreateCreatorRequestPayload(targetEmail.trim(), reason.trim()))
        }.fold(
            onSuccess = {
                _state.value = _state.value.copy(feedbackMessage = "Pengajuan akun Owner/Creator berhasil dikirim.")
                load(gate, isCreator)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clear() {
        _state.value = TenantMembersState()
    }
}
