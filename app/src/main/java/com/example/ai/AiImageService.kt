package com.example.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.model.AiModelCatalog
import com.example.model.AiProvider
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

private const val TAG = "AiImageService"
private const val IMAGE_TIMEOUT_MS = 60_000L

enum class StudioAspectRatio(val label: String, val geminiRatio: AspectRatio, val openAiSize: String) {
  SQUARE("1:1", AspectRatio.SQUARE_1x1, "1024x1024"),
  LANDSCAPE("16:9", AspectRatio.LANDSCAPE_16x9, "1536x1024"),
  PORTRAIT("9:16", AspectRatio.PORTRAIT_9x16, "1024x1536"),
  PHOTO_4_3("4:3", AspectRatio.LANDSCAPE_4x3, "1536x1024"),
  PHOTO_3_4("3:4", AspectRatio.PORTRAIT_3x4, "1024x1536"),
}

enum class ImageEngine(val displayName: String, val modelId: String, val subtitle: String) {
  GEMINI_NANO_BANANA(
    displayName = "Nano Banana 2.1",
    modelId = "gemini-nano-banana-2.1",
    subtitle = "Gemini image gen & editing",
  ),
  OPENAI_GPT_IMAGE(
    displayName = "GPT Image 1",
    modelId = "gpt-image-1",
    subtitle = "OpenAI studio image gen",
  ),
}

object BitmapHelper {
  suspend fun decodeScaledBitmap(
    context: Context,
    uri: Uri,
    maxDimension: Int = 1280,
  ): Bitmap? =
    withContext(Dispatchers.IO) {
      runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
          BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) return@runCatching null

        var sampleSize = 1
        while (origW / sampleSize > maxDimension * 2 || origH / sampleSize > maxDimension * 2) {
          sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded =
          context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
          } ?: return@runCatching null

        scaleDown(decoded, maxDimension)
      }.getOrNull()
    }

  fun scaleDown(bitmap: Bitmap, maxDimension: Int = 1280): Bitmap {
    val maxSide = maxOf(bitmap.width, bitmap.height)
    if (maxSide <= maxDimension) return bitmap
    val ratio = maxDimension.toFloat() / maxSide.toFloat()
    val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
  }

  fun toJpegBase64(bitmap: Bitmap, quality: Int = 85): String {
    val scaled = scaleDown(bitmap, 1280)
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
  }

  suspend fun saveToGallery(context: Context, bitmap: Bitmap): Result<Uri> =
    withContext(Dispatchers.IO) {
      runCatching {
        val filename = "RNAX_GPT_${System.currentTimeMillis()}.png"
        val values =
          ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/RNAX GPT")
              put(MediaStore.Images.Media.IS_PENDING, 1)
            }
          }
        val resolver = context.contentResolver
        val uri =
          resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Unable to create MediaStore entry.")
        resolver.openOutputStream(uri)?.use { stream ->
          if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
            throw IOException("Failed to write PNG bitmap.")
          }
        } ?: throw IOException("Unable to open gallery output stream.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          values.clear()
          values.put(MediaStore.Images.Media.IS_PENDING, 0)
          resolver.update(uri, values, null, null)
        }
        uri
      }
    }
}

class AiImageService {
  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(70, TimeUnit.SECONDS)
      .writeTimeout(20, TimeUnit.SECONDS)
      .build()
  }

  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

  private fun createGeminiImageModel(aspectRatio: StudioAspectRatio): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = ImageEngine.GEMINI_NANO_BANANA.modelId,
      generationConfig =
        generationConfig {
          responseModalities = listOf(ResponseModality.IMAGE)
          imageConfig =
            ImageConfig.builder().setAspectRatio(aspectRatio.geminiRatio).build()
        },
    )

  suspend fun generateOrEditImage(
    engine: ImageEngine,
    prompt: String,
    aspectRatio: StudioAspectRatio,
    referenceBitmap: Bitmap? = null,
  ): Bitmap =
    when (engine) {
      ImageEngine.GEMINI_NANO_BANANA ->
        generateWithGemini(prompt, aspectRatio, referenceBitmap)
      ImageEngine.OPENAI_GPT_IMAGE ->
        generateWithOpenAi(prompt, aspectRatio)
    }

  private suspend fun generateWithGemini(
    prompt: String,
    aspectRatio: StudioAspectRatio,
    referenceBitmap: Bitmap?,
  ): Bitmap {
    val model = createGeminiImageModel(aspectRatio)
    return withTimeout(IMAGE_TIMEOUT_MS) {
      val response =
        if (referenceBitmap != null) {
          val safeBitmap = BitmapHelper.scaleDown(referenceBitmap, 1280)
          model.generateContent(
            content {
              image(safeBitmap)
              text(prompt)
            }
          )
        } else {
          model.generateContent(prompt)
        }
      val imagePart =
        response.candidates
          .firstOrNull()
          ?.content
          ?.parts
          ?.filterIsInstance<ImagePart>()
          ?.firstOrNull()
      imagePart?.image
        ?: throw IllegalStateException("Gemini did not return an image for this prompt.")
    }
  }

  private suspend fun generateWithOpenAi(
    prompt: String,
    aspectRatio: StudioAspectRatio,
  ): Bitmap =
    withContext(Dispatchers.IO) {
      if (!AiModelCatalog.isProviderConfigured(AiProvider.OPENAI)) {
        throw IllegalStateException(
          "OpenAI API key is missing. Add OPENAI_API_KEY in AI Studio Secrets or switch to Nano Banana 2.1."
        )
      }
      withTimeout(IMAGE_TIMEOUT_MS) {
        val body =
          JSONObject().apply {
            put("model", ImageEngine.OPENAI_GPT_IMAGE.modelId)
            put("prompt", prompt)
            put("size", aspectRatio.openAiSize)
            put("n", 1)
          }
        val request =
          Request.Builder()
            .url("https://api.openai.com/v1/images/generations")
            .header("Authorization", "Bearer ${BuildConfig.OPENAI_API_KEY}")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { response ->
          val raw = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            val msg =
              runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }
                .getOrNull()
            throw IOException(msg?.takeIf { it.isNotBlank() } ?: "OpenAI image error (${response.code}).")
          }
          val dataArr = JSONObject(raw).optJSONArray("data")
          val first = dataArr?.optJSONObject(0)
          val b64 = first?.optString("b64_json", "").orEmpty()
          if (b64.isNotBlank()) {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            return@use BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
              ?: throw IOException("Failed to decode generated image.")
          }
          val url = first?.optString("url", "").orEmpty()
          if (url.startsWith("http")) {
            val imgReq = Request.Builder().url(url).build()
            httpClient.newCall(imgReq).execute().use { imgResp ->
              val stream = imgResp.body?.byteStream() ?: throw IOException("Empty image download.")
              return@use BitmapFactory.decodeStream(stream)
                ?: throw IOException("Failed to decode downloaded image.")
            }
          }
          throw IOException("OpenAI returned no image payload.")
        }
      }
    }
}
