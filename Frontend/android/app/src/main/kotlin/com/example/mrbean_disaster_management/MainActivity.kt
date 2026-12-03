package com.example.mrbean_disaster_management

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray
import org.json.JSONObject
import org.mrbean.client.AccountManager
import org.mrbean.client.ServerClient
import org.mrbean.engine.MeshApi
import java.util.concurrent.Executors

/**
 * MethodChannel "org.mrbean/engine" -> MeshApi (mesh engine) and AccountManager (server login, rescuer reads).
 * Every result is a JSON string; every failure is a PlatformException whose code is the engine or server code.
 * Nothing here logs arguments or results. Dart side: lib/mrbean/mrbean_engine.dart.
 */
class MainActivity : FlutterActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var api: MeshApi
    private lateinit var store: KeystoreSession
    private var pendingPermissions: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        api = MeshApi(applicationContext)
        store = KeystoreSession(applicationContext)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL).setMethodCallHandler(::handle)
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun handle(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "start" -> engine(result) { api.start(it) }
            "stop" -> engine(result) { api.stop(it) }
            "status" -> engine(result) { api.status(it) }
            "identity" -> engine(result) { api.identity(it) }
            "sos" -> engine(result) { api.sos(it) }
            "rescuerSnapshot" -> engine(result, SNAPSHOT_TIMEOUT_MS) { api.rescuerSnapshot(it) }
            "device" -> result.success(deviceState())
            "requestPermissions" -> askPermissions(result)
            "openBatterySettings" -> openBatterySettings(result)
            "notifySos" -> {
                notifySos(call.argument<String>("title") ?: "", call.argument<String>("body") ?: "")
                result.success("{\"shown\":true}")
            }
            "server" -> result.success(JSONObject().put("baseUrl", store.get(SERVER_URL) ?: JSONObject.NULL).toString())
            "setServer" -> {
                val url = (call.argument<String>("baseUrl") ?: "").trim().trimEnd('/')
                if (!url.matches(Regex("https?://[A-Za-z0-9.:\\[\\]_-]{1,200}"))) {
                    result.error("SERVER_URL_INVALID", "Expected http(s)://host:port", null)
                } else {
                    store.put(SERVER_URL, url)
                    result.success(JSONObject().put("baseUrl", url).toString())
                }
            }
            "register" -> account(result) { it.register(call.argument<String>("fields") ?: "{}") }
            "login" -> account(result) { it.login(call.argument<String>("identifier") ?: "", call.argument<String>("password") ?: "") }
            "refresh" -> account(result) { it.refresh() }
            // Reading or clearing the stored session needs no server address.
            "logout" -> account(result, needsServer = false) { it.logout(call.argument<Boolean>("removeAccess") ?: false) }
            "session" -> account(result, needsServer = false) { it.sessionJson() }
            "rescuer" -> account(result) { it.rescuer(call.argument<String>("path") ?: "") }
            else -> result.notImplemented()
        }
    }

    /** One engine call: replies once, on the main thread, with ENGINE_TIMEOUT if the engine never answers. */
    private fun engine(result: MethodChannel.Result, timeoutMs: Long = ENGINE_TIMEOUT_MS, block: (MeshApi.Callback) -> Unit) {
        var done = false
        val timeout = Runnable {
            if (!done) {
                done = true
                result.error("ENGINE_TIMEOUT", "The engine did not answer", null)
            }
        }
        main.postDelayed(timeout, timeoutMs)
        val callback = MeshApi.Callback { json, error ->
            main.post {
                if (!done) {
                    done = true
                    main.removeCallbacks(timeout)
                    if (error == null) result.success(json) else result.error(error, error, null)
                }
            }
        }
        try {
            block(callback)
        } catch (failure: RuntimeException) {
            callback.done(null, "ENGINE_UNAVAILABLE")
        }
    }

    /** Runs an AccountManager call on the background thread; network and engine waits never block the UI. */
    private fun account(result: MethodChannel.Result, needsServer: Boolean = true, work: (AccountManager) -> String) {
        io.execute {
            try {
                val base = store.get(SERVER_URL)
                if (needsServer && base == null) {
                    reply(result, null, "SERVER_URL_NOT_SET", "Set the server address first")
                } else {
                    val manager = AccountManager(
                        ServerClient(base ?: "http://localhost"), MeshApiEngine(api), store,
                        "${Build.MANUFACTURER} ${Build.MODEL}", appVersion(),
                    )
                    reply(result, work(manager), null, null)
                }
            } catch (failure: AccountManager.AccountException) {
                reply(result, null, failure.code, failure.message)
            } catch (failure: Exception) {
                reply(result, null, "UNEXPECTED_RESPONSE", failure.javaClass.simpleName)
            }
        }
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
            result.success(permissionJson(emptyList()))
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
        pendingPermissions?.success(permissionJson(denied))
        pendingPermissions = null
    }

    private fun permissionJson(denied: List<String>): String =
        JSONObject().put("granted", denied.isEmpty()).put("missing", JSONArray(denied)).toString()

    private fun openBatterySettings(result: MethodChannel.Result) {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            result.success("{\"opened\":true}")
        } catch (missing: RuntimeException) {
            result.success("{\"opened\":false}")
        }
    }

    /** This phone's battery and the system's last known fix (no new fix is requested; the age is reported). */
    private fun deviceState(): String {
        val out = JSONObject()
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level >= 0 && scale > 0) {
            out.put("batteryPercent", level * 100 / scale)
            out.put("charging", (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val locations = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locations.getProviders(true).mapNotNull { locations.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let {
                out.put("latitude", it.latitude).put("longitude", it.longitude).put("fixTimeMillis", it.time)
                if (it.hasAccuracy()) out.put("accuracyMeters", it.accuracy.toDouble())
            }
        }
        return out.toString()
    }

    /** Rescuer alert for SOS the app has not shown before. Does nothing if notifications are not allowed. */
    private fun notifySos(title: String, body: String) {
        val notifications = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(
                NotificationChannel(SOS_CHANNEL, "SOS alerts", NotificationManager.IMPORTANCE_HIGH),
            )
            Notification.Builder(this, SOS_CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        notifications.notify(
            SOS_NOTIFICATION,
            builder.setSmallIcon(applicationInfo.icon).setContentTitle(title).setContentText(body)
                .setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build(),
        )
    }

    private companion object {
        const val CHANNEL = "org.mrbean/engine"
        const val SERVER_URL = "mrbean.server.baseUrl"
        const val SOS_CHANNEL = "mrbean-rescuer-sos"
        const val SOS_NOTIFICATION = 7001
        const val PERMISSIONS = 4101
        const val ENGINE_TIMEOUT_MS = 30_000L
        const val SNAPSHOT_TIMEOUT_MS = 130_000L
    }
}
