package com.dotroo.delete.domain

import com.dotroo.delete.data.DecisionEntity
import com.dotroo.delete.data.DecisionKind
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.MediaType
import com.dotroo.delete.data.Settings
import com.dotroo.delete.data.StorageInfo
import com.dotroo.delete.util.monthKey
import com.dotroo.delete.util.monthTitle
import java.util.Calendar
import kotlin.math.roundToInt

enum class QueueIcon { ALL, MONTH, SCREENSHOT, VIDEO, WHATSAPP, CHAT, DOWNLOAD, SHUFFLE, SIMILAR, CALENDAR, FOLDER }

/** One cleaning queue as shown on Home. */
data class QueueSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: QueueIcon,
    /** Items still to review (undecided or Maybe). */
    val count: Int,
    val bytes: Long,
    /** Total items that belong to the queue, reviewed or not (for progress rings). */
    val total: Int,
) {
    val progress: Float get() = if (total <= 0) 1f else ((total - count).toFloat() / total).coerceIn(0f, 1f)
}

data class Queue(val spec: QueueSpec, val items: List<MediaItem>, val notes: Map<Long, String> = emptyMap())

data class MonthStat(val key: String, val title: String, val total: Int, val unreviewed: Int, val unreviewedBytes: Long) {
    val year: String get() = if (key == "undated") "Undated" else key.take(4)
    val progress: Float get() = if (total <= 0) 1f else ((total - unreviewed).toFloat() / total).coerceIn(0f, 1f)
}

data class HomeData(
    val storage: StorageInfo,
    val photoCount: Int,
    val photoBytes: Long,
    val videoCount: Int,
    val videoBytes: Long,
    val breakdown: List<QueueSpec>,
    val months: List<MonthStat>,
    val folders: List<QueueSpec>,
    val recoverableBytes: Long,
    val unreviewedCount: Int,
    val healthScore: Int,
    val recommended: QueueSpec?,
    val reviewedCount: Int,
    val onThisDayCount: Int,
) {
    /** The app can't see a single photo or video, which is very different from having reviewed them all. */
    val nothingVisible: Boolean get() = photoCount + videoCount == 0
}

object Classifier {
    private val CHAT_APPS = listOf("Telegram", "Signal", "Instagram", "Messenger", "Snapchat", "Viber", "Line", "WeChat")

    fun isScreenshot(i: MediaItem) =
        i.relativePath.contains("screenshot", true) || i.name.startsWith("Screenshot", true) || i.bucket.contains("screenshot", true)

    fun isScreenRecording(i: MediaItem) =
        i.isVideo && (i.relativePath.contains("record", true) || i.name.contains("screen_record", true) || i.name.contains("screenrecord", true))

    fun isWhatsApp(i: MediaItem) = i.relativePath.contains("WhatsApp", true)
    fun isOtherChat(i: MediaItem) = CHAT_APPS.any { i.relativePath.contains(it, true) }
    fun isDownload(i: MediaItem) = i.relativePath.startsWith("Download", true)
}

object Queues {
    const val ALL = "all"
    const val SCREENSHOTS = "screenshots"
    const val BIG_VIDEOS = "bigvideos"
    const val WHATSAPP = "whatsapp"
    const val CHAT = "chat"
    const val DOWNLOADS = "downloads"
    const val RANDOM = "random"
    const val ON_THIS_DAY = "onthisday"
    const val SIMILAR = "similar"
    const val MONTH_PREFIX = "month:"
    const val FOLDER_PREFIX = "folder:"

    private const val RANDOM_SIZE = 25

    fun isUnreviewed(d: DecisionEntity?) = d == null || d.kind == DecisionKind.MAYBE.code

    private fun eligible(i: MediaItem, s: Settings) = s.includeFavorites || !i.isFavorite

