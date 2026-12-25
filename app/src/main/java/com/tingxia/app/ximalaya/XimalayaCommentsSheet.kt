package com.tingxia.app.ximalaya

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.designsystem.txSheetRaisedSurfaceColor
import io.github.marckuku.listentime.core.protocol.TrackComment
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ThumbUp

data class XimalayaCommentsUiState(
    val visible: Boolean = false,
    val trackId: String? = null,
    val trackTitle: String = "",
    val signedInUid: String? = null,
    val items: List<TrackComment> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val posting: Boolean = false,
    val error: String? = null,
    val actionError: String? = null,
    val postSuccessNonce: Long = 0L,
    val likingCommentIds: Set<String> = emptySet(),
    val deletingCommentIds: Set<String> = emptySet(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XimalayaCommentsSheet(
    state: XimalayaCommentsUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onPostComment: (String) -> Unit,
    onToggleLike: (TrackComment) -> Unit,
    onDeleteComment: (TrackComment) -> Unit,
    onClearActionError: () -> Unit = {},
) {
    if (!state.visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(state.trackId) { mutableStateOf("") }
    var pendingDelete by remember(state.trackId) { mutableStateOf<TrackComment?>(null) }

    LaunchedEffect(state.postSuccessNonce) {
        if (state.postSuccessNonce > 0L) {
            draft = ""
        }
    }

    TxModalSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        val scheme = MaterialTheme.colorScheme
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (state.total > 0) "单集评论（${state.total}）" else "单集评论",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            letterSpacing = (-0.3).sp,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    if (state.trackTitle.isNotBlank()) {
                        Text(
                            text = state.trackTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "关闭评论",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = scheme.outlineVariant.copy(alpha = 0.72f),
            )

            AnimatedVisibility(visible = !state.actionError.isNullOrBlank()) {
                state.actionError?.let { msg ->
                    Surface(
                        color = scheme.errorContainer,
                        contentColor = scheme.onErrorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onErrorContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onClearActionError,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "关闭错误提示",
                                    tint = scheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    state.loading && state.items.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                        }
                    }
                    state.error != null && state.items.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = state.error,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onRetry) { Text("重试") }
                        }
                    }
                    state.items.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "暂时还没有听友评论，来抢沙发吧",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(vertical = 6.dp),
                        ) {
                            itemsIndexed(state.items, key = { _, it -> it.id }) { index, comment ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 62.dp, end = 20.dp),
                                        thickness = 0.5.dp,
                                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                                    )
                                }
                                TrackCommentRow(
                                    comment = comment,
                                    canInteract = state.signedInUid != null,
                                    canDelete = state.signedInUid != null && state.signedInUid == comment.uid,
                                    liking = comment.id in state.likingCommentIds,
                                    deleting = comment.id in state.deletingCommentIds,
                                    onToggleLike = { onToggleLike(comment) },
                                    onDelete = { pendingDelete = comment },
                                )
                            }
                            if (state.hasMore) {
                                item(key = "load_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (state.loadingMore) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        } else {
                                            TextButton(onClick = onLoadMore) { Text("加载更多评论") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = scheme.outlineVariant.copy(alpha = 0.72f),
            )

            if (state.signedInUid != null) {
                val canSend = draft.isNotBlank() && !state.posting
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TxTextField(
                        value = draft,
                        onValueChange = { if (it.length <= 500) draft = it },
                        placeholder = "写下你的听后感…",
                        singleLine = false,
                        minLines = 1,
                        maxLines = 3,
                        enabled = !state.posting,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = {
                            val text = draft.trim()
                            if (text.isNotEmpty()) {
                                onPostComment(text)
                            }
                        },
                        enabled = canSend,
                        shape = CircleShape,
                        color = if (canSend) scheme.onSurface else txSheetRaisedSurfaceColor(),
                        contentColor = if (canSend) scheme.surface else scheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .padding(bottom = 4.dp)
                            .size(44.dp)
                            .semantics { contentDescription = "发送评论" },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (state.posting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = scheme.onSurfaceVariant,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "登录喜马拉雅账号后可发表评论与点赞",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        }
    }

    pendingDelete?.let { target ->
        TxAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除评论") },
            text = { Text("确定要删除这条评论吗？删除后无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteComment(target)
                    },
                ) {
                    Text(
                        text = "删除",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun TrackCommentRow(
    comment: TrackComment,
    canInteract: Boolean,
    canDelete: Boolean,
    liking: Boolean = false,
    deleting: Boolean = false,
    onToggleLike: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = CircleShape,
            color = txSheetRaisedSurfaceColor(),
            border = BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier
                .padding(top = 2.dp)
                .size(30.dp),
        ) {
            if (comment.avatarUrl != null) {
                AsyncImage(
                    model = comment.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.clip(CircleShape),
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = comment.author.ifBlank { "听友" },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.5.sp,
                            letterSpacing = (-0.1).sp,
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    comment.createdAtMillis?.takeIf { it > 0L }?.let { ts ->
                        Text(
                            text = formatCommentDate(ts),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (canDelete) {
                    IconButton(
                        onClick = onDelete,
                        enabled = !deleting,
                        modifier = Modifier.size(44.dp),
                    ) {
                        if (deleting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 1.8.dp,
                                color = scheme.onSurfaceVariant,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "删除评论",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
                val likeDescription = if (comment.liked) {
                    "取消点赞，当前 ${comment.likes} 个赞"
                } else {
                    "点赞，当前 ${comment.likes} 个赞"
                }
                TextButton(
                    onClick = onToggleLike,
                    enabled = canInteract && !liking && !deleting,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                        .semantics { contentDescription = likeDescription },
                ) {
                    Icon(
                        imageVector = if (comment.liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                        contentDescription = null,
                        tint = if (comment.liked) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = comment.likes.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (comment.liked) scheme.primary else scheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = comment.content,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                color = scheme.onSurface,
            )
            if (comment.replyCount > 0) {
                Text(
                    text = "${comment.replyCount} 条回复",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatCommentDate(millis: Long): String = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}.getOrDefault("")
