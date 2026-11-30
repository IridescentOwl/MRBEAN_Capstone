import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import '../../core/constants/app_colors.dart';
import '../../viewmodels/app_shell_viewmodel.dart';

class RescuerHomeScreen extends StatelessWidget {
  const RescuerHomeScreen({super.key});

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

              _buildActiveDispatchCard(isHindi),
              const SizedBox(height: 24),

              _buildMeshScanAction(isHindi),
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
              _buildQuickActionsGrid(isHindi),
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
                    style: const TextStyle(
                        color: AppColors.firstAidGreen,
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

  Widget _buildActiveDispatchCard(bool isHindi) {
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
                  isHindi ? 'सक्रिय प्रेषण: सेक्टर 4 निकासी' : 'ACTIVE DISPATCH: SECTOR 4 EVAC',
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
                  isHindi
                      ? 'आपके ग्रिड में 3 लंबित SOS अनुरोध हैं। स्विफ्ट-वाटर गियर की आवश्यकता है। सावधानी से आगे बढ़ें।'
                      : '3 pending SOS requests located in your grid. Swift-water gear required. Proceed with caution.',
                  style: const TextStyle(
                      fontSize: 14, color: AppColors.textPrimary, height: 1.4),
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    TextButton.icon(
                      onPressed: () {},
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

  Widget _buildMeshScanAction(bool isHindi) {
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
            onPressed: () {},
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
                  isHindi ? 'मेश स्कैन प्रारंभ करें' : 'START MESH SCAN',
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
          )
        ],
      ),
    );
  }

  Widget _buildQuickActionsGrid(bool isHindi) {
    return Row(
      children: [
        Expanded(
            child: _buildActionCard(
                isHindi ? 'ट्राइएज' : 'Triage', 
                Icons.health_and_safety, 
                AppColors.primaryRed)),
        const SizedBox(width: 12),
        Expanded(
            child: _buildActionCard(
                isHindi ? 'लॉजिस्टिक्स' : 'Inventory',
                Icons.inventory_2_outlined,
                AppColors.earthquakeOrange)),
        const SizedBox(width: 12),
        Expanded(
            child: _buildActionCard(
                isHindi ? 'टीम चैट' : 'Team Chat', 
                Icons.group, 
                AppColors.floodBlue)),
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
              Icons.sos,
              isHindi ? 'लंबित बचाव' : 'Pending Rescues',
              isHindi ? '2 उच्च प्राथमिकता' : '2 High Priority',
              AppColors.primaryRed),
          const Divider(height: 24, color: AppColors.border),
          _buildStatusRow(
              Icons.groups,
              isHindi ? 'टीम की स्थिति' : 'Team Status',
              isHindi ? '4/4 सक्रिय' : '4/4 Active',
              AppColors.firstAidGreen),
          const Divider(height: 24, color: AppColors.border),
          _buildStatusRow(
              Icons.cell_tower,
              isHindi ? 'डिस्पैच अपलिंक' : 'Dispatch Uplink',
              isHindi ? 'जुड़ा हुआ' : 'Connected',
              AppColors.floodBlue),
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