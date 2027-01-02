package com.kelolakelas.app.feature.tenant.settings

import com.kelolakelas.app.core.model.FlexibleText
import com.kelolakelas.app.core.model.TenantLocationDto
import com.kelolakelas.app.core.model.TenantSettingsDto
import com.kelolakelas.app.core.model.UpdateTenantLocationRequest
import com.kelolakelas.app.core.model.UpdateTenantSettingsRequest
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TenantSettingsState(
    val isLoading: Boolean = false,
    val settings: TenantSettingsDto? = null,
    val location: TenantLocationDto? = null,
    val feedbackMessage: String? = null,
    val error: String? = null,
)

class TenantSettingsController(private val api: KelolaKelasApiClient) {
    private val _state = MutableStateFlow(TenantSettingsState())
    val state: StateFlow<TenantSettingsState> = _state.asStateFlow()

    suspend fun load(gate: PermissionGate) {
        if (!gate.canViewSettings) {
            _state.value = TenantSettingsState(error = "Anda tidak memiliki izin melihat pengaturan lembaga.")
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching {
            val settings = api.getTenantSettings()
            val location = runCatching { api.getTenantLocation() }.getOrNull()
            settings to location
        }.onSuccess { (settings, location) ->
            _state.value = _state.value.copy(isLoading = false, settings = settings, location = location)
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun saveProfile(name: String, phone: String, address: String, about: String, gate: PermissionGate): Boolean {
        if (!gate.canUpdateSettings) return false
        if (name.isBlank()) {
            _state.value = _state.value.copy(error = "Nama lembaga wajib diisi.")
            return false
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.updateTenantSettings(
                UpdateTenantSettingsRequest(
                    name = name.trim(),
                    phone = phone.trim().takeIf { it.isNotEmpty() },
                    address = address.trim().takeIf { it.isNotEmpty() },
                    about = FlexibleText.toJsonElement(about),
                )
            )
        }.fold(
            onSuccess = { updated ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    settings = updated,
                    feedbackMessage = "Profil lembaga berhasil disimpan.",
                )
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun saveLocation(address: String, latRaw: String, lngRaw: String, gate: PermissionGate): Boolean {
        if (!gate.canUpdateSettings) return false
        if (address.isBlank()) {
            _state.value = _state.value.copy(error = "Alamat lokasi wajib diisi.")
            return false
        }
        val latTrim = latRaw.trim()
        val lngTrim = lngRaw.trim()
        if (latTrim.isNotEmpty() != lngTrim.isNotEmpty()) {
            _state.value = _state.value.copy(error = "Latitude dan Longitude harus diisi berpasangan.")
            return false
        }
        val lat = if (latTrim.isNotEmpty()) latTrim.toDoubleOrNull() else null
        val lng = if (lngTrim.isNotEmpty()) lngTrim.toDoubleOrNull() else null
        if (latTrim.isNotEmpty() && (lat == null || lat !in -90.0..90.0)) {
            _state.value = _state.value.copy(error = "Latitude harus antara -90 hingga 90.")
            return false
        }
        if (lngTrim.isNotEmpty() && (lng == null || lng !in -180.0..180.0)) {
            _state.value = _state.value.copy(error = "Longitude harus antara -180 hingga 180.")
            return false
        }
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching {
            api.updateTenantLocation(
                UpdateTenantLocationRequest(
                    address = address.trim(),
                    latitude = lat,
                    longitude = lng,
                )
            )
        }.fold(
            onSuccess = { updated ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    location = updated,
                    feedbackMessage = "Lokasi lembaga berhasil disimpan.",
                )
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun clear() {
        _state.value = TenantSettingsState()
    }
}
