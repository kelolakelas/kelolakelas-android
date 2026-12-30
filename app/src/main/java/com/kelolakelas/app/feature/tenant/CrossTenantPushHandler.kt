package com.kelolakelas.app.feature.tenant

import com.kelolakelas.app.feature.chat.PushDeepLinkTarget

sealed class CrossTenantPushOutcome {
    data object OpenDirectly : CrossTenantPushOutcome()
    data class RequireTenantSwitch(val targetTenantId: String, val target: PushDeepLinkTarget) : CrossTenantPushOutcome()
}

object CrossTenantPushHandler {
    /**
     * Ensures a push notification referencing another tenant never fetches that
     * tenant's resource under the wrong active JWT context.
     */
    fun evaluate(target: PushDeepLinkTarget, activeTenantId: String?): CrossTenantPushOutcome {
        val targetTenant = when (target) {
            is PushDeepLinkTarget.ChatConversation -> target.tenantId
            is PushDeepLinkTarget.ScheduleRequestDetail -> target.tenantId
            else -> null
        }
        return if (!targetTenant.isNullOrBlank() && targetTenant != activeTenantId) {
            CrossTenantPushOutcome.RequireTenantSwitch(targetTenant, target)
        } else {
            CrossTenantPushOutcome.OpenDirectly
        }
    }
}
