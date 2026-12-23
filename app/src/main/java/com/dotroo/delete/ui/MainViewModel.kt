package com.dotroo.delete.ui

import android.app.Application
import android.content.IntentSender
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dotroo.delete.DotrooApp
import com.dotroo.delete.data.DecisionEntity
import com.dotroo.delete.data.DecisionKind
import com.dotroo.delete.data.DeletionRepository
import com.dotroo.delete.data.HapticLevel
import com.dotroo.delete.data.MediaAccess
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.SessionEntity
import com.dotroo.delete.data.Settings
import com.dotroo.delete.data.ThemeMode
import com.dotroo.delete.data.TrashEntryEntity
import com.dotroo.delete.data.TrashStatus
import com.dotroo.delete.domain.HomeData
import com.dotroo.delete.domain.Queues
import com.dotroo.delete.util.weekStartMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

enum class OpKind { TRASH, PERMANENT, FREE_TRASH, RESTORE }

data class OpResult(val kind: OpKind, val items: Int, val bytes: Long, val failed: Int, val cancelled: Boolean)

sealed interface VmEvent {
    data class Launch(val sender: IntentSender) : VmEvent
    data class Done(val result: OpResult) : VmEvent
}

data class Milestone(val title: String, val achieved: Boolean)

data class ProgressData(
    val clearedBytes: Long,
    val freedBytes: Long,
    val inTrashBytes: Long,
    val clearedItems: Int,
    val weekBytes: Long,
    val weeklyGoalBytes: Long,
    val sessions: Int,
    val reviewedItems: Int,
    /** Bytes cleared per week, oldest first, newest (this week) last. */
    val weeks: List<Long>,
    val milestones: List<Milestone>,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as DotrooApp).container
    val library get() = c.library

    /** Null until the settings file has been read, so the splash screen can wait for it. */
    val settings: StateFlow<Settings?> = c.settings.flow.map<Settings, Settings?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val settingsOrDefault = c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    val access = MutableStateFlow(c.media.access())

    private val decisionMap: StateFlow<Map<Long, DecisionEntity>> = c.db.decisions().observeAll()
        .map { list -> list.associateBy { it.mediaKey } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val stagedCount = c.db.decisions().observeStagedCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val stagedBytes = c.db.decisions().observeStagedBytes().stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    val home: StateFlow<HomeData?> = combine(
        c.library.items, decisionMap, settingsOrDefault, c.library.similar, c.library.loaded,
    ) { items, decisions, s, similar, loaded ->
        if (!loaded) null else Queues.computeHome(items, decisions, s, c.media.storage(), similar)
    }.conflate().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val stagedItems: StateFlow<List<MediaItem>> = combine(c.library.items, decisionMap) { items, dm ->
        items.filter { dm[it.key]?.kind == DecisionKind.STAGED.code }.sortedByDescending { it.size }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashEntries: StateFlow<List<TrashEntryEntity>> = c.db.trash().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Live view of the system trash, used for expiry dates. Empty when the system hides it from us. */
    val trashedLive = MutableStateFlow<Map<Long, MediaItem>>(emptyMap())

    val sessions: StateFlow<List<SessionEntity>> = c.db.sessions().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val progress: StateFlow<ProgressData> = combine(trashEntries, sessions, settingsOrDefault, decisionMap) { entries, sess, s, dm ->
        computeProgress(entries, sess, s, dm)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), computeProgress(emptyList(), emptyList(), Settings(), emptyMap()))

    val events = Channel<VmEvent>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    val busy = MutableStateFlow(false)
    val lastResult = MutableStateFlow<OpResult?>(null)

    init {
        viewModelScope.launch {
            if (access.value != MediaAccess.DENIED) {
                c.library.refresh()
                syncTrash()
            } else {
                c.library.refresh() // marks the library as loaded (empty)
            }
            c.library.watchChanges()
        }
    }

    fun onResume() {
        val now = c.media.access()
        val changed = now != access.value
        access.value = now
        viewModelScope.launch {
            if (changed || c.library.loaded.value) c.library.refresh()
            syncTrash()
        }
    }

    fun onPermissionResult() {
        access.value = c.media.access()
        viewModelScope.launch { c.library.refresh(); syncTrash() }
    }

    fun requiredPermissions() = c.media.requiredPermissions()

    /** Resolves the queue the big centre button should open, computing it on demand if Home isn't on screen. */
    fun recommendedQueue(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val id = home.value?.recommended?.id
                ?: kotlinx.coroutines.withTimeoutOrNull(3000) { home.filterNotNull().first() }?.recommended?.id
                ?: Queues.RANDOM
            onResult(id)
        }
    }

    // ----- review / trash operations --------------------------------------------------------

    private class Op(val kind: OpKind, val chunks: ArrayDeque<List<Long>>, val meta: Map<Long, Meta>, val batchId: Long) {
        var current: List<Long> = emptyList()
        var okItems = 0
        var okBytes = 0L
        var failed = 0
    }

    private data class Meta(val bytes: Long, val name: String, val date: Long)

    private var op: Op? = null

    val permanentDelete get() = settingsOrDefault.value.permanentDelete
    fun canManageMedia() = c.deletion.canManageMedia()
    fun manageMediaIntent() = c.deletion.manageMediaIntent()

    /** Starts moving every staged item to the system trash (or deleting forever when enabled). */
    fun startReview(permanent: Boolean) {
        if (op != null) return
        val items = stagedItems.value
        if (items.isEmpty()) return
        begin(if (permanent) OpKind.PERMANENT else OpKind.TRASH, items.map { it.key }, items.associate { it.key to Meta(it.size, it.name, it.dateMillis) })
    }

    /** Permanently deletes everything this app has put in the system trash. */
    fun freeTrashNow() {
        if (op != null) return
        val entries = trashEntries.value.filter { it.status == TrashStatus.IN_TRASH.code }
        if (entries.isEmpty()) return
        begin(OpKind.FREE_TRASH, entries.map { it.mediaKey }, entries.associate { it.mediaKey to Meta(it.bytes, it.name, it.dateMillis) })
    }

    fun restore(keys: List<Long>) {
        if (op != null || keys.isEmpty()) return
        val byKey = trashEntries.value.associateBy { it.mediaKey }
        begin(OpKind.RESTORE, keys, keys.mapNotNull { byKey[it] }.associate { it.mediaKey to Meta(it.bytes, it.name, it.dateMillis) })
    }

    private fun begin(kind: OpKind, keys: List<Long>, meta: Map<Long, Meta>) {
        op = Op(kind, ArrayDeque(keys.chunked(DeletionRepository.CHUNK)), meta, System.currentTimeMillis())
        busy.value = true
        launchNext()
    }

    private fun launchNext() {
        val o = op ?: return
        val next = o.chunks.removeFirstOrNull()
        if (next == null) { finish(o, cancelled = false); return }
        o.current = next
        val uris = next.map { MediaItem.uriForKey(it) }
        val sender = try {
            when (o.kind) {
                OpKind.TRASH -> c.deletion.trashRequest(uris, true)
                OpKind.RESTORE -> c.deletion.trashRequest(uris, false)
                OpKind.PERMANENT, OpKind.FREE_TRASH -> c.deletion.deleteRequest(uris)
            }
        } catch (e: Exception) {
            o.failed += next.size
            finish(o, cancelled = false)
            return
        }
        events.trySend(VmEvent.Launch(sender))
    }

    /** Called with the outcome of the system confirmation dialog. */
    fun onSenderResult(ok: Boolean) {
        val o = op ?: return
        if (!ok) { finish(o, cancelled = true); return }
        viewModelScope.launch {
            c.library.refresh()
            val live = c.library.items.value.mapTo(HashSet()) { it.key }
            val now = System.currentTimeMillis()
            val cur = o.current
            val ok2: List<Long> = when (o.kind) {
                OpKind.TRASH, OpKind.PERMANENT -> cur.filter { it !in live }
                OpKind.RESTORE -> cur.filter { it in live }
                OpKind.FREE_TRASH -> cur.filter { it !in live }
            }
            when (o.kind) {
                OpKind.TRASH -> {
                    c.db.trash().upsertAll(ok2.map { k ->
                        val m = o.meta.getValue(k)
                        TrashEntryEntity(k, o.batchId, now, m.bytes, TrashStatus.IN_TRASH.code, m.name, m.date)
                    })
                    c.db.decisions().deleteMany(ok2)
                }
                OpKind.PERMANENT -> {
                    c.db.trash().upsertAll(ok2.map { k ->
                        val m = o.meta.getValue(k)
                        TrashEntryEntity(k, o.batchId, now, m.bytes, TrashStatus.FREED.code, m.name, m.date, resolvedAt = now)
                    })
                    c.db.decisions().deleteMany(ok2)
                }
                OpKind.FREE_TRASH -> c.db.trash().setStatus(ok2, TrashStatus.FREED.code, now)
                OpKind.RESTORE -> {
                    c.db.trash().setStatus(ok2, TrashStatus.RESTORED.code, now)
                    ok2.forEach { k -> c.db.decisions().upsert(DecisionEntity(k, DecisionKind.KEEP.code, now, 0, o.meta[k]?.bytes ?: 0)) }
                }
            }
            o.okItems += ok2.size
            o.okBytes += ok2.sumOf { o.meta[it]?.bytes ?: 0L }
            o.failed += cur.size - ok2.size
            launchNext()
        }
    }

    private fun finish(o: Op, cancelled: Boolean) {
        op = null
        busy.value = false
        val result = OpResult(o.kind, o.okItems, o.okBytes, o.failed, cancelled)
        lastResult.value = result
        events.trySend(VmEvent.Done(result))
        viewModelScope.launch { syncTrash() }
    }

    /** Takes an item out of the review tray and marks it Keep. */
    fun rescue(key: Long) {
        viewModelScope.launch {
            val old = c.db.decisions().get(key)
            c.db.decisions().upsert(DecisionEntity(key, DecisionKind.KEEP.code, System.currentTimeMillis(), old?.sessionId ?: 0, old?.size ?: 0))
        }
    }

    /** Reconciles the ledger with what the system trash actually holds. */
    suspend fun syncTrash() {
        if (access.value == MediaAccess.DENIED) return
        val live = c.library.items.value.mapTo(HashSet()) { it.key }
        val trashed = c.media.loadTrashed().associateBy { it.key }
        trashedLive.value = trashed
        val inTrash = c.db.trash().getInTrash()
        if (inTrash.isEmpty()) return
        val now = System.currentTimeMillis()
        // An entry the system no longer lists, and that is not back in the library, has expired or been freed.
        val gone = inTrash.filter { it.mediaKey !in trashed }
        val restored = gone.filter { it.mediaKey in live }.map { it.mediaKey }
        val freed = gone.filter { it.mediaKey !in live }.map { it.mediaKey }
        if (freed.isNotEmpty()) c.db.trash().setStatus(freed, TrashStatus.FREED.code, now)
        if (restored.isNotEmpty()) {
            c.db.trash().setStatus(restored, TrashStatus.RESTORED.code, now)
            restored.forEach { k -> c.db.decisions().upsert(DecisionEntity(k, DecisionKind.KEEP.code, now, 0, 0)) }
        }
    }

    // ----- progress ---------------------------------------------------------------------------

    private fun computeProgress(entries: List<TrashEntryEntity>, sess: List<SessionEntity>, s: Settings, dm: Map<Long, DecisionEntity>): ProgressData {
        val counted = entries.filter { it.status != TrashStatus.RESTORED.code }
        val cleared = counted.sumOf { it.bytes }
        val freed = counted.filter { it.status == TrashStatus.FREED.code }.sumOf { it.bytes }
        val inTrash = counted.filter { it.status == TrashStatus.IN_TRASH.code }.sumOf { it.bytes }
        val weekStart = weekStartMillis()
        val week = counted.filter { it.trashedAt >= weekStart }.sumOf { it.bytes }
        val weeks = (7 downTo 0).map { back ->
            val from = weekStart - TimeUnit.DAYS.toMillis(7L * back)
            val to = from + TimeUnit.DAYS.toMillis(7)
            counted.filter { it.trashedAt in from until to }.sumOf { it.bytes }
        }
        val gb = 1_000_000_000L
        val marks = listOf(
            "First 100 MB cleared" to 100_000_000L, "1 GB cleared" to gb, "5 GB cleared" to 5 * gb, "10 GB cleared" to 10 * gb,
        )
        val milestones = marks.map { (t, v) -> Milestone(t, cleared >= v) } +
            Milestone("100 items reviewed", dm.size >= 100) + Milestone("1,000 items reviewed", dm.size >= 1000)
        return ProgressData(
            clearedBytes = cleared, freedBytes = freed, inTrashBytes = inTrash, clearedItems = counted.size,
            weekBytes = week, weeklyGoalBytes = s.weeklyGoalMb * 1_000_000L, sessions = sess.count { it.keeps + it.deletes + it.maybes > 0 },
            reviewedItems = dm.size, weeks = weeks, milestones = milestones,
        )
    }

    // ----- settings ---------------------------------------------------------------------------

    private fun set(block: suspend () -> Unit) { viewModelScope.launch { block() } }
    fun setOnboardingDone() = set { c.settings.setOnboardingDone(true) }
    fun setAdvancedMode(v: Boolean) = set { c.settings.setAdvancedMode(v) }

    /** Finishes first-run setup with the experience the user picked. */
    fun completeSetup(advanced: Boolean) = set {
        c.settings.setAdvancedMode(advanced)
        c.settings.setOnboardingDone(true)
    }
    fun setHaptics(v: HapticLevel) = set { c.settings.setHaptics(v) }
    fun setPermanentDelete(v: Boolean) = set { c.settings.setPermanentDelete(v) }
    fun setIncludeFavorites(v: Boolean) = set { c.settings.setIncludeFavorites(v) }
    fun setBigVideoMb(v: Int) = set { c.settings.setBigVideoMb(v) }
    fun setWeeklyGoalMb(v: Int) = set { c.settings.setWeeklyGoalMb(v) }
    fun setNotifSuggestions(v: Boolean) = set { c.settings.setNotifSuggestions(v) }
    fun setNotifStorage(v: Boolean) = set { c.settings.setNotifStorage(v) }
    fun setNotifTrash(v: Boolean) = set { c.settings.setNotifTrash(v) }
    fun setHidePreviews(v: Boolean) = set { c.settings.setHidePreviews(v) }
    fun setReduceMotion(v: Boolean) = set { c.settings.setReduceMotion(v) }
    fun setTheme(v: ThemeMode) = set { c.settings.setTheme(v) }
    fun markNotifPromptShown() = set { c.settings.setNotifPromptShown() }
    fun markExplainerSeen() = set { c.settings.setExplainerSeen() }
    fun markCoachSeen() = set { c.settings.setCoachSeen() }

    /** Forgets every Keep/Maybe decision and the review history; files are untouched. */
    fun resetDecisions() = set {
        c.db.decisions().clear(); c.db.sessions().clear()
    }

    /** Wipes everything the app stores locally (decisions, ledger, hashes). Files are untouched. */
    fun deleteMyData() = set {
        c.db.decisions().clear(); c.db.sessions().clear(); c.db.trash().clear(); c.db.hashes().clear()
        c.settings.setOnboardingDone(false)
    }

    suspend fun waitForLibrary() { c.library.loaded.first { it } }
}
