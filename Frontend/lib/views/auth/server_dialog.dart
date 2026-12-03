import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../core/ui_text.dart';
import '../../mrbean/mrbean_engine.dart';
import '../../viewmodels/session_viewmodel.dart';

Future<void> showServerDialog(BuildContext context) async {
  final engine = context.read<SessionViewModel>().engine;
  final messenger = ScaffoldMessenger.of(context);
  var current = '';
  try {
    current = await engine.serverUrl() ?? '';
  } on MrbeanException {
    // Start from an empty field.
  }
  if (!context.mounted) return;
  final url = await showDialog<String>(
    context: context,
    builder: (dialog) {
      var value = current;
      return AlertDialog(
        title: const Text('Server address'),
        content: TextFormField(
          initialValue: current,
          keyboardType: TextInputType.url,
          decoration: const InputDecoration(hintText: 'http://192.168.1.20:8080'),
          onChanged: (v) => value = v,
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(dialog), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(dialog, value), child: const Text('Save')),
        ],
      );
    },
  );
  if (url == null) return;
  try {
    await engine.setServer(url);
  } on MrbeanException catch (e) {
    messenger.showSnackBar(SnackBar(content: Text(errorText(e))));
  }
}
