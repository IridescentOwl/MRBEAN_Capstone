import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../core/constants/app_colors.dart';
import '../../core/ui_text.dart';
import '../../viewmodels/mesh_viewmodel.dart';
import '../../viewmodels/rescue_viewmodel.dart';

class StatusBanners extends StatelessWidget {
  const StatusBanners({super.key, required this.isRescuer});

  final bool isRescuer;

  @override
  Widget build(BuildContext context) {
    final mesh = context.watch<MeshViewModel>();
    final rescue = context.watch<RescueViewModel>();
    return Column(
      children: [
        if (!mesh.status.running)
          _Banner(
            color: AppColors.earthquakeOrange,
            text: mesh.error != null ? errorText(mesh.error!) : context.tr('Mesh is off', 'मेश बंद है'),
            action: context.tr('Start', 'शुरू करें'),
            onAction: mesh.startMesh,
          ),
        if (mesh.neighborSosAlert)
          _Banner(
            color: AppColors.primaryRed,
            text: context.tr(
                'Someone near you has sent an SOS. Stay safe, tell rescuers, help only if it is safe.',
                'आपके पास किसी ने SOS भेजा है। सुरक्षित रहें, बचावकर्मियों को बताएं।'),
            action: 'OK',
            onAction: mesh.acknowledgeNeighborSos,
          ),
        if (isRescuer && rescue.unseenSos > 0)
          _Banner(
            color: AppColors.primaryRed,
            text: context.tr('${rescue.unseenSos} new SOS', '${rescue.unseenSos} नए SOS'),
            action: context.tr('Dismiss', 'हटाएं'),
            onAction: rescue.dismissAlert,
          ),
      ],
    );
  }
}

class _Banner extends StatelessWidget {
  const _Banner({required this.color, required this.text, required this.action, required this.onAction});

  final Color color;
  final String text, action;
  final VoidCallback onAction;

  @override
  Widget build(BuildContext context) => Material(
        color: color,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 4, 8, 4),
          child: Row(
            children: [
              const Icon(Icons.warning_amber_rounded, color: Colors.white),
              const SizedBox(width: 8),
              Expanded(child: Text(text, style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w600))),
              TextButton(
                onPressed: onAction,
                child: Text(action, style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w900)),
              ),
            ],
          ),
        ),
      );
}
