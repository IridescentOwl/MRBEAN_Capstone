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

  bool _isMeshActive = true;
  bool get isMeshActive => _isMeshActive;

  int _connectedPeersCount = 4;
  int get connectedPeersCount => _connectedPeersCount;

  void selectTab(int index) {
    _selectedTabIndex = index;
    notifyListeners();
  }

  void toggleLanguage(String languageCode) {
    _currentLanguage = languageCode;
    _storageService.setLanguage(languageCode);
    notifyListeners();
  }

  void openVoiceAssistant() {
    // Triggers voice command modal sheet
    notifyListeners();
  }
}