package com.tingxia.app.data.importer

import com.tingxia.app.data.model.Chapter
import java.util.Locale
import java.util.PriorityQueue

/**
 * Pure chapter matching for rescan. JVM-testable; no Android APIs.
 */
object ChapterMatcher {
    data class Score(
        val oldChapter: Chapter,
        val scanned: ScannedChapter,
        val score: Int,
        val reason: String,
    )

    data class MatchResult(
        val matches: Map<Long, ScannedChapter>, // oldChapterId -> scanned
        val weakMatches: Map<Long, ScannedChapter>,
        val ambiguous: List<AmbiguousPair>,
        val added: List<ScannedChapter>,
        val removed: List<Chapter>,
    )

    data class AmbiguousPair(
        val scanned: ScannedChapter,
        val candidates: List<Score>,
    )

    private data class ClipRange(
        val startMs: Long?,
        val endMs: Long?,
    )

    fun match(existing: List<Chapter>, scanned: List<ScannedChapter>): MatchResult {
        if (existing.isEmpty()) {
            return MatchResult(
                matches = emptyMap(),
                weakMatches = emptyMap(),
                ambiguous = emptyList(),
                added = scanned,
                removed = emptyList(),
            )
        }
        if (scanned.isEmpty()) {
            return MatchResult(
                matches = emptyMap(),
                weakMatches = emptyMap(),
                ambiguous = emptyList(),
                added = emptyList(),
                removed = existing,
            )
        }

        val strong = linkedMapOf<Long, ScannedChapter>()
        val weak = linkedMapOf<Long, ScannedChapter>()
        val ambiguous = mutableListOf<AmbiguousPair>()

        // Phase 1: O(N) exact-match stripping so large books (e.g. 2000+ chapters) avoid O(N^2) work.
        var remOld: List<Chapter> = existing
        var remNew: List<ScannedChapter> = scanned

        fun stripExact(
            level: Int,
            oldKeyOf: (Chapter) -> Any?,
            newKeyOf: (ScannedChapter) -> Any?,
        ) {
            if (remOld.isEmpty() || remNew.isEmpty()) return
            val oldUriCount = remOld.groupingBy { it.uri to it.clipRange() }.eachCount()
            val newUriCount = remNew.groupingBy { it.uri to it.clipRange() }.eachCount()
            val oldDocCount = remOld.mapNotNull { ch ->
                ch.documentId?.takeIf { it.isNotBlank() }?.let { it to ch.clipRange() }
            }.groupingBy { it }.eachCount()
            val newDocCount = remNew.mapNotNull { sc ->
                sc.documentId?.takeIf { it.isNotBlank() }?.let { it to sc.clipRange() }
            }.groupingBy { it }.eachCount()
            val oldPathCount = remOld.mapNotNull { ch ->
                ch.normPath().takeIf { it.isNotEmpty() }?.let { it to ch.clipRange() }
            }.groupingBy { it }.eachCount()
            val newPathCount = remNew.mapNotNull { sc ->
                sc.normPath().takeIf { it.isNotEmpty() }?.let { it to sc.clipRange() }
            }.groupingBy { it }.eachCount()
            val oldStableCount = remOld.mapNotNull { ch ->
                ch.stableKey?.takeIf { it.isNotBlank() }?.let { it to ch.clipRange() }
            }.groupingBy { it }.eachCount()
            val oldNsdCount = remOld.mapNotNull { it.nsdKey() }.groupingBy { it }.eachCount()

            val oldByKey = LinkedHashMap<Any, MutableList<Chapter>>(remOld.size)
            for (ch in remOld) {
                val k = oldKeyOf(ch) ?: continue
                oldByKey.getOrPut(k) { mutableListOf() }.add(ch)
            }
            val newByKey = LinkedHashMap<Any, MutableList<ScannedChapter>>(remNew.size)
            for (sc in remNew) {
                val k = newKeyOf(sc) ?: continue
                newByKey.getOrPut(k) { mutableListOf() }.add(sc)
            }

            val matchedOldIds = HashSet<Long>()
            val matchedNewKeys = HashSet<String>()

            for ((k, newList) in newByKey) {
                if (newList.size != 1) continue
                val oldList = oldByKey[k] ?: continue
                if (oldList.size != 1) continue
                val old = oldList[0]
                val neu = newList[0]
                if (old.id in matchedOldIds) continue
                val nk = newKey(neu)
                if (nk in matchedNewKeys) continue

                val newClip = neu.clipRange()
                val newUriKey = neu.uri to newClip
                val newDocKey = neu.documentId?.takeIf { it.isNotBlank() }?.let { it to newClip }
                val newPathKey = neu.normPath().takeIf { it.isNotEmpty() }?.let { it to newClip }
                val newStableKey = neu.stableKey.takeIf { it.isNotBlank() }?.let { it to newClip }
                val newNsdKey = neu.nsdKey()

                val oldClip = old.clipRange()
                val oldUriKey = old.uri to oldClip
                val oldDocKey = old.documentId?.takeIf { it.isNotBlank() }?.let { it to oldClip }
                val oldPathKey = old.normPath().takeIf { it.isNotEmpty() }?.let { it to oldClip }

                val noHigherOldForNew = when (level) {
                    1 -> true
                    2 -> (oldUriCount[newUriKey] ?: 0) == 0
                    3 -> (oldUriCount[newUriKey] ?: 0) == 0 &&
                        (newDocKey == null || (oldDocCount[newDocKey] ?: 0) == 0)
                    else -> (oldUriCount[newUriKey] ?: 0) == 0 &&
                        (newDocKey == null || (oldDocCount[newDocKey] ?: 0) == 0) &&
                        (newPathKey == null || (oldPathCount[newPathKey] ?: 0) == 0)
                }
                if (!noHigherOldForNew) continue

                val noHigherNewForOld = when (level) {
                    1 -> true
                    2 -> (newUriCount[oldUriKey] ?: 0) == 0
                    3 -> (newUriCount[oldUriKey] ?: 0) == 0 &&
                        (oldDocKey == null || (newDocCount[oldDocKey] ?: 0) == 0)
                    else -> (newUriCount[oldUriKey] ?: 0) == 0 &&
                        (oldDocKey == null || (newDocCount[oldDocKey] ?: 0) == 0) &&
                        (oldPathKey == null || (newPathCount[oldPathKey] ?: 0) == 0)
                }
                if (!noHigherNewForOld) continue

                // Verify gap >= 15 against any OTHER remaining old candidate for neu.
                val unambiguousGap = when (level) {
                    1 -> // score 100: other old must not score > 85 (docId=95, path=90)
                        (newDocKey == null || (oldDocCount[newDocKey] ?: 0) <= if (oldDocKey == newDocKey) 1 else 0) &&
                            (newPathKey == null || (oldPathCount[newPathKey] ?: 0) <= if (oldPathKey == newPathKey) 1 else 0)
                    2 -> // score 95: other old must not score > 80 (path=90, stableKey=85)
                        (newPathKey == null || (oldPathCount[newPathKey] ?: 0) <= if (oldPathKey == newPathKey) 1 else 0) &&
                            (newStableKey == null || (oldStableCount[newStableKey] ?: 0) <= if (old.stableKey == neu.stableKey && oldClip == newClip) 1 else 0)
                    3 -> // score 90: other old must not score > 75 (stableKey=85, name+size+dur=80)
                        (newStableKey == null || (oldStableCount[newStableKey] ?: 0) <= if (old.stableKey == neu.stableKey && oldClip == newClip) 1 else 0) &&
                            (newNsdKey == null || (oldNsdCount[newNsdKey] ?: 0) <= if (old.nsdKey() == newNsdKey) 1 else 0)
                    else -> // score 85: other old must not score > 70 (name+size+dur=80)
                        (newNsdKey == null || (oldNsdCount[newNsdKey] ?: 0) <= if (old.nsdKey() == newNsdKey) 1 else 0)
                }
                if (!unambiguousGap) continue

                strong[old.id] = neu
                matchedOldIds += old.id
                matchedNewKeys += nk
            }

            if (matchedOldIds.isNotEmpty()) {
                remOld = remOld.filter { it.id !in matchedOldIds }
                remNew = remNew.filter { newKey(it) !in matchedNewKeys }
            }
        }

        // Level 1: exact (uri, clip)
        stripExact(
            level = 1,
            oldKeyOf = { it.uri to it.clipRange() },
            newKeyOf = { it.uri to it.clipRange() },
        )
        // Level 2: exact (documentId, clip)
        stripExact(
            level = 2,
            oldKeyOf = { ch -> ch.documentId?.takeIf { it.isNotBlank() }?.let { it to ch.clipRange() } },
            newKeyOf = { sc -> sc.documentId?.takeIf { it.isNotBlank() }?.let { it to sc.clipRange() } },
        )
        // Level 3: exact (normalizedPath, clip)
        stripExact(
            level = 3,
            oldKeyOf = { ch -> ch.normPath().takeIf { it.isNotEmpty() }?.let { it to ch.clipRange() } },
            newKeyOf = { sc -> sc.normPath().takeIf { it.isNotEmpty() }?.let { it to sc.clipRange() } },
        )
        // Level 4: exact (stableKey, clip)
        stripExact(
            level = 4,
            oldKeyOf = { ch -> ch.stableKey?.takeIf { it.isNotBlank() }?.let { it to ch.clipRange() } },
            newKeyOf = { sc -> sc.stableKey.takeIf { it.isNotBlank() }?.let { it to sc.clipRange() } },
        )

        // Phase 2: fuzzy matching only on residual unpaired sets.
        if (remOld.isEmpty() || remNew.isEmpty()) {
            return MatchResult(
                matches = strong,
                weakMatches = weak,
                ambiguous = ambiguous,
                added = remNew,
                removed = remOld,
            )
        }

        val remainingOldIds = remOld.mapTo(linkedSetOf()) { it.id }
        val remainingNewKeys = remNew.mapTo(linkedSetOf(), ::newKey)
        val stats = MatchStats(existing, scanned)
        val allScores = remOld.flatMap { old ->
            remNew.mapNotNull { neu -> score(old, neu, stats) }
        }
        val byNew = allScores.groupBy { newKey(it.scanned) }
        val queue = PriorityQueue<Score>(
            compareByDescending<Score> { it.score }
                .thenBy { it.oldChapter.index }
                .thenBy { it.scanned.index }
                .thenBy { it.oldChapter.id },
        ).apply { addAll(allScores) }

        // Greedy best-score matching with a precomputed candidate queue.
        while (remainingOldIds.isNotEmpty() && remainingNewKeys.isNotEmpty()) {
            var pick: Score? = null
            while (queue.isNotEmpty() && pick == null) {
                val candidate = queue.remove()
                if (candidate.oldChapter.id in remainingOldIds && newKey(candidate.scanned) in remainingNewKeys) {
                    pick = candidate
                }
            }
            pick ?: break
            if (pick.score < 45) break

            // Check ambiguity among remaining for this scanned item.
            val pickedKey = newKey(pick.scanned)
            val candidatesForNew = byNew[pickedKey].orEmpty()
                .filter { it.oldChapter.id in remainingOldIds }
                .sortedWith(compareByDescending<Score> { it.score }.thenBy { it.oldChapter.index })

            val top = candidatesForNew.first()
            val second = candidatesForNew.getOrNull(1)
            val gap = top.score - (second?.score ?: 0)

            if (top.score >= 65 && gap >= 15) {
                strong[top.oldChapter.id] = top.scanned
                remainingOldIds.remove(top.oldChapter.id)
                remainingNewKeys.remove(pickedKey)
            } else if (top.score in 45..64 && gap >= 15) {
                weak[top.oldChapter.id] = top.scanned
                remainingOldIds.remove(top.oldChapter.id)
                remainingNewKeys.remove(pickedKey)
            } else if (top.score >= 45) {
                ambiguous += AmbiguousPair(pick.scanned, candidatesForNew.take(3))
                remainingNewKeys.remove(pickedKey)
            } else {
                break
            }
        }

        return MatchResult(
            matches = strong,
            weakMatches = weak,
            ambiguous = ambiguous,
            added = remNew.filter { newKey(it) in remainingNewKeys },
            removed = remOld.filter { it.id in remainingOldIds },
        )
    }

