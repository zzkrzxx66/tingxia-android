package com.tingxia.app.ximalaya

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.github.marckuku.listentime.core.account.AccountSnapshot
import io.github.marckuku.listentime.core.account.AccountSnapshotCodec
import io.github.marckuku.listentime.core.account.AccountStore
import io.github.marckuku.listentime.core.model.XmlyException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * AES-256-GCM authenticated, all-or-nothing private Ximalaya account snapshot store
 * backed by AndroidKeyStore (adapted from Listen Time's KeystoreAccountStore).
 */
class KeystoreAccountStore(
    context: Context,
    private val keyAlias: String = KEY_ALIAS,
) : AccountStore {
    private val base = File(context.noBackupFilesDir, "ximalaya_accounts.enc")
    private val file = AtomicFile(base)
    private fun exists() = base.exists() || File(base.path + ".bak").exists()

    override suspend fun read(): AccountSnapshot = withContext(Dispatchers.IO) {
        if (!exists()) return@withContext AccountSnapshot()
        val encoded = try {
            readEncoded()
        } catch (_: IOException) {
            throw XmlyException("account_read_failed")
        }
        if (encoded.size !in 30..MAX_FILE_BYTES || encoded[0] != FORMAT_VERSION) {
            return@withContext unreadable()
        }
        val plaintext = when (val result = decrypt(encoded)) {
            is DecryptOutcome.Ok -> result.plaintext
            DecryptOutcome.Corrupt -> return@withContext unreadable()
        }
        try {
            AccountSnapshotCodec.decode(plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    override suspend fun write(snapshot: AccountSnapshot) = withContext(Dispatchers.IO) {
        var output: FileOutputStream? = null
        try {
            val plaintext = AccountSnapshotCodec.encode(snapshot)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(create = !exists()))
            cipher.updateAAD(AAD)
            val ciphertext = try {
                cipher.doFinal(plaintext)
            } finally {
                plaintext.fill(0)
            }
            require(cipher.iv.size == 12 && ciphertext.size + 13 <= MAX_FILE_BYTES)
            output = file.startWrite()
            output.write(byteArrayOf(FORMAT_VERSION))
            output.write(cipher.iv)
            output.write(ciphertext)
            file.finishWrite(output)
            output = null
            val expected = byteArrayOf(FORMAT_VERSION) + cipher.iv + ciphertext
            check(
                file.openRead().use { input ->
                    val actual = ByteArray(expected.size)
                    var offset = 0
                    while (offset < actual.size) {
                        val count = input.read(actual, offset, actual.size - offset)
                        check(count > 0)
                        offset += count
                    }
                    actual.contentEquals(expected) && input.read() == -1
                },
            )
        } catch (_: Exception) {
            output?.let(file::failWrite)
            throw XmlyException("account_write_failed")
        }
    }

    private fun readEncoded(): ByteArray = file.openRead().use { input ->
        val buffer = ByteArray(8192)
        ByteArrayOutputStream().use { output ->
            while (output.size() <= MAX_FILE_BYTES) {
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    }

    private sealed interface DecryptOutcome {
        class Ok(val plaintext: ByteArray) : DecryptOutcome
        data object Corrupt : DecryptOutcome
    }

    /**
     * Distinguishes deterministic ciphertext/key invalidation (safe to quarantine as `.corrupt`)
     * from transient AndroidKeyStore/TEE failures (must preserve the encrypted file and throw
     * for retry without wiping the user's session).
     */
    private fun decrypt(encoded: ByteArray): DecryptOutcome = try {
        val secretKey = findExistingKey() ?: return DecryptOutcome.Corrupt
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, encoded, 1, 12))
        cipher.updateAAD(AAD)
        DecryptOutcome.Ok(cipher.doFinal(encoded, 13, encoded.size - 13))
    } catch (_: AEADBadTagException) {
        DecryptOutcome.Corrupt
    } catch (_: KeyPermanentlyInvalidatedException) {
        DecryptOutcome.Corrupt
    } catch (e: ProviderException) {
        throw XmlyException("account_read_failed", cause = e)
    } catch (e: KeyStoreException) {
        throw XmlyException("account_read_failed", cause = e)
    } catch (e: GeneralSecurityException) {
        throw XmlyException("account_read_failed", cause = e)
    } catch (e: IOException) {
        throw XmlyException("account_read_failed", cause = e)
    }

    private fun unreadable(): AccountSnapshot {
        setAside(base, base.path + ".corrupt")
        setAside(File(base.path + ".bak"), base.path + ".bak.corrupt")
        return AccountSnapshot()
    }

    private fun setAside(file: File, path: String) {
        if (!file.exists()) return
        var target = File(path)
        var index = 2
        while (target.exists()) {
            target = File("$path.$index")
            index++
        }
        check(file.renameTo(target)) { "cannot set aside $file" }
    }

    private fun findExistingKey(): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(keyAlias, null) as? SecretKey
    }

    private fun key(create: Boolean): SecretKey {
        val existing = findExistingKey()
        if (existing != null) return existing
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val KEY_ALIAS = "tingxia.ximalaya.accounts.v1"
        const val FORMAT_VERSION: Byte = 1
        const val MAX_FILE_BYTES = 16 * 1024 * 1024
        val AAD = "com.tingxia.app/ximalaya/accounts/v1".toByteArray(Charsets.UTF_8)
    }
}
