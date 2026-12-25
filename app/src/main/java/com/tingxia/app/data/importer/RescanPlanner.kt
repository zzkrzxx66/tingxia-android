package com.tingxia.app.data.importer

import com.tingxia.app.data.model.Chapter

/**
 * Builds a deterministic rescan plan from matcher output.
 */
object RescanPlanner {
    sealed interface ChapterChange {
        data class Unchanged(val chapter: Chapter, val scanned: ScannedChapter) : ChapterChange
        data class Renamed(val chapter: Chapter, val scanned: ScannedChapter, val score: Int, val reason: String) : ChapterChange
        data class Added(val scanned: ScannedChapter) : ChapterChange
        data class Removed(val chapter: Chapter) : ChapterChange
        data class WeakMatch(val chapter: Chapter, val scanned: ScannedChapter, val score: Int, val reason: String) : ChapterChange
        data class Ambiguous(
            val scanned: ScannedChapter,
            val candidates: List<ChapterMatcher.Score>,
        ) : ChapterChange
    }

    data class Plan(
        val bookId: Long,
        val changes: List<ChapterChange>,
        val autoMatches: Map<Long, ScannedChapter>,
        val weakMatches: Map<Long, ScannedChapter>,
        val added: List<ScannedChapter>,
        val removed: List<Chapter>,
        val ambiguous: List<ChapterMatcher.AmbiguousPair>,
        val finalChaptersPreview: List<ScannedChapter>,
    ) {
        val addedCount get() = added.size
        val removedCount get() = removed.size
        val renamedCount get() = changes.count { it is ChapterChange.Renamed || it is ChapterChange.WeakMatch }
        val ambiguousCount get() = ambiguous.size
        val unchangedCount get() = changes.count { it is ChapterChange.Unchanged }
        val hasUserDecisions get() = weakMatches.isNotEmpty() || ambiguous.isNotEmpty()
    }

