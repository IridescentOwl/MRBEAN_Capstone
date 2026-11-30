enum SafeZoneType { shelter, water, firstAid }

class SafeZone {
  final String id;
  final String title;
  final String subTitle;
  final SafeZoneType type;
  final double latitude;
  final double longitude;
  final double distanceKm;
  final int walkingMinutes;
  final double rating;
  final int currentCapacity;
  final int maxCapacity;

  const SafeZone({
    required this.id,
    required this.title,
    required this.subTitle,
    required this.type,
    required this.latitude,
    required this.longitude,
    required this.distanceKm,
    required this.walkingMinutes,
    required this.rating,
    required this.currentCapacity,
    required this.maxCapacity,
  });
}