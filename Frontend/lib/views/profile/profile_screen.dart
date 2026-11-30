import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import 'package:mrbean_disaster_management/core/services/auth_service.dart';
import '../../core/constants/app_colors.dart';
import '../../viewmodels/app_shell_viewmodel.dart';
import '../auth/login_screen.dart'; 

class ProfileScreen extends StatelessWidget {
  const ProfileScreen({super.key});

  Future<void> _handleLogOff(BuildContext context) async {
    final authService = AuthService();
    await authService.logout();
    
    if (!context.mounted) return;
    Navigator.of(context, rootNavigator: true).pushReplacement(
      MaterialPageRoute(builder: (_) => const LoginScreen()),
    );
  }

  @override
  Widget build(BuildContext context) {
    final shellViewModel = context.watch<AppShellViewModel>();
    final bool isHindi = shellViewModel.currentLanguage == 'HIN';

    return SingleChildScrollView(
      padding: const EdgeInsets.all(16.0),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _buildMedicalIdCard(isHindi),
          const SizedBox(height: 24),
          Row(
            children: [
              const Icon(Icons.family_restroom, color: AppColors.textPrimary),
              const SizedBox(width: 8),
              Text(
                isHindi ? 'घरेलू विन्यास' : 'Household Configuration',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          _buildHouseholdConfig(isHindi),
          const SizedBox(height: 24),
          Row(
            children: [
              const Icon(Icons.bluetooth_connected_rounded, color: AppColors.textPrimary),
              const SizedBox(width: 8),
              Text(
                isHindi ? 'ब्लूटूथ मेश नेटवर्क' : 'Bluetooth Mesh Network',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          _buildBluetoothMeshConfig(isHindi),
          const SizedBox(height: 24),
          Row(
            children: [
              const Icon(Icons.contact_phone_outlined, color: AppColors.textPrimary),
              const SizedBox(width: 8),
              Text(
                isHindi ? 'आपातकालीन नेटवर्क' : 'Emergency Network',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          _buildEmergencyContacts(isHindi),
          const SizedBox(height: 24),
          Row(
            children: [
              const Icon(Icons.offline_bolt_outlined, color: AppColors.textPrimary),
              const SizedBox(width: 8),
              Text(
                isHindi ? 'ऑफ़लाइन डेटा' : 'Offline Data',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          _buildOfflineStatus(isHindi),
          const SizedBox(height: 32),
          SizedBox(
            width: double.infinity,
            child: OutlinedButton.icon(
              style: OutlinedButton.styleFrom(
                foregroundColor: AppColors.primaryRed,
                side: const BorderSide(color: AppColors.primaryRed, width: 1.5),
                padding: const EdgeInsets.symmetric(vertical: 14),
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
              ),
              onPressed: () => _handleLogOff(context),
              icon: const Icon(Icons.logout),
              label: Text(
                isHindi ? 'लॉग आउट' : 'Log Off',
                style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16),
              ),
            ),
          ),
          const SizedBox(height: 100),
        ],
      ),
    );
  }

  Widget _buildMedicalIdCard(bool isHindi) {
    return Container(
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: AppColors.border),
        boxShadow: const [BoxShadow(color: Colors.black12, blurRadius: 8, offset: Offset(0, 4))],
      ),
      child: Column(
        children: [
          Padding(
            padding: const EdgeInsets.all(16.0),
            child: Row(
              children: [
                Stack(
                  alignment: Alignment.bottomRight,
                  children: [
                    const CircleAvatar(
                      radius: 36,
                      backgroundColor: AppColors.statusHeaderBg,
                      child: Icon(Icons.person, size: 40, color: AppColors.textSecondary),
                    ),
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                      decoration: BoxDecoration(
                        color: AppColors.primaryRed,
                        borderRadius: BorderRadius.circular(8),
                        border: Border.all(color: AppColors.surface, width: 2),
                      ),
                      child: const Text(
                        'O+',
                        style: TextStyle(color: Colors.white, fontWeight: FontWeight.bold, fontSize: 12),
                      ),
                    ),
                  ],
                ),
                const SizedBox(width: 16),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        isHindi ? 'राहुल शर्मा' : 'Rahul Sharma',
                        style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: AppColors.textPrimary),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        isHindi ? 'जन्म तिथि: 14 अगस्त 1992 (33 वर्ष)' : 'DOB: 14 Aug 1992 (33y)',
                        style: const TextStyle(fontSize: 13, color: AppColors.textSecondary),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16.0),
            child: Row(
              children: [
                _buildMedicalTag(isHindi ? 'पेनिसिलिन एलर्जी' : 'Penicillin Allergy', AppColors.earthquakeOrange),
                const SizedBox(width: 8),
                _buildMedicalTag(isHindi ? 'अस्थमा' : 'Asthma', AppColors.floodBlue),
              ],
            ),
          ),
          const SizedBox(height: 16),
          InkWell(
            onTap: () {},
            child: Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(vertical: 14),
              decoration: const BoxDecoration(
                color: AppColors.primaryRed,
                borderRadius: BorderRadius.only(bottomLeft: Radius.circular(16), bottomRight: Radius.circular(16)),
              ),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  const Icon(Icons.qr_code_2, color: Colors.white, size: 20),
                  const SizedBox(width: 8),
                  Text(
                    isHindi ? 'बचावकर्ता को मेडिकल आईडी दिखाएं' : 'Show Medical ID to Responder',
                    style: const TextStyle(color: Colors.white, fontWeight: FontWeight.bold, fontSize: 14),
                  ),
                ],
              ),
            ),
          )
        ],
      ),
    );
  }

  Widget _buildMedicalTag(String label, Color color) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      decoration: BoxDecoration(
        color: color.withAlpha(20),
        borderRadius: BorderRadius.circular(6),
        border: Border.all(color: color.withAlpha(50)),
      ),
      child: Text(
        label,
        style: TextStyle(color: color, fontWeight: FontWeight.bold, fontSize: 11),
      ),
    );
  }

  Widget _buildHouseholdConfig(bool isHindi) {
    return Card(
      elevation: 0,
      color: AppColors.surface,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12), side: const BorderSide(color: AppColors.border)),
      child: Padding(
        padding: const EdgeInsets.all(16.0),
        child: Column(
          children: [
            _buildCounterRow(Icons.person, isHindi ? 'वयस्क' : 'Adults', isHindi ? '13+ वर्ष' : '13+ years', 2),
            const Divider(color: AppColors.border),
            _buildCounterRow(Icons.child_care, isHindi ? 'बच्चे' : 'Children', isHindi ? '0-12 वर्ष' : '0-12 years', 1),
            const Divider(color: AppColors.border),
            _buildCounterRow(Icons.pets, isHindi ? 'पालतू जानवर' : 'Pets', isHindi ? 'कुत्ते, बिल्लियां, आदि' : 'Dogs, Cats, etc.', 1),
            const SizedBox(height: 12),
            Row(
              children: [
                const Icon(Icons.info_outline, size: 14, color: AppColors.textMuted),
                const SizedBox(width: 6),
                Expanded(
                  child: Text(
                    isHindi 
                        ? 'यह स्वचालित रूप से आपकी उत्तरजीविता चेकलिस्ट और राशनिंग गणनाओं को अपडेट करता है।' 
                        : 'This automatically updates your survival checklists and rationing calculations.',
                    style: const TextStyle(fontSize: 11, color: AppColors.textMuted, fontStyle: FontStyle.italic),
                  ),
                ),
              ],
            )
          ],
        ),
      ),
    );
  }

  Widget _buildCounterRow(IconData icon, String title, String subtitle, int count) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4.0),
      child: Row(
        children: [
          Icon(icon, color: AppColors.textSecondary, size: 24),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(title, style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 15, color: AppColors.textPrimary)),
                Text(subtitle, style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
              ],
            ),
          ),
          Row(
            children: [
              IconButton(onPressed: () {}, icon: const Icon(Icons.remove_circle_outline, color: AppColors.textMuted)),
              Text('$count', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.bold, color: AppColors.textPrimary)),
              IconButton(onPressed: () {}, icon: const Icon(Icons.add_circle_outline, color: AppColors.primaryRed)),
            ],
          )
        ],
      ),
    );
  }

  Widget _buildBluetoothMeshConfig(bool isHindi) {
    return Card(
      elevation: 0,
      color: AppColors.surface,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12), side: const BorderSide(color: AppColors.border)),
      child: Column(
        children: [
          ListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
            title: Text(isHindi ? 'BLE मेश ब्रॉडकास्ट' : 'BLE Mesh Broadcast', style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 15, color: AppColors.textPrimary)),
            subtitle: Text(isHindi ? 'सेल्युलर नेटवर्क विफल होने पर आस-पास के उपकरणों से जुड़ें।' : 'Connect with nearby devices when cellular networks fail.', style: const TextStyle(fontSize: 12, color: AppColors.textSecondary, height: 1.3)),
            trailing: Switch(
              value: true, 
              onChanged: (bool value) {},
              activeColor: AppColors.firstAidGreen,
            ),
          ),
          const Divider(height: 1, color: AppColors.border),
          Padding(
            padding: const EdgeInsets.all(16.0),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(isHindi ? 'आपका नोड आईडी' : 'Your Node ID', style: const TextStyle(fontWeight: FontWeight.bold, color: AppColors.textPrimary)),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                  decoration: BoxDecoration(color: AppColors.background, borderRadius: BorderRadius.circular(6)),
                  child: const Text('NODE-8F2B', style: TextStyle(fontFamily: 'monospace', fontSize: 12, fontWeight: FontWeight.bold)),
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.only(left: 16, right: 16, bottom: 16),
            child: Row(
              children: [
                Container(
                  height: 8,
                  width: 8,
                  decoration: const BoxDecoration(color: AppColors.firstAidGreen, shape: BoxShape.circle),
                ),
                const SizedBox(width: 8),
                Text(isHindi ? '3 नोड्स पास में खोजे गए' : '3 Nodes Discovered Nearby', style: const TextStyle(fontSize: 12, color: AppColors.firstAidGreen, fontWeight: FontWeight.bold)),
              ],
            ),
          )
        ],
      ),
    );
  }

  Widget _buildEmergencyContacts(bool isHindi) {
    return Card(
      elevation: 0,
      color: AppColors.surface,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12), side: const BorderSide(color: AppColors.border)),
      child: Column(
        children: [
          ListTile(
            leading: const CircleAvatar(backgroundColor: AppColors.statusHeaderBg, child: Text('S')),
            title: Text(isHindi ? 'सुनीता शर्मा' : 'Sunita Sharma', style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 14)),
            subtitle: Text(isHindi ? 'पत्नी • +91 98765 43210' : 'Wife • +91 98765 43210', style: const TextStyle(fontSize: 12)),
            trailing: const Icon(Icons.check_circle, color: AppColors.firstAidGreen, size: 20),
          ),
          const Divider(height: 1, color: AppColors.border),
          ListTile(
            leading: const CircleAvatar(backgroundColor: AppColors.statusHeaderBg, child: Text('A')),
            title: Text(isHindi ? 'अमित शर्मा' : 'Amit Sharma', style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 14)),
            subtitle: Text(isHindi ? 'भाई • +91 98765 00000' : 'Brother • +91 98765 00000', style: const TextStyle(fontSize: 12)),
            trailing: const Icon(Icons.check_circle, color: AppColors.firstAidGreen, size: 20),
          ),
          const Divider(height: 1, color: AppColors.border),
          ListTile(
            title: Text(isHindi ? 'संपर्क जोड़ें' : 'Add Contact', style: const TextStyle(color: AppColors.primaryRed, fontWeight: FontWeight.bold, fontSize: 14)),
            leading: const Icon(Icons.person_add_alt_1, color: AppColors.primaryRed),
            onTap: () {},
          )
        ],
      ),
    );
  }

  Widget _buildOfflineStatus(bool isHindi) {
    return Card(
      elevation: 0,
      color: AppColors.surface,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12), side: const BorderSide(color: AppColors.border)),
      child: Padding(
        padding: const EdgeInsets.all(16.0),
        child: Column(
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(isHindi ? 'ऑफ़लाइन मैप्स और गाइड' : 'Offline Maps & Guides', style: const TextStyle(fontWeight: FontWeight.bold, color: AppColors.textPrimary)),
                const Text('850 MB', style: TextStyle(color: AppColors.textSecondary, fontSize: 12)),
              ],
            ),
            const SizedBox(height: 8),
            LinearProgressIndicator(
              value: 1.0,
              backgroundColor: AppColors.statusHeaderBg,
              color: AppColors.firstAidGreen,
              minHeight: 6,
              borderRadius: BorderRadius.circular(4),
            ),
            const SizedBox(height: 8),
            Align(
              alignment: Alignment.centerRight,
              child: Text(isHindi ? 'पूरी तरह से डाउनलोड किया गया' : 'Fully Downloaded', style: const TextStyle(color: AppColors.firstAidGreen, fontSize: 11, fontWeight: FontWeight.bold)),
            )
          ],
        ),
      ),
    );
  }
}