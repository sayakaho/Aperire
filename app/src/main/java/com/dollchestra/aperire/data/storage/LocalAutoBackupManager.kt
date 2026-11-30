package com.dollchestra.aperire.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.dollchestra.aperire.data.preferences.LocalBackupSettingsStore
import com.dollchestra.aperire.data.remote.sync.AperireArchiveIO
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.domain.system.LocalBackupSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TAG = "LocalAutoBackupManager"
private const val LOCAL_BACKUP_WORK_NAME = "aperire_local_auto_backup"
private const val AUTO_BACKUP_FILE_PREFIX = "Aperire_AutoBackup_"
private const val AUTO_BACKUP_FILE_EXTENSION = AperireArchiveIO.ARCHIVE_EXTENSION
private const val BACKUP_MIME_TYPE = AperireArchiveIO.ARCHIVE_MIME_TYPE

/**
 * 统筹基于 SAF 持久化目录的本地自动备份写入、旧快照轮转清理及 WorkManager 周期调度。
 */
open class LocalAutoBackupManager(
    context: Context,
    private val settingsStore: LocalBackupSettingsStore,
    private val cloudSyncRepository: CloudSyncRepository
) {
    private val appContext: Context = context.applicationContext
    private val backupMutex = Mutex()

    private data class BackupFileEntry(
        val documentUri: Uri,
        val displayName: String,
        val lastModified: Long
    )

    fun hasPersistableReadWritePermission(treeUri: Uri): Boolean {
        return appContext.contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == treeUri && permission.isReadPermission && permission.isWritePermission
        }
    }

    fun takePersistableDirectoryPermission(treeUri: Uri): Boolean {
        return try {
            appContext.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun releasePersistableDirectoryPermission(treeUri: Uri): Boolean {
        return try {
            appContext.contentResolver.releasePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun resolveDirectoryDisplayName(treeUri: Uri): String {
        val resolver = appContext.contentResolver
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            resolver.query(
                rootDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
                null
            } ?: treeUri.lastPathSegment.orEmpty()
        } catch (_: Exception) {
            treeUri.lastPathSegment.orEmpty()
        }
    }

    open suspend fun runBackupNow(): Result<String> = backupMutex.withLock {
        withContext(Dispatchers.IO) {
            val settings = settingsStore.settingsFlow.first()
            if (!settings.hasDirectory) {
                return@withContext Result.failure(IllegalStateException("Auto-backup directory is not configured"))
            }
            val treeUri = settings.directoryUri.toUri()
            if (!hasPersistableReadWritePermission(treeUri)) {
                return@withContext Result.failure(SecurityException("Missing persisted directory read/write permission"))
            }

            val resolver = appContext.contentResolver
            var createdDocUri: Uri? = null
            try {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "$AUTO_BACKUP_FILE_PREFIX$timestamp$AUTO_BACKUP_FILE_EXTENSION"
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)

                val docUri = DocumentsContract.createDocument(resolver, rootDocUri, BACKUP_MIME_TYPE, fileName)
                    ?: return@withContext Result.failure(IllegalStateException("Failed to create backup document"))
                createdDocUri = docUri

                resolver.openOutputStream(docUri)?.use { stream ->
                    cloudSyncRepository.writeLocalArchiveToStream(stream, settings.scope)
                    stream.flush()
                } ?: return@withContext Result.failure(IllegalStateException("Failed to open backup output stream"))

                createdDocUri = null
                pruneOldBackups(treeUri, settings.maxRetainedBackups)
                settingsStore.recordAutoBackup(System.currentTimeMillis())
                Result.success(fileName)
            } catch (e: CancellationException) {
                createdDocUri?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
                throw e
            } catch (e: Exception) {
                createdDocUri?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
                Result.failure(e)
            }
        }
    }

    suspend fun syncWorkSchedule(settingsOverride: LocalBackupSettings? = null) {
        val settings = settingsOverride ?: settingsStore.settingsFlow.first()
        val workManager = WorkManager.getInstance(appContext)
        if (!settings.autoBackupEnabled || !settings.hasDirectory) {
            workManager.cancelUniqueWork(LOCAL_BACKUP_WORK_NAME)
            return
        }

        val request = PeriodicWorkRequestBuilder<LocalAutoBackupWorker>(
            settings.interval.hours,
            TimeUnit.HOURS
        ).build()

        workManager.enqueueUniquePeriodicWork(
            LOCAL_BACKUP_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    private fun pruneOldBackups(treeUri: Uri, maxRetainedCount: Int) {
        val resolver = appContext.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
        val backups = mutableListOf<BackupFileEntry>()

        try {
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modifiedIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (!name.startsWith(AUTO_BACKUP_FILE_PREFIX) || !name.endsWith(AUTO_BACKUP_FILE_EXTENSION)) continue

                    val lastModified = if (modifiedIdx >= 0) cursor.getLong(modifiedIdx) else 0L
                    backups.add(
                        BackupFileEntry(
                            documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId),
                            displayName = name,
                            lastModified = lastModified
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query auto-backup directory for pruning", e)
            return
        }

        if (backups.size <= maxRetainedCount) return
        val sorted = backups.sortedWith(
            compareByDescending<BackupFileEntry> { it.lastModified }
                .thenByDescending { it.displayName }
        )
        for (obsolete in sorted.drop(maxRetainedCount)) {
            runCatching {
                DocumentsContract.deleteDocument(resolver, obsolete.documentUri)
            }.onFailure { error ->
                Log.w(TAG, "Failed to delete obsolete auto-backup: ${obsolete.displayName}", error)
            }
        }
    }
}
