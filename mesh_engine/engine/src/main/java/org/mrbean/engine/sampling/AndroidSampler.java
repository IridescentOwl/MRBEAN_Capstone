package org.mrbean.engine.sampling;
import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import java.util.List;
/** Cache-first location; bounded network-provider refresh (300 s / 10 s). Integration E4: in a blackout the network
 * provider usually has no Wi-Fi/cell data, so the same 300 s round also asks GPS for at most 60 s, stopping at the first
 * fix of <= 100 m (requires fine permission). Never a fake fix. */
public final class AndroidSampler implements AutoCloseable {
    private final Context context; private final Handler handler; private final LocationManager manager;
    public static final long GPS_WINDOW=60000; public static final float GPS_GOOD_METERS=100f;
    private Observation.Fix cached; private long nextRefresh; private boolean listening,gpsListening,closed;
    private final Runnable timeout=this::cancelNetwork,gpsTimeout=this::cancelGps;
    private final LocationListener listener=new LocationListener() {
        @Override public void onLocationChanged(Location location) { accept(location); cancelNetwork(); if(good(location)) cancelGps(); }
        @Override public void onProviderDisabled(String provider) { cancelNetwork(); }
        @Override public void onProviderEnabled(String provider) { }
        @Override public void onStatusChanged(String provider,int status,Bundle extras) { }
    };
    private final LocationListener gpsListener=new LocationListener() {
        @Override public void onLocationChanged(Location location) { accept(location); if(good(location)) cancelGps(); }
        @Override public void onProviderDisabled(String provider) { cancelGps(); }
        @Override public void onProviderEnabled(String provider) { }
        @Override public void onStatusChanged(String provider,int status,Bundle extras) { }
    };
    public AndroidSampler(Context context,Handler handler) { this.context=context.getApplicationContext(); this.handler=handler; manager=(LocationManager)context.getSystemService(Context.LOCATION_SERVICE); }
    public static boolean permitted(Context context) { return context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED||context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED; }
    public static boolean enabled(Context context) { LocationManager m=(LocationManager)context.getSystemService(Context.LOCATION_SERVICE); try { return m!=null&&(m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)||m.isProviderEnabled(LocationManager.GPS_PROVIDER)); } catch(RuntimeException ignored) { return false; } }
    @android.annotation.SuppressLint("MissingPermission") public Observation sample() {
        if(closed) throw new IllegalStateException("SAMPLER_CLOSED");
        long now=SystemClock.elapsedRealtime(); String state="UNAVAILABLE";
        if(!permitted(context)) { state="PERMISSION_DENIED"; cancelRefresh(); }
        else if(!enabled(context)) { state="PROVIDER_DISABLED"; cancelRefresh(); }
        else if(manager!=null) try {
            List<String> providers=manager.getProviders(true);
            for(String provider:providers) accept(manager.getLastKnownLocation(provider));
            state=cached==null?"UNAVAILABLE":"CACHED";
            boolean network=providers.contains(LocationManager.NETWORK_PROVIDER),gps=providers.contains(LocationManager.GPS_PROVIDER)&&context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
            if(now>=nextRefresh&&!listening&&!gpsListening&&(network||gps)) {
                nextRefresh=now+300000;
                if(network) { listening=true; manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,0,0,listener,handler.getLooper()); handler.postDelayed(timeout,10000); }
                if(gps) { gpsListening=true; manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,0,0,gpsListener,handler.getLooper()); handler.postDelayed(gpsTimeout,GPS_WINDOW); }
            }
        } catch(SecurityException denied) { state="PERMISSION_DENIED"; cancelRefresh(); }
        catch(RuntimeException unavailable) { state=cached==null?"UNAVAILABLE":"CACHED"; cancelRefresh(); }
        Intent intent=context.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); Integer battery=null; boolean charging=false;
        if(intent!=null) { int level=intent.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=intent.getIntExtra(BatteryManager.EXTRA_SCALE,-1),status=intent.getIntExtra(BatteryManager.EXTRA_STATUS,-1); if(level>=0&&scale>0&&level<=scale) battery=(int)(100L*level/scale); charging=status==BatteryManager.BATTERY_STATUS_CHARGING||status==BatteryManager.BATTERY_STATUS_FULL; }
        return new Observation(System.currentTimeMillis(),now,battery,charging,cached,state);
    }
    private void accept(Location location) {
        if(location==null||!location.hasAccuracy()) return;
        try { Observation.Fix fix=new Observation.Fix(location.getLatitude(),location.getLongitude(),location.getAccuracy(),location.getTime(),location.getElapsedRealtimeNanos()/1000000); if(fix.elapsedMillis<=SystemClock.elapsedRealtime()&&(cached==null||fix.elapsedMillis>cached.elapsedMillis)) cached=fix; } catch(IllegalArgumentException ignored) { }
    }
    private static boolean good(Location location) { return location!=null&&location.hasAccuracy()&&location.getAccuracy()<=GPS_GOOD_METERS; }
    private void cancelRefresh() { cancelNetwork(); cancelGps(); }
    private void cancelNetwork() { handler.removeCallbacks(timeout); if(listening&&manager!=null) { listening=false; try { manager.removeUpdates(listener); } catch(RuntimeException ignored) { } } }
    private void cancelGps() { handler.removeCallbacks(gpsTimeout); if(gpsListening&&manager!=null) { gpsListening=false; try { manager.removeUpdates(gpsListener); } catch(RuntimeException ignored) { } } }
    @Override public void close() { closed=true; cancelRefresh(); }
}
