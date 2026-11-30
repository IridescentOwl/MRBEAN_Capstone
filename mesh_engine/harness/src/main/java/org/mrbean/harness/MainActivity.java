package org.mrbean.harness;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.EditText;
import org.mrbean.engine.DebugFoundation;
import org.mrbean.engine.DebugSecurity;
import org.mrbean.engine.NativeEngineService;
import android.content.Intent;
import android.net.Uri;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.mrbean.engine.EngineConfig;
import org.mrbean.engine.MeshEngine;
import java.util.UUID;

public final class MainActivity extends Activity {
    private TextView status;
    private TextView outcome;
    private Button start, stop, debug, normal;
    private boolean pending;
    private TextView repositoryStatus;
    private EditText recordNumber;
    private TextView securityStatus;
    private TextView nativeStatus;
    private final ExecutorService importWorker=Executors.newSingleThreadExecutor();
    private final ExecutorService backendWorker=Executors.newSingleThreadExecutor();
    private org.mrbean.engine.MeshApi meshApi;
    private TextView backendStatus;
    private static final int GRANT_IMPORT=201, RECORD_IMPORT=202;
    private HarnessApplication app() { return (HarnessApplication) getApplication(); }
    @Override public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        meshApi=new org.mrbean.engine.MeshApi(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding + 24, padding, padding + 24);
        TextView heading = new TextView(this); heading.setText("MRBEAN engine · 0.12 online backend integration lab"); heading.setTextSize(24); content.addView(heading);
        status = new TextView(this); status.setTextSize(17); content.addView(status);
        start = button(content, "Start engine", () -> request(true));
        stop = button(content, "Stop engine", () -> request(false));
        debug = button(content, "Use DEBUG profile", () -> configure(EngineConfig.Profile.DEBUG));
        normal = button(content, "Use NORMAL profile", () -> configure(EngineConfig.Profile.NORMAL));
        button(content, "Refresh diagnostics", this::render);
        outcome = new TextView(this); outcome.setText("No lifecycle request yet."); content.addView(outcome);
        TextView nativeHeading=new TextView(this); nativeHeading.setText("Phase 3 · REAL device sampling / TEST_ONLY lab recipient"); nativeHeading.setTextSize(20); content.addView(nativeHeading);
        button(content,"Request location / notification permissions",()->{
            java.util.ArrayList<String> permissions=new java.util.ArrayList<>();
            permissions.add(android.Manifest.permission.ACCESS_COARSE_LOCATION); permissions.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
            if(android.os.Build.VERSION.SDK_INT>=33) permissions.add(android.Manifest.permission.POST_NOTIFICATIONS);
            requestPermissions(permissions.toArray(new String[0]),301);
        });
        button(content,"Start native sampling service",()->{
            try { NativeEngineService.start(this,app().engine().status().config.profile); nativeStatus.setText("Start requested. Refresh in 2 s. First observation after 60 s."); }
            catch(RuntimeException denied) { nativeStatus.setText("NATIVE_START_DENIED_OR_UNAVAILABLE"); }
        });
        button(content,"Stop native service",()->{ stopService(new Intent(this,NativeEngineService.class)); nativeStatus.setText("Stop requested; committed records kept."); });
        button(content,"Inspect native service / encrypted store",()->{
            nativeStatus.setText(NativeEngineService.diagnostics);
            app().security().request(UUID.randomUUID().toString(),DebugSecurity.Action.INSPECT,null,app().engine().status().config.profile,(id,result,error)->runOnUiThread(()->{ if(!isDestroyed()) nativeStatus.setText(NativeEngineService.diagnostics+"\n"+(error==null?result:error)); }));
        });
        nativeStatus=new TextView(this); nativeStatus.setTextIsSelectable(true); nativeStatus.setText(NativeEngineService.diagnostics); content.addView(nativeStatus);
        TextView bleHeading=new TextView(this); bleHeading.setText("Phase 4 · Real offline BLE"); bleHeading.setTextSize(20); content.addView(bleHeading);
        button(content,"Request Bluetooth permissions",()->{
            if(android.os.Build.VERSION.SDK_INT>=31) requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_SCAN,android.Manifest.permission.BLUETOOTH_CONNECT,android.Manifest.permission.BLUETOOTH_ADVERTISE},302);
            else requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,android.Manifest.permission.ACCESS_FINE_LOCATION},302);
        });
        button(content,"Inspect BLE peers / transfer",()->nativeStatus.setText(NativeEngineService.diagnostics+"\n"+NativeEngineService.radioDiagnostics));
        button(content,"DEBUG send selected encrypted envelope",()->{
            if(!NativeEngineService.running) { nativeStatus.setText("Start native service first."); return; }
            startService(new Intent(this,NativeEngineService.class).setAction(NativeEngineService.SEND)); nativeStatus.setText("Manual send requested. Inspect BLE peers / transfer in 2 s.");
        });
        TextView syncHeading=new TextView(this); syncHeading.setText("Phase 5 · Exact checklist / 120–180 s diffusion"); syncHeading.setTextSize(20); content.addView(syncHeading);
        button(content,"Inspect checklist sync / next timer",()->nativeStatus.setText(NativeEngineService.diagnostics+"\n"+NativeEngineService.radioDiagnostics+"\n"+NativeEngineService.syncDiagnostics));
        button(content,"DEBUG sync now",()->{
            if(!NativeEngineService.running) { nativeStatus.setText("Start native service first."); return; }
            startService(new Intent(this,NativeEngineService.class).setAction(NativeEngineService.SYNC)); nativeStatus.setText("Debug sync requested; inspect progress in 2 s. This is not routine timer evidence.");
        });
        TextView sosHeading=new TextView(this); sosHeading.setText("Phase 6 - SOS (location only, no open/close)"); sosHeading.setTextSize(20); content.addView(sosHeading);
        button(content,"Create SOS with current real observation",()->{
            if(!NativeEngineService.running) { nativeStatus.setText("Start native service first."); return; }
            NativeEngineService.sos(this); nativeStatus.setText("SOS requested; direct neighbors get "+org.mrbean.engine.security.NeighborSosAlerts.ALERTS+" alerts, "+org.mrbean.engine.security.NeighborSosAlerts.ALERT_INTERVAL_MS/1000+" s apart. Inspect native service for the durable result.");
        });
        button(content,"Inspect direct-neighbor SOS alerts",()->security(DebugSecurity.Action.INSPECT_NEIGHBOR_SOS,null));
        button(content,"Inspect SOS events / alerts sent",()->{ security(DebugSecurity.Action.INSPECT_SOS,null); nativeStatus.setText(NativeEngineService.sosAlertDiagnostics); });
        button(content,"Begin authorized rescuer collection (8 items)",()->security(DebugSecurity.Action.BEGIN_QUERY,null));
        button(content,"Next authorized rescuer collection page",()->security(DebugSecurity.Action.NEXT_QUERY,null));
        TextView wifiHeading=new TextView(this); wifiHeading.setText("Phase 7 - Wi-Fi Direct / explicit contact"); wifiHeading.setTextSize(20); content.addView(wifiHeading);
        button(content,"Request Wi-Fi Direct permissions",()->{
            if(android.os.Build.VERSION.SDK_INT>=33) requestPermissions(new String[]{android.Manifest.permission.NEARBY_WIFI_DEVICES},303);
            else requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION},303);
        });
        button(content,"Inspect Wi-Fi Direct peers / discovered addresses",()->nativeStatus.setText(NativeEngineService.wifiDiagnostics));
        EditText wifiAddress=new EditText(this); wifiAddress.setHint("Discovered Wi-Fi Direct address (XX:XX:XX:XX:XX:XX)"); wifiAddress.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(17)}); content.addView(wifiAddress);
        button(content,"Connect selected Wi-Fi Direct address",()->wifiCommand(NativeEngineService.WIFI_CONNECT,wifiAddress.getText().toString().trim()));
        button(content,"Disconnect Wi-Fi Direct group",()->wifiCommand(NativeEngineService.WIFI_DISCONNECT,null));
        button(content,"DEBUG sync over confirmed Wi-Fi Direct",()->wifiCommand(NativeEngineService.WIFI_SYNC,null));
        TextView clusterHeading=new TextView(this); clusterHeading.setText("Phase 8 - Cluster / coupled coordinator"); clusterHeading.setTextSize(20); content.addView(clusterHeading);
        button(content,"Inspect cluster roles / membership / heartbeat",()->nativeStatus.setText(NativeEngineService.clusterDiagnostics));
        TextView merkleHeading=new TextView(this); merkleHeading.setText("Phase 9 - Merkle / hybrid sync"); merkleHeading.setTextSize(20); content.addView(merkleHeading);
        EditText syncNumber=new EditText(this); syncNumber.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); syncNumber.setHint("Number for the DEBUG action below"); content.addView(syncNumber);
        button(content,"DEBUG set Merkle crossover bytes (0 = always Merkle)",()->security(DebugSecurity.Action.SET_SYNC_CROSSOVER,syncNumber.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        button(content,"DEBUG set encrypted store cap (15-512 records)",()->security(DebugSecurity.Action.SET_STORE_CAP,syncNumber.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        button(content,"DEBUG add N encrypted synthetic load records (1-200)",()->security(DebugSecurity.Action.SYNTHETIC_LOAD,syncNumber.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        button(content,"Inspect sync mode / last session metrics",()->nativeStatus.setText(NativeEngineService.syncDiagnostics+"\nMetrics CSV folder: "+NativeEngineService.metricsLocation));
        TextView deliveryHeading=new TextView(this); deliveryHeading.setText("Phase 10 - Optional internet / lab ingest (TEST_ONLY)"); deliveryHeading.setTextSize(20); content.addView(deliveryHeading);
        EditText ingest=new EditText(this); ingest.setHint("http://LAPTOP-IP:8080/mrbean [optional token]"); ingest.setSingleLine(true); content.addView(ingest);
        button(content,"DEBUG save lab ingest endpoint",()->security(DebugSecurity.Action.SET_INGEST,ingest.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        button(content,"DEBUG clear lab ingest endpoint",()->security(DebugSecurity.Action.CLEAR_INGEST,null));
        button(content,"Inspect probes / gateway / upload",()->nativeStatus.setText(NativeEngineService.deliveryDiagnostics()+"\n"+NativeEngineService.clusterDiagnostics));
        button(content,"Inspect delivery queue / receipts",()->security(DebugSecurity.Action.INSPECT_DELIVERY,null));
        TextView backendHeading=new TextView(this); backendHeading.setText("Phase 12 - Online backend (real MRBEAN server)"); backendHeading.setTextSize(20); content.addView(backendHeading);
        EditText serverRoot=field(content,"Server root: http://LAPTOP-IP:8080 (no /mrbean)");
        EditText accountName=field(content,"Full name (register only)");
        EditText accountEmail=field(content,"Email (register, or log in with it)");
        EditText accountPhone=field(content,"Phone number (register, or log in with it)");
        EditText accountPassword=field(content,"Password (8+ characters)"); accountPassword.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        button(content,"Save server address",()->{
            String url=serverRoot.getText().toString().trim();
            if(!url.matches("https?://[A-Za-z0-9.:\\[\\]_-]{1,200}")) { backendStatus.setText("SERVER_URL_INVALID: use http://LAPTOP-IP:8080"); return; }
            new BackendBridge.PreferencesSession(this).put(BackendBridge.SERVER,url); backendStatus.setText("Saved server "+url+". Now register or log in.");
        });
        button(content,"Register account (links this phone, sets automatic upload)",()->account(manager->manager.register(new org.json.JSONObject().put("fullName",accountName.getText().toString().trim()).put("email",accountEmail.getText().toString().trim()).put("phoneNumber",accountPhone.getText().toString().trim()).put("password",accountPassword.getText().toString()).toString())));
        button(content,"Log in (email, or phone if email empty, + password)",()->{ String email=accountEmail.getText().toString().trim(); String identifier=email.isEmpty()?accountPhone.getText().toString().trim():email; account(manager->manager.login(identifier,accountPassword.getText().toString())); });
        button(content,"Refresh role from server (RESCUER gets offline key)",()->account(org.mrbean.client.AccountManager::refresh));
        button(content,"Show session stored on this phone",()->account(org.mrbean.client.AccountManager::sessionJson));
        button(content,"Show engine status (MeshApi)",()->meshApi.status(this::showBackend));
        button(content,"Show this phone's engine identity (public keys)",()->meshApi.identity(this::showBackend));
        button(content,"Rescuer offline: decrypt everything on this phone",()->meshApi.rescuerSnapshot(this::showBackend));
        button(content,"Rescuer online: server SOS queue",()->account(manager->manager.rescuer("sos")));
        button(content,"Rescuer online: server survivors",()->account(manager->manager.rescuer("survivors")));
        button(content,"Rescuer online: server stats",()->account(manager->manager.rescuer("stats")));
        button(content,"Log out (automatic upload keeps running)",()->account(manager->manager.logout(false)));
        backendStatus=new TextView(this); backendStatus.setTextIsSelectable(true); backendStatus.setText("Save the server address, then register (first time) or log in. Upload then runs on its own whenever this phone reaches the server."); content.addView(backendStatus);
        TextView strategyHeading=new TextView(this); strategyHeading.setText("Phase 11 - Cluster strategy comparison"); strategyHeading.setTextSize(20); content.addView(strategyHeading);
        EditText strategyIndex=new EditText(this); strategyIndex.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); strategyIndex.setHint("0 Custom, 1 G-DMAC, 2 MOBIC, 3 Passive, 4 HEED-inspired"); content.addView(strategyIndex);
        button(content,"DEBUG select cluster strategy (restart service to apply)",()->security(DebugSecurity.Action.SET_STRATEGY,strategyIndex.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        TextView recordHeading=new TextView(this); recordHeading.setText("Phase 1 · SYNTHETIC / TEST_ONLY"); recordHeading.setTextSize(20); content.addView(recordHeading);
        recordNumber=new EditText(this); recordNumber.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); recordNumber.setText("12"); recordNumber.setHint("Record count or test cap"); content.addView(recordNumber);
        button(content,"Generate N synthetic records",()->data(DebugFoundation.Action.GENERATE));
        button(content,"Inspect stored metadata",()->data(DebugFoundation.Action.INSPECT));
        button(content,"Inject duplicate",()->data(DebugFoundation.Action.DUPLICATE));
        button(content,"Inject 103 then 101 (gap 102)",()->data(DebugFoundation.Action.OUT_OF_ORDER));
        button(content,"Insert missing 102",()->data(DebugFoundation.Action.GAP_REPAIR));
        button(content,"Inject same-ID conflict",()->data(DebugFoundation.Action.CONFLICT));
        button(content,"Set test cap to number above",()->data(DebugFoundation.Action.SET_CAP));
        button(content,"Fail next record transaction",()->data(DebugFoundation.Action.FAIL_NEXT));
        button(content,"Generate protected test record",()->data(DebugFoundation.Action.PROTECTED));
        repositoryStatus=new TextView(this); repositoryStatus.setTextIsSelectable(true); repositoryStatus.setText("Press Inspect stored metadata."); content.addView(repositoryStatus);
        button(content,"Export metadata-only diagnostics",this::exportDiagnostics);
        TextView securityHeading=new TextView(this); securityHeading.setText("Phase 2 · TEST_ONLY security lab"); securityHeading.setTextSize(20); content.addView(securityHeading);
        button(content,"Inspect lab security metadata",()->security(DebugSecurity.Action.INSPECT,null));
        button(content,"Create encrypted synthetic record",()->security(DebugSecurity.Action.CREATE,null));
        button(content,"Export public device proof key",()->security(DebugSecurity.Action.EXPORT_DEVICE_KEY,null));
        button(content,"Import device-bound lab grant",()->chooseImport(GRANT_IMPORT));
        button(content,"Export encrypted lab envelope",()->security(DebugSecurity.Action.EXPORT_RECORD,null));
        button(content,"Import encrypted lab envelope",()->chooseImport(RECORD_IMPORT));
        button(content,"Read selected own-source lab record",()->security(DebugSecurity.Action.READ_OWN,null));
        button(content,"Select latest own encrypted record",()->security(DebugSecurity.Action.SELECT_OWN,null));
        EditText selectedRecordId=new EditText(this); selectedRecordId.setHint("Retained record ID from metadata (64 hex)"); selectedRecordId.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(64)}); content.addView(selectedRecordId);
        button(content,"DEBUG select retained record ID",()->security(DebugSecurity.Action.SELECT_ID,selectedRecordId.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        button(content,"Read selected lab record as rescuer",()->security(DebugSecurity.Action.READ_RESCUER,null));
        button(content,"Remove lab rescuer access (keeps records)",()->security(DebugSecurity.Action.REMOVE_ACCESS,null));
        button(content,"Export lab metadata-only diagnostics",()->security(DebugSecurity.Action.EXPORT_DIAGNOSTICS,null));
        button(content,"Export native / BLE / sync diagnostics",()->{
            String snapshot="Profile="+app().engine().status().config.profile+"\n"+NativeEngineService.diagnostics+"\n"+NativeEngineService.radioDiagnostics+"\n"+NativeEngineService.syncDiagnostics+"\n"+NativeEngineService.wifiDiagnostics+"\n"+NativeEngineService.clusterDiagnostics+"\n"+NativeEngineService.neighborSosDiagnostics+"\n"+NativeEngineService.deliveryDiagnostics()+"\nMetrics CSV folder="+NativeEngineService.metricsLocation+"\n";
            app().security().withStore((repo,source,signing,origin,recipient)->{
                java.io.File folder=getExternalFilesDir(null); if(folder==null) throw new java.io.IOException(); java.io.File file=new java.io.File(folder,"runtime-diagnostics.txt");
                try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)) { out.write((snapshot+repo.diagnostics()).getBytes(java.nio.charset.StandardCharsets.UTF_8)); } return file.getAbsolutePath();
            },(path,error)->runOnUiThread(()->{ if(!isDestroyed()) nativeStatus.setText(error==null?"Metadata-only export: "+path:error); }));
        });
        securityStatus=new TextView(this); securityStatus.setTextIsSelectable(true); securityStatus.setText("SOS: one encrypted record with the current location and battery (no text, no open/close). It spreads to the whole mesh; direct neighbors are alerted a fixed number of times. Location requires authorized read.\nNo lab operation yet. Default survivor has no recipient private key.\nReal G1/issuer integration is OPEN."); content.addView(securityStatus);
        TextView limits = new TextView(this);
        limits.setText("Phase 1 fixtures use a separate database. Native sampling collects REAL battery/location encrypted to the TEST_ONLY lab recipient.\nStart engine tests lifecycle; Start native sampling service enables real collection.\nProcess restart defaults to DEBUG and STOPPED. Stop native service before changing profile.");
        content.addView(limits);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.addView(content); setContentView(scroll); render();
    }
    private void wifiCommand(String action,String address) { if(!NativeEngineService.running) { nativeStatus.setText("Start native service first."); return; } startService(new Intent(this,NativeEngineService.class).setAction(action).putExtra("address",address)); nativeStatus.setText("Wi-Fi action requested; inspect peers for actual outcome."); }
    private interface BackendWork { String run(org.mrbean.client.AccountManager manager) throws Exception; }
    /** Phase 12: AccountManager calls block on network and engine, so they run on their own worker thread. */
    private void account(BackendWork work) {
        backendStatus.setText("Working...");
        backendWorker.execute(()->{
            String text;
            try { text=pretty(work.run(BackendBridge.accounts(this,meshApi))); }
            catch(org.mrbean.client.AccountManager.AccountException failure) { text="Error "+failure.code+(failure.status>0?" (HTTP "+failure.status+")":"")+": "+failure.getMessage(); }
            catch(IllegalStateException notConfigured) { text="Save the server address first ("+notConfigured.getMessage()+")"; }
            catch(Exception failure) { text="Error "+failure.getClass().getSimpleName(); }
            final String shown=text; runOnUiThread(()->{ if(!isFinishing()&&!isDestroyed()) backendStatus.setText(shown); });
        });
    }
    /** Authorized plaintext (rescuer snapshot) is shown only on screen, never logged or exported. */
    private void showBackend(String json,String error) { final String shown=error==null?pretty(json):"Error "+error; runOnUiThread(()->{ if(!isFinishing()&&!isDestroyed()) backendStatus.setText(shown); }); }
    private static String pretty(String json) {
        if(json==null) return "null";
        try { return json.trim().startsWith("[")?new org.json.JSONArray(json).toString(2):new org.json.JSONObject(json).toString(2); } catch(org.json.JSONException notJson) { return json; }
    }
    private EditText field(LinearLayout parent,String hint) { EditText field=new EditText(this); field.setHint(hint); field.setSingleLine(true); parent.addView(field); return field; }
    private Button button(LinearLayout parent, String title, Runnable action) {
        Button button = new Button(this); button.setText(title); button.setOnClickListener(view -> action.run()); parent.addView(button); return button;
    }
    private void configure(EngineConfig.Profile profile) { if(NativeEngineService.running||NativeEngineService.starting) { outcome.setText("Stop native service before changing profile."); return; } app().configure(profile); outcome.setText("Startup configuration: " + profile); render(); }
    private void request(boolean running) {
        pending = true; render();
        String id = UUID.randomUUID().toString();
        MeshEngine.Completion completion = (requestId, result, error) -> {
            Log.i("MRBEAN", "request=" + requestId + " profile=" + result.config.profile + " state=" + result.state + " error=" + error);
            runOnUiThread(() -> {
                pending = false;
                if (isFinishing() || isDestroyed()) return;
                outcome.setText("Request " + requestId + "\n" + (error == null ? "Completed: " + result.state : "Failed: " + error)); render();
            });
        };
        if (running) app().engine().start(id, completion); else app().engine().stop(id, completion);
    }
    private void render() {
        MeshEngine.Status snapshot = app().engine().status();
        status.setText("State: " + snapshot.state + "\nProfile: " + snapshot.config.profile + "\nAndroid API: " + snapshot.capabilities.androidApi +
            "\nBLE hardware declared: " + snapshot.capabilities.bleHardwareDeclared +
            "\nWi-Fi Direct hardware declared: " + snapshot.capabilities.wifiDirectHardwareDeclared +
            "\nStorage: native SQLite / separate synthetic and encrypted stores\nSecurity: TEST_ONLY lab, real provisioning OPEN\nNative service active: "+NativeEngineService.running+"\nConfigured observation interval: " + snapshot.config.observationSeconds + " s\n");
        start.setEnabled(!pending); stop.setEnabled(!pending);
        boolean configurable = !pending && !NativeEngineService.running && !NativeEngineService.starting && snapshot.state != MeshEngine.State.RUNNING;
        debug.setEnabled(configurable); normal.setEnabled(configurable);
    }
    @Override protected void onResume() { super.onResume(); if (status != null) render(); }
    private void data(DebugFoundation.Action action) {
        int number;
        try { number=Integer.parseInt(recordNumber.getText().toString()); } catch(NumberFormatException failure) { repositoryStatus.setText("Enter a valid number."); return; }
        EngineConfig.Profile profile=app().engine().status().config.profile;
        app().foundation().request(UUID.randomUUID().toString(),action,number,profile,(id,result,error)->runOnUiThread(()->{
            if(isFinishing() || isDestroyed()) return;
            repositoryStatus.setText("Profile="+profile+" Request="+id+"\n"+(error==null?result:"Error: "+error));
        }));
    }
    private void exportDiagnostics() {
        EngineConfig.Profile profile=app().engine().status().config.profile;
        app().foundation().request(UUID.randomUUID().toString(),DebugFoundation.Action.INSPECT,0,profile,(id,result,error)->{
            String message;
            try {
                if(error!=null) throw new java.io.IOException();
                java.io.File folder=getExternalFilesDir(null); if(folder==null) throw new java.io.IOException();
                java.io.File file=new java.io.File(folder,"mrbean-diagnostics.txt");
                try(java.io.FileOutputStream output=new java.io.FileOutputStream(file)) { output.write(("Profile="+profile+" TEST_ONLY\n"+result).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
                message="Diagnostics exported: "+file.getAbsolutePath();
            } catch(java.io.IOException failure) { message="DIAGNOSTICS_EXPORT_FAILED"; }
            final String text=message; runOnUiThread(()->{ if(!isFinishing() && !isDestroyed()) outcome.setText(text); });
        });
    }
    private void security(DebugSecurity.Action action,byte[] bytes) {
        EngineConfig.Profile profile=app().engine().status().config.profile;
        app().security().request(UUID.randomUUID().toString(),action,bytes,profile,(id,result,error)->runOnUiThread(()->{
            if(isFinishing() || isDestroyed()) return;
            // Authorized plaintext is displayed only here; never sent to Log or diagnostics export.
            securityStatus.setText("Profile="+profile+" Request="+id+"\n"+(error==null?result:"Error: "+error));
        }));
    }
    private void chooseImport(int request) {
        if(app().engine().status().config.profile!=EngineConfig.Profile.DEBUG) { securityStatus.setText("DEBUG_LAB_REQUIRED"); return; }
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("application/octet-stream");
        try { startActivityForResult(intent,request); } catch(android.content.ActivityNotFoundException unavailable) { securityStatus.setText("DOCUMENT_PICKER_UNAVAILABLE"); }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK || data==null || (request!=GRANT_IMPORT && request!=RECORD_IMPORT)) return;
        Uri uri=data.getData(); if(uri==null) return;
        EngineConfig.Profile profile=app().engine().status().config.profile;
        importWorker.execute(()->{
            byte[] bytes=null;
            try(java.io.InputStream input=getContentResolver().openInputStream(uri)) {
                if(input==null) throw new java.io.IOException(); bytes=DebugSecurity.readBounded(input,8192);
                app().security().request(UUID.randomUUID().toString(),request==GRANT_IMPORT?DebugSecurity.Action.IMPORT_GRANT:DebugSecurity.Action.IMPORT_RECORD,bytes,profile,(id,text,error)->runOnUiThread(()->{ if(!isFinishing() && !isDestroyed()) securityStatus.setText(error==null?text:"SECURITY_IMPORT_REJECTED"); }));
            } catch(java.io.IOException | SecurityException failure) { runOnUiThread(()->{ if(!isFinishing() && !isDestroyed()) securityStatus.setText("IMPORT_FAILED_OR_TOO_LARGE"); }); }
            finally { if(bytes!=null) java.util.Arrays.fill(bytes,(byte)0); }
        });
    }
    @Override protected void onDestroy() { importWorker.shutdown(); backendWorker.shutdown(); super.onDestroy(); }
}
