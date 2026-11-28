package com.tumba.ai.ui.chat

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tumba.ai.R
import com.tumba.ai.core.ProviderIds
import com.tumba.ai.core.toConversationTitle
import com.tumba.ai.data.ai.local.LocalEngineStatus
import com.tumba.ai.data.ai.local.LocalInferenceEngine
import com.tumba.ai.data.files.AttachmentException
import com.tumba.ai.data.files.AttachmentStore
import com.tumba.ai.domain.ai.AIRepository
import com.tumba.ai.domain.ai.AiError
import com.tumba.ai.domain.ai.AiException
import com.tumba.ai.domain.ai.AiMessage
import com.tumba.ai.domain.ai.StreamEvent
import com.tumba.ai.domain.model.AppSettings
import com.tumba.ai.domain.model.ActiveModel
import com.tumba.ai.domain.model.Conversation
import com.tumba.ai.domain.model.Message
import com.tumba.ai.domain.model.MessageRole
import com.tumba.ai.domain.model.MessageStatus
import com.tumba.ai.domain.model.ModelInfo
import com.tumba.ai.domain.model.PendingAttachment
import com.tumba.ai.domain.repository.ApiKeyRepository
import com.tumba.ai.domain.repository.ConversationRepository
import com.tumba.ai.domain.repository.NewAttachment
import com.tumba.ai.domain.repository.SettingsRepository
import com.tumba.ai.ui.util.buildTranscript
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val conversationRepository: ConversationRepository,
    private val aiRepository: AIRepository,
    private val settingsRepository: SettingsRepository,
    private val apiKeys: ApiKeyRepository,
    private val attachmentStore: AttachmentStore,
    private val engine: LocalInferenceEngine,
) : ViewModel() {

    private val initialConversationId: Long? =
        (savedStateHandle.get<Long>(ARG_CONVERSATION_ID) ?: -1L).takeIf { it > 0L }

    private val conversationIdFlow = MutableStateFlow(initialConversationId)

    private val _state = MutableStateFlow(
        ChatUiState(
            conversationId = initialConversationId,
            isLoading = initialConversationId != null,
        ),
    )
    val state = _state.asStateFlow()

    /**
     * Live text of the answer currently being generated.
     *
     * Deliberately kept outside [ChatUiState]: it changes on every streamed delta, and hoisting
     * it into the screen state made the whole chat (header, composer, error card, list) recompose
     * on each token. Only the streaming bubble reads this flow, and updates are throttled below
     * so bursts of tokens cannot outpace the display refresh rate.
     */
    private val _streamingText = MutableStateFlow("")
    val streamingText = _streamingText.asStateFlow()

    private var generationJob: kotlinx.coroutines.Job? = null

    init {
        observeConversationArgument()
        observeMessages()
        observeConversation()
        observeSettings()
        recoverInterruptedStreams()
        refreshAvailableModels()
    }

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value) }
    }

    fun onSuggestionSelected(text: String) {
        _state.update { it.copy(input = text) }
    }

    /** Refreshes the compact model picker. Called when it is opened, so new local models appear. */
    fun refreshAvailableModels() {
        viewModelScope.launch {
            runCatching { aiRepository.availableModels() }
                .onSuccess { models ->
                    _state.update { it.copy(availableModels = models) }
                }
        }
    }

    fun onSelectModel(model: ModelInfo) {
        viewModelScope.launch {
            settingsRepository.setActiveModel(
                ActiveModel(providerId = model.providerId, modelId = model.id),
            )
        }
    }

    /**
     * Rewrites a user message, drops everything that followed it and regenerates the answer.
     * This keeps the stored history consistent with what the model sees on the next request.
     */
    fun onEditMessage(messageId: Long, newText: String) {
        val snapshot = _state.value
        if (snapshot.isStreaming) return
        val conversationId = snapshot.conversationId ?: return
        val model = snapshot.activeModel ?: return
        val text = newText.trim()
        if (text.isEmpty()) return
        if (!credentialsReady(model)) return

        generationJob = viewModelScope.launch {
            try {
                conversationRepository.updateMessage(
                    messageId = messageId,
                    content = text,
                    status = MessageStatus.COMPLETE,
                )
                conversationRepository.getMessages(conversationId)
                    .filter { it.id > messageId }
                    .forEach { conversationRepository.deleteMessage(it.id) }
                executeGeneration(conversationId, model)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) { _state.update { it.copy(isStreaming = false) } }
                throw cancelled
            } catch (throwable: Throwable) {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        error = (throwable as? AiException)?.error
                            ?: AiError.Unknown(throwable.message),
                        errorProviderId = model.providerId,
                    )
                }
            }
        }
    }

    fun onAddAttachment(uri: Uri) {
        val model = _state.value.activeModel
        if (model != null && !model.capabilities.supportsImages) {
            _state.update {
                it.copy(error = AiError.ImagesNotSupported, errorProviderId = model.providerId)
            }
            return
        }
        viewModelScope.launch {
            try {
                val attachment = attachmentStore.importImage(uri)
                val current = _state.value.attachments
                val totalBytes = current.sumOf { it.sizeBytes } + attachment.sizeBytes
                if (current.size >= MAX_ATTACHMENTS || totalBytes > MAX_TOTAL_ATTACHMENT_BYTES) {
                    attachmentStore.delete(attachment.path)
                    _state.update { it.copy(noticeRes = R.string.chat_attachment_limit) }
                    return@launch
                }
                _state.update { it.copy(attachments = it.attachments + attachment) }
            } catch (failure: AttachmentException) {
                val messageRes = when (failure.reason) {
                    AttachmentException.Reason.NOT_AN_IMAGE -> R.string.chat_image_only
                    AttachmentException.Reason.TOO_LARGE -> R.string.error_image_too_large
                    AttachmentException.Reason.IO_ERROR -> R.string.error_file_read
                }
                _state.update { it.copy(noticeRes = messageRes) }
            }
        }
    }

    fun onRemoveAttachment(attachment: PendingAttachment) {
        _state.update {
            it.copy(attachments = it.attachments.filterNot { item -> item.path == attachment.path })
        }
        viewModelScope.launch { attachmentStore.delete(attachment.path) }
    }

    fun onSend() {
        val snapshot = _state.value
        if (snapshot.isStreaming) return
        val text = snapshot.input.trim()
        val attachments = snapshot.attachments
        if (text.isEmpty() && attachments.isEmpty()) return
        val model = snapshot.activeModel
        if (model == null) {
            _state.update { it.copy(error = AiError.Unknown("No model")) }
            return
        }
        if (attachments.isNotEmpty() && !model.capabilities.supportsImages) {
            _state.update {
                it.copy(error = AiError.ImagesNotSupported, errorProviderId = model.providerId)
            }
            return
        }
        if (!credentialsReady(model)) return

        _state.update {
            it.copy(
                input = "",
                attachments = emptyList(),
                isStreaming = true,
                error = null,
                noticeRes = null,
            )
        }

        generationJob = viewModelScope.launch {
            try {
                val conversationId = _state.value.conversationId
                    ?: conversationIdFlow.value
                    ?: createConversation(text, model)
                conversationRepository.addMessage(
                    conversationId = conversationId,
                    role = MessageRole.USER,
                    content = text,
                    status = MessageStatus.COMPLETE,
                    attachments = attachments.map {
                        NewAttachment(it.path, it.mimeType, it.name, it.sizeBytes)
                    },
                )
                executeGeneration(conversationId, model)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) { _state.update { it.copy(isStreaming = false) } }
                throw cancelled
            } catch (throwable: Throwable) {
                val hasUserMessage = _state.value.messages.any { it.role == MessageRole.USER }
                _state.update {
                    it.copy(
                        input = if (!hasUserMessage) text else it.input,
                        attachments = if (!hasUserMessage) attachments else it.attachments,
                        isStreaming = false,
                        error = (throwable as? AiException)?.error
                            ?: AiError.Unknown(throwable.message),
                        errorProviderId = model.providerId,
                    )
                }
            }
        }
    }

    fun onStopGeneration() {
        generationJob?.cancel()
    }

    fun onRegenerate() {
        val snapshot = _state.value
        if (snapshot.isStreaming) return
        val conversationId = snapshot.conversationId ?: return
        val model = snapshot.activeModel ?: return
        if (!credentialsReady(model)) return
        if (snapshot.messages.lastOrNull()?.role != MessageRole.ASSISTANT) return
        val lastAssistant = snapshot.messages.last()

        generationJob = viewModelScope.launch {
            try {
                conversationRepository.deleteMessage(lastAssistant.id)
                executeGeneration(conversationId, model)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) { _state.update { it.copy(isStreaming = false) } }
                throw cancelled
            } catch (throwable: Throwable) {
                _state.update {
                    it.copy(
                        isStreaming = false,
                        error = (throwable as? AiException)?.error
                            ?: AiError.Unknown(throwable.message),
                        errorProviderId = model.providerId,
                    )
                }
            }
        }
    }

    fun onRetryFailed() {
        val last = _state.value.messages.lastOrNull()
        if (last != null && last.role == MessageRole.ASSISTANT) {
            onRegenerate()
        } else {
            _state.update { it.copy(error = null) }
        }
    }

    fun onRename(title: String) {
        val conversationId = _state.value.conversationId ?: return
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            conversationRepository.renameConversation(conversationId, trimmed)
            _state.update { it.copy(title = trimmed) }
        }
    }

    /** Pins or unpins the open conversation from the chat header menu. */
    fun onTogglePin() {
        val conversationId = _state.value.conversationId ?: return
        val pinned = _state.value.pinned
        viewModelScope.launch {
            conversationRepository.setPinned(conversationId, !pinned)
            _state.update { it.copy(pinned = !pinned) }
        }
    }

    /** Builds a plain-text transcript for the system share sheet. */
    fun shareConversation(onReady: (String) -> Unit) {
        val conversationId = _state.value.conversationId ?: return
        viewModelScope.launch {
            val conversation = conversationRepository.getConversation(conversationId) ?: return@launch
            val messages = conversationRepository.getMessages(conversationId)
            onReady(buildTranscript(conversation.title, messages))
        }
    }

    fun onDeleteConversation(onDeleted: () -> Unit) {
        val conversationId = _state.value.conversationId ?: return
        generationJob?.cancel()
        viewModelScope.launch {
            conversationRepository.deleteConversation(conversationId)
            conversationIdFlow.value = null
            savedStateHandle.remove<Long>(ARG_CONVERSATION_ID)
            _state.update {
                it.copy(
                    conversationId = null,
                    title = "",
                    messages = emptyList(),
                    isStreaming = false,
                    streamingMessageId = null,
                )
            }
            _streamingText.value = ""
            onDeleted()
        }
    }

    fun onDismissError() {
        _state.update { it.copy(error = null) }
    }

    fun onNoticeShown() {
        _state.update { it.copy(noticeRes = null) }
    }

    private fun observeConversationArgument() {
        viewModelScope.launch {
            savedStateHandle
                .getStateFlow(ARG_CONVERSATION_ID, initialConversationId ?: -1L)
                .map { id -> id.takeIf { it > 0L } }
                .distinctUntilChanged()
                .collect { conversationId ->
                    if (conversationId == conversationIdFlow.value ||
                        (conversationId != null && conversationId == _state.value.conversationId)
                    ) {
                        return@collect
                    }
                    generationJob?.cancel()
                    conversationIdFlow.value = conversationId
                    _streamingText.value = ""
                    _state.update {
                        it.copy(
                            conversationId = conversationId,
                            title = "",
                            messages = emptyList(),
                            isLoading = conversationId != null,
                            isStreaming = false,
                            streamingMessageId = null,
                            error = null,
                        )
                    }
                }
        }
    }

    private fun observeMessages() {
        viewModelScope.launch {
            conversationIdFlow
                .flatMapLatest { conversationId ->
                    if (conversationId == null) {
                        flowOf(emptyList<Message>())
                    } else {
                        conversationRepository.observeMessages(conversationId)
                    }
                }
                .catch { throwable ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            error = AiError.Unknown(throwable.message),
                        )
                    }
                }
                .collect { messages ->
                    _state.update { it.copy(messages = messages, isLoading = false) }
                }
        }
    }

    private fun observeConversation() {
        viewModelScope.launch {
            conversationIdFlow
                .flatMapLatest { conversationId ->
                    if (conversationId == null) {
                        flowOf<Conversation?>(null)
                    } else {
                        conversationRepository.observeConversation(conversationId)
                    }
                }
                .collect { conversation ->
                    if (conversation != null) {
                        _state.update {
                            it.copy(title = conversation.title, pinned = conversation.pinned)
                        }
                    }
                }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            combine(
                settingsRepository.settings,
                apiKeys.configuredProviders,
            ) { settings, keys -> settings to keys }
                .collect { (settings, keys) ->
                    val model = aiRepository.findModel(
                        settings.activeProviderId,
                        settings.activeModelId,
                    )
                    val hasKey = model == null ||
                        !ProviderIds.requiresApiKey(model.providerId) ||
                        keys.contains(model.providerId)
                    _state.update {
                        it.copy(settings = settings, activeModel = model, hasApiKey = hasKey)
                    }
                }
        }
    }

    private fun recoverInterruptedStreams() {
        val conversationId = initialConversationId ?: return
        viewModelScope.launch {
            runCatching {
                conversationRepository.getMessages(conversationId)
                    .filter { it.status == MessageStatus.STREAMING }
                    .forEach { message ->
                        conversationRepository.updateMessage(
                            messageId = message.id,
                            content = message.content,
                            status = MessageStatus.CANCELLED,
                        )
                    }
            }
        }
    }

    private fun credentialsReady(model: ModelInfo): Boolean {
        if (model.providerId == ProviderIds.LOCAL) {
            if (engine.status !is LocalEngineStatus.Ready) {
                val reason = (engine.status as? LocalEngineStatus.Unavailable)?.reason
                _state.update {
                    it.copy(
                        error = AiError.LocalEngineUnavailable(reason),
                        errorProviderId = model.providerId,
                    )
                }
                return false
            }
            return true
        }
        if (ProviderIds.requiresApiKey(model.providerId) && !apiKeys.hasKey(model.providerId)) {
            _state.update {
                it.copy(error = AiError.MissingApiKey, errorProviderId = model.providerId)
            }
            return false
        }
        return true
    }

    private suspend fun createConversation(text: String, model: ModelInfo): Long {
        val title = if (text.isBlank()) "Image" else text.toConversationTitle()
        val conversationId = conversationRepository.createConversation(
            title = title,
            providerId = model.providerId,
            modelId = model.id,
        )
        conversationIdFlow.value = conversationId
        _state.update {
            it.copy(conversationId = conversationId, title = title, isLoading = false)
        }
        savedStateHandle[ARG_CONVERSATION_ID] = conversationId
        return conversationId
    }

    /**
     * Adds the assistant placeholder, streams into it and finalizes its persisted status.
     * Cancellation and provider failures always leave a consistent row behind.
     */
    private suspend fun executeGeneration(conversationId: Long, model: ModelInfo) {
        val buffer = StringBuilder()
        var assistantId: Long? = null
        try {
            val settings = settingsRepository.current()
            val currentAssistantId = conversationRepository.addMessage(
                conversationId = conversationId,
                role = MessageRole.ASSISTANT,
                content = "",
                status = MessageStatus.STREAMING,
            )
            assistantId = currentAssistantId
            _streamingText.value = ""
            _state.update {
                it.copy(
                    isStreaming = true,
                    streamingMessageId = currentAssistantId,
                    error = null,
                )
            }

            val context = buildContext(
                conversationId = conversationId,
                assistantId = currentAssistantId,
                limit = settings.contextMessages,
                allowImages = model.capabilities.supportsImages,
            )
            if (context.isEmpty()) throw AiException(AiError.Unknown("Empty context"))

            var lastPersist = 0L
            // Start just before "now" so the first delta is always shown; elapsedRealtime() can
            // legitimately be a small number right after boot.
            var lastUiUpdate = -STREAM_UI_INTERVAL_MS
            aiRepository.stream(
                model = model,
                messages = context,
                systemPrompt = settings.systemPrompt,
                temperature = settings.temperature,
                maxOutputTokens = AppSettings.MAX_OUTPUT_TOKENS,
                stream = settings.streaming,
            ).collect { event ->
                when (event) {
                    is StreamEvent.Delta -> {
                        buffer.append(event.text)
                        val now = SystemClock.elapsedRealtime()
                        // Coalesce token bursts: publishing every delta made the bubble re-parse
                        // its markdown and re-layout dozens of times per second, which showed up
                        // as whole-screen jitter on device. ~30 fps is smooth and cheap.
                        if (now - lastUiUpdate >= STREAM_UI_INTERVAL_MS) {
                            lastUiUpdate = now
                            _streamingText.value = buffer.toString()
                        }
                        if (now - lastPersist >= PERSIST_INTERVAL_MS) {
                            lastPersist = now
                            conversationRepository.updateMessage(
                                messageId = currentAssistantId,
                                content = buffer.toString(),
                                status = MessageStatus.STREAMING,
                            )
                        }
                    }

                    is StreamEvent.Completed -> Unit
                }
            }

            if (buffer.isEmpty()) throw AiException(AiError.EmptyResponse)
            val finalText = buffer.toString()
            conversationRepository.updateMessage(
                messageId = currentAssistantId,
                content = finalText,
                status = MessageStatus.COMPLETE,
            )
            conversationRepository.touchConversation(conversationId)
            // Publish the final text into the message list before dropping the streaming
            // override, otherwise the bubble could flash the last persisted (stale) chunk.
            _state.update {
                it.applyAssistantResult(currentAssistantId, finalText, MessageStatus.COMPLETE)
            }
            _streamingText.value = ""
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                val partial = buffer.toString()
                assistantId?.let { id ->
                    conversationRepository.updateMessage(
                        messageId = id,
                        content = partial,
                        status = MessageStatus.CANCELLED,
                    )
                    _state.update {
                        it.applyAssistantResult(id, partial, MessageStatus.CANCELLED)
                    }
                }
                if (assistantId == null) {
                    _state.update { it.copy(isStreaming = false, streamingMessageId = null) }
                }
                _streamingText.value = ""
            }
            throw cancelled
        } catch (throwable: Throwable) {
            val error = (throwable as? AiException)?.error
                ?: AiError.Unknown(throwable.message)
            withContext(NonCancellable) {
                val partial = buffer.toString()
                assistantId?.let { id ->
                    conversationRepository.updateMessage(
                        messageId = id,
                        content = partial,
                        status = MessageStatus.ERROR,
                        error = errorCode(error),
                    )
                }
                _state.update {
                    val updated = assistantId?.let { id ->
                        it.applyAssistantResult(id, partial, MessageStatus.ERROR)
                    } ?: it.copy(isStreaming = false, streamingMessageId = null)
                    updated.copy(error = error, errorProviderId = model.providerId)
                }
                _streamingText.value = ""
            }
        }
    }

    private suspend fun buildContext(
        conversationId: Long,
        assistantId: Long,
        limit: Int,
        allowImages: Boolean,
    ): List<AiMessage> {
        val history = conversationRepository.getMessages(conversationId)
            .filter { it.id != assistantId }
            .filter { it.role == MessageRole.USER || it.status == MessageStatus.COMPLETE }
            .filter { it.content.isNotBlank() || it.attachments.isNotEmpty() }

        val window = history.takeLast(limit).dropWhile { it.role == MessageRole.ASSISTANT }
        val lastUserIndex = window.indexOfLast { it.role == MessageRole.USER }

        return window.mapIndexed { index, message ->
            val images = if (allowImages && index == lastUserIndex) {
                message.attachments.mapNotNull { attachmentStore.imageFor(it) }
            } else {
                emptyList()
            }
            AiMessage(role = message.role, content = message.content, images = images)
        }
    }

    private fun errorCode(error: AiError): String = when (error) {
        is AiError.Server -> "server_${error.code}"
        else -> error::class.simpleName ?: "unknown"
    }

    /**
     * Writes the produced text straight into the matching list item while dropping the streaming
     * override in the same state change. Room confirms the same row a moment later, and data-class
     * equality keeps that emission from recomposing anything.
     */
    private fun ChatUiState.applyAssistantResult(
        messageId: Long,
        content: String,
        status: MessageStatus,
    ): ChatUiState = copy(
        messages = messages.map { message ->
            if (message.id == messageId) {
                message.copy(content = content, status = status)
            } else {
                message
            }
        },
        isStreaming = false,
        streamingMessageId = null,
    )

    private companion object {
        const val ARG_CONVERSATION_ID = "conversationId"
        const val PERSIST_INTERVAL_MS = 450L
        const val STREAM_UI_INTERVAL_MS = 33L
        const val MAX_ATTACHMENTS = 4
        const val MAX_TOTAL_ATTACHMENT_BYTES = 12L * 1024 * 1024
    }
}
