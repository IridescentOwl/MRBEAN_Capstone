// Dart side of the MRBEAN on-phone bridge (MethodChannel "org.mrbean/engine",
// android/app/src/main/kotlin/.../MainActivity.kt). Screens call only this class.
//
// Typical first launch (online, once):
//   await MrbeanEngine.requestPermissions();
//   await MrbeanEngine.start();
//   await MrbeanEngine.setServer('http://192.168.1.20:8080');
//   final account = await MrbeanEngine.register(fullName: ..., email: ..., phoneNumber: ..., password: ...);
//   // account['role'] is SURVIVOR / RESCUER / ADMIN; for rescuers account['offlineRescuerAccess'] == true.
// After that everything works offline: the engine records, relays and uploads by itself.
//
// Errors arrive as MrbeanException(code), e.g. INVALID_CREDENTIALS, EMAIL_ALREADY_REGISTERED,
// SERVER_UNREACHABLE, RESCUER_NOT_PROVISIONED, SOS_REQUIRES_RUNNING_SERVICE.
import 'dart:convert';

import 'package:flutter/services.dart';

class MrbeanException implements Exception {
  MrbeanException(this.code, [this.message]);

  final String code;
  final String? message;

  @override
  String toString() => 'MrbeanException($code${message == null ? '' : ': $message'})';
}

class MrbeanEngine {
  MrbeanEngine._();

  static const MethodChannel _channel = MethodChannel('org.mrbean/engine');

  static Future<dynamic> _call(String method, [Map<String, dynamic>? arguments]) async {
    try {
      final String? json = await _channel.invokeMethod<String>(method, arguments);
      return json == null ? null : jsonDecode(json);
    } on PlatformException catch (e) {
      throw MrbeanException(e.code, e.message);
    }
  }

  static Future<Map<String, dynamic>> _object(String method, [Map<String, dynamic>? arguments]) async =>
      Map<String, dynamic>.from((await _call(method, arguments)) as Map);

  static Future<List<dynamic>> _list(String method, [Map<String, dynamic>? arguments]) async =>
      List<dynamic>.from((await _call(method, arguments)) as List);

  // ---- Phone setup -------------------------------------------------------------------------------

  /// Location, Bluetooth, nearby Wi-Fi and notifications. Returns {granted: bool, missing: [...]}.
  static Future<Map<String, dynamic>> requestPermissions() => _object('requestPermissions');

  /// Opens the system battery-optimisation list so the user can exempt MRBEAN.
  static Future<void> openBatterySettings() => _call('openBatterySettings');

  // ---- Mesh engine (works offline) ----------------------------------------------------------------

  /// Starts the foreground mesh service. Call on every app open (the service does not restart after reboot).
  static Future<void> start() => _call('start');

  static Future<void> stop() => _call('stop');

  /// Metadata only: running, role (HEAD/MEMBER/ELECTING/STOPPED), directPeers, records, pendingUpload,
  /// receipts, serverConfigured, rescuer, neighborSos, ownSos, lastUpload. Poll every ~2 s.
  static Future<Map<String, dynamic>> status() => _object('status');

  /// Raises an SOS: the current location and battery only (no text, no open/close; press again for a new SOS).
  /// It spreads through the mesh, and directly connected phones are alerted a fixed number of times.
  static Future<void> sos() => _call('sos');

  /// Rescuer, offline: everything this phone collected from the mesh, decrypted (SOS first).
  /// {total, items: [{id, sourceFingerprint, kind, sequence, sos, eventId, plaintext}]}.
  /// plaintext formats: mesh_engine/docs/engine-api.md.
  static Future<Map<String, dynamic>> rescuerSnapshot() => _object('rescuerSnapshot');

  // ---- Server account (online once; the session then works offline) -------------------------------

  /// Server root, e.g. http://192.168.1.20:8080 (the laptop on the same Wi-Fi).
  static Future<void> setServer(String baseUrl) => _call('setServer', {'baseUrl': baseUrl});

  /// First-time sign-up (phone number, email and password required). Links this phone and configures
  /// automatic upload. The role is always SURVIVOR until an admin changes it.
  static Future<Map<String, dynamic>> register({
    required String fullName,
    required String email,
    required String phoneNumber,
    required String password,
    Map<String, String>? medical,
  }) =>
      _object('register', {
        'fields': jsonEncode({
          'fullName': fullName,
          'email': email,
          'phoneNumber': phoneNumber,
          'password': password,
          if (medical != null) 'medical': medical,
        }),
      });

  /// identifier = email or phone number. Rescuers also receive their offline decryption grant here.
  static Future<Map<String, dynamic>> login(String identifier, String password) =>
      _object('login', {'identifier': identifier, 'password': password});

  /// Re-reads the role from the server (promotion gives offline access, demotion removes it).
  static Future<Map<String, dynamic>> refresh() => _object('refresh');

  static Future<void> logout({bool removeAccess = false}) => _call('logout', {'removeAccess': removeAccess});

  /// Stored session (works offline): {loggedIn, role, user, expiresAt}.
  static Future<Map<String, dynamic>> session() => _object('session');

  // ---- Rescuer views from the server (online, RESCUER/ADMIN only) ---------------------------------

  static Future<List<dynamic>> rescuerSurvivors({bool sosOnly = false}) =>
      _list('rescuer', {'path': sosOnly ? 'survivors?sosOnly=true' : 'survivors'});

  static Future<Map<String, dynamic>> rescuerSurvivor(String sourceFingerprint) =>
      _object('rescuer', {'path': 'survivors/$sourceFingerprint'});

  /// Every SOS, newest first: [{eventId, sourceFingerprint, person, createdMillis, latitude, longitude, batteryPercent, uploads}]
  static Future<List<dynamic>> rescuerSos() => _list('rescuer', {'path': 'sos'});

  /// [{sourceFingerprint, latitude, longitude, weight (3 = raised an SOS, else 1), sos, fixTimeMillis}]
  static Future<List<dynamic>> rescuerHeatmap() => _list('rescuer', {'path': 'heatmap'});

  static Future<Map<String, dynamic>> rescuerStats() => _object('rescuer', {'path': 'stats'});
}
