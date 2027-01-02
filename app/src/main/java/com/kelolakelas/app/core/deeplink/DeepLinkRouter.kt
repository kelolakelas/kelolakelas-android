package com.kelolakelas.app.core.deeplink

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URI
import java.net.URLDecoder

sealed class AppRoute(val requiresAuthentication: Boolean) {
    data class ResetPassword(val token: String) : AppRoute(requiresAuthentication = false)
    data class Invitation(val token: String) : AppRoute(requiresAuthentication = false)
    data class CatalogClass(val classId: String) : AppRoute(requiresAuthentication = false)
    data class TenantPublic(val tenantId: String) : AppRoute(requiresAuthentication = false)
    data class ParentEnrollments(val enrollmentId: String?) : AppRoute(requiresAuthentication = true)
    data class ParentChat(val conversationId: String?) : AppRoute(requiresAuthentication = true)
}

object DeepLinkParser {
    val allowedHosts = setOf("www.kelolakelas.com", "kelolakelas.com")
    const val CUSTOM_SCHEME = "kelolakelas"

    fun parse(rawUrl: String): AppRoute? {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val path = when (scheme) {
            "https", "http" -> {
                val host = uri.host?.lowercase().orEmpty()
                if (host !in allowedHosts) return null
                uri.path.orEmpty()
            }
            CUSTOM_SCHEME -> {
                val hostPart = uri.host?.takeIf { it.isNotEmpty() }?.let { "/$it" }.orEmpty()
                hostPart + uri.path.orEmpty()
            }
            else -> return null
        }

        val segments = path.split("/").filter { it.isNotEmpty() }
        val query = parseQuery(uri.rawQuery)

        if (segments == listOf("reset-password")) {
            val token = query["token"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return AppRoute.ResetPassword(token)
        }

        if (segments.size == 2 && segments[0] == "invitations") {
            if (segments[1] == "accept" || segments[1] == "verify") {
                val token = query["token"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                return AppRoute.Invitation(token)
            }
            val token = segments[1].trim().takeIf { it.isNotEmpty() } ?: return null
            return AppRoute.Invitation(token)
        }

        if (segments == listOf("invitations")) {
            val token = query["token"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return AppRoute.Invitation(token)
        }

        if (segments.size == 2 && segments[0] == "kelas") {
            val classId = segments[1].trim().takeIf { it.isNotEmpty() } ?: return null
            return AppRoute.CatalogClass(classId)
        }

        if (segments.size == 2 && segments[0] == "tenant") {
            val tenantId = segments[1].trim().takeIf { it.isNotEmpty() } ?: return null
            return AppRoute.TenantPublic(tenantId)
        }

        if (segments == listOf("dashboard", "parent", "enrollments")) {
            val id = (query["enrollment_id"] ?: query["id"])?.trim()?.takeIf { it.isNotEmpty() }
            return AppRoute.ParentEnrollments(id)
        }

        if (segments == listOf("dashboard", "parent", "chat")) {
            val id = (query["conversation_id"] ?: query["conversation"] ?: query["id"])?.trim()?.takeIf { it.isNotEmpty() }
            return AppRoute.ParentChat(id)
        }

        return null
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        for (pair in rawQuery.split("&")) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = runCatching { URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8.name()) }.getOrNull() ?: continue
            val value = runCatching { URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8.name()) }.getOrNull() ?: continue
            map[key] = value
        }
        return map
    }
}

class DeepLinkRouter {
    private val _activeRoute = MutableStateFlow<AppRoute?>(null)
    val activeRoute: StateFlow<AppRoute?> = _activeRoute.asStateFlow()

    private val _pendingProtectedRoute = MutableStateFlow<AppRoute?>(null)
    val pendingProtectedRoute: StateFlow<AppRoute?> = _pendingProtectedRoute.asStateFlow()

    fun handle(rawUrl: String, isAuthenticated: Boolean): Boolean {
        val route = DeepLinkParser.parse(rawUrl) ?: return false
        if (!route.requiresAuthentication || isAuthenticated) {
            _activeRoute.value = route
            _pendingProtectedRoute.value = null
        } else {
            _pendingProtectedRoute.value = route
        }
        return true
    }

    fun consumePendingRouteIfAuthenticated() {
        val pending = _pendingProtectedRoute.value ?: return
        _activeRoute.value = pending
        _pendingProtectedRoute.value = null
    }

    fun clearActiveRoute() {
        _activeRoute.value = null
    }

    fun clearAll() {
        _activeRoute.value = null
        _pendingProtectedRoute.value = null
    }
}
