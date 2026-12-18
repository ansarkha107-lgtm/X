package com.example.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.BitmapHelper
import com.example.auth.signOut
import com.example.model.AiModelCatalog
import com.example.model.AiModelSpec
import com.example.model.AiProvider
import com.example.model.ChatMessage
import com.example.model.Conversation
import com.example.model.MessageRole
import com.example.voice.VoiceInputController
import com.example.voice.VoiceInputState
import com.example.voice.VoiceOutputController
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
  viewModel: ChatViewModel,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
  val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
  val activeConvId by viewModel.activeConversationId.collectAsStateWithLifecycle()
  val selectedModel by viewModel.selectedModel.collectAsStateWithLifecycle()
  val webSearchEnabled by viewModel.webSearchEnabled.collectAsStateWithLifecycle()
  val attachedImage by viewModel.attachedImage.collectAsStateWithLifecycle()
  val isEnhancingPrompt by viewModel.isEnhancingPrompt.collectAsStateWithLifecycle()
  val streamingState by viewModel.streamingState.collectAsStateWithLifecycle()
  val preferences by viewModel.preferences.collectAsStateWithLifecycle()

  val voiceInput = remember(context) { VoiceInputController(context) }
  val voiceOutput = remember(context) { VoiceOutputController(context) }
  val voiceState by voiceInput.state.collectAsStateWithLifecycle()
  val speakingMessageId by voiceOutput.speakingMessageId.collectAsStateWithLifecycle()

  DisposableEffect(Unit) {
    onDispose {
      voiceInput.destroy()
      voiceOutput.destroy()
    }
  }

  var promptDraft by rememberSaveable { mutableStateOf("") }
  var showModelPicker by remember { mutableStateOf(false) }
  var showSettings by remember { mutableStateOf(false) }

  val photoPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        scope.launch {
          val bmp = BitmapHelper.decodeScaledBitmap(context, uri, 1280)
          if (bmp != null) {
            viewModel.setAttachedImage(bmp)
          } else {
            Toast.makeText(context, "Could not load selected image.", Toast.LENGTH_SHORT).show()
          }
        }
      }
    }

  val startVoiceCapture = remember(voiceInput, viewModel, voiceOutput) {
    {
      voiceOutput.stop()
      voiceInput.startListening { transcript ->
        viewModel.sendMessage(
          rawPrompt = transcript,
          fromVoice = true,
          onCompletedForTts = { msgId, reply -> voiceOutput.speak(msgId, reply) },
        )
      }
    }
  }

  val audioPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        startVoiceCapture()
      } else {
        Toast.makeText(
          context,
          "Microphone permission is needed for voice input.",
          Toast.LENGTH_SHORT,
        ).show()
      }
    }

  val onMicPressed = {
    if (voiceState is VoiceInputState.Listening) {
      voiceInput.finishListening()
    } else {
      val hasPerm =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
      if (hasPerm) {
        startVoiceCapture()
      } else {
        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
      }
    }
  }

  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

  val sidebarContent: @Composable () -> Unit = {
    ConversationDrawerContent(
      conversationsState = conversationsState,
      activeConversationId = activeConvId,
      userEmail = Firebase.auth.currentUser?.email ?: "Signed in",
      onNewChat = {
        viewModel.startNewConversation()
        scope.launch { drawerState.close() }
      },
      onSelectConversation = { conv ->
        viewModel.selectConversation(conv)
        scope.launch { drawerState.close() }
      },
      onDeleteConversation = { convId -> viewModel.deleteConversation(convId) },
      onOpenSettings = {
        scope.launch { drawerState.close() }
        showSettings = true
      },
    )
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isExpandedLayout = maxWidth >= 900.dp

    if (isExpandedLayout) {
      PermanentNavigationDrawer(
        drawerContent = {
          PermanentDrawerSheet(
            modifier = Modifier.width(280.dp),
            drawerContainerColor = MaterialTheme.colorScheme.surface,
          ) {
            sidebarContent()
          }
        }
      ) {
        ChatWorkspace(
          isCompact = false,
          onOpenDrawer = {},
          selectedModel = selectedModel,
          webSearchEnabled = webSearchEnabled,
          attachedImage = attachedImage,
          isEnhancingPrompt = isEnhancingPrompt,
          messagesState = messagesState,
          streamingState = streamingState,
          voiceState = voiceState,
          speakingMessageId = speakingMessageId,
          promptDraft = promptDraft,
          onPromptDraftChange = { promptDraft = it },
          onOpenModelPicker = { showModelPicker = true },
          onSelectModel = { viewModel.selectModel(it) },
          onToggleWebSearch = { viewModel.toggleWebSearch(!webSearchEnabled) },
          onNewChat = { viewModel.startNewConversation() },
          onOpenSettings = { showSettings = true },
          onAttachPhoto = {
            photoPicker.launch(
              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
          },
          onClearAttachment = { viewModel.setAttachedImage(null) },
          onEnhancePrompt = {
            viewModel.enhanceDraftPrompt(promptDraft) { improved -> promptDraft = improved }
          },
          onSend = { text ->
            val trimmed = text.trim()
            if (trimmed.isNotEmpty() || attachedImage != null) {
              promptDraft = ""
              viewModel.sendMessage(trimmed)
            }
          },
          onStopGeneration = { viewModel.stopGeneration() },
          onMicPressed = onMicPressed,
          onCancelVoice = { voiceInput.cancel() },
          onDismissError = {
            viewModel.clearError()
            voiceInput.clearError()
          },
          onSwitchToGemini = {
            viewModel.clearError()
            viewModel.selectModel(AiModelCatalog.findById("gemini-4-hydrogen"))
          },
          onCopyText = { text ->
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("RNAX GPT", text))
            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
          },
          onToggleSpeak = { msgId, text ->
            if (speakingMessageId == msgId) voiceOutput.stop()
            else voiceOutput.speak(msgId, text)
          },
        )
      }
    } else {
      ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
          ModalDrawerSheet(
            modifier = Modifier.widthIn(max = 310.dp),
            drawerContainerColor = MaterialTheme.colorScheme.surface,
          ) {
            sidebarContent()
          }
        },
      ) {
        ChatWorkspace(
          isCompact = true,
          onOpenDrawer = { scope.launch { drawerState.open() } },
          selectedModel = selectedModel,
          webSearchEnabled = webSearchEnabled,
          attachedImage = attachedImage,
          isEnhancingPrompt = isEnhancingPrompt,
          messagesState = messagesState,
          streamingState = streamingState,
          voiceState = voiceState,
          speakingMessageId = speakingMessageId,
          promptDraft = promptDraft,
          onPromptDraftChange = { promptDraft = it },
          onOpenModelPicker = { showModelPicker = true },
          onSelectModel = { viewModel.selectModel(it) },
          onToggleWebSearch = { viewModel.toggleWebSearch(!webSearchEnabled) },
          onNewChat = { viewModel.startNewConversation() },
          onOpenSettings = { showSettings = true },
          onAttachPhoto = {
            photoPicker.launch(
              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
          },
          onClearAttachment = { viewModel.setAttachedImage(null) },
          onEnhancePrompt = {
            viewModel.enhanceDraftPrompt(promptDraft) { improved -> promptDraft = improved }
          },
          onSend = { text ->
            val trimmed = text.trim()
            if (trimmed.isNotEmpty() || attachedImage != null) {
              promptDraft = ""
              viewModel.sendMessage(trimmed)
            }
          },
          onStopGeneration = { viewModel.stopGeneration() },
          onMicPressed = onMicPressed,
          onCancelVoice = { voiceInput.cancel() },
          onDismissError = {
            viewModel.clearError()
            voiceInput.clearError()
          },
          onSwitchToGemini = {
            viewModel.clearError()
            viewModel.selectModel(AiModelCatalog.findById("gemini-4-hydrogen"))
          },
          onCopyText = { text ->
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("RNAX GPT", text))
            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
          },
          onToggleSpeak = { msgId, text ->
            if (speakingMessageId == msgId) voiceOutput.stop()
            else voiceOutput.speak(msgId, text)
          },
        )
      }
    }
  }

  if (showModelPicker) {
    ModelPickerBottomSheet(
      selectedModel = selectedModel,
      onSelectModel = { viewModel.selectModel(it) },
      onDismiss = { showModelPicker = false },
    )
  }

  if (showSettings) {
    SettingsBottomSheet(
      preferences = preferences,
      onToggleAutoSpeak = { viewModel.updateAutoSpeak(it) },
      onToggleWebSearchDefault = { viewModel.toggleWebSearch(it) },
      onSaveSystemInstruction = { viewModel.updateSystemInstruction(it) },
      onSignOut = {
        showSettings = false
        voiceInput.destroy()
        voiceOutput.destroy()
        signOut(credentialManager, scope)
      },
      onDismiss = { showSettings = false },
    )
  }
}

