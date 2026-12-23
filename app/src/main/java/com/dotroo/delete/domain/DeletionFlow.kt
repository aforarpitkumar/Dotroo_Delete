package com.dotroo.delete.domain

import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.MediaType
import com.dotroo.delete.data.TrashEntryEntity
import com.dotroo.delete.data.TrashStatus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

enum class OpKind { TRASH, PERMANENT, FREE_TRASH, RESTORE }

/** What one confirmed (or cancelled) operation achieved. [batchId] is the group of trash entries it belongs to. */
data class OpResult(val kind: OpKind, val items: Int, val bytes: Long, val failed: Int, val cancelled: Boolean, val batchId: Long = 0)

/** Where a file is right now, as far as this app is able to tell. */
enum class Whereabouts {
    LIBRARY, TRASH,

    /** In neither place, and we would have seen it: really gone. */
    GONE,

    /** In neither place, but the app can't see everything (limited photo access), so nothing can be concluded. */
    HIDDEN,
}

/** One reading of the device: keys and sizes in the gallery and in the system trash. */
class DeviceSnapshot(
    private val library: Map<Long, Long>,
    private val trash: Map<Long, Long>,
    private val seesAllImages: Boolean = true,
    private val seesAllVideos: Boolean = true,
) {
    fun locate(key: Long): Whereabouts = when {
        key in trash -> Whereabouts.TRASH
        key in library -> Whereabouts.LIBRARY
        if (MediaItem.typeOfKey(key) == MediaType.VIDEO) seesAllVideos else seesAllImages -> Whereabouts.GONE
        else -> Whereabouts.HIDDEN
    }

    /** True when the file at the entry's id still looks like the file we recorded, so a reused id can't fool us. */
    fun isSameFile(e: TrashEntryEntity) = (trash[e.mediaKey] ?: library[e.mediaKey]) == e.bytes
}

/** A set of ledger writes that must all land together. */
data class LedgerChanges(
    val put: List<TrashEntryEntity> = emptyList(),
    val remove: List<Long> = emptyList(),
    /** Files that left the gallery: their review decision is spent. */
    val clearDecision: List<Long> = emptyList(),
    /** Files that came back: marked Keep unless the user has already decided again. */
    val keep: List<TrashEntryEntity> = emptyList(),
) {
    val isEmpty get() = put.isEmpty() && remove.isEmpty() && clearDecision.isEmpty() && keep.isEmpty()
}

/** Durable record of everything this app has sent to the trash. */
interface TrashLedger {
    suspend fun entries(): List<TrashEntryEntity>
    suspend fun apply(changes: LedgerChanges)
}

/** What the caller has to do next. */
sealed interface Step {
    /** Show Android's confirmation for these files, then report back with [DeletionFlow.answer]. */
    data class Ask(val kind: OpKind, val keys: List<Long>) : Step
    data class Done(val result: OpResult) : Step
}

/**
 * Runs trash, delete and restore operations, and keeps the ledger true to what is on the device.
 *
 * Two rules keep it safe:
 * 1. Files are written to the ledger as PENDING *before* Android is asked. The system dialog outlives this process,
 *    so if the app is killed while it is open, the next [sync] or [answer] still knows what was being deleted.
 * 2. An outcome is recorded from where the file is found, never from the user having tapped Allow or from a list we
 *    could not fully read.
 */
