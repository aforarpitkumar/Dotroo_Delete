package com.dotroo.delete

import com.dotroo.delete.data.DecisionKind
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.MediaType
import com.dotroo.delete.data.Settings
import com.dotroo.delete.data.TrashEntryEntity
import com.dotroo.delete.data.TrashStatus
import com.dotroo.delete.domain.DeletionFlow
import com.dotroo.delete.domain.DeviceSnapshot
import com.dotroo.delete.domain.LedgerChanges
import com.dotroo.delete.domain.OpKind
import com.dotroo.delete.domain.OpResult
import com.dotroo.delete.domain.Step
import com.dotroo.delete.domain.TrashLedger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the real deletion logic against a pretend phone: a gallery, a system trash, and a database that survives. */
class DeletionFlowTest {
    private val gallery = LinkedHashMap<Long, Long>()
    private val trash = LinkedHashMap<Long, Long>()
    private var readable = true
    private var seesAll = true
    private var clock = 1_000_000L

    private val rows = LinkedHashMap<Long, TrashEntryEntity>()
    private val decisions = HashMap<Long, DecisionKind>()
    private val ledger = object : TrashLedger {
        override suspend fun entries() = rows.values.toList()
        override suspend fun apply(changes: LedgerChanges) {
            changes.put.forEach { rows[it.mediaKey] = it }
            changes.remove.forEach { rows.remove(it) }
            changes.clearDecision.forEach { decisions.remove(it) }
            changes.keep.forEach { decisions.putIfAbsent(it.mediaKey, DecisionKind.KEEP) }
        }
    }

    private var flow = newProcess()
    private fun newProcess(chunk: Int = 500) = DeletionFlow(
        ledger,
        { if (readable) DeviceSnapshot(HashMap(gallery), HashMap(trash), seesAll, seesAll) else null },
        { clock++ }, chunk,
    )

    private fun photo(id: Long, size: Long = 100 + id): MediaItem {
        gallery[id] = size
        decisions[id] = DecisionKind.STAGED
        return MediaItem(id, MediaType.IMAGE, "IMG_$id.jpg", size, 0, 1, 1, 0, "image/jpeg", "DCIM/", "Camera", false)
    }

    /** What Android does when the user taps Allow. */
    private fun allow(ask: Step.Ask) = ask.keys.forEach { k ->
        when (ask.kind) {
            OpKind.TRASH -> gallery.remove(k)?.let { trash[k] = it }
            OpKind.RESTORE -> trash.remove(k)?.let { gallery[k] = it }
            OpKind.PERMANENT, OpKind.FREE_TRASH -> { gallery.remove(k); trash.remove(k) }
        }
    }

    private fun complete(start: suspend () -> Step?): OpResult = runBlocking {
        var step = start()
        while (step is Step.Ask) { allow(step); step = flow.answer(true) }
        (step as Step.Done).result
    }

    private fun trashNow(vararg ids: Long) = complete { flow.delete(ids.map { photo(it) }, forever = false) }
    private fun status(id: Long) = rows[id]?.let { TrashStatus.from(it.status) }

    // ----- 1. the app dies while Android's dialog is open -------------------------------------

    @Test fun killedDuringDialogThenAllowed_photosAreStillTracked() = runBlocking {
        val ask = flow.delete(listOf(photo(1), photo(2)), forever = false) as Step.Ask
        flow = newProcess()
        allow(ask)
        val result = (flow.answer(true) as Step.Done).result
        assertEquals(OpKind.TRASH, result.kind)
        assertEquals(2, result.items)
        assertEquals(203L, result.bytes)
        assertEquals(TrashStatus.IN_TRASH, status(1))
        assertEquals(TrashStatus.IN_TRASH, status(2))
        assertTrue("no longer waiting in Review", decisions.isEmpty())
        assertEquals("and they can be restored", 2, complete { flow.restore(listOf(1L, 2L)) }.items)
        assertEquals(setOf(1L, 2L), gallery.keys)
    }

