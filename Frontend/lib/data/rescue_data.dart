import 'dart:convert';

import 'models/mrbean_models.dart';

/// What a rescuer knows, merged from the mesh and the server.
///
/// Rules (docs/stage1/roadmap.md, 2F): survivors are keyed by source fingerprint and SOS by event ID;
/// "newer" within one source means a higher record sequence, never a later phone clock; a missing value
/// never replaces a known one; merging only adds, so an empty or failed answer removes nothing.

enum Triage { open, enRoute, rescued, falseAlarm }

class Position {
  const Position({
    required this.latitude,
    required this.longitude,
    this.accuracyMeters,
    this.fixTimeMillis,
    this.sequence,
  });

  final double latitude, longitude;
  final double? accuracyMeters;
  final int? fixTimeMillis, sequence;

  static Position? of(double? lat, double? lon, double? accuracy, int? fixTime, [int? sequence]) =>
      lat == null || lon == null
          ? null
          : Position(
              latitude: lat, longitude: lon, accuracyMeters: accuracy, fixTimeMillis: fixTime, sequence: sequence);

  Map<String, dynamic> toJson() =>
      {'lat': latitude, 'lon': longitude, 'acc': accuracyMeters, 'fix': fixTimeMillis, 'seq': sequence};

  static Position? fromJson(Map<String, dynamic>? j) => j == null
      ? null
      : of(asDouble(j['lat']), asDouble(j['lon']), asDouble(j['acc']), asInt(j['fix']), asInt(j['seq']));
}

class Survivor {
  Survivor(this.fingerprint);

  final String fingerprint;
  UserSummary? person;
  int? batteryPercent, batterySequence, reportedMillis, reportedSequence, receivedAtMillis;
  bool? charging;
  Position? position;
  int serverSosTotal = 0;
  bool mesh = false, server = false;

  String get displayName => person?.fullName ?? 'Survivor ·${fingerprint.substring(0, fingerprint.length.clamp(0, 6))}';

  /// A server position carries no record sequence, so between the two sources the later GPS fix wins.
  void offerPosition(Position? candidate) {
    if (candidate == null) return;
    final current = position;
    if (current == null) {
      position = candidate;
    } else if (candidate.sequence != null && current.sequence != null) {
      if (candidate.sequence! >= current.sequence!) position = candidate;
    } else if ((candidate.fixTimeMillis ?? 0) > (current.fixTimeMillis ?? 0)) {
      position = candidate;
    }
  }

  void offerBattery(int? percent, bool? isCharging, int? sequence) {
    if (percent == null || sequence == null || sequence < (batterySequence ?? -1)) return;
    batteryPercent = percent;
    charging = isCharging ?? (sequence == batterySequence ? charging : null);
    batterySequence = sequence;
  }

  void offerReported(int? millis, int? sequence) {
    if (millis == null || sequence == null || sequence < (reportedSequence ?? -1)) return;
    reportedMillis = millis;
    reportedSequence = sequence;
  }

  Map<String, dynamic> toJson() => {
        'fp': fingerprint,
        'person': person?.toJson(),
        'bat': batteryPercent,
        'batSeq': batterySequence,
        'chg': charging,
        'pos': position?.toJson(),
        'rep': reportedMillis,
        'repSeq': reportedSequence,
        'recv': receivedAtMillis,
        'sos': serverSosTotal,
        'mesh': mesh,
        'server': server,
      };

  static Survivor fromJson(Map<String, dynamic> j) {
    final person = asMap(j['person']);
    return Survivor(j['fp'] as String)
      ..person = person == null ? null : UserSummary.fromJson(person)
      ..batteryPercent = asInt(j['bat'])
      ..batterySequence = asInt(j['batSeq'])
      ..charging = j['chg'] as bool?
      ..position = Position.fromJson(asMap(j['pos']))
      ..reportedMillis = asInt(j['rep'])
      ..reportedSequence = asInt(j['repSeq'])
      ..receivedAtMillis = asInt(j['recv'])
      ..serverSosTotal = asInt(j['sos']) ?? 0
      ..mesh = j['mesh'] == true
      ..server = j['server'] == true;
  }
}

