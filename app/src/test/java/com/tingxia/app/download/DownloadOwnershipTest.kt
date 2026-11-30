package com.tingxia.app.download

import org.junit.Assert.*
import org.junit.Test

class DownloadOwnershipTest {
    @Test fun clearingABookKeepsTheOtherShelfEntryOfTheSameNovelAndOtherBooks() {
        fun row(key: String, owner: Long, audio: String = "123") = OfflineDownload(key, owner, 1, "book", "chapter", audio, "456", key)
        val rows = listOf(row("old voice", 1), row("current voice", 1), row("other shelf entry", 2), row("removed book", 9), row("unrelated", 3, "999"))
        val selected = downloadsForBook(rows, 1, "123", setOf(1, 2, 3))
        assertEquals(setOf("old voice", "current voice", "removed book"), selected.map { it.key }.toSet())
    }
}