    private fun matches(id: String, i: MediaItem, s: Settings): Boolean = when {
        id == ALL || id == RANDOM -> true
        id == SCREENSHOTS -> Classifier.isScreenshot(i)
        id == BIG_VIDEOS -> i.isVideo && i.size >= s.bigVideoMb * 1_000_000L
        id == WHATSAPP -> Classifier.isWhatsApp(i)
        id == CHAT -> Classifier.isOtherChat(i)
        id == DOWNLOADS -> Classifier.isDownload(i)
        id == ON_THIS_DAY -> isOnThisDay(i)
        id.startsWith(MONTH_PREFIX) -> monthKey(i.dateMillis) == id.removePrefix(MONTH_PREFIX)
        id.startsWith(FOLDER_PREFIX) -> i.bucket == id.removePrefix(FOLDER_PREFIX)
        else -> false
    }

    private fun isOnThisDay(i: MediaItem): Boolean {
        if (i.dateMillis <= 0) return false
        val now = Calendar.getInstance()
        val c = Calendar.getInstance().apply { timeInMillis = i.dateMillis }
        return c.get(Calendar.MONTH) == now.get(Calendar.MONTH) &&
            c.get(Calendar.DAY_OF_MONTH) == now.get(Calendar.DAY_OF_MONTH) &&
            c.get(Calendar.YEAR) < now.get(Calendar.YEAR)
    }

    fun titleFor(id: String): String = when {
        id == ALL -> "Everything"
        id == SCREENSHOTS -> "Screenshots"
        id == BIG_VIDEOS -> "Big videos"
        id == WHATSAPP -> "WhatsApp media"
        id == CHAT -> "Chat media"
        id == DOWNLOADS -> "Downloads"
        id == RANDOM -> "Quick 25"
        id == ON_THIS_DAY -> "On this day"
        id == SIMILAR -> "Similar shots"
        id.startsWith(MONTH_PREFIX) -> monthTitle(id.removePrefix(MONTH_PREFIX))
        id.startsWith(FOLDER_PREFIX) -> id.removePrefix(FOLDER_PREFIX).ifEmpty { "Unsorted files" }
        else -> "Cleanup"
    }

    /** Builds the ordered list of items to swipe for a queue. Maybe items come last. */
    fun build(
        id: String,
        items: List<MediaItem>,
        decisions: Map<Long, DecisionEntity>,
        settings: Settings,
        similar: List<SimilarGroup>,
    ): Queue {
        val title = titleFor(id)
        if (id == SIMILAR) {
            val notes = HashMap<Long, String>()
            val out = ArrayList<MediaItem>()
            similar
                .filter { g -> g.items.any { isUnreviewed(decisions[it.key]) } }
                .sortedByDescending { g -> g.items.sumOf { it.size } }
                .forEach { g ->
                    g.items.forEachIndexed { idx, item ->
                        if (isUnreviewed(decisions[item.key]) && eligible(item, settings)) {
                            out += item
                            notes[item.key] = (if (item.key == g.bestKey) "Suggested best" else "Similar") + " · ${idx + 1} of ${g.items.size}"
                        }
                    }
                }
            return Queue(spec(id, out, out.size), out, notes)
        }

        val pool = items.filter { matches(id, it, settings) && eligible(it, settings) }
        val total = pool.size
        val open = pool.filter { isUnreviewed(decisions[it.key]) }
        val sorted = when {
            id == BIG_VIDEOS || id == WHATSAPP || id == CHAT -> open.sortedByDescending { it.size }
            id == ON_THIS_DAY -> open.sortedByDescending { it.dateMillis }
            id == RANDOM -> open.shuffled().take(RANDOM_SIZE)
            else -> open.sortedBy { it.dateMillis }
        }
        // Maybe items are re-offered after everything fresh.
        val (maybes, fresh) = sorted.partition { decisions[it.key]?.kind == DecisionKind.MAYBE.code }
        val ordered = fresh + maybes
        return Queue(spec(id, ordered, if (id == RANDOM) ordered.size else total), ordered)
    }

    private fun spec(id: String, open: List<MediaItem>, total: Int) = QueueSpec(
        id = id, title = titleFor(id), subtitle = "", icon = iconFor(id),
        count = open.size, bytes = open.sumOf { it.size }, total = total,
    )

