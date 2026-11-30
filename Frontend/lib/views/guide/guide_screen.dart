import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import '../../core/constants/app_colors.dart';
import '../../viewmodels/app_shell_viewmodel.dart';

class GuideScreen extends StatelessWidget {
  const GuideScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final shellViewModel = context.watch<AppShellViewModel>();
    final bool isHindi = shellViewModel.currentLanguage == 'HIN';

    return SingleChildScrollView(
      padding: const EdgeInsets.all(16.0),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _buildReadinessScoreCard(isHindi),
          const SizedBox(height: 20),

          _buildContextAwareAlert(isHindi),
          const SizedBox(height: 24),

          Row(
            children: [
              const Icon(Icons.inventory_2_outlined, color: AppColors.textPrimary),
              const SizedBox(width: 8),
              Text(
                isHindi ? 'स्मार्ट चेकलिस्ट' : 'Smart Checklists',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          _buildDynamicChecklistCard(isHindi),
          const SizedBox(height: 24),

          Row(
            children: [
              const Icon(Icons.library_books_outlined, color: AppColors.textPrimary),
              const SizedBox(width: 8),
              Text(
                isHindi ? 'इंटरैक्टिव प्लेबुक' : 'Interactive Playbooks',
                style: const TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),

          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: _buildActionableGuideCard(
                  icon: Icons.medical_services_rounded,
                  bgColor: AppColors.firstAidGreenBg,
                  iconColor: AppColors.firstAidGreen,
                  title: isHindi ? 'प्राथमिक चिकित्सा' : 'First Aid & CPR',
                  description: isHindi
                      ? 'चरण-दर-चरण आघात प्रतिक्रिया।'
                      : 'Step-by-step trauma response.',
                  tags: [Icons.volume_up, Icons.timer],
                  tagText: isHindi ? 'ऑडियो • मेट्रोनोम' : 'Audio • Metronome',
                  isHindi: isHindi,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: _buildActionableGuideCard(
                  icon: Icons.flood_rounded,
                  bgColor: AppColors.floodBlueBg,
                  iconColor: AppColors.floodBlue,
                  title: isHindi ? 'बाढ़' : 'Floods',
                  description: isHindi
                      ? 'निकासी और विद्युत सुरक्षा।'
                      : 'Evacuation & electrical safety.',
                  tags: [Icons.amp_stories_rounded],
                  tagText: isHindi ? 'स्टोरी मोड' : 'Story Mode',
                  isHindi: isHindi,
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: _buildActionableGuideCard(
                  icon: Icons.landscape_rounded,
                  bgColor: AppColors.earthquakeOrangeBg,
                  iconColor: AppColors.earthquakeOrange,
                  title: isHindi ? 'भूकंप' : 'Earthquakes',
                  description: isHindi
                      ? 'झुकें, ढकें, और सुरक्षा।'
                      : 'Drop, cover, and safety.',
                  tags: [Icons.amp_stories_rounded, Icons.flashlight_on],
                  tagText: isHindi ? 'स्टोरी • फ्लैशलाइट' : 'Story • Flashlight',
                  isHindi: isHindi,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: _buildActionableGuideCard(
                  icon: Icons.local_fire_department_rounded,
                  bgColor: AppColors.lightRedBg,
                  iconColor: AppColors.primaryRed,
                  title: isHindi ? 'आग' : 'Fire',
                  description: isHindi
                      ? 'निकासी और धुआं अंदर जाना।'
                      : 'Evacuation and smoke inhalation.',
                  tags: [Icons.volume_up],
                  tagText: isHindi ? 'हैंड्स-फ्री' : 'Hands-Free',
                  isHindi: isHindi,
                ),
              ),
            ],
          ),

          const SizedBox(height: 100), // Bottom padding for nav bar clearance
        ],
      ),
    );
  }


  Widget _buildReadinessScoreCard(bool isHindi) {
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: BoxDecoration(
        color: AppColors.textPrimary,
        borderRadius: BorderRadius.circular(16),
        boxShadow: const [
          BoxShadow(color: Colors.black26, blurRadius: 10, offset: Offset(0, 4))
        ],
      ),
      child: Row(
        children: [
          SizedBox(
            height: 60,
            width: 60,
            child: Stack(
              fit: StackFit.expand,
              children: [
                CircularProgressIndicator(
                  value: 0.65,
                  strokeWidth: 6,
                  backgroundColor: Colors.white.withAlpha(30),
                  valueColor: const AlwaysStoppedAnimation<Color>(AppColors.firstAidGreen),
                  strokeCap: StrokeCap.round,
                ),
                const Center(
                  child: Text(
                    '65%',
                    style: TextStyle(
                        color: Colors.white,
                        fontWeight: FontWeight.bold,
                        fontSize: 16),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 20),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  isHindi ? 'घरेलू तैयारी' : 'Household Readiness',
                  style: const TextStyle(
                      color: Colors.white,
                      fontWeight: FontWeight.w900,
                      fontSize: 16),
                ),
                const SizedBox(height: 4),
                Text(
                  isHindi
                      ? '100% तैयारी तक पहुँचने के लिए अपनी गो-बैग चेकलिस्ट पूरी करें।'
                      : 'Complete your Go-Bag checklist to reach 100% preparedness.',
                  style: const TextStyle(
                      color: AppColors.textMuted, fontSize: 12, height: 1.4),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildContextAwareAlert(bool isHindi) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: AppColors.floodBlueBg,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.floodBlue.withAlpha(50)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(Icons.info_outline_rounded, color: AppColors.floodBlue, size: 24),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  isHindi ? 'मानसून अलर्ट: पटियाला' : 'Monsoon Alert: Patiala',
                  style: const TextStyle(
                      fontWeight: FontWeight.bold,
                      fontSize: 15,
                      color: AppColors.floodBlue),
                ),
                const SizedBox(height: 4),
                Text(
                  isHindi
                      ? 'आपके सेक्टर में जलभराव की उच्च संभावना है। अभी बाढ़ प्रोटोकॉल की समीक्षा करें।'
                      : 'High likelihood of waterlogging in your sector. Review flood protocols now.',
                  style: const TextStyle(
                      fontSize: 13, color: AppColors.textPrimary, height: 1.4),
                ),
                const SizedBox(height: 12),
                InkWell(
                  onTap: () {},
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                    decoration: BoxDecoration(
                      color: AppColors.floodBlue,
                      borderRadius: BorderRadius.circular(8),
                    ),
                    child: Text(
                      isHindi
                          ? 'बाढ़ प्लेबुक सक्रिय करें'
                          : 'Activate Flood Playbook',
                      style: const TextStyle(
                          color: Colors.white,
                          fontWeight: FontWeight.bold,
                          fontSize: 12),
                    ),
                  ),
                )
              ],
            ),
          )
        ],
      ),
    );
  }

