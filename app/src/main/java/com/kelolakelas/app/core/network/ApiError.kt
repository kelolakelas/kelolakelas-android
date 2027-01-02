package com.kelolakelas.app.core.network

sealed class ApiError(message: String? = null, open val errorCode: String? = null) : Exception(message) {
    data class Unauthorized(val serverMessage: String? = null, override val errorCode: String? = null) : ApiError(serverMessage, errorCode)
    data object SessionExpired : ApiError("Session expired")
    data class Forbidden(val serverMessage: String? = null, override val errorCode: String? = null) : ApiError(serverMessage, errorCode)
    data class NotFound(val serverMessage: String? = null, override val errorCode: String? = null) : ApiError(serverMessage, errorCode)
    data class Conflict(val serverMessage: String? = null, override val errorCode: String? = null) : ApiError(serverMessage, errorCode)
    data object RateLimited : ApiError("Rate limited")
    data class ServiceUnavailable(val serverMessage: String? = null, override val errorCode: String? = null) : ApiError(serverMessage, errorCode)
    data class Validation(val detail: String, override val errorCode: String? = null) : ApiError(detail, errorCode)
    data object NetworkUnavailable : ApiError("Network unavailable")
    data object Decoding : ApiError("Decoding failed")
    data object Cancelled : ApiError("Cancelled")
    data class Server(val statusCode: Int, val serverMessage: String? = null, override val errorCode: String? = null) : ApiError(serverMessage, errorCode)

    val isAuthFailure: Boolean
        get() = this is Unauthorized || this is SessionExpired
}

object ErrorMapper {
    fun fromHttpStatus(statusCode: Int, serverMessage: String?, code: String? = null): ApiError {
        val nonEmpty = serverMessage?.trim()?.takeIf { it.isNotEmpty() }
        val nonEmptyCode = code?.trim()?.takeIf { it.isNotEmpty() }
        return when (statusCode) {
            400, 422 -> ApiError.Validation(nonEmpty ?: "Permintaan tidak valid. Periksa kembali data Anda.", nonEmptyCode)
            401 -> ApiError.Unauthorized(nonEmpty, nonEmptyCode)
            403 -> ApiError.Forbidden(nonEmpty, nonEmptyCode)
            404 -> ApiError.NotFound(nonEmpty, nonEmptyCode)
            409 -> ApiError.Conflict(nonEmpty, nonEmptyCode)
            429 -> ApiError.RateLimited
            503 -> ApiError.ServiceUnavailable(nonEmpty, nonEmptyCode)
            else -> ApiError.Server(statusCode, nonEmpty, nonEmptyCode)
        }
    }

    fun userMessage(error: Throwable): String {
        val code = (error as? ApiError)?.errorCode
        when (code) {
            "voucher_rejected" -> return (error as? ApiError.Validation)?.detail ?: "Kode voucher tidak dapat digunakan."
            "duplicate_enrollment" -> return "Siswa sudah memiliki pendaftaran aktif atau tertunda pada kelas ini."
            "platform_fee_exceeds_gross" -> return "Nominal transaksi terlalu kecil dibandingkan biaya layanan."
            "private_schedule_request_required" -> return "Kelas privat memerlukan pengajuan jadwal terlebih dahulu."
        }
        return when (error) {
            is ApiError.SessionExpired -> "Sesi Anda telah berakhir. Silakan masuk kembali."
            is ApiError.Unauthorized -> {
                if (error.serverMessage?.contains("invalid email or password", ignoreCase = true) == true) {
                    "Email atau kata sandi salah."
                } else {
                    "Sesi tidak valid atau kredensial salah. Silakan masuk kembali."
                }
            }
            is ApiError.Forbidden -> {
                if (error.serverMessage?.contains("closed", ignoreCase = true) == true) {
                    "Pendaftaran tenant baru sedang ditutup sementara."
                } else {
                    "Anda tidak memiliki izin untuk melakukan tindakan ini."
                }
            }
            is ApiError.NotFound -> error.serverMessage ?: "Data yang diminta tidak ditemukan."
            is ApiError.Conflict -> {
                val lower = error.serverMessage?.lowercase().orEmpty()
                when {
                    lower.contains("email") -> "Email sudah terdaftar. Gunakan email lain atau masuk."
                    lower.contains("session id required") -> "Sesi lama perlu diperbarui. Silakan masuk kembali."
                    else -> error.serverMessage ?: "Terjadi konflik data. Muat ulang dan coba lagi."
                }
            }
            is ApiError.RateLimited -> "Terlalu banyak percobaan. Tunggu sebentar lalu coba lagi."
            is ApiError.ServiceUnavailable -> "Layanan sedang sibuk atau dalam pemeliharaan. Coba beberapa saat lagi."
            is ApiError.Validation -> {
                if (error.detail.contains("invalid or expired reset token", ignoreCase = true)) {
                    "Tautan atur ulang kata sandi tidak valid atau sudah kedaluwarsa."
                } else {
                    error.detail
                }
            }
            is ApiError.NetworkUnavailable -> "Tidak dapat terhubung ke server. Periksa koneksi internet Anda."
            is ApiError.Decoding -> "Format respons server tidak sesuai. Silakan coba lagi."
            is ApiError.Cancelled -> "Permintaan dibatalkan."
            is ApiError.Server -> error.serverMessage ?: "Terjadi gangguan pada server. Silakan coba beberapa saat lagi."
            else -> "Terjadi kesalahan. Silakan coba lagi."
        }
    }
}

object RedactingLogger {
    private val bearerRegex = Regex("(?i)(bearer\\s+)[A-Za-z0-9\\-._~+/]+=*")
    private val jsonTokenRegex = Regex("(?i)(\"(?:token|refresh_token|access_token|ticket)\"\\s*:\\s*\")[^\"]+(\")")
    private val jwtRegex = Regex("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b")
    private val hex64Regex = Regex("\\b[0-9a-fA-F]{64}\\b")

    fun sanitize(raw: String): String {
        return raw
            .replace(bearerRegex, "$1[REDACTED]")
            .replace(jsonTokenRegex, "$1[REDACTED]$2")
            .replace(jwtRegex, "[REDACTED]")
            .replace(hex64Regex, "[REDACTED]")
    }
}
