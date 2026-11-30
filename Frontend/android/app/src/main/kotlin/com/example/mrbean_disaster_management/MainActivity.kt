package com.example.mrbean_disaster_management

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import org.mrbean.client.AccountManager
import org.mrbean.client.ServerClient
import org.mrbean.engine.MeshApi
import java.util.concurrent.Executors

/**
 * The on-phone "offline backend" bridge (mesh_engine/docs/system-architecture.md section 2):
 * MethodChannel "org.mrbean/engine" -> MeshApi (mesh engine) and AccountManager (server login, sealed grant).
 * Every result is a JSON string; every failure is a PlatformException whose code is the engine/server code.
 * Dart wrapper: lib/mrbean/mrbean_engine.dart.
 */
class MainActivity : FlutterActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var api: MeshApi
    private var pendingPermissions: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        api = MeshApi(applicationContext)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL).setMethodCallHandler(::handle)
    }

    private fun handle(call: MethodCall, result: MethodChannel.Result) {
        val engine = MeshApi.Callback { json, error -> reply(result, json, error, null) }
        when (call.method) {
            // Mesh engine (works offline).
            "start" -> api.start(engine)
            "stop" -> api.stop(engine)
            "status" -> api.status(engine)
            "identity" -> api.identity(engine)
            "sos" -> api.sos(engine)
            "rescuerSnapshot" -> api.rescuerSnapshot(engine)
            "requestPermissions" -> askPermissions(result)
            "openBatterySettings" -> {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                result.success("{\"opened\":true}")
            }
            // Server account (needs network once; the session then works offline).
            "setServer" -> {
                val url = call.argument<String>("baseUrl") ?: ""
                if (!url.matches(Regex("https?://[A-Za-z0-9.:\\[\\]_-]{1,200}"))) {
                    result.error("SERVER_URL_INVALID", "Expected http(s)://host:port", null)
                } else {
                    PreferencesSession(this).put(SERVER_URL, url)
                    result.success("{\"baseUrl\":\"$url\"}")
                }
            }
            "register" -> account(result) { it.register(call.argument<String>("fields") ?: "{}") }
            "login" -> account(result) { it.login(call.argument<String>("identifier") ?: "", call.argument<String>("password") ?: "") }
            "refresh" -> account(result) { it.refresh() }
            "logout" -> account(result) { it.logout(call.argument<Boolean>("removeAccess") ?: false) }
            "session" -> account(result) { it.sessionJson() }
            "rescuer" -> account(result) { it.rescuer(call.argument<String>("path") ?: "") }
            else -> result.notImplemented()
        }
    }

    /** Runs an AccountManager call on the background thread; network and engine waits never block the UI. */
    private fun account(result: MethodChannel.Result, work: (AccountManager) -> String) {
        io.execute {
            try {
                reply(result, work(accounts()), null, null)
            } catch (failure: AccountManager.AccountException) {
                reply(result, null, failure.code, failure.message)
            } catch (failure: IllegalStateException) {
                reply(result, null, failure.message ?: "SERVER_URL_NOT_SET", "Call setServer first")
            }
        }
    }

    private fun accounts(): AccountManager {
        val session = PreferencesSession(this)
        val base = session.get(SERVER_URL) ?: throw IllegalStateException("SERVER_URL_NOT_SET")
        return AccountManager(ServerClient(base), MeshApiEngine(api), session, "${Build.MANUFACTURER} ${Build.MODEL}", appVersion())
    }

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
    } catch (missing: PackageManager.NameNotFoundException) {
        "unknown"
    }

    private fun reply(result: MethodChannel.Result, json: String?, error: String?, message: String?) {
        main.post { if (error == null) result.success(json) else result.error(error, message ?: error, null) }
    }

    /** Location (GPS needs fine), Bluetooth scan/connect/advertise (12+), nearby Wi-Fi and notifications (13+). */
    private fun askPermissions(result: MethodChannel.Result) {
        val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) {
            wanted += listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            wanted += listOf(Manifest.permission.NEARBY_WIFI_DEVICES, Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            result.success("{\"granted\":true,\"missing\":[]}")
            return
        }
        pendingPermissions?.error("PERMISSION_REQUEST_REPLACED", "A newer request replaced this one", null)
        pendingPermissions = result
        requestPermissions(missing.toTypedArray(), PERMISSIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSIONS) return
        val denied = permissions.filterIndexed { i, _ -> grantResults.getOrNull(i) != PackageManager.PERMISSION_GRANTED }
        val json = denied.joinToString(",", "[", "]") { "\"$it\"" }
        pendingPermissions?.success("{\"granted\":${denied.isEmpty()},\"missing\":$json}")
        pendingPermissions = null
    }

    companion object {
        const val CHANNEL = "org.mrbean/engine"
        const val SERVER_URL = "mrbean.server.baseUrl"
        private const val PERMISSIONS = 4101
    }
}
