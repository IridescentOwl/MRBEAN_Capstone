import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../data/models/mrbean_models.dart';
import '../mrbean/mrbean_engine.dart';

/// The mesh engine and this phone's own state. Polls only while [resume]d.
class MeshViewModel extends ChangeNotifier {
  MeshViewModel(this.engine);

  final MrbeanEngine engine;

  MeshStatus status = const MeshStatus();
  Observation? device;
  List<String> missingPermissions = const [];
  MrbeanException? error;

  /// ownSos count and time when the last SOS was requested.
  int? sosBaseline;
  DateTime? sosRequestedAt;

  int _acknowledgedNeighborSos = 0;
  Timer? _timer;
  int _tick = 0;
  bool _busy = false;

  bool get neighborSosAlert => status.neighborSos > _acknowledgedNeighborSos;

  /// True once the engine has stored the SOS that was last requested.
  bool get sosStored => sosBaseline != null && status.ownSos > sosBaseline!;

  /// Ask for permissions, start the mesh and begin polling. Call on every app open while logged in.
  Future<void> startUp() async {
    final prefs = await SharedPreferences.getInstance();
    _acknowledgedNeighborSos = prefs.getInt('neighborSosSeen') ?? 0;
    await startMesh();
    resume();
  }

  Future<void> startMesh() async {
    try {
      missingPermissions = await engine.requestPermissions();
      await engine.start();
      error = null;
    } on MrbeanException catch (e) {
      error = e;
    }
    notifyListeners();
  }

  Future<void> stopMesh() async {
    try {
      await engine.stop();
      error = null;
    } on MrbeanException catch (e) {
      error = e;
    }
    await poll();
  }

  void resume() {
    _timer?.cancel();
    _timer = Timer.periodic(const Duration(seconds: 2), (_) => poll());
    poll();
  }

  void pause() => _timer?.cancel();

  Future<void> poll() async {
    if (_busy) return;
    _busy = true;
    try {
      status = await engine.status();
      if (_tick++ % 5 == 0) await _readDevice();
    } on MrbeanException catch (e) {
      error = e;
    } finally {
      _busy = false;
    }
    notifyListeners();
  }

  Future<void> _readDevice() async {
    final j = await engine.device();
    device = Observation(
      batteryPercent: asInt(j['batteryPercent']),
      charging: j['charging'] as bool?,
      latitude: asDouble(j['latitude']),
      longitude: asDouble(j['longitude']),
      accuracyMeters: asDouble(j['accuracyMeters']),
      fixTimeMillis: asInt(j['fixTimeMillis']),
    );
  }

  /// Requests an SOS from the engine. Throws so the screen never shows success for a failure.
  Future<void> sendSos() async {
    final last = sosRequestedAt;
    // A second slide right away is almost always accidental.
    if (last != null && DateTime.now().difference(last) < const Duration(seconds: 10)) return;
    final before = (await engine.status()).ownSos;
    await engine.sos();
    sosBaseline = before;
    sosRequestedAt = DateTime.now();
    notifyListeners();
    await poll();
  }

  Future<void> acknowledgeNeighborSos() async {
    _acknowledgedNeighborSos = status.neighborSos;
    notifyListeners();
    (await SharedPreferences.getInstance()).setInt('neighborSosSeen', _acknowledgedNeighborSos);
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }
}
