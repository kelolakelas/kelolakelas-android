package com.kelolakelas.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AuthUserDto(
    val id: String,
    val email: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
    @SerialName("is_parent") val isParent: Boolean,
    @SerialName("tenant_id") val tenantId: String? = null,
)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
    @SerialName("device_label") val deviceLabel: String? = null,
)

@Serializable
data class LoginResponse(
    val token: String,
    @SerialName("tenant_id") val tenantId: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("access_expires_at") val accessExpiresAt: String? = null,
    @SerialName("refresh_expires_at") val refreshExpiresAt: String? = null,
    val user: AuthUserDto,
)

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
    val phone: String? = null,
    @SerialName("is_parent") val isParent: Boolean,
)

@Serializable
data class RegisterResponse(
    val id: String,
    val email: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
    @SerialName("is_parent") val isParent: Boolean,
    @SerialName("tenant_id") val tenantId: String? = null,
)

@Serializable
data class RegisterTenantRequest(
    val email: String,
    val password: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
    val phone: String? = null,
    @SerialName("tenant_name") val tenantName: String,
    @SerialName("tenant_phone") val tenantPhone: String? = null,
    @SerialName("tenant_address") val tenantAddress: String? = null,
)

@Serializable
data class RegisterTenantResponse(
    val token: String,
    @SerialName("tenant_id") val tenantId: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("access_expires_at") val accessExpiresAt: String? = null,
    @SerialName("refresh_expires_at") val refreshExpiresAt: String? = null,
)

@Serializable
data class RefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
data class RefreshResponse(
    val token: String,
    @SerialName("tenant_id") val tenantId: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("access_expires_at") val accessExpiresAt: String? = null,
    @SerialName("refresh_expires_at") val refreshExpiresAt: String? = null,
)

@Serializable
data class LogoutRequest(
    @SerialName("all_devices") val allDevices: Boolean = false,
)

@Serializable
data class LogoutResponse(
    @SerialName("revoked_all") val revokedAll: Boolean,
)

@Serializable
data class PasswordResetRequestPayload(
    val email: String,
)

@Serializable
data class PasswordResetConfirmPayload(
    val token: String,
    val password: String,
)

@Serializable
data class AuthMeResponse(
    @SerialName("user_id") val userId: String,
    val email: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
    @SerialName("is_parent") val isParent: Boolean,
    @SerialName("is_platform_admin") val isPlatformAdmin: Boolean = false,
    @SerialName("tenant_id") val tenantId: String? = null,
    @SerialName("role_id") val roleId: String? = null,
    @SerialName("member_id") val memberId: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("membership_count") val membershipCount: Int = 0,
    @SerialName("has_multiple_memberships") val hasMultipleMemberships: Boolean = false,
) {
    val fullName: String
        get() = "$firstName $lastName".trim().ifEmpty { email }
}

@Serializable
data class TenantMembershipChoice(
    @SerialName("tenant_id") val tenantId: String,
    @SerialName("tenant_name") val tenantName: String,
    @SerialName("member_id") val memberId: String,
    @SerialName("role_id") val roleId: String,
    @SerialName("role_name") val roleName: String,
)

@Serializable
data class OwnMembershipResponse(
    @SerialName("member_id") val memberId: String,
    @SerialName("role_id") val roleId: String,
    @SerialName("role_name") val roleName: String,
    val permissions: List<String> = emptyList(),
) {
    fun hasPermission(permission: String): Boolean = permissions.contains(permission)
}

@Serializable
data class SwitchTenantRequest(
    @SerialName("tenant_id") val tenantId: String,
)

@Serializable
data class SwitchTenantResponse(
    val token: String,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("access_expires_at") val accessExpiresAt: String? = null,
    val membership: TenantMembershipChoice,
)

@Serializable
data class PushTokenUpsertRequest(
    val token: String,
    val platform: String = "android",
    val provider: String = "fcm",
    @SerialName("app_version") val appVersion: String? = null,
)

@Serializable
data class PushTokenDeleteRequest(
    val token: String? = null,
)

@Serializable
data class PushTokenDeleteResponse(
    @SerialName("revoked_count") val revokedCount: Int,
)
