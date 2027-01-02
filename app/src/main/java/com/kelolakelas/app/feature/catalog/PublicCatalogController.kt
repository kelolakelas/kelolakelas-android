package com.kelolakelas.app.feature.catalog

import com.kelolakelas.app.core.model.CatalogItemDto
import com.kelolakelas.app.core.model.ClassReviewDto
import com.kelolakelas.app.core.model.CreateScheduleRequestPayload
import com.kelolakelas.app.core.model.EnrollmentCheckoutRequest
import com.kelolakelas.app.core.model.EnrollmentCheckoutResponse
import com.kelolakelas.app.core.model.PublicTenantDto
import com.kelolakelas.app.core.model.ScheduleRequestDto
import com.kelolakelas.app.core.model.ScheduleSlotDto
import com.kelolakelas.app.core.model.VoucherPreviewResponse
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class CatalogState(
    val isLoading: Boolean = false,
    val catalogOpen: Boolean = true,
    val items: List<CatalogItemDto> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 0,
    val search: String = "",
    val typeFilter: String? = null,
    val sort: String = "newest",
    val minPrice: String = "",
    val maxPrice: String = "",
    val activeDetail: CatalogItemDto? = null,
    val reviews: List<ClassReviewDto> = emptyList(),
    val reviewsPage: Int = 1,
    val hasMoreReviews: Boolean = false,
    val publicTenant: PublicTenantDto? = null,
    val tenantClasses: List<CatalogItemDto> = emptyList(),
    val voucherPreview: VoucherPreviewResponse? = null,
    val voucherError: String? = null,
    val lastCheckout: EnrollmentCheckoutResponse? = null,
    val lastScheduleRequest: ScheduleRequestDto? = null,
    val feedbackMessage: String? = null,
    val error: String? = null,
) {
    val hasMore: Boolean get() = page < totalPages
}

