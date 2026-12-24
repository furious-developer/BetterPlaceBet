package com.betterplacebet.ui.screens.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.repository.AiRepository
import com.betterplacebet.domain.model.AiProviderType
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.ChatMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AssistantUiState(
    val sessionKey: String = "standalone",
    val matchContextTitle: String? = null,
    val matchContextBlock: String? = null,
    val isSending: Boolean = false,
    val errorMessage: String? = null
)

class AiAssistantViewModel(
    private val aiRepository: AiRepository,
    private val prefs: SecurePreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(AssistantUiState())
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    val settings: StateFlow<AppSettings> = prefs.settings

    @OptIn(ExperimentalCoroutinesApi::class)
    val messages: StateFlow<List<ChatMessage>> = _uiState
        .flatMapLatest { state -> aiRepository.observeSessionMessages(state.sessionKey) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun openMatchContext(eventId: String, matchTitle: String, contextBlock: String) {
        _uiState.value = AssistantUiState(
            sessionKey = "match_$eventId",
            matchContextTitle = matchTitle,
            matchContextBlock = contextBlock
        )
    }

    fun switchToStandalone() {
        _uiState.value = AssistantUiState(sessionKey = "standalone")
    }

    fun sendMessage(userInput: String) {
        val trimmed = userInput.trim()
        if (trimmed.isEmpty() || _uiState.value.isSending) return
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSending = true, errorMessage = null)
            aiRepository.sendChatMessage(
                sessionKey = current.sessionKey,
                userMessage = trimmed,
                matchContextBlock = current.matchContextBlock
            ).onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isSending = false,
                    errorMessage = err.message ?: "AI request failed."
                )
            }.onSuccess {
                _uiState.value = _uiState.value.copy(isSending = false)
            }
        }
    }

    fun quickSwitchProvider(providerType: AiProviderType, modelId: String? = null) {
        prefs.updateSettings { current ->
            val updatedProviders = current.providers.toMutableMap()
            if (!modelId.isNullOrBlank()) {
                val existing = updatedProviders[providerType]
                if (existing != null) {
                    updatedProviders[providerType] = existing.copy(chatModel = modelId)
                }
            }
            current.copy(activeChatProvider = providerType, providers = updatedProviders)
        }
    }

    fun toggleWebSearch(enabled: Boolean) {
        prefs.updateSettings { it.copy(enableWebSearchGrounding = enabled) }
    }

    fun clearCurrentSession() {
        val key = _uiState.value.sessionKey
        viewModelScope.launch {
            aiRepository.clearSession(key)
        }
    }

    fun dismissError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }
}
