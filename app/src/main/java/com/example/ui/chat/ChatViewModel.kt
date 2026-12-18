package com.example.ui.chat

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiStreamEvent
import com.example.ai.AiStreamingService
import com.example.data.ChatRepository
import com.example.data.UserPreferences
import com.example.data.UserPreferencesRepository
import com.example.model.AiModelCatalog
import com.example.model.AiModelSpec
import com.example.model.ChatMessage
import com.example.model.Conversation
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "ChatViewModel"
private const val STOP_TIMEOUT_MS = 5_000L

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

data class ActiveStreamingState(
  val isGenerating: Boolean = false,
  val pendingUserPrompt: String? = null,
  val pendingVoiceInput: Boolean = false,
  val streamingText: String = "",
  val streamingCitations: List<String> = emptyList(),
  val errorMessage: String? = null,
)

class ChatViewModel(
  private val chatRepository: ChatRepository,
  private val aiService: AiStreamingService,
  private val preferencesRepository: UserPreferencesRepository,
  private val currentUserId: String,
) : ViewModel() {

  private val _activeConversationId = MutableStateFlow<String?>(null)
  val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

  private val _selectedModel = MutableStateFlow(AiModelCatalog.defaultModel())
  val selectedModel: StateFlow<AiModelSpec> = _selectedModel.asStateFlow()

  private val _webSearchEnabled = MutableStateFlow(true)
  val webSearchEnabled: StateFlow<Boolean> = _webSearchEnabled.asStateFlow()

  private val _attachedImage = MutableStateFlow<Bitmap?>(null)
  val attachedImage: StateFlow<Bitmap?> = _attachedImage.asStateFlow()

  private val _isEnhancingPrompt = MutableStateFlow(false)
  val isEnhancingPrompt: StateFlow<Boolean> = _isEnhancingPrompt.asStateFlow()

  private val _streamingState = MutableStateFlow(ActiveStreamingState())
  val streamingState: StateFlow<ActiveStreamingState> = _streamingState.asStateFlow()

  val preferences: StateFlow<UserPreferences> =
    preferencesRepository.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
      initialValue = UserPreferences(),
    )

  val conversationsState: StateFlow<UiState<List<Conversation>>> =
    chatRepository
      .observeConversations(currentUserId)
      .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing conversations", rootError)
        emit(UiState.Error(rootError.message ?: "Unable to load conversations."))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = UiState.Loading,
      )

  @OptIn(ExperimentalCoroutinesApi::class)
  val messagesState: StateFlow<UiState<List<ChatMessage>>> =
    _activeConversationId
      .flatMapLatest { convId ->
        if (convId.isNullOrBlank()) {
          flowOf(UiState.Success(emptyList()))
        } else {
          chatRepository
            .observeMessages(currentUserId, convId)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catch { error ->
              val firestoreError =
                generateSequence(error) { it.cause }
                  .filterIsInstance<FirebaseFirestoreException>()
                  .firstOrNull()
              if (firestoreError == null && error is CancellationException) throw error
              val rootError = firestoreError ?: error
              Log.w(TAG, "Error observing messages", rootError)
              emit(UiState.Error(rootError.message ?: "Unable to load messages."))
            }
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = UiState.Success(emptyList()),
      )

  private var generationJob: Job? = null

  init {
    viewModelScope.launch {
      preferencesRepository.preferences.collect { prefs ->
        if (_activeConversationId.value == null && !_streamingState.value.isGenerating) {
          _selectedModel.value = AiModelCatalog.findById(prefs.preferredModelId)
          _webSearchEnabled.value = prefs.webSearchDefault
        }
      }
    }
  }

  fun startNewConversation() {
    generationJob?.cancel()
    _activeConversationId.value = null
    _attachedImage.value = null
    _streamingState.value = ActiveStreamingState()
  }

  fun selectConversation(conversation: Conversation) {
    generationJob?.cancel()
    _activeConversationId.value = conversation.id
    _selectedModel.value = AiModelCatalog.findById(conversation.modelId)
    _webSearchEnabled.value = conversation.webSearchEnabled
    _attachedImage.value = null
    _streamingState.value = ActiveStreamingState()
  }

  fun selectModel(model: AiModelSpec) {
    _selectedModel.value = model
    viewModelScope.launch {
      preferencesRepository.setPreferredModel(model.id)
      val convId = _activeConversationId.value
      if (!convId.isNullOrBlank()) {
        chatRepository.updateConversationSettings(
          userId = currentUserId,
          conversationId = convId,
          model = model,
          webSearchEnabled = _webSearchEnabled.value,
        )
      }
    }
  }

  fun toggleWebSearch(enabled: Boolean) {
    _webSearchEnabled.value = enabled
    viewModelScope.launch {
      preferencesRepository.setWebSearchDefault(enabled)
      val convId = _activeConversationId.value
      if (!convId.isNullOrBlank()) {
        chatRepository.updateConversationSettings(
          userId = currentUserId,
          conversationId = convId,
          model = _selectedModel.value,
          webSearchEnabled = enabled,
        )
      }
    }
  }

  fun setAttachedImage(bitmap: Bitmap?) {
    _attachedImage.value = bitmap
  }

  fun enhanceDraftPrompt(draft: String, onEnhanced: (String) -> Unit) {
    val clean = draft.trim()
    if (clean.isBlank() || _isEnhancingPrompt.value) return
    viewModelScope.launch {
      _isEnhancingPrompt.value = true
      try {
        val improved = aiService.enhancePrompt(clean)
        onEnhanced(improved)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Prompt enhancement failed", e)
        _streamingState.value =
          _streamingState.value.copy(
            errorMessage = e.localizedMessage ?: "Unable to enhance prompt right now."
          )
      } finally {
        _isEnhancingPrompt.value = false
      }
    }
  }

  fun launchPresetInNewChat(model: AiModelSpec, prompt: String, webSearch: Boolean) {
    generationJob?.cancel()
    _activeConversationId.value = null
    _attachedImage.value = null
    _selectedModel.value = model
    _webSearchEnabled.value = webSearch
    _streamingState.value = ActiveStreamingState()
    sendMessage(rawPrompt = prompt, fromVoice = false)
  }

  fun updateAutoSpeak(enabled: Boolean) {
    viewModelScope.launch { preferencesRepository.setAutoSpeak(enabled) }
  }

  fun updateSystemInstruction(instruction: String) {
    viewModelScope.launch { preferencesRepository.setSystemInstruction(instruction) }
  }

  fun deleteConversation(conversationId: String) {
    viewModelScope.launch {
      if (_activeConversationId.value == conversationId) {
        startNewConversation()
      }
      val result = chatRepository.deleteConversation(currentUserId, conversationId)
      if (result.isFailure) {
        _streamingState.value =
          _streamingState.value.copy(
            errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Failed to delete chat."
          )
      }
    }
  }

  fun clearError() {
    _streamingState.value = _streamingState.value.copy(errorMessage = null)
  }

  fun stopGeneration() {
    generationJob?.cancel()
    _streamingState.value = ActiveStreamingState()
  }

  fun sendMessage(
    rawPrompt: String,
    fromVoice: Boolean = false,
    onCompletedForTts: ((messageId: String, text: String) -> Unit)? = null,
  ) {
    val imageToSend = _attachedImage.value
    val prompt = rawPrompt.trim().ifBlank { if (imageToSend != null) "Analyze this image in detail." else "" }
    if (prompt.isBlank() || _streamingState.value.isGenerating) return

    _attachedImage.value = null

    val activeModel = _selectedModel.value
    val webEnabled = _webSearchEnabled.value
    val currentConvId = _activeConversationId.value
    val currentHistory = (messagesState.value as? UiState.Success)?.data ?: emptyList()
    val existingTitle =
      (conversationsState.value as? UiState.Success)
        ?.data
        ?.firstOrNull { it.id == currentConvId }
        ?.title
    val sysPrompt = preferences.value.systemInstruction
    val displayPrompt = if (imageToSend != null) "[Image Attached]\n$prompt" else prompt

    generationJob?.cancel()
    generationJob =
      viewModelScope.launch {
        _streamingState.value =
          ActiveStreamingState(
            isGenerating = true,
            pendingUserPrompt = displayPrompt,
            pendingVoiceInput = fromVoice,
            streamingText = "",
            streamingCitations = emptyList(),
            errorMessage = null,
          )

        var resolvedReply = ""
        var resolvedCitations = emptyList<String>()
        var resolvedModelId = activeModel.id

        try {
          aiService
            .streamResponse(
              model = activeModel,
              history = currentHistory,
              userPrompt = prompt,
              systemInstruction = sysPrompt,
              webSearchEnabled = webEnabled,
              attachedImage = imageToSend,
            )
            .collect { event ->
              when (event) {
                is AiStreamEvent.Delta -> {
                  _streamingState.value =
                    _streamingState.value.copy(
                      streamingText = event.accumulatedText,
                      streamingCitations = event.citations,
                    )
                }
                is AiStreamEvent.Completed -> {
                  resolvedReply = event.fullText
                  resolvedCitations = event.citations
                  resolvedModelId = event.resolvedModelId
                }
              }
            }

          if (resolvedReply.isBlank()) {
            _streamingState.value =
              ActiveStreamingState(
                errorMessage = "The model returned an empty response. Please try again."
              )
            return@launch
          }

          val resolvedSpec = AiModelCatalog.findById(resolvedModelId)
          val saveResult =
            chatRepository.saveExchange(
              userId = currentUserId,
              conversationId = currentConvId,
              model = resolvedSpec,
              webSearchEnabled = webEnabled,
              userPrompt = displayPrompt,
              assistantReply = resolvedReply,
              citations = resolvedCitations,
              voiceInput = fromVoice,
              existingTitle = existingTitle,
            )

          saveResult
            .onSuccess { savedConvId ->
              if (_activeConversationId.value == null) {
                _activeConversationId.value = savedConvId
              }
              _streamingState.value = ActiveStreamingState()
              if (fromVoice && preferences.value.autoSpeakVoiceReplies) {
                onCompletedForTts?.invoke("tts_${System.currentTimeMillis()}", resolvedReply)
              }
            }
            .onFailure { err ->
              _streamingState.value =
                ActiveStreamingState(
                  errorMessage =
                    err.localizedMessage ?: "Reply received, but failed to save to cloud."
                )
            }
        } catch (e: CancellationException) {
          _streamingState.value = ActiveStreamingState()
          throw e
        } catch (e: Exception) {
          Log.e(TAG, "Streaming failed for ${activeModel.id}", e)
          _streamingState.value =
            ActiveStreamingState(
              errorMessage = e.localizedMessage ?: "Request failed. Check your connection or API key."
            )
        }
      }
  }
}
