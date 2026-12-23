package com.dotroo.delete

import com.dotroo.delete.data.MediaHashEntity
import com.dotroo.delete.data.MediaItem
import com.dotroo.delete.data.MediaType
import com.dotroo.delete.domain.SimilarityAnalyzer
import com.dotroo.delete.util.formatBytes
import com.dotroo.delete.util.monthKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarityAndFormatTest {
    private fun photo(id: Long, date: Long, size: Long = 1_000_000, w: Int = 4000, h: Int = 3000) =
        MediaItem(id, MediaType.IMAGE, "p$id.jpg", size, date, w, h, 0, "image/jpeg", "DCIM/Camera/", "Camera", false)

    private fun hash(item: MediaItem, bits: Long, sharp: Float) = item.key to MediaHashEntity(item.key, bits, sharp)

    @Test fun nearIdenticalShotsTakenTogetherAreGroupedAndSharpestWins() {
        val t = 1_700_000_000_000
        val a = photo(1, t); val b = photo(2, t + 5_000); val c = photo(3, t + 9_000); val far = photo(4, t + 3_600_000)
        val hashes = mapOf(
            hash(a, 0b1111L, 80f), hash(b, 0b1110L, 300f), hash(c, 0b1100L, 120f), hash(far, 0b1111L, 100f),
        )
        val groups = SimilarityAnalyzer.group(listOf(a, b, c, far), hashes)
        assertEquals(1, groups.size)
        assertEquals(setOf(a.key, b.key, c.key), groups[0].items.map { it.key }.toSet())
        assertEquals(b.key, groups[0].bestKey)
    }

    @Test fun differentScenesStaySeparate() {
        val t = 1_700_000_000_000
        val a = photo(1, t); val b = photo(2, t + 1_000)
        val hashes = mapOf(hash(a, 0L, 100f), hash(b, -1L, 100f)) // 64 bits apart
        assertTrue(SimilarityAnalyzer.group(listOf(a, b), hashes).isEmpty())
    }

    @Test fun unreadableImagesAreSkipped() {
        val t = 1_700_000_000_000
        val a = photo(1, t); val b = photo(2, t + 1_000)
        val hashes = mapOf(hash(a, 5L, 100f), hash(b, 5L, -1f))
        assertTrue(SimilarityAnalyzer.group(listOf(a, b), hashes).isEmpty())
    }

    @Test fun bytesAreFormattedLikeAndroidSettings() {
        assertEquals("0\u00A0B", formatBytes(0))
        assertEquals("999\u00A0B", formatBytes(999))
        assertEquals("1.5\u00A0MB", formatBytes(1_500_000))
        assertEquals("412\u00A0MB", formatBytes(412_000_000))
        assertEquals("3.2\u00A0GB", formatBytes(3_200_000_000))
    }

    @Test fun monthKeysSortChronologically() {
        assertEquals("undated", monthKey(0))
        assertTrue(monthKey(1_700_000_000_000) < monthKey(1_760_000_000_000))
    }
}
