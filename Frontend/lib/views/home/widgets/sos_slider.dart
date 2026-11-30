import 'package:flutter/material.dart';
import '../../../core/constants/app_colors.dart';

class SosSlider extends StatefulWidget {
  final Future<void> Function() onSosTriggered;

  const SosSlider({super.key, required this.onSosTriggered});

  @override
  State<SosSlider> createState() => _SosSliderState();
}
class _SosSliderState extends State<SosSlider> {
  double _dragPosition = 0.0;
  bool _isSubmitted = false;
  bool _isDragging = false; 

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        final maxDrag = constraints.maxWidth - 64.0;

        return Column(
          children: [
            Container(
              height: 64,
              width: double.infinity,
              padding: const EdgeInsets.all(4),
              decoration: BoxDecoration(
                color: AppColors.primaryRed,
                borderRadius: BorderRadius.circular(12), // Professional radius
                boxShadow: [
                  BoxShadow(
                    color: AppColors.primaryRed.withAlpha(60),
                    blurRadius: 10,
                    offset: const Offset(0, 4),
                  ),
                ],
              ),
              child: Stack(
                children: [
                  const Center(
                    child: Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        SizedBox(width: 48),
                        Text(
                          'SLIDE FOR SOS  / / / / /',
                          style: TextStyle(
                            color: Colors.white,
                            fontSize: 14,
                            fontWeight: FontWeight.bold,
                            letterSpacing: 2.0,
                          ),
                        ),
                      ],
                    ),
                  ),
                  AnimatedPositioned(
                    duration: _isDragging 
                        ? Duration.zero 
                        : const Duration(milliseconds: 300),
                    curve: Curves.easeOut,
                    left: _dragPosition,
                    top: 0,
                    bottom: 0,
                    child: GestureDetector(
                      onHorizontalDragStart: (details) {
                        if (_isSubmitted) return;
                        setState(() { _isDragging = true; });
                      },
                      onHorizontalDragUpdate: (details) {
                        if (_isSubmitted) return;
                        setState(() {
                          _dragPosition = (_dragPosition + details.delta.dx).clamp(0.0, maxDrag);
                        });
                      },
                      onHorizontalDragEnd: (details) async {
                        if (_isSubmitted) return;
                        setState(() { _isDragging = false; });

                        if (_dragPosition >= maxDrag * 0.85) {
                          setState(() {
                            _dragPosition = maxDrag;
                            _isSubmitted = true;
                          });

                          await widget.onSosTriggered();

                          if (mounted) {
                            setState(() {
                              _dragPosition = 0.0;
                              _isSubmitted = false;
                            });
                          }
                        } else {
                          setState(() { _dragPosition = 0.0; });
                        }
                      },
                      child: Container(
                        width: 56,
                        height: 56,
                        decoration: BoxDecoration(
                          color: Colors.white,
                          borderRadius: BorderRadius.circular(8), // Sharper knob
                        ),
                        child: const Center(
                          child: Text(
                            'SOS',
                            style: TextStyle(
                              color: AppColors.primaryRed,
                              fontSize: 16,
                              fontWeight: FontWeight.w900,
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 8),
            const Text(
              'Severe emergencies only. False alarms are punishable by law.',
              style: TextStyle(
                fontSize: 11,
                color: AppColors.textSecondary,
                fontWeight: FontWeight.w500,
              ),
            ),
          ],
        );
      },
    );
  }
}