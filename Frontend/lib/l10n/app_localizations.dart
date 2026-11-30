import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_localizations_en.dart';
import 'app_localizations_hi.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppLocalizations
/// returned by `AppLocalizations.of(context)`.
///
/// Applications need to include `AppLocalizations.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'l10n/app_localizations.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppLocalizations.localizationsDelegates,
///   supportedLocales: AppLocalizations.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppLocalizations.supportedLocales
/// property.
abstract class AppLocalizations {
  AppLocalizations(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppLocalizations? of(BuildContext context) {
    return Localizations.of<AppLocalizations>(context, AppLocalizations);
  }

  static const LocalizationsDelegate<AppLocalizations> delegate =
      _AppLocalizationsDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[
    Locale('en'),
    Locale('hi'),
  ];

  /// No description provided for @appTitle.
  ///
  /// In en, this message translates to:
  /// **'MrBean Disaster Management'**
  String get appTitle;

  /// No description provided for @commandCenter.
  ///
  /// In en, this message translates to:
  /// **'COMMAND CENTER'**
  String get commandCenter;

  /// No description provided for @gpsLock.
  ///
  /// In en, this message translates to:
  /// **'GPS LOCK'**
  String get gpsLock;

  /// No description provided for @activeAlertTitle.
  ///
  /// In en, this message translates to:
  /// **'ACTIVE ALERT: SEVERE FLOODING'**
  String get activeAlertTitle;

  /// No description provided for @floodAlertDesc.
  ///
  /// In en, this message translates to:
  /// **'Ghaggar River water levels critically high. Evacuation recommended for Sector 4 and surrounding low-lying areas.'**
  String get floodAlertDesc;

  /// No description provided for @viewSafeZones.
  ///
  /// In en, this message translates to:
  /// **'View Safe Zones'**
  String get viewSafeZones;

  /// No description provided for @emergencyBroadcast.
  ///
  /// In en, this message translates to:
  /// **'EMERGENCY BROADCAST'**
  String get emergencyBroadcast;

  /// No description provided for @broadcastSOS.
  ///
  /// In en, this message translates to:
  /// **'BROADCAST SOS'**
  String get broadcastSOS;

  /// No description provided for @transmitMethod.
  ///
  /// In en, this message translates to:
  /// **'Transmits via Cellular & Bluetooth Mesh'**
  String get transmitMethod;

  /// No description provided for @tacticalActions.
  ///
  /// In en, this message translates to:
  /// **'TACTICAL ACTIONS'**
  String get tacticalActions;

  /// No description provided for @firstAid.
  ///
  /// In en, this message translates to:
  /// **'First Aid'**
  String get firstAid;

  /// No description provided for @checklists.
  ///
  /// In en, this message translates to:
  /// **'Checklists'**
  String get checklists;

  /// No description provided for @meshChat.
  ///
  /// In en, this message translates to:
  /// **'Mesh Chat'**
  String get meshChat;

  /// No description provided for @systemReadiness.
  ///
  /// In en, this message translates to:
  /// **'SYSTEM READINESS'**
  String get systemReadiness;

  /// No description provided for @meshNetwork.
  ///
  /// In en, this message translates to:
  /// **'Mesh Network'**
  String get meshNetwork;

  /// No description provided for @offlineData.
  ///
  /// In en, this message translates to:
  /// **'Offline Data'**
  String get offlineData;

  /// No description provided for @devicePower.
  ///
  /// In en, this message translates to:
  /// **'Device Power'**
  String get devicePower;

  /// No description provided for @searchHint.
  ///
  /// In en, this message translates to:
  /// **'Search shelters, water, first-aid'**
  String get searchHint;

  /// No description provided for @safeZone.
  ///
  /// In en, this message translates to:
  /// **'SAFE ZONE'**
  String get safeZone;

  /// No description provided for @communityHall.
  ///
  /// In en, this message translates to:
  /// **'Community Hall'**
  String get communityHall;

  /// No description provided for @shelters.
  ///
  /// In en, this message translates to:
  /// **'Shelters'**
  String get shelters;

  /// No description provided for @water.
  ///
  /// In en, this message translates to:
  /// **'Water'**
  String get water;

  /// No description provided for @hazards.
  ///
  /// In en, this message translates to:
  /// **'Hazards'**
  String get hazards;

  /// No description provided for @closestShelter.
  ///
  /// In en, this message translates to:
  /// **'CLOSEST SHELTER'**
  String get closestShelter;

  /// No description provided for @capacityInfo.
  ///
  /// In en, this message translates to:
  /// **'Capacity: 240/500 • Food & Water Available'**
  String get capacityInfo;

  /// No description provided for @walking.
  ///
  /// In en, this message translates to:
  /// **'WALKING'**
  String get walking;

  /// No description provided for @distance.
  ///
  /// In en, this message translates to:
  /// **'DISTANCE'**
  String get distance;

  /// No description provided for @startNavigation.
  ///
  /// In en, this message translates to:
  /// **'Start Navigation'**
  String get startNavigation;

  /// No description provided for @mapOfflineReady.
  ///
  /// In en, this message translates to:
  /// **'Sector 4 Map: Offline Ready'**
  String get mapOfflineReady;

  /// No description provided for @showMedicalId.
  ///
  /// In en, this message translates to:
  /// **'Show Medical ID to Responder'**
  String get showMedicalId;

  /// No description provided for @householdConfig.
  ///
  /// In en, this message translates to:
  /// **'Household Configuration'**
  String get householdConfig;

  /// No description provided for @adults.
  ///
  /// In en, this message translates to:
  /// **'Adults'**
  String get adults;

  /// No description provided for @children.
  ///
  /// In en, this message translates to:
  /// **'Children'**
  String get children;

  /// No description provided for @pets.
  ///
  /// In en, this message translates to:
  /// **'Pets'**
  String get pets;

  /// No description provided for @bleMeshBroadcast.
  ///
  /// In en, this message translates to:
  /// **'BLE Mesh Broadcast'**
  String get bleMeshBroadcast;

  /// No description provided for @nodesDiscovered.
  ///
  /// In en, this message translates to:
  /// **'3 Nodes Discovered Nearby'**
  String get nodesDiscovered;

  /// No description provided for @emergencyNetwork.
  ///
  /// In en, this message translates to:
  /// **'Emergency Network'**
  String get emergencyNetwork;

  /// No description provided for @householdReadiness.
  ///
  /// In en, this message translates to:
  /// **'Household Readiness'**
  String get householdReadiness;

  /// No description provided for @readinessSub.
  ///
  /// In en, this message translates to:
  /// **'Complete your Go-Bag checklist to reach 100% preparedness.'**
  String get readinessSub;

  /// No description provided for @monsoonAlert.
  ///
  /// In en, this message translates to:
  /// **'Monsoon Alert: Patiala'**
  String get monsoonAlert;

  /// No description provided for @activatePlaybook.
  ///
  /// In en, this message translates to:
  /// **'Activate Flood Playbook'**
  String get activatePlaybook;

  /// No description provided for @smartChecklists.
  ///
  /// In en, this message translates to:
  /// **'Smart Checklists'**
  String get smartChecklists;

  /// No description provided for @evacuationBag.
  ///
  /// In en, this message translates to:
  /// **'72-Hour Evacuation Go-Bag'**
  String get evacuationBag;

  /// No description provided for @interactivePlaybooks.
  ///
  /// In en, this message translates to:
  /// **'Interactive Playbooks'**
  String get interactivePlaybooks;

  /// No description provided for @waterloggingAlert.
  ///
  /// In en, this message translates to:
  /// **'High likelihood of waterlogging in your sector. Review flood protocols now.'**
  String get waterloggingAlert;

  /// No description provided for @itemsCount.
  ///
  /// In en, this message translates to:
  /// **'8/24 Items'**
  String get itemsCount;

  /// No description provided for @configuredFor.
  ///
  /// In en, this message translates to:
  /// **'Configured for:'**
  String get configuredFor;

  /// No description provided for @calculatedNeeds.
  ///
  /// In en, this message translates to:
  /// **'Calculated: Requires 12L Water, Pediatric Meds, Dog Food.'**
  String get calculatedNeeds;

  /// No description provided for @firstAidTitle.
  ///
  /// In en, this message translates to:
  /// **'First Aid & CPR'**
  String get firstAidTitle;

  /// No description provided for @firstAidDesc.
  ///
  /// In en, this message translates to:
  /// **'Step-by-step trauma response.'**
  String get firstAidDesc;

  /// No description provided for @audioMetronome.
  ///
  /// In en, this message translates to:
  /// **'Audio • Metronome'**
  String get audioMetronome;

  /// No description provided for @floodsTitle.
  ///
  /// In en, this message translates to:
  /// **'Floods'**
  String get floodsTitle;

  /// No description provided for @floodsDesc.
  ///
  /// In en, this message translates to:
  /// **'Evacuation & electrical safety.'**
  String get floodsDesc;

  /// No description provided for @storyMode.
  ///
  /// In en, this message translates to:
  /// **'Story Mode'**
  String get storyMode;

  /// No description provided for @earthquakesTitle.
  ///
  /// In en, this message translates to:
  /// **'Earthquakes'**
  String get earthquakesTitle;

  /// No description provided for @earthquakesDesc.
  ///
  /// In en, this message translates to:
  /// **'Drop, cover, and safety.'**
  String get earthquakesDesc;

  /// No description provided for @storyFlashlight.
  ///
  /// In en, this message translates to:
  /// **'Story • Flashlight'**
  String get storyFlashlight;

  /// No description provided for @fireTitle.
  ///
  /// In en, this message translates to:
  /// **'Fire'**
  String get fireTitle;

  /// No description provided for @fireDesc.
  ///
  /// In en, this message translates to:
  /// **'Evacuation and smoke inhalation.'**
  String get fireDesc;

  /// No description provided for @handsFree.
  ///
  /// In en, this message translates to:
  /// **'Hands-Free'**
  String get handsFree;

  /// No description provided for @launch.
  ///
  /// In en, this message translates to:
  /// **'Launch'**
  String get launch;

  /// No description provided for @welcomeBack.
  ///
  /// In en, this message translates to:
  /// **'WELCOME BACK'**
  String get welcomeBack;

  /// No description provided for @loginSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Access your command center'**
  String get loginSubtitle;

  /// No description provided for @emailLabel.
  ///
  /// In en, this message translates to:
  /// **'Email Address'**
  String get emailLabel;

  /// No description provided for @passwordLabel.
  ///
  /// In en, this message translates to:
  /// **'Password'**
  String get passwordLabel;

  /// No description provided for @loginButton.
  ///
  /// In en, this message translates to:
  /// **'SECURE LOGIN'**
  String get loginButton;

  /// No description provided for @noAccount.
  ///
  /// In en, this message translates to:
  /// **'No access code?'**
  String get noAccount;

  /// No description provided for @signupLink.
  ///
  /// In en, this message translates to:
  /// **'Request Access'**
  String get signupLink;

  /// No description provided for @createAccount.
  ///
  /// In en, this message translates to:
  /// **'INITIALIZE ACCOUNT'**
  String get createAccount;

  /// No description provided for @signupSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Register your household'**
  String get signupSubtitle;

  /// No description provided for @fullNameLabel.
  ///
  /// In en, this message translates to:
  /// **'Full Name'**
  String get fullNameLabel;

  /// No description provided for @signupButton.
  ///
  /// In en, this message translates to:
  /// **'CREATE ACCOUNT'**
  String get signupButton;

  /// No description provided for @alreadyHaveAccount.
  ///
  /// In en, this message translates to:
  /// **'Already registered?'**
  String get alreadyHaveAccount;

  /// No description provided for @loginLink.
  ///
  /// In en, this message translates to:
  /// **'Login Here'**
  String get loginLink;
}

class _AppLocalizationsDelegate
    extends LocalizationsDelegate<AppLocalizations> {
  const _AppLocalizationsDelegate();

  @override
  Future<AppLocalizations> load(Locale locale) {
    return SynchronousFuture<AppLocalizations>(lookupAppLocalizations(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['en', 'hi'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppLocalizationsDelegate old) => false;
}

AppLocalizations lookupAppLocalizations(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'en':
      return AppLocalizationsEn();
    case 'hi':
      return AppLocalizationsHi();
  }

  throw FlutterError(
    'AppLocalizations.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
