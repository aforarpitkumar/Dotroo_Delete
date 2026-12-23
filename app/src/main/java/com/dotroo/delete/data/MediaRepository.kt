package com.dotroo.delete.data

import android.Manifest
import android.app.usage.StorageStatsManager
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext

/** Reads the device's photos and videos through MediaStore. Nothing here ever leaves the device. */
class MediaRepository(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver

    fun access(): MediaAccess {
        fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        return when {
            Build.VERSION.SDK_INT >= 33 -> {
                val images = granted(Manifest.permission.READ_MEDIA_IMAGES)
                val videos = granted(Manifest.permission.READ_MEDIA_VIDEO)
                when {
                    images && videos -> MediaAccess.FULL
                    images || videos -> MediaAccess.PARTIAL
                    Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.PARTIAL
                    else -> MediaAccess.DENIED
                }
            }
            granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.FULL
            else -> MediaAccess.DENIED
        }
    }

    /** Whether every file of this type is visible. If not, a missing file proves nothing about where it went. */
    fun seesAll(type: MediaType): Boolean {
        val permission = when {
            Build.VERSION.SDK_INT < 33 -> Manifest.permission.READ_EXTERNAL_STORAGE
            type == MediaType.VIDEO -> Manifest.permission.READ_MEDIA_VIDEO
            else -> Manifest.permission.READ_MEDIA_IMAGES
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun requiredPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** Everything in the gallery, or null when it could not be read (which is not the same as empty). */
    suspend fun loadAll(): List<MediaItem>? = load(trashed = false)

    /** Items currently in the system trash (visible to this app with read access), or null when it could not be read. */
    suspend fun loadTrashed(): List<MediaItem>? = load(trashed = true)

    private suspend fun load(trashed: Boolean): List<MediaItem>? = withContext(Dispatchers.IO) {
        val images = query(MediaType.IMAGE, trashed) ?: return@withContext null
        val videos = query(MediaType.VIDEO, trashed) ?: return@withContext null
        images + videos
    }

    private fun query(type: MediaType, trashed: Boolean): List<MediaItem>? {
        val base = if (type == MediaType.VIDEO) MediaItem.VIDEOS_URI else MediaItem.IMAGES_URI
        val cols = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.RELATIVE_PATH)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            add(MediaStore.MediaColumns.IS_FAVORITE)
            add(MediaStore.MediaColumns.DATE_EXPIRES)
            if (type == MediaType.VIDEO) add(MediaStore.MediaColumns.DURATION)
        }.toTypedArray()
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, if (trashed) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE)
        }
        val out = ArrayList<MediaItem>()
        val cursor = try {
            resolver.query(base, cols, args, null)
        } catch (_: SecurityException) {
            null
        } ?: return null
        cursor.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val iModified = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val iW = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val iH = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val iFav = c.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_FAVORITE)
            val iExp = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_EXPIRES)
            val iDur = if (type == MediaType.VIDEO) c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION) else -1
            while (c.moveToNext()) {
                val taken = c.getLongOrZero(iTaken)
                // Photos without EXIF (downloads, chat media) are dated by when the file was last written.
                val modified = c.getLongOrZero(iModified) * 1000L
                val added = c.getLongOrZero(iAdded) * 1000L
                out += MediaItem(
                    id = c.getLong(iId),
                    type = type,
                    name = c.getString(iName).orEmpty(),
                    size = c.getLongOrZero(iSize),
                    dateMillis = if (taken > 0) taken else if (modified > 0) modified else added,
                    width = c.getIntOrZero(iW),
                    height = c.getIntOrZero(iH),
                    durationMs = if (iDur >= 0) c.getLongOrZero(iDur) else 0L,
                    mime = c.getString(iMime).orEmpty(),
                    relativePath = c.getString(iPath).orEmpty(),
                    bucket = c.getString(iBucket).orEmpty(),
                    isFavorite = c.getIntOrZero(iFav) == 1,
                    expiresSec = c.getLongOrZero(iExp),
                )
            }
        }
        return out
    }

    fun storage(): StorageInfo = try {
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        StorageInfo(
            totalBytes = ssm.getTotalBytes(StorageManager.UUID_DEFAULT),
            freeBytes = ssm.getFreeBytes(StorageManager.UUID_DEFAULT),
        )
    } catch (_: Exception) {
        val dir = android.os.Environment.getDataDirectory()
        val stat = android.os.StatFs(dir.path)
        StorageInfo(stat.totalBytes, stat.availableBytes)
    }

    /** Emits (debounced) whenever photos or videos change anywhere on the device. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(MediaItem.IMAGES_URI, true, observer)
        resolver.registerContentObserver(MediaItem.VIDEOS_URI, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.debounce(900)

    private fun Cursor.getLongOrZero(i: Int) = if (isNull(i)) 0L else getLong(i)
    private fun Cursor.getIntOrZero(i: Int) = if (isNull(i)) 0 else getInt(i)
}
