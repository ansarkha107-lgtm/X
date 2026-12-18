package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AiImageService
import com.example.ai.AiStreamingService
import com.example.auth.AuthScreen
import com.example.core.configureAppCheck
import com.example.data.ChatRepository
import com.example.data.UserPreferencesRepository
import com.example.ui.arena.ArenaScreen
import com.example.ui.arena.ArenaViewModel
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ChatViewModel
import com.example.ui.studio.ImageStudioScreen
import com.example.ui.studio.ImageStudioViewModel
import com.example.ui.theme.RnaxGptTheme
import com.example.ui.tools.AiToolsScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class RnaxTab(
  val label: String,
  val icon: ImageVector,
) {
  CHAT("Chat", Icons.Rounded.Forum),
  ARENA("Arena", Icons.Rounded.CompareArrows),
  STUDIO("Studio", Icons.Rounded.Palette),
  TOOLS("Tools", Icons.Rounded.Widgets),
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
  val listener = FirebaseAuth.AuthStateListener { auth -> trySend(auth.currentUser) }
  addAuthStateListener(listener)
  awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls
    configureAppCheck(this, intent)

    enableEdgeToEdge()
    setContent {
      RnaxGptTheme {
        AppNavigation()
      }
    }
  }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
  val currentUser by
    auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
  val user = currentUser

  if (user == null) {
    AuthScreen(onAuthSuccess = {})
  } else {
    val uid = user.uid
    key(uid) {
      val chatViewModel: ChatViewModel =
        viewModel(
          key = uid,
          factory =
            viewModelFactory {
              initializer {
                val app =
                  checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                  }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ChatViewModel(
                  chatRepository = ChatRepository(db = db, auth = auth),
                  aiService = AiStreamingService(),
                  preferencesRepository = UserPreferencesRepository(app.applicationContext),
                  currentUserId = uid,
                )
              }
            },
        )

      val arenaViewModel: ArenaViewModel =
        viewModel(
          key = "arena_$uid",
          factory =
            viewModelFactory {
              initializer {
                ArenaViewModel(aiService = AiStreamingService())
              }
            },
        )

      val imageStudioViewModel: ImageStudioViewModel =
        viewModel(
          key = "studio_$uid",
          factory =
            viewModelFactory {
              initializer {
                ImageStudioViewModel(imageService = AiImageService())
              }
            },
        )

      RnaxAuthenticatedShell(
        chatViewModel = chatViewModel,
        arenaViewModel = arenaViewModel,
        imageStudioViewModel = imageStudioViewModel,
      )
    }
  }
}

@Composable
private fun RnaxAuthenticatedShell(
  chatViewModel: ChatViewModel,
  arenaViewModel: ArenaViewModel,
  imageStudioViewModel: ImageStudioViewModel,
) {
  var activeTab by rememberSaveable { mutableStateOf(RnaxTab.CHAT) }

  BackHandler(enabled = activeTab != RnaxTab.CHAT) {
    activeTab = RnaxTab.CHAT
  }

  val renderActiveTab: @Composable (Modifier) -> Unit = { contentModifier ->
    when (activeTab) {
      RnaxTab.CHAT -> ChatScreen(viewModel = chatViewModel, modifier = contentModifier)
      RnaxTab.ARENA ->
        ArenaScreen(
          viewModel = arenaViewModel,
          onContinueInChat = { model, prompt ->
            chatViewModel.launchPresetInNewChat(model = model, prompt = prompt, webSearch = true)
            activeTab = RnaxTab.CHAT
          },
          modifier = contentModifier,
        )
      RnaxTab.STUDIO ->
        ImageStudioScreen(viewModel = imageStudioViewModel, modifier = contentModifier)
      RnaxTab.TOOLS ->
        AiToolsScreen(
          onLaunchTool = { model, prompt, webSearch ->
            chatViewModel.launchPresetInNewChat(
              model = model,
              prompt = prompt,
              webSearch = webSearch,
            )
            activeTab = RnaxTab.CHAT
          },
          modifier = contentModifier,
        )
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isExpanded = maxWidth >= 840.dp
    if (isExpanded) {
      Row(modifier = Modifier.fillMaxSize()) {
        NavigationRail(
          containerColor = MaterialTheme.colorScheme.surface,
          modifier = Modifier.statusBarsPadding().navigationBarsPadding(),
        ) {
          RnaxTab.entries.forEach { tab ->
            NavigationRailItem(
              selected = activeTab == tab,
              onClick = { activeTab = tab },
              icon = { Icon(imageVector = tab.icon, contentDescription = tab.label) },
              label = { Text(tab.label) },
              modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
            )
          }
        }
        Box(modifier = Modifier.weight(1f).fillMaxHeight().navigationBarsPadding()) {
          renderActiveTab(Modifier.fillMaxSize())
        }
      }
    } else {
      Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
          ) {
            RnaxTab.entries.forEach { tab ->
              NavigationBarItem(
                selected = activeTab == tab,
                onClick = { activeTab = tab },
                icon = { Icon(imageVector = tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
              )
            }
          }
        },
      ) { innerPadding ->
        Box(
          modifier =
            Modifier.fillMaxSize()
              .padding(innerPadding)
              .consumeWindowInsets(innerPadding)
        ) {
          renderActiveTab(Modifier.fillMaxSize())
        }
      }
    }
  }
}
