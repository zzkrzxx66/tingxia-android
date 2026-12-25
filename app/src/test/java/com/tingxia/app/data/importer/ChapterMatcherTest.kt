package com.tingxia.app.data.importer

import com.tingxia.app.data.model.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterMatcherTest {
    private fun ch(
        id: Long,
        fileName: String,
        uri: String = "content://doc/$id",
        path: String = fileName,
        size: Long = 1000,
        duration: Long = 60_000,
        stable: String? = null,
        clipStartMs: Long? = null,
        clipEndMs: Long? = null,
    ) = Chapter(
        id = id,
        bookId = 1,
        title = fileName,
        uri = uri,
        index = id.toInt() - 1,
        durationMs = duration,
        fileName = fileName,
        relativePath = path,
        fileSize = size,
        documentId = "doc-$id",
        stableKey = stable,
        clipStartMs = clipStartMs,
        clipEndMs = clipEndMs,
    )

    private fun sc(
        fileName: String,
        uri: String,
        path: String = fileName,
        size: Long = 1000,
        duration: Long = 60_000,
        index: Int = 0,
        clipStartMs: Long? = null,
        clipEndMs: Long? = null,
        documentId: String? = null,
    ): ScannedChapter {
        val keyPath = if (clipStartMs != null) "$path#$clipStartMs" else path
        val key = ChapterIdentity.stableKey(keyPath, size, duration)
        return ScannedChapter(
            title = fileName.substringBeforeLast('.'),
            uri = uri,
            documentId = documentId,
            relativePath = path,
            fileName = fileName,
            fileSize = size,
            mimeType = "audio/mpeg",
            durationMs = duration,
            index = index,
            stableKey = key,
            clipStartMs = clipStartMs,
            clipEndMs = clipEndMs,
        )
    }

    @Test
    fun matchesByUri() {
        val old = listOf(ch(1, "a.mp3", uri = "u1"))
        val neu = listOf(sc("a.mp3", uri = "u1"))
        val r = ChapterMatcher.match(old, neu)
        assertEquals(1, r.matches.size)
        assertEquals("u1", r.matches[1]!!.uri)
        assertTrue(r.added.isEmpty())
        assertTrue(r.removed.isEmpty())
    }

    @Test
    fun matchesRenamedSameSizeDuration() {
        val old = listOf(ch(1, "old.mp3", path = "old.mp3", size = 5000, duration = 120_000))
        val neu = listOf(sc("new.mp3", uri = "u2", path = "new.mp3", size = 5000, duration = 120_000))
        val r = ChapterMatcher.match(old, neu)
        assertEquals(1, r.matches.size)
        assertTrue(r.removed.isEmpty())
        assertTrue(r.added.isEmpty())
    }

    @Test
    fun doesNotMatchDifferentSubdirSameNameWithoutSize() {
        val old = listOf(
            ch(1, "a.mp3", path = "disc1/a.mp3", size = 0, duration = 0),
            ch(2, "a.mp3", path = "disc2/a.mp3", size = 0, duration = 0),
        )
        val neu = listOf(
            sc("a.mp3", "u1", path = "disc1/a.mp3", size = 0, duration = 0, index = 0),
            sc("a.mp3", "u2", path = "disc2/a.mp3", size = 0, duration = 0, index = 1),
        )
        val r = ChapterMatcher.match(old, neu)
        // relativePath exact match should win
        assertEquals("u1", r.matches[1]!!.uri)
        assertEquals("u2", r.matches[2]!!.uri)
    }

    @Test
    fun detectsAddedAndRemoved() {
        val old = listOf(ch(1, "a.mp3"), ch(2, "b.mp3"))
        val neu = listOf(sc("a.mp3", "u1"), sc("c.mp3", "u3", size = 2000, duration = 90_000, index = 1))
        val r = ChapterMatcher.match(old, neu)
        assertEquals(1, r.matches.size)
        assertEquals(1, r.removed.size)
        assertEquals(1, r.added.size)
    }

    @Test
    fun filenameOnlyMatchRequiresExplicitDecision() {
        val old = listOf(ch(1, "a.mp3", path = "old/a.mp3", size = 0, duration = 0))
        val neu = listOf(sc("a.mp3", "u2", path = "new/a.mp3", size = 0, duration = 0))

        val preview = RescanPlanner.plan(1, old, neu)
        assertEquals(setOf(1L), preview.weakMatches.keys)

        val rejected = RescanPlanner.plan(1, old, neu, rejectedWeak = setOf(1L))
        assertTrue(rejected.weakMatches.isEmpty())
        assertEquals(listOf(1L), rejected.removed.map { it.id })
        assertEquals(listOf("u2"), rejected.added.map { it.uri })
    }

    @Test
    fun rejectedAmbiguousScanBecomesAddedChapter() {
        val old = listOf(
            ch(1, "a.mp3", path = "same/a.mp3", size = 0, duration = 0),
            ch(2, "a.mp3", path = "same/a.mp3", size = 0, duration = 0),
        )
        val neu = listOf(sc("a.mp3", "u3", path = "same/a.mp3", size = 0, duration = 0))

        val preview = RescanPlanner.plan(1, old, neu)
        assertEquals(1, preview.ambiguousCount)

        val rejected = RescanPlanner.plan(1, old, neu, rejectedAmbiguous = setOf("u3"))
        assertTrue(rejected.ambiguous.isEmpty())
        assertEquals(listOf("u3"), rejected.added.map { it.uri })
    }

    @Test(timeout = 5_000)
    fun largeBookMatchingDoesNotRecomputeTheFullMatrixPerChapter() {
        val count = 400
        val old = (1..count).map { index ->
            ch(
                id = index.toLong(),
                fileName = "%04d.mp3".format(index),
                uri = "content://doc/$index",
                size = 10_000L + index,
                duration = 60_000L + index,
            )
        }
        val scanned = (1..count).map { index ->
            sc(
                fileName = "%04d.mp3".format(index),
                uri = "content://doc/$index",
                size = 10_000L + index,
                duration = 60_000L + index,
                index = index - 1,
            )
        }

        val result = ChapterMatcher.match(old, scanned)

        assertEquals(count, result.matches.size)
        assertTrue(result.added.isEmpty())
        assertTrue(result.removed.isEmpty())
    }

    @Test
    fun m4bEmbeddedChaptersSharingSingleUriMatchByClipWindowWithoutCollision() {
        val sharedUri = "content://tree/book/document/audiobook.m4b"
        val old = (0 until 50).map { i ->
            val start = i * 60_000L
            val end = start + 60_000L
            ch(
                id = i + 1L,
                fileName = "audiobook.m4b",
                uri = sharedUri,
                path = "audiobook.m4b",
                size = 500_000_000L,
                duration = 60_000L,
                stable = ChapterIdentity.stableKey("audiobook.m4b#$start", 500_000_000L, 60_000L),
                clipStartMs = start,
                clipEndMs = end,
            ).copy(documentId = "doc-m4b")
        }
        val scanned = (0 until 50).map { i ->
            val start = i * 60_000L
            val end = start + 60_000L
            sc(
                fileName = "audiobook.m4b",
                uri = sharedUri,
                path = "audiobook.m4b",
                size = 500_000_000L,
                duration = 60_000L,
                index = i,
                clipStartMs = start,
                clipEndMs = end,
                documentId = "doc-m4b",
            )
        }

        val plan = RescanPlanner.plan(1L, old, scanned)
        assertEquals(50, plan.autoMatches.size)
        assertEquals(50, plan.unchangedCount)
        assertTrue(plan.added.isEmpty())
        assertTrue(plan.removed.isEmpty())
        assertTrue(plan.ambiguous.isEmpty())
        for (i in 0 until 50) {
            assertEquals(i * 60_000L, plan.autoMatches[i + 1L]!!.clipStartMs)
        }

        // Reauth changes the SAF tree URI while preserving relativePath + clip windows.
        val reauthUri = "content://tree/new-grant/document/audiobook.m4b"
        val reauthScanned = scanned.map { it.copy(uri = reauthUri, documentId = "new-doc-m4b") }
        val reauthPlan = RescanPlanner.plan(1L, old, reauthScanned)
        assertEquals(50, reauthPlan.autoMatches.size)
        assertTrue(reauthPlan.added.isEmpty())
        assertTrue(reauthPlan.removed.isEmpty())
        assertTrue(reauthPlan.ambiguous.isEmpty())
        for (i in 0 until 50) {
            assertEquals(i * 60_000L, reauthPlan.autoMatches[i + 1L]!!.clipStartMs)
        }
    }

    @Test(timeout = 5_000)
    fun twoThousandChapterBookMatchesInLinearTime() {
        val count = 2_000
        val old = (1..count).map { index ->
            ch(
                id = index.toLong(),
                fileName = "%04d.mp3".format(index),
                uri = "content://doc/$index",
                size = 10_000L + index,
                duration = 60_000L + index,
            )
        }
        val scanned = (1..count).map { index ->
            sc(
                fileName = "%04d.mp3".format(index),
                uri = "content://doc/$index",
                size = 10_000L + index,
                duration = 60_000L + index,
                index = index - 1,
            )
        }

        val result = ChapterMatcher.match(old, scanned)
        assertEquals(count, result.matches.size)
        assertTrue(result.added.isEmpty())
        assertTrue(result.removed.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rescanPlanner_rejectsAcceptedWeakWithWrongScannedFile() {
        val old = listOf(
            ch(1, "a.mp3", path = "old/a.mp3", size = 0, duration = 0),
            ch(2, "b.mp3", path = "old/b.mp3", size = 0, duration = 0),
        )
        val scA = sc("a.mp3", "u2", path = "new/a.mp3", size = 0, duration = 0, index = 0)
        val scB = sc("b.mp3", "u3", path = "new/b.mp3", size = 0, duration = 0, index = 1)
        // Trying to confirm old chapter 1 with scB instead of its matched candidate scA must fail.
        RescanPlanner.plan(1L, old, listOf(scA, scB), acceptedWeak = mapOf(1L to scB))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rescanPlanner_rejectsAcceptedWeakForNonWeakChapter() {
        val old = listOf(ch(1, "a.mp3", uri = "u1"))
        val neu = listOf(sc("a.mp3", uri = "u1"))
        RescanPlanner.plan(1L, old, neu, acceptedWeak = mapOf(1L to neu.first()))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rescanPlanner_rejectsSimultaneousAcceptAndRejectWeak() {
        val old = listOf(ch(1, "a.mp3", path = "old/a.mp3", size = 0, duration = 0))
        val scA = sc("a.mp3", "u2", path = "new/a.mp3", size = 0, duration = 0)
        RescanPlanner.plan(
            1L,
            old,
            listOf(scA),
            acceptedWeak = mapOf(1L to scA),
            rejectedWeak = setOf(1L),
        )
    }

    @Test(timeout = 5_000)
    fun rescanPlanner_handlesLargeRemovedSetInLinearTime() {
        val count = 2_000
        val old = (1..count).map { index ->
            ch(
                id = index.toLong(),
                fileName = "removed_%04d.mp3".format(index),
                uri = "content://doc/old/$index",
                size = 5_000L + index,
                duration = 30_000L + index,
            )
        }
        val scanned = listOf(
            sc(
                fileName = "fresh_0001.mp3",
                uri = "content://doc/new/1",
                size = 999_999L,
                duration = 999_000L,
                index = 0,
            ),
        )
        val plan = RescanPlanner.plan(1L, old, scanned)
        assertEquals(count, plan.removed.size)
        assertEquals(1, plan.added.size)
        assertEquals(count, plan.changes.count { it is RescanPlanner.ChapterChange.Removed })
    }

    @Test
    fun rescanPlanner_restoresDisplacedWeakMatchToAddedWhenAmbiguousClaimsOldChapter() {
        // Both old chapters share normalized relativePath "same/shared.mp3", so scAmb is ambiguous [1, 2];
        // old chapter 1 also uniquely matches scWeak by fileName "only1.mp3" (weak match).
        val old = listOf(
            ch(1, "only1.mp3", path = "same/shared.mp3", size = 0, duration = 0),
            ch(2, "only2.mp3", path = "same/shared.mp3", size = 0, duration = 0),
        )
        val scAmb = sc("new.mp3", uri = "uAmb", path = "same/shared.mp3", size = 0, duration = 0, index = 0)
        val scWeak = sc("only1.mp3", uri = "uWeak", path = "moved/only1.mp3", size = 0, duration = 0, index = 1)

        val preview = RescanPlanner.plan(1L, old, listOf(scAmb, scWeak))
        assertEquals(1, preview.ambiguousCount)
        assertEquals(setOf(1L), preview.weakMatches.keys)

        // User assigns scAmb to old chapter 1, displacing scWeak -> scWeak must appear in added.
        val resolved = RescanPlanner.plan(
            bookId = 1L,
            existing = old,
            scanned = listOf(scAmb, scWeak),
            acceptedAmbiguous = mapOf(ChapterIdentity.scannedKey(scAmb) to 1L),
        )
        assertEquals(scAmb, resolved.autoMatches[1L])
        assertTrue(resolved.weakMatches.isEmpty())
        assertEquals(listOf("uWeak"), resolved.added.map { it.uri })
    }
}
