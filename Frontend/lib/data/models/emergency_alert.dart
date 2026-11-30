class EmergencyAlert {
  final String id;
  final String tag;
  final String source;
  final String timestamp;
  final String imageUrl;
  final String title;
  final String body;
  final String highlightedText;

  const EmergencyAlert({
    required this.id,
    required this.tag,
    required this.source,
    required this.timestamp,
    required this.imageUrl,
    required this.title,
    required this.body,
    required this.highlightedText,
  });
}