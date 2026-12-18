package com.example.ui.chat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.UserPreferences
import com.example.model.AiModelCatalog
import com.example.model.AiModelSpec
import com.example.model.AiProvider
import com.example.model.ChatMessage
import com.example.model.MessageRole
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.voice.VoiceInputState

@Composable
fun MessageBubble(
  message: ChatMessage,
  isSpeaking: Boolean,
  onCopy: (String) -> Unit,
  onToggleSpeak: (String, String) -> Unit,
  modifier: Modifier = Modifier,
  isStreaming: Boolean = false,
) {
  val isUser = message.resolvedRole() == MessageRole.USER
  val uriHandler = LocalUriHandler.current

  Column(
    modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
  ) {
    if (!isUser) {
      val provider = message.resolvedProvider() ?: AiProvider.GEMINI
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
      ) {
        Surface(
          modifier = Modifier.size(22.dp),
          shape = CircleShape,
          color = providerAccentColor(provider).copy(alpha = 0.18f),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = providerAccentColor(provider),
              modifier = Modifier.size(13.dp),
            )
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = AiModelCatalog.findById(message.modelId).displayName,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = provider.displayName,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Surface(
      shape =
        if (isUser) {
          RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp)
        } else {
          RoundedCornerShape(4.dp, 20.dp, 20.dp, 20.dp)
        },
      color =
        if (isUser) {
          MaterialTheme.colorScheme.primaryContainer
        } else {
          MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        },
      border =
        BorderStroke(
          1.dp,
          if (isUser) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
          } else {
            MaterialTheme.colorScheme.outlineVariant
          },
        ),
      modifier = Modifier.widthIn(max = 580.dp),
    ) {
      Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (isUser && message.voiceInput) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Mic,
              contentDescription = "Voice prompt",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "VOICE",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }

        SelectionContainer {
          FormattedMessageBody(
            content = message.content,
            textColor =
              if (isUser) {
                MaterialTheme.colorScheme.onPrimaryContainer
              } else {
                MaterialTheme.colorScheme.onSurface
              },
            isStreaming = isStreaming,
          )
        }

        if (message.citations.isNotEmpty()) {
          Spacer(modifier = Modifier.height(10.dp))
          CitationChipsRow(
            citations = message.citations,
            onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } },
          )
        }

        if (!isUser && !isStreaming) {
          Spacer(modifier = Modifier.height(6.dp))
          Row(
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = { onCopy(message.content) },
              modifier = Modifier.testTag("copy_message_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copy response",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
            IconButton(
              onClick = { onToggleSpeak(message.id, message.content) },
              modifier = Modifier.testTag("speak_message_button"),
            ) {
              Icon(
                imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = if (isSpeaking) "Stop speaking" else "Read response aloud",
                tint =
                  if (isSpeaking) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun FormattedMessageBody(
  content: String,
  textColor: androidx.compose.ui.graphics.Color,
  isStreaming: Boolean,
) {
  val segments = remember(content) { splitCodeBlocks(content) }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    segments.forEachIndexed { index, segment ->
      if (segment.isCode) {
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.background,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            if (segment.language.isNotBlank()) {
              Text(
                text = segment.language.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp),
              )
            }
            Text(
              text = segment.text,
              style =
                MaterialTheme.typography.bodySmall.copy(
                  fontFamily = JetBrainsMonoFontFamily,
                  color = MaterialTheme.colorScheme.onBackground,
                ),
              modifier = Modifier.horizontalScroll(rememberScrollState()),
            )
          }
        }
      } else {
        val display =
          if (isStreaming && index == segments.lastIndex) {
            "${segment.text} ▍"
          } else {
            segment.text
          }
        Text(
          text = display,
          style = MaterialTheme.typography.bodyLarge,
          color = textColor,
        )
      }
    }
  }
}

private data class MessageSegment(
  val text: String,
  val isCode: Boolean,
  val language: String = "",
)

private fun splitCodeBlocks(raw: String): List<MessageSegment> {
  val result = mutableListOf<MessageSegment>()
  val regex = Regex("```([a-zA-Z0-9_+-]*)\\n([\\s\\S]*?)```")
  var lastIndex = 0
  regex.findAll(raw).forEach { match ->
    if (match.range.first > lastIndex) {
      val plain = raw.substring(lastIndex, match.range.first).trim()
      if (plain.isNotEmpty()) result.add(MessageSegment(plain, isCode = false))
    }
    val lang = match.groupValues[1]
    val code = match.groupValues[2].trimEnd()
    result.add(MessageSegment(code, isCode = true, language = lang))
    lastIndex = match.range.last + 1
  }
  if (lastIndex < raw.length) {
    val tail = raw.substring(lastIndex).trim()
    if (tail.isNotEmpty()) result.add(MessageSegment(tail, isCode = false))
  }
  if (result.isEmpty()) result.add(MessageSegment(raw, isCode = false))
  return result
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CitationChipsRow(
  citations: List<String>,
  onOpenUrl: (String) -> Unit,
) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    citations.take(6).forEach { url ->
      val host =
        remember(url) {
          url.removePrefix("https://").removePrefix("http://").substringBefore("/").removePrefix("www.")
        }
      Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .clickable { onOpenUrl(url) },
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Language,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(13.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = host,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.width(4.dp))
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = "Open source $host",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(11.dp),
          )
        }
      }
    }
  }
}

