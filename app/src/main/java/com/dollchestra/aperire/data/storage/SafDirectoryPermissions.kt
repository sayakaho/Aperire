package com.dollchestra.aperire.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SafDirectoryPermissions {

    private const val TAG = "SafDirPermissions"

    suspend fun queryPersistedReadUris(context: Context): Set<String> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.persistedUriPermissions
                .asSequence()
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        } catch (e: SecurityException) {
            Log.w(TAG, "Failed to query persisted URI permissions", e)
            emptySet()
        }
    }

    suspend fun takePersistableReadPermission(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Failed to persist read permission for scan directory", e)
            false
        }
    }

    suspend fun releasePersistableReadPermission(context: Context, uriString: String) {
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.releasePersistableUriPermission(
                    uriString.toUri(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (e: SecurityException) {
                Log.w(TAG, "Failed to release persisted URI permission", e)
            }
        }
    }
}
