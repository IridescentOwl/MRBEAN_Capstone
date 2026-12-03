import 'dart:convert';

int? asInt(Object? v) => v is num ? v.toInt() : null;
double? asDouble(Object? v) => v is num ? v.toDouble() : null;
String? asString(Object? v) => v is String && v.isNotEmpty ? v : null;
Map<String, dynamic>? asMap(Object? v) => v is Map ? Map<String, dynamic>.from(v) : null;

/// Server instants arrive as ISO-8601 strings.
int? asInstant(Object? v) => v is String ? DateTime.tryParse(v)?.millisecondsSinceEpoch : asInt(v);

class MeshStatus {
  const MeshStatus({
    this.running = false,
    this.role = 'STOPPED',
    this.members = 0,
    this.directPeers = 0,
    this.records = 0,
    this.storedBytes = 0,
    this.pendingUpload = 0,
    this.receipts = 0,
    this.serverConfigured = false,
    this.rescuer = false,
    this.neighborSos = 0,
    this.ownSos = 0,
    this.lastUpload,
  });

  final bool running, serverConfigured, rescuer;
  final String role;
  final int members, directPeers, records, storedBytes, pendingUpload, receipts, neighborSos, ownSos;
  final String? lastUpload;

  factory MeshStatus.fromJson(Map<String, dynamic> j) => MeshStatus(
        running: j['running'] == true,
        role: asString(j['role']) ?? 'STOPPED',
        members: asInt(j['members']) ?? 0,
        directPeers: asInt(j['directPeers']) ?? 0,
        records: asInt(j['records']) ?? 0,
        storedBytes: asInt(j['storedBytes']) ?? 0,
        pendingUpload: asInt(j['pendingUpload']) ?? 0,
        receipts: asInt(j['receipts']) ?? 0,
        serverConfigured: j['serverConfigured'] == true,
        rescuer: j['rescuer'] == true,
        neighborSos: asInt(j['neighborSos']) ?? 0,
        ownSos: asInt(j['ownSos']) ?? 0,
        lastUpload: asString(j['lastUpload']),
      );
}

class UserSummary {
  const UserSummary({this.fullName, this.email, this.phoneNumber, this.medical = const {}});

  final String? fullName, email, phoneNumber;
  final Map<String, String> medical;

  factory UserSummary.fromJson(Map<String, dynamic> j) => UserSummary(
        fullName: asString(j['fullName']),
        email: asString(j['email']),
        phoneNumber: asString(j['phoneNumber']),
        medical: {
          for (final e in (asMap(j['medical']) ?? const <String, dynamic>{}).entries)
            if (asString(e.value) != null) e.key: e.value as String,
        },
      );

  Map<String, dynamic> toJson() =>
      {'fullName': fullName, 'email': email, 'phoneNumber': phoneNumber, 'medical': medical};
}

bool isRescuerRole(String? role) => role == 'RESCUER' || role == 'ADMIN';

class Session {
  const Session({required this.loggedIn, this.role, this.user});

  final bool loggedIn;
  final String? role;
  final UserSummary? user;

  bool get isRescuer => isRescuerRole(role);

  factory Session.fromJson(Map<String, dynamic> j) {
    final user = asMap(j['user']);
    return Session(
      loggedIn: j['loggedIn'] == true,
      role: asString(j['role']),
      user: user == null ? null : UserSummary.fromJson(user),
    );
  }
}

class LoginResult {
  const LoginResult({required this.role, required this.offlineRescuerAccess});

  final String role;
  final bool offlineRescuerAccess;

  factory LoginResult.fromJson(Map<String, dynamic> j) => LoginResult(
        role: asString(j['role']) ?? 'SURVIVOR',
        offlineRescuerAccess: j['offlineRescuerAccess'] == true,
      );
}

/// The decrypted content of one record (mesh_engine/docs/engine-api.md).
class Observation {
  const Observation({
    this.createdMillis,
    this.batteryPercent,
    this.charging,
    this.locationState,
    this.latitude,
    this.longitude,
    this.accuracyMeters,
    this.fixTimeMillis,
  });

  final int? createdMillis, batteryPercent, fixTimeMillis;
  final bool? charging;
  final String? locationState;
  final double? latitude, longitude, accuracyMeters;

  /// Null for synthetic harness loads and anything that is not a schema 1 observation.
  static Observation? parse(String? plaintext) {
    if (plaintext == null || plaintext.startsWith('TEST_ONLY SYNTHETIC')) return null;
    // SOS records from before 25 Oct 2026 carry text first and the observation on the last line.
    final text = plaintext.startsWith('TEST_ONLY REAL SOS REQUEST') ? plaintext.trim().split('\n').last : plaintext;
    Object? json;
    try {
      json = jsonDecode(text);
    } on FormatException {
      return null;
    }
    if (json is! Map<String, dynamic> || json['schema'] != 1) return null;
    final location = asMap(json['location']);
    return Observation(
      createdMillis: asInt(json['createdMillis']),
      batteryPercent: asInt(json['batteryPercent']),
      charging: json['charging'] is bool ? json['charging'] as bool : null,
      locationState: asString(json['locationState']),
      latitude: asDouble(location?['latitude']),
      longitude: asDouble(location?['longitude']),
      accuracyMeters: asDouble(location?['accuracyMeters']),
      fixTimeMillis: asInt(location?['fixTimeMillis']),
    );
  }
}
