package com.example.mrbean_disaster_management

import android.content.Context
import org.mrbean.client.AppEngine
import org.mrbean.client.SessionStore
import org.mrbean.engine.MeshApi
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * MeshApi seen synchronously by the account manager (which runs on a background thread, never the UI thread).
 */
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
 * Login session in app-private SharedPreferences. The token only reads rescuer views and fetches grants;
 * automatic upload never uses it. (A capstone simplification: not hardware-encrypted.)
 */
class PreferencesSession(context: Context) : SessionStore {
    private val prefs = context.getSharedPreferences("mrbean-session", Context.MODE_PRIVATE)

    override fun get(key: String): String? = prefs.getString(key, null)

    override fun put(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }
}
