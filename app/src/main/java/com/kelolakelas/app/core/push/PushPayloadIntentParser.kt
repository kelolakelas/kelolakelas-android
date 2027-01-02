package com.kelolakelas.app.core.push

import android.content.Intent

object PushPayloadIntentParser {
    private val knownKeys = listOf(
        "type",
        "kind",
        "conversation_id",
        "tenant_id",
        "enrollment_id",
        "transaction_id",
        "schedule_request_id",
        "request_id",
    )

    fun parseExtras(intent: Intent?): Map<String, String> {
        val extras = intent?.extras ?: return emptyMap()
        val result = mutableMapOf<String, String>()
        for (key in knownKeys) {
            val value = extras.getString(key)?.trim()
            if (!value.isNullOrEmpty()) {
                result[key] = value
            }
        }
        return result
    }
}
