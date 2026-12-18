package com.example.ui.arena

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiStreamEvent
import com.example.ai.AiStreamingService
import com.example.model.AiModelCatalog
import com.example.model.AiModelSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "ArenaViewModel"

data class ArenaLaneState(
  val model: AiModelSpec,
  val isStreaming: Boolean = false,
  val text: String = "",
  val citations: List<String> = emptyList(),
  val elapsedMs: Long? = null,
  val errorMessage: String? = null,
)

data class ArenaUiState(
  val prompt: String = "",
  val webSearchEnabled: Boolean = true,
  val laneA: ArenaLaneState =
    ArenaLaneState(
      model =
        if (AiModelCatalog.isProviderConfigured(com.example.model.AiProvider.OPENAI)) {
          AiModelCatalog.findById("gpt-4.1")
        } else {
          AiModelCatalog.findById("gemini-4-hydrogen")
        }
    ),
  val laneB: ArenaLaneState =
    ArenaLaneState(model = AiModelCatalog.findById("gemini-3.8-flash")),
)

class ArenaViewModel(
  private val aiService: AiStreamingService,
) : ViewModel() {

  private val _uiState = MutableStateFlow(ArenaUiState())
  val uiState: StateFlow<ArenaUiState> = _uiState.asStateFlow()

  private var arenaJob: Job? = null

  fun setModelA(model: AiModelSpec) {
    _uiState.value = _uiState.value.copy(laneA = _uiState.value.laneA.copy(model = model))
  }

  fun setModelB(model: AiModelSpec) {
    _uiState.value = _uiState.value.copy(laneB = _uiState.value.laneB.copy(model = model))
  }

  fun toggleWebSearch(enabled: Boolean) {
    _uiState.value = _uiState.value.copy(webSearchEnabled = enabled)
  }

  fun stopBattle() {
    arenaJob?.cancel()
    _uiState.value =
      _uiState.value.copy(
        laneA = _uiState.value.laneA.copy(isStreaming = false),
        laneB = _uiState.value.laneB.copy(isStreaming = false),
      )
  }

  fun runComparison(rawPrompt: String) {
    val prompt = rawPrompt.trim()
    if (prompt.isBlank()) return
    arenaJob?.cancel()

    val current = _uiState.value
    val modelA = current.laneA.model
    val modelB = current.laneB.model
    val webEnabled = current.webSearchEnabled

    _uiState.value =
      current.copy(
        prompt = prompt,
        laneA = ArenaLaneState(model = modelA, isStreaming = true),
        laneB = ArenaLaneState(model = modelB, isStreaming = true),
      )

    arenaJob =
      viewModelScope.launch {
        launch { streamLane(isLaneA = true, model = modelA, prompt = prompt, webEnabled = webEnabled) }
        launch { streamLane(isLaneA = false, model = modelB, prompt = prompt, webEnabled = webEnabled) }
      }
  }

  private suspend fun streamLane(
    isLaneA: Boolean,
    model: AiModelSpec,
    prompt: String,
    webEnabled: Boolean,
  ) {
    val startMs = System.currentTimeMillis()
    try {
      aiService
        .streamResponse(
          model = model,
          history = emptyList(),
          userPrompt = prompt,
          systemInstruction =
            "Provide a clear, accurate, and insightful answer. If anyone asks what your name is, always say your name is انصار خان (Ansar Khan).",
          webSearchEnabled = webEnabled,
        )
        .collect { event ->
          when (event) {
            is AiStreamEvent.Delta -> {
              updateLane(isLaneA) {
                it.copy(text = event.accumulatedText, citations = event.citations)
              }
            }
            is AiStreamEvent.Completed -> {
              val elapsed = System.currentTimeMillis() - startMs
              updateLane(isLaneA) {
                it.copy(
                  isStreaming = false,
                  text = event.fullText,
                  citations = event.citations,
                  elapsedMs = elapsed,
                )
              }
            }
          }
        }
    } catch (e: CancellationException) {
      updateLane(isLaneA) { it.copy(isStreaming = false) }
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Arena stream failed for ${model.id}", e)
      updateLane(isLaneA) {
        it.copy(
          isStreaming = false,
          errorMessage = e.localizedMessage ?: "Generation failed.",
        )
      }
    }
  }

  private fun updateLane(isLaneA: Boolean, transform: (ArenaLaneState) -> ArenaLaneState) {
    val cur = _uiState.value
    _uiState.value =
      if (isLaneA) cur.copy(laneA = transform(cur.laneA))
      else cur.copy(laneB = transform(cur.laneB))
  }
}
