package com.tingxia.app.ximalaya

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingxia.app.data.repo.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.marckuku.listentime.core.account.AccountsState
import io.github.marckuku.listentime.core.model.Credentials
import io.github.marckuku.listentime.core.model.XmlyException
import io.github.marckuku.listentime.core.protocol.GeetestProof
import io.github.marckuku.listentime.core.protocol.SmsChallenge
import io.github.marckuku.listentime.core.protocol.XmlyLogin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class XimalayaAccountViewModel @Inject constructor(
    private val session: XimalayaSessionManager,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    suspend fun refreshVisibleQuota(identity: String) = session.refreshVisibleQuota(identity)

    val accountsState: StateFlow<AccountsState> = session.accountsState
    val avatars: StateFlow<Map<String, String>> = session.avatars
    val autoClaimStatus: StateFlow<AutoClaimRuntimeStatus> = session.autoClaimStatus
    val historySyncEnabled: StateFlow<Boolean> = preferences.ximalayaHistorySyncEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    // In-memory only: credentials never enter SavedStateHandle
    var importDraft by mutableStateOf("")
        private set
    var importMakePrimary by mutableStateOf(true)
    var importCompleted by mutableStateOf(false)
        private set

    // Phone login state (in-memory only)
    var mobile by mutableStateOf("")
        private set
    var smsCode by mutableStateOf("")
        private set
    var phoneMakePrimary by mutableStateOf(true)
    var phoneRecoveryIdentity by mutableStateOf<String?>(null)
        private set
    var geetestChecking by mutableStateOf(false)
        private set
    var pendingProof by mutableStateOf<GeetestProof?>(null)
        private set
    private var challenge by mutableStateOf<SmsChallenge?>(null)
    private var verifiedCandidate by mutableStateOf<Credentials?>(null)

    val awaitingCode: Boolean get() = challenge != null
    val signInPending: Boolean get() = verifiedCandidate != null
    val smsCooldownSeconds: Int get() = session.login.smsCooldownSeconds(mobile)

    private var activeJob: Job? = null

    init {
        viewModelScope.launch { session.ensureReady() }
    }

    fun clearError() {
        _error.value = null
    }

    fun clearMessage() {
        _message.value = null
    }

    fun consumeImportCompleted() {
        importCompleted = false
    }

    fun setHistorySyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setXimalayaHistorySyncEnabled(enabled)
        }
    }

    // ---- Account management actions -------------------------------------------------------------

    fun retryLoad() = launchExclusive {
        session.retryLoad()
    }

    fun setPrimary(identity: String) = launchExclusive {
        if (session.primaryCredentials()?.identity != identity) {
            session.changeAccount { session.accountRepository.setPrimary(identity) }
            _message.value = "已切换主账号"
        }
    }

    fun refreshQuota(identity: String) = launchExclusive {
        session.accountRepository.refreshQuota(identity)
        _message.value = "听时余额已刷新"
    }

    fun claimReward(identity: String) = launchExclusive {
        session.accountRepository.claimOnce(identity)
        _message.value = "听时领取成功，余额已更新"
    }

    fun resumeRewards(identity: String) = launchExclusive {
        session.accountRepository.resumeRewards(identity)
        session.nudgeAutoTopUp(identity, resetBackoff = true)
        _message.value = "已恢复该账号的听时领取"
    }

    fun setAutoClaim(enabled: Boolean) = launchExclusive {
        session.accountRepository.setAutoClaim(enabled)
        if (enabled) {
            session.nudgeAutoTopUp(resetBackoff = true)
        }
        _message.value = if (enabled) "已开启自动补领听时" else "已关闭自动补领听时"
    }

    fun removeAccount(identity: String) = launchExclusive {
        session.changeAccount { session.accountRepository.remove(identity) }
        _message.value = "账号已移除"
    }

    // ---- Cookie / JSON credential import --------------------------------------------------------

    fun updateImportDraft(value: String) {
        if (_busy.value) return
        if (value.length > MAX_IMPORT_CHARS) {
            _error.value = XimalayaErrorMapper.messageForCode("input_too_long")
            return
        }
        importDraft = value
        _error.value = null
    }

    fun submitImport(recoveryIdentity: String? = null) = launchExclusive {
        session.changeAccount {
            session.accountRepository.importCredentials(
                input = importDraft,
                makePrimary = importMakePrimary,
                recoveryIdentity = recoveryIdentity,
            )
        }
        importDraft = ""
        importCompleted = true
        _message.value = if (recoveryIdentity != null) "账号登录已恢复" else "喜马拉雅账号已添加"
    }

    fun resetImportForm() {
        activeJob?.cancel()
        importDraft = ""
        _error.value = null
        importCompleted = false
    }

    // ---- Phone SMS + Geetest login --------------------------------------------------------------

    fun updateMobile(value: String) {
        if (_busy.value || awaitingCode || signInPending) return
        mobile = value.filterIndexed { index, c -> c in '0'..'9' || (c == '+' && index == 0) }.take(19)
        _error.value = null
    }

    fun updateSmsCode(value: String) {
        if (_busy.value) return
        smsCode = value.filter { it in '0'..'9' }.take(8)
        _error.value = null
    }

    fun startGeetestCheck() {
        if (_busy.value || geetestChecking || signInPending || smsCooldownSeconds > 0) return
        if (!XmlyLogin.validPhone(mobile)) {
            _error.value = XimalayaErrorMapper.messageForCode("invalid_mobile")
            return
        }
        _error.value = null
        geetestChecking = true
    }

    fun onGeetestProof(proof: GeetestProof) {
        geetestChecking = false
        pendingProof = proof
    }

    fun onGeetestDismissed() {
        geetestChecking = false
    }

    fun cancelSmsSend() {
        pendingProof = null
    }

    fun confirmSmsSend(recoveryIdentity: String? = phoneRecoveryIdentity) {
        val proof = pendingProof ?: return
        pendingProof = null
        launchExclusive {
            session.ensureReady()
            session.login.clear()
            challenge = null
            smsCode = ""
            val recoveryDeviceId = if (recoveryIdentity != null) {
                phoneRecoveryIdentity = recoveryIdentity
                session.accountRepository.credentials(recoveryIdentity)?.deviceId
                    ?: throw XmlyException("missing_account", definitive = true)
            } else {
                ""
            }
            challenge = session.login.sendSms(mobile, proof, deviceId = recoveryDeviceId)
            _message.value = "短信验证码已发送"
        }
    }

    fun verifySmsAndLogin(recoveryIdentity: String? = phoneRecoveryIdentity) {
        val pending = challenge
        if (pending == null && verifiedCandidate == null) return
        launchExclusive {
            try {
                val creds = verifiedCandidate ?: session.login.verifySms(requireNotNull(pending).id, smsCode).also {
                    verifiedCandidate = it
                    challenge = null
                    smsCode = ""
                    mobile = ""
                }
                session.changeAccount {
                    session.accountRepository.importCredentials(
                        credentials = creds,
                        makePrimary = phoneMakePrimary,
                        recoveryIdentity = recoveryIdentity,
                    )
                }
                verifiedCandidate = null
                phoneRecoveryIdentity = null
                importCompleted = true
                _message.value = if (recoveryIdentity != null) "账号登录已恢复" else "喜马拉雅手机号登录成功"
            } catch (e: XmlyException) {
                if (e.code == "challenge_invalid" || e.code == "challenge_expired") {
                    challenge = null
                    smsCode = ""
                } else if (e.code == "credential_mismatch") {
                    verifiedCandidate = null
                }
                throw e
            }
        }
    }

    fun expireStaleChallenge() {
        val pending = challenge ?: return
        if (!_busy.value && session.login.challengeRemainingSeconds(pending.id) == 0) {
            session.login.clear()
            challenge = null
            smsCode = ""
            _error.value = XimalayaErrorMapper.messageForCode("challenge_expired")
        }
    }

    fun resetPhoneForm(recoveryIdentity: String? = null) {
        activeJob?.cancel()
        session.login.clear()
        mobile = ""
        smsCode = ""
        challenge = null
        verifiedCandidate = null
        pendingProof = null
        geetestChecking = false
        phoneRecoveryIdentity = recoveryIdentity
        _error.value = null
        importCompleted = false
    }

    private fun launchExclusive(block: suspend () -> Unit) {
        if (_busy.value) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _error.value = XimalayaErrorMapper.messageFor(e)
            } finally {
                _busy.value = false
            }
        }
    }

    override fun onCleared() {
        importDraft = ""
        mobile = ""
        smsCode = ""
        session.login.clear()
    }

    companion object {
        private const val MAX_IMPORT_CHARS = 65_536
    }
}
