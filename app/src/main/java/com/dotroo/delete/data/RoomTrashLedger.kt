package com.dotroo.delete.data

import androidx.room.withTransaction
import com.dotroo.delete.domain.LedgerChanges
import com.dotroo.delete.domain.TrashLedger

/** Stores the trash ledger in Room. Every set of changes is one transaction, so a crash can't leave half of it. */
class RoomTrashLedger(private val db: AppDatabase) : TrashLedger {
    override suspend fun entries(): List<TrashEntryEntity> = db.trash().getAll()

    override suspend fun apply(changes: LedgerChanges) {
        if (changes.isEmpty) return
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.trash().upsertAll(changes.put)
            // Older Android versions allow at most 999 values in one statement.
            changes.remove.chunked(MAX_ARGS).forEach { db.trash().deleteMany(it) }
            changes.clearDecision.chunked(MAX_ARGS).forEach { db.decisions().deleteMany(it) }
            db.decisions().insertMissing(changes.keep.map { DecisionEntity(it.mediaKey, DecisionKind.KEEP.code, now, 0, it.bytes) })
        }
    }

    private companion object {
        const val MAX_ARGS = 500
    }
}
