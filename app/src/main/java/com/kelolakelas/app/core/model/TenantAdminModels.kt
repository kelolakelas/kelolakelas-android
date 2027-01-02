package com.kelolakelas.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// --- Overview & Sales Summary ---

@Serializable
data class CurrencySalesTotalDto(
    val currency: String = "IDR",
    @SerialName("transaction_count") val transactionCount: Long = 0,
    @SerialName("gross_amount") val grossAmount: Long = 0,
    @SerialName("net_amount") val netAmount: Long = 0,
)

@Serializable
data class SalesSummaryDto(
    val from: String = "",
    val to: String = "",
    val totals: List<CurrencySalesTotalDto> = emptyList(),
)

// --- Categories, Classes & Schedules ---

@Serializable
data class CategoryDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    val name: String = "",
    val description: JsonElement? = null,
    @SerialName("created_at") val createdAt: String? = null,
) {
    val descriptionText: String get() = FlexibleText.extract(description)
}

@Serializable
data class CreateCategoryRequest(
    val name: String,
    val description: JsonElement? = null,
)

@Serializable
data class UpdateCategoryRequest(
    val name: String? = null,
    val description: JsonElement? = null,
)

@Serializable
data class ClassCategoryRefDto(
    val id: String,
    val name: String = "",
)

@Serializable
data class ClassEntityDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("category_id") val categoryId: String = "",
    val name: String = "",
    val description: JsonElement? = null,
    val type: String = "group",
    val price: Long = 0,
    @SerialName("private_slot_limit") val privateSlotLimit: Int? = null,
    @SerialName("is_published") val isPublished: Boolean = false,
    @SerialName("enrollment_status") val enrollmentStatus: String = "open",
    @SerialName("created_at") val createdAt: String? = null,
    val category: ClassCategoryRefDto? = null,
    @SerialName("teacher_ids") val teacherIds: List<String> = emptyList(),
) {
    val descriptionText: String get() = FlexibleText.extract(description)
    val isPrivate: Boolean get() = type.equals("private", ignoreCase = true)
}

@Serializable
data class NewClassPayload(
    val name: String,
    val type: String,
    val price: Long,
    val description: JsonElement? = null,
    @SerialName("private_slot_limit") val privateSlotLimit: Int? = null,
    @SerialName("is_published") val isPublished: Boolean? = null,
    @SerialName("enrollment_status") val enrollmentStatus: String? = null,
)

@Serializable
data class CreateClassWithCategoryRequest(
    @SerialName("category_id") val categoryId: String? = null,
    val category: CreateCategoryRequest? = null,
    @SerialName("class") val classPayload: NewClassPayload,
    @SerialName("teacher_ids") val teacherIds: List<String>,
    val schedules: List<ScheduleItemRequest>? = null,
)

@Serializable
data class ClassWithCategoryResponse(
    @SerialName("class") val classEntity: ClassEntityDto,
    val category: CategoryDto,
    val schedules: List<ClassScheduleDto>? = null,
    val sessions: List<SessionDto>? = null,
)

@Serializable
data class UpdateClassRequest(
    @SerialName("category_id") val categoryId: String? = null,
    val category: CreateCategoryRequest? = null,
    val name: String? = null,
    val price: Long? = null,
    val description: JsonElement? = null,
    @SerialName("private_slot_limit") val privateSlotLimit: Int? = null,
    @SerialName("is_published") val isPublished: Boolean? = null,
    @SerialName("enrollment_status") val enrollmentStatus: String? = null,
    @SerialName("teacher_ids") val teacherIds: List<String>? = null,
)

@Serializable
data class PublishClassRequest(
    @SerialName("is_published") val isPublished: Boolean,
)

@Serializable
data class ClassScheduleDto(
    val id: String,
    @SerialName("class_id") val classId: String = "",
    @SerialName("enrollment_id") val enrollmentId: String? = null,
    @SerialName("tutor_id") val tutorId: String? = null,
    val capacity: Int = 1,
    val location: String? = null,
    @SerialName("day_of_week") val dayOfWeek: Int = 1,
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("class") val classEntity: ClassEntityDto? = null,
)

@Serializable
data class ScheduleItemRequest(
    @SerialName("day_of_week") val dayOfWeek: Int,
    @SerialName("start_time") val startTime: String,
    @SerialName("end_time") val endTime: String,
    val capacity: Int,
    @SerialName("tutor_id") val tutorId: String? = null,
    val location: String? = null,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("enrollment_id") val enrollmentId: String? = null,
)

