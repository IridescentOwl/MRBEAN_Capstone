import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../core/ui_text.dart';
import '../../l10n/app_localizations.dart';
import '../../viewmodels/session_viewmodel.dart';
import 'auth_form.dart';

/// Creates a survivor account (every new account is one). Rescuer access is granted by an administrator, never chosen here.
class SignupScreen extends StatefulWidget {
  const SignupScreen({super.key});

  @override
  State<SignupScreen> createState() => _SignupScreenState();
}

class _SignupScreenState extends State<SignupScreen> {
  static const _medical = {
    'bloodGroup': ('Blood group', 8),
    'conditions': ('Medical conditions', 500),
    'medications': ('Medications', 500),
    'allergies': ('Allergies', 500),
    'emergencyContactName': ('Emergency contact name', 100),
    'emergencyContactPhone': ('Emergency contact phone', 20),
    'notes': ('Notes', 500),
  };

  final _name = TextEditingController();
  final _email = TextEditingController();
  final _phone = TextEditingController();
  final _password = TextEditingController();
  final _confirm = TextEditingController();
  late final _extra = {for (final key in _medical.keys) key: TextEditingController()};

  @override
  void dispose() {
    for (final c in [_name, _email, _phone, _password, _confirm, ..._extra.values]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _register() async {
    final navigator = Navigator.of(context);
    final medical = {
      for (final e in _extra.entries)
        if (e.value.text.trim().isNotEmpty) e.key: e.value.text.trim(),
    };
    await context.read<SessionViewModel>().register({
      'fullName': _name.text.trim(),
      'email': _email.text.trim(),
      'phoneNumber': _phone.text.trim(),
      'password': _password.text,
      if (medical.isNotEmpty) 'medical': medical,
    });
    // The root screen now shows the app; close this page on top of it.
    navigator.popUntil((route) => route.isFirst);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context)!;
    final required = context.tr('Required', 'आवश्यक');
    final differ = context.tr('Passwords differ', 'पासवर्ड अलग हैं');
    return AuthForm(
      title: l10n.createAccount,
      subtitle: l10n.signupSubtitle,
      icon: Icons.person_add_alt_1_outlined,
      submitLabel: l10n.signupButton,
      onSubmit: _register,
      fields: [
        authField(l10n.fullNameLabel, _name, icon: Icons.person_outline, maxLength: 100, validate: (v) => v.trim().isEmpty ? required : null),
        authField(l10n.emailLabel, _email, icon: Icons.email_outlined,
            type: TextInputType.emailAddress,
            validate: (v) => RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$').hasMatch(v.trim()) ? null : required),
        authField(context.tr('Phone number', 'फ़ोन नंबर'), _phone, icon: Icons.phone_outlined,
            type: TextInputType.phone,
            validate: (v) => RegExp(r'^\+?[0-9 ()-]{7,20}$').hasMatch(v.trim()) ? null : '7–20 digits'),
        authField(l10n.passwordLabel, _password, icon: Icons.lock_outline,
            password: true, validate: (v) => v.length < 8 || v.length > 128 ? '8–128' : null),
        authField(context.tr('Confirm password', 'पासवर्ड दोबारा'), _confirm, icon: Icons.lock_outline,
            password: true, validate: (v) => v == _password.text ? null : differ),
        ExpansionTile(
          title: Text(context.tr('Medical information (optional)', 'चिकित्सा जानकारी (वैकल्पिक)')),
          maintainState: true,
          children: [
            for (final e in _medical.entries)
              Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: authField(e.value.$1, _extra[e.key]!, maxLength: e.value.$2),
              ),
          ],
        ),
      ],
      footer: authLink(l10n.alreadyHaveAccount, l10n.loginLink, () => Navigator.of(context).pop()),
    );
  }
}
