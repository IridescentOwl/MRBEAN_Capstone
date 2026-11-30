import 'package:flutter/material.dart';
import '../../core/constants/app_colors.dart';
import '../home/widgets/sos_slider.dart';

class SosScreen extends StatelessWidget {
  const SosScreen({super.key});

  void _showSosSuccessDialog(BuildContext context) {
    showDialog(
      context: context,
      barrierDismissible: false, 
      builder: (BuildContext dialogContext) {
        return AlertDialog(
          backgroundColor: AppColors.surface,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
            side: BorderSide(color: AppColors.primaryRed.withAlpha(50), width: 1),
          ),
          contentPadding: const EdgeInsets.all(24),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  color: AppColors.lightRedBg,
                  shape: BoxShape.circle,
                  border: Border.all(color: AppColors.primaryRed.withAlpha(50), width: 2),
                ),
                child: const Icon(
                  Icons.podcasts_rounded,
                  color: AppColors.primaryRed,
                  size: 48,
                ),
              ),
              const SizedBox(height: 20),
              
              const Text(
                'SOS Broadcast Active',
                style: TextStyle(
                  fontSize: 20,
                  fontWeight: FontWeight.w900,
                  color: AppColors.textPrimary,
                ),
                textAlign: TextAlign.center,
              ),
              const SizedBox(height: 12),
              
              const Text(
                'Your emergency signal and live coordinates have been transmitted to nearby mesh nodes and your registered contacts.',
                style: TextStyle(
                  fontSize: 14,
                  color: AppColors.textSecondary,
                  height: 1.5,
                ),
                textAlign: TextAlign.center,
              ),
              const SizedBox(height: 28),
              
              SizedBox(
                width: double.infinity,
                child: ElevatedButton(
                  style: ElevatedButton.styleFrom(
                    backgroundColor: AppColors.primaryRed,
                    foregroundColor: Colors.white,
                    padding: const EdgeInsets.symmetric(vertical: 14),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(8),
                    ),
                    elevation: 0,
                  ),
                  onPressed: () {
                    Navigator.of(dialogContext).pop();
                    
                    Navigator.of(context).pop();
                  },
                  child: const Text(
                    'Understood',
                    style: TextStyle(
                      fontWeight: FontWeight.bold,
                      fontSize: 14,
                      letterSpacing: 0.5,
                    ),
                  ),
                ),
              ),
            ],
          ),
        );
      },
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.background,
      appBar: AppBar(
        backgroundColor: Colors.transparent,
        elevation: 0,
        leading: IconButton(
          icon: const Icon(Icons.close, color: AppColors.textPrimary),
          onPressed: () => Navigator.of(context).pop(),
        ),
        title: const Text(
          'Emergency SOS',
          style: TextStyle(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.bold,
            fontSize: 16,
          ),
        ),
        centerTitle: true,
      ),
      body: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 24.0, vertical: 16.0),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            const Spacer(),
            
            Container(
              padding: const EdgeInsets.all(32),
              decoration: BoxDecoration(
                color: AppColors.lightRedBg,
                shape: BoxShape.circle,
                border: Border.all(color: AppColors.primaryRed.withAlpha(30), width: 2),
              ),
              child: const Icon(
                Icons.cell_tower_rounded,
                color: AppColors.primaryRed,
                size: 72,
              ),
            ),
            const SizedBox(height: 32),
            
            const Text(
              'Broadcast Emergency Signal',
              style: TextStyle(
                fontSize: 22,
                fontWeight: FontWeight.w900,
                color: AppColors.textPrimary,
              ),
            ),
            const SizedBox(height: 12),
            const Text(
              'Activating this will securely broadcast your live coordinates to nearby mesh network nodes, registered emergency contacts, and local authorities.',
              textAlign: TextAlign.center,
              style: TextStyle(
                fontSize: 14,
                color: AppColors.textSecondary,
                height: 1.5,
              ),
            ),
            const Spacer(),

            SosSlider(
              onSosTriggered: () async {
                await Future.delayed(const Duration(seconds: 1));
                
                if (context.mounted) {
                  _showSosSuccessDialog(context);
                }
              },
            ),
            const SizedBox(height: 48),
          ],
        ),
      ),
    );
  }
}