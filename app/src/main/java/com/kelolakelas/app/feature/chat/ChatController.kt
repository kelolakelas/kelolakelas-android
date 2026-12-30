package com.kelolakelas.app.feature.chat

import com.kelolakelas.app.core.model.ChatMessageDto
import com.kelolakelas.app.core.model.ConversationDto
import com.kelolakelas.app.core.model.WsEventDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

sealed class PushDeepLinkTarget {
    data class ChatConversation(val conversationId: String, val tenantId: String? = null) : PushDeepLinkTarget()
    data class EnrollmentDetail(val enrollmentId: String?) : PushDeepLinkTarget()
    data class TransactionDetail(val transactionId: String?) : PushDeepLinkTarget()
    data class ScheduleRequestDetail(val requestId: String?, val tenantId: String? = null) : PushDeepLinkTarget()
}

data class PendingDraft(
    val text: String,
    val clientMessageId: String,
)

data class ChatInboxState(
    val isLoading: Boolean = false,
    val conversations: List<ConversationDto> = emptyList(),
    val activeConversation: ConversationDto? = null,
    val messages: List<ChatMessageDto> = emptyList(),
    val draftsByConversation: Map<String, PendingDraft> = emptyMap(),
    val error: String? = null,
) {
    val totalUnreadCount: Int
        get() = conversations.sumOf { it.unreadCount }

    val canComposeInActiveConversation: Boolean
        get() = activeConversation?.isReadOnlyNotification == false
}

class ChatController(
    private val api: KelolaKelasApiClient,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private val _state = MutableStateFlow(ChatInboxState())
    val state: StateFlow<ChatInboxState> = _state.asStateFlow()

    suspend fun loadInbox(page: Int = 1) {
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching { api.listConversations(page = page, pageSize = 50) }
            .onSuccess { list ->
                _state.value = _state.value.copy(isLoading = false, conversations = list)
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
            }
    }

    suspend fun openConversation(conversationId: String) {
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching {
            val conversation = api.getConversation(conversationId)
            val messages = api.listMessages(conversationId, limit = 50)
            conversation to messages
        }.onSuccess { (conversation, messages) ->
            _state.value = _state.value.copy(
                isLoading = false,
                activeConversation = conversation,
                messages = messages,
            )
            runCatching { api.markConversationRead(conversationId) }
            _state.value = _state.value.copy(
                conversations = _state.value.conversations.map {
                    if (it.id == conversationId) it.copy(unreadCount = 0) else it
                }
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
        }
    }

    suspend fun catchUpActiveConversation() {
        val activeId = _state.value.activeConversation?.id
        loadInbox()
        if (activeId != null) {
            runCatching { api.listMessages(activeId, limit = 50) }
                .onSuccess { fresh -> _state.value = _state.value.copy(messages = fresh) }
        }
    }

    /**
     * Retains the same `client_message_id` when a send fails offline so retries
     * are strictly idempotent and never create duplicate messages.
     */
    suspend fun sendText(conversationId: String, rawText: String): Boolean {
        val conversation = _state.value.activeConversation
            ?: _state.value.conversations.firstOrNull { it.id == conversationId }
        if (conversation?.isReadOnlyNotification == true) {
            _state.value = _state.value.copy(error = "Pesan sistem tidak dapat dibalas.")
            return false
        }
        val trimmed = rawText.trim()
        val codePoints = trimmed.codePointCount(0, trimmed.length)
        if (codePoints !in 1..MAX_USER_MESSAGE_CODE_POINTS) {
            _state.value = _state.value.copy(error = "Pesan harus antara 1 hingga 2000 karakter.")
            return false
        }

        val existingDraft = _state.value.draftsByConversation[conversationId]
        val clientMessageId = if (existingDraft != null && existingDraft.text == trimmed) {
            existingDraft.clientMessageId
        } else {
            idGenerator()
        }
        _state.value = _state.value.copy(
            draftsByConversation = _state.value.draftsByConversation + (
                conversationId to PendingDraft(trimmed, clientMessageId)
                ),
            error = null,
        )

        return runCatching {
            api.sendMessage(conversationId, trimmed, clientMessageId)
        }.fold(
            onSuccess = { saved ->
                val merged = (listOf(saved) + _state.value.messages).distinctBy { it.id }
                _state.value = _state.value.copy(
                    messages = merged,
                    draftsByConversation = _state.value.draftsByConversation - conversationId,
                )
                true
            },
            onFailure = { err ->
                // Preserve draft and clientMessageId for idempotent retry.
                _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun applyWsEvent(event: WsEventDto) {
        when (event.type) {
            "message.created" -> {
                val msg = event.message ?: return
                if (_state.value.activeConversation?.id == event.conversationId) {
                    val merged = (listOf(msg) + _state.value.messages).distinctBy { it.id }
                    _state.value = _state.value.copy(messages = merged)
                }
            }
            "conversation.read" -> {
                _state.value = _state.value.copy(
                    conversations = _state.value.conversations.map {
                        if (it.id == event.conversationId) it.copy(unreadCount = 0) else it
                    }
                )
            }
        }
    }

    fun clear() {
        _state.value = ChatInboxState()
    }

    companion object {
        const val MAX_USER_MESSAGE_CODE_POINTS = 2000

        fun routeFromPushPayload(data: Map<String, String>): PushDeepLinkTarget? {
            val kind = data["kind"]?.lowercase() ?: return null
            val tenantId = data["tenant_id"]?.takeIf { it.isNotBlank() }
            return when {
                kind == "chat_message" || kind == "system_notification" || kind == "payment_link" -> {
                    val convId = data["conversation_id"]?.takeIf { it.isNotBlank() } ?: return null
                    PushDeepLinkTarget.ChatConversation(convId, tenantId)
                }
                kind == "schedule_request" -> {
                    PushDeepLinkTarget.ScheduleRequestDetail(data["request_id"], tenantId)
                }
                kind.startsWith("billing_") -> {
                    if (!data["transaction_id"].isNullOrBlank()) {
                        PushDeepLinkTarget.TransactionDetail(data["transaction_id"])
                    } else {
                        PushDeepLinkTarget.EnrollmentDetail(data["enrollment_id"])
                    }
                }
                else -> null
            }
        }
    }
}
