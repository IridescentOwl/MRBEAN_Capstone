import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import '../../core/constants/app_colors.dart';
import '../../viewmodels/app_shell_viewmodel.dart';

class HomeScreen extends StatelessWidget {
  const HomeScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final shellViewModel = context.watch<AppShellViewModel>();
    final bool isHindi = shellViewModel.currentLanguage == 'HIN';

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(16.0),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _buildHeader(isHindi),
              const SizedBox(height: 24),

              _buildActiveThreatCard(isHindi),
              const SizedBox(height: 24),

              _buildSOSAction(isHindi),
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
              _buildQuickActionsGrid(isHindi),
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
              _buildSystemReadinessHUD(isHindi),

              const SizedBox(height: 100), // Bottom Nav Clearance
            ],
          ),
        ),
      ),
    );
  }


  Widget _buildHeader(bool isHindi) {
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
                  isHindi ? 'पटियाला, पंजाब' : 'Patiala, Punjab',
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
                    color: AppColors.firstAidGreen.withAlpha(30),
                    borderRadius: BorderRadius.circular(4),
                    border: Border.all(color: AppColors.firstAidGreen),
                  ),
                  child: Text(
                    isHindi ? 'GPS लॉक' : 'GPS LOCK', 
                    style: const TextStyle(color: AppColors.firstAidGreen, fontSize: 9, fontWeight: FontWeight.bold)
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

  Widget _buildActiveThreatCard(bool isHindi) {
    return Container(
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.floodBlue), // Border matches threat type
        boxShadow: [BoxShadow(color: AppColors.floodBlue.withAlpha(30), blurRadius: 12, offset: const Offset(0, 4))],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
            decoration: const BoxDecoration(
              color: AppColors.floodBlue,
              borderRadius: BorderRadius.only(topLeft: Radius.circular(15), topRight: Radius.circular(15)),
            ),
            child: Row(
              children: [
                const Icon(Icons.warning_amber_rounded, color: Colors.white, size: 18),
                const SizedBox(width: 8),
                Text(
                  isHindi ? 'सक्रिय अलर्ट: गंभीर बाढ़' : 'ACTIVE ALERT: SEVERE FLOODING',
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
                  isHindi 
                    ? 'घग्गर नदी का जल स्तर गंभीर रूप से अधिक है। सेक्टर 4 और आसपास के निचले इलाकों को खाली करने की सलाह दी जाती है।' 
                    : 'Ghaggar River water levels critically high. Evacuation recommended for Sector 4 and surrounding low-lying areas.',
                  style: const TextStyle(fontSize: 14, color: AppColors.textPrimary, height: 1.4),
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    TextButton.icon(
                      onPressed: () {},
                      icon: const Icon(Icons.map, color: AppColors.floodBlue, size: 18),
                      label: Text(
                        isHindi ? 'सुरक्षित क्षेत्र देखें' : 'View Safe Zones', 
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

  Widget _buildSOSAction(bool isHindi) {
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
            onPressed: () {},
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
          )
        ],
      ),
    );
  }

  Widget _buildQuickActionsGrid(bool isHindi) {
    return Row(
      children: [
        Expanded(child: _buildActionCard(isHindi ? 'प्राथमिक चिकित्सा' : 'First Aid', Icons.medical_information, AppColors.firstAidGreen)),
        const SizedBox(width: 12),
        Expanded(child: _buildActionCard(isHindi ? 'चेकलिस्ट' : 'Checklists', Icons.checklist_rtl, AppColors.earthquakeOrange)),
        const SizedBox(width: 12),
        Expanded(child: _buildActionCard(isHindi ? 'मेश चैट' : 'Mesh Chat', Icons.chat_bubble_outline, AppColors.floodBlue)),
      ],
    );
  }

  Widget _buildActionCard(String title, IconData icon, Color color) {
    return InkWell(
      onTap: () {},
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

  Widget _buildSystemReadinessHUD(bool isHindi) {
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
            isHindi ? '3 नोड्स पास में' : '3 Nodes Nearby', 
            AppColors.firstAidGreen
          ),
          const Divider(height: 24, color: AppColors.border),
          _buildStatusRow(
            Icons.download_done_rounded, 
            isHindi ? 'ऑफ़लाइन डेटा' : 'Offline Data', 
            isHindi ? 'मैप्स और गाइड तैयार' : 'Maps & Guides Ready', 
            AppColors.firstAidGreen
          ),
          const Divider(height: 24, color: AppColors.border),
          _buildStatusRow(
            Icons.battery_charging_full, 
            isHindi ? 'डिवाइस बैटरी' : 'Device Power', 
            isHindi ? '82% - लगभग 14 घंटे शेष' : '82% - Est. 14h remaining', 
            AppColors.textPrimary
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