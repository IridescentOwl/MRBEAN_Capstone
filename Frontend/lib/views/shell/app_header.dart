import 'package:flutter/material.dart';
import '../../core/constants/app_colors.dart';
import '../sos/sos_screen.dart';

class AppHeader extends StatelessWidget {
  final String currentLang;
  final VoidCallback onLangChanged;
  final bool showSettings;
  final VoidCallback onSettingsPressed;

  const AppHeader({
    super.key,
    required this.currentLang,
    required this.onLangChanged,
    required this.showSettings,
    required this.onSettingsPressed,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
      color: AppColors.background,
      child: Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          // Logo Area
          Row(
            children: [
              Container(
                padding: const EdgeInsets.all(6),
                decoration: BoxDecoration(
                  color: AppColors.lightRedBg,
                  borderRadius: BorderRadius.circular(8),
                  border: Border.all(color: AppColors.primaryRed.withAlpha(50)),
                ),
                child: const Icon(
                  Icons.shield_outlined,
                  color: AppColors.primaryRed,
                  size: 20,
                ),
              ),
              const SizedBox(width: 10),
              const Text(
                'MRBEAN',
                style: TextStyle(
                  fontSize: 20,
                  fontWeight: FontWeight.w900,
                  letterSpacing: 1.2,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),

          // Actions Area
          Row(
            children: [
              // Language Toggle
              GestureDetector(
                onTap: onLangChanged,
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
                  decoration: BoxDecoration(
                    color: AppColors.surface,
                    borderRadius: BorderRadius.circular(12),
                    border: Border.all(color: AppColors.border),
                  ),
                  child: Row(
                    children: [
                      Text(
                        'ENG',
                        style: TextStyle(
                          fontSize: 12,
                          fontWeight: currentLang == 'ENG' ? FontWeight.bold : FontWeight.normal,
                          color: currentLang == 'ENG' ? AppColors.textPrimary : AppColors.textMuted,
                        ),
                      ),
                      const SizedBox(width: 8),
                      Text(
                        'हिंदी',
                        style: TextStyle(
                          fontSize: 12,
                          fontWeight: currentLang == 'HIN' ? FontWeight.bold : FontWeight.normal,
                          color: currentLang == 'HIN' ? AppColors.textPrimary : AppColors.textMuted,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
              const SizedBox(width: 12),
              
              // Global SOS Button
              InkWell(
                onTap: () {
                  Navigator.of(context).push(
                    MaterialPageRoute(
                      fullscreenDialog: true,
                      builder: (context) => const SosScreen(),
                    ),
                  );
                },
                borderRadius: BorderRadius.circular(8),
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                  decoration: BoxDecoration(
                    color: AppColors.primaryRed,
                    borderRadius: BorderRadius.circular(8),
                    boxShadow: [
                      BoxShadow(
                        color: AppColors.primaryRed.withAlpha(60),
                        blurRadius: 6,
                        offset: const Offset(0, 2),
                      )
                    ]
                  ),
                  child: const Text(
                    'SOS',
                    style: TextStyle(
                      color: Colors.white,
                      fontWeight: FontWeight.bold,
                      fontSize: 14,
                      letterSpacing: 1.0,
                    ),
                  ),
                ),
              ),

              if (showSettings) ...[
                const SizedBox(width: 8),
                IconButton(
                  onPressed: onSettingsPressed,
                  icon: const Icon(Icons.settings_outlined, color: AppColors.textPrimary),
                ),
              ]
            ],
          ),
        ],
      ),
    );
  }
}