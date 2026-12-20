package com.tingxia.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import com.tingxia.app.ui.designsystem.TxAlertDialog

@Composable
fun DeleteDownloadsDialog(chapters: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    TxAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除 $chapters 章下载？") },
        text = { Text("删除所选章节当前音色的音频和离线正文，并停止对应下载任务。书籍、收听进度、书签和其他音色会保留。") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("删除下载", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
