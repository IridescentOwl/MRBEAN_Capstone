import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';
import 'package:provider/provider.dart';
import '../../core/constants/app_colors.dart';
import '../../core/ui_text.dart';
import '../../data/geo.dart';
import '../../data/rescue_data.dart';
import '../../viewmodels/app_shell_viewmodel.dart';
import '../../viewmodels/mesh_viewmodel.dart';
import '../../viewmodels/rescue_viewmodel.dart';
import '../rescuer/detail_sheet.dart';

/// Green under 15 minutes, orange under an hour, grey after that or when the time is unknown.
Color freshnessColor(int? millis) {
  final minutes = millis == null ? null : (DateTime.now().millisecondsSinceEpoch - millis) ~/ 60000;
  if (minutes == null || minutes < 0 || minutes >= 60) return AppColors.textMuted;
  return minutes < 15 ? AppColors.firstAidGreen : AppColors.earthquakeOrange;
}

class RescuerMapScreen extends StatefulWidget {
  const RescuerMapScreen({super.key});

  @override
  State<RescuerMapScreen> createState() => _RescuerMapScreenState();
}

class _RescuerMapScreenState extends State<RescuerMapScreen> {
  final _map = MapController();
  double _zoom = 13;
  bool _showAccuracy = true;

  LatLng _at(Position p) => LatLng(p.latitude, p.longitude);