@Serializable
data class CreateSchedulesRequest(
    @SerialName("class_id") val classId: String,
    val schedules: List<ScheduleItemRequest>,
)

@Serializable
data class CreateSchedulesResponse(
    val schedules: List<ClassScheduleDto> = emptyList(),
    val sessions: List<SessionDto>? = null,
)

@Serializable
data class PermanentScheduleUpdateRequest(
    @SerialName("old_schedule_id") val oldScheduleId: String,
    @SerialName("new_day_of_week") val newDayOfWeek: Int,
    @SerialName("new_start_time") val newStartTime: String,
    @SerialName("new_end_time") val newEndTime: String,
    @SerialName("new_capacity") val newCapacity: Int? = null,
    @SerialName("new_location") val newLocation: String? = null,
    @SerialName("new_tutor_id") val newTutorId: String? = null,
    @SerialName("effective_date") val effectiveDate: String,
)

@Serializable
data class PermanentScheduleUpdateResponse(
    @SerialName("old_schedule") val oldSchedule: ClassScheduleDto,
    @SerialName("new_schedule") val newSchedule: ClassScheduleDto,
    @SerialName("new_sessions") val newSessions: List<SessionDto>? = null,
)

@Serializable
data class PermanentTutorUpdateRequest(
    @SerialName("schedule_id") val scheduleId: String,
    @SerialName("new_tutor_id") val newTutorId: String,
    @SerialName("effective_date") val effectiveDate: String,
)

@Serializable
data class PermanentTutorUpdateResponse(
    @SerialName("old_schedule") val oldSchedule: ClassScheduleDto,
    @SerialName("new_schedule") val newSchedule: ClassScheduleDto,
)

// --- Vouchers ---