    private fun iconFor(id: String) = when {
        id == SCREENSHOTS -> QueueIcon.SCREENSHOT
        id == BIG_VIDEOS -> QueueIcon.VIDEO
        id == WHATSAPP -> QueueIcon.WHATSAPP
        id == CHAT -> QueueIcon.CHAT
        id == DOWNLOADS -> QueueIcon.DOWNLOAD
        id == RANDOM -> QueueIcon.SHUFFLE
        id == SIMILAR -> QueueIcon.SIMILAR
        id == ON_THIS_DAY -> QueueIcon.CALENDAR
        id.startsWith(MONTH_PREFIX) -> QueueIcon.MONTH
        id.startsWith(FOLDER_PREFIX) -> QueueIcon.FOLDER
        else -> QueueIcon.ALL
    }

    /** Computes everything the Home screen needs in one pass over the library. */
    fun computeHome(
        items: List<MediaItem>,
        decisions: Map<Long, DecisionEntity>,
        settings: Settings,
        storage: StorageInfo,
        similar: List<SimilarGroup>,
    ): HomeData {
        var photoCount = 0; var photoBytes = 0L; var videoCount = 0; var videoBytes = 0L
        var unreviewed = 0; var reviewed = 0
        val bigBytesMin = settings.bigVideoMb * 1_000_000L

        class Acc { var total = 0; var open = 0; var bytes = 0L; var openBytes = 0L
            fun add(item: MediaItem, isOpen: Boolean) { total++; bytes += item.size; if (isOpen) { open++; openBytes += item.size } } }

        val screenshots = Acc(); val bigVideos = Acc(); val whatsapp = Acc(); val chat = Acc(); val downloads = Acc()
        val months = HashMap<String, Acc>()
        val folders = HashMap<String, Acc>()
        val recoverableKeys = HashSet<Long>()
        var recoverable = 0L
        var onThisDay = 0

        for (i in items) {
            if (i.type == MediaType.IMAGE) { photoCount++; photoBytes += i.size } else { videoCount++; videoBytes += i.size }
            if (!eligible(i, settings)) continue
            val open = isUnreviewed(decisions[i.key])
            if (open) unreviewed++ else reviewed++
            months.getOrPut(monthKey(i.dateMillis)) { Acc() }.add(i, open)
            if (i.bucket.isNotEmpty()) folders.getOrPut(i.bucket) { Acc() }.add(i, open)
            if (open && isOnThisDay(i)) onThisDay++
            var smart = false
            if (Classifier.isScreenshot(i)) { screenshots.add(i, open); smart = true }
            if (i.isVideo && i.size >= bigBytesMin) { bigVideos.add(i, open); smart = true }
            if (Classifier.isWhatsApp(i)) { whatsapp.add(i, open); smart = true }
            if (Classifier.isOtherChat(i)) { chat.add(i, open); smart = true }
            if (Classifier.isDownload(i)) { downloads.add(i, open); smart = true }
            if (smart && open && recoverableKeys.add(i.key)) recoverable += i.size
        }

        val similarOpen = similar.flatMap { it.items }.filter { eligible(it, settings) && isUnreviewed(decisions[it.key]) }
        // Within each group the best shot is worth keeping; the rest is what could be freed.
        similar.forEach { g ->
            g.items.filter { it.key != g.bestKey && isUnreviewed(decisions[it.key]) && recoverableKeys.add(it.key) }
                .forEach { recoverable += it.size }
        }

        fun cat(id: String, sub: String, a: Acc) = QueueSpec(id, titleFor(id), sub, iconFor(id), a.open, a.openBytes, a.total)
        val breakdown = buildList {
            add(cat(SCREENSHOTS, "Old screenshots add up", screenshots))
            add(cat(BIG_VIDEOS, "Over ${settings.bigVideoMb} MB", bigVideos))
            add(cat(WHATSAPP, "Received and sent", whatsapp))
            add(cat(CHAT, "Telegram, Instagram and more", chat))
            add(cat(DOWNLOADS, "Saved from the web", downloads))
            add(QueueSpec(SIMILAR, titleFor(SIMILAR), "Near-identical photos", QueueIcon.SIMILAR, similarOpen.size, similarOpen.sumOf { it.size }, similar.sumOf { it.items.size }))
        }.filter { it.total > 0 }

        val monthStats = months.map { (k, a) -> MonthStat(k, monthTitle(k), a.total, a.open, a.openBytes) }
            .sortedByDescending { it.key }
        val folderSpecs = folders.entries.sortedByDescending { it.value.bytes }.take(8).map { (name, a) ->
            QueueSpec(FOLDER_PREFIX + name, name, "", QueueIcon.FOLDER, a.open, a.openBytes, a.total)
        }

        val freeFraction = if (storage.totalBytes > 0) storage.freeBytes.toFloat() / storage.totalBytes else 1f
        val recommended: QueueSpec? = when {
            unreviewed == 0 -> null
            freeFraction < 0.15f && bigVideos.open > 0 -> cat(BIG_VIDEOS, "", bigVideos)
            freeFraction < 0.15f && screenshots.open > 0 -> cat(SCREENSHOTS, "", screenshots)
            else -> monthStats.filter { it.unreviewed > 0 && it.key != "undated" }.maxByOrNull { it.unreviewed }?.let {
                QueueSpec(MONTH_PREFIX + it.key, it.title, "", QueueIcon.MONTH, it.unreviewed, it.unreviewedBytes, it.total)
            } ?: QueueSpec(ALL, titleFor(ALL), "", QueueIcon.ALL, unreviewed, 0, unreviewed + reviewed)
        }

        return HomeData(
            storage = storage,
            photoCount = photoCount, photoBytes = photoBytes, videoCount = videoCount, videoBytes = videoBytes,
            breakdown = breakdown, months = monthStats, folders = folderSpecs,
            recoverableBytes = recoverable, unreviewedCount = unreviewed,
            healthScore = healthScore(storage, recoverable), recommended = recommended, reviewedCount = reviewed,
            onThisDayCount = onThisDay,
        )
    }

