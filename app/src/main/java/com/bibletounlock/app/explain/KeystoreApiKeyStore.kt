package com.bibletounlock.app.explain

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext

/**
 * Encrypts the key with one that never leaves the phone's Keystore. The file is also excluded from backups
 * (res/xml), where it could not be decrypted anyway.
 */
class KeystoreApiKeyStore(context: Context) : ApiKeyStore {
    private val prefs by lazy { context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE) }
    private val present = MutableStateFlow<KeyStatus?>(null)

    override val status: Flow<KeyStatus> = present.filterNotNull()
        .onStart { if (present.value == null) present.value = stored() }
        .flowOn(Dispatchers.IO)

    override suspend fun read(): String? = withContext(Dispatchers.IO) { decrypt() }

    override suspend fun save(key: String) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secret()) }
        val sealed = cipher.iv + cipher.doFinal(key.toByteArray())
        prefs.edit(commit = true) {
            putString(ENTRY, Base64.encodeToString(sealed, Base64.NO_WRAP))
            remove(REJECTED)
        }
        present.value = KeyStatus.READY
    }

    override suspend fun markRejected() = withContext(Dispatchers.IO) {
        prefs.edit(commit = true) { putBoolean(REJECTED, true) }
        present.value = stored()
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        prefs.edit(commit = true) { clear() }
        present.value = KeyStatus.NONE
    }

    private fun stored(): KeyStatus = when {
        decrypt() == null -> KeyStatus.NONE
        prefs.getBoolean(REJECTED, false) -> KeyStatus.REJECTED
        else -> KeyStatus.READY
    }

    /** Null when nothing is stored, or when it can no longer be read, in which case the reader is asked for it again. */
    private fun decrypt(): String? = runCatching {
        val sealed = Base64.decode(prefs.getString(ENTRY, null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, sealed, 0, IV_BYTES))
        String(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES))
    }.getOrNull()

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val FILE = "explainer"
        const val ENTRY = "key"
        const val REJECTED = "rejected"
        const val ALIAS = "explainer"
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
