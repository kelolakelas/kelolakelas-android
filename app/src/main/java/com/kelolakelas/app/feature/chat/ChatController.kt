package com.kelolakelas.app.feature.chat

import com.kelolakelas.app.core.formatting.KelolaKelasFormatters
import com.kelolakelas.app.core.model.ChatMessageDto
import com.kelolakelas.app.core.model.ConversationDto
import com.kelolakelas.app.core.model.WsEventDto
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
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
    val isLoadingOlder: Boolean = false,
    val conversations: List<ConversationDto> = emptyList(),
    val inboxPage: Int = 1,
    val hasMoreConversations: Boolean = false,
    val activeConversation: ConversationDto? = null,
    val messages: List<ChatMessageDto> = emptyList(),
    val hasMoreOlderMessages: Boolean = false,
    val draftsByConversation: Map<String, PendingDraft> = emptyMap(),
    val error: String? = null,
) {
    val totalUnreadCount: Int
        get() = conversations.sumOf { it.unreadCount }

    val unreadBadgeText: String?
        get() = when {
            totalUnreadCount <= 0 -> null
            totalUnreadCount > 99 -> "99+"
            else -> totalUnreadCount.toString()
        }

    val canComposeInActiveConversation: Boolean
        get() = activeConversation?.isReadOnlyNotification == false
}

class ChatController(
    private val api: KelolaKelasApiClient,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val pageSize: Int = 50,
    private val messagePageSize: Int = 50,
) {
    private val _state = MutableStateFlow(ChatInboxState())
    val state: StateFlow<ChatInboxState> = _state.asStateFlow()

    suspend fun loadInbox(page: Int = 1) {
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching { api.listConversations(page = page, pageSize = pageSize) }
            .onSuccess { list ->
                val merged = if (page <= 1) list else (_state.value.conversations + list).distinctBy { it.id }
                _state.value = _state.value.copy(
                    isLoading = false,
                    conversations = merged,
                    inboxPage = page,
                    hasMoreConversations = list.size >= pageSize,
                )
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
            }
    }

    suspend fun loadMoreConversations() {
        if (_state.value.isLoading || !_state.value.hasMoreConversations) return
        loadInbox(page = _state.value.inboxPage + 1)
    }

    suspend fun openConversation(conversationId: String) {
        _state.value = _state.value.copy(isLoading = true, error = null)
        runCatching {
            val conversation = api.getConversation(conversationId)
            val messages = api.listMessages(conversationId, limit = messagePageSize)
            conversation to messages
        }.onSuccess { (conversation, rawMessages) ->
            val ordered = sortChronological(rawMessages)
            _state.value = _state.value.copy(
                isLoading = false,
                activeConversation = conversation,
                messages = ordered,
                hasMoreOlderMessages = rawMessages.size >= messagePageSize,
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

    suspend fun createOrOpenConversation(kind: String, subjectId: String? = null): Boolean {
        _state.value = _state.value.copy(isLoading = true, error = null)
        return runCatching { api.createConversation(kind = kind, subjectId = subjectId) }.fold(
            onSuccess = { conversation ->
                val updatedList = (listOf(conversation) + _state.value.conversations).distinctBy { it.id }
                _state.value = _state.value.copy(conversations = updatedList)
                openConversation(conversation.id)
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    suspend fun loadOlderMessages() {
        val activeId = _state.value.activeConversation?.id ?: return
        val oldestId = _state.value.messages.firstOrNull()?.id ?: return
        if (_state.value.isLoadingOlder || !_state.value.hasMoreOlderMessages) return

        _state.value = _state.value.copy(isLoadingOlder = true, error = null)
        runCatching { api.listMessages(activeId, limit = messagePageSize, before = oldestId) }
            .onSuccess { older ->
                val merged = sortChronological((older + _state.value.messages).distinctBy { it.id })
                _state.value = _state.value.copy(
                    isLoadingOlder = false,
                    messages = merged,
                    hasMoreOlderMessages = older.size >= messagePageSize,
                )
            }
            .onFailure { err ->
                _state.value = _state.value.copy(isLoadingOlder = false, error = ErrorMapper.userMessage(err))
            }
    }

    fun closeActiveConversation() {
        _state.value = _state.value.copy(
            activeConversation = null,
            messages = emptyList(),
            hasMoreOlderMessages = false,
            error = null,
        )
    }

    suspend fun catchUpActiveConversation() {
        val activeId = _state.value.activeConversation?.id
        loadInbox(page = 1)
        if (activeId != null) {
            runCatching { api.listMessages(activeId, limit = messagePageSize) }
                .onSuccess { fresh ->
                    val merged = sortChronological((_state.value.messages + fresh).distinctBy { it.id })
                    _state.value = _state.value.copy(messages = merged)
                }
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
                val merged = sortChronological((_state.value.messages + saved).distinctBy { it.id })
                val updatedConversations = _state.value.conversations.map {
                    if (it.id == conversationId) {
                        it.copy(lastMessage = saved, lastMessageAt = saved.createdAt)
                    } else {
                        it
                    }
                }
                _state.value = _state.value.copy(
                    messages = merged,
                    conversations = updatedConversations,
                    draftsByConversation = _state.value.draftsByConversation - conversationId,
                )
                true
            },
            onFailure = { err ->
                _state.value = _state.value.copy(error = ErrorMapper.userMessage(err))
                false
            },
        )
    }

    fun applyWsEvent(event: WsEventDto) {
        when (event.type) {
            "message.created" -> {
                val msg = event.message ?: return
                val isActive = _state.value.activeConversation?.id == event.conversationId
                val updatedMessages = if (isActive) {
                    sortChronological((_state.value.messages + msg).distinctBy { it.id })
                } else {
                    _state.value.messages
                }
                var found = false
                val updatedConversations = _state.value.conversations.map { conv ->
                    if (conv.id == event.conversationId) {
                        found = true
                        conv.copy(
                            lastMessage = msg,
                            lastMessageAt = msg.createdAt,
                            unreadCount = if (isActive) 0 else conv.unreadCount + 1,
                        )
                    } else {
                        conv
                    }
                }
                val sortedConversations = if (found) {
                    updatedConversations.sortedByDescending { parseTimestamp(it.lastMessageAt ?: it.createdAt) }
                } else {
                    updatedConversations
                }
                _state.value = _state.value.copy(
                    messages = updatedMessages,
                    conversations = sortedConversations,
                )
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

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun clear() {
        _state.value = ChatInboxState()
    }

    companion object {
        const val MAX_USER_MESSAGE_CODE_POINTS = 2000

        private fun parseTimestamp(raw: String?): Instant =
            raw?.let { KelolaKelasFormatters.parseRfc3339(it) } ?: Instant.EPOCH

        fun sortChronological(messages: List<ChatMessageDto>): List<ChatMessageDto> =
            messages.sortedBy { parseTimestamp(it.createdAt) }

        fun routeFromPushPayload(data: Map<String, String>): PushDeepLinkTarget? {
            val kind = (data["kind"] ?: data["type"])?.lowercase() ?: return null
            val tenantId = data["tenant_id"]?.takeIf { it.isNotBlank() }
            return when {
                kind == "chat_message" || kind == "system_notification" || kind == "payment_link" -> {
                    val convId = data["conversation_id"]?.takeIf { it.isNotBlank() } ?: return null
                    PushDeepLinkTarget.ChatConversation(convId, tenantId)
                }
                kind == "schedule_request" -> {
                    val reqId = data["request_id"] ?: data["schedule_request_id"]
                    PushDeepLinkTarget.ScheduleRequestDetail(reqId, tenantId)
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
