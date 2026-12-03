import 'package:flutter/material.dart';

import '../../core/constants/app_colors.dart';
import '../../core/ui_text.dart';
import '../../mrbean/mrbean_engine.dart';
import 'server_dialog.dart';

/// Shared layout of the login and sign-up screens: validation, progress and error display.
class AuthForm extends StatefulWidget {
  const AuthForm({
    super.key,
    required this.title,
    required this.subtitle,
    required this.icon,
    required this.fields,
    required this.submitLabel,
    required this.onSubmit,
    required this.footer,
  });

  final String title, subtitle, submitLabel;
  final IconData icon;
  final List<Widget> fields;
  final Future<void> Function() onSubmit;
  final Widget footer;

  @override
  State<AuthForm> createState() => _AuthFormState();
}

class _AuthFormState extends State<AuthForm> {
  final _form = GlobalKey<FormState>();
  bool _busy = false;
  String? _error;

  Future<void> _submit() async {
    if (!_form.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await widget.onSubmit();
    } on MrbeanException catch (e) {
      if (mounted) setState(() => _error = errorText(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: AppColors.background,
        body: SafeArea(
          child: Center(
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(24),
              child: Form(
                key: _form,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Icon(widget.icon, size: 80, color: AppColors.firstAidGreen),
                    const SizedBox(height: 24),
                    Text(widget.title,
                        textAlign: TextAlign.center,
                        style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w900, letterSpacing: 1.5)),
                    const SizedBox(height: 8),
                    Text(widget.subtitle,
                        textAlign: TextAlign.center,
                        style: const TextStyle(fontSize: 14, color: AppColors.textMuted)),
                    const SizedBox(height: 48),
                    for (final field in widget.fields) ...[field, const SizedBox(height: 16)],
                    if (_error != null) Text(_error!, style: const TextStyle(color: AppColors.primaryRed)),
                    const SizedBox(height: 12),
                    ElevatedButton(
                      onPressed: _busy ? null : _submit,
                      style: ElevatedButton.styleFrom(
                        backgroundColor: AppColors.firstAidGreen,
                        foregroundColor: Colors.white,
                        padding: const EdgeInsets.symmetric(vertical: 16),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
                        elevation: 0,
                      ),
                      child: _busy
                          ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                          : Text(widget.submitLabel,
                              style: const TextStyle(fontSize: 16, fontWeight: FontWeight.bold, letterSpacing: 1)),
                    ),
                    const SizedBox(height: 24),
                    widget.footer,
                    TextButton.icon(
                      onPressed: () => showServerDialog(context),
                      style: TextButton.styleFrom(foregroundColor: AppColors.textMuted),
                      icon: const Icon(Icons.dns_outlined, size: 18),
                      label: Text(context.tr('Server', 'सर्वर')),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      );
}

/// The link under the button, as in the original design.
Widget authLink(String question, String action, VoidCallback onPressed) => Wrap(
      alignment: WrapAlignment.center,
      crossAxisAlignment: WrapCrossAlignment.center,
      children: [
        Text(question, style: const TextStyle(color: AppColors.textMuted)),
        TextButton(
          onPressed: onPressed,
          child: Text(action, style: const TextStyle(color: AppColors.firstAidGreen, fontWeight: FontWeight.bold)),
        ),
      ],
    );

OutlineInputBorder _border(Color color) =>
    OutlineInputBorder(borderRadius: BorderRadius.circular(12), borderSide: BorderSide(color: color));

TextFormField authField(
  String label,
  TextEditingController controller, {
  IconData? icon,
  bool password = false,
  TextInputType? type,
  int? maxLength,
  String? Function(String)? validate,
}) =>
    TextFormField(
      controller: controller,
      obscureText: password,
      keyboardType: type,
      maxLength: maxLength,
      decoration: InputDecoration(
        labelText: label,
        counterText: '',
        prefixIcon: icon == null ? null : Icon(icon, color: AppColors.textMuted),
        filled: true,
        fillColor: AppColors.surface,
        border: _border(AppColors.border),
        enabledBorder: _border(AppColors.border),
        focusedBorder: _border(AppColors.firstAidGreen),
      ),
      validator: (v) => validate?.call(v ?? ''),
    );
