import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:provider/provider.dart';
import 'package:hive_flutter/hive_flutter.dart';
import 'package:mrbean_disaster_management/l10n/app_localizations.dart';
import 'package:mrbean_disaster_management/core/services/local_storage_service.dart';
import 'package:mrbean_disaster_management/viewmodels/app_shell_viewmodel.dart';
import 'package:mrbean_disaster_management/views/shell/main_shell_screen.dart';
import 'core/constants/app_colors.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  await Hive.initFlutter();
  await Hive.openBox('authBox');

  SystemChrome.setSystemUIOverlayStyle(
    const SystemUiOverlayStyle(
      statusBarColor: Colors.transparent,
      statusBarIconBrightness: Brightness.dark,
    ),
  );

  final storageService = LocalStorageService();
  await storageService.init();

  runApp(
    ChangeNotifierProvider(
      create: (_) => AppShellViewModel(storageService),
      child: const MrBeanApp(),
    ),
  );
}

class MrBeanApp extends StatelessWidget {
  const MrBeanApp({super.key});

  @override
  Widget build(BuildContext context) {
    return Consumer<AppShellViewModel>(
      builder: (context, shellViewModel, _) {
        return MaterialApp(
          title: 'MrBean Disaster Management',
          debugShowCheckedModeBanner: false,
          locale: shellViewModel.currentLanguage == 'HIN'
              ? const Locale('hi')
              : const Locale('en'),
          localizationsDelegates: const [
            AppLocalizations.delegate,
            GlobalMaterialLocalizations.delegate,
            GlobalWidgetsLocalizations.delegate,
            GlobalCupertinoLocalizations.delegate,
          ],
          supportedLocales: const [Locale('en'), Locale('hi')],
          theme: ThemeData(
            scaffoldBackgroundColor: AppColors.background,
            colorScheme: ColorScheme.fromSeed(
              seedColor: AppColors.primaryRed,
              primary: AppColors.primaryRed,
              background: AppColors.background,
              surface: AppColors.surface,
            ),
            fontFamily: 'Roboto',
            useMaterial3: true,
          ),
          home: const MainShell(),
        );
      },
    );
  }
}