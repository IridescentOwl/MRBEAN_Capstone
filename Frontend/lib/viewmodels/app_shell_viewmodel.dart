import 'package:flutter/foundation.dart';

import '../core/services/local_storage_service.dart';

class AppShellViewModel extends ChangeNotifier {
  final LocalStorageService _storageService;

  AppShellViewModel(this._storageService) {
    _currentLanguage = _storageService.selectedLanguage;
  }

  int _selectedTabIndex = 0;
  int get selectedTabIndex => _selectedTabIndex;

  String _currentLanguage = 'ENG';
  String get currentLanguage => _currentLanguage;

  void selectTab(int index) {
    _selectedTabIndex = index;
    notifyListeners();
  }

  void toggleLanguage(String languageCode) {
    _currentLanguage = languageCode;
    _storageService.setLanguage(languageCode);
    notifyListeners();
  }
}
