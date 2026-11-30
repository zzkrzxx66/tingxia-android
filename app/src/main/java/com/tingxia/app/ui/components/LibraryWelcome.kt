package com.tingxia.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tingxia.app.R

/** First action stays visible in low-height windows and at larger text sizes. */
@Composable
fun LibraryWelcome(onImport: () -> Unit, onBrowse: () -> Unit) {
    LibraryStart(
        title = "添加第一本书",
        body = "导入本地有声书，或在线寻找喜欢的作品。",
        primaryLabel = stringResource(R.string.empty_shelf_action),
        secondaryLabel = stringResource(R.string.empty_shelf_online_action),
        onPrimary = onImport,
        onSecondary = onBrowse,
    )
}

@Composable
fun LibraryStart(
    title: String,
    body: String,
    primaryLabel: String,
    secondaryLabel: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
    modifier: Modifier = Modifier,
    extraAction: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val compact = maxHeight < 320.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = if (compact) 8.dp else 48.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 20.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(body, style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!compact) Spacer(Modifier.height(20.dp))
            Column {
                LibraryEntry(primaryLabel, onPrimary, primary = true)
                LibraryEntry(secondaryLabel, onSecondary, primary = false)
            }
            if (extraAction != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) { extraAction() }
            }
        }
    }
}

@Composable
private fun LibraryEntry(label: String, onClick: () -> Unit, primary: Boolean) {
    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp)
        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal)
        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp),
            tint = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
