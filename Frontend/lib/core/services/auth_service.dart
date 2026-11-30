import 'package:flutter_secure_storage/flutter_secure_storage.dart';

class AuthService {
  final FlutterSecureStorage _storage = const FlutterSecureStorage();

  Future<void> login(String name, String role) async {
    await _storage.write(key: 'isLoggedIn', value: 'true');
    await _storage.write(key: 'userName', value: name);
    await _storage.write(key: 'userRole', value: role);
  }

  Future<void> logout() async {
    await _storage.deleteAll();
  }

  Future<bool> isLoggedIn() async {
    final val = await _storage.read(key: 'isLoggedIn');
    return val == 'true';
  }

  Future<String> getUserRole() async {
    final val = await _storage.read(key: 'userRole');
    return val ?? 'survivor';
  }
}