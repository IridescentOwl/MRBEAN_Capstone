import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../core/constants/app_colors.dart';
import '../../core/ui_text.dart';
import '../../viewmodels/rescue_viewmodel.dart';
import 'detail_sheet.dart';

class SurvivorListScreen extends StatelessWidget {
  const SurvivorListScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final rescue = context.watch<RescueViewModel>();
    final survivors = rescue.data.survivors.values.toList()
      ..sort((a, b) => (b.reportedMillis ?? 0).compareTo(a.reportedMillis ?? 0));
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('Survivors', 'पीड़ित'))),
      body: survivors.isEmpty
          ? Center(child: Text(context.tr('No survivors yet.', 'अभी कोई पीड़ित नहीं।')))
          : ListView.builder(
              itemCount: survivors.length,
              itemBuilder: (context, i) {
                final s = survivors[i];
                final sos = rescue.data.sosCount(s.fingerprint);
                return ListTile(
                  leading: Icon(sos > 0 ? Icons.sos : Icons.person,
                      color: sos > 0 ? AppColors.primaryRed : AppColors.textSecondary),
                  title: Text(s.displayName),
                  subtitle: Text([
                    ageText(s.reportedMillis),
                    s.batteryPercent == null ? 'battery unknown' : '${s.batteryPercent}%',
                    s.position == null ? 'no position' : 'has position',
                    sourceText(s.mesh, s.server),
                  ].join(' · ')),
                  trailing: sos > 0 ? Text('$sos SOS') : null,
                  onTap: () => showDetail(context, s.fingerprint),
                );
              },
            ),
    );
  }
}
