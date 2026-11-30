package com.tingxia.app.music.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Compact sort + batch-organize icon controls that sit cleanly inside the songs header row. */
@Composable
internal fun MusicCompactLibraryActions(
    sort: Int,
    onSort: (Int) -> Unit,
    selecting: Boolean,
    onToggleSelect: () -> Unit,
    busy: Boolean,
) {
    var sorting by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { sorting = true }, enabled = !busy) {
            Icon(
                Icons.AutoMirrored.Filled.Sort,
                contentDescription = "排序 · ${listOf("默认", "歌名", "歌手")[sort]}",
                tint = if (sort != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(sorting, onDismissRequest = { sorting = false }) {
            listOf("默认顺序", "按歌名", "按歌手").forEachIndexed { i, title ->
                DropdownMenuItem(
                    text = { Text(title) },
                    leadingIcon = { if (sort == i) Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) },
                    onClick = { onSort(i); sorting = false },
                )
            }
        }
    }
    IconButton(onClick = onToggleSelect, enabled = !busy) {
        Icon(
            Icons.Default.Checklist,
            contentDescription = if (selecting) "取消选择" else "批量整理",
            tint = if (selecting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Appears only while batch-organizing tracks or executing a bulk operation. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MusicBatchSelectionBanner(
    selecting: Boolean,
    selectedCount: Int,
    onAll: () -> Unit,
    onCancel: () -> Unit,
    onAdd: () -> Unit,
    onDelete: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)?,
    busy: Boolean,
    onCancelOperation: () -> Unit,
) {
    if (!selecting && !busy) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            if (selecting) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "已选 $selectedCount 首",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row {
                        TextButton(onClick = onAll, enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("全选")
                        }
                        TextButton(onClick = onCancel, enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("完成")
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onAdd, enabled = !busy && selectedCount > 0, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("加入歌单")
                    }
                    if (onRemoveFromPlaylist != null) {
                        TextButton(
                            onClick = onRemoveFromPlaylist,
                            enabled = !busy && selectedCount > 0,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text("从歌单移除", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = onDelete, enabled = !busy && selectedCount > 0, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("从资料库移除", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
                TextButton(onClick = onCancelOperation) { Text("取消后续操作") }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}
