package org.mrbean.engine.sampling;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
/** Private real observation, encrypted before storage or transmission. */
public final class Observation {
    public static final class Fix {
        public final double latitude,longitude; public final float accuracy; public final long wallMillis,elapsedMillis;
        public Fix(double lat,double lon,float accuracy,long wall,long elapsed) {
            if(Double.isNaN(lat)||Double.isNaN(lon)||lat < -90||lat > 90||lon < -180||lon > 180||Float.isNaN(accuracy)||Float.isInfinite(accuracy)||accuracy<0||wall<0||elapsed<0) throw new IllegalArgumentException("INVALID_FIX");
            latitude=lat; longitude=lon; this.accuracy=accuracy; wallMillis=wall; elapsedMillis=elapsed;
        }
    }
    public final long createdMillis,elapsedMillis; public final Integer battery; public final boolean charging; public final Fix fix; public final String locationState;
    public Observation(long wall,long elapsed,Integer battery,boolean charging,Fix fix,String state) {
        if(battery!=null&&(battery<0||battery>100)) throw new IllegalArgumentException("INVALID_BATTERY");
        if(!("CACHED".equals(state)||"UNAVAILABLE".equals(state)||"PERMISSION_DENIED".equals(state)||"PROVIDER_DISABLED".equals(state))) throw new IllegalArgumentException("INVALID_LOCATION_STATE");
        createdMillis=wall; elapsedMillis=elapsed; this.battery=battery; this.charging=charging; this.fix=fix!=null&&fix.elapsedMillis<=elapsed?fix:null; locationState=this.fix==null&&"CACHED".equals(state)?"UNAVAILABLE":state;
    }
    public byte[] encode() {
        String location=fix==null?"null":String.format(Locale.ROOT,"{\"latitude\":%.7f,\"longitude\":%.7f,\"accuracyMeters\":%.2f,\"fixTimeMillis\":%d,\"fixAgeMillis\":%d}",fix.latitude,fix.longitude,fix.accuracy,fix.wallMillis,elapsedMillis-fix.elapsedMillis);
        return ("{\"schema\":1,\"data\":\"REAL_DEVICE_OBSERVATION\",\"security\":\"TEST_ONLY_LAB_RECIPIENT\",\"createdMillis\":"+createdMillis+",\"batteryPercent\":"+battery+",\"charging\":"+charging+",\"locationState\":\""+locationState+"\",\"location\":"+location+"}").getBytes(StandardCharsets.UTF_8);
    }
}