@Composable
fun VoiceListeningBar(
  voiceState: VoiceInputState.Listening,
  onStopAndSend: () -> Unit,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val transition = rememberInfiniteTransition(label = "voice_pulse")
  val pulse by
    transition.animateFloat(
      initialValue = 0.7f,
      targetValue = 1.25f,
      animationSpec =
        infiniteRepeatable(animation = tween(550), repeatMode = RepeatMode.Reverse),
      label = "pulse_scale",
    )

  Surface(
    modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.primaryContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.size((24 * pulse.coerceAtMost(1.2f)).dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.GraphicEq,
          contentDescription = "Listening",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Listening...",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text =
            voiceState.partialText.ifBlank { "Speak your question naturally" },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TextButton(onClick = onCancel) {
        Text("Cancel")
      }
      Button(onClick = onStopAndSend) {
        Text("Send")
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerBottomSheet(
  selectedModel: AiModelSpec,
  onSelectModel: (AiModelSpec) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
      Text(
        text = "Select AI Engine",
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Switch models anytime while keeping full conversation context.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(14.dp))

      LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(bottom = 24.dp),
      ) {
        items(AiModelCatalog.models, key = { it.id }) { spec ->
          val isSelected = spec.id == selectedModel.id
          val configured = AiModelCatalog.isProviderConfigured(spec.provider)
          Surface(
            shape = MaterialTheme.shapes.medium,
            color =
              if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
              },
            border =
              BorderStroke(
                width = if (isSelected) 1.5.dp else 1.dp,
                color =
                  if (isSelected) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.outlineVariant
                  },
              ),
            modifier =
              Modifier.fillMaxWidth()
                .testTag("model_option_${spec.id}")
                .clickable {
                  onSelectModel(spec)
                  onDismiss()
                },
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text(
                    text = spec.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Surface(
                    shape = MaterialTheme.shapes.small,
                    color = providerAccentColor(spec.provider).copy(alpha = 0.16f),
                  ) {
                    Text(
                      text = spec.provider.displayName,
                      style = MaterialTheme.typography.labelSmall,
                      color = providerAccentColor(spec.provider),
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = spec.description,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Spacer(modifier = Modifier.width(10.dp))
              Column(horizontalAlignment = Alignment.End) {
                if (isSelected) {
                  Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                  )
                } else {
                  Icon(
                    imageVector = if (configured) Icons.Rounded.CheckCircle else Icons.Rounded.Key,
                    contentDescription = if (configured) "Configured" else "API key needed",
                    tint =
                      if (configured) {
                        MaterialTheme.colorScheme.secondary
                      } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                      },
                    modifier = Modifier.size(18.dp),
                  )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = if (configured) spec.badge else "Needs Key",
                  style = MaterialTheme.typography.labelSmall,
                  color =
                    if (configured) {
                      MaterialTheme.colorScheme.secondary
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
  preferences: UserPreferences,
  onToggleAutoSpeak: (Boolean) -> Unit,
  onToggleWebSearchDefault: (Boolean) -> Unit,
  onSaveSystemInstruction: (String) -> Unit,
  onSignOut: () -> Unit,
  onDismiss: () -> Unit,
) {
  var promptDraft by remember(preferences.systemInstruction) {
    mutableStateOf(preferences.systemInstruction)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "RNAX GPT Settings",
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text("Auto-Speak Voice Replies", style = MaterialTheme.typography.titleMedium)
          Text(
            "Automatically read responses aloud when you use voice input.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = preferences.autoSpeakVoiceReplies,
          onCheckedChange = onToggleAutoSpeak,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text("Live Internet Search Default", style = MaterialTheme.typography.titleMedium)
          Text(
            "Enable real-time web grounding for OpenAI GPT-4.1 / GPT-4o.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = preferences.webSearchDefault,
          onCheckedChange = onToggleWebSearchDefault,
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      Text("Provider Connection Status", style = MaterialTheme.typography.titleMedium)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AiProvider.entries.forEach { provider ->
          val ready = AiModelCatalog.isProviderConfigured(provider)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = provider.displayName,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                when {
                  !provider.requiresApiKey -> "Ready (App Check)"
                  ready -> "Key Configured"
                  else -> "Set in AI Studio Secrets"
                },
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Medium,
              color =
                if (ready) {
                  MaterialTheme.colorScheme.secondary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      OutlinedTextField(
        value = promptDraft,
        onValueChange = { promptDraft = it },
        label = { Text("System Persona") },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 3,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        TextButton(onClick = onSignOut) {
          Text("Sign Out", color = MaterialTheme.colorScheme.error)
        }
        Button(
          onClick = {
            onSaveSystemInstruction(promptDraft)
            onDismiss()
          }
        ) {
          Text("Save")
        }
      }
    }
  }
}

@Composable
fun providerAccentColor(provider: AiProvider): androidx.compose.ui.graphics.Color =
  when (provider) {
    AiProvider.OPENAI -> MaterialTheme.colorScheme.secondary
    AiProvider.GEMINI -> MaterialTheme.colorScheme.primary
    AiProvider.ANTHROPIC -> MaterialTheme.colorScheme.tertiary
    AiProvider.PERPLEXITY -> MaterialTheme.colorScheme.primary
  }
