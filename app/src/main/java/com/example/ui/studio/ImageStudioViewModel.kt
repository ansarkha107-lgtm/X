package com.example.ui.studio

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiImageService
import com.example.ai.ImageEngine
import com.example.ai.StudioAspectRatio
import com.google.firebase.ai.type.QuotaExceededException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "ImageStudioVM"

sealed interface ImageGenUiState {
  data object Idle : ImageGenUiState
  data object Loading : ImageGenUiState
  data class Success(
    val bitmap: Bitmap,
    val prompt: String,
    val engine: ImageEngine,
  ) : ImageGenUiState
  data class Error(val message: String) : ImageGenUiState
}

class ImageStudioViewModel(
  private val imageService: AiImageService,
) : ViewModel() {

  private val _uiState = MutableStateFlow<ImageGenUiState>(ImageGenUiState.Idle)
  val uiState: StateFlow<ImageGenUiState> = _uiState.asStateFlow()

  private val _selectedEngine = MutableStateFlow(ImageEngine.GEMINI_NANO_BANANA)
  val selectedEngine: StateFlow<ImageEngine> = _selectedEngine.asStateFlow()

  private val _selectedRatio = MutableStateFlow(StudioAspectRatio.SQUARE)
  val selectedRatio: StateFlow<StudioAspectRatio> = _selectedRatio.asStateFlow()

  private val _referenceBitmap = MutableStateFlow<Bitmap?>(null)
  val referenceBitmap: StateFlow<Bitmap?> = _referenceBitmap.asStateFlow()

  fun setEngine(engine: ImageEngine) {
    _selectedEngine.value = engine
  }

  fun setAspectRatio(ratio: StudioAspectRatio) {
    _selectedRatio.value = ratio
  }

  fun setReferenceBitmap(bitmap: Bitmap?) {
    _referenceBitmap.value = bitmap
    if (bitmap != null && _selectedEngine.value != ImageEngine.GEMINI_NANO_BANANA) {
      _selectedEngine.value = ImageEngine.GEMINI_NANO_BANANA
    }
  }

  fun generate(rawPrompt: String) {
    val prompt = rawPrompt.trim()
    if (prompt.isBlank() || _uiState.value is ImageGenUiState.Loading) return

    val engine = _selectedEngine.value
    val ratio = _selectedRatio.value
    val refBitmap = _referenceBitmap.value

    viewModelScope.launch {
      _uiState.value = ImageGenUiState.Loading
      try {
        val resultBitmap =
          imageService.generateOrEditImage(
            engine = engine,
            prompt = prompt,
            aspectRatio = ratio,
            referenceBitmap = refBitmap,
          )
        _uiState.value = ImageGenUiState.Success(resultBitmap, prompt, engine)
      } catch (e: TimeoutCancellationException) {
        _uiState.value =
          ImageGenUiState.Error("Image synthesis timed out after 60 seconds. Please try again.")
      } catch (e: QuotaExceededException) {
        _uiState.value =
          ImageGenUiState.Error("Rate limit or Blaze quota reached. Please try again later.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Image generation failed", e)
        _uiState.value =
          ImageGenUiState.Error(e.localizedMessage ?: "Unable to generate image.")
      }
    }
  }
}
