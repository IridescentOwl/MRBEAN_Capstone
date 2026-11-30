package org.mrbean.engine.transport;

import android.annotation.SuppressLint;
import android.Manifest;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import java.security.KeyPair;
import java.util.*;

/** Real GATT transport: client writes RX, polls TX reads; no notification/CCC dependency. */
@SuppressLint("MissingPermission")
public final class BleTransport implements AutoCloseable {
    public static final UUID SERVICE=UUID.fromString("8bc42dc0-621a-4b80-a647-12a880c00401"),RX=UUID.fromString("8bc42dc0-621a-4b80-a647-12a880c00402"),TX=UUID.fromString("8bc42dc0-621a-4b80-a647-12a880c00403");
    private final Context context; private final Handler owner; private final KeyPair identity; private final PeerListener listener;
    private final BluetoothAdapter adapter; private BluetoothGattServer server; private BluetoothGattCharacteristic serverTx;
    private BluetoothLeScanner scanner; private BluetoothLeAdvertiser advertiser;
    private final Map<String,Link> links=new HashMap<>(); private final Map<String,Link> peers=new TreeMap<>(); private final Map<String,Long> cooldown=new HashMap<>();
    private boolean active,scanning,advertising; private long started,nextScan; private String state="STOPPED"; private int messageId;
    private final class Link {
        final BluetoothDevice device; final boolean client; final Handshake handshake; final Frames.Receiver receiver=new Frames.Receiver();
        final ArrayDeque<byte[]> outgoing=new ArrayDeque<>(); final long created=SystemClock.elapsedRealtime();
        BluetoothGatt gatt; BluetoothGattCharacteristic rx,tx; Peer peer; int packetBytes=20; boolean busy,hello; long operationAt,lastRx=created,lastPing=created;
        Link(BluetoothDevice device,boolean client) { this.device=device; this.client=client; handshake=new Handshake(identity,created); }
        String key() { return (client?"C:":"S:")+device.getAddress(); }
    }
    public BleTransport(Context context,Handler owner,KeyPair identity,PeerListener listener) {
        this.context=context.getApplicationContext(); this.owner=owner; this.identity=identity; this.listener=listener;
        BluetoothManager manager=(BluetoothManager)context.getSystemService(Context.BLUETOOTH_SERVICE); adapter=manager==null?null:manager.getAdapter();
    }
    public static boolean permitted(Context context) {
        if(Build.VERSION.SDK_INT>=31) return granted(context,Manifest.permission.BLUETOOTH_SCAN)&&granted(context,Manifest.permission.BLUETOOTH_CONNECT)&&granted(context,Manifest.permission.BLUETOOTH_ADVERTISE);
        return granted(context,Manifest.permission.ACCESS_FINE_LOCATION);
    }
    private static boolean granted(Context c,String permission) { return c.checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED; }
    public void start() {
        if(active) return; active=true; started=SystemClock.elapsedRealtime(); state="STARTING";
        owner.post(pump);
    }
    private boolean setup() {
        if(adapter==null) { state="BLE_UNSUPPORTED"; return false; }
        if(!permitted(context)) { state="BLE_PERMISSION_DENIED"; return false; }
        if(!adapter.isEnabled()) { state="BLUETOOTH_OFF"; return false; }
        if(server!=null) return true;
        BluetoothManager manager=(BluetoothManager)context.getSystemService(Context.BLUETOOTH_SERVICE);
        server=manager.openGattServer(context,serverCallbacks);
        if(server==null) { state="GATT_SERVER_UNAVAILABLE"; return false; }
        BluetoothGattService service=new BluetoothGattService(SERVICE,BluetoothGattService.SERVICE_TYPE_PRIMARY);
        service.addCharacteristic(new BluetoothGattCharacteristic(RX,BluetoothGattCharacteristic.PROPERTY_WRITE,BluetoothGattCharacteristic.PERMISSION_WRITE));
        serverTx=new BluetoothGattCharacteristic(TX,BluetoothGattCharacteristic.PROPERTY_READ,BluetoothGattCharacteristic.PERMISSION_READ); service.addCharacteristic(serverTx);
        if(!server.addService(service)) { server.close(); server=null; state="GATT_SERVICE_FAILED"; return false; }
        scanner=adapter.getBluetoothLeScanner(); advertiser=adapter.getBluetoothLeAdvertiser(); state="GATT_STARTING"; return true;
    }
    private final AdvertiseCallback advertiseCallbacks=new AdvertiseCallback() {
        @Override public void onStartSuccess(AdvertiseSettings settings) { owner.post(()->{ advertising=true; state="ADVERTISING"; }); }
        @Override public void onStartFailure(int code) { owner.post(()->{ advertising=false; state="ADVERTISE_FAILED_"+code; }); }
    };
    private final ScanCallback scanCallbacks=new ScanCallback() {
        @Override public void onScanResult(int type,ScanResult result) { owner.post(()->candidate(result.getDevice())); }
        @Override public void onScanFailed(int code) { owner.post(()->{ scanning=false; state="SCAN_FAILED_"+code; }); }
    };
    private void candidate(BluetoothDevice device) {
        if(!active||links.size()>=8) return;
        String key="C:"+device.getAddress(); long now=SystemClock.elapsedRealtime();
        Long retry=cooldown.get(device.getAddress()); if(links.containsKey(key)||(retry!=null&&retry>now)) return;
        Link link=new Link(device,true); links.put(key,link); state="DISCOVERED / HANDSHAKE_PENDING";
        try { link.gatt=device.connectGatt(context,false,clientCallbacks,BluetoothDevice.TRANSPORT_LE); if(link.gatt==null) drop(link); } catch(RuntimeException failure) { drop(link); }
    }
    private final BluetoothGattServerCallback serverCallbacks=new BluetoothGattServerCallback() {
        @Override public void onServiceAdded(int status,BluetoothGattService service) { owner.post(()->{
            if(!active||server==null) return;
            if(status!=BluetoothGatt.GATT_SUCCESS||advertiser==null) { state="GATT_SERVICE_OR_ADVERTISER_UNAVAILABLE"; return; }
            try { advertiser.startAdvertising(new AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER).setConnectable(true).setTimeout(0).build(),new AdvertiseData.Builder().setIncludeDeviceName(false).addServiceUuid(new ParcelUuid(SERVICE)).build(),advertiseCallbacks); }
            catch(RuntimeException failure) { state="ADVERTISE_UNAVAILABLE"; }
        }); }
        @Override public void onConnectionStateChange(BluetoothDevice device,int status,int newState) { owner.post(()->{
            String key="S:"+device.getAddress(); Link link=links.get(key);
            if(newState==BluetoothProfile.STATE_CONNECTED&&active&&status==0) {
                if(link==null&&links.size()<8) { link=new Link(device,false); links.put(key,link); hello(link); }
                else if(link==null&&server!=null) server.cancelConnection(device);
            } else if(link!=null) drop(link);
        }); }
        @Override public void onMtuChanged(BluetoothDevice device,int mtu) { owner.post(()->{ Link l=links.get("S:"+device.getAddress()); if(l!=null) l.packetBytes=Math.max(20,Math.min(512,mtu-3)); }); }
        @Override public void onCharacteristicWriteRequest(BluetoothDevice device,int request,BluetoothGattCharacteristic characteristic,boolean prepared,boolean response,int offset,byte[] value) { byte[] copy=value==null?new byte[0]:value.clone(); owner.post(()->{
            Link l=links.get("S:"+device.getAddress()); boolean valid=l!=null&&!prepared&&offset==0&&RX.equals(characteristic.getUuid())&&copy.length>Frames.HEADER&&copy.length<=512;
            if(response&&server!=null) server.sendResponse(device,request,valid?BluetoothGatt.GATT_SUCCESS:BluetoothGatt.GATT_FAILURE,0,null);
            if(valid) packet(l,copy);
        }); }
        @Override public void onExecuteWrite(BluetoothDevice device,int request,boolean execute) { owner.post(()->{ if(server!=null) server.sendResponse(device,request,BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,0,null); }); }
        @Override public void onCharacteristicReadRequest(BluetoothDevice device,int request,int offset,BluetoothGattCharacteristic characteristic) { owner.post(()->{
            Link l=links.get("S:"+device.getAddress()); if(server==null) return;
            if(l==null||offset!=0||!TX.equals(characteristic.getUuid())) { server.sendResponse(device,request,BluetoothGatt.GATT_INVALID_OFFSET,0,null); return; }
            byte[] value=l.outgoing.peek(); if(value==null) value=new byte[0];
            if(server.sendResponse(device,request,BluetoothGatt.GATT_SUCCESS,0,value)&&!l.outgoing.isEmpty()) l.outgoing.remove();
        }); }
    };
    private Link client(BluetoothGatt gatt) { Link l=links.get("C:"+gatt.getDevice().getAddress()); return l!=null&&l.gatt==gatt?l:null; }
    private final BluetoothGattCallback clientCallbacks=new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt gatt,int status,int newState) { owner.post(()->{
            Link l=client(gatt); if(l==null) { gatt.close(); return; }
            if(status!=0||newState!=BluetoothProfile.STATE_CONNECTED) { drop(l); return; }
            if(!gatt.discoverServices()) drop(l);
        }); }
        @Override public void onServicesDiscovered(BluetoothGatt gatt,int status) { owner.post(()->{
            Link l=client(gatt); if(l==null) return; BluetoothGattService service=gatt.getService(SERVICE);
            if(status!=0||service==null||(l.rx=service.getCharacteristic(RX))==null||(l.tx=service.getCharacteristic(TX))==null) { drop(l); return; }
            l.busy=true; l.operationAt=SystemClock.elapsedRealtime(); if(!gatt.requestMtu(185)) { l.busy=false; hello(l); }
        }); }
        @Override public void onMtuChanged(BluetoothGatt gatt,int mtu,int status) { owner.post(()->{ Link l=client(gatt); if(l!=null) { if(status==0) l.packetBytes=Math.max(20,Math.min(512,mtu-3)); l.busy=false; hello(l); drive(l); } }); }
        @Override public void onCharacteristicWrite(BluetoothGatt gatt,BluetoothGattCharacteristic characteristic,int status) { owner.post(()->{ Link l=client(gatt); if(l==null) return; l.busy=false; if(status!=0) { drop(l); return; } if(!l.outgoing.isEmpty()) l.outgoing.remove(); drive(l); }); }
        @Override public void onCharacteristicRead(BluetoothGatt gatt,BluetoothGattCharacteristic characteristic,int status) { byte[] value=characteristic.getValue(); read(gatt,status,value==null?new byte[0]:value.clone()); }
        @Override public void onCharacteristicRead(BluetoothGatt gatt,BluetoothGattCharacteristic characteristic,byte[] value,int status) { read(gatt,status,value.clone()); }
    };
    private void read(BluetoothGatt gatt,int status,byte[] value) { owner.post(()->{ Link l=client(gatt); if(l==null) return; l.busy=false; if(status!=0) { drop(l); return; } if(value.length>0) packet(l,value); owner.postDelayed(()->drive(l),value.length>0?10:250); }); }
    private void hello(Link l) { if(l.hello) return; l.hello=true; enqueue(l,l.handshake.hello()); }
    private void enqueue(Link l,byte[] message) {
        List<byte[]> fragments=Frames.split(++messageId,message,l.packetBytes);
        if(l.outgoing.size()+fragments.size()>4096) { state="BLE_BACKPRESSURE"; drop(l); return; }
        l.outgoing.addAll(fragments); if(l.client) drive(l);
    }
    private void packet(Link l,byte[] value) {
        if(links.get(l.key())!=l) return;
        try {
            byte[] message=l.receiver.accept(value,SystemClock.elapsedRealtime()); if(message==null) return;
            if(!l.handshake.confirmed()) {
                byte[] response=l.handshake.receive(message,SystemClock.elapsedRealtime()); if(response!=null) enqueue(l,response);
                if(l.handshake.confirmed()) confirm(l);
            } else {
                byte[] body=l.handshake.unwrap(message); if(body.length<1) throw new IllegalArgumentException();
                if(body[0]!=0) listener.message(l.peer,body);
            }
            l.lastRx=SystemClock.elapsedRealtime();
        } catch(Exception rejected) { state="BLE_PROTOCOL_REJECTED"; drop(l); }
    }
    private void confirm(Link l) {
        String id=l.handshake.remoteId(); Link old=peers.get(id);
        if(old!=null&&old!=l) {
            boolean preferred=Handshake.preferClient(l.handshake.localId(),id);
            boolean better=(l.client==preferred&&old.client!=preferred)||(l.client==old.client&&l.handshake.sessionId().compareTo(old.handshake.sessionId())<0);
            if(!better) { drop(l); return; } drop(old);
        }
        l.peer=new Peer(id,l.handshake.sessionId(),l.client); peers.put(id,l); state="CONFIRMED"; listener.confirmed(l.peer);
    }
    public List<Peer> peers() { List<Peer> list=new ArrayList<>(); for(Link l:peers.values()) list.add(l.peer); return list; }
    public void send(Peer peer,byte[] message) {
        Link l=peers.get(peer.id); if(l==null||l.peer!=peer) return;
        try { enqueue(l,l.handshake.wrap(message)); } catch(Exception failure) { drop(l); }
    }
    private void drive(Link l) {
        if(!active||links.get(l.key())!=l||!l.client||l.gatt==null||l.rx==null||!l.hello||l.busy) return;
        l.busy=true; l.operationAt=SystemClock.elapsedRealtime(); boolean accepted;
        try {
            if(!l.outgoing.isEmpty()) { l.rx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT); l.rx.setValue(l.outgoing.peek()); accepted=l.gatt.writeCharacteristic(l.rx); }
            else accepted=l.gatt.readCharacteristic(l.tx);
        } catch(RuntimeException failure) { accepted=false; }
        if(!accepted) { l.busy=false; drop(l); }
    }
    private final Runnable pump=new Runnable() { @Override public void run() {
        if(!active) return; long now=SystemClock.elapsedRealtime();
        try {
            if(!permitted(context)||adapter==null||!adapter.isEnabled()) { teardown(); state=adapter==null?"BLE_UNSUPPORTED":!permitted(context)?"BLE_PERMISSION_DENIED":"BLUETOOTH_OFF"; }
            else if(setup()) {
                if(now>=nextScan&&scanner!=null) {
                    nextScan=now+(now-started<120000?20000:30000);
                    scanner.startScan(Collections.singletonList(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build()),new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build(),scanCallbacks); scanning=true;
                    owner.postDelayed(()->{ try { if(scanning&&scanner!=null) scanner.stopScan(scanCallbacks); } catch(RuntimeException ignored) { } scanning=false; },now-started<120000?10000:5000);
                }
                for(Link l:new ArrayList<>(links.values())) {
                    if((l.peer==null&&now-l.created>10000)||(l.busy&&now-l.operationAt>10000)||now-l.lastRx>120000) { drop(l); continue; }
                    if(l.peer!=null&&now-l.lastPing>=30000) { l.lastPing=now; send(l.peer,new byte[]{0}); }
                    drive(l);
                }
            }
        } catch(RuntimeException failure) { teardown(); state="BLE_UNAVAILABLE_RETRYING"; }
        owner.postDelayed(this,1000);
    }};
    private void drop(Link l) {
        if(links.get(l.key())!=l) return; links.remove(l.key()); if(cooldown.size()>=512) cooldown.clear(); cooldown.put(l.device.getAddress(),SystemClock.elapsedRealtime()+30000);
        if(l.peer!=null&&peers.get(l.peer.id)==l) { peers.remove(l.peer.id); listener.disconnected(l.peer); }
        try { if(l.client&&l.gatt!=null) { l.gatt.disconnect(); l.gatt.close(); } else if(server!=null) server.cancelConnection(l.device); } catch(RuntimeException ignored) { }
    }
    private void teardown() {
        for(Link l:new ArrayList<>(links.values())) drop(l);
        try { if(scanner!=null&&scanning) scanner.stopScan(scanCallbacks); if(advertiser!=null) advertiser.stopAdvertising(advertiseCallbacks); if(server!=null) server.close(); } catch(RuntimeException ignored) { }
        server=null; scanner=null; advertiser=null; scanning=false; advertising=false;
    }
    public String diagnostics() { StringBuilder b=new StringBuilder("BLE="+state+" advertising="+advertising+" scanning="+scanning+" candidates="+links.size()+" confirmed="+peers.size()); for(Peer p:peers()) b.append("\npeer=").append(p.id).append(" session=").append(p.session).append(" role=").append(p.client?"GATT_CLIENT":"GATT_SERVER"); return b.toString(); }
    @Override public void close() { active=false; owner.removeCallbacks(pump); teardown(); state="STOPPED"; }
}
