package com.example.ui.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AiModelCatalog
import com.example.model.AiModelSpec
import com.example.model.AiProvider

data class AiToolPreset(
  val id: String,
  val title: String,
  val subtitle: String,
  val badge: String,
  val icon: ImageVector,
  val inputLabel: String,
  val inputHint: String,
  val enableWebSearch: Boolean,
  val preferredModelId: String,
  val buildPrompt: (String) -> String,
)

private val AiToolsList =
  listOf(
    AiToolPreset(
      id = "deep_research",
      title = "Deep Web Research",
      subtitle = "Synthesize live internet findings with structured insights and citations.",
      badge = "Web Live",
      icon = Icons.Rounded.TravelExplore,
      inputLabel = "Research topic or question",
      inputHint = "e.g., Latest breakthroughs in solid-state EV batteries 2026",
      enableWebSearch = true,
      preferredModelId =
        if (AiModelCatalog.isProviderConfigured(AiProvider.PERPLEXITY)) "sonar-pro"
        else if (AiModelCatalog.isProviderConfigured(AiProvider.OPENAI)) "gpt-4.1"
        else "gemini-4-hydrogen",
      buildPrompt = { input ->
        "Conduct a thorough, well-structured research briefing on: \"$input\". Include an executive summary, key recent developments, pros/cons or trade-offs, and cite reliable sources."
      },
    ),
    AiToolPreset(
      id = "code_architect",
      title = "Code Architect & Fixer",
      subtitle = "Debug stack traces, refactor algorithms, or design clean architecture.",
      badge = "Dev",
      icon = Icons.Rounded.Code,
      inputLabel = "Paste code, bug, or feature spec",
      inputHint = "e.g., Fix memory leak in Kotlin Flow collector or write binary search",
      enableWebSearch = false,
      preferredModelId =
        if (AiModelCatalog.isProviderConfigured(AiProvider.OPENAI)) "o4-mini"
        else "gemini-4-hydrogen",
      buildPrompt = { input ->
        "Act as a principal software engineer. Analyze and solve the following:\n\n$input\n\nProvide clean, production-ready code, explain root causes or edge cases, and mention time/space complexity where relevant."
      },
    ),
    AiToolPreset(
      id = "smart_summarizer",
      title = "Smart Summarizer",
      subtitle = "Distill long articles, notes, or transcripts into TL;DR & action items.",
      badge = "Speed",
      icon = Icons.Rounded.Summarize,
      inputLabel = "Paste text or notes to summarize",
      inputHint = "Paste meeting notes, essay, or article text...",
      enableWebSearch = false,
      preferredModelId = "gemini-3.5-flash-lite",
      buildPrompt = { input ->
        "Summarize the following text into: 1) One-sentence TL;DR, 2) Top 5 key takeaways, and 3) Concrete next action items.\n\nText:\n$input"
      },
    ),
    AiToolPreset(
      id = "universal_translator",
      title = "Universal Translator",
      subtitle = "Natural localization across languages with tone and nuance notes.",
      badge = "Global",
      icon = Icons.Rounded.Translate,
      inputLabel = "Target language & text to translate",
      inputHint = "e.g., To Japanese (polite business): Thank you for partnering with us.",
      enableWebSearch = false,
      preferredModelId = "gemini-4-hydrogen",
      buildPrompt = { input ->
        "Translate naturally with native phrasing and brief cultural/tone notes for:\n\n$input"
      },
    ),
    AiToolPreset(
      id = "executive_writer",
      title = "Executive Writer",
      subtitle = "Craft crisp emails, startup pitches, announcements, or polished copy.",
      badge = "Pro Copy",
      icon = Icons.Rounded.EditNote,
      inputLabel = "What do you want to write?",
      inputHint = "e.g., Concise launch email announcing RNAX GPT mobile app",
      enableWebSearch = false,
      preferredModelId =
        if (AiModelCatalog.isProviderConfigured(AiProvider.ANTHROPIC)) "claude-sonnet-4-20250514"
        else "gemini-4-hydrogen",
      buildPrompt = { input ->
        "Draft a polished, high-impact piece for: $input. Provide the main ready-to-send version plus one shorter ultra-concise variation."
      },
    ),
    AiToolPreset(
      id = "study_coach",
      title = "Study & Quiz Coach",
      subtitle = "Master any subject with intuitive analogies and a 3-question quiz.",
      badge = "Learn",
      icon = Icons.Rounded.School,
      inputLabel = "Topic you want to master",
      inputHint = "e.g., How transformer self-attention works",
      enableWebSearch = false,
      preferredModelId = "gemini-4-hydrogen",
      buildPrompt = { input ->
        "Teach me \"$input\" step by step from first principles using clear analogies, then give me 3 short multiple-choice practice questions (without revealing answers until I reply)."
      },
    ),
  )

@Composable
fun AiToolsScreen(
  onLaunchTool: (model: AiModelSpec, prompt: String, webSearch: Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  var activeTool by remember { mutableStateOf<AiToolPreset?>(null) }
  var toolInput by remember { mutableStateOf("") }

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
              imageVector = Icons.Rounded.Widgets,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text("AI Tools Hub", style = MaterialTheme.typography.titleLarge)
              Text(
                "Launch specialized workflows tuned for the best engine",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 260.dp),
        modifier = Modifier.widthIn(max = 920.dp).fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        items(AiToolsList, key = { it.id }) { tool ->
          Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
              Modifier.fillMaxWidth()
                .testTag("ai_tool_${tool.id}")
                .clickable {
                  toolInput = ""
                  activeTool = tool
                },
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Surface(
                  modifier = Modifier.size(40.dp),
                  shape = CircleShape,
                  color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = tool.icon,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                }
                Surface(
                  shape = MaterialTheme.shapes.small,
                  color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                ) {
                  Text(
                    text = tool.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }

              Text(
                text = tool.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
              ) {
                Text(
                  text = "Open tool",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    }
  }

  activeTool?.let { tool ->
    AlertDialog(
      onDismissRequest = { activeTool = null },
      title = { Text(tool.title) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = tool.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = toolInput,
            onValueChange = { toolInput = it },
            label = { Text(tool.inputLabel) },
            placeholder = { Text(tool.inputHint) },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth().testTag("ai_tool_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val clean = toolInput.trim()
            if (clean.isNotEmpty()) {
              val spec = AiModelCatalog.findById(tool.preferredModelId)
              val formatted = tool.buildPrompt(clean)
              activeTool = null
              onLaunchTool(spec, formatted, tool.enableWebSearch)
            }
          },
          enabled = toolInput.isNotBlank(),
          modifier = Modifier.testTag("ai_tool_launch_button"),
        ) {
          Text("Run in Chat")
        }
      },
      dismissButton = {
        TextButton(onClick = { activeTool = null }) {
          Text("Cancel")
        }
      },
    )
  }
}
