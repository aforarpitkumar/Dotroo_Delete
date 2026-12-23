package com.dotroo.delete.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

enum class MediaType { IMAGE, VIDEO }

/** What the user decided for an item. Stored as Int in the database. */
enum class DecisionKind(val code: Int) {
    KEEP(0), STAGED(1), MAYBE(2);

    companion object {
        fun from(code: Int) = entries.firstOrNull { it.code == code } ?: KEEP
    }
}

/** Lightweight snapshot of one MediaStore row. */
data class MediaItem(
    val id: Long,
    val type: MediaType,
    val name: String,
    val size: Long,
    val dateMillis: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val mime: String,
    val relativePath: String,
    val bucket: String,
    val isFavorite: Boolean,
    /** Seconds since epoch when the system trash will purge this item; 0 when not trashed. */
    val expiresSec: Long = 0L,
) {
    /** Image and video ids live in separate tables and can collide, so the app keys on this. */
    val key: Long get() = if (type == MediaType.VIDEO) id or VIDEO_FLAG else id
    val uri: Uri get() = uriFor(type, id)
    val isVideo: Boolean get() = type == MediaType.VIDEO

    companion object {
        const val VIDEO_FLAG = 1L shl 50

        val IMAGES_URI: Uri by lazy { MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) }
        val VIDEOS_URI: Uri by lazy { MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) }

        fun uriFor(type: MediaType, id: Long): Uri =
            ContentUris.withAppendedId(if (type == MediaType.VIDEO) VIDEOS_URI else IMAGES_URI, id)

        fun typeOfKey(key: Long) = if (key and VIDEO_FLAG != 0L) MediaType.VIDEO else MediaType.IMAGE

        fun uriForKey(key: Long): Uri = uriFor(typeOfKey(key), key and VIDEO_FLAG.inv())
    }
}

/** PARTIAL: the user shared only some items, or only photos, or only videos. */
enum class MediaAccess { FULL, PARTIAL, DENIED }

data class StorageInfo(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val usedFraction: Float get() = if (totalBytes <= 0) 0f else usedBytes.toFloat() / totalBytes
}

enum class TrashStatus(val code: Int) {
    IN_TRASH(0), RESTORED(1), FREED(2),

    /** Written before Android's confirmation opens; the outcome isn't known yet, so it never counts in totals. */
    PENDING(3);

    companion object {
        fun from(code: Int) = entries.firstOrNull { it.code == code } ?: IN_TRASH
    }
}
