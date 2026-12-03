import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:mrbean_disaster_management/core/ui_text.dart';
import 'package:mrbean_disaster_management/data/geo.dart';
import 'package:mrbean_disaster_management/data/models/mrbean_models.dart';
import 'package:mrbean_disaster_management/data/rescue_data.dart';

// Synthetic data only.
final a = 'a' * 64, b = 'b' * 64;

String observation({int created = 1000, int? battery = 50, double? lat, double? lon, int fix = 900}) => jsonEncode({
      'schema': 1,
      'createdMillis': created,
      'batteryPercent': battery,
      'charging': false,
      'location': lat == null
          ? null
          : {'latitude': lat, 'longitude': lon, 'accuracyMeters': 8, 'fixTimeMillis': fix},
    });

Map<String, dynamic> item(String source, int sequence, String plaintext, {String? eventId}) => {
      'sourceFingerprint': source,
      'sequence': sequence,
      'sos': eventId != null,
      'eventId': eventId,
      'plaintext': plaintext,
    };

Snapshot snapshot(List<Map<String, dynamic>> items) => Snapshot.parse(jsonEncode({'items': items}));

void main() {
  test('synthetic loads are dropped, legacy SOS use the last line, unknown schema is unreadable', () {
    final parsed = snapshot([
      item(a, 1, 'TEST_ONLY SYNTHETIC load'),
      item(a, 2, 'TEST_ONLY REAL SOS REQUEST\nhelp\n${observation(battery: 7)}', eventId: 'e1'),
      item(a, 3, '{"schema":99}'),
    ]);
    expect(parsed.items.length, 2);
    expect(parsed.items.first.observation!.batteryPercent, 7);
    expect(parsed.unreadable, 1);
  });

  test('sequence decides what is newer, not the phone clock', () {
    final data = RescueData()
      ..mergeSnapshot(snapshot([
        item(a, 5, observation(created: 1000, battery: 40)),
        item(a, 4, observation(created: 999999, battery: 90)),
      ]));
    expect(data.survivors[a]!.batteryPercent, 40);
    expect(data.survivors[a]!.reportedMillis, 1000);
  });

  test('a newer record without a position or battery keeps the known values', () {
    final data = RescueData()
      ..mergeSnapshot(snapshot([item(a, 1, observation(lat: 10, lon: 20, battery: 60))]))
      ..mergeSnapshot(snapshot([item(a, 2, observation(battery: null))]));
    expect(data.survivors[a]!.position!.latitude, 10);
    expect(data.survivors[a]!.batteryPercent, 60);
  });

  test('the same SOS from mesh and server is one event with both sources', () {
    final data = RescueData();
    final first = data.mergeSnapshot(snapshot([item(a, 1, observation(lat: 10, lon: 20), eventId: 'e1')]));
    final again = data.mergeServer([
      {'sourceFingerprint': a, 'lastSequence': 1, 'sosTotal': 1, 'person': {'fullName': 'Test Person'}},
    ], [
      {'eventId': 'e1', 'sourceFingerprint': a, 'createdMillis': 1000, 'uploads': 2},
    ]);
    expect(first.length, 1);
    expect(again, isEmpty);
    expect(data.sos.length, 1);
    expect(data.sos['e1']!.mesh && data.sos['e1']!.server, isTrue);
    expect(data.sosCount(a), 1);
    expect(data.survivors[a]!.displayName, 'Test Person');
    expect(data.survivors[a]!.position!.latitude, 10);
  });

  test('an empty server answer removes nothing', () {
    final data = RescueData()
      ..mergeSnapshot(snapshot([item(a, 1, observation(lat: 10, lon: 20), eventId: 'e1')]))
      ..mergeServer(const [], const []);
    expect(data.survivors.length, 1);
    expect(data.sos.length, 1);
  });

  test('a server position replaces a mesh one only with a later GPS fix', () {
    final data = RescueData()..mergeSnapshot(snapshot([item(a, 3, observation(lat: 10, lon: 20, fix: 5000))]));
    Map<String, dynamic> server(double lat, int fix) =>
        {'sourceFingerprint': a, 'latitude': lat, 'longitude': 20, 'fixTimeMillis': fix};
    data.mergeServer([server(11, 4000)], const []);
    expect(data.survivors[a]!.position!.latitude, 10);
    data.mergeServer([server(12, 6000)], const []);
    expect(data.survivors[a]!.position!.latitude, 12);
  });

  test("this phone's own records are the rescuer position, not a survivor", () {
    final data = RescueData()
      ..mergeSnapshot(snapshot([item(a, 1, observation(lat: 10, lon: 20))]), ownFingerprint: a);
    expect(data.survivors, isEmpty);
    expect(data.ownPosition!.latitude, 10);
  });

  test('the cache keeps data and triage across a restart', () {
    final data = RescueData()
      ..mergeSnapshot(snapshot([item(a, 1, observation(lat: 10, lon: 20), eventId: 'e1')]));
    data.sos['e1']!.triage = Triage.enRoute;
    final restored = RescueData.fromJson(data.toJson());
    expect(restored.sos['e1']!.triage, Triage.enRoute);
    expect(restored.survivors[a]!.position!.longitude, 20);
  });

  test('map groups nearby survivors and never places one without a position', () {
    final data = RescueData()
      ..mergeSnapshot(snapshot([
        item(a, 1, observation(lat: 10.0001, lon: 20.0001)),
        item(b, 1, observation(lat: 10.0002, lon: 20.0002)),
        item('c' * 64, 1, observation()),
      ]));
    final groups = groupByGrid(data.survivors.values, 0.01);
    expect(groups.length, 1);
    expect(groups.single.members.length, 2);
  });

  test('distance, direction and age text', () {
    const here = Position(latitude: 0, longitude: 0), north = Position(latitude: 0.01, longitude: 0);
    expect(distanceMeters(here, north), closeTo(1112, 5));
    expect(compassDirection(here, north), 'N');
    expect(ageText(null), 'time unknown');
    expect(ageText(0, now: 5 * 60000), '5 min ago');
    expect(ageText(10 * 60000, now: 0), 'time unknown');
  });

  test('status tolerates missing fields', () {
    final status = MeshStatus.fromJson(const {'running': true, 'directPeers': 2});
    expect(status.running, isTrue);
    expect(status.directPeers, 2);
    expect(status.role, 'STOPPED');
  });
}
