package com.dotroo.delete.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dotroo.delete.DotrooApp
import com.dotroo.delete.MainActivity
import com.dotroo.delete.R
import com.dotroo.delete.data.MediaAccess
import com.dotroo.delete.data.TrashStatus
import com.dotroo.delete.domain.Queues
import com.dotroo.delete.util.formatBytes
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

object Notifier {
    const val CH_SUGGEST = "suggestions"
    const val CH_STORAGE = "storage"
    const val CH_TRASH = "trash"
    const val EXTRA_QUEUE = "open_queue"
    private const val WORK = "dotroo-daily-check"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_SUGGEST, "Cleanup suggestions", NotificationManager.IMPORTANCE_LOW).apply {
            description = "A gentle weekly nudge when there is something worth cleaning"
        })
        nm.createNotificationChannel(NotificationChannel(CH_STORAGE, "Storage warnings", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "When your phone is almost full"
        })
        nm.createNotificationChannel(NotificationChannel(CH_TRASH, "Trash reminders", NotificationManager.IMPORTANCE_LOW).apply {
            description = "When items in Trash are about to expire"
        })
    }

    /** Runs once a day around 18:00 local time; the worker itself enforces the weekly and fortnightly caps. */
    fun scheduleDaily(context: Context) {
        val now = Calendar.getInstance()
        val next = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 18); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        val req = PeriodicWorkRequestBuilder<DailyCheckWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(next.timeInMillis - now.timeInMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun canNotify(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun post(context: Context, id: Int, channel: String, title: String, text: String, queue: String?) {
        if (!canNotify(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            queue?.let { putExtra(EXTRA_QUEUE, it) }
        }
        val pi = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .addAction(0, "Start", pi)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
        }
    }
}

class DailyCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as DotrooApp
        val c = app.container
        val s = c.settings.flow.first()
        if (!s.onboardingDone || s.completedSessions == 0) return Result.success()
        if (c.media.access() == MediaAccess.DENIED || !Notifier.canNotify(applicationContext)) return Result.success()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour >= 21 || hour < 9) return Result.success() // quiet hours

        val now = System.currentTimeMillis()
        val day = TimeUnit.DAYS.toMillis(1)
        val items = c.media.loadAll() ?: return Result.success()
        val decisions = c.db.decisions().getAll().associateBy { it.mediaKey }
        val storage = c.media.storage()
        val home = Queues.computeHome(items, decisions, s, storage, emptyList())

        // Storage warning: free space under 10%, at most once per 14 days.
        if (s.notifStorage && storage.totalBytes > 0 && storage.freeBytes.toFloat() / storage.totalBytes < 0.10f &&
            now - s.lastStorageNotifAt > 14 * day
        ) {
            val extra = if (home.recoverableBytes > 0) " Reviewing big videos and screenshots could free up to ${formatBytes(home.recoverableBytes)}." else ""
            Notifier.post(applicationContext, 101, Notifier.CH_STORAGE, "Your phone is almost full",
                "Only ${formatBytes(storage.freeBytes)} left.$extra", home.recommended?.id)
            c.settings.markStorageNotif(now)
            return Result.success()
        }

        // Weekly suggestion: enough new unreviewed media since last week.
        if (s.notifSuggestions && now - s.lastSuggestionNotifAt > 7 * day) {
            val fresh = items.count { it.dateMillis > now - 7 * day && Queues.isUnreviewed(decisions[it.key]) }
            if (fresh >= 40) {
                Notifier.post(applicationContext, 102, Notifier.CH_SUGGEST, "Time for a quick cleanup",
                    "You added $fresh new photos and videos this week. Review them in a few minutes.", Queues.ALL)
                c.settings.markSuggestionNotif(now)
                return Result.success()
            }
        }

        // Trash reminder: 200 MB+ sitting in Trash for 20+ days, once per batch.
        if (s.notifTrash) {
            val old = c.db.trash().getInTrash().filter { it.status == TrashStatus.IN_TRASH.code && now - it.trashedAt > 20 * day && it.trashedAt > s.lastTrashNotifAt }
            val bytes = old.sumOf { it.bytes }
            if (bytes >= 200_000_000L) {
                Notifier.post(applicationContext, 103, Notifier.CH_TRASH, "${formatBytes(bytes)} is waiting in Trash",
                    "Free it now or restore anything you need before it expires.", null)
                c.settings.markTrashNotif(now)
            }
        }
        return Result.success()
    }
}
