package com.tingxia.app.data.backup

import com.tingxia.app.data.db.ChapterEntity
import com.tingxia.app.data.importer.ChapterIdentity

internal fun chapterKey(chapter: ChapterEntity): String =
    chapter.stableKey?.takeIf { it.isNotBlank() }
        ?: "path:${ChapterIdentity.normalizeRelativePath(chapter.relativePath.ifBlank { chapter.fileName })}"

/** Reserve exact identities before considering weaker matches. Each destination can be used once. */
internal fun matchBackupChapters(
    current: List<ChapterEntity>,
    backup: List<BackupChapter>,
    local: Boolean,
): Map<String, ChapterEntity> {
    val byKey = current.groupBy(::chapterKey)
    val byRemote = current.filter { it.remoteItemId != null }.groupBy { it.remoteItemId }
    val result = mutableMapOf<String, ChapterEntity>()
    val used = mutableSetOf<Long>()
    fun match(candidates: (BackupChapter) -> ChapterEntity?) {
        for (chapter in backup) {
            if (chapter.key in result) continue
            val target = candidates(chapter) ?: continue
            if (used.add(target.id)) result[chapter.key] = target
        }
    }
    match { byKey[it.key]?.singleOrNull() }
    match { byRemote[it.remoteItemId]?.singleOrNull() }
    if (!local || result.size == backup.size) return result

    fun path(row: ChapterEntity) = ChapterIdentity.normalizeRelativePath(row.relativePath.ifBlank { row.fileName })
    fun sourcePath(row: BackupChapter) = ChapterIdentity.normalizeRelativePath(row.relativePath.ifBlank { row.fileName })
    val byClip = current.groupBy { Triple(path(it), it.clipStartMs, it.clipEndMs) }
    val byPath = current.groupBy(::path)
    val pathCounts = backup.groupingBy(::sourcePath).eachCount()
    match { byClip[Triple(sourcePath(it), it.clipStartMs, it.clipEndMs)]?.singleOrNull() }
    match { row ->
        val name = sourcePath(row)
        if (pathCounts[name] == 1) byPath[name]?.singleOrNull() else null
    }
    return result
}
