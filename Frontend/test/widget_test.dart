import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:provider/provider.dart';

import 'package:mrbean_disaster_management/core/services/local_storage_service.dart';
import 'package:mrbean_disaster_management/viewmodels/app_shell_viewmodel.dart';
import 'package:mrbean_disaster_management/views/shell/app_header.dart';

class _FakeLocalStorageService extends LocalStorageService {
  String _language = 'ENG';

  @override
  String get selectedLanguage => _language;

  @override
  Future<void> setLanguage(String lang) async {
    _language = lang;
  }
}

void main() {
  testWidgets('language toggle switches between English and Hindi', (WidgetTester tester) async {
    final storageService = _FakeLocalStorageService();
    final viewModel = AppShellViewModel(storageService);

    await tester.pumpWidget(
      ChangeNotifierProvider.value(
        value: viewModel,
        child: MaterialApp(
          home: Scaffold(
            appBar: PreferredSize(
              preferredSize: const Size.fromHeight(64),
              child: AppHeader(
                currentLang: viewModel.currentLanguage,
                onLangChanged: () {
                  viewModel.toggleLanguage(
                    viewModel.currentLanguage == 'ENG' ? 'HIN' : 'ENG',
                  );
                },
                showSettings: false,
                onSettingsPressed: () {},
              ),
            ),
          ),
        ),
      ),
    );

    expect(viewModel.currentLanguage, 'ENG');

    await tester.tap(find.text('ENG'));
    await tester.pump();

    expect(viewModel.currentLanguage, 'HIN');
  });
}
