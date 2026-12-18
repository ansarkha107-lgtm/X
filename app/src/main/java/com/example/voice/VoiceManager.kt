package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "VoiceManager"

sealed interface VoiceInputState {
  data object Idle : VoiceInputState

  data class Listening(
    val partialText: String = "",
    val rmsDb: Float = 0f,
  ) : VoiceInputState

  data class Error(val message: String) : VoiceInputState
}

class VoiceInputController(private val context: Context) {
  private val appContext = context.applicationContext
  private var recognizer: SpeechRecognizer? = null

  private val _state = MutableStateFlow<VoiceInputState>(VoiceInputState.Idle)
  val state: StateFlow<VoiceInputState> = _state.asStateFlow()

  fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

  fun startListening(
    onFinalTranscript: (String) -> Unit,
  ) {
    if (!isAvailable()) {
      _state.value =
        VoiceInputState.Error("Speech recognition service is not available on this device.")
      return
    }
    stopInternal()
    val sr =
      try {
        SpeechRecognizer.createSpeechRecognizer(appContext)
      } catch (e: Exception) {
        Log.e(TAG, "Failed to create SpeechRecognizer", e)
        _state.value = VoiceInputState.Error("Unable to initialize microphone recognizer.")
        return
      }
    recognizer = sr
    sr.setRecognitionListener(
      object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
          _state.value = VoiceInputState.Listening(partialText = "", rmsDb = 0f)
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
          val current = _state.value
          if (current is VoiceInputState.Listening) {
            _state.value = current.copy(rmsDb = rmsdB.coerceIn(0f, 12f))
          }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
          val message = mapSpeechError(error)
          Log.w(TAG, "SpeechRecognizer error ($error): $message")
          _state.value =
            if (error == SpeechRecognizer.ERROR_CLIENT) {
              VoiceInputState.Idle
            } else {
              VoiceInputState.Error(message)
            }
          stopInternal()
        }

        override fun onResults(results: Bundle?) {
          val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          val transcript = matches?.firstOrNull()?.trim().orEmpty()
          _state.value = VoiceInputState.Idle
          stopInternal()
          if (transcript.isNotEmpty()) {
            onFinalTranscript(transcript)
          } else {
            _state.value = VoiceInputState.Error("Didn't catch anything. Please try speaking again.")
          }
        }

        override fun onPartialResults(partialResults: Bundle?) {
          val partial =
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
              ?.trim()
              .orEmpty()
          val current = _state.value
          if (current is VoiceInputState.Listening && partial.isNotEmpty()) {
            _state.value = current.copy(partialText = partial)
          }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
      }
    )

    val intent =
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(
          RecognizerIntent.EXTRA_LANGUAGE_MODEL,
          RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
        )
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
      }
    _state.value = VoiceInputState.Listening()
    try {
      sr.startListening(intent)
    } catch (e: Exception) {
      Log.e(TAG, "startListening failed", e)
      _state.value = VoiceInputState.Error("Microphone listening could not start.")
      stopInternal()
    }
  }

  fun finishListening() {
    try {
      recognizer?.stopListening()
    } catch (e: Exception) {
      Log.w(TAG, "stopListening failed", e)
    }
  }

  fun cancel() {
    _state.value = VoiceInputState.Idle
    stopInternal()
  }

  fun clearError() {
    if (_state.value is VoiceInputState.Error) {
      _state.value = VoiceInputState.Idle
    }
  }

  private fun stopInternal() {
    try {
      recognizer?.cancel()
      recognizer?.destroy()
    } catch (e: Exception) {
      Log.w(TAG, "Error destroying SpeechRecognizer", e)
    } finally {
      recognizer = null
    }
  }

  fun destroy() {
    cancel()
  }

  private fun mapSpeechError(code: Int): String =
    when (code) {
      SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
      SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
      SpeechRecognizer.ERROR_NETWORK,
      SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during voice recognition."
      SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Try speaking a bit closer."
      SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again."
      SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic to try again."
      else -> "Voice input failed (code $code)."
    }
}

class VoiceOutputController(context: Context) {
  private val appContext = context.applicationContext
  private var tts: TextToSpeech? = null
  private var isReady = false

  private val _speakingMessageId = MutableStateFlow<String?>(null)
  val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

  init {
    tts =
      TextToSpeech(appContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
          tts?.language = Locale.getDefault()
          isReady = true
          tts?.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
              override fun onStart(utteranceId: String?) {}

              override fun onDone(utteranceId: String?) {
                _speakingMessageId.value = null
              }

              @Deprecated("Deprecated in Java")
              override fun onError(utteranceId: String?) {
                _speakingMessageId.value = null
              }
            }
          )
        } else {
          Log.w(TAG, "TextToSpeech init failed with status $status")
        }
      }
  }

  fun speak(messageId: String, rawText: String) {
    if (!isReady) return
    val cleanText =
      rawText
        .replace(Regex("```[\\s\\S]*?```"), " code snippet ")
        .replace(Regex("[`*_#>]"), "")
        .trim()
        .take(3800)
    if (cleanText.isBlank()) return
    _speakingMessageId.value = messageId
    val utteranceId = UUID.randomUUID().toString()
    tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
  }

  fun stop() {
    tts?.stop()
    _speakingMessageId.value = null
  }

  fun destroy() {
    tts?.stop()
    tts?.shutdown()
    tts = null
    _speakingMessageId.value = null
  }
}