    @Test fun killedDuringDialogAndAnswerNeverArrives_nextLaunchFindsThem() = runBlocking {
        val ask = flow.delete(listOf(photo(1)), forever = false) as Step.Ask
        allow(ask)
        flow = newProcess()
        assertEquals(1, flow.sync()!!.items)
        assertEquals(TrashStatus.IN_TRASH, status(1))
        assertNull("reported once only", flow.sync())
    }

    @Test fun relaunchWhileDialogIsStillOpen_doesNotForgetThePhotos() = runBlocking {
        val ask = flow.delete(listOf(photo(1)), forever = false) as Step.Ask
        flow = newProcess()
        assertNull(flow.sync())
        assertEquals(TrashStatus.PENDING, status(1))
        allow(ask)
        assertEquals(1, (flow.answer(true) as Step.Done).result.items)
        assertEquals(TrashStatus.IN_TRASH, status(1))
    }

    @Test fun killedDuringDialogThenDenied_photosStayStaged() = runBlocking {
        flow.delete(listOf(photo(1)), forever = false)
        flow = newProcess()
        assertNull(flow.answer(false))
        assertNull(status(1))
        assertEquals(DecisionKind.STAGED, decisions[1])
    }

    @Test fun abandonedDialog_isForgottenAfterAWhile() = runBlocking {
        flow.delete(listOf(photo(1)), forever = false)
        flow = newProcess()
        clock += 2 * 60 * 60 * 1000L
        flow.sync()
        assertNull("another app trashing it later must not look like ours", status(1))
        assertEquals(DecisionKind.STAGED, decisions[1])
    }

    @Test fun killedDuringPermanentDelete_isRecordedAsFreed() = runBlocking {
        val ask = flow.delete(listOf(photo(1)), forever = true) as Step.Ask
        allow(ask)
        flow = newProcess()
        assertEquals(OpKind.PERMANENT, (flow.answer(true) as Step.Done).result.kind)
        assertEquals(TrashStatus.FREED, status(1))
    }

    // ----- 2. labels match where the photo really is ------------------------------------------

    @Test fun restoredOutsideTheApp_isRestoredNotFreed() = runBlocking {
        trashNow(1, 2)
        gallery[1] = trash.remove(1)!!
        flow = newProcess()
        flow.sync()
        assertEquals(TrashStatus.RESTORED, status(1))
        assertEquals(DecisionKind.KEEP, decisions[1])
        assertEquals(TrashStatus.IN_TRASH, status(2))
    }

    @Test fun unreadableDevice_changesNothing() = runBlocking {
        trashNow(1)
        readable = false
        flow.sync()
        assertEquals(TrashStatus.IN_TRASH, status(1))
    }

    @Test fun limitedPhotoAccess_isNotMistakenForFreed() = runBlocking {
        trashNow(1)
        val hidden = trash.remove(1)!!
        seesAll = false
        flow.sync()
        assertEquals(TrashStatus.IN_TRASH, status(1))
        trash[1] = hidden; seesAll = true
        flow.sync()
        assertEquals(TrashStatus.IN_TRASH, status(1))
    }

    @Test fun photoWronglyMarkedFreedByAnOlderVersion_isCorrected() = runBlocking {
        trashNow(1, 2)
        rows.replaceAll { _, e -> e.copy(status = TrashStatus.FREED.code) }
        gallery[1] = trash.remove(1)!!
        flow.sync()
        assertEquals(TrashStatus.RESTORED, status(1))
        assertEquals(TrashStatus.IN_TRASH, status(2))
    }

    @Test fun differentFileWithAReusedId_staysFreed() = runBlocking {
        complete { flow.delete(listOf(photo(1)), forever = true) }
        gallery[1] = 999_999
        flow.sync()
        assertEquals(TrashStatus.FREED, status(1))
    }

    @Test fun emptiedOutsideTheApp_isFreed() = runBlocking {
        trashNow(1)
        trash.clear()
        flow.sync()
        assertEquals(TrashStatus.FREED, status(1))
    }

    @Test fun restoringNeverOverwritesANewerDecision() = runBlocking {
        trashNow(1)
        gallery[1] = trash.remove(1)!!
        decisions[1] = DecisionKind.STAGED
        flow.sync()
        assertEquals(DecisionKind.STAGED, decisions[1])
    }

