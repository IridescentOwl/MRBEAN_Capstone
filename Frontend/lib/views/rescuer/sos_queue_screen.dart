import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../core/constants/app_colors.dart';
import '../../core/ui_text.dart';
import '../../data/rescue_data.dart';
import '../../viewmodels/rescue_viewmodel.dart';
import 'detail_sheet.dart';

/// The queue as its own page, opened from the rescuer home screen.
class SosQueuePage extends StatelessWidget {
  const SosQueuePage({super.key});

  @override
  Widget build(BuildContext context) =>
      Scaffold(appBar: AppBar(title: const Text('Triage')), body: const SosQueueScreen());
}

class SosQueueScreen extends StatefulWidget {
  const SosQueueScreen({super.key});

  @override
  State<SosQueueScreen> createState() => _SosQueueScreenState();
}

class _SosQueueScreenState extends State<SosQueueScreen> {
  bool _openOnly = true;

  @override
  Widget build(BuildContext context) {
    final rescue = context.watch<RescueViewModel>();
    final events = rescue.sosNewestFirst.where((e) => !_openOnly || e.triage == Triage.open).toList();
    final me = rescuerPosition(context);
    return Column(
      children: [
        SwitchListTile(
          title: Text(context.tr('Open only', 'केवल खुले')),
          value: _openOnly,
          onChanged: (v) => setState(() => _openOnly = v),
        ),
        Expanded(
          child: events.isEmpty
              ? Center(
                  child: Padding(
                    padding: const EdgeInsets.all(32),
                    child: Text(
                      context.tr('No SOS to show. Run a mesh scan near survivors or connect to the server.',
                          'कोई SOS नहीं। मेश स्कैन करें या सर्वर से जुड़ें।'),
                      textAlign: TextAlign.center,
                    ),
                  ),
                )
              : ListView.builder(
                  itemCount: events.length,
                  itemBuilder: (context, i) {
                    final e = events[i];
                    final survivor = rescue.data.survivors[e.fingerprint];
                    return ListTile(
                      leading: Icon(Icons.sos,
                          color: e.triage == Triage.open ? AppColors.primaryRed : AppColors.textMuted),
                      title: Text(survivor?.displayName ?? 'SOS'),
                      subtitle: Text([
                        ageText(e.raisedMillis),
                        if (e.batteryPercent != null) '${e.batteryPercent}%',
                        e.position == null ? 'no position' : distanceText(me, e.position),
                        sourceText(e.mesh, e.server),
                      ].nonNulls.join(' · ')),
                      trailing: Text(triageText(e.triage)),
                      onTap: () => showDetail(context, e.fingerprint, eventId: e.eventId),
                    );
                  },
                ),
        ),
      ],
    );
  }
}
