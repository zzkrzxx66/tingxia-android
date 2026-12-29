package com.tingxia.app.ximalaya

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.tingxia.app.ui.designsystem.TxAlertDialog
import com.tingxia.app.ui.designsystem.TxCheckCircle
import com.tingxia.app.ui.designsystem.TxLayout
import com.tingxia.app.ui.designsystem.TxModalSheet
import com.tingxia.app.ui.designsystem.TxOptionRow
import com.tingxia.app.ui.designsystem.TxSheetActionRow
import com.tingxia.app.ui.designsystem.TxSheetDestructiveButton
import com.tingxia.app.ui.designsystem.TxSheetDivider
import com.tingxia.app.ui.designsystem.TxSheetGroup
import com.tingxia.app.ui.designsystem.TxSheetHeader
import com.tingxia.app.ui.designsystem.TxProgressBar
import com.tingxia.app.ui.designsystem.TxSectionBand
import com.tingxia.app.ui.designsystem.TxSettingsTone
import com.tingxia.app.ui.designsystem.TxSnackbarHost
import com.tingxia.app.ui.designsystem.TxSplicedSettingsGroup
import com.tingxia.app.ui.designsystem.TxSplicedSettingsRow
import com.tingxia.app.ui.designsystem.TxSwitch
import com.tingxia.app.ui.designsystem.TxTextField
import com.tingxia.app.ui.designsystem.softScrollEdges
import io.github.marckuku.listentime.core.account.AccountSummary
import io.github.marckuku.listentime.core.account.AccountsState
import io.github.marckuku.listentime.core.model.Quota
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.DateFormat
import java.util.Date
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star

/** Only check while the balance is visible, including when this screen stays open past midnight. */
@Composable
internal fun VisibleQuotaEffect(identity: String?, refresh: suspend (String) -> Unit) {
    if (identity == null) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentRefresh by rememberUpdatedState(refresh)
    LaunchedEffect(lifecycle, identity) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                val now = System.currentTimeMillis()
                val next = XimalayaAutoClaimPolicy.nextBeijingMidnightMs(now) + XimalayaAutoClaimPolicy.MIDNIGHT_MIN_OFFSET_MS
                currentRefresh(identity)
                delay((next - System.currentTimeMillis()).coerceAtLeast(1_000L))
            }
        }
    }
}

private enum class XmlyAccountPage { LIST, PHONE_LOGIN, IMPORT }
private enum class RewardConfirmKind { AUTO_CLAIM, CLAIM_ONCE, RESUME }

/**
 * Pure Studio Light ("听匣 · 纯境") Zero-Box Open Architectural Ximalaya Account & Listening Time Screen.
 * Preserves 100% of multi-account switching, SMS + Geetest v4 login, Cookie/JSON import, and reward risk dialogs.
 */
