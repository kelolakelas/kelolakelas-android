package com.kelolakelas.app.feature.tenant

import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.SessionDto

/**
 * Fail-closed permission gate derived strictly from `GET /api/v1/members/me/membership`.
 */
data class PermissionGate(private val permissions: Set<String>) {
    // Sessions & attendance
    val canViewSessions: Boolean get() = "schedule:read" in permissions
    val canRecordAttendance: Boolean get() = "attendance:create" in permissions || "attendance:update" in permissions
    // KEL-214 parity: substitute tutor & reschedule require BOTH schedule:update and member:read.
    val canRescheduleOrSubstitute: Boolean get() = "schedule:update" in permissions && "member:read" in permissions
    val missingMemberReadForSubstitute: Boolean get() = "schedule:update" in permissions && "member:read" !in permissions

    // Reports
    val canViewReports: Boolean get() = "report:read" in permissions
    val canCreateReports: Boolean get() = "report:create" in permissions
    val canUpdateReports: Boolean get() = "report:update" in permissions
    val canDeleteReports: Boolean get() = "report:delete" in permissions

    // Enrollments & Schedule requests
    val canViewEnrollments: Boolean get() = "enrollment:read" in permissions
    val canViewScheduleRequests: Boolean get() = "enrollment:read" in permissions
    val canDecideScheduleRequests: Boolean get() = "enrollment:update" in permissions
    val canSendPaymentLink: Boolean
        get() = "enrollment:update" in permissions && "chat:manage" in permissions && "billing:read" in permissions

    // Chat
    val canManageChat: Boolean get() = "chat:manage" in permissions

    // Classes, Categories & Schedules
    val canViewClasses: Boolean get() = "class:read" in permissions
    val canCreateClasses: Boolean get() = "class:create" in permissions
    val canUpdateClasses: Boolean get() = "class:update" in permissions
    val canDeleteClasses: Boolean get() = "class:delete" in permissions
    val canCreateCategories: Boolean get() = "category:create" in permissions
    val canUpdateCategories: Boolean get() = "category:update" in permissions
    val canDeleteCategories: Boolean get() = "category:delete" in permissions
    val canCreateSchedules: Boolean get() = "schedule:create" in permissions
    val canUpdateSchedules: Boolean get() = "schedule:update" in permissions
    val canDeleteSchedules: Boolean get() = "schedule:delete" in permissions

    // Billing, Vouchers, Transactions & Finance
    val canViewVouchers: Boolean get() = "voucher:read" in permissions
    val canCreateVouchers: Boolean get() = "voucher:create" in permissions
    val canUpdateVouchers: Boolean get() = "voucher:update" in permissions
    val canDeleteVouchers: Boolean get() = "voucher:delete" in permissions
    val canViewBilling: Boolean get() = "billing:read" in permissions
    val canRefundBilling: Boolean get() = "billing:refund" in permissions
    val canWithdrawBilling: Boolean get() = "billing:withdraw" in permissions

    // Members, Roles & Settings
    val canViewMembers: Boolean get() = "member:read" in permissions
    val canInviteMembers: Boolean get() = "member:invite" in permissions
    val canUpdateMembers: Boolean get() = "member:update" in permissions
    val canDeleteMembers: Boolean get() = "member:delete" in permissions
    val canViewRoles: Boolean get() = "role:read" in permissions
    val canCreateRoles: Boolean get() = "role:create" in permissions
    val canUpdateRoles: Boolean get() = "role:update" in permissions
    val canDeleteRoles: Boolean get() = "role:delete" in permissions
    val canViewSettings: Boolean get() = "tenant:read" in permissions
    val canUpdateSettings: Boolean get() = "tenant:update" in permissions

    fun canEditSession(session: SessionDto): Boolean =
        canRescheduleOrSubstitute && !session.status.equals("cancelled", ignoreCase = true)

    companion object {
        val FAIL_CLOSED = PermissionGate(emptySet())

        fun from(membership: OwnMembershipResponse?): PermissionGate =
            if (membership == null) FAIL_CLOSED else PermissionGate(membership.permissions.toSet())

        fun isCreatorRole(membership: OwnMembershipResponse?): Boolean =
            membership?.roleName?.equals("Creator", ignoreCase = true) == true
    }
}
