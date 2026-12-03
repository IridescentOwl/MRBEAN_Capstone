import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import '../../core/constants/app_colors.dart';
import '../../viewmodels/app_shell_viewmodel.dart';
import '../../viewmodels/mesh_viewmodel.dart';
import '../sos/sos_screen.dart';

class HomeScreen extends StatelessWidget {
  const HomeScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final shellViewModel = context.watch<AppShellViewModel>();
    final bool isHindi = shellViewModel.currentLanguage == 'HIN';
    final mesh = context.watch<MeshViewModel>();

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

              _buildActiveThreatCard(context, isHindi, mesh),
              const SizedBox(height: 24),

              _buildSOSAction(context, isHindi, mesh),
              const SizedBox(height: 32),

              Text(
                isHindi ? 'सामरिक कार्रवाइयां' : 'TACTICAL ACTIONS',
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
                isHindi ? 'सिस्टम तत्परता' : 'SYSTEM READINESS',
                style: const TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.bold,
                  letterSpacing: 1.5,
                  color: AppColors.textMuted,
                ),
              ),
              const SizedBox(height: 12),
              _buildSystemReadinessHUD(isHindi, mesh),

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
              isHindi ? 'कमांड सेंटर' : 'COMMAND CENTER',
              style: const TextStyle(
                fontSize: 12,
                fontWeight: FontWeight.bold,
                letterSpacing: 1.2,
                color: AppColors.primaryRed,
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
                    style: TextStyle(color: badge, fontSize: 9, fontWeight: FontWeight.bold)
                  ),
                ),
              ],
            ),
          ],
        ),
        const CircleAvatar(
          backgroundColor: AppColors.statusHeaderBg,
          child: Icon(Icons.notifications_active_outlined, color: AppColors.textPrimary),
        ),
      ],
    );
  }

  Widget _buildActiveThreatCard(BuildContext context, bool isHindi, MeshViewModel mesh) {
    final bool nearby = mesh.neighborSosAlert;
    final color = nearby ? AppColors.primaryRed : AppColors.floodBlue;
    return Container(
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: color), // Border matches threat type
        boxShadow: [BoxShadow(color: color.withAlpha(30), blurRadius: 12, offset: const Offset(0, 4))],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
            decoration: BoxDecoration(
              color: color,
              borderRadius: BorderRadius.only(topLeft: Radius.circular(15), topRight: Radius.circular(15)),
            ),
            child: Row(
              children: [
                const Icon(Icons.warning_amber_rounded, color: Colors.white, size: 18),
                const SizedBox(width: 8),
                Text(
                  nearby
                      ? (isHindi ? 'आपके पास SOS' : 'ACTIVE ALERT: SOS NEAR YOU')
                      : (isHindi ? 'कोई सक्रिय अलर्ट नहीं' : 'NO ACTIVE ALERTS'),
                  style: const TextStyle(color: Colors.white, fontWeight: FontWeight.bold, fontSize: 12, letterSpacing: 1),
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
                  nearby
                      ? (isHindi
                          ? 'आपके पास किसी ने SOS भेजा है। सुरक्षित रहें और बचावकर्मियों को बताएं।'
                          : 'Someone near you has sent an SOS. Stay safe, tell rescuers, help only if it is safe.')
                      : (isHindi
                          ? 'पास के फ़ोन से SOS आने पर यहाँ दिखेगा। आधिकारिक अलर्ट अभी जुड़े नहीं हैं।'
                          : 'An SOS from a nearby phone will show here. Official alerts are not connected yet.'),
                  style: const TextStyle(fontSize: 14, color: AppColors.textPrimary, height: 1.4),
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    TextButton.icon(
                      onPressed: nearby
                          ? mesh.acknowledgeNeighborSos
                          : () => ScaffoldMessenger.of(context).showSnackBar(
                              const SnackBar(content: Text('No safe-zone data is available yet.'))),
                      icon: const Icon(Icons.map, color: AppColors.floodBlue, size: 18),
                      label: Text(
                        nearby ? 'OK' : (isHindi ? 'सुरक्षित क्षेत्र देखें' : 'View Safe Zones'),
                        style: const TextStyle(color: AppColors.floodBlue, fontWeight: FontWeight.bold)
                      ),
                      style: TextButton.styleFrom(
                        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                        backgroundColor: AppColors.floodBlue.withAlpha(20),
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

  Widget _buildSOSAction(BuildContext context, bool isHindi, MeshViewModel mesh) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: AppColors.lightRedBg,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.primaryRed.withAlpha(100)),
      ),
      child: Column(
        children: [
          Text(
            isHindi ? 'आपातकालीन प्रसारण' : 'EMERGENCY BROADCAST',
            style: const TextStyle(color: AppColors.primaryRed, fontWeight: FontWeight.bold, fontSize: 11, letterSpacing: 1),
          ),
          const SizedBox(height: 16),
          ElevatedButton(
            onPressed: () => Navigator.of(context)
                .push(MaterialPageRoute(fullscreenDialog: true, builder: (_) => const SosScreen())),
            style: ElevatedButton.styleFrom(
              backgroundColor: AppColors.primaryRed,
              foregroundColor: Colors.white,
              padding: const EdgeInsets.symmetric(vertical: 20),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
              elevation: 4,
              shadowColor: AppColors.primaryRed.withAlpha(150),
            ),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                const Icon(Icons.cell_tower, size: 24),
                const SizedBox(width: 12),
                Text(
                  isHindi ? 'SOS प्रसारित करें' : 'BROADCAST SOS',
                  style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w900, letterSpacing: 1.5),
                ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              const Icon(Icons.bluetooth_connected, size: 12, color: AppColors.textSecondary),
              const SizedBox(width: 4),
              Text(
                isHindi ? 'सेल्युलर और ब्लूटूथ मेश द्वारा संचारित' : 'Transmits via Cellular & Bluetooth Mesh',
                style: const TextStyle(fontSize: 11, color: AppColors.textSecondary),
              ),
            ],
          ),
          if (mesh.sosRequestedAt != null) ...[
            const SizedBox(height: 8),
            Text(
              isHindi
                  ? 'SOS ${TimeOfDay.fromDateTime(mesh.sosRequestedAt!).format(context)} · '
                      '${mesh.sosStored ? 'इस फ़ोन पर सहेजा गया' : 'सहेजा जा रहा है'} · '
                      '${mesh.status.directPeers} फ़ोन संपर्क में · ${mesh.status.pendingUpload} अपलोड बाकी'
                  : 'SOS ${TimeOfDay.fromDateTime(mesh.sosRequestedAt!).format(context)} · '
                      '${mesh.sosStored ? 'saved on this phone' : 'saving'} · '
                      '${mesh.status.directPeers} phones in contact · ${mesh.status.pendingUpload} waiting to upload',
              textAlign: TextAlign.center,
              style: const TextStyle(fontSize: 12, fontWeight: FontWeight.bold, color: AppColors.primaryRed),
            ),
          ],
        ],
      ),
    );
  }

  Widget _buildQuickActionsGrid(BuildContext context, bool isHindi) {
    void guides() => context.read<AppShellViewModel>().selectTab(1);
    return Row(
      children: [
        Expanded(child: _buildActionCard(isHindi ? 'प्राथमिक चिकित्सा' : 'First Aid', Icons.medical_information, AppColors.firstAidGreen, guides)),
        const SizedBox(width: 12),
        Expanded(child: _buildActionCard(isHindi ? 'चेकलिस्ट' : 'Checklists', Icons.checklist_rtl, AppColors.earthquakeOrange, guides)),
        const SizedBox(width: 12),
        Expanded(child: _buildActionCard(isHindi ? 'मेश चैट' : 'Mesh Chat', Icons.chat_bubble_outline, AppColors.floodBlue, () {})),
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
          boxShadow: const [BoxShadow(color: Colors.black12, blurRadius: 4, offset: Offset(0, 2))],
        ),
        child: Column(
          children: [
            Icon(icon, color: color, size: 28),
            const SizedBox(height: 8),
            Text(title, style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12, color: AppColors.textPrimary)),
          ],
        ),
      ),
    );
  }

  Widget _buildSystemReadinessHUD(bool isHindi, MeshViewModel mesh) {
    final status = mesh.status;
    final battery = mesh.device?.batteryPercent;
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
            Icons.bluetooth_connected, 
            isHindi ? 'मेश नेटवर्क' : 'Mesh Network', 
            !status.running
                ? (isHindi ? 'बंद' : 'Off')
                : (isHindi ? '${status.directPeers} नोड्स पास में' : '${status.directPeers} Nodes Nearby'),
            status.running ? AppColors.firstAidGreen : AppColors.earthquakeOrange
          ),
          const Divider(height: 24, color: AppColors.border),
          _buildStatusRow(
            Icons.download_done_rounded, 
            isHindi ? 'ऑफ़लाइन डेटा' : 'Offline Data', 
            isHindi ? 'गाइड तैयार' : 'Guides Ready',
            AppColors.firstAidGreen
          ),
          const Divider(height: 24, color: AppColors.border),
          _buildStatusRow(
            Icons.battery_charging_full, 
            isHindi ? 'डिवाइस बैटरी' : 'Device Power', 
            battery == null
                ? (isHindi ? 'अज्ञात' : 'Unknown')
                : '$battery%${mesh.device?.charging == true ? ' ⚡' : ''}',
            AppColors.textPrimary
          ),
          const Divider(height: 24, color: AppColors.border),
          _buildStatusRow(
            Icons.cloud_upload_outlined,
            isHindi ? 'सर्वर अपलोड' : 'Server Upload',
            isHindi
                ? '${status.pendingUpload} बाकी'
                : '${status.pendingUpload} waiting · ${status.receipts} confirmed',
            status.pendingUpload == 0 ? AppColors.firstAidGreen : AppColors.earthquakeOrange
          ),
        ],
      ),
    );
  }

  Widget _buildStatusRow(IconData icon, String title, String status, Color statusColor) {
    return Row(
      children: [
        Icon(icon, color: AppColors.textSecondary, size: 20),
        const SizedBox(width: 12),
        Expanded(
          child: Text(title, style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 14, color: AppColors.textPrimary)),
        ),
        Text(status, style: TextStyle(fontSize: 12, fontWeight: FontWeight.bold, color: statusColor)),
      ],
    );
  }
}