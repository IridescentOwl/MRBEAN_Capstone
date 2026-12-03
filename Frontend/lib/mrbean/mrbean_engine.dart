import 'dart:convert';

import 'package:flutter/services.dart';

import '../data/models/mrbean_models.dart';

/// A bridge failure. [code] is the engine's or server's upper-case error code.
class MrbeanException implements Exception {
  MrbeanException(this.code, [this.message]);

  final String code;
  final String? message;

  @override
  String toString() => 'MrbeanException($code)';
}

/// The only class that talks to the native side (MethodChannel "org.mrbean/engine").
class MrbeanEngine {
  MrbeanEngine([this._channel = const MethodChannel('org.mrbean/engine')]);

  final MethodChannel _channel;

  Future<String> _raw(String method, [Map<String, Object?>? arguments]) async {
    try {
      return await _channel.invokeMethod<String>(method, arguments) ?? 'null';
    } on PlatformException catch (e) {
      throw MrbeanException(e.code, e.message);
    } on MissingPluginException {
      throw MrbeanException('UNSUPPORTED_DEVICE');
    }
  }

  Future<Map<String, dynamic>> _object(String method, [Map<String, Object?>? arguments]) async {
    final Object? value = _decode(await _raw(method, arguments));
    if (value is Map<String, dynamic>) return value;
    throw MrbeanException('UNEXPECTED_RESPONSE');
  }

  Future<List<Map<String, dynamic>>> _list(String path) async {
    final Object? value = _decode(await _raw('rescuer', {'path': path}));
    if (value is List) return value.whereType<Map<String, dynamic>>().toList();
    throw MrbeanException('UNEXPECTED_RESPONSE');
  }

  Object? _decode(String json) {
    try {
      return jsonDecode(json);
    } on FormatException {
      throw MrbeanException('UNEXPECTED_RESPONSE');
    }
  }

  // Phone setup
  Future<List<String>> requestPermissions() async {
    final result = await _object('requestPermissions');
    return (result['missing'] as List? ?? const []).whereType<String>().toList();
  }

  Future<void> openBatterySettings() => _raw('openBatterySettings');

  /// Battery and last known position of this phone, shaped like an observation.
  Future<Map<String, dynamic>> device() => _object('device');

  // Mesh engine (works offline)
  Future<void> start() => _raw('start');

  Future<void> stop() => _raw('stop');

  Future<MeshStatus> status() async => MeshStatus.fromJson(await _object('status'));

  Future<String?> sourceFingerprint() async => (await _object('identity'))['sourceFingerprint'] as String?;

  Future<void> sos() => _raw('sos');

  /// The undecoded snapshot, so a large one can be parsed away from the UI thread.
  Future<String> rescuerSnapshotJson() => _raw('rescuerSnapshot');

  Future<void> notifySos(String title, String body) => _raw('notifySos', {'title': title, 'body': body});

  // Server account
  Future<String?> serverUrl() async => (await _object('server'))['baseUrl'] as String?;

  Future<void> setServer(String baseUrl) => _raw('setServer', {'baseUrl': baseUrl});

  Future<LoginResult> register(Map<String, Object?> fields) async =>
      LoginResult.fromJson(await _object('register', {'fields': jsonEncode(fields)}));

  Future<LoginResult> login(String identifier, String password) async =>
      LoginResult.fromJson(await _object('login', {'identifier': identifier, 'password': password}));

  Future<LoginResult> refresh() async => LoginResult.fromJson(await _object('refresh'));

  Future<void> logout({bool removeAccess = false}) => _raw('logout', {'removeAccess': removeAccess});

  Future<Session> session() async => Session.fromJson(await _object('session'));

  // Rescuer views from the server
  Future<List<Map<String, dynamic>>> rescuerSurvivors() => _list('survivors');

  Future<List<Map<String, dynamic>>> rescuerSos() => _list('sos');
}
