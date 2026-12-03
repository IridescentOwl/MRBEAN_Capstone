import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import '../../core/constants/app_colors.dart';
import '../../core/ui_text.dart';
import '../../viewmodels/app_shell_viewmodel.dart';
import '../../viewmodels/mesh_viewmodel.dart';
import '../../viewmodels/rescue_viewmodel.dart';
import '../rescuer/sos_queue_screen.dart';
import '../rescuer/survivor_list_screen.dart';

class RescuerHomeScreen extends StatelessWidget {
  const RescuerHomeScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final shellViewModel = context.watch<AppShellViewModel>();
    final bool isHindi = shellViewModel.currentLanguage == 'HIN';
    final mesh = context.watch<MeshViewModel>();
    final rescue = context.watch<RescueViewModel>();

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(16.0),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _buildHeader(isHindi, mesh),
              const SizedBox(height: 24),

              _buildActiveDispatchCard(context, isHindi, rescue),
              const SizedBox(height: 24),

              _buildMeshScanAction(isHindi, mesh, rescue),
              const SizedBox(height: 32),

              Text(
                isHindi ? 'परिचालन कार्रवाइयां' : 'OPERATIONAL ACTIONS',
                style: const TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.bold,
                  letterSpacing: 1.5,
                  color: AppColors.textMuted,
                ),
              ),
              const SizedBox(height: 12),
              _buildQuickActionsGrid(context, isHindi),
              const SizedBox(height: 32),

              Text(
                isHindi ? 'स्थिति हड' : 'STATUS HUD',
                style: const TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.bold,
                  letterSpacing: 1.5,
                  color: AppColors.textMuted,
                ),
              ),
              const SizedBox(height: 12),
              _buildSystemReadinessHUD(context, isHindi, rescue),

              const SizedBox(height: 100), // Bottom Nav Clearance
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildHeader(bool isHindi, MeshViewModel mesh) {
    final device = mesh.device;
    final fixAge = device?.fixTimeMillis == null
        ? null
        : DateTime.now().millisecondsSinceEpoch - device!.fixTimeMillis!;
    final bool recentFix = device?.latitude != null && fixAge != null && fixAge < 10 * 60000;
    final badge = recentFix ? AppColors.firstAidGreen : AppColors.earthquakeOrange;
    return Row(
      mainAxisAlignment: MainAxisAlignment.spaceBetween,
      children: [
        Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              isHindi ? 'रेस्क्यू कमांड' : 'RESCUE COMMAND',
              style: const TextStyle(
                fontSize: 12,
                fontWeight: FontWeight.bold,
                letterSpacing: 1.2,
                color: AppColors.floodBlue, // Distinct from Survivor's Red
              ),
            ),
            const SizedBox(height: 4),
            Row(
              children: [
                const Icon(Icons.location_on, color: AppColors.textPrimary, size: 18),
                const SizedBox(width: 4),
                Text(
                  device?.latitude == null
                      ? (isHindi ? 'स्थान अज्ञात' : 'Location unknown')
                      : '${device!.latitude!.toStringAsFixed(4)}, ${device.longitude!.toStringAsFixed(4)}',
                  style: const TextStyle(
                    fontSize: 20,
                    fontWeight: FontWeight.w900,
                    color: AppColors.textPrimary,
                  ),
                ),
                const SizedBox(width: 8),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                  decoration: BoxDecoration(
                    color: badge.withAlpha(30),
                    borderRadius: BorderRadius.circular(4),
                    border: Border.all(color: badge),
                  ),
                  child: Text(
                    recentFix ? (isHindi ? 'GPS लॉक' : 'GPS LOCK') : (isHindi ? 'पुराना' : 'NO RECENT FIX'),
                    style: TextStyle(
                        color: badge,
                        fontSize: 9,
                        fontWeight: FontWeight.bold),
                  ),
                ),
              ],
            ),
          ],
        ),
        const CircleAvatar(
          backgroundColor: AppColors.statusHeaderBg,
          child: Icon(Icons.radar, color: AppColors.textPrimary),
        ),
      ],
    );
  }

  Widget _buildActiveDispatchCard(BuildContext context, bool isHindi, RescueViewModel rescue) {
    final open = rescue.openSosCount;
    return Container(
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.earthquakeOrange), 
        boxShadow: [
          BoxShadow(
              color: AppColors.earthquakeOrange.withAlpha(30),
              blurRadius: 12,
              offset: const Offset(0, 4))
        ],
      ),
      child: Column(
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
              children: [
                const Icon(Icons.assignment_late_rounded, color: Colors.white, size: 18),
                const SizedBox(width: 8),
                Text(
                  open == 0
                      ? (isHindi ? 'कोई खुला SOS नहीं' : 'NO OPEN SOS')
                      : (isHindi ? 'सक्रिय प्रेषण: $open SOS' : 'ACTIVE DISPATCH: $open OPEN SOS'),
                  style: const TextStyle(
                      color: Colors.white,
                      fontWeight: FontWeight.bold,
                      fontSize: 12,
                      letterSpacing: 1),
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.all(16.0),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  open == 0
                      ? (isHindi
                          ? 'आपके डेटा में कोई SOS नहीं। पीड़ितों के पास मेश स्कैन करें।'
                          : 'No SOS in your data. Run a mesh scan near survivors or connect to the server.')
                      : (isHindi
                          ? 'आपके डेटा में $open खुले SOS हैं। सावधानी से आगे बढ़ें।'
                          : '$open open SOS in your data. Proceed with caution.'),
                  style: const TextStyle(
                      fontSize: 14, color: AppColors.textPrimary, height: 1.4),
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    TextButton.icon(
                      onPressed: () => context.read<AppShellViewModel>().selectTab(1),
                      icon: const Icon(Icons.my_location,
                          color: AppColors.earthquakeOrange, size: 18),
                      label: Text(
                          isHindi ? 'नक्शा देखें' : 'View on Map',
                          style: const TextStyle(
                              color: AppColors.earthquakeOrange,
                              fontWeight: FontWeight.bold)),
                      style: TextButton.styleFrom(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 12, vertical: 8),
                        backgroundColor: AppColors.earthquakeOrange.withAlpha(20),
                      ),
                    ),
                  ],
                )
              ],
            ),
          )
        ],
      ),
    );
  }

  Widget _buildMeshScanAction(bool isHindi, MeshViewModel mesh, RescueViewModel rescue) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: AppColors.firstAidGreen.withAlpha(20),
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.firstAidGreen.withAlpha(100)),
      ),
      child: Column(
        children: [
          Text(
            isHindi ? 'नेटवर्क स्कैन' : 'NETWORK SCAN',
            style: const TextStyle(
                color: AppColors.firstAidGreen,
                fontWeight: FontWeight.bold,
                fontSize: 11,
                letterSpacing: 1),
          ),
          const SizedBox(height: 16),
          ElevatedButton(
            onPressed: rescue.scanning ? null : rescue.scan,
            style: ElevatedButton.styleFrom(
              backgroundColor: AppColors.firstAidGreen,
              foregroundColor: Colors.white,
              padding: const EdgeInsets.symmetric(vertical: 20),
              shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(12)),
              elevation: 4,
              shadowColor: AppColors.firstAidGreen.withAlpha(150),
            ),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                const Icon(Icons.wifi_tethering, size: 24),
                const SizedBox(width: 12),
                Text(
                  rescue.scanning
                      ? (isHindi ? 'स्कैन हो रहा है' : 'SCANNING…')
                      : (isHindi ? 'मेश स्कैन प्रारंभ करें' : 'START MESH SCAN'),
                  style: const TextStyle(
                      fontSize: 18,
                      fontWeight: FontWeight.w900,
                      letterSpacing: 1.5),
                ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              const Icon(Icons.rss_feed,
                  size: 12, color: AppColors.textSecondary),
              const SizedBox(width: 4),
              Text(
                isHindi
                    ? 'ऑफ़लाइन उत्तरजीवी बीकन के लिए पिंग करता है'
                    : 'Pings local area for offline survivor beacons',
                style: const TextStyle(
                    fontSize: 11, color: AppColors.textSecondary),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            rescue.scanError != null
                ? errorText(rescue.scanError!)
                : !mesh.status.rescuer
                    ? 'Offline access not ready. Log in once while online.'
                    : rescue.lastScan == null
                        ? 'Offline access ready'
                        : 'Last scan ${ageText(rescue.lastScan!.millisecondsSinceEpoch)}',
            textAlign: TextAlign.center,
            style: TextStyle(
                fontSize: 11,
                fontWeight: FontWeight.bold,
                color: rescue.scanError == null ? AppColors.firstAidGreen : AppColors.primaryRed),
          ),
        ],
      ),
    );
  }

  Widget _buildQuickActionsGrid(BuildContext context, bool isHindi) {
    return Row(
      children: [
        Expanded(
            child: _buildActionCard(
                isHindi ? 'ट्राइएज' : 'Triage', 
                Icons.health_and_safety,
                AppColors.primaryRed,
                () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SosQueuePage())))),
        const SizedBox(width: 12),
        Expanded(
            child: _buildActionCard(
                isHindi ? 'लॉजिस्टिक्स' : 'Inventory',
                Icons.inventory_2_outlined,
                AppColors.earthquakeOrange,
                () {})),
        const SizedBox(width: 12),
        Expanded(
            child: _buildActionCard(
                isHindi ? 'टीम चैट' : 'Team Chat', 
                Icons.group,
                AppColors.floodBlue,
                () {})),
      ],
    );
  }

  Widget _buildActionCard(String title, IconData icon, Color color, VoidCallback onTap) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(12),
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 16),
        decoration: BoxDecoration(
          color: AppColors.surface,
          borderRadius: BorderRadius.circular(12),
          border: Border.all(color: AppColors.border),
          boxShadow: const [
            BoxShadow(
                color: Colors.black12, blurRadius: 4, offset: Offset(0, 2))
          ],
        ),
        child: Column(
          children: [
            Icon(icon, color: color, size: 28),
            const SizedBox(height: 8),
            Text(title,
                style: const TextStyle(
                    fontWeight: FontWeight.bold,
                    fontSize: 12,
                    color: AppColors.textPrimary)),
          ],
        ),
      ),
    );
  }

  Widget _buildSystemReadinessHUD(BuildContext context, bool isHindi, RescueViewModel rescue) {
    final survivors = rescue.data.survivors.values;
    final located = survivors.where((s) => s.position != null).length;
    final bool online = rescue.lastServer != null && !rescue.serverOffline && rescue.serverError == null;
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.border),
      ),
      child: Column(
        children: [
          _buildStatusRow(
              Icons.sos,
              isHindi ? 'लंबित बचाव' : 'Pending Rescues',
              isHindi ? '${rescue.openSosCount} खुले' : '${rescue.openSosCount} Open SOS',
              AppColors.primaryRed),
          const Divider(height: 24, color: AppColors.border),
          InkWell(
            onTap: () =>
                Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SurvivorListScreen())),
            child: _buildStatusRow(
                Icons.groups,
                isHindi ? 'ज्ञात पीड़ित ›' : 'Survivors Known ›',
                '${survivors.length} · $located located',
                AppColors.firstAidGreen),
          ),
          const Divider(height: 24, color: AppColors.border),
          _buildStatusRow(
              Icons.cell_tower,
              isHindi ? 'डिस्पैच अपलिंक' : 'Dispatch Uplink',
              online
                  ? (isHindi ? 'जुड़ा हुआ' : 'Connected')
                  : rescue.serverError != null
                      ? 'Error ${rescue.serverError!.code}'
                      : (isHindi ? 'ऑफ़लाइन' : 'Offline'),
              online ? AppColors.floodBlue : AppColors.earthquakeOrange),
        ],
      ),
    );
  }

  Widget _buildStatusRow(
      IconData icon, String title, String status, Color statusColor) {
    return Row(
      children: [
        Icon(icon, color: AppColors.textSecondary, size: 20),
        const SizedBox(width: 12),
        Expanded(
          child: Text(title,
              style: const TextStyle(
                  fontWeight: FontWeight.bold,
                  fontSize: 14,
                  color: AppColors.textPrimary)),
        ),
        Text(status,
            style: TextStyle(
                fontSize: 12, fontWeight: FontWeight.bold, color: statusColor)),
      ],
    );
  }
}