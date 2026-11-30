package com.tingxia.app.music.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.model.MusicFailure
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class BiliAccount(val id: String, val name: String, val avatar: String, val generation: Long)

@Singleton
class BiliAccountStore @Inject constructor(@ApplicationContext context: Context) {
    private val appContext = context.applicationContext
    private val prefs by lazy { appContext.getSharedPreferences("music_credentials", Context.MODE_PRIVATE) }
    private val _account = MutableStateFlow<BiliAccount?>(null)
    val account = _account.asStateFlow()
    private val loadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var loaded = false
    @Volatile private var cookieValue = ""
    @Volatile var generation: Long = 0L
        private set

    init {
        loadScope.launch { ensureLoaded() }
    }

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        generation = prefs.getLong("generation", 0L)
        val encrypted = prefs.getString("bili", null)
        if (encrypted == null) {
            loaded = true
            return
        }
        try {
            val bytes = Base64.decode(encrypted, Base64.NO_WRAP)
            require(bytes.size > 28)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            cipher.updateAAD("tingxia.bilibili".toByteArray())
            val data = JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
            cookieValue = sanitizeCookie(data.getString("cookie"))
            _account.value = BiliAccount(data.getString("id"), data.getString("name"), data.optString("avatar"), generation)
            loaded = true
        } catch (error: Exception) {
            cookieValue = ""
            _account.value = null
            // Only wipe credentials on actual corruption/auth-tag mismatch, not transient KeyStore IPC failures.
            if (error is AEADBadTagException || error is IllegalArgumentException || error is JSONException) {
                prefs.edit().remove("bili").apply()
                loaded = true
            }
        }
    }

    fun cookie(): String {
        ensureLoaded()
        return cookieValue
    }
    fun requireCurrent(expected: Long = generation): BiliAccount {
        ensureLoaded()
        requireGeneration(expected)
        return _account.value ?: throw MusicException(MusicFailure.LOGIN, "请先登录 B 站")
    }

    private fun requireGeneration(expected: Long) {
        if (expected != generation) throw MusicException(MusicFailure.CHANGED, "账号已切换，请重新操作")
    }

    @Synchronized fun save(id: String, name: String, avatar: String, cookie: String, expectedGeneration: Long = generation) {
        ensureLoaded()
        requireGeneration(expectedGeneration)
        require(id.toLongOrNull()?.let { it > 0 } == true)
        val safe = sanitizeCookie(cookie)
        require(safe.contains("SESSDATA=")) { "登录会话不完整，请重新登录" }
        val next = generation + 1
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD("tingxia.bilibili".toByteArray())
        val data = JSONObject().put("id", id).put("name", name).put("avatar", avatar).put("cookie", safe).toString()
        val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(data.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(prefs.edit().putString("bili", encoded).putLong("generation", next).commit()) { "无法保存登录状态" }
        cookieValue = safe; generation = next; _account.value = BiliAccount(id, name, avatar, next); loaded = true
    }

    @Synchronized fun logout() {
        ensureLoaded()
        val next = generation + 1
        check(prefs.edit().remove("bili").putLong("generation", next).commit())
        cookieValue = ""; generation = next; _account.value = null; loaded = true
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    companion object {
        private const val ALIAS = "tingxia.music.bili.v1"
        private val ALLOWED_COOKIES = setOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "buvid3", "buvid4", "b_nut")
        fun sanitizeCookie(value: String): String = value.split(';').map { it.trim() }.filter { token ->
            val eq = token.indexOf('=')
            eq > 0 &&
                token.substring(0, eq) in ALLOWED_COOKIES &&
                token.all { ch -> ch in '\u0020'..'\u007e' }
        }.distinctBy { it.substringBefore('=') }.joinToString("; ")
    }
}
