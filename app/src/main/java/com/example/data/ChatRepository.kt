package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AiModelSpec
import com.example.model.ChatMessage
import com.example.model.Conversation
import com.example.model.MessageRole
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ChatRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

  fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
    if (userId.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val path = "users/$userId/conversations"
    emitAll(
      db.collection("users")
        .document(userId)
        .collection("conversations")
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
    if (userId.isBlank() || conversationId.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val path = "users/$userId/conversations/$conversationId/messages"
    emitAll(
      db.collection("users")
        .document(userId)
        .collection("conversations")
        .document(conversationId)
        .collection("messages")
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.createdAt ?: Timestamp(Long.MAX_VALUE / 2, 0) }
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  suspend fun createConversation(
    userId: String,
    model: AiModelSpec,
    webSearchEnabled: Boolean,
    initialTitle: String = "New Chat",
  ): Result<String> {
    var docPath = "users/$userId/conversations"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      val safeTitle = initialTitle.trim().ifBlank { "New Chat" }.take(120)
      val docRef = db.collection("users").document(uid).collection("conversations").document()
      docPath = docRef.path
      val payload =
        mapOf(
          "userId" to uid,
          "title" to safeTitle,
          "modelId" to model.id.take(64),
          "provider" to model.provider.name,
          "lastMessagePreview" to "",
          "messageCount" to 0L,
          "webSearchEnabled" to webSearchEnabled,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun saveExchange(
    userId: String,
    conversationId: String?,
    model: AiModelSpec,
    webSearchEnabled: Boolean,
    userPrompt: String,
    assistantReply: String,
    citations: List<String>,
    voiceInput: Boolean,
    existingTitle: String?,
  ): Result<String> {
    var path = "users/$userId/conversations"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      val trimmedPrompt = userPrompt.trim().take(32000)
      val trimmedReply = assistantReply.trim().take(32000)
      require(trimmedPrompt.isNotEmpty()) { "Prompt cannot be empty." }
      require(trimmedReply.isNotEmpty()) { "Reply cannot be empty." }

      val convCol = db.collection("users").document(uid).collection("conversations")
      val convRef =
        if (conversationId.isNullOrBlank()) convCol.document() else convCol.document(conversationId)
      val targetConvId = convRef.id
      path = convRef.path

      val derivedTitle =
        if (conversationId.isNullOrBlank() || existingTitle.isNullOrBlank() || existingTitle == "New Chat") {
          trimmedPrompt.replace('\n', ' ').take(48).ifBlank { "New Chat" }
        } else {
          existingTitle.take(120)
        }

      val cleanCitations = citations.map { it.take(500) }.take(20)
      val batch = db.batch()

      if (conversationId.isNullOrBlank()) {
        batch.set(
          convRef,
          mapOf(
            "userId" to uid,
            "title" to derivedTitle,
            "modelId" to model.id.take(64),
            "provider" to model.provider.name,
            "lastMessagePreview" to trimmedReply.replace('\n', ' ').take(300),
            "messageCount" to 2L,
            "webSearchEnabled" to webSearchEnabled,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      } else {
        batch.update(
          convRef,
          mapOf(
            "title" to derivedTitle,
            "modelId" to model.id.take(64),
            "provider" to model.provider.name,
            "lastMessagePreview" to trimmedReply.replace('\n', ' ').take(300),
            "messageCount" to FieldValue.increment(2L),
            "webSearchEnabled" to webSearchEnabled,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }

      val userMsgRef = convRef.collection("messages").document()
      batch.set(
        userMsgRef,
        mapOf(
          "userId" to uid,
          "conversationId" to targetConvId,
          "role" to MessageRole.USER.name,
          "content" to trimmedPrompt,
          "provider" to "USER",
          "modelId" to model.id.take(64),
          "citations" to emptyList<String>(),
          "voiceInput" to voiceInput,
          "createdAt" to FieldValue.serverTimestamp(),
        ),
      )

      val assistantMsgRef = convRef.collection("messages").document()
      batch.set(
        assistantMsgRef,
        mapOf(
          "userId" to uid,
          "conversationId" to targetConvId,
          "role" to MessageRole.ASSISTANT.name,
          "content" to trimmedReply,
          "provider" to model.provider.name,
          "modelId" to model.id.take(64),
          "citations" to cleanCitations,
          "voiceInput" to false,
          "createdAt" to FieldValue.serverTimestamp(),
        ),
      )

      batch.commit().await()
      Result.success(targetConvId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun updateConversationSettings(
    userId: String,
    conversationId: String,
    model: AiModelSpec,
    webSearchEnabled: Boolean,
  ): Result<Unit> {
    var docPath = "users/$userId/conversations/$conversationId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
      val docRef = db.collection("users").document(uid).collection("conversations").document(conversationId)
      docPath = docRef.path
      docRef
        .update(
          mapOf(
            "modelId" to model.id.take(64),
            "provider" to model.provider.name,
            "webSearchEnabled" to webSearchEnabled,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
    var docPath = "users/$userId/conversations/$conversationId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
      val convRef = db.collection("users").document(uid).collection("conversations").document(conversationId)
      docPath = convRef.path
      val messages = convRef.collection("messages").get().await()
      val batch = db.batch()
      messages.documents.forEach { batch.delete(it.reference) }
      batch.delete(convRef)
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }
}
