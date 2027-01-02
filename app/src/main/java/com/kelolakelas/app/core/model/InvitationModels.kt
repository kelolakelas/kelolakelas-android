package com.kelolakelas.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class InvitationVerifyDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String,
    @SerialName("role_id") val roleId: String,
    val email: String,
    val token: String,
    @SerialName("is_used") val isUsed: Boolean = false,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("tenant_name") val tenantName: String = "",
    @SerialName("role_name") val roleName: String = "",
    @SerialName("email_sent") val emailSent: Boolean = false,
    @SerialName("existing_account") val existingAccount: Boolean = false,
)

@Serializable
data class InvitationRegisterRequest(
    val token: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
    val password: String,
)

@Serializable
data class InvitationAcceptRequest(
    val token: String,
)

@Serializable
data class InvitationAcceptResponse(
    @SerialName("tenant_id") val tenantId: String,
    @SerialName("member_id") val memberId: String,
    @SerialName("role_id") val roleId: String,
)

@Serializable
data class TenantInvitationDto(
    val id: String,
    val email: String,
    @SerialName("role_id") val roleId: String,
    @SerialName("expires_at") val expiresAt: String? = null,
    val status: String = "active",
    @SerialName("email_sent") val emailSent: Boolean = false,
)

@Serializable
data class CreateInvitationRequest(
    val email: String,
    @SerialName("role_id") val roleId: String,
)
