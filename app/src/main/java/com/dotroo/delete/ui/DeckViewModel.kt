package com.dotroo.delete.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dotroo.delete.AppContainer
import com.dotroo.delete.data.DecisionEntity
import com.dotroo.delete.data.DecisionKind
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.SessionEntity
import com.dotroo.delete.domain.QueueSpec
import com.dotroo.delete.domain.Queues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DeckAction { DELETE, KEEP, MAYBE }

data class DeckState(
    val loading: Boolean = true,
    val title: String = "",
    val queue: List<MediaItem> = emptyList(),
    val notes: Map<Long, String> = emptyMap(),
    val pos: Int = 0,
    val keeps: Int = 0,
    val deletes: Int = 0,
    val maybes: Int = 0,
    /** Bytes staged for deletion during this session. */
    val sessionStagedBytes: Long = 0,
    /** Where to go from here; worked out when the queue runs out, null when nothing is left anywhere. */
    val next: QueueSpec? = null,
) {
    val finished: Boolean get() = !loading && pos >= queue.size
    val decided: Int get() = keeps + deletes + maybes
    val progress: Float get() = if (queue.isEmpty()) 1f else (pos.toFloat() / queue.size).coerceIn(0f, 1f)
}

private data class HistoryEntry(val item: MediaItem, val action: DeckAction, val previous: DecisionEntity?, val appendedMaybe: Boolean)

/** One cleaning session over one queue. Every decision is written to the database immediately. */
class DeckViewModel(private val c: AppContainer, val queueId: String) : ViewModel() {
    /**
     * Compose snapshot state rather than a Flow: a swipe writes it synchronously, so the stack sees the new position
     * in the very frame the card leaves instead of a collector hop later.
     */
    var state by mutableStateOf(DeckState(title = Queues.titleFor(queueId)))
        private set

    val stagedCount: StateFlow<Int> = c.library.staged.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val stagedBytes: StateFlow<Long> = c.library.staged.map { list -> list.sumOf { it.size } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val settings = c.settings.flow

    private val history = ArrayDeque<HistoryEntry>()
    /** Decisions that existed before this session (only Maybe items re-enter a queue). */
    private var known: MutableMap<Long, DecisionEntity> = HashMap()
    private var session = SessionEntity(queueId = queueId, queueTitle = Queues.titleFor(queueId), startedAt = System.currentTimeMillis())
    private var sessionCounted = false

    init {
        viewModelScope.launch {
            c.library.loaded.first { it }
            val decisions = c.db.decisions().getAll().associateBy { it.mediaKey }
            known = HashMap(decisions)
            val s = c.settings.flow.first()
            val q = Queues.build(queueId, c.library.items.value, decisions, s, c.library.similar.value)
            val id = if (q.items.isEmpty()) 0L else c.db.sessions().insert(session)
            session = session.copy(id = id)
            state = state.copy(loading = false, title = q.spec.title, queue = q.items, notes = q.notes)
            if (q.items.isEmpty()) findNext()
        }
    }

    private suspend fun findNext() {
        val decisions = HashMap(known) // this session's decisions included, even if the database is still catching up
        val s = c.settings.flow.first()
        val next = withContext(Dispatchers.Default) {
            Queues.next(queueId, Queues.computeHome(c.library.items.value, decisions, s, c.media.storage(), c.library.similar.value))
        }
        state = state.copy(next = next)
    }

    fun decide(action: DeckAction) {
        val s = state
        val item = s.queue.getOrNull(s.pos) ?: return
        val kind = when (action) {
            DeckAction.DELETE -> DecisionKind.STAGED
            DeckAction.KEEP -> DecisionKind.KEEP
            DeckAction.MAYBE -> DecisionKind.MAYBE
        }
        val entity = DecisionEntity(item.key, kind.code, System.currentTimeMillis(), session.id, item.size)
        val previous = known[item.key]
        known[item.key] = entity
        viewModelScope.launch { c.db.decisions().upsert(entity) }
        val appended = action == DeckAction.MAYBE
        history.addLast(HistoryEntry(item, action, previous, appended))
        state = s.copy(
            queue = if (appended) s.queue + item else s.queue,
            pos = s.pos + 1,
            keeps = s.keeps + if (action == DeckAction.KEEP) 1 else 0,
            deletes = s.deletes + if (action == DeckAction.DELETE) 1 else 0,
            maybes = s.maybes + if (action == DeckAction.MAYBE) 1 else 0,
            sessionStagedBytes = s.sessionStagedBytes + if (action == DeckAction.DELETE) item.size else 0L,
        )
        persistSession()
        val now = state
        if (now.finished) viewModelScope.launch { findNext() }
        if (now.finished && !sessionCounted) {
            sessionCounted = true
            viewModelScope.launch { c.settings.incrementSessions() }
        }
    }

    /** Reverses the last decision. Returns the action undone, or null when there is nothing to undo. */
    fun undo(): DeckAction? {
        val entry = history.removeLastOrNull() ?: return null
        val prev = entry.previous
        if (prev != null) known[entry.item.key] = prev else known.remove(entry.item.key)
        viewModelScope.launch {
            if (prev != null) c.db.decisions().upsert(prev) else c.db.decisions().delete(entry.item.key)
        }
        val s = state
        state = s.copy(
            queue = if (entry.appendedMaybe) s.queue.dropLast(1) else s.queue,
            pos = (s.pos - 1).coerceAtLeast(0),
            keeps = s.keeps - if (entry.action == DeckAction.KEEP) 1 else 0,
            deletes = s.deletes - if (entry.action == DeckAction.DELETE) 1 else 0,
            maybes = s.maybes - if (entry.action == DeckAction.MAYBE) 1 else 0,
            sessionStagedBytes = s.sessionStagedBytes - if (entry.action == DeckAction.DELETE) entry.item.size else 0L,
        )
        persistSession()
        return entry.action
    }

    val canUndo: Boolean get() = history.isNotEmpty()

    private fun persistSession() {
        if (session.id == 0L) return
        val s = state
        session = session.copy(
            endedAt = System.currentTimeMillis(), keeps = s.keeps, deletes = s.deletes, maybes = s.maybes, bytesStaged = s.sessionStagedBytes,
        )
        val snapshot = session
        viewModelScope.launch { c.db.sessions().update(snapshot) }
    }
}