class DeletionFlow(
    private val ledger: TrashLedger,
    /** Null when the device could not be read; nothing is concluded from a failed read. */
    private val readDevice: suspend () -> DeviceSnapshot?,
    private val now: () -> Long = System::currentTimeMillis,
    private val chunkSize: Int = 500,
) {
    private class Op(val kind: OpKind, val batchId: Long, val chunks: ArrayDeque<List<TrashEntryEntity>>) {
        var current: List<TrashEntryEntity> = emptyList()
        var items = 0
        var bytes = 0L
        var failed = 0
    }

    private val mutex = Mutex()
    private var op: Op? = null

    /** Moves [items] to the system trash, or deletes them outright when [forever] is set. */
    suspend fun delete(items: List<MediaItem>, forever: Boolean): Step? = mutex.withLock {
        if (op != null || items.isEmpty()) return@withLock null
        val batch = now()
        begin(
            if (forever) OpKind.PERMANENT else OpKind.TRASH, batch,
            items.map { TrashEntryEntity(it.key, batch, batch, it.size, TrashStatus.PENDING.code, it.name, it.dateMillis) },
        )
    }

    /** Permanently deletes what this app put in the trash: one batch, or everything when [batchId] is null. */
    suspend fun free(batchId: Long? = null): Step? = mutex.withLock {
        if (op != null) return@withLock null
        val device = readDevice()
        if (device != null) reconcile(device)
        val rows = ledger.entries().filter { it.status == TrashStatus.IN_TRASH.code && (batchId == null || it.batchId == batchId) }
        if (rows.isEmpty()) return@withLock null
        // Deleting can't be undone, so only files we can see in the trash right now are ever included.
        val (inTrash, unsure) = rows.partition { device != null && device.locate(it.mediaKey) == Whereabouts.TRASH && device.isSameFile(it) }
        begin(OpKind.FREE_TRASH, batchId ?: 0, inTrash, alreadyFailed = unsure.size)
    }

    suspend fun restore(keys: Collection<Long>): Step? = mutex.withLock {
        if (op != null) return@withLock null
        val wanted = keys.toSet()
        val rows = ledger.entries().filter { it.mediaKey in wanted && it.status == TrashStatus.IN_TRASH.code }
        if (rows.isEmpty()) null else begin(OpKind.RESTORE, 0, rows)
    }

    /** The outcome of Android's dialog. Also works when the operation was started by a process that has since died. */
    suspend fun answer(ok: Boolean): Step? = mutex.withLock {
        val device = readDevice()
        val o = op ?: return@withLock device?.let { recover(it, answered = true) }?.let { Step.Done(it) }
        if (device != null) settle(o, ok, device) else if (ok) o.failed += o.current.size
        if (ok) next(o, device) else finish(o, device, cancelled = true)
    }

    /** Android refused to build a request for the current files. They are untouched; carry on with the rest. */
    suspend fun requestFailed(): Step? = mutex.withLock {
        val o = op ?: return@withLock null
        forgetPending(o)
        o.failed += o.current.size
        next(o, null)
    }

    /**
     * Brings the ledger in line with the device. Returns a result when this finished off an operation that an earlier
     * process started but never got to record.
     */
    suspend fun sync(): OpResult? = mutex.withLock {
        if (op != null) return@withLock null
        val device = readDevice() ?: return@withLock null
        val recovered = recover(device, answered = false)
        reconcile(device)
        recovered
    }

    // ----- one operation ----------------------------------------------------------------------

    private suspend fun begin(kind: OpKind, batchId: Long, rows: List<TrashEntryEntity>, alreadyFailed: Int = 0): Step {
        val o = Op(kind, batchId, ArrayDeque(rows.chunked(chunkSize)))
        o.failed = alreadyFailed
        op = o
        return next(o, null)
    }

    private suspend fun next(o: Op, device: DeviceSnapshot?): Step {
        val rows = o.chunks.removeFirstOrNull() ?: return finish(o, device, cancelled = false)
        o.current = rows
        if (o.kind == OpKind.TRASH || o.kind == OpKind.PERMANENT) ledger.apply(LedgerChanges(put = rows))
        return Step.Ask(o.kind, rows.map { it.mediaKey })
    }

    private suspend fun finish(o: Op, device: DeviceSnapshot?, cancelled: Boolean): Step {
        op = null
        if (device != null) reconcile(device)
        return Step.Done(OpResult(o.kind, o.items, o.bytes, o.failed, cancelled, o.batchId))
    }

    private suspend fun forgetPending(o: Op) {
        if (o.kind == OpKind.TRASH || o.kind == OpKind.PERMANENT) ledger.apply(LedgerChanges(remove = o.current.map { it.mediaKey }))
    }

    /** Records what really happened to the files Android was just asked about. */
    private suspend fun settle(o: Op, ok: Boolean, device: DeviceSnapshot) {
        val t = now()
        val put = ArrayList<TrashEntryEntity>()
        val remove = ArrayList<Long>()
        val clear = ArrayList<Long>()
        val keep = ArrayList<TrashEntryEntity>()
        for (e in o.current) {
            val at = device.locate(e.mediaKey)
            val left = at == Whereabouts.GONE || at == Whereabouts.HIDDEN
            val done = when (o.kind) {
                OpKind.TRASH -> {
                    val moved = at == Whereabouts.TRASH || (ok && left)
                    if (moved) { put += e.copy(status = TrashStatus.IN_TRASH.code, trashedAt = t); clear += e.mediaKey } else remove += e.mediaKey
                    moved
                }
                OpKind.PERMANENT -> {
                    when {
                        ok && left -> { put += e.copy(status = TrashStatus.FREED.code, trashedAt = t, resolvedAt = t); clear += e.mediaKey }
                        at == Whereabouts.TRASH -> { put += e.copy(status = TrashStatus.IN_TRASH.code, trashedAt = t); clear += e.mediaKey }
                        else -> remove += e.mediaKey
                    }
                    ok && left
                }
                OpKind.FREE_TRASH -> {
                    val freed = at == Whereabouts.GONE || (ok && at == Whereabouts.HIDDEN)
                    if (freed) put += e.copy(status = TrashStatus.FREED.code, resolvedAt = t)
                    freed
                }
                OpKind.RESTORE -> {
                    val back = at == Whereabouts.LIBRARY || (ok && at == Whereabouts.HIDDEN)
                    if (back) { put += e.copy(status = TrashStatus.RESTORED.code, resolvedAt = t); keep += e }
                    back
                }
            }
            if (done) { o.items++; o.bytes += e.bytes } else if (ok) o.failed++
        }
        ledger.apply(LedgerChanges(put, remove, clear, keep))
    }

    // ----- catching up ------------------------------------------------------------------------

    /**
     * Settles entries left PENDING by a process that died. [answered] means Android's dialog has definitely closed;
     * without that, a file still in the gallery may just be waiting for the user to tap Allow.
     */
    private suspend fun recover(device: DeviceSnapshot, answered: Boolean): OpResult? {
        val pending = ledger.entries().filter { it.status == TrashStatus.PENDING.code }
        if (pending.isEmpty()) return null
        val t = now()
        val put = ArrayList<TrashEntryEntity>()
        val remove = ArrayList<Long>()
        for (e in pending) when (device.locate(e.mediaKey)) {
            Whereabouts.TRASH -> put += e.copy(status = TrashStatus.IN_TRASH.code)
            Whereabouts.GONE -> put += e.copy(status = TrashStatus.FREED.code, resolvedAt = t)
            Whereabouts.LIBRARY -> if (answered || t - e.trashedAt > STALE_MS) remove += e.mediaKey
            Whereabouts.HIDDEN -> Unit
        }
        ledger.apply(LedgerChanges(put = put, remove = remove, clearDecision = put.map { it.mediaKey }))
        val batch = put.maxOfOrNull { it.batchId } ?: return null
        val rows = put.filter { it.batchId == batch }
        val kind = if (rows.any { it.status == TrashStatus.IN_TRASH.code }) OpKind.TRASH else OpKind.PERMANENT
        return OpResult(kind, rows.size, rows.sumOf { it.bytes }, failed = 0, cancelled = false, batchId = batch)
    }

    /** Picks up changes made outside the app: files restored, purged or emptied from the trash by something else. */
    private suspend fun reconcile(device: DeviceSnapshot) {
        val t = now()
        val put = ArrayList<TrashEntryEntity>()
        val keep = ArrayList<TrashEntryEntity>()
        for (e in ledger.entries()) {
            val at = device.locate(e.mediaKey)
            when (e.status) {
                TrashStatus.IN_TRASH.code -> when (at) {
                    Whereabouts.LIBRARY -> { put += e.copy(status = TrashStatus.RESTORED.code, resolvedAt = t); keep += e }
                    Whereabouts.GONE -> put += e.copy(status = TrashStatus.FREED.code, resolvedAt = t)
                    Whereabouts.TRASH, Whereabouts.HIDDEN -> Unit
                }
                // "Freed" is a conclusion, so it is re-checked: a file that turns up again was never freed.
                TrashStatus.FREED.code -> if (device.isSameFile(e)) when (at) {
                    Whereabouts.LIBRARY -> { put += e.copy(status = TrashStatus.RESTORED.code, resolvedAt = t); keep += e }
                    Whereabouts.TRASH -> put += e.copy(status = TrashStatus.IN_TRASH.code, resolvedAt = 0)
                    Whereabouts.GONE, Whereabouts.HIDDEN -> Unit
                }
            }
        }
        val changes = LedgerChanges(put = put, keep = keep)
        if (!changes.isEmpty) ledger.apply(changes)
    }

    private companion object {
        /** No confirmation dialog stays open this long, so a file still in the gallery was never deleted. */
        val STALE_MS = TimeUnit.HOURS.toMillis(1)
    }
}
