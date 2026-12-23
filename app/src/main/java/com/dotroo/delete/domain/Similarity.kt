package com.dotroo.delete.domain

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import com.dotroo.delete.data.HashDao
import com.dotroo.delete.data.MediaHashEntity
import com.dotroo.delete.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class SimilarGroup(val items: List<MediaItem>, val bestKey: Long)

/** On-device perceptual hashing. Thumbnails are decoded locally and only a 64-bit hash is kept. */
class SimilarityAnalyzer(private val context: Context, private val dao: HashDao) {
    private val resolver = context.contentResolver

    /** Hashes images that do not have a stored hash yet. Safe to cancel and resume. */
    suspend fun analyze(images: List<MediaItem>, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }) {
        val known = dao.getAll().mapTo(HashSet()) { it.mediaKey }
        val todo = images.filter { it.key !in known && !it.isVideo }
        if (todo.isEmpty()) return
        val gate = Semaphore(3)
        var done = 0
        for (batch in todo.chunked(120)) {
            val rows = coroutineScope {
                batch.map { item ->
                    async(Dispatchers.Default) { gate.withPermit { hashOne(item) } }
                }.awaitAll()
            }.filterNotNull()
            dao.upsertAll(rows)
            done += batch.size
            onProgress(done, todo.size)
        }
    }

    private suspend fun hashOne(item: MediaItem): MediaHashEntity? = withContext(Dispatchers.IO) {
        try {
            val bmp = resolver.loadThumbnail(item.uri, Size(96, 96), null)
            val row = computeHash(item.key, bmp)
            bmp.recycle()
            row
        } catch (_: Exception) {
            // Unreadable image: store a sentinel so it is not retried on every launch.
            MediaHashEntity(item.key, 0L, -1f)
        }
    }

    companion object {
        const val MAX_DISTANCE = 7
        private const val WINDOW_MS = 10 * 60 * 1000L
        private const val MAX_GROUP = 20

        fun computeHash(key: Long, bmp: Bitmap): MediaHashEntity {
            val small = Bitmap.createScaledBitmap(bmp, 9, 8, true)
            val g = FloatArray(72)
            val px = IntArray(72)
            small.getPixels(px, 0, 9, 0, 0, 9, 8)
            if (small !== bmp) small.recycle()
            for (i in 0 until 72) g[i] = gray(px[i])
            var hash = 0L
            var bit = 0
            for (y in 0 until 8) for (x in 0 until 8) {
                if (g[y * 9 + x] > g[y * 9 + x + 1]) hash = hash or (1L shl bit)
                bit++
            }
            return MediaHashEntity(key, hash, sharpness(bmp))
        }

        private fun gray(c: Int): Float {
            val r = (c shr 16) and 0xFF; val gr = (c shr 8) and 0xFF; val b = c and 0xFF
            return 0.299f * r + 0.587f * gr + 0.114f * b
        }

        /** Variance of a 4-neighbour Laplacian on a 48px grayscale copy: higher means sharper. */
        private fun sharpness(bmp: Bitmap): Float {
            val n = 48
            val s = Bitmap.createScaledBitmap(bmp, n, n, true)
            val px = IntArray(n * n)
            s.getPixels(px, 0, n, 0, 0, n, n)
            if (s !== bmp) s.recycle()
            val g = FloatArray(n * n) { gray(px[it]) }
            var sum = 0.0; var sumSq = 0.0; var count = 0
            for (y in 1 until n - 1) for (x in 1 until n - 1) {
                val l = g[y * n + x - 1] + g[y * n + x + 1] + g[(y - 1) * n + x] + g[(y + 1) * n + x] - 4 * g[y * n + x]
                sum += l; sumSq += l * l; count++
            }
            val mean = sum / count
            return (sumSq / count - mean * mean).toFloat()
        }

        /** Groups near-identical photos taken within minutes of each other. */
        fun group(items: List<MediaItem>, hashes: Map<Long, MediaHashEntity>): List<SimilarGroup> {
            val cand = items.filter { !it.isVideo && (hashes[it.key]?.sharpness ?: -1f) >= 0f }.sortedBy { it.dateMillis }
            if (cand.size < 2) return emptyList()
            val parent = IntArray(cand.size) { it }
            fun find(x: Int): Int { var a = x; while (parent[a] != a) { parent[a] = parent[parent[a]]; a = parent[a] }; return a }
            for (i in cand.indices) {
                val hi = hashes.getValue(cand[i].key).dhash
                var j = i + 1
                while (j < cand.size && cand[j].dateMillis - cand[i].dateMillis <= WINDOW_MS) {
                    val d = java.lang.Long.bitCount(hi xor hashes.getValue(cand[j].key).dhash)
                    if (d <= MAX_DISTANCE) parent[find(j)] = find(i)
                    j++
                }
            }
            return cand.indices.groupBy { find(it) }.values
                .filter { it.size in 2..MAX_GROUP }
                .map { idxs ->
                    val members = idxs.map { cand[it] }
                    SimilarGroup(members, bestOf(members, hashes))
                }
        }

        private fun bestOf(members: List<MediaItem>, hashes: Map<Long, MediaHashEntity>): Long {
            val maxSharp = members.maxOf { hashes[it.key]?.sharpness ?: 0f }.coerceAtLeast(1f)
            val maxRes = members.maxOf { it.width.toLong() * it.height }.coerceAtLeast(1L).toFloat()
            val maxSize = members.maxOf { it.size }.coerceAtLeast(1L).toFloat()
            return members.maxBy {
                0.5f * ((hashes[it.key]?.sharpness ?: 0f) / maxSharp) +
                    0.3f * (it.width.toLong() * it.height / maxRes) +
                    0.2f * (it.size / maxSize)
            }.key
        }
    }
}
