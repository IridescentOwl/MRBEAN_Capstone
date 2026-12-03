import 'package:flutter/foundation.dart';

import '../data/models/mrbean_models.dart';
import '../mrbean/mrbean_engine.dart';

class SessionViewModel extends ChangeNotifier {
  SessionViewModel(this.engine) {
    load();
  }

  final MrbeanEngine engine;

  /// Null until the stored session has been read.
  Session? session;
  String? notice;

  /// Reads the stored session; works with no network.
  Future<void> load() async {
    try {
      session = await engine.session();
    } on MrbeanException {
      session = const Session(loggedIn: false);
    }
    notifyListeners();
  }

  Future<void> login(String identifier, String password) async =>
      _entered(await engine.login(identifier, password));

  Future<void> register(Map<String, Object?> fields) async => _entered(await engine.register(fields));

  Future<void> refreshRole() async => _entered(await engine.refresh());

  Future<void> _entered(LoginResult result) async {
    notice = isRescuerRole(result.role)
        ? (result.offlineRescuerAccess ? 'Offline rescuer access is ready.' : 'Offline rescuer access is not ready.')
        : null;
    await load();
  }

  Future<void> logout({bool removeAccess = false}) async {
    await engine.logout(removeAccess: removeAccess);
    await load();
  }
}