class PublicCatalogController(
    private val api: KelolaKelasApiClient,
    private val idempotencyKeyGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private val _state = MutableStateFlow(CatalogState())
    val state: StateFlow<CatalogState> = _state.asStateFlow()

    // Preserves idempotency key per logical checkout attempt so retries never double-charge.
    private var pendingCheckoutSignature: String? = null
    private var pendingCheckoutKey: String? = null

    suspend fun loadCatalog(
        page: Int = 1,
        search: String = _state.value.search,
        typeFilter: String? = _state.value.typeFilter,
        sort: String = _state.value.sort,
        minPrice: String = _state.value.minPrice,
        maxPrice: String = _state.value.maxPrice,
    ) {
        _state.value = _state.value.copy(
            isLoading = true,
            error = null,
            search = search,
            typeFilter = typeFilter,
            sort = sort,
            minPrice = minPrice,
            maxPrice = maxPrice,
        )
        runCatching {
            api.listCatalogClasses(
                page = page,
                pageSize = 12,
                search = search.takeIf { it.isNotBlank() },
                type = typeFilter?.takeIf { it.isNotBlank() },
                minPrice = minPrice.trim().toLongOrNull()?.takeIf { it >= 0 },
                maxPrice = maxPrice.trim().toLongOrNull()?.takeIf { it >= 0 },
                sort = sort,
            )
        }.onSuccess { data ->
            val merged = if (page <= 1) data.items else (_state.value.items + data.items).distinctBy { it.id }
            _state.value = _state.value.copy(
                isLoading = false,
                catalogOpen = data.catalogOpen,
                items = merged,
                page = data.pagination.page,
                totalPages = data.pagination.totalPages,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun openClassDetail(classId: String) {
        _state.value = _state.value.copy(
            isLoading = true,
            error = null,
            voucherPreview = null,
            voucherError = null,
            lastCheckout = null,
            lastScheduleRequest = null,
            feedbackMessage = null,
        )
        runCatching {
            val detail = api.getCatalogClass(classId)
            val reviews = api.listClassReviews(classId, page = 1, pageSize = 10)
            detail to reviews
        }.onSuccess { (detail, reviews) ->
            _state.value = _state.value.copy(
                isLoading = false,
                activeDetail = detail,
                reviews = reviews.items,
                reviewsPage = reviews.pagination.page,
                hasMoreReviews = reviews.pagination.page < reviews.pagination.totalPages,
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun loadMoreReviews() {
        val classId = _state.value.activeDetail?.id ?: return
        if (!_state.value.hasMoreReviews || _state.value.isLoading) return
        val nextPage = _state.value.reviewsPage + 1
        runCatching { api.listClassReviews(classId, page = nextPage, pageSize = 10) }
            .onSuccess { page ->
                _state.value = _state.value.copy(
                    reviews = _state.value.reviews + page.items,
                    reviewsPage = page.pagination.page,
                    hasMoreReviews = page.pagination.page < page.pagination.totalPages,
                )
            }
            .onFailure { err ->
                _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
            }
    }

    fun closeClassDetail() {
        pendingCheckoutSignature = null
        pendingCheckoutKey = null
        _state.value = _state.value.copy(
            activeDetail = null,
            reviews = emptyList(),
            voucherPreview = null,
            voucherError = null,
            lastCheckout = null,
            lastScheduleRequest = null,
            feedbackMessage = null,
        )
    }

    suspend fun openPublicTenant(tenantId: String) {
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching {
            val tenant = api.getPublicTenant(tenantId)
            val classes = api.listCatalogClasses(page = 1, pageSize = 20, tenantId = tenantId)
            tenant to classes.items
        }.onSuccess { (tenant, classes) ->
            _state.value = _state.value.copy(isLoading = false, publicTenant = tenant, tenantClasses = classes)
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    fun closePublicTenant() {
        _state.value = _state.value.copy(publicTenant = null, tenantClasses = emptyList())
    }

    suspend fun previewVoucher(classId: String, voucherCode: String) {
        val trimmed = voucherCode.trim()
        if (trimmed.isEmpty()) {
            _state.value = _state.value.copy(voucherPreview = null, voucherError = null)
            return
        }
        _state.value = _state.value.copy(voucherError = null, voucherPreview = null)
        runCatching { api.previewVoucher(classId, trimmed) }
            .onSuccess { preview ->
                _state.value = _state.value.copy(voucherPreview = preview, voucherError = null)
            }
            .onFailure { err ->
                _state.value = _state.value.copy(voucherPreview = null, voucherError = ErrorMapper.userMessage(err))
            }
    }

    suspend fun checkoutGroupClass(
        classId: String,
        studentId: String,
        scheduleId: String,
        billingCycle: String,
        paymentMethod: String,
        voucherCode: String?,
    ): EnrollmentCheckoutResponse? {
        val normalizedVoucher = voucherCode?.trim()?.takeIf { it.isNotEmpty() }
        val signature = "$classId|$studentId|$scheduleId|$billingCycle|$paymentMethod|${normalizedVoucher.orEmpty()}"
        val key = if (pendingCheckoutSignature == signature && pendingCheckoutKey != null) {
            pendingCheckoutKey!!
        } else {
            val generated = idempotencyKeyGenerator()
            pendingCheckoutSignature = signature
            pendingCheckoutKey = generated
            generated
        }
        _state.value = _state.value.copy(isLoading = true, error = null, feedbackMessage = null)
        return runCatching {
            api.createGroupEnrollment(
                classId = classId,
                payload = EnrollmentCheckoutRequest(
                    studentId = studentId,
                    billingCycle = billingCycle,
                    scheduleId = scheduleId,
                    paymentMethod = paymentMethod,
                    voucherCode = normalizedVoucher,
                ),
                idempotencyKey = key,
            )
        }.fold(
            onSuccess = { response ->
                pendingCheckoutSignature = null
                pendingCheckoutKey = null
                _state.value = _state.value.copy(
                    isLoading = false,
                    lastCheckout = response,
                    feedbackMessage = "Pendaftaran berhasil dibuat. Lanjutkan pembayaran.",
                )
                response
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                null
            },
        )
    }

    suspend fun submitPrivateScheduleRequest(
        classId: String,
        studentId: String,
        billingCycle: String,
        paymentMethod: String,
        slots: List<ScheduleSlotDto>,
        note: String?,
    ): ScheduleRequestDto? {
        if (slots.isEmpty()) {
            _state.value = _state.value.copy(error = "Tambahkan minimal 1 usulan slot jadwal.")
            return null
        }
        _state.value = _state.value.copy(isLoading = true, error = null, feedbackMessage = null)
        return runCatching {
            api.createScheduleRequest(
                classId = classId,
                payload = CreateScheduleRequestPayload(
                    studentId = studentId,
                    billingCycle = billingCycle,
                    paymentMethod = paymentMethod,
                    slots = slots,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                ),
            )
        }.fold(
            onSuccess = { created ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    lastScheduleRequest = created,
                    feedbackMessage = "Pengajuan jadwal privat berhasil dikirim. Menunggu persetujuan lembaga.",
                )
                created
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                null
            },
        )
    }

    fun clear() {
        pendingCheckoutSignature = null
        pendingCheckoutKey = null
        _state.value = CatalogState()
    }
}
