package com.tingxia.app.music

import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import com.tingxia.app.music.provider.BiliFavoritePages
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BiliFavoritePagesTest {
    private fun entry(id: Long, type: Int = 2, bvid: String = "BV1xx411c7mD") = JSONObject()
        .put("id", id).put("type", type).put("bvid", bvid).put("title", "video")

    private fun page(count: Int, more: Boolean, vararg entries: JSONObject) = JSONObject()
        .put("info", JSONObject().put("id", 99).put("media_count", count).put("title", "test")
            .put("upper", JSONObject().put("mid", 42)))
        .put("has_more", more).put("medias", JSONArray(entries.toList()))

    @Test fun returnsSnapshotOnlyAfterAllPagesAndRetainsUnknownOrUnavailableResources() {
        val pages = BiliFavoritePages(99, "42")
        assertNull(pages.accept(page(3, true, entry(1))))
        val snapshot = requireNotNull(pages.accept(page(3, false, entry(2, bvid = ""), entry(3, type = 24))))
        assertEquals(setOf("2:1", "2:2", "24:3"), snapshot.keys)
        assertEquals(1, snapshot.resources.count { it.playable })
    }

    @Test fun incompleteLastPageDoesNotBecomeAnEmptySnapshot() {
        val error = assertThrows(MusicException::class.java) { BiliFavoritePages(99, "42").accept(page(2, false)) }
        assertEquals(MusicFailure.INCOMPLETE, error.kind)
    }

    @Test fun duplicateOrChangedPaginationRequiresRefetch() {
        val duplicate = BiliFavoritePages(99, "42")
        duplicate.accept(page(2, true, entry(1)))
        assertEquals(MusicFailure.CHANGED, assertThrows(MusicException::class.java) {
            duplicate.accept(page(2, false, entry(1)))
        }.kind)
        val changed = BiliFavoritePages(99, "42")
        changed.accept(page(2, true, entry(1)))
        assertEquals(MusicFailure.CHANGED, assertThrows(MusicException::class.java) {
            changed.accept(page(3, false, entry(2), entry(3)))
        }.kind)
    }

    @Test fun missingOwnerCountOrPaginationCannotProveAnEmptyFolder() {
        val missingOwner = page(0, false).also { it.getJSONObject("info").remove("upper") }
        val missingCount = page(0, false).also { it.getJSONObject("info").remove("media_count") }
        val missingPagination = page(0, false).also { it.remove("has_more") }
        listOf(missingOwner, missingCount, missingPagination).forEach { data ->
            assertEquals(MusicFailure.INCOMPLETE, assertThrows(MusicException::class.java) {
                BiliFavoritePages(99, "42").accept(data)
            }.kind)
        }
    }

    @Test fun rejectsAnotherAccountsFolder() {
        assertEquals(MusicFailure.RESTRICTED, assertThrows(MusicException::class.java) {
            BiliFavoritePages(99, "different-account").accept(page(0, false))
        }.kind)
    }

    @Test fun acceptsAnExplicitlyEmptyFolderWithNullMediaList() {
        val data = page(0, false).put("medias", JSONObject.NULL)
        assertTrue(requireNotNull(BiliFavoritePages(99, "42").accept(data)).resources.isEmpty())
    }
}