@Composable
fun XimalayaAccountScreen(
    onBack: () -> Unit,
    viewModel: XimalayaAccountViewModel = hiltViewModel(),
) {
    val accountsState by viewModel.accountsState.collectAsStateWithLifecycle()
    val avatars by viewModel.avatars.collectAsStateWithLifecycle()
    val autoClaimStatus by viewModel.autoClaimStatus.collectAsStateWithLifecycle()
    val historySync by viewModel.historySyncEnabled.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var page by rememberSaveable { mutableStateOf(XmlyAccountPage.LIST) }
    var recoveryIdentity by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }

    if (page == XmlyAccountPage.LIST) {
        val primary = (accountsState as? AccountsState.Ready)?.accounts?.firstOrNull { it.primary && !it.expired }
        VisibleQuotaEffect(primary?.identity, viewModel::refreshVisibleQuota)
    }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }
    LaunchedEffect(viewModel.importCompleted) {
        if (viewModel.importCompleted) {
            viewModel.consumeImportCompleted()
            recoveryIdentity = null
            page = XmlyAccountPage.LIST
        }
    }

    val goBackToList = {
        when (page) {
            XmlyAccountPage.PHONE_LOGIN -> {
                viewModel.resetPhoneForm()
                recoveryIdentity = null
                page = XmlyAccountPage.LIST
            }
            XmlyAccountPage.IMPORT -> {
                viewModel.resetImportForm()
                recoveryIdentity = null
                page = XmlyAccountPage.LIST
            }
            XmlyAccountPage.LIST -> onBack()
        }
    }

    BackHandler(enabled = page != XmlyAccountPage.LIST) {
        goBackToList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (page) {
            XmlyAccountPage.LIST -> AccountListContent(
                state = accountsState,
                avatars = avatars,
                autoClaimStatus = autoClaimStatus,
                historySync = historySync,
                busy = busy,
                error = error,
                onBack = onBack,
                onHistorySyncChange = viewModel::setHistorySyncEnabled,
                onPhoneLogin = {
                    recoveryIdentity = null
                    viewModel.resetPhoneForm()
                    page = XmlyAccountPage.PHONE_LOGIN
                },
                onRecoverByPhone = { identity ->
                    recoveryIdentity = identity
                    viewModel.resetPhoneForm(recoveryIdentity = identity)
                    page = XmlyAccountPage.PHONE_LOGIN
                },
                onImport = {
                    recoveryIdentity = null
                    viewModel.resetImportForm()
                    page = XmlyAccountPage.IMPORT
                },
                onReimport = { identity ->
                    recoveryIdentity = identity
                    viewModel.resetImportForm()
                    page = XmlyAccountPage.IMPORT
                },
                onPrimary = viewModel::setPrimary,
                onRefresh = viewModel::refreshQuota,
                onClaim = viewModel::claimReward,
                onResume = viewModel::resumeRewards,
                onAutoClaim = viewModel::setAutoClaim,
                onRemove = viewModel::removeAccount,
                onRetryLoad = viewModel::retryLoad,
            )
            XmlyAccountPage.PHONE_LOGIN -> PhoneLoginContent(
                viewModel = viewModel,
                hasAccounts = (accountsState as? AccountsState.Ready)?.accounts?.isNotEmpty() == true,
                recoveryIdentity = recoveryIdentity,
                busy = busy,
                error = error,
                onBack = goBackToList,
                onSwitchToImport = {
                    val targetRecovery = recoveryIdentity
                    viewModel.resetPhoneForm()
                    recoveryIdentity = targetRecovery
                    viewModel.resetImportForm()
                    page = XmlyAccountPage.IMPORT
                },
            )
            XmlyAccountPage.IMPORT -> CredentialImportContent(
                viewModel = viewModel,
                hasAccounts = (accountsState as? AccountsState.Ready)?.accounts?.isNotEmpty() == true,
                recoveryIdentity = recoveryIdentity,
                busy = busy,
                error = error,
                onBack = goBackToList,
            )
        }

        TxSnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountListContent(
    state: AccountsState,
    avatars: Map<String, String>,
    autoClaimStatus: AutoClaimRuntimeStatus,
    historySync: Boolean,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onHistorySyncChange: (Boolean) -> Unit,
    onPhoneLogin: () -> Unit,
    onRecoverByPhone: (String) -> Unit,
    onImport: () -> Unit,
    onReimport: (String) -> Unit,
    onPrimary: (String) -> Unit,
    onRefresh: (String) -> Unit,
    onClaim: (String) -> Unit,
    onResume: (String) -> Unit,
    onAutoClaim: (Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onRetryLoad: () -> Unit,
) {
    val accounts = (state as? AccountsState.Ready)?.accounts.orEmpty()
    val primaryAccount = accounts.firstOrNull { it.primary } ?: accounts.firstOrNull()
    var actionTarget by remember { mutableStateOf<AccountSummary?>(null) }
    var removingTarget by remember { mutableStateOf<AccountSummary?>(null) }
    var rewardPrompt by remember { mutableStateOf<Pair<RewardConfirmKind, AccountSummary?>?>(null) }
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()

    Column(
        modifier = Modifier
            .widthIn(max = TxLayout.ContentWidth)
            .fillMaxSize(),
    ) {
        TopBarHeader(
            title = "喜马拉雅账号与听时",
            onBack = onBack,
            trailing = {
                TextButton(onClick = onPhoneLogin, enabled = !busy) {
                    Text(
                        text = "添加",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onBackground,
                    )
                }
            },
        )
        HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant)

        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = scheme.primary,
                trackColor = scheme.outlineVariant,
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .softScrollEdges(listState),
            contentPadding = PaddingValues(bottom = 36.dp),
        ) {
            if (error != null) {
                item(key = "error_banner") {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.errorContainer.copy(alpha = 0.65f))
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }

            when (state) {
                AccountsState.Loading -> item(key = "loading") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        color = scheme.primary,
                    )
                }
                AccountsState.Unavailable -> item(key = "unavailable") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "无法读取加密账号存储",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = "请点击重试；若问题持续，请重启应用后重试。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Surface(
                            onClick = onRetryLoad,
                            enabled = !busy,
                            shape = RoundedCornerShape(10.dp),
                            color = scheme.surfaceContainerLow,
                            contentColor = scheme.onSurface.copy(alpha = if (busy) 0.38f else 1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "重试读取",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
                is AccountsState.Ready -> {
                    if (accounts.isEmpty()) {
                        item(key = "empty_accounts") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = scheme.surfaceContainerLow,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.Person,
                                            contentDescription = null,
                                            tint = scheme.onSurface,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "尚未登录喜马拉雅账号",
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onSurface,
                                )
                                Text(
                                    text = "登录后可管理多账号听时余额、解锁 VIP/听时畅听专辑，并同步订阅、收藏与云端收听进度。凭据仅使用 Android Keystore AES-256-GCM 加密保存在本机。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    lineHeight = 19.sp,
                                )
                                Spacer(Modifier.height(4.dp))
                                AddAccountActionRow(
                                    busy = busy,
                                    onPhoneLogin = onPhoneLogin,
                                    onImport = onImport,
                                )
                            }
                        }
                    } else if (primaryAccount != null) {
                        // ── Open Primary Account Quota Hero ──────────────────────────
                        item(key = "primary_quota_hero") {
                            OpenPrimaryQuotaHero(
                                account = primaryAccount,
                                avatar = avatars[primaryAccount.identity],
                                busy = busy,
                                onRefresh = { onRefresh(primaryAccount.identity) },
                                onClaimOrResume = {
                                    rewardPrompt = if (primaryAccount.rewardPaused) {
                                        RewardConfirmKind.RESUME to primaryAccount
                                    } else {
                                        RewardConfirmKind.CLAIM_ONCE to primaryAccount
                                    }
                                },
                                onRecoverByPhone = { onRecoverByPhone(primaryAccount.identity) },
                                onReimport = { onReimport(primaryAccount.identity) },
                                onMore = { actionTarget = primaryAccount },
                            )
                        }
                    }

                    item(key = "band_sync") { TxSectionBand() }

                    // ── Sync & Auto-Claim Settings ────────────────────────────────────
                    item(key = "sync_settings_group") {
                        TxSplicedSettingsGroup(
                            title = "听时与云端同步",
                            modifier = Modifier.padding(vertical = 12.dp),
                        ) {
                            item { shape ->
                                TxSplicedSettingsRow(
                                    shape = shape,
                                    title = "云端进度同步",
                                    icon = Icons.Outlined.CloudSync,
                                    tone = TxSettingsTone.Listen,
                                    supporting = "起播时读取喜马拉雅云端断点，暂停或切集时自动上传收听进度",
                                    trailing = {
                                        TxSwitch(
                                            checked = historySync,
                                            onCheckedChange = onHistorySyncChange,
                                        )
                                    },
                                    onClick = { onHistorySyncChange(!historySync) },
                                )
                            }
                            if (accounts.isNotEmpty()) {
                                item { shape ->
                                    val nowMs = System.currentTimeMillis()
                                    val autoClaimSupporting = when {
                                        !state.autoClaim ->
                                            "仅对当前主账号生效：低于 2 小时后台温和补领，过 0 点续播自动抢救（遇拒领立即暂停）"
                                        autoClaimStatus.claiming ->
                                            "正在后台温和补领听时（分次随机间隔以降低风控风险）…"
                                        primaryAccount?.expired == true ->
                                            "主账号登录已过期，重新登录后将继续自动补领"
                                        primaryAccount?.rewardPaused == true ->
                                            "主账号此前领取遇拒或异常已暂停，请在下方确认并恢复"
                                        autoClaimStatus.noGrowthBackoffUntilMs > nowMs ->
                                            "本轮余额未增长（可能已达今日上限），将在跨天或稍后再试"
                                        (primaryAccount?.quota?.remainingSeconds ?: 0L) >= XimalayaAutoClaimPolicy.LOW_QUOTA_SECONDS ->
                                            "当前余额充足（≥ 2 小时），低于 2 小时或过 0 点收听时将自动补领"
                                        else ->
                                            "已开启：仅对主账号低于 2 小时温和补领，过 0 点收听自动续播"
                                    }
                                    TxSplicedSettingsRow(
                                        shape = shape,
                                        title = "自动补领听时",
                                        icon = Icons.Outlined.Redeem,
                                        tone = TxSettingsTone.Amber,
                                        supporting = autoClaimSupporting,
                                        trailing = {
                                            TxSwitch(
                                                checked = state.autoClaim,
                                                enabled = !busy,
                                                onCheckedChange = { enable ->
                                                    if (enable) {
                                                        rewardPrompt = RewardConfirmKind.AUTO_CLAIM to null
                                                    } else {
                                                        onAutoClaim(false)
                                                    }
                                                },
                                            )
                                        },
                                        onClick = {
                                            if (!busy) {
                                                if (!state.autoClaim) {
                                                    rewardPrompt = RewardConfirmKind.AUTO_CLAIM to null
                                                } else {
                                                    onAutoClaim(false)
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (accounts.isNotEmpty()) {
                        item(key = "band_accounts") { TxSectionBand() }

                        item(key = "accounts_heading") {
                            Text(
                                text = "已登录账号（${accounts.size}）",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
                            )
                        }

                        itemsIndexed(accounts, key = { _, acc -> acc.identity }) { index, account ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                    thickness = 0.5.dp,
                                    color = scheme.outlineVariant,
                                )
                            }
                            OpenAccountSwitchRow(
                                account = account,
                                avatar = avatars[account.identity],
                                busy = busy,
                                onSelect = {
                                    if (!account.primary) {
                                        onPrimary(account.identity)
                                    } else {
                                        actionTarget = account
                                    }
                                },
                                onMore = { actionTarget = account },
                            )
                        }

                        item(key = "add_buttons") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                            ) {
                                AddAccountActionRow(
                                    busy = busy,
                                    onPhoneLogin = onPhoneLogin,
                                    onImport = onImport,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Per-account bottom sheet
    actionTarget?.let { account ->
        TxModalSheet(onDismissRequest = { actionTarget = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TxSheetHeader(
                    title = "喜马拉雅账号",
                    subtitle = "UID ${account.uid}${if (account.primary) " · 当前主账号" else ""}",
                    onClose = { actionTarget = null },
                )
                TxSheetGroup {
                    if (!account.primary) {
                        TxSheetActionRow(
                            icon = Icons.Rounded.Star,
                            title = "设为主账号",
                            showChevron = false,
                            onClick = {
                                actionTarget = null
                                onPrimary(account.identity)
                            },
                        )
                        TxSheetDivider()
                    }
                    TxSheetActionRow(
                        icon = Icons.Rounded.Refresh,
                        title = "刷新听时余额",
                        showChevron = false,
                        onClick = {
                            actionTarget = null
                            onRefresh(account.identity)
                        },
                    )
                    TxSheetDivider()
                    if (account.rewardPaused) {
                        TxSheetActionRow(
                            icon = Icons.Rounded.PlayArrow,
                            title = "恢复听时领取",
                            onClick = {
                                actionTarget = null
                                rewardPrompt = RewardConfirmKind.RESUME to account
                            },
                        )
                    } else {
                        TxSheetActionRow(
                            icon = Icons.Outlined.Redeem,
                            title = "手动领取一次听时",
                            onClick = {
                                actionTarget = null
                                rewardPrompt = RewardConfirmKind.CLAIM_ONCE to account
                            },
                        )
                    }
                    TxSheetDivider()
                    TxSheetActionRow(
                        icon = Icons.Outlined.PhoneAndroid,
                        title = if (account.expired) "短信重新登录恢复" else "短信重新登录续期",
                        onClick = {
                            actionTarget = null
                            onRecoverByPhone(account.identity)
                        },
                    )
                    TxSheetDivider()
                    TxSheetActionRow(
                        icon = Icons.Outlined.Key,
                        title = "重新导入 / 更新凭证",
                        onClick = {
                            actionTarget = null
                            onReimport(account.identity)
                        },
                    )
                }
                TxSheetDestructiveButton(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "移除此账号",
                    onClick = {
                        actionTarget = null
                        removingTarget = account
                    },
                )
            }
        }
    }

    // Remove confirmation
    removingTarget?.let { target ->
        TxAlertDialog(
            onDismissRequest = { removingTarget = null },
            title = { Text("移除喜马拉雅账号？") },
            text = { Text("将清除本机保存的 UID ${target.uid} 登录凭证（不会删除书架上的书籍）。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        removingTarget = null
                        onRemove(target.identity)
                    },
                ) {
                    Text("移除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { removingTarget = null }) { Text("取消") }
            },
        )
    }

    // Reward confirmation dialog (mirrors Listen Time's deliberate risk confirmation prompt)
    rewardPrompt?.let { (kind, account) ->
        val (title, body, confirmLabel) = when (kind) {
            RewardConfirmKind.AUTO_CLAIM -> Triple(
                "开启自动补领听时？",
                "开启后，仅对当前主账号生效：当剩余免费听时低于 2 小时或过 0 点收听耗尽时，在后台以随机间隔（2.5–5.5 秒）每轮最多补领 3 次至约 4 小时，避免高频突发与多账号同时请求。余额不再增长将自动退避至跨天，遇拒领或结果未知立即暂停。请确认你知晓并自愿开启。",
                "确认开启",
            )
            RewardConfirmKind.CLAIM_ONCE -> Triple(
                "领取听时奖励？",
                "将使用账号 UID ${account?.uid.orEmpty()} 向喜马拉雅发送一次听时领取请求并刷新余额。",
                "立即领取",
            )
            RewardConfirmKind.RESUME -> Triple(
                "恢复该账号的听时领取？",
                "此前对账号 UID ${account?.uid.orEmpty()} 的听时领取因失败或结果未知而暂停。请在确认官方客户端账号状态正常后再恢复。",
                "确认恢复",
            )
        }
        TxAlertDialog(
            onDismissRequest = { rewardPrompt = null },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                TextButton(onClick = {
                    rewardPrompt = null
                    when (kind) {
                        RewardConfirmKind.AUTO_CLAIM -> onAutoClaim(true)
                        RewardConfirmKind.CLAIM_ONCE -> account?.let { onClaim(it.identity) }
                        RewardConfirmKind.RESUME -> account?.let { onResume(it.identity) }
                    }
                }) { Text(confirmLabel) }
            },
            dismissButton = {
                TextButton(onClick = { rewardPrompt = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun OpenPrimaryQuotaHero(
    account: AccountSummary,
    avatar: String?,
    busy: Boolean,
    onRefresh: () -> Unit,
    onClaimOrResume: () -> Unit,
    onRecoverByPhone: () -> Unit,
    onReimport: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val checkedAt = remember(account.quota.checkedAt) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(account.quota.checkedAt.toEpochMilli()))
    }
    val quotaFraction = remember(account.quota) {
        if (account.quota.newDevice && account.quota.remainingSeconds <= 0L) {
            1f
        } else {
            (account.quota.remainingSeconds.toFloat() / Quota.FREE_DAY_THRESHOLD_SECONDS).coerceIn(0.03f, 1f)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        // Identity strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = if (account.expired || account.rewardPaused) scheme.errorContainer else scheme.onSurface,
                modifier = Modifier.size(40.dp),
            ) {
                if (avatar != null) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                    )
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = account.uid.take(1),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (account.expired || account.rewardPaused) scheme.error else scheme.surface,
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "UID ${account.uid}",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "主账号 · 设备 ${account.deviceHint}",
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRefresh, enabled = !busy) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新听时余额",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onMore, enabled = !busy) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "账号操作",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = "剩余免费听时",
            fontSize = 12.5.sp,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = XimalayaErrorMapper.formatQuota(account.quota),
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
            color = if (account.expired) scheme.error else scheme.onSurface,
        )
        Spacer(Modifier.height(10.dp))
        TxProgressBar(
            progress = quotaFraction,
            color = if (account.expired) scheme.error else scheme.primary,
            trackColor = scheme.outlineVariant,
            height = 3.dp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                account.expired -> "登录已失效，请通过短信重新登录或导入凭证恢复"
                account.rewardPaused -> "听时领取已暂停 · 上次刷新 $checkedAt"
                else -> "上次刷新：$checkedAt"
            },
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = if (account.expired || account.rewardPaused) scheme.error else scheme.onSurfaceVariant,
        )

        if (!account.expired) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = when {
                    Quota.isFreeDay(account.quota.remainingSeconds) ||
                        (account.quota.newDevice && account.quota.remainingSeconds == 0L) ->
                        "畅听期间，剩余听时可能保持不变。"
                    else -> "需要听时的章节约每 2 分钟结算一次，暂停或切换章节时也会结算。免费和已授权章节不消耗听时。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(16.dp))

        if (account.expired) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onRecoverByPhone,
                    enabled = !busy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.onSurface,
                        contentColor = scheme.surface,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) {
                    Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("短信重新登录", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Surface(
                    onClick = onReimport,
                    enabled = !busy,
                    shape = RoundedCornerShape(10.dp),
                    color = scheme.surfaceContainerLow,
                    contentColor = scheme.onSurface.copy(alpha = if (busy) 0.38f else 1f),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入凭证恢复", fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        } else {
            Button(
                onClick = onClaimOrResume,
                enabled = !busy,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.onSurface,
                    contentColor = scheme.surface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                Text(
                    text = if (account.rewardPaused) "恢复听时领取" else "手动领取听时",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun OpenAccountSwitchRow(
    account: AccountSummary,
    avatar: String?,
    busy: Boolean,
    onSelect: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy, onClick = onSelect)
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = when {
                account.expired || account.rewardPaused -> scheme.errorContainer
                account.primary -> scheme.onSurface
                else -> scheme.surfaceContainerLow
            },
            modifier = Modifier.size(38.dp),
        ) {
            if (avatar != null) {
                AsyncImage(
                    model = avatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = account.uid.take(1),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            account.expired || account.rewardPaused -> scheme.error
                            account.primary -> scheme.surface
                            else -> scheme.onSurface
                        },
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "UID ${account.uid}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (account.expired) scheme.error else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (account.primary) {
                    Text(
                        text = "当前主账号",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = if (account.expired) {
                    "登录已失效 · 设备 ${account.deviceHint}"
                } else {
                    "剩余 ${XimalayaErrorMapper.formatQuota(account.quota)} · 设备 ${account.deviceHint}"
                },
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = if (account.expired) scheme.error else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (account.primary) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "主账号",
                tint = scheme.onSurface,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(18.dp),
            )
        }
        IconButton(onClick = onMore, enabled = !busy) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "账号操作",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun AddAccountActionRow(
    busy: Boolean,
    onPhoneLogin: () -> Unit,
    onImport: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onPhoneLogin,
            enabled = !busy,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = scheme.onSurface,
                contentColor = scheme.surface,
            ),
            modifier = Modifier
                .weight(1f)
                .height(42.dp),
        ) {
            Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("手机号登录", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Surface(
            onClick = onImport,
            enabled = !busy,
            shape = RoundedCornerShape(10.dp),
            color = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface.copy(alpha = if (busy) 0.38f else 1f),
            modifier = Modifier
                .weight(1f)
                .height(42.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("导入凭证", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun PhoneLoginContent(
    viewModel: XimalayaAccountViewModel,
    hasAccounts: Boolean,
    recoveryIdentity: String?,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onSwitchToImport: () -> Unit,
) {
    var cooldown by remember(viewModel.mobile) { mutableIntStateOf(viewModel.smsCooldownSeconds) }
    LaunchedEffect(viewModel.mobile) {
        while (true) {
            cooldown = viewModel.smsCooldownSeconds
            viewModel.expireStaleChallenge()
            delay(1_000L)
        }
    }

    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .widthIn(max = TxLayout.ContentWidth)
            .fillMaxSize(),
    ) {
        TopBarHeader(
            title = if (recoveryIdentity != null) "短信恢复喜马拉雅登录" else "喜马拉雅手机号登录",
            onBack = onBack,
        )
        HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant)
        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = scheme.primary,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = if (recoveryIdentity != null) {
                    "输入该过期账号绑定的手机号，验证后将沿用原设备标识原地恢复登录，不产生重复账号。"
                } else {
                    "输入喜马拉雅账号绑定的手机号，完成官方安全验证后接收短信验证码登录。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )

            if (viewModel.signInPending) {
                Text(
                    text = "短信验证已通过，正在完成账号听时初始化。若网络波动，请点击下方重试保存。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.primary,
                )
            } else {
                TxTextField(
                    value = viewModel.mobile,
                    onValueChange = viewModel::updateMobile,
                    label = "手机号",
                    placeholder = "请输入手机号",
                    singleLine = true,
                    enabled = !busy && !viewModel.awaitingCode,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!viewModel.awaitingCode) {
                    Button(
                        onClick = viewModel::startGeetestCheck,
                        enabled = !busy && viewModel.mobile.length >= 6 && cooldown == 0,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.onSurface,
                            contentColor = scheme.surface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                    ) {
                        Text(if (cooldown > 0) "请 ${cooldown}s 后重试" else "发送短信验证码")
                    }
                }
            }

            if (viewModel.awaitingCode) {
                TxTextField(
                    value = viewModel.smsCode,
                    onValueChange = viewModel::updateSmsCode,
                    label = "短信验证码",
                    placeholder = "请输入短信验证码",
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    trailing = {
                        val canResend = !busy && cooldown == 0
                        Text(
                            text = if (cooldown > 0) "${cooldown}s" else "重新发送",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (canResend) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.50f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = canResend, onClick = viewModel::startGeetestCheck)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (recoveryIdentity == null && hasAccounts) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !busy) { viewModel.phoneMakePrimary = !viewModel.phoneMakePrimary }
                        .padding(horizontal = 2.dp, vertical = 8.dp),
                ) {
                    TxCheckCircle(
                        checked = viewModel.phoneMakePrimary,
                        onCheckedChange = { viewModel.phoneMakePrimary = it },
                        enabled = !busy,
                    )
                    Text(
                        text = "登录后设为当前主账号",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                    )
                }
            }

            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                )
            }

            if (viewModel.awaitingCode || viewModel.signInPending) {
                Button(
                    onClick = { viewModel.verifySmsAndLogin(recoveryIdentity) },
                    enabled = !busy && (viewModel.signInPending || viewModel.smsCode.length >= 4),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.onSurface,
                        contentColor = scheme.surface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                ) {
                    Text(
                        when {
                            viewModel.signInPending -> "重试完成登录"
                            recoveryIdentity != null -> "验证并恢复账号"
                            else -> "验证并登录"
                        },
                    )
                }
            }

            TextButton(
                onClick = onSwitchToImport,
                enabled = !busy,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("改用 Cookie / JSON 凭证导入")
            }
        }
    }

    if (viewModel.geetestChecking) {
        XimalayaGeetestDialog(
            onProof = viewModel::onGeetestProof,
            onDismiss = viewModel::onGeetestDismissed,
        )
    }

    if (viewModel.pendingProof != null) {
        val lastFour = viewModel.mobile.takeLast(4)
        TxAlertDialog(
            onDismissRequest = viewModel::cancelSmsSend,
            title = { Text("确认发送验证码") },
            text = { Text("安全验证已通过，是否向尾号 $lastFour 的手机号发送登录短信验证码？") },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmSmsSend(recoveryIdentity) }) { Text("发送") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelSmsSend) { Text("取消") }
            },
        )
    }
}

@Composable
private fun CredentialImportContent(
    viewModel: XimalayaAccountViewModel,
    hasAccounts: Boolean,
    recoveryIdentity: String?,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
) {
    var showRaw by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .widthIn(max = TxLayout.ContentWidth)
            .fillMaxSize(),
    ) {
        TopBarHeader(
            title = if (recoveryIdentity != null) "更新喜马拉雅凭证" else "导入喜马拉雅凭证",
            onBack = onBack,
        )
        HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant)
        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = scheme.primary,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "支持粘贴包含 1&_token 和 1&_device 的 Cookie 字符串，或包含 token / device_id 的 JSON。导入前会校验听时接口，成功后加密保存。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )

            TxTextField(
                value = viewModel.importDraft,
                onValueChange = viewModel::updateImportDraft,
                label = "Cookie 或 JSON 凭证",
                placeholder = "1&_token=uid&...; 1&_device=android&deviceId&3.4.10",
                singleLine = false,
                enabled = !busy,
                minLines = 3,
                maxLines = 6,
                visualTransformation = if (showRaw) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = {
                    Text(
                        text = if (showRaw) "隐藏" else "显示",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showRaw = !showRaw }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )

            if (recoveryIdentity == null && hasAccounts) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !busy) { viewModel.importMakePrimary = !viewModel.importMakePrimary }
                        .padding(horizontal = 2.dp, vertical = 8.dp),
                ) {
                    TxCheckCircle(
                        checked = viewModel.importMakePrimary,
                        onCheckedChange = { viewModel.importMakePrimary = it },
                        enabled = !busy,
                    )
                    Text(
                        text = "导入后设为当前主账号",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                    )
                }
            }

            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                )
            }

            Button(
                onClick = { viewModel.submitImport(recoveryIdentity) },
                enabled = !busy && viewModel.importDraft.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.onSurface,
                    contentColor = scheme.surface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (recoveryIdentity != null) "验证并恢复账号" else "验证并保存账号")
            }
        }
    }
}

@Composable
private fun TopBarHeader(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}
