package com.example.mrbean_disaster_management

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.mrbean.client.AppEngine
import org.mrbean.client.SessionStore
import org.mrbean.engine.MeshApi
import java.security.KeyStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** MeshApi seen synchronously by the account manager. Only ever called from a background thread. */
class MeshApiEngine(private val api: MeshApi) : AppEngine {
    private fun call(block: (MeshApi.Callback) -> Unit): String {
        val latch = CountDownLatch(1)
        var json: String? = null
        var error: String? = null
        block(MeshApi.Callback { result, failure ->
            json = result
            error = failure
            latch.countDown()
        })
        if (!latch.await(30, TimeUnit.SECONDS)) throw AppEngine.EngineException("ENGINE_TIMEOUT")
        error?.let { throw AppEngine.EngineException(it) }
        return json ?: "{}"
    }

    override fun identityJson(): String = call { api.identity(it) }

    override fun configureServer(url: String, token: String) {
        call { api.configureServer(url, token, it) }
    }

    override fun importGrant(grant: ByteArray) {
        call { api.importGrant(grant, it) }
    }

    override fun removeRescuerAccess() {
        call { api.removeRescuerAccess(it) }
    }
}

/**
 * Login session and server address in app-private preferences, each value encrypted with an
 * AES-GCM key that never leaves the Android Keystore. A value that cannot be decrypted reads as absent.
 */
class KeystoreSession(context: Context) : SessionStore {
    private val prefs = context.getSharedPreferences("mrbean-session", Context.MODE_PRIVATE)

    override fun get(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
            cipher.updateAAD(key.toByteArray())
            String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH), Charsets.UTF_8)
        } catch (unreadable: Exception) {
            null
        }
    }

    override fun put(key: String, value: String?) {
        val edit = prefs.edit()
        if (value == null) {
            edit.remove(key)
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secret())
            cipher.updateAAD(key.toByteArray())
            val sealed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            edit.putString(key, Base64.encodeToString(sealed, Base64.NO_WRAP))
        }
        edit.apply()
    }

    private fun secret(): SecretKey = synchronized(LOCK) {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as SecretKey?) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        val LOCK = Any()
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "mrbean-session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
