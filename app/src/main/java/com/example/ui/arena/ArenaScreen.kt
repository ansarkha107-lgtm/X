package com.example.ui.arena

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AiModelSpec
import com.example.ui.chat.ModelPickerBottomSheet
import com.example.ui.chat.VoiceListeningBar
import com.example.ui.chat.providerAccentColor
import com.example.voice.VoiceInputController
import com.example.voice.VoiceInputState

@Composable
fun ArenaScreen(
  viewModel: ArenaViewModel,
  onContinueInChat: (model: AiModelSpec, prompt: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  var draft by rememberSaveable { mutableStateOf("") }
  var pickingForLaneA by remember { mutableStateOf<Boolean?>(null) }

  val voiceInput = remember(context) { VoiceInputController(context) }
  val voiceState by voiceInput.state.collectAsStateWithLifecycle()

  DisposableEffect(Unit) { onDispose { voiceInput.destroy() } }

  val startVoice = remember(voiceInput, viewModel) {
    {
      voiceInput.startListening { transcript ->
        draft = transcript
        viewModel.runComparison(transcript)
      }
    }
  }

  val permLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) startVoice()
      else Toast.makeText(context, "Microphone permission is required.", Toast.LENGTH_SHORT).show()
    }

  val isBusy = uiState.laneA.isStreaming || uiState.laneB.isStreaming

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      Surface(color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.CompareArrows,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text("Model Arena", style = MaterialTheme.typography.titleLarge)
              Text(
                "Compare two AI engines side by side",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(onClick = { viewModel.toggleWebSearch(!uiState.webSearchEnabled) }) {
              Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = "Toggle live web search",
                tint =
                  if (uiState.webSearchEnabled) MaterialTheme.colorScheme.secondary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
      }
    },
    bottomBar = {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
      ) {
        if (voiceState is VoiceInputState.Listening) {
          VoiceListeningBar(
            voiceState = voiceState as VoiceInputState.Listening,
            onStopAndSend = { voiceInput.finishListening() },
            onCancel = { voiceInput.cancel() },
          )
        }
        Surface(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
          shape = RoundedCornerShape(28.dp),
          color = MaterialTheme.colorScheme.surfaceVariant,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
          ) {
            TextField(
              value = draft,
              onValueChange = { draft = it },
              placeholder = { Text("Compare two models on any prompt...") },
              modifier = Modifier.weight(1f).testTag("arena_prompt_input"),
              maxLines = 4,
              keyboardOptions =
                KeyboardOptions(
                  capitalization = KeyboardCapitalization.Sentences,
                  imeAction = ImeAction.Send,
                ),
              keyboardActions =
                KeyboardActions(
                  onSend = {
                    if (!isBusy && draft.isNotBlank()) {
                      val p = draft.trim()
                      draft = ""
                      viewModel.runComparison(p)
                    }
                  }
                ),
              colors =
                TextFieldDefaults.colors(
                  focusedContainerColor = Color.Transparent,
                  unfocusedContainerColor = Color.Transparent,
                  focusedIndicatorColor = Color.Transparent,
                  unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            IconButton(
              onClick = {
                if (voiceState is VoiceInputState.Listening) {
                  voiceInput.finishListening()
                } else {
                  val granted =
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                      PackageManager.PERMISSION_GRANTED
                  if (granted) startVoice() else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
              },
              modifier = Modifier.testTag("arena_voice_button"),
            ) {
              Icon(
                imageVector =
                  if (voiceState is VoiceInputState.Listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = "Voice compare",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
            if (isBusy) {
              IconButton(onClick = { viewModel.stopBattle() }) {
                Icon(
                  imageVector = Icons.Rounded.Stop,
                  contentDescription = "Stop comparison",
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            } else {
              IconButton(
                onClick = {
                  val p = draft.trim()
                  if (p.isNotEmpty()) {
                    draft = ""
                    viewModel.runComparison(p)
                  }
                },
                enabled = draft.isNotBlank(),
                modifier = Modifier.testTag("arena_send_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.Send,
                  contentDescription = "Run comparison",
                  tint =
                    if (draft.isNotBlank()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .verticalScroll(rememberScrollState())
          .padding(14.dp)
    ) {
      val sideBySide = maxWidth >= 680.dp
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (uiState.prompt.isNotBlank()) {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = uiState.prompt,
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        if (sideBySide) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            ArenaLaneCard(
              label = "ENGINE A",
              lane = uiState.laneA,
              onPickModel = { pickingForLaneA = true },
              onCopy = { copyText(context, it) },
              onContinue = {
                if (uiState.prompt.isNotBlank()) onContinueInChat(uiState.laneA.model, uiState.prompt)
              },
              modifier = Modifier.weight(1f),
            )
            ArenaLaneCard(
              label = "ENGINE B",
              lane = uiState.laneB,
              onPickModel = { pickingForLaneA = false },
              onCopy = { copyText(context, it) },
              onContinue = {
                if (uiState.prompt.isNotBlank()) onContinueInChat(uiState.laneB.model, uiState.prompt)
              },
              modifier = Modifier.weight(1f),
            )
          }
        } else {
          ArenaLaneCard(
            label = "ENGINE A",
            lane = uiState.laneA,
            onPickModel = { pickingForLaneA = true },
            onCopy = { copyText(context, it) },
            onContinue = {
              if (uiState.prompt.isNotBlank()) onContinueInChat(uiState.laneA.model, uiState.prompt)
            },
            modifier = Modifier.fillMaxWidth(),
          )
          ArenaLaneCard(
            label = "ENGINE B",
            lane = uiState.laneB,
            onPickModel = { pickingForLaneA = false },
            onCopy = { copyText(context, it) },
            onContinue = {
              if (uiState.prompt.isNotBlank()) onContinueInChat(uiState.laneB.model, uiState.prompt)
            },
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }
  }

  pickingForLaneA?.let { isA ->
    ModelPickerBottomSheet(
      selectedModel = if (isA) uiState.laneA.model else uiState.laneB.model,
      onSelectModel = { spec -> if (isA) viewModel.setModelA(spec) else viewModel.setModelB(spec) },
      onDismiss = { pickingForLaneA = null },
    )
  }
}

@Composable
private fun ArenaLaneCard(
  label: String,
  lane: ArenaLaneState,
  onPickModel: () -> Unit,
  onCopy: (String) -> Unit,
  onContinue: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          modifier = Modifier.minimumInteractiveComponentSize().clickable { onPickModel() },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(8.dp)
                  .clip(CircleShape)
                  .background(providerAccentColor(lane.model.provider))
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "$label · ${lane.model.displayName}",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = Icons.Rounded.KeyboardArrowDown,
              contentDescription = "Change model",
              modifier = Modifier.size(16.dp),
            )
          }
        }

        if (lane.isStreaming) {
          CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else if (lane.elapsedMs != null) {
          Text(
            text = "${lane.elapsedMs}ms",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
      }

      when {
        lane.errorMessage != null -> {
          Text(
            text = lane.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
        lane.text.isBlank() && lane.isStreaming -> {
          Text(
            text = "Streaming response...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        lane.text.isBlank() -> {
          Text(
            text = "Ready to battle. Send a prompt below to compare outputs in real time.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        else -> {
          SelectionContainer {
            Text(
              text = if (lane.isStreaming) "${lane.text} ▍" else lane.text,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }

      if (lane.text.isNotBlank() && !lane.isStreaming) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = { onCopy(lane.text) }) {
            Icon(
              imageVector = Icons.Rounded.ContentCopy,
              contentDescription = "Copy response",
              modifier = Modifier.size(18.dp),
            )
          }
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.minimumInteractiveComponentSize().clickable { onContinue() },
          ) {
            Text(
              text = "Open in Chat",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            )
          }
        }
      }
    }
  }
}

private fun copyText(context: Context, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
  cm.setPrimaryClip(ClipData.newPlainText("RNAX Arena", text))
  Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}
