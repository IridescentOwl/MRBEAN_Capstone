import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../viewmodels/session_viewmodel.dart';
import '../auth/login_screen.dart';
import 'main_shell_screen.dart';

/// Routes on the stored session, which is readable offline. The role comes only from the server.
class RootScreen extends StatelessWidget {
  const RootScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final session = context.watch<SessionViewModel>().session;
    if (session == null) return const Scaffold(body: Center(child: CircularProgressIndicator()));
    if (!session.loggedIn) return const LoginScreen();
    return MainShell(key: ValueKey(session.isRescuer), isRescuer: session.isRescuer);
  }
}
