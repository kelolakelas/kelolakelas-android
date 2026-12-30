package com.kelolakelas.app.feature.tenant

import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.SessionDto

/**
 * Fail-closed permission gate derived strictly from `GET /api/v1/members/me/membership`.
 * Never hardcodes role names.
 */
data class PermissionGate(private val permissions: Set<String>) {
    val canViewSessions: Boolean get() = "schedule:read" in permissions
    val canRecordAttendance: Boolean get() = "attendance:create" in permissions || "attendance:update" in permissions
    // KEL-214 parity: substitute tutor & reschedule require BOTH schedule:update and member:read.
    val canRescheduleOrSubstitute: Boolean get() = "schedule:update" in permissions && "member:read" in permissions
    val missingMemberReadForSubstitute: Boolean get() = "schedule:update" in permissions && "member:read" !in permissions
    val canViewReports: Boolean get() = "report:read" in permissions
    val canCreateReports: Boolean get() = "report:create" in permissions
    val canUpdateReports: Boolean get() = "report:update" in permissions
    val canDeleteReports: Boolean get() = "report:delete" in permissions
    val canViewScheduleRequests: Boolean get() = "enrollment:read" in permissions
    val canDecideScheduleRequests: Boolean get() = "enrollment:update" in permissions
    val canSendPaymentLink: Boolean
        get() = "enrollment:update" in permissions && "chat:manage" in permissions && "billing:read" in permissions
    val canManageChat: Boolean get() = "chat:manage" in permissions

    fun canEditSession(session: SessionDto): Boolean =
        canRescheduleOrSubstitute && !session.status.equals("cancelled", ignoreCase = true)

    companion object {
        val FAIL_CLOSED = PermissionGate(emptySet())

        fun from(membership: OwnMembershipResponse?): PermissionGate =
            if (membership == null) FAIL_CLOSED else PermissionGate(membership.permissions.toSet())
    }
}
