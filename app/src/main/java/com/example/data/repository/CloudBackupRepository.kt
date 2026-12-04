package com.example.data.repository

import com.example.data.model.AssistantMessageBackup
import com.example.data.model.ChatRole
import com.example.data.model.CommMessageDraft
import com.example.data.model.CommsPlatform
import com.example.data.model.DailyTask
import com.example.data.model.MediaBookmark
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.TaskCategory
import com.example.data.model.TaskPriority
import com.example.data.model.UserSettingsBackup
import com.google.firebase.Firebase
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

class CloudBackupRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("กรุณาเข้าสู่ระบบด้วย Google ก่อนใช้งานระบบสำรองข้อมูลคลาวด์")
    }

    private fun <T> Flow<T>.handleSnapshotErrors(uid: String, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, OperationType.LIST, path)
            }
            throw error
        }

    fun observeTasks(userId: String): Flow<List<DailyTask>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "User ID mismatch" }
        val path = "users/$uid/tasks"
        emitAll(
            db.collection("users").document(uid).collection("tasks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DailyTask::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<DailyTask> { it.completed }
                            .thenBy { it.dueHour }
                            .thenBy { it.dueMinute }
                    )
                }
                .handleSnapshotErrors(uid, path)
        )
    }

    fun observeMessages(userId: String): Flow<List<AssistantMessageBackup>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "User ID mismatch" }
        val path = "users/$uid/chat_messages"
        emitAll(
            db.collection("users").document(uid).collection("chat_messages")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AssistantMessageBackup::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .handleSnapshotErrors(uid, path)
        )
    }

    fun observeMediaBookmarks(userId: String): Flow<List<MediaBookmark>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "User ID mismatch" }
        val path = "users/$uid/media_bookmarks"
        emitAll(
            db.collection("users").document(uid).collection("media_bookmarks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MediaBookmark::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .handleSnapshotErrors(uid, path)
        )
    }

    fun observeCommDrafts(userId: String): Flow<List<CommMessageDraft>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "User ID mismatch" }
        val path = "users/$uid/comm_drafts"
        emitAll(
            db.collection("users").document(uid).collection("comm_drafts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CommMessageDraft::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .handleSnapshotErrors(uid, path)
        )
    }

    fun observeUserSettings(userId: String): Flow<UserSettingsBackup?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "User ID mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserSettingsBackup::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .handleSnapshotErrors(uid, path)
        )
    }

    suspend fun syncUserSettings(
        userId: String,
        displayName: String,
        offlinePreferred: Boolean,
        voiceAutoLoop: Boolean,
        notifyTasks: Boolean,
        notifyNews: Boolean,
        notifyComms: Boolean,
        notifyBackup: Boolean,
        quietStartHour: Int,
        quietEndHour: Int,
        lastBackupLabel: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val docRef = db.collection("users").document(uid)
            val existingSnap = docRef.get().await()
            val safeName = displayName.take(100).ifBlank { "ผู้ใช้ส่วนตัว" }
            val safeLabel = lastBackupLabel.take(100).ifBlank { "สำรองข้อมูลสำเร็จ" }

            if (!existingSnap.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "offlinePreferred" to offlinePreferred,
                    "voiceAutoLoop" to voiceAutoLoop,
                    "notifyTasks" to notifyTasks,
                    "notifyNews" to notifyNews,
                    "notifyComms" to notifyComms,
                    "notifyBackup" to notifyBackup,
                    "quietStartHour" to quietStartHour.coerceIn(0, 23),
                    "quietEndHour" to quietEndHour.coerceIn(0, 23),
                    "lastBackupLabel" to safeLabel,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "displayName" to safeName,
                    "offlinePreferred" to offlinePreferred,
                    "voiceAutoLoop" to voiceAutoLoop,
                    "notifyTasks" to notifyTasks,
                    "notifyNews" to notifyNews,
                    "notifyComms" to notifyComms,
                    "notifyBackup" to notifyBackup,
                    "quietStartHour" to quietStartHour.coerceIn(0, 23),
                    "quietEndHour" to quietEndHour.coerceIn(0, 23),
                    "lastBackupLabel" to safeLabel,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun addTask(
        userId: String,
        title: String,
        category: TaskCategory,
        priority: TaskPriority,
        dueHour: Int,
        dueMinute: Int,
        dateKey: String,
        notes: String? = null
    ): Result<String> {
        var path = "users/$userId/tasks"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val cleanTitle = title.trim().take(200)
            require(cleanTitle.isNotEmpty()) { "กรุณาระบุชื่องาน" }
            require(dateKey.length in 8..20) { "รูปแบบวันที่ไม่ถูกต้อง" }

            val docRef = db.collection("users").document(uid).collection("tasks").document()
            path = docRef.path

            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "title" to cleanTitle,
                "category" to category.name,
                "priority" to priority.name,
                "completed" to false,
                "dueHour" to dueHour.coerceIn(0, 23),
                "dueMinute" to dueMinute.coerceIn(0, 59),
                "dateKey" to dateKey,
                "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleTaskCompleted(
        userId: String,
        taskId: String,
        completed: Boolean
    ): Result<Unit> {
        val path = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            require(taskId.isNotBlank()) { "Task ID is blank" }
            db.collection("users").document(uid)
                .collection("tasks").document(taskId)
                .update(
                    mapOf(
                        "completed" to completed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(userId: String, taskId: String): Result<Unit> {
        val path = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            require(taskId.isNotBlank()) { "Task ID is blank" }
            db.collection("users").document(uid)
                .collection("tasks").document(taskId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveChatMessage(
        userId: String,
        role: ChatRole,
        content: String,
        offlineGenerated: Boolean
    ): Result<String> {
        var path = "users/$userId/chat_messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val cleanContent = content.trim().take(8000)
            require(cleanContent.isNotEmpty()) { "ข้อความต้องไม่ว่าง" }
            val docRef = db.collection("users").document(uid).collection("chat_messages").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "role" to role.name,
                "content" to cleanContent,
                "offlineGenerated" to offlineGenerated,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearChatHistory(userId: String, messageIds: List<String>): Result<Unit> {
        val path = "users/$userId/chat_messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val col = db.collection("users").document(uid).collection("chat_messages")
            messageIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id -> batch.delete(col.document(id)) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveMediaBookmark(
        userId: String,
        title: String,
        mediaType: MediaType,
        sourceType: MediaSourceType,
        uriString: String,
        sizeBytes: Long,
        lastModifiedMs: Long
    ): Result<String> {
        var path = "users/$userId/media_bookmarks"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val cleanTitle = title.trim().take(200).ifBlank { "ไฟล์สื่อ" }
            val cleanUri = uriString.trim().take(1000)
            require(cleanUri.isNotEmpty()) { "URI ต้องไม่ว่าง" }

            val docRef = db.collection("users").document(uid).collection("media_bookmarks").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "mediaType" to mediaType.name,
                "sourceType" to sourceType.name,
                "uriString" to cleanUri,
                "sizeBytes" to sizeBytes.coerceAtLeast(0L),
                "lastModifiedMs" to lastModifiedMs.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMediaBookmark(userId: String, bookmarkId: String): Result<Unit> {
        val path = "users/$userId/media_bookmarks/$bookmarkId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            db.collection("users").document(uid)
                .collection("media_bookmarks").document(bookmarkId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveCommDraft(
        userId: String,
        platform: CommsPlatform,
        senderName: String,
        originalText: String,
        aiSummary: String,
        draftReply: String,
        sentFlag: Boolean = false
    ): Result<String> {
        var path = "users/$userId/comm_drafts"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val docRef = db.collection("users").document(uid).collection("comm_drafts").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "platform" to platform.name,
                "senderName" to senderName.trim().take(120).ifBlank { "ผู้ติดต่อ" },
                "originalText" to originalText.trim().take(4000).ifBlank { "-" },
                "aiSummary" to aiSummary.trim().take(2000),
                "draftReply" to draftReply.trim().take(2000),
                "sentFlag" to sentFlag,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCommDraftReply(
        userId: String,
        draftId: String,
        draftReply: String,
        sentFlag: Boolean
    ): Result<Unit> {
        val path = "users/$userId/comm_drafts/$draftId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            db.collection("users").document(uid)
                .collection("comm_drafts").document(draftId)
                .update(
                    mapOf(
                        "draftReply" to draftReply.trim().take(2000),
                        "sentFlag" to sentFlag,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