class SosEvent {
  SosEvent(this.eventId, this.fingerprint);

  final String eventId, fingerprint;
  int? raisedMillis, batteryPercent, uploads;
  Position? position;
  bool mesh = false, server = false;
  Triage triage = Triage.open;

  Map<String, dynamic> toJson() => {
        'id': eventId,
        'fp': fingerprint,
        'raised': raisedMillis,
        'bat': batteryPercent,
        'uploads': uploads,
        'pos': position?.toJson(),
        'mesh': mesh,
        'server': server,
        'triage': triage.name,
      };

  static SosEvent fromJson(Map<String, dynamic> j) => SosEvent(j['id'] as String, j['fp'] as String)
    ..raisedMillis = asInt(j['raised'])
    ..batteryPercent = asInt(j['bat'])
    ..uploads = asInt(j['uploads'])
    ..position = Position.fromJson(asMap(j['pos']))
    ..mesh = j['mesh'] == true
    ..server = j['server'] == true
    ..triage = Triage.values.asNameMap()[j['triage']] ?? Triage.open;
}

class SnapshotItem {
  const SnapshotItem({required this.fingerprint, required this.sequence, this.eventId, this.observation});

  final String fingerprint;
  final int sequence;
  final String? eventId;
  final Observation? observation;
}

class Snapshot {
  const Snapshot(this.items, {this.unreadable = 0});

  final List<SnapshotItem> items;
  final int unreadable;

  /// Top-level so it can run in a background isolate.
  static Snapshot parse(String json) {
    final decoded = jsonDecode(json) as Map<String, dynamic>;
    final items = <SnapshotItem>[];
    var unreadable = 0;
    for (final raw in (decoded['items'] as List? ?? const [])) {
      final item = asMap(raw);
      final fingerprint = asString(item?['sourceFingerprint']);
      final plaintext = item?['plaintext'] as String?;
      if (fingerprint == null || (plaintext?.startsWith('TEST_ONLY SYNTHETIC') ?? false)) continue;
      final observation = Observation.parse(plaintext);
      if (observation == null) unreadable++;
      items.add(SnapshotItem(
        fingerprint: fingerprint,
        sequence: asInt(item!['sequence']) ?? 0,
        eventId: item['sos'] == true ? asString(item['eventId']) : null,
        observation: observation,
      ));
    }
    return Snapshot(items, unreadable: unreadable);
  }
}

class RescueData {
  final Map<String, Survivor> survivors = {};
  final Map<String, SosEvent> sos = {};

  /// This rescuer's own position, from the phone's own records. Not a survivor.
  Position? ownPosition;
  int? _ownSequence;

  static const maxSurvivors = 2000;
  static const maxSos = 1000;

  Survivor _survivor(String fingerprint) => survivors.putIfAbsent(fingerprint, () => Survivor(fingerprint));

  /// Returns the SOS events not seen before.
  List<SosEvent> mergeSnapshot(Snapshot snapshot, {String? ownFingerprint}) {
    final added = <SosEvent>[];
    for (final item in snapshot.items) {
      final o = item.observation;
      final position =
          o == null ? null : Position.of(o.latitude, o.longitude, o.accuracyMeters, o.fixTimeMillis, item.sequence);
      if (item.fingerprint == ownFingerprint) {
        if (position != null && item.sequence >= (_ownSequence ?? -1)) {
          ownPosition = position;
          _ownSequence = item.sequence;
        }
        continue;
      }
      final survivor = _survivor(item.fingerprint)..mesh = true;
      survivor
        ..offerPosition(position)
        ..offerBattery(o?.batteryPercent, o?.charging, item.sequence)
        ..offerReported(o?.createdMillis, item.sequence);
      final id = item.eventId;
      if (id == null) continue;
      var event = sos[id];
      if (event == null) {
        event = sos[id] = SosEvent(id, item.fingerprint);
        added.add(event);
      }
      event
        ..mesh = true
        ..raisedMillis = o?.createdMillis ?? event.raisedMillis
        ..batteryPercent = o?.batteryPercent ?? event.batteryPercent
        ..position = position ?? event.position;
    }
    _trim();
    return added;
  }