  Widget _buildDynamicChecklistCard(bool isHindi) {
    return Card(
      elevation: 0,
      shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(12),
          side: const BorderSide(color: AppColors.border)),
      color: AppColors.surface,
      child: Padding(
        padding: const EdgeInsets.all(16.0),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(
                  isHindi ? '72-घंटे निकासी गो-बैग' : '72-Hour Evacuation Go-Bag',
                  style: const TextStyle(
                      fontWeight: FontWeight.bold,
                      fontSize: 15,
                      color: AppColors.textPrimary),
                ),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                  decoration: BoxDecoration(
                      color: AppColors.statusHeaderBg,
                      borderRadius: BorderRadius.circular(6)),
                  child: Text(
                      isHindi ? '8/24 वस्तुएं' : '8/24 Items',
                      style: const TextStyle(
                          fontSize: 11, fontWeight: FontWeight.bold)),
                )
              ],
            ),
            const SizedBox(height: 12),
            Row(
              children: [
                Text(
                    isHindi ? 'के लिए तैयार: ' : 'Configured for: ',
                    style: const TextStyle(
                        fontSize: 12, color: AppColors.textSecondary)),
                const SizedBox(width: 8),
                _buildFamilyChip(Icons.person, isHindi ? '2 वयस्क' : '2 Adults'),
                const SizedBox(width: 8),
                _buildFamilyChip(Icons.child_care, isHindi ? '1 बच्चा' : '1 Child'),
                const SizedBox(width: 8),
                _buildFamilyChip(Icons.pets, isHindi ? '1 पालतू जानवर' : '1 Pet'),
              ],
            ),
            const SizedBox(height: 16),
            LinearProgressIndicator(
              value: 0.33,
              backgroundColor: AppColors.statusHeaderBg,
              color: AppColors.primaryRed,
              minHeight: 6,
              borderRadius: BorderRadius.circular(4),
            ),
            const SizedBox(height: 16),
            SizedBox(
              width: double.infinity,
              child: Text(
                isHindi
                    ? 'गणना: 12L पानी, बाल चिकित्सा दवाएं, कुत्ते का भोजन चाहिए।'
                    : 'Calculated: Requires 12L Water, Pediatric Meds, Dog Food.',
                style: const TextStyle(
                    fontSize: 12,
                    color: AppColors.textMuted,
                    fontStyle: FontStyle.italic),
              ),
            )
          ],
        ),
      ),
    );
  }

  Widget _buildFamilyChip(IconData icon, String label) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 4),
      decoration: BoxDecoration(
        color: AppColors.background,
        borderRadius: BorderRadius.circular(6),
        border: Border.all(color: AppColors.border),
      ),
      child: Row(
        children: [
          Icon(icon, size: 12, color: AppColors.textSecondary),
          const SizedBox(width: 4),
          Text(label,
              style: const TextStyle(
                  fontSize: 10,
                  fontWeight: FontWeight.bold,
                  color: AppColors.textSecondary)),
        ],
      ),
    );
  }

  Widget _buildActionableGuideCard({
    required IconData icon,
    required Color bgColor,
    required Color iconColor,
    required String title,
    required String description,
    required List<IconData> tags,
    required String tagText,
    required bool isHindi,
  }) {
    return Card(
      elevation: 0,
      color: AppColors.surface,
      shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(12),
          side: const BorderSide(color: AppColors.border)),
      child: Padding(
        padding: const EdgeInsets.all(12.0),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Container(
                    padding: const EdgeInsets.all(8),
                    decoration: BoxDecoration(
                        color: bgColor, borderRadius: BorderRadius.circular(8)),
                    child: Icon(icon, color: iconColor, size: 20)),
                Row(
                  children: tags
                      .map((t) => Padding(
                            padding: const EdgeInsets.only(left: 4),
                            child: Icon(t, size: 16, color: AppColors.textMuted),
                          ))
                      .toList(),
                )
              ],
            ),
            const SizedBox(height: 12),
            Text(title,
                style: const TextStyle(
                    fontSize: 15,
                    fontWeight: FontWeight.bold,
                    color: AppColors.textPrimary)),
            const SizedBox(height: 4),
            Text(description,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                    fontSize: 12,
                    color: AppColors.textSecondary,
                    height: 1.3)),
            const SizedBox(height: 16),
            Row(
              children: [
                Expanded(
                  child: Text(
                    isHindi ? 'शुरू करें ($tagText)' : 'Launch ($tagText)',
                    style: const TextStyle(
                        color: AppColors.primaryRed,
                        fontWeight: FontWeight.bold,
                        fontSize: 11),
                  ),
                ),
                const Icon(Icons.play_circle_filled_rounded,
                    size: 24, color: AppColors.primaryRed),
              ],
            ),
          ],
        ),
      ),
    );
  }
}