    fun score(
        old: Chapter,
        neu: ScannedChapter,
        allOld: List<Chapter>,
        allNew: List<ScannedChapter>,
    ): Score? = score(old, neu, MatchStats(allOld, allNew))

    private fun score(old: Chapter, neu: ScannedChapter, stats: MatchStats): Score? {
        // Embedded-chapter clips share uri/documentId/relativePath/fileName/fileSize across
        // all chapters in one M4B file; they must match their exact clip range.
        val hasClip = old.clipStartMs != null || old.clipEndMs != null ||
            neu.clipStartMs != null || neu.clipEndMs != null
        if (hasClip && (old.clipStartMs != neu.clipStartMs || old.clipEndMs != neu.clipEndMs)) {
            return null
        }

        if (old.uri == neu.uri) {
            return Score(old, neu, 100, if (hasClip) "uri+clip" else "uri")
        }
        if (!old.documentId.isNullOrBlank() && old.documentId == neu.documentId) {
            return Score(old, neu, 95, if (hasClip) "documentId+clip" else "documentId")
        }
        val oldPath = old.normPath()
        val newPath = neu.normPath()
        if (oldPath.isNotEmpty() && oldPath == newPath) {
            return Score(old, neu, 90, if (hasClip) "relativePath+clip" else "relativePath")
        }
        if (!old.stableKey.isNullOrBlank() && old.stableKey == neu.stableKey) {
            return Score(old, neu, 85, "stableKey")
        }

        val oldDurSec = ChapterIdentity.durationSec(old.durationMs)
        val newDurSec = ChapterIdentity.durationSec(neu.durationMs)
        val sizeOk = old.fileSize > 0L && neu.fileSize > 0L && old.fileSize == neu.fileSize
        val nameOk = old.fileName.equals(neu.fileName, ignoreCase = true)
        val durOk = oldDurSec > 0L && newDurSec > 0L && oldDurSec == newDurSec

        if (nameOk && sizeOk && durOk) {
            return Score(old, neu, 80, "name+size+duration")
        }
        if (sizeOk && durOk) {
            val unique = stats.newSizeDurationCount[neu.fileSize to newDurSec] == 1 &&
                stats.oldSizeDurationCount[old.fileSize to oldDurSec] == 1
            if (unique) return Score(old, neu, 70, "size+duration unique")
        }
        if (nameOk && sizeOk) {
            val unique = stats.newNameSizeCount[neu.fileName.lowercase(Locale.ROOT) to neu.fileSize] == 1
            if (unique) return Score(old, neu, 65, "name+size unique")
        }
        if (nameOk) {
            val oldUnique = stats.oldNameCount[old.fileName.lowercase(Locale.ROOT)] == 1
            val newUnique = stats.newNameCount[neu.fileName.lowercase(Locale.ROOT)] == 1
            if (oldUnique && newUnique) return Score(old, neu, 45, "name unique weak")
        }
        return null
    }