  @override
  Widget build(BuildContext context) {
    final shellViewModel = context.watch<AppShellViewModel>();
    final bool isHindi = shellViewModel.currentLanguage == 'HIN';
    final rescue = context.watch<RescueViewModel>();
    context.select<MeshViewModel, (double?, double?)>((m) => (m.device?.latitude, m.device?.longitude));
    final me = rescuerPosition(context);
    final located = rescue.data.survivors.values.where((s) => s.position != null).toList();
    final nearest = _nearestOpenSos(rescue, me);

    return Scaffold(
      backgroundColor: AppColors.background,
      body: Stack(
        children: [
          // 1. Map Layer
          _buildMap(rescue, me, located),

          // 2. Top HUD Overlay
          Positioned(
            top: 0,
            left: 0,
            right: 0,
            child: SafeArea(
              bottom: false,
              child: Padding(
                padding: const EdgeInsets.all(16.0),
                child: _buildTopHUD(isHindi, rescue, located.length, me != null),
              ),
            ),
          ),

          // 3. Floating Map Controls (Right Side)
          Positioned(
            right: 16,
            top: 140,
            child: _buildMapControls(rescue, me),
          ),

          // 4. Bottom Active Target Sheet
          if (nearest != null)
          Positioned(
            bottom: 0, // Moved to the bottom edge
            left: 16,
            right: 16,
            child: SafeArea( // Ensures it doesn't get hidden under iOS home indicator
              child: Padding(
                padding: const EdgeInsets.only(bottom: 16.0), // Keeps the floating look
                child: _buildBottomTargetInfo(isHindi, rescue, nearest, me),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildMap(RescueViewModel rescue, Position? me, List<Survivor> located) {
    final centre = located.isNotEmpty
        ? _at(located.first.position!)
        : (me != null ? _at(me) : const LatLng(20.59, 78.96));
    return FlutterMap(
      mapController: _map,
      options: MapOptions(
        initialCenter: centre,
        initialZoom: located.isEmpty && me == null ? 4 : 13,
        // Without internet there are no tiles; markers still show on this plain background.
        backgroundColor: AppColors.statusHeaderBg,
        onPositionChanged: (camera, _) {
          if ((camera.zoom - _zoom).abs() >= 0.5) setState(() => _zoom = camera.zoom);
        },
      ),
      children: [
        TileLayer(
          urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
          userAgentPackageName: 'org.mrbean.app',
        ),
        CircleLayer(circles: [
          if (_showAccuracy)
            for (final s in located)
              if (s.position!.accuracyMeters != null)
                CircleMarker(
                  point: _at(s.position!),
                  radius: s.position!.accuracyMeters!,
                  useRadiusInMeter: true,
                  color: AppColors.floodBlue.withAlpha(30),
                ),
        ]),
        MarkerLayer(markers: [
          if (me != null) Marker(point: _at(me), child: const Icon(Icons.my_location, color: AppColors.floodBlue)),
          for (final group in groupByGrid(located, cellDegreesForZoom(_zoom))) _marker(rescue, group),
        ]),
        // Left middle keeps it clear of the target card and the floating buttons.
        const SimpleAttributionWidget(source: Text('OpenStreetMap contributors'), alignment: Alignment.centerLeft),
      ],
    );
  }

  Marker _marker(RescueViewModel rescue, MapGroup group) {
    final point = LatLng(group.latitude, group.longitude);
    final sos = group.members.fold(0, (sum, s) => sum + rescue.data.sosCount(s.fingerprint));
    final open = group.members.any((s) => rescue.data.hasOpenSos(s.fingerprint));
    final single = group.members.length == 1 ? group.members.first : null;
    final newest = group.members
        .map((s) => s.reportedMillis)
        .nonNulls
        .fold<int?>(null, (best, v) => best == null || v > best ? v : best);
    return Marker(
      point: point,
      width: 80,
      height: 48,
      child: GestureDetector(
        onTap: () => single != null ? showDetail(context, single.fingerprint) : _map.move(point, _zoom + 2),
        child: Container(
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: open ? AppColors.primaryRed : freshnessColor(newest),
            borderRadius: BorderRadius.circular(24),
            border: Border.all(color: Colors.white, width: 2),
          ),
          child: Text(
            '${group.members.length}👤${sos > 0 ? ' $sos SOS' : ''}',
            style: const TextStyle(color: Colors.white, fontSize: 12, fontWeight: FontWeight.bold),
          ),
        ),
      ),
    );
  }

  /// The closest open SOS, or the newest one when the rescuer's position is unknown.
  SosEvent? _nearestOpenSos(RescueViewModel rescue, Position? me) {
    final open = rescue.sosNewestFirst.where((e) => e.triage == Triage.open && e.position != null).toList();
    if (me != null) {
      open.sort((a, b) => distanceMeters(me, a.position!).compareTo(distanceMeters(me, b.position!)));
    }
    return open.firstOrNull;
  }

  Widget _buildTopHUD(bool isHindi, RescueViewModel rescue, int located, bool hasFix) {
    final gps = hasFix ? AppColors.firstAidGreen : AppColors.earthquakeOrange;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
      decoration: BoxDecoration(
        color: AppColors.surface.withAlpha(240),
        borderRadius: BorderRadius.circular(30),
        border: Border.all(color: AppColors.border),
        boxShadow: const [
          BoxShadow(
            color: Colors.black12,
            blurRadius: 10,
            offset: Offset(0, 4),
          )
        ],
      ),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Row(
            children: [
              const CircleAvatar(
                radius: 16,
                backgroundColor: AppColors.statusHeaderBg,
                child: Icon(Icons.radar, color: AppColors.textPrimary, size: 16),
              ),
              const SizedBox(width: 12),
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    isHindi ? 'लाइव ग्रिड' : 'LIVE GRID',
                    style: const TextStyle(
                      fontSize: 10,
                      fontWeight: FontWeight.bold,
                      letterSpacing: 1.2,
                      color: AppColors.floodBlue,
                    ),
                  ),
                  Text(
                    isHindi ? '$located नक्शे पर' : '$located on map · ${rescue.openSosCount} open SOS',
                    style: const TextStyle(
                      fontSize: 14,
                      fontWeight: FontWeight.w900,
                      color: AppColors.textPrimary,
                    ),
                  ),
                ],
              ),
            ],
          ),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
            decoration: BoxDecoration(
              color: gps.withAlpha(30),
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: gps),
            ),
            child: Row(
              children: [
                Icon(Icons.satellite_alt, color: gps, size: 12),
                const SizedBox(width: 4),
                Text(
                  hasFix ? (isHindi ? 'GPS लॉक' : 'GPS LOCK') : 'NO GPS',
                  style: TextStyle(
                      color: gps,
                      fontSize: 9,
                      fontWeight: FontWeight.bold),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildMapControls(RescueViewModel rescue, Position? me) {
    return Column(
      children: [
        _buildFloatingIconButton(
          icon: Icons.my_location,
          color: AppColors.textPrimary,
          onTap: () {
            if (me != null) _map.move(_at(me), 15);
          },
        ),
        const SizedBox(height: 12),
        _buildFloatingIconButton(
          icon: Icons.layers,
          color: AppColors.textPrimary,
          onTap: () => setState(() => _showAccuracy = !_showAccuracy),
        ),
        const SizedBox(height: 12),
        _buildFloatingIconButton(
          icon: Icons.wifi_tethering,
          color: Colors.white,
          backgroundColor: AppColors.firstAidGreen,
          onTap: rescue.scan,
        ),
      ],
    );
  }

  Widget _buildFloatingIconButton({
    required IconData icon,
    required Color color,
    Color backgroundColor = AppColors.surface,
    required VoidCallback onTap,
  }) {
    return Container(
      decoration: BoxDecoration(
        color: backgroundColor,
        shape: BoxShape.circle,
        border: Border.all(
          color: backgroundColor == AppColors.surface
              ? AppColors.border
              : Colors.transparent,
        ),
        boxShadow: const [
          BoxShadow(
            color: Colors.black12,
            blurRadius: 8,
            offset: Offset(0, 4),
          )
        ],
      ),
      child: IconButton(
        icon: Icon(icon, color: color),
        onPressed: onTap,
      ),
    );
  }

  Widget _buildBottomTargetInfo(bool isHindi, RescueViewModel rescue, SosEvent event, Position? me) {
    final survivor = rescue.data.survivors[event.fingerprint];
    final distance = distanceText(me, event.position);
    void details() {
      _map.move(_at(event.position!), 16);
      showDetail(context, event.fingerprint, eventId: event.eventId);
    }

    return Container(
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.earthquakeOrange),
        boxShadow: [
          BoxShadow(
              color: AppColors.earthquakeOrange.withAlpha(40),
              blurRadius: 16,
              offset: const Offset(0, 6))
        ],
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
            decoration: const BoxDecoration(
              color: AppColors.earthquakeOrange,
              borderRadius: BorderRadius.only(
                  topLeft: Radius.circular(15), topRight: Radius.circular(15)),
            ),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Row(
                  children: [
                    const Icon(Icons.sos, color: Colors.white, size: 18),
                    const SizedBox(width: 8),
                    Text(
                      distance == null
                          ? (isHindi ? 'नवीनतम SOS' : 'LATEST SOS')
                          : (isHindi ? 'निकटतम लक्ष्य: $distance' : 'NEAREST TARGET: $distance'),
                      style: const TextStyle(
                          color: Colors.white,
                          fontWeight: FontWeight.bold,
                          fontSize: 12,
                          letterSpacing: 1),
                    ),
                  ],
                ),
                Text(
                  ageText(event.raisedMillis),
                  style: const TextStyle(
                    color: Colors.white,
                    fontWeight: FontWeight.bold,
                    fontSize: 12,
                  ),
                )
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.all(16.0),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    const CircleAvatar(
                      radius: 20,
                      backgroundColor: AppColors.primaryRed,
                      child: Icon(Icons.person, color: Colors.white),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            survivor?.displayName ?? (isHindi ? 'अज्ञात उत्तरजीवी' : 'Unknown Survivor'),
                            style: const TextStyle(
                              fontSize: 14,
                              fontWeight: FontWeight.bold,
                              color: AppColors.textPrimary,
                            ),
                          ),
                          const SizedBox(height: 4),
                          Text(
                            event.batteryPercent == null ? 'Battery unknown' : 'Battery at SOS: ${event.batteryPercent}%',
                            style: const TextStyle(
                              fontSize: 12,
                              color: AppColors.textSecondary,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 16),
                SizedBox(
                  width: double.infinity,
                  child: ElevatedButton.icon(
                    onPressed: details,
                    icon: const Icon(Icons.navigation),
                    label: Text(
                      isHindi ? 'विवरण देखें' : 'VIEW DETAILS',
                      style: const TextStyle(fontWeight: FontWeight.bold),
                    ),
                    style: ElevatedButton.styleFrom(
                      backgroundColor: AppColors.earthquakeOrange,
                      foregroundColor: Colors.white,
                      padding: const EdgeInsets.symmetric(vertical: 16),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(12),
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}