package org.mrbean.engine;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.XmlResourceParser;
import android.os.Build;
import org.xmlpull.v1.XmlPullParser;

public final class AndroidEngineFactory {
    private AndroidEngineFactory() { }
    /** Compiled XML resources only: no external XML, DTD or entity loading interface. */
    public static EngineConfig loadConfig(Context context, int resourceId) {
        try (XmlResourceParser parser = context.getResources().getXml(resourceId)) {
            while (parser.next() != XmlPullParser.START_TAG) {
                if (parser.getEventType() == XmlPullParser.END_DOCUMENT) throw new IllegalArgumentException("Missing configuration");
            }
            if (!"engine".equals(parser.getName()) || parser.getAttributeCount() != 4) throw new IllegalArgumentException("Invalid configuration root");
            EngineConfig config = new EngineConfig(
                Integer.parseInt(parser.getAttributeValue(null, "schemaVersion")),
                EngineConfig.Profile.valueOf(parser.getAttributeValue(null, "profile")),
                Integer.parseInt(parser.getAttributeValue(null, "observationSeconds")),
                Integer.parseInt(parser.getAttributeValue(null, "routineHistory")));
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.getEventType() == XmlPullParser.START_TAG ||
                    (parser.getEventType() == XmlPullParser.TEXT && !parser.isWhitespace())) {
                    throw new IllegalArgumentException("Unexpected configuration content");
                }
            }
            return config;
        } catch (Exception failure) { throw new IllegalArgumentException("Cannot load engine configuration", failure); }
    }
    public static MeshEngine create(Context context, EngineConfig config) {
        PackageManager manager = context.getPackageManager();
        return new MeshEngine(config, new EngineCapabilities(
            manager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE),
            manager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT), Build.VERSION.SDK_INT));
    }
}
