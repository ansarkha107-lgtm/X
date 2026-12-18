package com.example.ui.studio

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.BitmapHelper
import com.example.ai.ImageEngine
import com.example.ai.StudioAspectRatio
import kotlinx.coroutines.launch

@Composable
fun ImageStudioScreen(
  viewModel: ImageStudioViewModel,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val engine by viewModel.selectedEngine.collectAsStateWithLifecycle()
  val ratio by viewModel.selectedRatio.collectAsStateWithLifecycle()
  val referenceBitmap by viewModel.referenceBitmap.collectAsStateWithLifecycle()

  var prompt by rememberSaveable { mutableStateOf("") }

  val photoPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        scope.launch {
          val bmp = BitmapHelper.decodeScaledBitmap(context, uri, 1280)
          if (bmp != null) {
            viewModel.setReferenceBitmap(bmp)
          } else {
            Toast.makeText(context, "Could not load selected image.", Toast.LENGTH_SHORT).show()
          }
        }
      }
    }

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
              imageVector = Icons.Rounded.Palette,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text("AI Image Studio", style = MaterialTheme.typography.titleLarge)
              Text(
                "Generate & edit artwork with Nano Banana 2.1 or GPT Image",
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
      modifier = Modifier.fillMaxSize().padding(innerPadding).imePadding(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier.widthIn(max = 720.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ImageEngine.entries.forEach { item ->
            val selected = item == engine
            Surface(
              shape = CircleShape,
              color =
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
              border =
                BorderStroke(
                  1.dp,
                  if (selected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.outlineVariant,
                ),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .clickable { viewModel.setEngine(item) },
            ) {
              Text(
                text = item.displayName,
                style = MaterialTheme.typography.labelLarge,
                color =
                  if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                  else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
              )
            }
          }
        }

        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          StudioAspectRatio.entries.forEach { item ->
            val selected = item == ratio
            Surface(
              shape = MaterialTheme.shapes.small,
              color =
                if (selected) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              border =
                BorderStroke(
                  1.dp,
                  if (selected) MaterialTheme.colorScheme.secondary
                  else MaterialTheme.colorScheme.outlineVariant,
                ),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .clickable { viewModel.setAspectRatio(item) },
            ) {
              Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                color =
                  if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                  else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }
          }
        }

        if (referenceBitmap != null) {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Image(
                bitmap = referenceBitmap!!.asImageBitmap(),
                contentDescription = "Reference image for editing",
                modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.small),
                contentScale = ContentScale.Crop,
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text("Image-to-Image Edit Mode", style = MaterialTheme.typography.titleSmall)
                Text(
                  "Describe changes to apply to this photo.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(onClick = { viewModel.setReferenceBitmap(null) }) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove reference image")
              }
            }
          }
        }

        OutlinedTextField(
          value = prompt,
          onValueChange = { prompt = it },
          label = {
            Text(
              if (referenceBitmap != null) "Describe edits (e.g. 'Add aurora sky')"
              else "Describe the image to create"
            )
          },
          modifier = Modifier.fillMaxWidth().testTag("studio_prompt_input"),
          minLines = 2,
          maxLines = 4,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = {
              photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            },
            modifier = Modifier.height(48.dp).testTag("studio_pick_photo_button"),
          ) {
            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Edit Photo")
          }

          Button(
            onClick = { viewModel.generate(prompt) },
            enabled = prompt.isNotBlank() && uiState !is ImageGenUiState.Loading,
            modifier = Modifier.weight(1f).height(48.dp).testTag("studio_generate_button"),
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (referenceBitmap != null) "Apply Edit" else "Generate Image")
          }
        }

        Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp),
        ) {
          Box(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            contentAlignment = Alignment.Center,
          ) {
            when (val state = uiState) {
              is ImageGenUiState.Idle -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Icon(
                    imageVector = Icons.Rounded.Brush,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                  )
                  Spacer(modifier = Modifier.height(10.dp))
                  Text(
                    "Your AI artwork appears here",
                    style = MaterialTheme.typography.titleMedium,
                  )
                  Spacer(modifier = Modifier.height(4.dp))
                  Text(
                    "Try: 'Bioluminescent glass dragon in a rainy Tokyo alley, 3D octane render'",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              is ImageGenUiState.Loading -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  CircularProgressIndicator(strokeWidth = 3.dp)
                  Spacer(modifier = Modifier.height(14.dp))
                  Text(
                    "Synthesizing with ${engine.displayName}...",
                    style = MaterialTheme.typography.titleSmall,
                  )
                  Text(
                    "High-resolution generation typically takes 20–50 seconds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              is ImageGenUiState.Error -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(30.dp),
                  )
                  Spacer(modifier = Modifier.height(8.dp))
                  Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                  )
                }
              }
              is ImageGenUiState.Success -> {
                Column(
                  modifier = Modifier.fillMaxWidth(),
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Image(
                    bitmap = state.bitmap.asImageBitmap(),
                    contentDescription = "Generated artwork for ${state.prompt}",
                    modifier =
                      Modifier.fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .clip(MaterialTheme.shapes.medium),
                    contentScale = ContentScale.Fit,
                  )
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    OutlinedButton(
                      onClick = { viewModel.setReferenceBitmap(state.bitmap) },
                      modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                      Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Edit This")
                    }
                    Button(
                      onClick = {
                        scope.launch {
                          BitmapHelper.saveToGallery(context, state.bitmap)
                            .onSuccess {
                              Toast.makeText(context, "Saved to Pictures/RNAX GPT", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure {
                              Toast.makeText(
                                context,
                                it.localizedMessage ?: "Save failed",
                                Toast.LENGTH_SHORT,
                              ).show()
                            }
                        }
                      },
                      modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                      Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Save PNG")
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
