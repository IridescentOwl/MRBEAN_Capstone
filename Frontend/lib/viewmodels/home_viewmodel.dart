import 'package:flutter/foundation.dart';

import '../data/models/emergency_alert.dart';
import '../data/models/safe_zone.dart';

class HomeViewModel extends ChangeNotifier {
  bool _isSosActive = false;
  bool get isSosActive => _isSosActive;

  List<EmergencyAlert> _alerts = [];
  List<EmergencyAlert> get alerts => _alerts;

  SafeZone? _nearestSafeZone;
  SafeZone? get nearestSafeZone => _nearestSafeZone;

  HomeViewModel() {
    loadOfflineData();
  }

  void loadOfflineData() {
    // Static local pre-downloaded fallback data
    _alerts = [
      const EmergencyAlert(
        id: '1',
        tag: 'GOV WARNING',
        source: 'Official',
        timestamp: '10m ago',
        imageUrl: 'https://images.unsplash.com/photo-1547683905-f686c993aae5?auto=format&fit=crop&w=800&q=80',
        title: 'FLASH FLOOD ALERT',
        body: 'Heavy rainfall has caused rapid water rise. Seek high ground immediately. Do not attempt to cross flowing water.',
        highlightedText: 'Seek high ground immediately.',
      ),
    ];

    _nearestSafeZone = const SafeZone(
      id: 'sz_1',
      title: 'Community Hall, Sector 4',
      subTitle: 'Capacity: 240/500 • Food & Water Available',
      type: SafeZoneType.shelter,
      latitude: 28.6139,
      longitude: 77.2090,
      distanceKm: 0.8,
      walkingMinutes: 12,
      rating: 4.8,
      currentCapacity: 240,
      maxCapacity: 500,
    );

    notifyListeners();
  }

  Future<void> triggerSOS() async {
    _isSosActive = true;
    notifyListeners();
    // Simulate D2M mesh peer-to-peer broadcast
    await Future.delayed(const Duration(seconds: 2));
  }
}