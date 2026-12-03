import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mrbean_disaster_management/l10n/app_localizations.dart';
import 'package:mrbean_disaster_management/mrbean/mrbean_engine.dart';
import 'package:mrbean_disaster_management/viewmodels/app_shell_viewmodel.dart';
import 'package:mrbean_disaster_management/viewmodels/session_viewmodel.dart';
import 'package:mrbean_disaster_management/core/services/local_storage_service.dart';
import 'package:mrbean_disaster_management/views/auth/login_screen.dart';
import 'package:provider/provider.dart';

class _Storage extends LocalStorageService {
  @override
  String get selectedLanguage => 'ENG';
}

void main() {
  const channel = MethodChannel('org.mrbean/engine');

  Future<void> signUp(WidgetTester tester, Object? Function(MethodCall) answer) async {
    tester.view.physicalSize = const Size(1080, 2400);
    tester.view.devicePixelRatio = 2.0;
    addTearDown(tester.view.reset);
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(channel, (call) async => answer(call));
    addTearDown(() => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(MultiProvider(
      providers: [
        ChangeNotifierProvider(create: (_) => AppShellViewModel(_Storage())),
        ChangeNotifierProvider(create: (_) => SessionViewModel(MrbeanEngine())),
      ],
      child: const MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: LoginScreen(),
      ),
    ));
    await tester.tap(find.text('Create account'));
    await tester.pumpAndSettle();
    Future<void> enter(String label, String value) => tester.enterText(find.widgetWithText(TextFormField, label), value);
    await enter('Full Name', 'Test Person');
    await enter('Email Address', 'person@example.test');
    await enter('Phone number', '9000000009');
    await enter('Password', 'password-1');
    await enter('Confirm password', 'password-1');
    await tester.ensureVisible(find.widgetWithText(ElevatedButton, 'CREATE ACCOUNT'));
    await tester.tap(find.widgetWithText(ElevatedButton, 'CREATE ACCOUNT'));
    await tester.pumpAndSettle();
  }

  testWidgets('sign-up is reachable from login and sends no role', (tester) async {
    Map<String, dynamic>? sent;
    await signUp(tester, (call) {
      if (call.method == 'register') {
        sent = jsonDecode((call.arguments as Map)['fields'] as String) as Map<String, dynamic>;
        return jsonEncode({'loggedIn': true, 'role': 'SURVIVOR'});
      }
      return jsonEncode({'loggedIn': sent != null, 'role': 'SURVIVOR'});
    });
    expect(sent!.keys, unorderedEquals(['fullName', 'email', 'phoneNumber', 'password']));
  });

  testWidgets('a refusal about the phone owner is explained', (tester) async {
    await signUp(tester, (call) {
      if (call.method == 'register') throw PlatformException(code: 'DEVICE_LINKED_TO_ANOTHER_ACCOUNT');
      return jsonEncode({'loggedIn': false});
    });
    expect(find.textContaining('already belongs to another account'), findsOneWidget);
  });
}