    /**
     * What to offer after finishing queue [current]: more of the same kind first (the next older month, the next
     * biggest category or folder), then the general recommendation. Null when there is nothing left to review.
     */
    fun next(current: String, home: HomeData): QueueSpec? {
        fun QueueSpec.isUseful() = id != current && count > 0
        fun MonthStat.toSpec() = QueueSpec(MONTH_PREFIX + key, title, "", QueueIcon.MONTH, unreviewed, unreviewedBytes, total)
        val sameKind = when {
            current.startsWith(MONTH_PREFIX) -> {
                val key = current.removePrefix(MONTH_PREFIX)
                val open = home.months.filter { it.unreviewed > 0 && it.key != key } // newest first
                (open.firstOrNull { it.key < key } ?: open.firstOrNull())?.toSpec()
            }
            current.startsWith(FOLDER_PREFIX) -> home.folders.filter { it.isUseful() }.maxByOrNull { it.bytes }
            current == RANDOM -> QueueSpec(RANDOM, titleFor(RANDOM), "", QueueIcon.SHUFFLE, minOf(RANDOM_SIZE, home.unreviewedCount), 0, RANDOM_SIZE).takeIf { it.count > 0 }
            else -> home.breakdown.filter { it.isUseful() }.maxByOrNull { it.bytes }
        }
        return sameKind
            ?: home.recommended?.takeIf { it.isUseful() }
            ?: home.months.firstOrNull { it.unreviewed > 0 && MONTH_PREFIX + it.key != current }?.toSpec()
    }

    /**
     * A friendly 0-100 number, not a technical measurement:
     * up to 60 points lost as the phone fills past 60%, up to 40 more lost to recoverable clutter.
     */
    fun healthScore(storage: StorageInfo, recoverableBytes: Long): Int {
        val usedPenalty = (((storage.usedFraction - 0.60f) / 0.40f).coerceIn(0f, 1f)) * 60f
        val clutterPenalty = if (storage.totalBytes <= 0) 0f
        else (recoverableBytes.toFloat() / (0.20f * storage.totalBytes)).coerceIn(0f, 1f) * 40f
        return (100f - usedPenalty - clutterPenalty).roundToInt().coerceIn(0, 100)
    }
}
