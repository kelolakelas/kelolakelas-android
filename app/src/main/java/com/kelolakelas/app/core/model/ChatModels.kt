package com.kelolakelas.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ChatMessageDto(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_user_id") val senderUserId: String? = null,
    @SerialName("sender_kind") val senderKind: String,
    val body: String,
    @SerialName("client_message_id") val clientMessageId: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class ConversationDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String,
    val kind: String,
    @SerialName("subject_id") val subjectId: String? = null,
    @SerialName("parent_user_id") val parentUserId: String? = null,
    @SerialName("member_user_id") val memberUserId: String? = null,
    val context: JsonElement? = null,
    @SerialName("created_by_user_id") val createdByUserId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_message_at") val lastMessageAt: String? = null,
    @SerialName("last_message") val lastMessage: ChatMessageDto? = null,
    @SerialName("unread_count") val unreadCount: Int = 0,
) {
    val isReadOnlyNotification: Boolean
        get() = kind == "notification"
}

@Serializable
data class SendMessageRequest(
    val body: String,
    @SerialName("client_message_id") val clientMessageId: String,
)

@Serializable
data class CreateConversationRequest(
    val kind: String,
    @SerialName("subject_id") val subjectId: String? = null,
)

@Serializable
data class WsTicketResponse(
    val ticket: String,
    @SerialName("expires_at") val expiresAt: String,
)

@Serializable
data class WsEventDto(
    val type: String,
    @SerialName("conversation_id") val conversationId: String,
    val message: ChatMessageDto? = null,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("read_at") val readAt: String? = null,
)
