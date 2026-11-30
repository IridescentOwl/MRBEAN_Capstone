import 'package:shared_preferences/shared_preferences.dart';

class LocalStorageService {
  late final SharedPreferences _prefs;

  Future<void> init() async {
    _prefs = await SharedPreferences.getInstance();
  }

  // Language setting (ENG / Hindi)
  String get selectedLanguage => _prefs.getString('selected_lang') ?? 'ENG';
  Future<void> setLanguage(String lang) async {
    await _prefs.setString('selected_lang', lang);
  }

  // Beacon Mode State
  bool get isBeaconModeEnabled => _prefs.getBool('beacon_mode') ?? true;
  Future<void> setBeaconMode(bool enabled) async {
    await _prefs.setBool('beacon_mode', enabled);
  }

  // Checklist Items Persistence
  List<String> getCheckedItems(String listId) {
    return _prefs.getStringList('checklist_$listId') ?? [];
  }

  Future<void> setCheckedItems(String listId, List<String> items) async {
    await _prefs.setStringList('checklist_$listId', items);
  }
}