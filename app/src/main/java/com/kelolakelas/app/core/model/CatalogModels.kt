package com.kelolakelas.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

object FlexibleText {
    fun extract(element: JsonElement?): String {
        if (element == null) return ""
        return when (element) {
            is JsonPrimitive -> element.contentOrNull.orEmpty()
            is JsonObject -> {
                val text = (element["text"] as? JsonPrimitive)?.contentOrNull
                text ?: element.toString()
            }
            else -> element.toString()
        }
    }

    fun toJsonElement(text: String): JsonElement? {
        val trimmed = text.trim()
        return if (trimmed.isEmpty()) null else JsonPrimitive(trimmed)
    }
}

@Serializable
data class CatalogScheduleDto(
    val id: String,
    @SerialName("day_of_week") val dayOfWeek: Int = 1,
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    val location: String? = null,
    val capacity: Int = 0,
    @SerialName("available_slots") val availableSlots: Long = 0,
    @SerialName("is_available") val isAvailable: Boolean = true,
)

@Serializable
data class CatalogItemDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("tenant_name") val tenantName: String = "",
    @SerialName("tenant_address") val tenantAddress: String? = null,
    @SerialName("category_id") val categoryId: String = "",
    @SerialName("category_name") val categoryName: String = "",
    val name: String = "",
    val description: JsonElement? = null,
    val type: String = "group",
    val price: Long = 0,
    @SerialName("private_slot_limit") val privateSlotLimit: Int? = null,
    @SerialName("is_enrollable") val isEnrollable: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("rating_average") val ratingAverage: Double? = null,
    @SerialName("rating_count") val ratingCount: Long = 0,
    @SerialName("distance_km") val distanceKm: Double? = null,
    val schedules: List<CatalogScheduleDto> = emptyList(),
) {
    val descriptionText: String get() = FlexibleText.extract(description)
    val isPrivate: Boolean get() = type.equals("private", ignoreCase = true)
}

@Serializable
data class CatalogListDataDto(
    @SerialName("catalog_open") val catalogOpen: Boolean = true,
    val items: List<CatalogItemDto> = emptyList(),
    val pagination: PaginationMeta = PaginationMeta(),
)

@Serializable
data class ClassReviewDto(
    val rating: Int = 0,
    val comment: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class PublicTenantDto(
    val id: String,
    val name: String = "",
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

@Serializable
data class VoucherPreviewRequest(
    @SerialName("voucher_code") val voucherCode: String,
)

@Serializable
data class VoucherPreviewResponse(
    @SerialName("discount_amount") val discountAmount: Long = 0,
    @SerialName("gross_amount") val grossAmount: Long = 0,
)

@Serializable
data class EnrollmentCheckoutRequest(
    @SerialName("student_id") val studentId: String,
    @SerialName("billing_cycle") val billingCycle: String,
    @SerialName("schedule_id") val scheduleId: String? = null,
    @SerialName("payment_method") val paymentMethod: String? = null,
    @SerialName("voucher_code") val voucherCode: String? = null,
)

@Serializable
data class EnrollmentPaymentDto(
    @SerialName("transaction_id") val transactionId: String,
    @SerialName("checkout_session_url") val checkoutSessionUrl: String? = null,
    @SerialName("gross_amount") val grossAmount: Long = 0,
    val status: String = "pending",
    @SerialName("payment_method") val paymentMethod: String? = null,
    @SerialName("va_number") val vaNumber: String? = null,
    @SerialName("qr_string") val qrString: String? = null,
    @SerialName("app_url") val appUrl: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class EnrollmentCheckoutResponse(
    val enrollment: EnrollmentDto,
    val payment: EnrollmentPaymentDto,
)

@Serializable
data class CreateScheduleRequestPayload(
    @SerialName("student_id") val studentId: String,
    @SerialName("billing_cycle") val billingCycle: String,
    @SerialName("payment_method") val paymentMethod: String? = null,
    val slots: List<ScheduleSlotDto>,
    val note: String? = null,
)

@Serializable
data class SubmitReviewRequest(
    val rating: Int,
    val comment: String,
)
