package org.mrbean.engine.security;
import org.mrbean.engine.records.*;
import java.util.*;
/** Direct-neighbor SOS alerts (2026-10-25). The origin phone alerts the phones directly connected to it {@link #ALERTS}
 * times, {@link #ALERT_INTERVAL_MS} apart, for each own SOS, then stops. An alert counts only when at least one neighbor
 * was connected to receive it. The SOS record itself spreads to the whole cluster and beyond by normal sync.
 * Receivers never re-alert (a relay is not a nearby survivor), notify once per SOS and count the alerts they got.
 * No decrypted payload, estimated distance or relay-as-neighbor inference. */
public final class NeighborSosAlerts {
    public static final int ALERTS=5;
    public static final long ALERT_INTERVAL_MS=60000;
    private static final int INBOX_LIMIT=128;
    public interface Settings {String read(); void write(String value);}
    public static final class Update {
        public final boolean notify; public final int events; public final String summary;
        private Update(boolean notify,int events,String summary) {this.notify=notify; this.events=events; this.summary=summary;}
    }
    /** Rows "eventId value": the inbox stores "origin alertsReceived", the sender store "alertsSent". Malformed rows are dropped. */
    private static Map<String,String> load(Settings settings,int fields) {
        Map<String,String> entries=new TreeMap<>(); String stored=settings.read();
        if(stored!=null) for(String row:stored.split("\n")) {String[] parts=row.split(" "); if(parts.length==fields+1&&parts[0].matches("[a-f0-9]{64}")&&parts[fields].matches("[0-9]{1,9}")&&(fields==1||parts[1].matches("[a-f0-9]{64}"))) entries.put(parts[0],row.substring(65));}
        return entries;
    }
    private static void save(Settings settings,Map<String,String> entries) {StringBuilder value=new StringBuilder(); for(Map.Entry<String,String> entry:entries.entrySet()) value.append(entry.getKey()).append(' ').append(entry.getValue()).append('\n'); String encoded=value.toString(); if(!encoded.equals(settings.read())) settings.write(encoded);}
    private static int count(String value) { return Integer.parseInt(value.substring(value.lastIndexOf(' ')+1)); }

    // ---- Receiver: one inbox row per SOS heard directly from its origin.
    public static Update accept(Settings inbox,String directPeer,Envelope record) throws Exception {
        SosEvent event=SosEvent.parse(record);
        if(!event.originFingerprint.equals(directPeer)) throw new IllegalArgumentException("SOS_ORIGIN_NOT_DIRECT_PEER");
        Map<String,String> entries=load(inbox,2); String previous=entries.get(event.eventId);
        if(previous==null&&entries.size()>=INBOX_LIMIT) throw new IllegalStateException("NEIGHBOR_ALERT_LIMIT");
        int received=previous==null?1:Math.min(count(previous)+1,999_999_999);
        entries.put(event.eventId,event.originFingerprint+" "+received); save(inbox,entries);
        return render(entries,previous==null);
    }
    public static Update inspect(Settings inbox) {return render(load(inbox,2),false);}
    private static Update render(Map<String,String> entries,boolean notify) {
        StringBuilder text=new StringBuilder("Direct-neighbor SOS inbox / last observed, not measured distance\n");
        for(Map.Entry<String,String> entry:entries.entrySet()) {String[] value=entry.getValue().split(" "); text.append("Event=").append(entry.getKey()).append(" origin=").append(value[0], 0, 12).append(" alertsReceived=").append(value[1]).append('\n');}
        text.append("SOS heard from direct neighbors=").append(entries.size()).append("; location requires authorized read"); return new Update(notify,entries.size(),text.toString());
    }

    // ---- Sender: how many alerts each own SOS has had (persisted), and which are due now.
    public static final class Plan {
        public final List<Envelope> due; public final long nextCheck;
        Plan(List<Envelope> due,long nextCheck) {this.due=Collections.unmodifiableList(due); this.nextCheck=nextCheck;}
    }
    /** nextAt: in-memory earliest time for the next alert of each event (absent = due now). nextCheck = Long.MAX_VALUE when every own SOS has had all its alerts. */
    public static Plan plan(Settings sent,String local,List<Envelope> records,Map<String,Long> nextAt,long now) throws Exception {
        Map<String,String> counts=load(sent,1); List<Envelope> due=new ArrayList<>(); long nextCheck=Long.MAX_VALUE;
        for(Envelope record:records) if(SosEvent.isEvent(record)&&SosEvent.current(record)) {
            SosEvent event=SosEvent.parse(record); if(!event.originFingerprint.equals(local)) continue;
            String done=counts.get(event.eventId); if(done!=null&&count(done)>=ALERTS) continue;
            Long at=nextAt.get(event.eventId);
            if(at==null||at<=now) {due.add(record); nextCheck=Math.min(nextCheck,now+ALERT_INTERVAL_MS);} else nextCheck=Math.min(nextCheck,at);
        }
        return new Plan(due,nextCheck);
    }
    /** Records one delivered alert round for each event; returns the new counts. */
    public static Map<String,Integer> sent(Settings sent,List<String> eventIds) {
        Map<String,String> counts=load(sent,1); Map<String,Integer> result=new TreeMap<>();
        for(String id:eventIds) {if(!id.matches("[a-f0-9]{64}")) continue; String done=counts.get(id); int next=Math.min(ALERTS,(done==null?0:count(done))+1); counts.put(id,Integer.toString(next)); result.put(id,next);}
        save(sent,counts); return result;
    }
    public static int sentCount(Settings sent,String eventId) {String done=load(sent,1).get(eventId); return done==null?0:count(done);}
}