    private fun newKey(chapter: ScannedChapter): String = ChapterIdentity.scannedKey(chapter)

    private fun Chapter.clipRange(): ClipRange = ClipRange(clipStartMs, clipEndMs)
    private fun ScannedChapter.clipRange(): ClipRange = ClipRange(clipStartMs, clipEndMs)

    private fun Chapter.normPath(): String =
        ChapterIdentity.normalizeRelativePath(relativePath.ifBlank { fileName })

    private fun ScannedChapter.normPath(): String =
        ChapterIdentity.normalizeRelativePath(relativePath)

    private fun Chapter.nsdKey(): Pair<Triple<String, Long, Long>, ClipRange>? {
        val durSec = ChapterIdentity.durationSec(durationMs)
        if (fileSize <= 0L || durSec <= 0L) return null
        return Triple(fileName.lowercase(Locale.ROOT), fileSize, durSec) to clipRange()
    }

    private fun ScannedChapter.nsdKey(): Pair<Triple<String, Long, Long>, ClipRange>? {
        val durSec = ChapterIdentity.durationSec(durationMs)
        if (fileSize <= 0L || durSec <= 0L) return null
        return Triple(fileName.lowercase(Locale.ROOT), fileSize, durSec) to clipRange()
    }

    private class MatchStats(old: List<Chapter>, new: List<ScannedChapter>) {
        val oldNameCount = old.groupingBy { it.fileName.lowercase(Locale.ROOT) }.eachCount()
        val newNameCount = new.groupingBy { it.fileName.lowercase(Locale.ROOT) }.eachCount()
        val oldSizeDurationCount = old.groupingBy {
            it.fileSize to ChapterIdentity.durationSec(it.durationMs)
        }.eachCount()
        val newSizeDurationCount = new.groupingBy {
            it.fileSize to ChapterIdentity.durationSec(it.durationMs)
        }.eachCount()
        val newNameSizeCount = new.groupingBy { it.fileName.lowercase(Locale.ROOT) to it.fileSize }.eachCount()
    }
}
