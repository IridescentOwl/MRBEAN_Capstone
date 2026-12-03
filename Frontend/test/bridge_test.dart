import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mrbean_disaster_management/data/repositories/rescue_cache.dart';
import 'package:mrbean_disaster_management/data/rescue_data.dart';
import 'package:mrbean_disaster_management/mrbean/mrbean_engine.dart';
import 'package:mrbean_disaster_management/viewmodels/mesh_viewmodel.dart';
import 'package:mrbean_disaster_management/viewmodels/rescue_viewmodel.dart';

class _MemoryStore implements RescueStore {
  String? saved;
  @override
  Future<RescueData> load() async => saved == null ? RescueData() : RescueData.fromJson(saved!);
  @override
  Future<void> save(RescueData data) async => saved = data.toJson();
  @override
  Future<void> clear() async => saved = null;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('org.mrbean/engine');
  final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  final calls = <MethodCall>[];
  late Object? Function(MethodCall) answer;

  setUp(() {
    calls.clear();
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      return answer(call);
    });
  });
  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  test('native errors arrive as MrbeanException with their code', () async {
    answer = (_) => throw PlatformException(code: 'INVALID_CREDENTIALS');
    await expectLater(
      MrbeanEngine().login('x@example.test', 'password1'),
      throwsA(isA<MrbeanException>().having((e) => e.code, 'code', 'INVALID_CREDENTIALS')),
    );
  });

  test('a refused SOS is not recorded as sent', () async {
    answer = (call) => call.method == 'status'
        ? jsonEncode({'running': false, 'ownSos': 0})
        : throw PlatformException(code: 'SOS_REQUIRES_RUNNING_SERVICE');
    final mesh = MeshViewModel(MrbeanEngine());
    await expectLater(mesh.sendSos(), throwsA(isA<MrbeanException>()));
    expect(mesh.sosRequestedAt, isNull);
  });

  test('an unreachable server keeps the cached picture and shows offline', () async {
    var online = true;
    answer = (call) {
      if (call.method == 'identity') return jsonEncode({'sourceFingerprint': 'f' * 64});
      if (call.method != 'rescuer') return '{}';
      if (!online) throw PlatformException(code: 'SERVER_UNREACHABLE');
      return (call.arguments as Map)['path'] == 'sos'
          ? jsonEncode([{'eventId': 'e1', 'sourceFingerprint': 'a' * 64, 'createdMillis': 1}])
          : '[]';
    };
    final rescue = RescueViewModel(MrbeanEngine(), _MemoryStore());
    await rescue.refreshServer();
    online = false;
    await rescue.refreshServer();
    expect(rescue.serverOffline, isTrue);
    expect(rescue.data.sos.length, 1);
  });

  test('an answer that arrives after forget() does not refill the cache', () async {
    final store = _MemoryStore();
    late RescueViewModel rescue;
    Future<void>? forgetting;
    answer = (call) {
      if (call.method == 'identity') return jsonEncode({'sourceFingerprint': 'f' * 64});
      final path = (call.arguments as Map)['path'];
      if (path == 'sos') forgetting = rescue.forget();
      return path == 'sos' ? jsonEncode([{'eventId': 'e1', 'sourceFingerprint': 'a' * 64}]) : '[]';
    };
    rescue = RescueViewModel(MrbeanEngine(), store);
    await rescue.refreshServer();
    await forgetting;
    expect(rescue.data.sos, isEmpty);
    expect(store.saved, isNull);
  });
}
