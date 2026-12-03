import 'package:flutter/widgets.dart';
import 'package:provider/provider.dart';

import '../mrbean/mrbean_engine.dart';
import '../viewmodels/app_shell_viewmodel.dart';

extension UiText on BuildContext {
  /// English or Hindi, following the app's language switch. Use inside build methods.
  String tr(String english, String hindi) =>
      select<AppShellViewModel, bool>((m) => m.currentLanguage == 'HIN') ? hindi : english;
}

String ageText(int? millis, {int? now}) {
  if (millis == null) return 'time unknown';
  final age = (now ?? DateTime.now().millisecondsSinceEpoch) - millis;
  // A reporting phone's clock may run ahead.
  if (age < -60000) return 'time unknown';
  final minutes = age ~/ 60000;
  if (minutes < 1) return 'just now';
  if (minutes < 60) return '$minutes min ago';
  if (minutes < 48 * 60) return '${minutes ~/ 60} h ago';
  return '${minutes ~/ 1440} d ago';
}

String errorText(MrbeanException e) => switch (e.code) {
      'SERVER_URL_NOT_SET' => 'Set the server address first (Server link on the login screen).',
      'SERVER_URL_INVALID' => 'Use an address like http://192.168.1.20:8080',
      'SERVER_UNREACHABLE' =>
        "Can't reach the server. Check that you are on the same Wi-Fi, or try later. Offline features still work.",
      'INVALID_CREDENTIALS' => 'Wrong email/phone or password.',
      'EMAIL_ALREADY_REGISTERED' => 'This email already has an account. Log in instead.',
      'PHONE_ALREADY_REGISTERED' => 'This phone number already has an account. Log in instead.',
      'VALIDATION_FAILED' => e.message ?? 'Check the values you entered.',
      'DEVICE_LINKED_TO_ANOTHER_ACCOUNT' =>
        'This phone already belongs to another account, so rescuer access cannot be used on it. Use your own phone.',
      'INVALID_PHONE' => 'Phone number must have 7 to 15 digits.',
      'RECIPIENT_KEY_MISMATCH' => 'This app does not match this server (different keys).',
      'NOT_LOGGED_IN' => 'Please log in again.',
      'RESCUER_NOT_PROVISIONED' => 'Offline rescuer access is not set up. Log in once while online.',
      'QUERY_SNAPSHOT_LIMIT' => 'This phone holds too many records to read at once.',
      'SOS_REQUIRES_RUNNING_SERVICE' => 'The mesh is off. Start it to send an SOS.',
      'NATIVE_START_DENIED_OR_UNAVAILABLE' => 'The mesh could not start. Check permissions and battery settings.',
      'UNSUPPORTED_DEVICE' => 'This device is not supported for the mesh.',
      _ when e.code.startsWith('ACCOUNT_') =>
        'This account is ${e.code.substring(8).toLowerCase()}. Contact an administrator.',
      _ => 'Something went wrong (${e.code}). Try again.',
    };
