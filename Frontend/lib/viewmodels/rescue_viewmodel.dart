import 'dart:async';

import 'package:flutter/foundation.dart';

import '../data/repositories/rescue_cache.dart';
import '../data/rescue_data.dart';
import '../mrbean/mrbean_engine.dart';

/// The rescuer's merged picture from the mesh (offline) and the server (online).
class RescueViewModel extends ChangeNotifier {
  RescueViewModel(this.engine, this.store);

  final MrbeanEngine engine;
  final RescueStore store;

  RescueData data = RescueData();
  DateTime? lastScan, lastServer;
  bool scanning = false, serverOffline = false;
  MrbeanException? scanError, serverError;

  /// SOS found since the banner was last dismissed.
  int unseenSos = 0;

  bool _loaded = false, _active = false;

  /// Bumped by [forget]; an answer that was already on its way must not refill the cleared cache.
  int _generation = 0;
  String? _ownFingerprint;
  Timer? _serverTimer;
  int _lastRecords = -1;
  DateTime? _lastAutoScan;

  List<SosEvent> get sosNewestFirst =>
      data.sos.values.toList()..sort((a, b) => (b.raisedMillis ?? 0).compareTo(a.raisedMillis ?? 0));

  int get openSosCount => data.sos.values.where((e) => e.triage == Triage.open).length;

  Future<void> activate() async {
    if (_active) return;
    _active = true;
    if (!_loaded) {
      data = await store.load();
      _loaded = true;
      notifyListeners();
    }
    _serverTimer?.cancel();
    _serverTimer = Timer.periodic(const Duration(seconds: 30), (_) => refreshServer());
    unawaited(refreshServer());
  }

  void deactivate() {
    _active = false;
    _serverTimer?.cancel();
  }

  /// New records arrived on this phone: read them, at most once every 30 seconds.
  void onMeshRecords(int records, bool provisioned) {
    if (!_active || !_loaded || !provisioned || records <= _lastRecords || scanning) return;
    final now = DateTime.now();
    if (_lastAutoScan != null && now.difference(_lastAutoScan!) < const Duration(seconds: 30)) return;
    _lastAutoScan = now;
    _lastRecords = records;
    scheduleMicrotask(scan);
  }

  Future<String?> _own() async => _ownFingerprint ??= await engine.sourceFingerprint();

  Future<void> scan() async {
    if (scanning) return;
    scanning = true;
    scanError = null;
    notifyListeners();
    try {
      final generation = _generation;
      final own = await _own();
      final json = await engine.rescuerSnapshotJson();
      final snapshot = await compute(Snapshot.parse, json);
      await _apply(generation, () => data.mergeSnapshot(snapshot, ownFingerprint: own));
      lastScan = DateTime.now();
    } on MrbeanException catch (e) {
      scanError = e;
    } on FormatException {
      scanError = MrbeanException('UNEXPECTED_RESPONSE');
    } finally {
      scanning = false;
      notifyListeners();
    }
  }

  Future<void> refreshServer() async {
    final generation = _generation;
    try {
      final own = await _own();
      final survivors = await engine.rescuerSurvivors();
      final sos = await engine.rescuerSos();
      await _apply(generation, () => data.mergeServer(survivors, sos, ownFingerprint: own));
      lastServer = DateTime.now();
      serverOffline = false;
      serverError = null;
    } on MrbeanException catch (e) {
      serverOffline = e.code == 'SERVER_UNREACHABLE';
      serverError = serverOffline ? null : e;
    }
    notifyListeners();
  }

  Future<void> _apply(int generation, List<SosEvent> Function() merge) async {
    if (generation != _generation) return;
    final firstSync = data.sos.isEmpty && data.survivors.isEmpty;
    final added = merge();
    await store.save(data);
    final dayAgo = DateTime.now().millisecondsSinceEpoch - const Duration(days: 1).inMilliseconds;
    final recent = added.where((e) => (e.raisedMillis ?? 0) > dayAgo).length;
    if (firstSync && added.isNotEmpty) {
      await engine.notifySos('MRBEAN', '${added.length} SOS already collected');
    } else if (recent > 0) {
      unseenSos += recent;
      // No names or positions on a lock screen.
      await engine.notifySos('New SOS', '$recent new SOS. Open MRBEAN for details.');
    }
  }

  void dismissAlert() {
    unseenSos = 0;
    notifyListeners();
  }

  Future<void> setTriage(SosEvent event, Triage triage) async {
    event.triage = triage;
    notifyListeners();
    await store.save(data);
  }

  /// Removes the cached survivor data (logout with "remove offline access", or loss of the rescuer role).
  Future<void> forget() async {
    deactivate();
    _generation++;
    data = RescueData();
    _loaded = false;
    _lastRecords = -1;
    unseenSos = 0;
    lastScan = lastServer = null;
    await store.clear();
    notifyListeners();
  }

  @override
  void dispose() {
    _serverTimer?.cancel();
    super.dispose();
  }
}