    fun plan(
        bookId: Long,
        existing: List<Chapter>,
        scanned: List<ScannedChapter>,
        acceptedWeak: Map<Long, ScannedChapter> = emptyMap(),
        acceptedAmbiguous: Map<String, Long> = emptyMap(), // scanned.uri -> oldChapterId
        rejectedWeak: Set<Long> = emptySet(),
        rejectedAmbiguous: Set<String> = emptySet(),
    ): Plan {
        val base = ChapterMatcher.match(existing, scanned)
        // Apply user-accepted weak/ambiguous into strong set.
        val strong = base.matches.toMutableMap()
        val weak = base.weakMatches.toMutableMap()
        val removedIds = base.removed.map { it.id }.toMutableSet()
        val added = base.added.toMutableList()
        val ambiguousLeft = base.ambiguous.toMutableList()
        val claimedScannedKeys = strong.values.mapTo(mutableSetOf()) { ChapterIdentity.scannedKey(it) }

        acceptedWeak.forEach { (oldId, sc) ->
            val expected = base.weakMatches[oldId]
                ?: throw IllegalArgumentException("章节 $oldId 不在弱匹配候选中")
            val expectedKey = ChapterIdentity.scannedKey(expected)
            val scKey = ChapterIdentity.scannedKey(sc)
            require(scKey == expectedKey) { "弱匹配确认文件与扫描候选不一致" }
            require(oldId !in rejectedWeak) { "同一弱匹配章节不能同时接受与拒绝" }
            require(claimedScannedKeys.add(scKey)) { "同一新文件不能被多个旧章节认领" }
            strong[oldId] = expected
            weak.remove(oldId)
            added.removeAll { ChapterIdentity.scannedKey(it) == scKey }
            removedIds.remove(oldId)
        }
        rejectedWeak.forEach { oldId ->
            val weakScanned = weak.remove(oldId)
            if (weakScanned != null) {
                val key = ChapterIdentity.scannedKey(weakScanned)
                if (key !in claimedScannedKeys && added.none { ChapterIdentity.scannedKey(it) == key }) {
                    added += weakScanned
                }
                removedIds.add(oldId)
            }
        }

        val iter = ambiguousLeft.iterator()
        val claimedOldIds = strong.keys.toMutableSet()
        while (iter.hasNext()) {
            val amb = iter.next()
            val key = ChapterIdentity.scannedKey(amb.scanned)
            val chosenOldId = acceptedAmbiguous[key] ?: acceptedAmbiguous[amb.scanned.uri]
            if (chosenOldId != null) {
                require(amb.candidates.any { it.oldChapter.id == chosenOldId }) { "所选章节不在歧义候选中" }
                require(claimedOldIds.add(chosenOldId)) { "同一旧章节不能匹配多个新文件" }
                require(claimedScannedKeys.add(key)) { "同一新文件不能被多个旧章节认领" }
                strong[chosenOldId] = amb.scanned
                val displacedWeak = weak.remove(chosenOldId)
                if (displacedWeak != null) {
                    val displacedKey = ChapterIdentity.scannedKey(displacedWeak)
                    val stillWeakClaimed = weak.values.any { ChapterIdentity.scannedKey(it) == displacedKey }
                    if (displacedKey !in claimedScannedKeys && !stillWeakClaimed &&
                        added.none { ChapterIdentity.scannedKey(it) == displacedKey }
                    ) {
                        added += displacedWeak
                    }
                }
                removedIds.remove(chosenOldId)
                added.removeAll { ChapterIdentity.scannedKey(it) == key }
                iter.remove()
            } else if (key in rejectedAmbiguous || amb.scanned.uri in rejectedAmbiguous) {
                if (key !in claimedScannedKeys && added.none { ChapterIdentity.scannedKey(it) == key }) {
                    added += amb.scanned
                }
                iter.remove()
            }
        }

        val removed = existing.filter { it.id in removedIds && it.id !in strong.keys && it.id !in weak.keys }
        val finalRemovedIds = removed.mapTo(HashSet(removed.size)) { it.id }
        val changes = mutableListOf<ChapterChange>()

        existing.forEach { old ->
            val sc = strong[old.id]
            if (sc != null) {
                val sameUri = old.uri == sc.uri
                val samePath = ChapterIdentity.normalizeRelativePath(old.relativePath.ifBlank { old.fileName }) ==
                    ChapterIdentity.normalizeRelativePath(sc.relativePath)
                val sameClip = old.clipStartMs == sc.clipStartMs && old.clipEndMs == sc.clipEndMs
                if (sameUri && samePath && sameClip) {
                    changes += ChapterChange.Unchanged(old, sc)
                } else {
                    val s = ChapterMatcher.score(old, sc, existing, scanned)
                    changes += ChapterChange.Renamed(old, sc, s?.score ?: 0, s?.reason ?: "matched")
                }
            } else if (weak.containsKey(old.id)) {
                val scw = weak.getValue(old.id)
                val s = ChapterMatcher.score(old, scw, existing, scanned)
                changes += ChapterChange.WeakMatch(old, scw, s?.score ?: 45, s?.reason ?: "weak")
            } else if (old.id in finalRemovedIds) {
                changes += ChapterChange.Removed(old)
            }
        }
        added.forEach { changes += ChapterChange.Added(it) }
        ambiguousLeft.forEach { changes += ChapterChange.Ambiguous(it.scanned, it.candidates) }

        // Preview final order = scanned natural order (source of truth for files on disk).
        return Plan(
            bookId = bookId,
            changes = changes,
            autoMatches = strong.toMap(),
            weakMatches = weak.toMap(),
            added = added.toList(),
            removed = removed,
            ambiguous = ambiguousLeft.toList(),
            finalChaptersPreview = scanned,
        )
    }

    /**
     * Choose replacement chapter index when current chapter is removed.
     * Prefer next higher old index among survivors; else previous.
     */
    fun chooseReplacementChapterId(
        oldChapters: List<Chapter>,
        removedIds: Set<Long>,
        currentChapterId: Long?,
        survivingOldIdToNewIndex: Map<Long, Int>,
        addedInOrder: List<ScannedChapter>,
        newChapterIdsInFinalOrder: List<Long>,
    ): Long? {
        if (currentChapterId == null) return newChapterIdsInFinalOrder.firstOrNull()
        if (currentChapterId !in removedIds) {
            // still present
            return currentChapterId
        }
        val old = oldChapters.firstOrNull { it.id == currentChapterId } ?: return newChapterIdsInFinalOrder.firstOrNull()
        // find nearest surviving old chapter by index
        val survivors = oldChapters
            .filter { it.id !in removedIds }
            .sortedBy { it.index }
        val next = survivors.firstOrNull { it.index > old.index }
        val prev = survivors.lastOrNull { it.index < old.index }
        return next?.id ?: prev?.id ?: newChapterIdsInFinalOrder.firstOrNull()
    }
}
