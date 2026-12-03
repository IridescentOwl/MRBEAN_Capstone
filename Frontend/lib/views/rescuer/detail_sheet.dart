import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:provider/provider.dart';

import '../../core/constants/app_colors.dart';
import '../../core/ui_text.dart';
import '../../data/geo.dart';
import '../../data/rescue_data.dart';
import '../../viewmodels/mesh_viewmodel.dart';
import '../../viewmodels/rescue_viewmodel.dart';
import '../common/info_card.dart';

Position? rescuerPosition(BuildContext context) {
  final device = context.read<MeshViewModel>().device;
  return Position.of(device?.latitude, device?.longitude, device?.accuracyMeters, device?.fixTimeMillis) ??
      context.read<RescueViewModel>().data.ownPosition;
}

/// "450 m NE", or null when either position is unknown.
String? distanceText(Position? from, Position? to) {
  if (from == null || to == null) return null;
  final meters = distanceMeters(from, to);
  final distance = meters < 1000 ? '${meters.round()} m' : '${(meters / 1000).toStringAsFixed(1)} km';
  return '$distance ${compassDirection(from, to)}';
}

String sourceText(bool mesh, bool server) => mesh && server ? 'mesh + server' : (mesh ? 'mesh' : 'server');

String triageText(Triage t) => switch (t) {
      Triage.open => 'Open',
      Triage.enRoute => 'En route',
      Triage.rescued => 'Rescued',
      Triage.falseAlarm => 'False alarm',
    };

void showDetail(BuildContext context, String fingerprint, {String? eventId}) {
  showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    builder: (_) => DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.7,
      builder: (_, scroll) => _Detail(fingerprint: fingerprint, eventId: eventId, scroll: scroll),
    ),
  );
}

class _Detail extends StatelessWidget {
  const _Detail({required this.fingerprint, required this.eventId, required this.scroll});

  final String fingerprint;
  final String? eventId;
  final ScrollController scroll;

  @override
  Widget build(BuildContext context) {
    final rescue = context.watch<RescueViewModel>();
    final survivor = rescue.data.survivors[fingerprint];
    final event = eventId == null ? null : rescue.data.sos[eventId];
    if (survivor == null) return const SizedBox.shrink();
    final position = event?.position ?? survivor.position;
    final person = survivor.person;
    final distance = distanceText(rescuerPosition(context), position);
    return ListView(
      controller: scroll,
      padding: const EdgeInsets.all(16),
      children: [
        Text(survivor.displayName, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w900)),
        Text(person == null ? 'Not registered' : 'Registered account',
            style: const TextStyle(color: AppColors.textMuted)),
        const SizedBox(height: 8),
        if (event != null) ...[
          InfoRow('SOS raised', ageText(event.raisedMillis)),
          InfoRow('Battery at SOS', event.batteryPercent == null ? 'unknown' : '${event.batteryPercent}%'),
          Wrap(
            spacing: 8,
            children: [
              for (final t in Triage.values)
                ChoiceChip(
                  label: Text(triageText(t)),
                  selected: event.triage == t,
                  onSelected: (_) => rescue.setTriage(event, t),
                ),
            ],
          ),
          const Text('Status is kept on this phone only.',
              style: TextStyle(color: AppColors.textMuted, fontSize: 12)),
          const Divider(),
        ],
        InfoRow('SOS count', '${rescue.data.sosCount(fingerprint)}'),
        InfoRow(
            'Latest battery',
            survivor.batteryPercent == null
                ? 'unknown'
                : '${survivor.batteryPercent}%${survivor.charging == true ? ' charging' : ''}'),
        InfoRow('Reported by their phone', ageText(survivor.reportedMillis)),
        if (survivor.receivedAtMillis != null) InfoRow('Received by server', ageText(survivor.receivedAtMillis)),
        InfoRow('Source', sourceText(survivor.mesh, survivor.server)),
        if (position == null)
          const InfoRow('Position', 'unknown')
        else ...[
          InfoRow('Position', '${position.latitude.toStringAsFixed(5)}, ${position.longitude.toStringAsFixed(5)}'),
          InfoRow('Accuracy', position.accuracyMeters == null ? 'unknown' : '±${position.accuracyMeters!.round()} m'),
          InfoRow('Fix age', ageText(position.fixTimeMillis)),
          if (distance != null) InfoRow('Distance and direction', distance),
          TextButton.icon(
            onPressed: () =>
                Clipboard.setData(ClipboardData(text: '${position.latitude},${position.longitude}')),
            icon: const Icon(Icons.copy),
            label: const Text('Copy coordinates'),
          ),
        ],
        if (person != null) ...[
          const Divider(),
          const Text('CONFIDENTIAL', style: TextStyle(color: AppColors.primaryRed, fontWeight: FontWeight.bold)),
          InfoRow('Phone', person.phoneNumber ?? 'unknown'),
          for (final e in person.medical.entries) InfoRow(_medicalLabels[e.key] ?? e.key, e.value),
        ],
      ],
    );
  }
}

const _medicalLabels = {
  'bloodGroup': 'Blood group',
  'conditions': 'Conditions',
  'medications': 'Medications',
  'allergies': 'Allergies',
  'emergencyContactName': 'Emergency contact',
  'emergencyContactPhone': 'Contact phone',
  'notes': 'Notes',
};