  List<SosEvent> mergeServer(
    List<Map<String, dynamic>> serverSurvivors,
    List<Map<String, dynamic>> serverSos, {
    String? ownFingerprint,
  }) {
    for (final j in serverSurvivors) {
      final fingerprint = asString(j['sourceFingerprint']);
      if (fingerprint == null || fingerprint == ownFingerprint) continue;
      final survivor = _survivor(fingerprint)..server = true;
      final person = asMap(j['person']);
      if (person != null) survivor.person = UserSummary.fromJson(person);
      final sequence = asInt(j['lastSequence']);
      survivor
        ..offerBattery(asInt(j['batteryPercent']), j['charging'] as bool?, sequence)
        ..offerReported(asInt(j['lastCreatedMillis']), sequence)
        ..offerPosition(Position.of(asDouble(j['latitude']), asDouble(j['longitude']),
            asDouble(j['accuracyMeters']), asInt(j['fixTimeMillis'])))
        ..receivedAtMillis = asInstant(j['lastReceivedAt']) ?? survivor.receivedAtMillis
        ..serverSosTotal = asInt(j['sosTotal']) ?? survivor.serverSosTotal;
    }
    final added = <SosEvent>[];
    for (final j in serverSos) {
      final id = asString(j['eventId']);
      final fingerprint = asString(j['sourceFingerprint']);
      if (id == null || fingerprint == null || fingerprint == ownFingerprint) continue;
      var event = sos[id];
      if (event == null) {
        event = sos[id] = SosEvent(id, fingerprint);
        added.add(event);
      }
      final survivor = _survivor(fingerprint)..server = true;
      final person = asMap(j['person']);
      if (person != null) survivor.person = UserSummary.fromJson(person);
      event
        ..server = true
        ..raisedMillis = asInt(j['createdMillis']) ?? event.raisedMillis
        ..batteryPercent = asInt(j['batteryPercent']) ?? event.batteryPercent
        ..uploads = asInt(j['uploads']) ?? event.uploads
        ..position = event.position ??
            Position.of(asDouble(j['latitude']), asDouble(j['longitude']), asDouble(j['accuracyMeters']), null);
    }
    _trim();
    return added;
  }

  void _trim() {
    _dropOldest(survivors, maxSurvivors, (s) => s.reportedMillis ?? 0);
    _dropOldest(sos, maxSos, (e) => e.raisedMillis ?? 0);
  }

  static void _dropOldest<T>(Map<String, T> map, int cap, int Function(T) age) {
    if (map.length <= cap) return;
    final keys = map.keys.toList()..sort((a, b) => age(map[a] as T).compareTo(age(map[b] as T)));
    keys.take(map.length - cap).forEach(map.remove);
  }

  int sosCount(String fingerprint) {
    final known = sos.values.where((e) => e.fingerprint == fingerprint).length;
    final reported = survivors[fingerprint]?.serverSosTotal ?? 0;
    return known > reported ? known : reported;
  }

  bool hasOpenSos(String fingerprint) =>
      sos.values.any((e) => e.fingerprint == fingerprint && e.triage == Triage.open);

  String toJson() => jsonEncode({
        'survivors': [for (final s in survivors.values) s.toJson()],
        'sos': [for (final e in sos.values) e.toJson()],
        'own': ownPosition?.toJson(),
      });

  static RescueData fromJson(String json) {
    final decoded = jsonDecode(json) as Map<String, dynamic>;
    final data = RescueData();
    for (final raw in (decoded['survivors'] as List? ?? const [])) {
      final s = Survivor.fromJson(Map<String, dynamic>.from(raw as Map));
      data.survivors[s.fingerprint] = s;
    }
    for (final raw in (decoded['sos'] as List? ?? const [])) {
      final e = SosEvent.fromJson(Map<String, dynamic>.from(raw as Map));
      data.sos[e.eventId] = e;
    }
    data.ownPosition = Position.fromJson(asMap(decoded['own']));
    data._ownSequence = data.ownPosition?.sequence;
    return data;
  }
}