@Serializable
data class VoucherDto(
    val id: String,
    val code: String = "",
    @SerialName("discount_type") val discountType: String = "percentage",
    @SerialName("discount_value") val discountValue: Double = 0.0,
    @SerialName("max_discount_amount") val maxDiscountAmount: Long? = null,
    @SerialName("min_transaction_amount") val minTransactionAmount: Long = 0,
    @SerialName("max_uses") val maxUses: Int? = null,
    @SerialName("current_uses") val currentUses: Int = 0,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class CreateVoucherRequest(
    val code: String,
    @SerialName("discount_type") val discountType: String,
    @SerialName("discount_value") val discountValue: Double,
    @SerialName("max_discount_amount") val maxDiscountAmount: Long? = null,
    @SerialName("min_transaction_amount") val minTransactionAmount: Long = 0,
    @SerialName("max_uses") val maxUses: Int? = null,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class UpdateVoucherRequest(
    val code: String? = null,
    @SerialName("discount_type") val discountType: String? = null,
    @SerialName("discount_value") val discountValue: Double? = null,
    @SerialName("max_discount_amount") val maxDiscountAmount: Long? = null,
    @SerialName("min_transaction_amount") val minTransactionAmount: Long? = null,
    @SerialName("max_uses") val maxUses: Int? = null,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("is_active") val isActive: Boolean? = null,
)

// --- Refunds ---

@Serializable
data class RefundTransactionRequest(
    val reason: String,
    @SerialName("transfer_reference") val transferReference: String,
)

@Serializable
data class TransactionRefundDto(
    @SerialName("transaction_id") val transactionId: String,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("actor_id") val actorId: String = "",
    val reason: String = "",
    @SerialName("transfer_reference") val transferReference: String = "",
    @SerialName("created_at") val createdAt: String? = null,
)

// --- Finance ---

@Serializable
data class WalletDto(
    @SerialName("available_balance") val availableBalance: Long = 0,
    @SerialName("pending_balance") val pendingBalance: Long = 0,
)

@Serializable
data class LedgerEntryDto(
    val id: String,
    @SerialName("reference_id") val referenceId: String = "",
    @SerialName("reference_type") val referenceType: String = "",
    val amount: Long = 0,
    @SerialName("entry_type") val entryType: String = "",
    val description: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class BankAccountDto(
    val id: String,
    @SerialName("bank_code") val bankCode: String = "",
    @SerialName("account_number") val accountNumber: String = "",
    @SerialName("account_name") val accountName: String = "",
    @SerialName("is_primary") val isPrimary: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class BankAccountListDataDto(
    val items: List<BankAccountDto> = emptyList(),
)

@Serializable
data class CreateBankAccountRequest(
    @SerialName("bank_code") val bankCode: String,
    @SerialName("account_number") val accountNumber: String,
    @SerialName("account_name") val accountName: String,
    @SerialName("is_primary") val isPrimary: Boolean = false,
)

@Serializable
data class UpdateBankAccountRequest(
    @SerialName("bank_code") val bankCode: String? = null,
    @SerialName("account_number") val accountNumber: String? = null,
    @SerialName("account_name") val accountName: String? = null,
)

@Serializable
data class WithdrawalDto(
    val id: String,
    val amount: Long = 0,
    @SerialName("admin_fee") val adminFee: Long = 0,
    @SerialName("net_amount") val netAmount: Long = 0,
    val status: String = "requested",
    @SerialName("bank_code") val bankCode: String = "",
    @SerialName("account_name") val accountName: String = "",
    @SerialName("account_number") val accountNumber: String = "",
    @SerialName("requested_at") val requestedAt: String? = null,
    @SerialName("processed_at") val processedAt: String? = null,
    @SerialName("cancelled_at") val cancelledAt: String? = null,
    @SerialName("decided_at") val decidedAt: String? = null,
    @SerialName("transfer_reference") val transferReference: String? = null,
    @SerialName("reject_reason") val rejectReason: String? = null,
)

@Serializable
data class CreateWithdrawalRequest(
    val amount: Long,
    @SerialName("idempotency_key") val idempotencyKey: String,
    @SerialName("bank_account_id") val bankAccountId: String? = null,
)

// --- Members, Creator Requests, Roles & Permissions ---

@Serializable
data class PermissionDto(
    val id: String,
    val name: String,
    val description: String? = null,
)

@Serializable
data class RoleDto(
    val id: String,
    val name: String,
    val description: String? = null,
    @SerialName("tenant_id") val tenantId: String? = null,
    @SerialName("is_system_role") val isSystemRole: Boolean = false,
    val permissions: List<PermissionDto> = emptyList(),
)

@Serializable
data class CreateRoleRequest(
    val name: String,
    val description: String = "",
    @SerialName("permission_ids") val permissionIds: List<String>,
)

@Serializable
data class UpdateRoleRequest(
    val name: String,
    val description: String = "",
    @SerialName("permission_ids") val permissionIds: List<String>,
)

@Serializable
data class MemberRoleRefDto(
    val id: String,
    val name: String = "",
    @SerialName("is_system_role") val isSystemRole: Boolean = false,
    val permissions: List<PermissionDto>? = null,
)

@Serializable
data class MemberDto(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("first_name") val firstName: String = "",
    @SerialName("last_name") val lastName: String = "",
    val email: String = "",
    val phone: String? = null,
    val status: String = "active",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val role: MemberRoleRefDto? = null,
) {
    val fullName: String
        get() = "$firstName $lastName".trim().ifEmpty { email }
}

@Serializable
data class UpdateMemberRoleRequest(
    @SerialName("role_id") val roleId: String,
)

@Serializable
data class CreatorRequestDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("requester_user_id") val requesterUserId: String = "",
    @SerialName("target_email") val targetEmail: String = "",
    @SerialName("target_user_id") val targetUserId: String? = null,
    val reason: String = "",
    val status: String = "pending",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("decided_at") val decidedAt: String? = null,
    @SerialName("rejection_reason") val rejectionReason: String? = null,
)

@Serializable
data class CreateCreatorRequestPayload(
    @SerialName("target_email") val targetEmail: String,
    val reason: String,
    @SerialName("target_user_id") val targetUserId: String? = null,
)

// --- Tenant Settings & Location ---

@Serializable
data class TenantSettingsDto(
    val id: String = "",
    val name: String = "",
    val status: String = "",
    val phone: String? = null,
    val address: String? = null,
    @SerialName("address_formatted") val addressFormatted: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("google_place_id") val googlePlaceId: String? = null,
    @SerialName("location_updated_at") val locationUpdatedAt: String? = null,
    val about: JsonElement? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    val aboutText: String get() = FlexibleText.extract(about)
}

@Serializable
data class UpdateTenantSettingsRequest(
    val name: String,
    val phone: String? = null,
    val address: String? = null,
    val about: JsonElement? = null,
)

@Serializable
data class TenantLocationDto(
    val address: String = "",
    @SerialName("address_formatted") val addressFormatted: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("google_place_id") val googlePlaceId: String? = null,
    @SerialName("location_accuracy_meters") val locationAccuracyMeters: Double? = null,
    @SerialName("location_updated_at") val locationUpdatedAt: String? = null,
)

@Serializable
data class UpdateTenantLocationRequest(
    val address: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("google_place_id") val googlePlaceId: String? = null,
)
