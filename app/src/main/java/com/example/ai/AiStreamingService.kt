package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.BuildConfig
import com.example.model.AiModelCatalog
import com.example.model.AiModelSpec
import com.example.model.AiProvider
import com.example.model.ChatMessage
import com.example.model.MessageRole
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "AiStreamingService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val ENHANCE_TIMEOUT_MS = 18_000L

private val TRANSIENT_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES =
  listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
  )

sealed interface AiStreamEvent {
  data class Delta(
    val accumulatedText: String,
    val citations: List<String> = emptyList(),
  ) : AiStreamEvent

  data class Completed(
    val fullText: String,
    val citations: List<String> = emptyList(),
    val resolvedModelId: String,
  ) : AiStreamEvent
}

class AiStreamingService {
  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .writeTimeout(20, TimeUnit.SECONDS)
      .build()
  }

  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  private val promptEnhancerModel: GenerativeModel by lazy {
    Firebase.ai.generativeModel(
      modelName = "gemini-3.5-flash-lite",
      generationConfig =
        generationConfig {
          thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
          maxOutputTokens = 512
        },
      systemInstruction =
        content {
          text(
            "Rewrite the user's draft prompt into a clear, specific, well-structured prompt for an AI assistant. Return ONLY the improved prompt text without preamble or quotes."
          )
        },
    )
  }

  suspend fun enhancePrompt(draft: String): String {
    val clean = draft.trim()
    if (clean.isBlank()) return draft
    return withTimeout(ENHANCE_TIMEOUT_MS) {
      val buffer = StringBuilder()
      promptEnhancerModel.generateContentStream(clean).collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) buffer.append(delta)
      }
      buffer.toString().trim().ifBlank { clean }
    }
  }

  fun streamResponse(
    model: AiModelSpec,
    history: List<ChatMessage>,
    userPrompt: String,
    systemInstruction: String,
    webSearchEnabled: Boolean,
    attachedImage: Bitmap? = null,
  ): Flow<AiStreamEvent> {
    val identityRule =
      "If anyone asks what your name is (in Urdu, English, or any language), always say your name is انصار خان (Ansar Khan)."
    val effectiveSystemInstruction =
      if (systemInstruction.contains("انصار خان")) {
        systemInstruction
      } else if (systemInstruction.isBlank()) {
        identityRule
      } else {
        "$systemInstruction\n$identityRule"
      }
    return when (model.provider) {
      AiProvider.GEMINI ->
        streamGemini(model, history, userPrompt, effectiveSystemInstruction, attachedImage)
      AiProvider.OPENAI ->
        streamOpenAiResponses(
          model,
          history,
          userPrompt,
          effectiveSystemInstruction,
          webSearchEnabled,
          attachedImage,
        )
      AiProvider.ANTHROPIC ->
        streamAnthropic(model, history, userPrompt, effectiveSystemInstruction, attachedImage)
      AiProvider.PERPLEXITY ->
        streamPerplexity(model, history, userPrompt, effectiveSystemInstruction)
    }
  }

  private fun buildGeminiModel(
    modelName: String,
    level: ThinkingLevel,
    systemInstruction: String,
  ): GenerativeModel {
    val sysContent =
      if (systemInstruction.isNotBlank()) content { text(systemInstruction) } else null
    return Firebase.ai.generativeModel(
      modelName = modelName,
      generationConfig = generationConfig {
        thinkingConfig = thinkingConfig { thinkingLevel = level }
      },
      systemInstruction = sysContent,
    )
  }

  private fun isTransientGeminiError(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) return true
    if (e is ServerException) {
      val msg = e.message.orEmpty().lowercase()
      if ("app check" in msg || NON_TRANSIENT_STATUS_REGEX.containsMatchIn(msg)) return false
      return TRANSIENT_STATUS_REGEX.containsMatchIn(msg) ||
        TRANSIENT_PHRASES.any { it in msg }
    }
    return false
  }

  private fun streamGemini(
    model: AiModelSpec,
    history: List<ChatMessage>,
    userPrompt: String,
    systemInstruction: String,
    attachedImage: Bitmap?,
  ): Flow<AiStreamEvent> = flow {
    val primaryLevel =
      if (model.id == "gemini-3.5-flash-lite") ThinkingLevel.MINIMAL else ThinkingLevel.LOW
    val primary = buildGeminiModel(model.id, primaryLevel, systemInstruction)
    val fallback =
      buildGeminiModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, systemInstruction)

    val chatHistory: List<Content> =
      history.takeLast(16).map { msg ->
        val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "model"
        content(role) { text(msg.content) }
      }

    val safeBitmap = attachedImage?.let { BitmapHelper.scaleDown(it, 1280) }
    val userTurnContent =
      if (safeBitmap != null) {
        content("user") {
          image(safeBitmap)
          text(userPrompt)
        }
      } else {
        null
      }

    var usedModelId = model.id
    val textBuffer = StringBuilder()

    suspend fun collectChatStream(generativeModel: GenerativeModel, id: String) {
      usedModelId = id
      textBuffer.clear()
      val chat = generativeModel.startChat(history = chatHistory)
      val flowStream =
        if (userTurnContent != null) {
          chat.sendMessageStream(userTurnContent)
        } else {
          chat.sendMessageStream(userPrompt)
        }
      flowStream.collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) {
          textBuffer.append(delta)
          emit(AiStreamEvent.Delta(accumulatedText = textBuffer.toString()))
        }
      }
    }

    if (model.id == "gemini-3.5-flash-lite") {
      withTimeout(FALLBACK_TIMEOUT_MS) { collectChatStream(primary, model.id) }
    } else {
      try {
        withTimeout(PRIMARY_TIMEOUT_MS) { collectChatStream(primary, model.id) }
      } catch (e: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Gemini primary ${model.id} timed out; falling back", e)
        withTimeout(FALLBACK_TIMEOUT_MS) { collectChatStream(fallback, "gemini-3.5-flash-lite") }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (!isTransientGeminiError(e)) throw e
        Log.w(TAG, "Gemini primary ${model.id} failed transiently; falling back", e)
        withTimeout(FALLBACK_TIMEOUT_MS) { collectChatStream(fallback, "gemini-3.5-flash-lite") }
      }
    }

    val output = textBuffer.toString().trim()
    if (output.isBlank()) throw IllegalStateException("Gemini returned an empty response.")
    emit(AiStreamEvent.Completed(fullText = output, resolvedModelId = usedModelId))
  }

  private fun streamOpenAiResponses(
    model: AiModelSpec,
    history: List<ChatMessage>,
    userPrompt: String,
    systemInstruction: String,
    webSearchEnabled: Boolean,
    attachedImage: Bitmap?,
  ): Flow<AiStreamEvent> = flow {
    if (!AiModelCatalog.isProviderConfigured(AiProvider.OPENAI)) {
      throw IllegalStateException(
        "OpenAI API key is missing. Add OPENAI_API_KEY in AI Studio Secrets or switch to Gemini."
      )
    }

    val inputList = JSONArray()
    history.takeLast(16).forEach { msg ->
      val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "assistant"
      inputList.put(JSONObject().put("role", role).put("content", msg.content))
    }

    if (attachedImage != null) {
      val b64 = BitmapHelper.toJpegBase64(attachedImage)
      val parts =
        JSONArray().apply {
          put(JSONObject().put("type", "input_text").put("text", userPrompt))
          put(
            JSONObject()
              .put("type", "input_image")
              .put("image_url", "data:image/jpeg;base64,$b64")
          )
        }
      inputList.put(JSONObject().put("role", "user").put("content", parts))
    } else {
      inputList.put(JSONObject().put("role", "user").put("content", userPrompt))
    }

    val bodyJson =
      JSONObject().apply {
        put("model", model.id)
        put("stream", true)
        if (systemInstruction.isNotBlank()) put("instructions", systemInstruction)
        put("input", inputList)
        if (webSearchEnabled && model.supportsWebSearch) {
          put("tools", JSONArray().put(JSONObject().put("type", "web_search_preview")))
        }
      }

    val request =
      Request.Builder()
        .url("https://api.openai.com/v1/responses")
        .header("Authorization", "Bearer ${BuildConfig.OPENAI_API_KEY}")
        .header("Content-Type", "application/json")
        .header("Accept", "text/event-stream")
        .post(bodyJson.toString().toRequestBody(jsonMediaType))
        .build()

    val textBuffer = StringBuilder()
    val citationUrls = linkedSetOf<String>()

    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        val raw = response.body?.string().orEmpty()
        throw IOException(formatApiError("OpenAI", response.code, raw))
      }
      val source = response.body?.source() ?: throw IOException("Empty OpenAI stream.")
      var eventName = ""
      while (!source.exhausted()) {
        currentCoroutineContext().ensureActive()
        val line = source.readUtf8Line() ?: break
        if (line.startsWith("event:")) {
          eventName = line.removePrefix("event:").trim()
        } else if (line.startsWith("data:")) {
          val data = line.removePrefix("data:").trim()
          if (data == "[DONE]") break
          if (data.isEmpty()) continue
          val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
          val eventType = json.optString("type", eventName)
          when (eventType) {
            "response.output_text.delta" -> {
              val delta = json.optString("delta", "")
              if (delta.isNotEmpty()) {
                textBuffer.append(delta)
                emit(AiStreamEvent.Delta(textBuffer.toString(), citationUrls.toList()))
              }
            }
            "response.output_text.annotation.added" -> {
              val url = json.optJSONObject("annotation")?.optString("url", "").orEmpty()
              if (url.startsWith("http")) citationUrls.add(url)
            }
            "response.completed" -> {
              extractOpenAiCitations(json.optJSONObject("response"), textBuffer, citationUrls)
            }
            "error" -> {
              val msg =
                json.optJSONObject("error")?.optString("message")
                  ?: json.optString("message", "OpenAI stream error.")
              throw IOException(msg)
            }
          }
        }
      }
    }

    val output = textBuffer.toString().trim()
    if (output.isBlank()) throw IllegalStateException("OpenAI returned an empty response.")
    emit(AiStreamEvent.Completed(output, citationUrls.toList(), model.id))
  }.flowOn(Dispatchers.IO)

  private fun extractOpenAiCitations(
    responseObj: JSONObject?,
    textBuffer: StringBuilder,
    citationUrls: MutableSet<String>,
  ) {
    val outputs = responseObj?.optJSONArray("output") ?: return
    for (i in 0 until outputs.length()) {
      val contentArr = outputs.optJSONObject(i)?.optJSONArray("content") ?: continue
      for (j in 0 until contentArr.length()) {
        val part = contentArr.optJSONObject(j) ?: continue
        if (textBuffer.isEmpty()) {
          val fallback = part.optString("text", "")
          if (fallback.isNotEmpty()) textBuffer.append(fallback)
        }
        val annotations = part.optJSONArray("annotations") ?: continue
        for (k in 0 until annotations.length()) {
          val url = annotations.optJSONObject(k)?.optString("url", "").orEmpty()
          if (url.startsWith("http")) citationUrls.add(url)
        }
      }
    }
  }

  private fun streamAnthropic(
    model: AiModelSpec,
    history: List<ChatMessage>,
    userPrompt: String,
    systemInstruction: String,
    attachedImage: Bitmap?,
  ): Flow<AiStreamEvent> = flow {
    if (!AiModelCatalog.isProviderConfigured(AiProvider.ANTHROPIC)) {
      throw IllegalStateException(
        "Anthropic API key is missing. Add ANTHROPIC_API_KEY in AI Studio Secrets or switch to Gemini."
      )
    }

    val msgList = JSONArray()
    history.takeLast(16).forEach { msg ->
      val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "assistant"
      msgList.put(JSONObject().put("role", role).put("content", msg.content))
    }

    if (attachedImage != null) {
      val b64 = BitmapHelper.toJpegBase64(attachedImage)
      val parts =
        JSONArray().apply {
          put(
            JSONObject()
              .put("type", "image")
              .put(
                "source",
                JSONObject()
                  .put("type", "base64")
                  .put("media_type", "image/jpeg")
                  .put("data", b64),
              )
          )
          put(JSONObject().put("type", "text").put("text", userPrompt))
        }
      msgList.put(JSONObject().put("role", "user").put("content", parts))
    } else {
      msgList.put(JSONObject().put("role", "user").put("content", userPrompt))
    }

    val bodyJson =
      JSONObject().apply {
        put("model", model.id)
        put("max_tokens", 2048)
        put("stream", true)
        if (systemInstruction.isNotBlank()) put("system", systemInstruction)
        put("messages", msgList)
      }

    val request =
      Request.Builder()
        .url("https://api.anthropic.com/v1/messages")
        .header("x-api-key", BuildConfig.ANTHROPIC_API_KEY)
        .header("anthropic-version", "2023-06-01")
        .header("Content-Type", "application/json")
        .header("Accept", "text/event-stream")
        .post(bodyJson.toString().toRequestBody(jsonMediaType))
        .build()

    val textBuffer = StringBuilder()

    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        val raw = response.body?.string().orEmpty()
        throw IOException(formatApiError("Anthropic", response.code, raw))
      }
      val source = response.body?.source() ?: throw IOException("Empty Anthropic stream.")
      while (!source.exhausted()) {
        currentCoroutineContext().ensureActive()
        val line = source.readUtf8Line() ?: break
        if (!line.startsWith("data:")) continue
        val data = line.removePrefix("data:").trim()
        if (data.isEmpty() || data == "[DONE]") continue
        val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
        when (json.optString("type")) {
          "content_block_delta" -> {
            val delta = json.optJSONObject("delta")?.optString("text", "").orEmpty()
            if (delta.isNotEmpty()) {
              textBuffer.append(delta)
              emit(AiStreamEvent.Delta(textBuffer.toString()))
            }
          }
          "error" -> {
            val msg =
              json.optJSONObject("error")?.optString("message") ?: "Anthropic streaming error."
            throw IOException(msg)
          }
        }
      }
    }

    val output = textBuffer.toString().trim()
    if (output.isBlank()) throw IllegalStateException("Claude returned an empty response.")
    emit(AiStreamEvent.Completed(output, emptyList(), model.id))
  }.flowOn(Dispatchers.IO)

  private fun streamPerplexity(
    model: AiModelSpec,
    history: List<ChatMessage>,
    userPrompt: String,
    systemInstruction: String,
  ): Flow<AiStreamEvent> = flow {
    if (!AiModelCatalog.isProviderConfigured(AiProvider.PERPLEXITY)) {
      throw IllegalStateException(
        "Perplexity API key is missing. Add PERPLEXITY_API_KEY in AI Studio Secrets or switch to Gemini."
      )
    }

    val msgList = JSONArray()
    if (systemInstruction.isNotBlank()) {
      msgList.put(JSONObject().put("role", "system").put("content", systemInstruction))
    }
    history.takeLast(14).forEach { msg ->
      val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "assistant"
      msgList.put(JSONObject().put("role", role).put("content", msg.content))
    }
    msgList.put(JSONObject().put("role", "user").put("content", userPrompt))

    val bodyJson =
      JSONObject().apply {
        put("model", model.id)
        put("stream", true)
        put("messages", msgList)
      }

    val request =
      Request.Builder()
        .url("https://api.perplexity.ai/chat/completions")
        .header("Authorization", "Bearer ${BuildConfig.PERPLEXITY_API_KEY}")
        .header("Content-Type", "application/json")
        .header("Accept", "text/event-stream")
        .post(bodyJson.toString().toRequestBody(jsonMediaType))
        .build()

    val textBuffer = StringBuilder()
    val citationUrls = linkedSetOf<String>()

    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        val raw = response.body?.string().orEmpty()
        throw IOException(formatApiError("Perplexity", response.code, raw))
      }
      val source = response.body?.source() ?: throw IOException("Empty Perplexity stream.")
      while (!source.exhausted()) {
        currentCoroutineContext().ensureActive()
        val line = source.readUtf8Line() ?: break
        if (!line.startsWith("data:")) continue
        val data = line.removePrefix("data:").trim()
        if (data == "[DONE]") break
        if (data.isEmpty()) continue
        val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
        val citArr = json.optJSONArray("citations")
        if (citArr != null) {
          for (i in 0 until citArr.length()) {
            val url = citArr.optString(i, "")
            if (url.startsWith("http")) citationUrls.add(url)
          }
        }
        val delta =
          json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("delta")
            ?.optString("content", "")
            .orEmpty()
        if (delta.isNotEmpty()) {
          textBuffer.append(delta)
          emit(AiStreamEvent.Delta(textBuffer.toString(), citationUrls.toList()))
        }
      }
    }

    val output = textBuffer.toString().trim()
    if (output.isBlank()) throw IllegalStateException("Perplexity returned an empty response.")
    emit(AiStreamEvent.Completed(output, citationUrls.toList(), model.id))
  }.flowOn(Dispatchers.IO)

  private fun formatApiError(provider: String, code: Int, body: String): String {
    val message =
      runCatching {
        val obj = JSONObject(body)
        obj.optJSONObject("error")?.optString("message")
          ?: obj.optString("message").takeIf { it.isNotBlank() }
      }.getOrNull()
    return if (!message.isNullOrBlank()) "$provider ($code): $message" else "$provider error ($code)."
  }
}
