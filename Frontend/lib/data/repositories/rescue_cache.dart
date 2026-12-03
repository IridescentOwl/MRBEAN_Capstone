import 'dart:convert';
import 'dart:math';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:hive_flutter/hive_flutter.dart';

import '../rescue_data.dart';

/// Where the rescuer's picture survives a restart. It holds names and medical data.
abstract class RescueStore {
  Future<RescueData> load();
  Future<void> save(RescueData data);
  Future<void> clear();
}

/// An encrypted Hive box; its key is kept in the Android Keystore-backed secure storage.
class EncryptedRescueStore implements RescueStore {
  static const _boxName = 'rescuer_cache';
  static const _keyName = 'mrbean.rescuerCacheKey';
  final _secure = const FlutterSecureStorage(aOptions: AndroidOptions(encryptedSharedPreferences: true));
  Box<String>? _box;

  Future<Box<String>> _open() async {
    final existing = _box;
    if (existing != null && existing.isOpen) return existing;
    var key = await _secure.read(key: _keyName);
    if (key == null) {
      final random = Random.secure();
      key = base64Encode(List<int>.generate(32, (_) => random.nextInt(256)));
      await _secure.write(key: _keyName, value: key);
    }
    return _box = await Hive.openBox<String>(_boxName, encryptionCipher: HiveAesCipher(base64Decode(key)));
  }

  @override
  Future<RescueData> load() async {
    try {
      final json = (await _open()).get('data');
      return json == null ? RescueData() : RescueData.fromJson(json);
    } catch (_) {
      // An unreadable cache is only a cache: the mesh and the server can fill it again.
      return RescueData();
    }
  }

  @override
  Future<void> save(RescueData data) async => (await _open()).put('data', data.toJson());

  @override
  Future<void> clear() async => (await _open()).clear();
}
