package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val DEFAULT_NOTES_FOLDER_ID = "default_notes"
const val DEFAULT_NOTES_FOLDER_NAME = "Notes"

enum class JournalThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun safeValueOf(raw: String?): JournalThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class JournalFontFamily(val label: String, val cssName: String) {
    SERIF("Lora Serif", "Lora, Georgia, serif"),
    SANS("Inter Sans", "Inter, sans-serif"),
    CLASSIC("Playfair", "Playfair Display, Georgia, serif"),
    MONO("Mono", "JetBrains Mono, monospace");

    companion object {
        fun safeValueOf(raw: String?): JournalFontFamily =
            entries.firstOrNull { it.name == raw } ?: SERIF
    }
}

enum class JournalTextAlign(val label: String, val cssValue: String) {
    START("Left", "left"),
    CENTER("Center", "center"),
    END("Right", "right");

    companion object {
        fun safeValueOf(raw: String?): JournalTextAlign =
            entries.firstOrNull { it.name == raw } ?: START
    }
}

enum class BackupFrequency(val label: String) {
    OFF("Manual only"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly");

    companion object {
        fun safeValueOf(raw: String?): BackupFrequency =
            entries.firstOrNull { it.name == raw } ?: OFF
    }
}

enum class AttachmentOwnerType {
    ENTRY, NOTE;

    companion object {
        fun safeValueOf(raw: String?): AttachmentOwnerType =
            entries.firstOrNull { it.name == raw } ?: ENTRY
    }
}

enum class AttachmentKind {
    IMAGE, FILE;

    companion object {
        fun safeValueOf(raw: String?): AttachmentKind =
            entries.firstOrNull { it.name == raw } ?: FILE
    }
}

enum class BackupProvider(val label: String) {
    LOCAL_ZIP("Full ZIP Backup"),
    GOOGLE_DRIVE("Google Drive"),
    PDF_EXPORT("PDF Export"),
    DOCX_EXPORT("DOCX Export");

    companion object {
        fun safeValueOf(raw: String?): BackupProvider =
            entries.firstOrNull { it.name == raw } ?: LOCAL_ZIP
    }
}

enum class BackupStatus(val label: String) {
    COMPLETED("Completed"),
    FAILED("Failed"),
    REQUIRES_SETUP("Setup required");

    companion object {
        fun safeValueOf(raw: String?): BackupStatus =
            entries.firstOrNull { it.name == raw } ?: COMPLETED
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    val themeMode: String = JournalThemeMode.SYSTEM.name,
    val defaultFontFamily: String = JournalFontFamily.SERIF.name,
    val defaultFontSizeSp: Long = 16L,
    val backupFrequency: String = BackupFrequency.OFF.name,
    val privacyLockHint: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class JournalEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val title: String = "",
    val contentHtml: String = "",
    val plainTextPreview: String = "",
    val wordCount: Long = 0L,
    val fontFamily: String = JournalFontFamily.SERIF.name,
    val fontSizeSp: Long = 16L,
    val textAlign: String = JournalTextAlign.START.name,
    val attachmentCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Note(
    @DocumentId val id: String = "",
    val userId: String = "",
    val folderId: String = DEFAULT_NOTES_FOLDER_ID,
    val title: String = "",
    val contentHtml: String = "",
    val plainTextPreview: String = "",
    val wordCount: Long = 0L,
    val pinned: Boolean = false,
    val fontFamily: String = JournalFontFamily.SANS.name,
    val fontSizeSp: Long = 16L,
    val textAlign: String = JournalTextAlign.START.name,
    val attachmentCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Folder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = DEFAULT_NOTES_FOLDER_NAME,
    val defaultFolder: Boolean = false,
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Attachment(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ownerType: String = AttachmentOwnerType.ENTRY.name,
    val ownerId: String = "",
    val kind: String = AttachmentKind.IMAGE.name,
    val fileName: String = "",
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val localPath: String = "",
    val widthFraction: Double = 1.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BackupRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val provider: String = BackupProvider.LOCAL_ZIP.name,
    val status: String = BackupStatus.COMPLETED.name,
    val itemCount: Long = 0L,
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
