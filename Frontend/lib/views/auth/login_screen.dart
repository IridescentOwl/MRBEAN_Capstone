import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../core/ui_text.dart';
import '../../l10n/app_localizations.dart';
import '../../viewmodels/session_viewmodel.dart';
import 'auth_form.dart';
import 'signup_screen.dart';

class LoginScreen extends StatefulWidget {
  const LoginScreen({super.key});

  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  final _identifier = TextEditingController();
  final _password = TextEditingController();

  @override
  void dispose() {
    _identifier.dispose();
    _password.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context)!;
    final required = context.tr('Required', 'आवश्यक');
    return AuthForm(
      title: l10n.welcomeBack,
      subtitle: l10n.loginSubtitle,
      icon: Icons.security_outlined,
      submitLabel: l10n.loginButton,
      onSubmit: () => context.read<SessionViewModel>().login(_identifier.text.trim(), _password.text),
      fields: [
        authField(context.tr('Email or phone', 'ईमेल या फ़ोन'), _identifier,
            icon: Icons.email_outlined,
            validate: (v) => v.trim().isEmpty ? required : null),
        authField(l10n.passwordLabel, _password, icon: Icons.lock_outline, password: true, validate: (v) => v.isEmpty ? required : null),
      ],
      footer: authLink(l10n.noAccount, l10n.signupLink,
          () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const SignupScreen()))),
    );
  }
}
