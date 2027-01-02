package com.kelolakelas.app.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ApiEnvelope<T>(
    val status: String = "success",
    val message: String? = null,
    val data: T? = null,
    val code: String? = null,
)
