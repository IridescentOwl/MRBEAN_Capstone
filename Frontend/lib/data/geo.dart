import 'dart:math';

import 'rescue_data.dart';

double distanceMeters(Position a, Position b) {
  const radius = 6371000.0;
  final lat1 = a.latitude * pi / 180, lat2 = b.latitude * pi / 180;
  final dLat = lat2 - lat1, dLon = (b.longitude - a.longitude) * pi / 180;
  final h = pow(sin(dLat / 2), 2) + cos(lat1) * cos(lat2) * pow(sin(dLon / 2), 2);
  return 2 * radius * asin(min(1.0, sqrt(h.toDouble())));
}

/// Eight-point compass direction from [from] to [to].
String compassDirection(Position from, Position to) {
  final lat1 = from.latitude * pi / 180, lat2 = to.latitude * pi / 180;
  final dLon = (to.longitude - from.longitude) * pi / 180;
  final bearing =
      atan2(sin(dLon) * cos(lat2), cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)) * 180 / pi;
  return const ['N', 'NE', 'E', 'SE', 'S', 'SW', 'W', 'NW'][(((bearing + 360) % 360 + 22.5) ~/ 45) % 8];
}

/// Survivors close together on screen. A map grouping only; unrelated to the mesh's cluster heads.
class MapGroup {
  MapGroup(this.members);

  final List<Survivor> members;

  double get latitude => members.fold(0.0, (sum, s) => sum + s.position!.latitude) / members.length;
  double get longitude => members.fold(0.0, (sum, s) => sum + s.position!.longitude) / members.length;
}

/// Groups survivors that fall in the same square of a grid of [cellDegrees]. No position, no marker.
List<MapGroup> groupByGrid(Iterable<Survivor> survivors, double cellDegrees) {
  final cells = <(int, int), List<Survivor>>{};
  for (final s in survivors) {
    final p = s.position;
    if (p == null) continue;
    cells.putIfAbsent(((p.latitude / cellDegrees).floor(), (p.longitude / cellDegrees).floor()), () => []).add(s);
  }
  return [for (final members in cells.values) MapGroup(members)];
}

/// Grid size for a web-mercator zoom level: roughly 60 screen pixels.
double cellDegreesForZoom(double zoom) => 360 / pow(2, zoom) * 60 / 256;
