package com.dotroo.delete.ui

import android.app.Application
import android.content.IntentSender
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dotroo.delete.DotrooApp
import com.dotroo.delete.data.DecisionEntity
import com.dotroo.delete.data.DecisionKind
import com.dotroo.delete.data.HapticLevel
import com.dotroo.delete.data.MediaAccess
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.MediaType
import com.dotroo.delete.data.RoomTrashLedger
import com.dotroo.delete.data.SessionEntity
import com.dotroo.delete.data.Settings
import com.dotroo.delete.data.ThemeMode
import com.dotroo.delete.data.TrashEntryEntity
import com.dotroo.delete.data.TrashStatus
import com.dotroo.delete.domain.DeletionFlow
import com.dotroo.delete.domain.DeviceSnapshot
import com.dotroo.delete.domain.HomeData
import com.dotroo.delete.domain.OpKind
import com.dotroo.delete.domain.OpResult
import com.dotroo.delete.domain.Queues
import com.dotroo.delete.domain.Step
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
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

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
            syncTrash() // also loads the library, or marks it as loaded (empty) without access
            c.library.watchChanges()
        }
    }

    fun onResume() {
        val now = c.media.access()
        val changed = now != access.value
        access.value = now
        // On a cold start the first load is already on its way; judging the trash before it lands would be a guess.
        if (changed || c.library.loaded.value) viewModelScope.launch { syncTrash() }
    }

    fun onPermissionResult() {
        access.value = c.media.access()
        viewModelScope.launch { syncTrash() }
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

    /** Decides and records what happens to files; this class only shows Android's dialog and the result. */
    private val deletion = DeletionFlow(RoomTrashLedger(c.db), ::readDevice)

    fun canManageMedia() = c.deletion.canManageMedia()
    fun manageMediaIntent() = c.deletion.manageMediaIntent()

    /** Starts moving every staged item to the system trash (or deleting it forever). */
    fun startReview(permanent: Boolean) = operate { deletion.delete(stagedItems.value, forever = permanent) }

    /** Permanently deletes what this app put in the system trash: one batch, or everything when [batchId] is null. */
    fun freeTrash(batchId: Long? = null) = operate { deletion.free(batchId) }

    fun restore(keys: List<Long>) = operate { deletion.restore(keys) }

    /** Called with the outcome of the system confirmation dialog. */
    fun onSenderResult(ok: Boolean) {
        viewModelScope.launch { perform(deletion.answer(ok)) }
    }

    private fun operate(start: suspend () -> Step?) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch { perform(start()) }
    }

    private suspend fun perform(first: Step?) {
        var step = first
        while (step is Step.Ask) {
            val sender = try {
                val uris = step.keys.map { MediaItem.uriForKey(it) }
                when (step.kind) {
                    OpKind.TRASH -> c.deletion.trashRequest(uris, true)
                    OpKind.RESTORE -> c.deletion.trashRequest(uris, false)
                    OpKind.PERMANENT, OpKind.FREE_TRASH -> c.deletion.deleteRequest(uris)
                }
            } catch (_: Exception) {
                null
            }
            if (sender != null) {
                events.trySend(VmEvent.Launch(sender))
                return // still busy until Android's dialog answers
            }
            step = deletion.requestFailed()
        }
        busy.value = false
        if (step is Step.Done) show(step.result)
    }

    private fun show(result: OpResult) {
        lastResult.value = result
        events.trySend(VmEvent.Done(result))
    }

    /** Reloads the gallery and the system trash together. Null when either could not be read. */
    private suspend fun readDevice(): DeviceSnapshot? {
        if (!c.library.refresh()) return null
        val trashed = c.media.loadTrashed() ?: return null
        trashedLive.value = trashed.associateBy { it.key }
        val live = c.library.items.value
        return withContext(Dispatchers.Default) {
            DeviceSnapshot(
                library = live.associate { it.key to it.size },
                trash = trashed.associate { it.key to it.size },
                seesAllImages = c.media.seesAll(MediaType.IMAGE),
                seesAllVideos = c.media.seesAll(MediaType.VIDEO),
            )
        }
    }

    /** Reloads the device and corrects the ledger, finishing any operation a killed process left behind. */
    private suspend fun syncTrash() {
        deletion.sync()?.let { show(it) }
    }

    /** Takes an item out of the review tray and marks it Keep. */
    fun rescue(key: Long) {
        viewModelScope.launch {
            val old = c.db.decisions().get(key)
            c.db.decisions().upsert(DecisionEntity(key, DecisionKind.KEEP.code, System.currentTimeMillis(), old?.sessionId ?: 0, old?.size ?: 0))
        }
    }

    // ----- progress ---------------------------------------------------------------------------

    private fun computeProgress(entries: List<TrashEntryEntity>, sess: List<SessionEntity>, s: Settings, dm: Map<Long, DecisionEntity>): ProgressData {
        val counted = entries.filter { it.status == TrashStatus.IN_TRASH.code || it.status == TrashStatus.FREED.code }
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
