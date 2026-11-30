package org.mrbean.engine.security;
import org.mrbean.engine.records.*;
import java.util.*;
/** Persistent public one-hop inbox. No decrypted payload, estimated distance or relay-as-neighbor inference. */
public final class NeighborSosAlerts {
    public interface Settings {String read(); void write(String value);}
    public static final class Update {
        public final boolean notify; public final int active; public final String summary;
        private Update(boolean notify,int active,String summary) {this.notify=notify; this.active=active; this.summary=summary;}
    }
    private static Map<String,String> load(Settings settings) {Map<String,String> entries=new TreeMap<>(); String stored=settings.read(); if(stored!=null) for(String row:stored.split("\n")) {String[] parts=row.split(" "); if(parts.length==3&&parts[0].matches("[a-f0-9]{64}")&&parts[1].matches("[a-f0-9]{64}")&&(parts[2].equals("ACTIVE")||parts[2].equals("CLOSED"))) entries.put(parts[0],parts[1]+" "+parts[2]);} return entries;}
    public static Update accept(Settings settings,String directPeer,Envelope record,List<Envelope> retained) throws Exception {
        SosEvent event=SosEvent.parse(record);
        if(!event.originFingerprint.equals(directPeer)) throw new IllegalArgumentException("SOS_ORIGIN_NOT_DIRECT_PEER");
        Map<String,String> entries=load(settings); boolean closed=event.closed;
        for(Envelope r:retained) if(SosEvent.isEvent(r)) {SosEvent e=SosEvent.parse(r); if(e.eventId.equals(event.eventId)&&e.closed) closed=true;}
        String previous=entries.get(event.eventId); closed=closed||previous!=null&&previous.endsWith(" CLOSED");
        if(previous==null&&entries.size()>=128) throw new IllegalStateException("NEIGHBOR_ALERT_LIMIT");
        entries.put(event.eventId,event.originFingerprint+(closed?" CLOSED":" ACTIVE")); save(settings,entries);
        return render(entries,previous==null&&!closed);
    }
    public static Update reconcile(Settings settings,List<Envelope> retained) throws Exception {
        Map<String,String> entries=load(settings); for(Envelope r:retained) if(SosEvent.isEvent(r)) {SosEvent e=SosEvent.parse(r); if(e.closed&&entries.containsKey(e.eventId)) entries.put(e.eventId,e.originFingerprint+" CLOSED");} save(settings,entries); return render(entries,false);
    }
    public static Update inspect(Settings settings) {return render(load(settings),false);}
    private static void save(Settings settings,Map<String,String> entries) {StringBuilder value=new StringBuilder(); for(Map.Entry<String,String> entry:entries.entrySet()) value.append(entry.getKey()).append(' ').append(entry.getValue()).append('\n'); String encoded=value.toString(); if(!encoded.equals(settings.read())) settings.write(encoded);}
    private static Update render(Map<String,String> entries,boolean notify) {
        int count=0; StringBuilder text=new StringBuilder("Direct-neighbor SOS inbox / last observed, not measured distance\n");
        for(Map.Entry<String,String> entry:entries.entrySet()) {if(entry.getValue().endsWith(" ACTIVE")) count++; text.append("Event=").append(entry.getKey()).append(" origin=").append(entry.getValue()).append('\n');}
        text.append("Active last-known alerts=").append(count).append("; private help/location require authorized read"); return new Update(notify,count,text.toString());
    }
    /** One assertion per own event, closure preferred; never re-announce a relayed survivor as nearby. */
    public static List<Envelope> ownAnnouncements(String local,List<Envelope> records) throws Exception {
        Map<String,Envelope> selected=new TreeMap<>(); for(Envelope record:records) if(SosEvent.isEvent(record)) {SosEvent event=SosEvent.parse(record); if(!event.originFingerprint.equals(local)) continue; Envelope existing=selected.get(event.eventId); if(existing==null||event.closed) selected.put(event.eventId,record);} return new ArrayList<>(selected.values());
    }
}
