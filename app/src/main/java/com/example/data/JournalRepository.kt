package com.example.data

import android.content.Context
import com.example.R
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

class JournalRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in with Google before accessing Firestore." }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun entriesCol(uid: String) = userDoc(uid).collection("entries")
    private fun notesCol(uid: String) = userDoc(uid).collection("notes")
    private fun foldersCol(uid: String) = userDoc(uid).collection("folders")
    private fun attachmentsCol(uid: String) = userDoc(uid).collection("attachments")
    private fun backupsCol(uid: String) = userDoc(uid).collection("backups")

    // --- Real-Time Streams ---

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            userDoc(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logFlowError(error, userId, OperationType.GET, path); throw error }
        )
    }

    fun observeEntries(userId: String): Flow<List<JournalEntry>> = flow {
        val path = "users/$userId/entries"
        emitAll(
            entriesCol(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(JournalEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<JournalEntry> { it.dateKey }.thenByDescending { it.updatedAt?.seconds ?: 0L })
                }
                .catch { error -> logFlowError(error, userId, OperationType.LIST, path); throw error }
        )
    }

    fun observeNotes(userId: String): Flow<List<Note>> = flow {
        val path = "users/$userId/notes"
        emitAll(
            notesCol(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Note::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt?.seconds ?: 0L })
                }
                .catch { error -> logFlowError(error, userId, OperationType.LIST, path); throw error }
        )
    }

    fun observeFolders(userId: String): Flow<List<Folder>> = flow {
        val path = "users/$userId/folders"
        emitAll(
            foldersCol(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Folder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareBy<Folder> { if (it.defaultFolder) 0 else 1 }.thenBy { it.sortOrder }.thenBy { it.name.lowercase() })
                }
                .catch { error -> logFlowError(error, userId, OperationType.LIST, path); throw error }
        )
    }

    fun observeAttachments(userId: String): Flow<List<Attachment>> = flow {
        val path = "users/$userId/attachments"
        emitAll(
            attachmentsCol(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Attachment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: 0L }
                }
                .catch { error -> logFlowError(error, userId, OperationType.LIST, path); throw error }
        )
    }

    fun observeBackups(userId: String): Flow<List<BackupRecord>> = flow {
        val path = "users/$userId/backups"
        emitAll(
            backupsCol(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(BackupRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error -> logFlowError(error, userId, OperationType.LIST, path); throw error }
        )
    }

    private fun logFlowError(error: Throwable, expectedUid: String, op: OperationType, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(ex, op, path)
        }
    }

    // --- Initialization (Profile + Default "Notes" Folder) ---

    suspend fun ensureAccountInitialized(
        displayName: String,
        email: String?,
        photoUrl: String?,
    ): Result<Unit> = runMutation(OperationType.WRITE, "users/init") { uid ->
        val profileRef = userDoc(uid)
        val profileSnap = profileRef.get().await()
        if (!profileSnap.exists()) {
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "displayName" to displayName.take(120),
                "themeMode" to JournalThemeMode.SYSTEM.name,
                "defaultFontFamily" to JournalFontFamily.SERIF.name,
                "defaultFontSizeSp" to 16L,
                "backupFrequency" to BackupFrequency.OFF.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            email?.takeIf { it.isNotBlank() }?.let { payload["email"] = it.take(200) }
            photoUrl?.takeIf { it.isNotBlank() }?.let { payload["photoUrl"] = it.take(500) }
            profileRef.set(payload).await()
        }

        val defaultFolderRef = foldersCol(uid).document(DEFAULT_NOTES_FOLDER_ID)
        val folderSnap = defaultFolderRef.get().await()
        if (!folderSnap.exists()) {
            defaultFolderRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to DEFAULT_NOTES_FOLDER_NAME,
                    "defaultFolder" to true,
                    "sortOrder" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    // --- Profile & Settings Mutations ---

    suspend fun updateProfilePreferences(
        displayName: String? = null,
        themeMode: JournalThemeMode? = null,
        defaultFontFamily: JournalFontFamily? = null,
        defaultFontSizeSp: Int? = null,
        backupFrequency: BackupFrequency? = null,
        privacyLockHint: String? = null,
    ): Result<Unit> = runMutation(OperationType.UPDATE, "users/preferences") { uid ->
        val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        displayName?.let { updates["displayName"] = it.trim().take(120) }
        themeMode?.let { updates["themeMode"] = it.name }
        defaultFontFamily?.let { updates["defaultFontFamily"] = it.name }
        defaultFontSizeSp?.let { updates["defaultFontSizeSp"] = it.coerceIn(12, 28).toLong() }
        backupFrequency?.let { updates["backupFrequency"] = it.name }
        privacyLockHint?.let { updates["privacyLockHint"] = it.trim().take(200) }
        userDoc(uid).update(updates).await()
    }

    // --- Journal Entry Mutations ---

    suspend fun createEntry(
        entryId: String,
        dateKey: String,
        title: String,
        contentHtml: String,
        plainTextPreview: String,
        wordCount: Int,
        fontFamily: JournalFontFamily,
        fontSizeSp: Int,
        textAlign: JournalTextAlign,
        attachmentCount: Int = 0,
    ): Result<Unit> = runMutation(OperationType.CREATE, "entries/$entryId") { uid ->
        entriesCol(uid).document(entryId).set(
            mapOf(
                "userId" to uid,
                "dateKey" to dateKey,
                "title" to title.take(200),
                "contentHtml" to contentHtml.take(150000),
                "plainTextPreview" to plainTextPreview.take(400),
                "wordCount" to wordCount.coerceIn(0, 200000).toLong(),
                "fontFamily" to fontFamily.name,
                "fontSizeSp" to fontSizeSp.coerceIn(12, 28).toLong(),
                "textAlign" to textAlign.name,
                "attachmentCount" to attachmentCount.coerceIn(0, 200).toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun updateEntry(
        entryId: String,
        dateKey: String,
        title: String,
        contentHtml: String,
        plainTextPreview: String,
        wordCount: Int,
        fontFamily: JournalFontFamily,
        fontSizeSp: Int,
        textAlign: JournalTextAlign,
        attachmentCount: Int,
    ): Result<Unit> = runMutation(OperationType.UPDATE, "entries/$entryId") { uid ->
        entriesCol(uid).document(entryId).update(
            mapOf(
                "dateKey" to dateKey,
                "title" to title.take(200),
                "contentHtml" to contentHtml.take(150000),
                "plainTextPreview" to plainTextPreview.take(400),
                "wordCount" to wordCount.coerceIn(0, 200000).toLong(),
                "fontFamily" to fontFamily.name,
                "fontSizeSp" to fontSizeSp.coerceIn(12, 28).toLong(),
                "textAlign" to textAlign.name,
                "attachmentCount" to attachmentCount.coerceIn(0, 200).toLong(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun deleteEntry(entryId: String): Result<Unit> =
        runMutation(OperationType.DELETE, "entries/$entryId") { uid ->
            entriesCol(uid).document(entryId).delete().await()
        }

    // --- Folder Mutations ---

    suspend fun createFolder(folderId: String, name: String, sortOrder: Int): Result<Unit> =
        runMutation(OperationType.CREATE, "folders/$folderId") { uid ->
            val clean = name.trim().take(80)
            require(clean.isNotEmpty()) { "Folder name cannot be empty." }
            foldersCol(uid).document(folderId).set(
                mapOf(
                    "userId" to uid,
                    "name" to clean,
                    "defaultFolder" to false,
                    "sortOrder" to sortOrder.coerceIn(0, 10000).toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun renameFolder(folderId: String, newName: String): Result<Unit> =
        runMutation(OperationType.UPDATE, "folders/$folderId") { uid ->
            val clean = newName.trim().take(80)
            require(clean.isNotEmpty()) { "Folder name cannot be empty." }
            foldersCol(uid).document(folderId).update(
                mapOf(
                    "name" to clean,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun deleteFolderAndMoveNotes(folderId: String, notesInFolder: List<Note>): Result<Unit> =
        runMutation(OperationType.DELETE, "folders/$folderId") { uid ->
            require(folderId != DEFAULT_NOTES_FOLDER_ID) { "Default Notes folder cannot be deleted." }
            notesInFolder.forEach { note ->
                notesCol(uid).document(note.id).update(
                    mapOf(
                        "folderId" to DEFAULT_NOTES_FOLDER_ID,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            foldersCol(uid).document(folderId).delete().await()
        }

    // --- Note Mutations ---

    suspend fun createNote(
        noteId: String,
        folderId: String,
        title: String,
        contentHtml: String,
        plainTextPreview: String,
        wordCount: Int,
        pinned: Boolean,
        fontFamily: JournalFontFamily,
        fontSizeSp: Int,
        textAlign: JournalTextAlign,
        attachmentCount: Int = 0,
    ): Result<Unit> = runMutation(OperationType.CREATE, "notes/$noteId") { uid ->
        notesCol(uid).document(noteId).set(
            mapOf(
                "userId" to uid,
                "folderId" to folderId.ifBlank { DEFAULT_NOTES_FOLDER_ID },
                "title" to title.take(200),
                "contentHtml" to contentHtml.take(150000),
                "plainTextPreview" to plainTextPreview.take(400),
                "wordCount" to wordCount.coerceIn(0, 200000).toLong(),
                "pinned" to pinned,
                "fontFamily" to fontFamily.name,
                "fontSizeSp" to fontSizeSp.coerceIn(12, 28).toLong(),
                "textAlign" to textAlign.name,
                "attachmentCount" to attachmentCount.coerceIn(0, 200).toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun updateNote(
        noteId: String,
        folderId: String,
        title: String,
        contentHtml: String,
        plainTextPreview: String,
        wordCount: Int,
        pinned: Boolean,
        fontFamily: JournalFontFamily,
        fontSizeSp: Int,
        textAlign: JournalTextAlign,
        attachmentCount: Int,
    ): Result<Unit> = runMutation(OperationType.UPDATE, "notes/$noteId") { uid ->
        notesCol(uid).document(noteId).update(
            mapOf(
                "folderId" to folderId.ifBlank { DEFAULT_NOTES_FOLDER_ID },
                "title" to title.take(200),
                "contentHtml" to contentHtml.take(150000),
                "plainTextPreview" to plainTextPreview.take(400),
                "wordCount" to wordCount.coerceIn(0, 200000).toLong(),
                "pinned" to pinned,
                "fontFamily" to fontFamily.name,
                "fontSizeSp" to fontSizeSp.coerceIn(12, 28).toLong(),
                "textAlign" to textAlign.name,
                "attachmentCount" to attachmentCount.coerceIn(0, 200).toLong(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun setNotePinned(noteId: String, pinned: Boolean): Result<Unit> =
        runMutation(OperationType.UPDATE, "notes/$noteId") { uid ->
            notesCol(uid).document(noteId).update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun moveNoteToFolder(noteId: String, folderId: String): Result<Unit> =
        runMutation(OperationType.UPDATE, "notes/$noteId") { uid ->
            notesCol(uid).document(noteId).update(
                mapOf(
                    "folderId" to folderId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun renameNote(noteId: String, title: String): Result<Unit> =
        runMutation(OperationType.UPDATE, "notes/$noteId") { uid ->
            notesCol(uid).document(noteId).update(
                mapOf(
                    "title" to title.trim().take(200),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun deleteNote(noteId: String): Result<Unit> =
        runMutation(OperationType.DELETE, "notes/$noteId") { uid ->
            notesCol(uid).document(noteId).delete().await()
        }

    // --- Attachments ---

    suspend fun createAttachment(
        attachmentId: String,
        ownerType: AttachmentOwnerType,
        ownerId: String,
        kind: AttachmentKind,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        localPath: String,
        widthFraction: Double = 1.0,
    ): Result<Unit> = runMutation(OperationType.CREATE, "attachments/$attachmentId") { uid ->
        attachmentsCol(uid).document(attachmentId).set(
            mapOf(
                "userId" to uid,
                "ownerType" to ownerType.name,
                "ownerId" to ownerId,
                "kind" to kind.name,
                "fileName" to fileName.take(260),
                "mimeType" to mimeType.take(150),
                "sizeBytes" to sizeBytes.coerceIn(0L, 104857600L),
                "localPath" to localPath.take(600),
                "widthFraction" to widthFraction.coerceIn(0.25, 1.0),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun resizeAttachment(attachmentId: String, widthFraction: Double): Result<Unit> =
        runMutation(OperationType.UPDATE, "attachments/$attachmentId") { uid ->
            attachmentsCol(uid).document(attachmentId).update(
                mapOf(
                    "widthFraction" to widthFraction.coerceIn(0.25, 1.0),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun deleteAttachment(attachmentId: String): Result<Unit> =
        runMutation(OperationType.DELETE, "attachments/$attachmentId") { uid ->
            attachmentsCol(uid).document(attachmentId).delete().await()
        }

    // --- Backup Records ---

    suspend fun recordBackup(
        provider: BackupProvider,
        status: BackupStatus,
        itemCount: Int,
        fileName: String,
        sizeBytes: Long,
        note: String,
    ): Result<Unit> {
        val backupId = generateDocId("bkp")
        return runMutation(OperationType.CREATE, "backups/$backupId") { uid ->
            backupsCol(uid).document(backupId).set(
                mapOf(
                    "userId" to uid,
                    "provider" to provider.name,
                    "status" to status.name,
                    "itemCount" to itemCount.coerceIn(0, 1000000).toLong(),
                    "fileName" to fileName.take(260),
                    "sizeBytes" to sizeBytes.coerceIn(0L, 2000000000L),
                    "note" to note.take(400),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    // --- Full Account Data Deletion ---

    suspend fun deleteAllUserData(): Result<Unit> =
        runMutation(OperationType.DELETE, "users/all") { uid ->
            val subcollections = listOf("entries", "notes", "folders", "attachments", "backups")
            for (sub in subcollections) {
                val snap = userDoc(uid).collection(sub).get().await()
                for (doc in snap.documents) {
                    doc.reference.delete().await()
                }
            }
            userDoc(uid).delete().await()
        }

    private suspend fun runMutation(
        op: OperationType,
        pathSuffix: String,
        block: suspend (String) -> Unit,
    ): Result<Unit> {
        var resolvedPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/$pathSuffix"
        return try {
            val uid = requireUserId()
            resolvedPath = "users/$uid/$pathSuffix"
            block(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, op, resolvedPath)
            Result.failure(e)
        }
    }
}
