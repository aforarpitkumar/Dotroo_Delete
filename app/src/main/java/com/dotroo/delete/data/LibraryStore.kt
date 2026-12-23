package com.dotroo.delete.data

import com.dotroo.delete.domain.SimilarGroup
import com.dotroo.delete.domain.SimilarityAnalyzer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** App-wide, in-memory view of the device's media plus the (lazily built) similar-photo groups. */
class LibraryStore(
    private val media: MediaRepository,
    private val db: AppDatabase,
    private val analyzer: SimilarityAnalyzer,
    private val scope: CoroutineScope,
) {
    private val _items = MutableStateFlow<List<MediaItem>>(emptyList())
    val items: StateFlow<List<MediaItem>> = _items.asStateFlow()

    /**
     * Everything waiting in the review tray, largest first. Counts and totals come from this list too, so a badge can
     * never promise items the tray can't show (for example after the user limits photo access).
     */
    val staged: Flow<List<MediaItem>> = combine(items.map { list -> list.associateBy { it.key } }, db.decisions().observeStagedKeys()) { byKey, keys ->
        keys.mapNotNull { byKey[it] }.sortedByDescending { it.size }
    }.flowOn(Dispatchers.Default)

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _similar = MutableStateFlow<List<SimilarGroup>>(emptyList())
    val similar: StateFlow<List<SimilarGroup>> = _similar.asStateFlow()

    /** 0..1 while photos are being compared, null when idle. */
    private val _analysis = MutableStateFlow<Float?>(null)
    val analysis: StateFlow<Float?> = _analysis.asStateFlow()

    private val mutex = Mutex()
    private var analysisJob: Job? = null
    private var watching = false

    /** Reloads the library. Returns false when it could not be read, in which case the last good list is kept. */
    suspend fun refresh(): Boolean = mutex.withLock {
        if (media.access() == MediaAccess.DENIED) {
            _items.value = emptyList()
            _loaded.value = true
            return@withLock false
        }
        _loading.value = true
        val fresh = withContext(Dispatchers.IO) { media.loadAll() }
        _loading.value = false
        if (fresh == null) {
            _loaded.value = true
            return@withLock false
        }
        _items.value = fresh
        _loaded.value = true
        if (fresh.isNotEmpty()) pruneVanished(fresh)
        startAnalysis(fresh)
        true
    }

    /** Begin listening for external changes (new photos, edits elsewhere). */
    fun watchChanges() {
        if (watching) return
        watching = true
        media.changes().onEach { refresh() }.launchIn(scope)
    }

    /**
     * Staged items that no longer exist (deleted in another app) must not linger. With limited access a missing item
     * may only be hidden, so its decision is kept for when access returns.
     */
    private suspend fun pruneVanished(current: List<MediaItem>) {
        val live = current.mapTo(HashSet()) { it.key }
        val stale = db.decisions().getAll().filter { it.kind == DecisionKind.STAGED.code && it.mediaKey !in live && media.seesAll(MediaItem.typeOfKey(it.mediaKey)) }
        if (stale.isNotEmpty()) db.decisions().deleteMany(stale.map { it.mediaKey })
    }

    private fun startAnalysis(current: List<MediaItem>) {
        analysisJob?.cancel()
        analysisJob = scope.launch {
            val images = current.filter { !it.isVideo }
            try {
                publishGroups(images)
                analyzer.analyze(images) { done, total -> _analysis.value = done.toFloat() / total }
            } finally {
                _analysis.value = null
            }
            publishGroups(images)
        }
    }

    private suspend fun publishGroups(images: List<MediaItem>) {
        val hashes = db.hashes().getAll().associateBy { it.mediaKey }
        _similar.value = withContext(Dispatchers.Default) { SimilarityAnalyzer.group(images, hashes) }
    }
}
