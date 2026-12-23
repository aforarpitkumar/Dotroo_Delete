package com.dotroo.delete.util

import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Decimal units, matching what Android's storage settings show. The no-break space keeps "3.1 MB" on one line. */
fun formatBytes(bytes: Long): String {
    if (bytes < 1000) return "$bytes\u00A0B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes / 1000.0
    var i = 0
    while (value >= 1000 && i < units.lastIndex) {
        value /= 1000
        i++
    }
    return if (value >= 100 || (i == 0)) String.format(Locale.US, "%.0f\u00A0%s", value, units[i])
    else String.format(Locale.US, "%.1f\u00A0%s", value, units[i])
}

fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val m = total / 60
    val s = total % 60
    return if (m >= 60) String.format(Locale.US, "%d:%02d:%02d", m / 60, m % 60, s) else String.format(Locale.US, "%d:%02d", m, s)
}

fun formatDate(ms: Long): String =
    if (ms <= 0) "Unknown date" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

/** "8 months ago" style label. */
fun relativeAge(ms: Long, now: Long = System.currentTimeMillis()): String {
    if (ms <= 0) return "Undated"
    val days = TimeUnit.MILLISECONDS.toDays((now - ms).coerceAtLeast(0))
    return when {
        days < 1 -> "Today"
        days < 2 -> "Yesterday"
        days < 30 -> "$days days ago"
        days < 365 -> "${days / 30} month${if (days / 30 > 1) "s" else ""} ago"
        else -> "${days / 365} year${if (days / 365 > 1) "s" else ""} ago"
    }
}

fun monthKey(ms: Long): String {
    if (ms <= 0) return "undated"
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return String.format(Locale.US, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
}

private val MONTHS = arrayOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

fun monthTitle(key: String): String {
    if (key == "undated") return "Undated"
    val y = key.substring(0, 4)
    val m = key.substring(5, 7).toInt()
    return "${MONTHS[m - 1]} $y"
}

fun monthShort(key: String): String =
    if (key == "undated") "?" else MONTHS[key.substring(5, 7).toInt() - 1].take(3)

fun weekStartMillis(now: Long = System.currentTimeMillis()): Long {
    val c = Calendar.getInstance().apply {
        timeInMillis = now
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    if (c.timeInMillis > now) c.add(Calendar.WEEK_OF_YEAR, -1)
    return c.timeInMillis
}
