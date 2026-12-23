package com.dotroo.delete

import com.dotroo.delete.data.DecisionEntity
import com.dotroo.delete.data.DecisionKind
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.MediaType
import com.dotroo.delete.data.Settings
import com.dotroo.delete.data.StorageInfo
import com.dotroo.delete.domain.Queues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuesTest {
    private fun item(
        id: Long, size: Long = 1_000_000, date: Long = 1_700_000_000_000, type: MediaType = MediaType.IMAGE,
        path: String = "DCIM/Camera/", name: String = "IMG_$id.jpg", fav: Boolean = false,
    ) = MediaItem(id, type, name, size, date, 4000, 3000, 0, "image/jpeg", path, path.trimEnd('/').substringAfterLast('/'), fav)

    private fun decision(item: MediaItem, kind: DecisionKind) = DecisionEntity(item.key, kind.code, 0, 0, item.size)

    @Test fun imageAndVideoKeysNeverCollide() {
        val img = item(5)
        val vid = item(5, type = MediaType.VIDEO)
        assertTrue(img.key != vid.key)
    }

    @Test fun reviewedItemsAreExcludedAndMaybeComesLast() {
        val a = item(1, date = 1); val b = item(2, date = 2); val c = item(3, date = 3); val d = item(4, date = 4)
        val decisions = mapOf(a.key to decision(a, DecisionKind.KEEP), b.key to decision(b, DecisionKind.MAYBE), c.key to decision(c, DecisionKind.STAGED))
        val q = Queues.build(Queues.ALL, listOf(a, b, c, d), decisions, Settings(), emptyList())
        assertEquals(listOf(d.key, b.key), q.items.map { it.key })
    }

    @Test fun favouritesAreHiddenUnlessEnabled() {
        val fav = item(1, fav = true); val plain = item(2)
        val hidden = Queues.build(Queues.ALL, listOf(fav, plain), emptyMap(), Settings(), emptyList())
        assertEquals(listOf(plain.key), hidden.items.map { it.key })
        val shown = Queues.build(Queues.ALL, listOf(fav, plain), emptyMap(), Settings(includeFavorites = true), emptyList())
        assertEquals(2, shown.items.size)
    }

    @Test fun bigVideosAreSortedLargestFirstAndRespectThreshold() {
        val small = item(1, size = 10_000_000, type = MediaType.VIDEO)
        val big = item(2, size = 300_000_000, type = MediaType.VIDEO)
        val mid = item(3, size = 80_000_000, type = MediaType.VIDEO)
        val photo = item(4, size = 900_000_000)
        val q = Queues.build(Queues.BIG_VIDEOS, listOf(small, big, mid, photo), emptyMap(), Settings(bigVideoMb = 50), emptyList())
        assertEquals(listOf(big.key, mid.key), q.items.map { it.key })
    }

    @Test fun screenshotsAndChatMediaAreClassifiedByPath() {
        val shot = item(1, path = "Pictures/Screenshots/", name = "Screenshot_1.png")
        val wa = item(2, path = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/")
        val dl = item(3, path = "Download/")
        val cam = item(4)
        val all = listOf(shot, wa, dl, cam)
        assertEquals(listOf(shot.key), Queues.build(Queues.SCREENSHOTS, all, emptyMap(), Settings(), emptyList()).items.map { it.key })
        assertEquals(listOf(wa.key), Queues.build(Queues.WHATSAPP, all, emptyMap(), Settings(), emptyList()).items.map { it.key })
        assertEquals(listOf(dl.key), Queues.build(Queues.DOWNLOADS, all, emptyMap(), Settings(), emptyList()).items.map { it.key })
    }

    @Test fun randomQueueIsCappedAt25() {
        val many = (1L..100L).map { item(it) }
        assertEquals(25, Queues.build(Queues.RANDOM, many, emptyMap(), Settings(), emptyList()).items.size)
    }

    @Test fun healthScoreFallsAsStorageFillsAndClutterGrows() {
        val roomy = StorageInfo(128_000_000_000, 100_000_000_000)
        val full = StorageInfo(128_000_000_000, 6_000_000_000)
        assertEquals(100, Queues.healthScore(roomy, 0))
        assertTrue(Queues.healthScore(full, 0) < Queues.healthScore(roomy, 0))
        assertTrue(Queues.healthScore(full, 20_000_000_000) < Queues.healthScore(full, 0))
        assertTrue(Queues.healthScore(full, 500_000_000_000) in 0..100)
    }

    @Test fun homeCountsOnlyUnreviewedItems() {
        val a = item(1, path = "Pictures/Screenshots/", name = "Screenshot_a.png"); val b = item(2, path = "Pictures/Screenshots/", name = "Screenshot_b.png")
        val decisions = mapOf(a.key to decision(a, DecisionKind.KEEP))
        val home = Queues.computeHome(listOf(a, b), decisions, Settings(), StorageInfo(100, 50), emptyList())
        val shots = home.breakdown.first { it.id == Queues.SCREENSHOTS }
        assertEquals(1, shots.count)
        assertEquals(2, shots.total)
        assertFalse(home.recommended == null)
    }
}
