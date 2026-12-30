package com.kelolakelas.app.core.formatting

import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object KelolaKelasFormatters {
    val wibZone: ZoneId = ZoneId.of("Asia/Jakarta")
    val indonesianLocale: Locale = Locale("in", "ID")

    private val dateFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", indonesianLocale)
        .withZone(wibZone)

    private val dateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm 'WIB'", indonesianLocale)
        .withZone(wibZone)

    fun parseRfc3339(raw: String): Instant? = runCatching { Instant.parse(raw) }.getOrNull()

    fun formatDateWib(instant: Instant): String = dateFormatter.format(instant)

    fun formatDateTimeWib(instant: Instant): String = dateTimeFormatter.format(instant)

    fun formatRupiah(amount: Long): String {
        val numberFormat = NumberFormat.getIntegerInstance(Locale.GERMANY) // dot grouping separator
        val formatted = numberFormat.format(abs(amount))
        return if (amount < 0) "-Rp $formatted" else "Rp $formatted"
    }
}
