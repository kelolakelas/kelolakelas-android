package com.kelolakelas.app

import com.kelolakelas.app.core.deeplink.AppRoute
import com.kelolakelas.app.core.deeplink.DeepLinkParser
import com.kelolakelas.app.core.deeplink.DeepLinkRouter
import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.PushTokenUpsertRequest
import com.kelolakelas.app.core.network.ApiError
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.push.PushPermissionStatus
import com.kelolakelas.app.core.push.PushRegistrationManager
import com.kelolakelas.app.core.push.PushTokenApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkPushAndFormatterTests {
    @Test
    fun deepLinkParsingAndPendingRoute() {
        val router = DeepLinkRouter()

        assertTrue(router.handle("https://www.kelolakelas.com/reset-password?token=abc123", isAuthenticated = false))
        assertEquals(AppRoute.ResetPassword("abc123"), router.activeRoute.value)

        assertTrue(router.handle("https://www.kelolakelas.com/dashboard/parent/chat?conversation_id=conv-9", isAuthenticated = false))
        assertEquals(AppRoute.ParentChat("conv-9"), router.pendingProtectedRoute.value)

        router.consumePendingRouteIfAuthenticated()
        assertEquals(AppRoute.ParentChat("conv-9"), router.activeRoute.value)
        assertNull(router.pendingProtectedRoute.value)

        assertEquals(AppRoute.Invitation("tok-xyz"), DeepLinkParser.parse("https://kelolakelas.com/invitations/tok-xyz"))
        assertEquals(AppRoute.ParentEnrollments("enr-1"), DeepLinkParser.parse("kelolakelas://dashboard/parent/enrollments?enrollment_id=enr-1"))
        assertNull(DeepLinkParser.parse("https://evil.example.com/reset-password?token=bad"))
    }

    @Test
    fun pushTokenQueuedBeforeLoginAndSyncedAfterGrant() = runTest {
        val registered = mutableListOf<PushTokenUpsertRequest>()
        val unregistered = mutableListOf<String?>()
        val api = object : PushTokenApi {
            override suspend fun register(payload: PushTokenUpsertRequest) {
                registered.add(payload)
            }
            override suspend fun unregister(token: String?) {
                unregistered.add(token)
            }
        }
        val manager = PushRegistrationManager(api, appVersion = "1.2.3")

        manager.onNewToken("fcm-token-0123456789", isAuthenticated = false)
        assertEquals(0, registered.size)

        manager.updatePermissionStatus(PushPermissionStatus.DENIED, isAuthenticated = true)
        assertEquals(0, registered.size)

        manager.updatePermissionStatus(PushPermissionStatus.GRANTED, isAuthenticated = true)
        assertEquals(1, registered.size)
        assertEquals("android", registered[0].platform)
        assertEquals("fcm", registered[0].provider)
        assertEquals("1.2.3", registered[0].appVersion)

        manager.unregisterBeforeLogout()
        assertEquals(listOf("fcm-token-0123456789"), unregistered)
    }

    @Test
    fun wibAndRupiahFormatters() {
        val instant = KelolaKelasFormatters.parseRfc3339("2026-12-30T10:15:00Z")!!
        val formatted = KelolaKelasFormatters.formatDateTimeWib(instant)
        assertTrue(formatted.contains("30"))
        assertTrue(formatted.contains("17:15 WIB"))
        assertEquals("Rp 150.000", KelolaKelasFormatters.formatRupiah(150_000))
        assertEquals("-Rp 50.000", KelolaKelasFormatters.formatRupiah(-50_000))
    }

    @Test
    fun indonesianErrorMapping() {
        assertEquals("Email atau kata sandi salah.", ErrorMapper.userMessage(ApiError.Unauthorized("Invalid email or password")))
        assertEquals("Sesi Anda telah berakhir. Silakan masuk kembali.", ErrorMapper.userMessage(ApiError.SessionExpired))
        assertEquals("Tidak dapat terhubung ke server. Periksa koneksi internet Anda.", ErrorMapper.userMessage(ApiError.NetworkUnavailable))
    }
}
