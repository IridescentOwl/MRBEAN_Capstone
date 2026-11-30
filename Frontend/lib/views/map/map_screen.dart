import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import '../../core/constants/app_colors.dart';
import '../../viewmodels/app_shell_viewmodel.dart';

class RescuerMapScreen extends StatelessWidget {
  const RescuerMapScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final shellViewModel = context.watch<AppShellViewModel>();
    final bool isHindi = shellViewModel.currentLanguage == 'HIN';

    return Scaffold(
      backgroundColor: AppColors.background,
      body: Stack(
        children: [
          // 1. Map Layer (Replace this container with GoogleMap or FlutterMap)
          _buildMapPlaceholder(context, isHindi),

          // 2. Top HUD Overlay
          Positioned(
            top: 0,
            left: 0,
            right: 0,
            child: SafeArea(
              bottom: false,
              child: Padding(
                padding: const EdgeInsets.all(16.0),
                child: _buildTopHUD(isHindi, context),
              ),
            ),
          ),

          // 3. Floating Map Controls (Right Side)
          Positioned(
            right: 16,
            top: 140,
            child: _buildMapControls(isHindi),
          ),

          // 4. Bottom Active Target Sheet
          Positioned(
            bottom: 0, // Moved to the bottom edge
            left: 16,
            right: 16,
            child: SafeArea( // Ensures it doesn't get hidden under iOS home indicator
              child: Padding(
                padding: const EdgeInsets.only(bottom: 16.0), // Keeps the floating look
                child: _buildBottomTargetInfo(isHindi),
              ),
            ),
          ),
        ],
      ),
    );
  }

  /// Placeholder for your actual map implementation
  Widget _buildMapPlaceholder(BuildContext context, bool isHindi) {
    return Container(
      width: double.infinity,
      height: double.infinity,
      decoration: BoxDecoration(
        color: AppColors.background,
        image: DecorationImage(
          image: const AssetImage('lib/core/assets/MapOverlay.png'),
          fit: BoxFit.cover,
          colorFilter: ColorFilter.mode(
            AppColors.floodBlue.withAlpha(20),
            BlendMode.srcATop,
          ),
        ),
      ),
    );
  }

  Widget _buildTopHUD(bool isHindi, BuildContext context) {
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
                    isHindi ? 'सेक्टर 4 निकासी' : 'Sector 4 Evac',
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
              color: AppColors.firstAidGreen.withAlpha(30),
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: AppColors.firstAidGreen),
            ),
            child: Row(
              children: [
                const Icon(Icons.satellite_alt,
                    color: AppColors.firstAidGreen, size: 12),
                const SizedBox(width: 4),
                Text(
                  isHindi ? 'GPS लॉक' : 'GPS LOCK',
                  style: const TextStyle(
                      color: AppColors.firstAidGreen,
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

  Widget _buildMapControls(bool isHindi) {
    return Column(
      children: [
        _buildFloatingIconButton(
          icon: Icons.my_location,
          color: AppColors.textPrimary,
          onTap: () {},
        ),
        const SizedBox(height: 12),
        _buildFloatingIconButton(
          icon: Icons.layers,
          color: AppColors.textPrimary,
          onTap: () {},
        ),
        const SizedBox(height: 12),
        _buildFloatingIconButton(
          icon: Icons.wifi_tethering,
          color: Colors.white,
          backgroundColor: AppColors.firstAidGreen,
          onTap: () {},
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

  Widget _buildBottomTargetInfo(bool isHindi) {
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
                      isHindi ? 'निकटतम लक्ष्य: 450मी' : 'NEAREST TARGET: 450m',
                      style: const TextStyle(
                          color: Colors.white,
                          fontWeight: FontWeight.bold,
                          fontSize: 12,
                          letterSpacing: 1),
                    ),
                  ],
                ),
                const Text(
                  'ETA: 4 min',
                  style: TextStyle(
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
                            isHindi ? 'अज्ञात उत्तरजीवी (3 का समूह)' : 'Unknown Survivor (Group of 3)',
                            style: const TextStyle(
                              fontSize: 14,
                              fontWeight: FontWeight.bold,
                              color: AppColors.textPrimary,
                            ),
                          ),
                          const SizedBox(height: 4),
                          Text(
                            isHindi ? 'स्विफ्ट-वाटर गियर की आवश्यकता है' : 'Requires swift-water gear',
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
                    onPressed: () {},
                    icon: const Icon(Icons.navigation),
                    label: Text(
                      isHindi ? 'मार्ग प्रारंभ करें' : 'START ROUTE',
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