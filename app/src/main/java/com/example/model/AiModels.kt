package com.example.model

import androidx.annotation.Keep
import com.example.BuildConfig
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AiProvider(
  val displayName: String,
  val subtitle: String,
  val requiresApiKey: Boolean,
) {
  OPENAI(
    displayName = "OpenAI ChatGPT",
    subtitle = "Responses API + Live Web",
    requiresApiKey = true,
  ),
  GEMINI(
    displayName = "Google Gemini",
    subtitle = "Firebase AI Logic",
    requiresApiKey = false,
  ),
  ANTHROPIC(
    displayName = "Anthropic Claude",
    subtitle = "Messages Streaming API",
    requiresApiKey = true,
  ),
  PERPLEXITY(
    displayName = "Perplexity Sonar",
    subtitle = "Real-Time Web Citations",
    requiresApiKey = true,
  );

  companion object {
    fun fromString(raw: String?): AiProvider =
      entries.firstOrNull { it.name == raw } ?: GEMINI
  }
}

enum class MessageRole {
  USER,
  ASSISTANT;

  companion object {
    fun fromString(raw: String?): MessageRole =
      entries.firstOrNull { it.name == raw } ?: ASSISTANT
  }
}

data class AiModelSpec(
  val id: String,
  val displayName: String,
  val provider: AiProvider,
  val description: String,
  val supportsWebSearch: Boolean,
  val badge: String,
)

object AiModelCatalog {
  val models: List<AiModelSpec> = listOf(
    AiModelSpec(
      id = "gpt-4.1",
      displayName = "GPT-4.1",
      provider = AiProvider.OPENAI,
      description = "OpenAI flagship model with real-time Responses API & web search.",
      supportsWebSearch = true,
      badge = "Latest",
    ),
    AiModelSpec(
      id = "gpt-4o",
      displayName = "GPT-4o",
      provider = AiProvider.OPENAI,
      description = "Fast conversational OpenAI omni model with live web search.",
      supportsWebSearch = true,
      badge = "Fast",
    ),
    AiModelSpec(
      id = "o4-mini",
      displayName = "o4-mini",
      provider = AiProvider.OPENAI,
      description = "OpenAI compact reasoning model for STEM, logic, and code.",
      supportsWebSearch = false,
      badge = "Reason",
    ),
    AiModelSpec(
      id = "gemini-4-hydrogen",
      displayName = "Gemini 4 Hydrogen",
      provider = AiProvider.GEMINI,
      description = "Flagship Google Gemini via Firebase AI Logic (ready out of the box).",
      supportsWebSearch = false,
      badge = "Ready",
    ),
    AiModelSpec(
      id = "gemini-3.8-flash",
      displayName = "Gemini 3.8 Flash",
      provider = AiProvider.GEMINI,
      description = "High-speed general-purpose Gemini model via Firebase AI Logic.",
      supportsWebSearch = false,
      badge = "Ready",
    ),
    AiModelSpec(
      id = "gemini-3.5-flash-lite",
      displayName = "Gemini 3.5 Flash-Lite",
      provider = AiProvider.GEMINI,
      description = "Ultra-low-latency Gemini for instant conversational replies.",
      supportsWebSearch = false,
      badge = "Instant",
    ),
    AiModelSpec(
      id = "claude-sonnet-4-20250514",
      displayName = "Claude Sonnet 4",
      provider = AiProvider.ANTHROPIC,
      description = "Anthropic's balanced intelligence for deep writing and coding.",
      supportsWebSearch = false,
      badge = "Pro",
    ),
    AiModelSpec(
      id = "sonar-pro",
      displayName = "Sonar Pro",
      provider = AiProvider.PERPLEXITY,
      description = "Live internet-grounded search engine with source citations.",
      supportsWebSearch = true,
      badge = "Web",
    ),
  )

  fun findById(modelId: String): AiModelSpec =
    models.firstOrNull { it.id == modelId } ?: defaultModel()

  fun defaultModel(): AiModelSpec =
    if (isProviderConfigured(AiProvider.OPENAI)) {
      models.first { it.id == "gpt-4.1" }
    } else {
      models.first { it.id == "gemini-4-hydrogen" }
    }

  fun isProviderConfigured(provider: AiProvider): Boolean =
    when (provider) {
      AiProvider.GEMINI -> true
      AiProvider.OPENAI -> isValidSecret(BuildConfig.OPENAI_API_KEY)
      AiProvider.ANTHROPIC -> isValidSecret(BuildConfig.ANTHROPIC_API_KEY)
      AiProvider.PERPLEXITY -> isValidSecret(BuildConfig.PERPLEXITY_API_KEY)
    }

  private fun isValidSecret(value: String): Boolean =
    value.isNotBlank() && !value.startsWith("YOUR_") && !value.startsWith("MY_")
}

@Keep
@IgnoreExtraProperties
data class Conversation(
  @DocumentId val id: String = "",
  val userId: String = "",
  val title: String = "New Chat",
  val modelId: String = "gemini-4-hydrogen",
  val provider: String = AiProvider.GEMINI.name,
  val lastMessagePreview: String = "",
  val messageCount: Long = 0L,
  val webSearchEnabled: Boolean = true,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun resolvedProvider(): AiProvider = AiProvider.fromString(provider)
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
  @DocumentId val id: String = "",
  val userId: String = "",
  val conversationId: String = "",
  val role: String = MessageRole.ASSISTANT.name,
  val content: String = "",
  val provider: String = AiProvider.GEMINI.name,
  val modelId: String = "",
  val citations: List<String> = emptyList(),
  val voiceInput: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
) {
  fun resolvedRole(): MessageRole = MessageRole.fromString(role)
  fun resolvedProvider(): AiProvider? =
    if (provider == "USER") null else AiProvider.fromString(provider)
}
