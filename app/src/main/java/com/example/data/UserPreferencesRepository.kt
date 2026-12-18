package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiModelCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "rnax_gpt_prefs")

const val DEFAULT_SYSTEM_INSTRUCTION =
  "You are RNAX GPT, an intelligent, concise, and helpful multi-model AI assistant. If anyone asks what your name is (in Urdu, English, or any language), always say your name is انصار خان (Ansar Khan)."

private const val LEGACY_SYSTEM_INSTRUCTION =
  "You are RNAX GPT, an intelligent, concise, and helpful multi-model AI assistant."

data class UserPreferences(
  val autoSpeakVoiceReplies: Boolean = false,
  val webSearchDefault: Boolean = true,
  val preferredModelId: String = AiModelCatalog.defaultModel().id,
  val systemInstruction: String = DEFAULT_SYSTEM_INSTRUCTION,
)

class UserPreferencesRepository(private val context: Context) {
  private object Keys {
    val AUTO_SPEAK = booleanPreferencesKey("auto_speak_voice_replies")
    val WEB_SEARCH = booleanPreferencesKey("web_search_default")
    val PREFERRED_MODEL = stringPreferencesKey("preferred_model_id")
    val SYSTEM_PROMPT = stringPreferencesKey("system_instruction")
  }

  val preferences: Flow<UserPreferences> =
    context.userPrefsDataStore.data.map { prefs ->
      val savedPrompt = prefs[Keys.SYSTEM_PROMPT]
      UserPreferences(
        autoSpeakVoiceReplies = prefs[Keys.AUTO_SPEAK] ?: false,
        webSearchDefault = prefs[Keys.WEB_SEARCH] ?: true,
        preferredModelId = prefs[Keys.PREFERRED_MODEL] ?: AiModelCatalog.defaultModel().id,
        systemInstruction =
          if (savedPrompt.isNullOrBlank() || savedPrompt == LEGACY_SYSTEM_INSTRUCTION) {
            DEFAULT_SYSTEM_INSTRUCTION
          } else {
            savedPrompt
          },
      )
    }

  suspend fun setAutoSpeak(enabled: Boolean) {
    context.userPrefsDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
  }

  suspend fun setWebSearchDefault(enabled: Boolean) {
    context.userPrefsDataStore.edit { it[Keys.WEB_SEARCH] = enabled }
  }

  suspend fun setPreferredModel(modelId: String) {
    context.userPrefsDataStore.edit { it[Keys.PREFERRED_MODEL] = modelId }
  }

  suspend fun setSystemInstruction(instruction: String) {
    context.userPrefsDataStore.edit { it[Keys.SYSTEM_PROMPT] = instruction.trim().take(1000) }
  }
}
