package com.kelolakelas.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.TenantMembershipChoice
import kotlinx.coroutines.launch

@Composable
fun ParentShellScreen(sessionManager: SessionManager, user: AuthMeResponse) {
    ParentShellViewContent(sessionManager = sessionManager, user = user)
}

@Composable
fun TenantOpsShellScreen(
    sessionManager: SessionManager,
    user: AuthMeResponse,
    memberships: List<TenantMembershipChoice>,
    activeMembership: OwnMembershipResponse?,
    membershipError: String?,
) {
    TenantOpsShellContent(
        sessionManager = sessionManager,
        user = user,
        memberships = memberships,
        activeMembership = activeMembership,
        membershipError = membershipError,
    )
}

@Composable
fun NoActiveMembershipsScreen(sessionManager: SessionManager, user: AuthMeResponse) {
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Belum Ada Organisasi Aktif", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "Akun ${user.email} belum terhubung dengan organisasi aktif. Terima undangan dari admin atau hubungi pengelola.",
            textAlign = TextAlign.Start,
        )
        OutlinedButton(onClick = { scope.launch { sessionManager.logout() } }) {
            Text("Keluar")
        }
    }
}
