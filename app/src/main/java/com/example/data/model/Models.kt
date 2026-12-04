package com.example.data.model

import android.graphics.drawable.Drawable
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class TaskCategory(val labelTh: String) {
    WORK("งาน"),
    PERSONAL("ส่วนตัว"),
    COMMS("การสื่อสาร"),
    HEALTH("สุขภาพ");

    companion object {
        fun fromRaw(raw: String): TaskCategory =
            entries.firstOrNull { it.name == raw } ?: WORK
    }
}

enum class TaskPriority(val labelTh: String) {
    HIGH("สำคัญมาก"),
    MEDIUM("ปานกลาง"),
    LOW("ทั่วไป");

    companion object {
        fun fromRaw(raw: String): TaskPriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class ChatRole {
    USER,
    ASSISTANT,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String): ChatRole =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

enum class MediaType {
    AUDIO,
    VIDEO,
    FILE;

    companion object {
        fun fromRaw(raw: String): MediaType =
            entries.firstOrNull { it.name == raw } ?: FILE
    }
}

enum class MediaSourceType(val labelTh: String) {
    LOCAL("ในเครื่อง"),
    GOOGLE_DRIVE("กูเกิล ไดรฟ์"),
    GOOGLE_PHOTOS("กูเกิล โฟโต้"),
    STREAM_URL("สตรีมออนไลน์");

    companion object {
        fun fromRaw(raw: String): MediaSourceType =
            entries.firstOrNull { it.name == raw } ?: LOCAL
    }
}

enum class CommsPlatform(val labelTh: String) {
    EMAIL("อีเมล"),
    LINE("ไลน์"),
    MESSENGER("เมสเซนเจอร์"),
    FACEBOOK("เฟซบุ๊ก");

    companion object {
        fun fromRaw(raw: String): CommsPlatform =
            entries.firstOrNull { it.name == raw } ?: LINE
    }
}

enum class FileSortOption(val labelTh: String) {
    DATE_DESC("แก้ไขล่าสุด (ใหม่→เก่า)"),
    DATE_ASC("แก้ไขล่าสุด (เก่า→ใหม่)"),
    SIZE_DESC("ขนาดไฟล์ (ใหญ่→เล็ก)"),
    SIZE_ASC("ขนาดไฟล์ (เล็ก→ใหญ่)"),
    NAME_ASC("ชื่อไฟล์ (ก-ฮ)")
}

enum class FileFilterCategory(val labelTh: String) {
    ALL("ทั้งหมด"),
    DOCS("เอกสาร"),
    IMAGES("รูปภาพ"),
    AUDIO("เสียง"),
    VIDEO("วิดีโอ"),
    OTHER("อื่นๆ")
}

@Keep
@IgnoreExtraProperties
data class UserSettingsBackup(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val offlinePreferred: Boolean = false,
    val voiceAutoLoop: Boolean = false,
    val notifyTasks: Boolean = true,
    val notifyNews: Boolean = true,
    val notifyComms: Boolean = true,
    val notifyBackup: Boolean = true,
    val quietStartHour: Long = 22L,
    val quietEndHour: Long = 7L,
    val lastBackupLabel: String = "พร้อมสำรองข้อมูลอัตโนมัติ",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailyTask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = TaskCategory.WORK.name,
    val priority: String = TaskPriority.MEDIUM.name,
    val completed: Boolean = false,
    val dueHour: Long = 9L,
    val dueMinute: Long = 0L,
    val dateKey: String = "",
    val notes: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val categoryEnum: TaskCategory get() = TaskCategory.fromRaw(category)
    val priorityEnum: TaskPriority get() = TaskPriority.fromRaw(priority)
}

@Keep
@IgnoreExtraProperties
data class AssistantMessageBackup(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = ChatRole.USER.name,
    val content: String = "",
    val offlineGenerated: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val roleEnum: ChatRole get() = ChatRole.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class MediaBookmark(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val mediaType: String = MediaType.AUDIO.name,
    val sourceType: String = MediaSourceType.LOCAL.name,
    val uriString: String = "",
    val sizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val mediaTypeEnum: MediaType get() = MediaType.fromRaw(mediaType)
    val sourceTypeEnum: MediaSourceType get() = MediaSourceType.fromRaw(sourceType)
}

@Keep
@IgnoreExtraProperties
data class CommMessageDraft(
    @DocumentId val id: String = "",
    val userId: String = "",
    val platform: String = CommsPlatform.LINE.name,
    val senderName: String = "",
    val originalText: String = "",
    val aiSummary: String = "",
    val draftReply: String = "",
    val sentFlag: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val platformEnum: CommsPlatform get() = CommsPlatform.fromRaw(platform)
}

data class NewsArticle(
    val id: String,
    val title: String,
    val source: String,
    val publishedLabel: String,
    val link: String,
    val summary: String,
    val category: String
)

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?
)

data class DeviceFileItem(
    val uriString: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val category: FileFilterCategory,
    val isDirectory: Boolean = false
)

data class MediaTrack(
    val id: String,
    val title: String,
    val artistOrSource: String,
    val uriString: String,
    val mediaType: MediaType,
    val sourceType: MediaSourceType
)

data class AiCommsAnalysis(
    val summaryTh: String,
    val politeReply: String,
    val casualReply: String,
    val conciseReply: String
)