@Composable
private fun ConversationDrawerContent(
  conversationsState: UiState<List<Conversation>>,
  activeConversationId: String?,
  userEmail: String,
  onNewChat: () -> Unit,
  onSelectConversation: (Conversation) -> Unit,
  onDeleteConversation: (String) -> Unit,
  onOpenSettings: () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxHeight()
        .statusBarsPadding()
        .padding(horizontal = 14.dp, vertical = 12.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Rounded.AutoAwesome,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = "RNAX GPT",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      IconButton(
        onClick = onOpenSettings,
        modifier = Modifier.testTag("settings_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = "Settings",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Spacer(modifier = Modifier.height(8.dp))

    Button(
      onClick = onNewChat,
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("new_chat_button"),
      shape = MaterialTheme.shapes.medium,
    ) {
      Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text("New Conversation", style = MaterialTheme.typography.titleMedium)
    }

    Spacer(modifier = Modifier.height(14.dp))

    Text(
      text = "HISTORY",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when (conversationsState) {
        is UiState.Loading -> {
          CircularProgressIndicator(
            modifier = Modifier.align(Alignment.Center).size(28.dp),
            strokeWidth = 2.5.dp,
          )
        }
        is UiState.Error -> {
          Text(
            text = conversationsState.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(12.dp),
          )
        }
        is UiState.Success -> {
          val list = conversationsState.data
          if (list.isEmpty()) {
            Text(
              text = "Your synced AI chats will appear here.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
            )
          } else {
            LazyColumn(
              verticalArrangement = Arrangement.spacedBy(6.dp),
              contentPadding = PaddingValues(vertical = 4.dp),
            ) {
              items(list, key = { it.id }) { conv ->
                val isSelected = conv.id == activeConversationId
                Surface(
                  shape = MaterialTheme.shapes.medium,
                  color =
                    if (isSelected) {
                      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                    } else {
                      Color.Transparent
                    },
                  border =
                    if (isSelected) {
                      BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                    } else {
                      null
                    },
                  modifier =
                    Modifier.fillMaxWidth()
                      .minimumInteractiveComponentSize()
                      .clickable { onSelectConversation(conv) },
                ) {
                  Row(
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = conv.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = AiModelCatalog.findById(conv.modelId).displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                    IconButton(onClick = { onDeleteConversation(conv.id) }) {
                      Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete conversation",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(10.dp))
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = userEmail,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TextButton(onClick = onOpenSettings) {
        Text("Account")
      }
    }
  }
}

@Composable
private fun ChatWorkspace(
  isCompact: Boolean,
  onOpenDrawer: () -> Unit,
  selectedModel: AiModelSpec,
  webSearchEnabled: Boolean,
  attachedImage: Bitmap?,
  isEnhancingPrompt: Boolean,
  messagesState: UiState<List<ChatMessage>>,
  streamingState: ActiveStreamingState,
  voiceState: VoiceInputState,
  speakingMessageId: String?,
  promptDraft: String,
  onPromptDraftChange: (String) -> Unit,
  onOpenModelPicker: () -> Unit,
  onSelectModel: (AiModelSpec) -> Unit,
  onToggleWebSearch: () -> Unit,
  onNewChat: () -> Unit,
  onOpenSettings: () -> Unit,
  onAttachPhoto: () -> Unit,
  onClearAttachment: () -> Unit,
  onEnhancePrompt: () -> Unit,
  onSend: (String) -> Unit,
  onStopGeneration: () -> Unit,
  onMicPressed: () -> Unit,
  onCancelVoice: () -> Unit,
  onDismissError: () -> Unit,
  onSwitchToGemini: () -> Unit,
  onCopyText: (String) -> Unit,
  onToggleSpeak: (String, String) -> Unit,
) {
  val listState = rememberLazyListState()
  val messages = (messagesState as? UiState.Success)?.data ?: emptyList()

  LaunchedEffect(messages.size, streamingState.streamingText, streamingState.isGenerating) {
    val totalItems = messages.size + (if (streamingState.isGenerating) 2 else 0)
    if (totalItems > 0) {
      listState.animateScrollToItem(totalItems - 1)
    }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      Surface(
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
        tonalElevation = 1.dp,
      ) {
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (isCompact) {
              IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.testTag("menu_drawer_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Menu,
                  contentDescription = "Open conversation history",
                )
              }
            }

            Surface(
              shape = CircleShape,
              color = MaterialTheme.colorScheme.surfaceVariant,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier =
                Modifier.weight(1f, fill = false)
                  .minimumInteractiveComponentSize()
                  .testTag("model_selector_button")
                  .clickable { onOpenModelPicker() },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier =
                    Modifier.size(8.dp)
                      .clip(CircleShape)
                      .background(providerAccentColor(selectedModel.provider))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = selectedModel.displayName,
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                  imageVector = Icons.Rounded.KeyboardArrowDown,
                  contentDescription = "Switch AI model",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
              }
            }

            Spacer(modifier = Modifier.weight(1f))

            if (selectedModel.supportsWebSearch) {
              IconButton(
                onClick = onToggleWebSearch,
                modifier = Modifier.testTag("web_search_toggle"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Language,
                  contentDescription =
                    if (webSearchEnabled) "Web search enabled" else "Web search disabled",
                  tint =
                    if (webSearchEnabled) {
                      MaterialTheme.colorScheme.secondary
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
              }
            }

            IconButton(onClick = onNewChat) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "New chat",
              )
            }

            if (!isCompact) {
              IconButton(onClick = onOpenSettings) {
                Icon(
                  imageVector = Icons.Rounded.Tune,
                  contentDescription = "Settings",
                )
              }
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
            voiceState = voiceState,
            onStopAndSend = onMicPressed,
            onCancel = onCancelVoice,
          )
        }

        if (attachedImage != null) {
          Surface(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Image(
                bitmap = attachedImage.asImageBitmap(),
                contentDescription = "Attached image",
                modifier = Modifier.size(38.dp).clip(MaterialTheme.shapes.small),
                contentScale = ContentScale.Crop,
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = "Vision image attached",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Spacer(modifier = Modifier.width(6.dp))
              IconButton(onClick = onClearAttachment) {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "Remove attached image",
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }

        val combinedError =
          streamingState.errorMessage ?: (voiceState as? VoiceInputState.Error)?.message
        AnimatedVisibility(visible = combinedError != null) {
          Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            colors =
              CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
              ),
            shape = MaterialTheme.shapes.medium,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = combinedError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
              )
              if (selectedModel.provider != AiProvider.GEMINI &&
                combinedError.orEmpty().contains("API key", ignoreCase = true)
              ) {
                TextButton(onClick = onSwitchToGemini) {
                  Text("Use Gemini")
                }
              }
              IconButton(onClick = onDismissError) {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "Dismiss error",
                  tint = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }

        ComposerBar(
          promptDraft = promptDraft,
          onPromptDraftChange = onPromptDraftChange,
          isGenerating = streamingState.isGenerating,
          isListening = voiceState is VoiceInputState.Listening,
          isEnhancingPrompt = isEnhancingPrompt,
          hasAttachment = attachedImage != null,
          modelLabel = selectedModel.displayName,
          onAttachPhoto = onAttachPhoto,
          onEnhancePrompt = onEnhancePrompt,
          onMicPressed = onMicPressed,
          onSend = { onSend(promptDraft) },
          onStop = onStopGeneration,
        )
      }
    },
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      if (messagesState is UiState.Error) {
        Text(
          text = messagesState.message,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.padding(24.dp),
        )
      } else if (messages.isEmpty() && !streamingState.isGenerating) {
        EmptyChatCanvas(
          selectedModel = selectedModel,
          onSelectModel = onSelectModel,
          onPickPrompt = { onSend(it) },
          modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
        )
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(messages, key = { it.id }) { msg ->
            MessageBubble(
              message = msg,
              isSpeaking = speakingMessageId == msg.id,
              onCopy = onCopyText,
              onToggleSpeak = onToggleSpeak,
            )
          }

          if (streamingState.isGenerating && !streamingState.pendingUserPrompt.isNullOrBlank()) {
            item(key = "pending_user") {
              MessageBubble(
                message =
                  ChatMessage(
                    id = "pending_user",
                    role = MessageRole.USER.name,
                    content = streamingState.pendingUserPrompt,
                    provider = "USER",
                    modelId = selectedModel.id,
                    voiceInput = streamingState.pendingVoiceInput,
                  ),
                isSpeaking = false,
                onCopy = {},
                onToggleSpeak = { _, _ -> },
              )
            }

            item(key = "streaming_assistant") {
              if (streamingState.streamingText.isBlank()) {
                StreamingThinkingIndicator(selectedModel)
              } else {
                MessageBubble(
                  message =
                    ChatMessage(
                      id = "streaming_assistant",
                      role = MessageRole.ASSISTANT.name,
                      content = streamingState.streamingText,
                      provider = selectedModel.provider.name,
                      modelId = selectedModel.id,
                      citations = streamingState.streamingCitations,
                    ),
                  isSpeaking = false,
                  isStreaming = true,
                  onCopy = {},
                  onToggleSpeak = { _, _ -> },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StreamingThinkingIndicator(model: AiModelSpec) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CircularProgressIndicator(
      modifier = Modifier.size(16.dp),
      strokeWidth = 2.dp,
      color = providerAccentColor(model.provider),
    )
    Spacer(modifier = Modifier.width(10.dp))
    Text(
      text = "${model.displayName} is thinking...",
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatCanvas(
  selectedModel: AiModelSpec,
  onSelectModel: (AiModelSpec) -> Unit,
  onPickPrompt: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val quickModels =
    remember {
      listOf(
        AiModelCatalog.findById("gpt-4.1"),
        AiModelCatalog.findById("gemini-4-hydrogen"),
        AiModelCatalog.findById("claude-sonnet-4-20250514"),
        AiModelCatalog.findById("sonar-pro"),
      )
    }

  val starterPrompts =
    remember {
      listOf(
        "What's happening in AI & tech today?" to "Live web briefing",
        "Design a high-performance Kotlin Coroutines flow" to "Architecture & code",
        "Help me practice a concise product pitch" to "Voice-friendly coaching",
        "Compare quantum computing qubits vs classical bits" to "Deep dive explanation",
      )
    }

  Column(
    modifier = modifier.verticalScroll(rememberScrollState()).padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    Card(
      shape = MaterialTheme.shapes.large,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth().height(150.dp),
    ) {
      Box(modifier = Modifier.fillMaxSize()) {
        Image(
          painter = painterResource(id = R.drawable.img_rnax_hero_1797587621609),
          contentDescription = "RNAX GPT horizon",
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop,
        )
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9070B14)))
              )
        )
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
          Text(
            text = "Ask RNAX GPT anything",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
          )
          Text(
            text = "Speak, attach photos for Vision AI, or pick an engine below.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1),
          )
        }
      }
    }

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      quickModels.forEach { spec ->
        val active = spec.id == selectedModel.id
        Surface(
          shape = CircleShape,
          color =
            if (active) {
              MaterialTheme.colorScheme.primaryContainer
            } else {
              MaterialTheme.colorScheme.surfaceVariant
            },
          border =
            BorderStroke(
              1.dp,
              if (active) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.outlineVariant
              },
            ),
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .clickable { onSelectModel(spec) },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(7.dp)
                  .clip(CircleShape)
                  .background(providerAccentColor(spec.provider))
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = spec.displayName,
              style = MaterialTheme.typography.labelLarge,
              color =
                if (active) {
                  MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                  MaterialTheme.colorScheme.onSurface
                },
            )
          }
        }
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      starterPrompts.forEach { (prompt, subtitle) ->
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier =
            Modifier.fillMaxWidth()
              .clickable { onPickPrompt(prompt) },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = prompt,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ComposerBar(
  promptDraft: String,
  onPromptDraftChange: (String) -> Unit,
  isGenerating: Boolean,
  isListening: Boolean,
  isEnhancingPrompt: Boolean,
  hasAttachment: Boolean,
  modelLabel: String,
  onAttachPhoto: () -> Unit,
  onEnhancePrompt: () -> Unit,
  onMicPressed: () -> Unit,
  onSend: () -> Unit,
  onStop: () -> Unit,
) {
  Box(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
      shape = RoundedCornerShape(28.dp),
      color = MaterialTheme.colorScheme.surfaceVariant,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      tonalElevation = 2.dp,
    ) {
      Row(
        modifier = Modifier.padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom,
      ) {
        IconButton(
          onClick = onAttachPhoto,
          modifier = Modifier.testTag("attach_image_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.AddPhotoAlternate,
            contentDescription = "Attach photo for vision AI",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        TextField(
          value = promptDraft,
          onValueChange = onPromptDraftChange,
          placeholder = {
            Text(
              text = "Message $modelLabel...",
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          modifier = Modifier.weight(1f).testTag("prompt_input"),
          maxLines = 5,
          keyboardOptions =
            KeyboardOptions(
              capitalization = KeyboardCapitalization.Sentences,
              imeAction = ImeAction.Send,
            ),
          keyboardActions =
            KeyboardActions(
              onSend = {
                if (!isGenerating && (promptDraft.isNotBlank() || hasAttachment)) onSend()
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

        if (promptDraft.isNotBlank() && !isGenerating) {
          IconButton(
            onClick = onEnhancePrompt,
            enabled = !isEnhancingPrompt,
            modifier = Modifier.testTag("enhance_prompt_button"),
          ) {
            if (isEnhancingPrompt) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
              Icon(
                imageVector = Icons.Rounded.AutoFixHigh,
                contentDescription = "Enhance prompt with AI",
                tint = MaterialTheme.colorScheme.secondary,
              )
            }
          }
        }

        IconButton(
          onClick = onMicPressed,
          modifier = Modifier.testTag("voice_input_button"),
        ) {
          Icon(
            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
            contentDescription = if (isListening) "Stop voice input" else "Start voice input",
            tint =
              if (isListening) {
                MaterialTheme.colorScheme.error
              } else {
                MaterialTheme.colorScheme.primary
              },
          )
        }

        if (isGenerating) {
          IconButton(
            onClick = onStop,
            modifier = Modifier.testTag("stop_button"),
          ) {
            Surface(
              modifier = Modifier.size(36.dp),
              shape = CircleShape,
              color = MaterialTheme.colorScheme.errorContainer,
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.Stop,
                  contentDescription = "Stop generating",
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        } else {
          val canSend = promptDraft.isNotBlank() || hasAttachment
          IconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier.testTag("send_button"),
          ) {
            Surface(
              modifier = Modifier.size(36.dp),
              shape = CircleShape,
              color =
                if (canSend) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.surface
                },
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.Send,
                  contentDescription = "Send message",
                  tint =
                    if (canSend) {
                      MaterialTheme.colorScheme.onPrimary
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
}
