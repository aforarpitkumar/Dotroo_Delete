package com.dotroo.delete.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Opens Android's own settings page for this app, where photo access can be changed. */
fun Context.openAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    } catch (_: ActivityNotFoundException) {
        // A few stripped-down devices have no such page; there is nowhere better to send people.
    }
}