    // ----- 3. "Delete forever" belongs to Advanced --------------------------------------------

    @Test fun deleteForeverOnlyAppliesInAdvanced() {
        assertFalse(Settings(advancedMode = false, permanentDelete = true).deletesForever)
        assertTrue(Settings(advancedMode = true, permanentDelete = true).deletesForever)
        assertFalse(Settings(advancedMode = true, permanentDelete = false).deletesForever)
    }

    // ----- 4. freeing space only touches what was asked for ------------------------------------

    @Test fun freeingOneBatch_leavesOlderBatchesInTrash() {
        trashNow(1, 2)
        val latest = trashNow(3)
        val freed = complete { flow.free(latest.batchId) }
        assertEquals(1, freed.items)
        assertEquals(setOf(1L, 2L), trash.keys)
        assertEquals(TrashStatus.IN_TRASH, status(1))
        assertEquals(TrashStatus.FREED, status(3))
    }

    @Test fun freeingEverything_stillWorksFromTheTrashScreen() {
        trashNow(1, 2); trashNow(3)
        assertEquals(3, complete { flow.free() }.items)
        assertTrue(trash.isEmpty())
    }

    @Test fun freeing_neverIncludesAPhotoThatIsBackInTheGallery() = runBlocking {
        val batch = trashNow(1, 2).batchId
        gallery[1] = trash.remove(1)!!
        assertEquals(listOf(2L), (flow.free(batch) as Step.Ask).keys)
        assertEquals(TrashStatus.RESTORED, status(1))
    }

    @Test fun freeing_whenTheTrashCannotBeRead_asksForNothing() = runBlocking {
        trashNow(1)
        readable = false
        val r = (flow.free() as Step.Done).result
        assertEquals(0, r.items)
        assertEquals(1, r.failed)
        assertEquals(setOf(1L), trash.keys)
    }

    @Test fun freeingThatAndroidDidNotCarryOut_isNotCountedAsFreed() = runBlocking {
        trashNow(1)
        flow.free()
        val r = (flow.answer(true) as Step.Done).result // tapped Allow, but the file is still there
        assertEquals(0, r.items)
        assertEquals(1, r.failed)
        assertEquals(TrashStatus.IN_TRASH, status(1))
    }

    // ----- everyday paths ---------------------------------------------------------------------

    @Test fun cancelling_changesNothing() = runBlocking {
        flow.delete(listOf(photo(1)), forever = false)
        val r = (flow.answer(false) as Step.Done).result
        assertTrue(r.cancelled)
        assertEquals(0, r.items)
        assertNull(status(1))
        assertEquals(DecisionKind.STAGED, decisions[1])
    }

    @Test fun cancellingTheSecondChunk_keepsTheFirst() = runBlocking {
        flow = newProcess(chunk = 2)
        val first = flow.delete((1L..3L).map { photo(it) }, forever = false) as Step.Ask
        allow(first)
        assertEquals(listOf(3L), (flow.answer(true) as Step.Ask).keys)
        val r = (flow.answer(false) as Step.Done).result
        assertEquals(2, r.items)
        assertTrue(r.cancelled)
        assertEquals(DecisionKind.STAGED, decisions[3])
        assertNull(status(3))
    }

    @Test fun oneBadRequest_doesNotAbandonTheRest() = runBlocking {
        flow = newProcess(chunk = 1)
        flow.delete(listOf(photo(1), photo(2)), forever = false)
        val second = flow.requestFailed() as Step.Ask
        allow(second)
        val r = (flow.answer(true) as Step.Done).result
        assertEquals(1, r.items)
        assertEquals(1, r.failed)
        assertNull(status(1))
        assertEquals(TrashStatus.IN_TRASH, status(2))
    }

    @Test fun aSecondOperationCannotStartWhileOneIsWaiting() = runBlocking {
        flow.delete(listOf(photo(1)), forever = false)
        assertNull(flow.delete(listOf(photo(2)), forever = true))
        assertNull(flow.free())
        assertNull("and a sync leaves it alone", flow.sync())
        assertEquals(TrashStatus.PENDING, status(1))
    }
}
