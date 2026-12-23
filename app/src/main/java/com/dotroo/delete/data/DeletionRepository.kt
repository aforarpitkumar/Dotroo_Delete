package com.dotroo.delete.data

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings

/**
 * The only place that builds trash/delete requests. Callers pass URIs the user explicitly staged;
 * Android shows its own confirmation dialog unless the user granted "Media management" access.
 */
class DeletionRepository(private val context: Context) {
    private val resolver = context.contentResolver

    fun canManageMedia(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MediaStore.canManageMedia(context)

    fun manageMediaIntent(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:${context.packageName}"))
        else null

    /** Move to (trash = true) or restore from (trash = false) the system trash. */
    fun trashRequest(uris: List<Uri>, trash: Boolean): IntentSender =
        MediaStore.createTrashRequest(resolver, uris, trash).intentSender

    /** Permanent deletion, bypassing trash. */
    fun deleteRequest(uris: List<Uri>): IntentSender =
        MediaStore.createDeleteRequest(resolver, uris).intentSender

    companion object {
        /** Large batches are split so the request's PendingIntent stays small. */
        const val CHUNK = 500
    }
}
