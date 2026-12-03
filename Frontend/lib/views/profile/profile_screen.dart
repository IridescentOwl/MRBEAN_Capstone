import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import '../../core/constants/app_colors.dart';
import '../../viewmodels/app_shell_viewmodel.dart';
import '../../core/ui_text.dart';
import '../../data/models/mrbean_models.dart';
import '../../mrbean/mrbean_engine.dart';
import '../../viewmodels/mesh_viewmodel.dart';
import '../../viewmodels/rescue_viewmodel.dart';
import '../../viewmodels/session_viewmodel.dart';
import '../auth/server_dialog.dart';

class ProfileScreen extends StatelessWidget {
  const ProfileScreen({super.key});

  Future<void> _handleLogOff(BuildContext context, {bool removeAccess = false}) async {
    final session = context.read<SessionViewModel>();
    final rescue = context.read<RescueViewModel>();
    final messenger = ScaffoldMessenger.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: Text(removeAccess ? 'Log out and remove offline access?' : 'Log out?'),
        content: Text(removeAccess
            ? 'Cached survivor data is deleted from this phone. The mesh and automatic upload keep running.'
            : 'The mesh and automatic upload keep running.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(dialog, false), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(dialog, true), child: const Text('Log out')),
        ],
      ),
    );
    if (confirmed != true) return;
    try {
      if (removeAccess) await rescue.forget();
      await session.logout(removeAccess: removeAccess);
    } on MrbeanException catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(errorText(e))));
    }
  }

  Future<void> _checkRole(BuildContext context) async {
    final session = context.read<SessionViewModel>();
    final messenger = ScaffoldMessenger.of(context);
    try {
      await session.refreshRole();
      messenger.showSnackBar(SnackBar(content: Text(session.notice ?? 'Account is up to date.')));
    } on MrbeanException catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(errorText(e))));
    }
  }

  @override
  Widget build(BuildContext context) {
    final shellViewModel = context.watch<AppShellViewModel>();
    final bool isHindi = shellViewModel.currentLanguage == 'HIN';
    final session = context.watch<SessionViewModel>().session;
    final mesh = context.watch<MeshViewModel>();
    final user = session?.user;

    return SingleChildScrollView(
      padding: const EdgeInsets.all(16.0),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _buildMedicalIdCard(context, isHindi, user),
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
          _buildBluetoothMeshConfig(isHindi, mesh),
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
          _buildEmergencyContacts(context, isHindi, user),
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
          const SizedBox(height: 8),
          Wrap(
            alignment: WrapAlignment.center,
            children: [
              TextButton(
                  onPressed: () => _checkRole(context), child: Text(isHindi ? 'भूमिका जाँचें' : 'Check my role')),
              TextButton(
                  onPressed: () => showServerDialog(context), child: Text(isHindi ? 'सर्वर पता' : 'Server address')),
              TextButton(
                  onPressed: mesh.engine.openBatterySettings,
                  child: Text(isHindi ? 'बैटरी सेटिंग' : 'Battery settings')),
              TextButton(
                  onPressed: () => shellViewModel.toggleLanguage(isHindi ? 'ENG' : 'HIN'),
                  child: Text(isHindi ? 'English' : 'हिंदी')),
              if (session?.isRescuer == true)
                TextButton(
                    onPressed: () => _handleLogOff(context, removeAccess: true),
                    child: const Text('Log out and remove offline access')),
            ],
          ),
          const SizedBox(height: 100),
        ],
      ),
    );
  }

  void _showMedicalId(BuildContext context, UserSummary? user) {
    const labels = {
      'bloodGroup': 'Blood group',
      'conditions': 'Conditions',
      'medications': 'Medications',
      'allergies': 'Allergies',
      'emergencyContactName': 'Emergency contact',
      'emergencyContactPhone': 'Contact phone',
      'notes': 'Notes',
    };
    final medical = user?.medical ?? const <String, String>{};
    showDialog<void>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: Text(user?.fullName ?? 'Medical ID'),
        content: SingleChildScrollView(
          child: Text(medical.isEmpty
              ? 'No medical information was saved with this account.'
              : medical.entries.map((e) => '${labels[e.key] ?? e.key}: ${e.value}').join('\n')),
        ),
        actions: [TextButton(onPressed: () => Navigator.pop(dialog), child: const Text('Close'))],
      ),
    );
  }

  Widget _buildMedicalIdCard(BuildContext context, bool isHindi, UserSummary? user) {
    final medical = user?.medical ?? const <String, String>{};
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
                      child: Text(
                        medical['bloodGroup'] ?? '?',
                        style: const TextStyle(color: Colors.white, fontWeight: FontWeight.bold, fontSize: 12),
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
                        user?.fullName ?? '—',
                        style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: AppColors.textPrimary),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        [user?.phoneNumber, user?.email].nonNulls.join(' · '),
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
            child: Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                if (medical['allergies'] != null)
                  _buildMedicalTag(medical['allergies']!, AppColors.earthquakeOrange),
                if (medical['conditions'] != null) _buildMedicalTag(medical['conditions']!, AppColors.floodBlue),
              ],
            ),
          ),
          const SizedBox(height: 16),
          InkWell(
            onTap: () => _showMedicalId(context, user),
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

  Widget _buildBluetoothMeshConfig(bool isHindi, MeshViewModel mesh) {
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
              value: mesh.status.running,
              onChanged: (bool value) => value ? mesh.startMesh() : mesh.stopMesh(),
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
                  child: FutureBuilder<String?>(
                    future: mesh.engine.sourceFingerprint().catchError((_) => null),
                    builder: (_, id) => Text(
                        id.data == null ? '—' : 'NODE-${id.data!.substring(0, 4).toUpperCase()}',
                        style: const TextStyle(fontFamily: 'monospace', fontSize: 12, fontWeight: FontWeight.bold)),
                  ),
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
                  decoration: BoxDecoration(
                      color: mesh.status.running ? AppColors.firstAidGreen : AppColors.earthquakeOrange,
                      shape: BoxShape.circle),
                ),
                const SizedBox(width: 8),
                Text(!mesh.status.running
                    ? (isHindi ? 'मेश बंद है' : 'Mesh is off')
                    : (isHindi
                        ? '${mesh.status.directPeers} नोड्स पास में खोजे गए'
                        : '${mesh.status.directPeers} Nodes Discovered Nearby'),
                    style: TextStyle(
                        fontSize: 12,
                        color: mesh.status.running ? AppColors.firstAidGreen : AppColors.earthquakeOrange,
                        fontWeight: FontWeight.bold)),
              ],
            ),
          )
        ],
      ),
    );
  }

  Widget _buildEmergencyContacts(BuildContext context, bool isHindi, UserSummary? user) {
    final name = user?.medical['emergencyContactName'];
    final phone = user?.medical['emergencyContactPhone'];
    return Card(
      elevation: 0,
      color: AppColors.surface,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12), side: const BorderSide(color: AppColors.border)),
      child: Column(
        children: [
          if (name != null || phone != null) ...[
            ListTile(
              leading: CircleAvatar(backgroundColor: AppColors.statusHeaderBg, child: Text((name ?? '?').substring(0, 1))),
              title: Text(name ?? '—', style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 14)),
              subtitle: Text(phone ?? '—', style: const TextStyle(fontSize: 12)),
              trailing: const Icon(Icons.check_circle, color: AppColors.firstAidGreen, size: 20),
            ),
            const Divider(height: 1, color: AppColors.border),
          ],
          ListTile(
            title: Text(isHindi ? 'संपर्क जोड़ें' : 'Add Contact', style: const TextStyle(color: AppColors.primaryRed, fontWeight: FontWeight.bold, fontSize: 14)),
            leading: const Icon(Icons.person_add_alt_1, color: AppColors.primaryRed),
            onTap: () => ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
                content: Text('An emergency contact can be added when creating the account. Editing is not available yet.'))),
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
                Text(isHindi ? 'केवल गाइड' : 'Guides only', style: const TextStyle(color: AppColors.textSecondary, fontSize: 12)),
              ],
            ),
            const SizedBox(height: 8),
            LinearProgressIndicator(
              value: 0.5,
              backgroundColor: AppColors.statusHeaderBg,
              color: AppColors.firstAidGreen,
              minHeight: 6,
              borderRadius: BorderRadius.circular(4),
            ),
            const SizedBox(height: 8),
            Align(
              alignment: Alignment.centerRight,
              child: Text(isHindi ? 'ऑफ़लाइन मैप डाउनलोड नहीं' : 'Offline maps not downloaded', style: const TextStyle(color: AppColors.firstAidGreen, fontSize: 11, fontWeight: FontWeight.bold)),
            )
          ],
        ),
      ),
    );
  }
}