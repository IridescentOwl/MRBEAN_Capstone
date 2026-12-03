package org.mrbean.engine.transport;
import java.util.*;
/** Bounded DNS-SD hints, not trusted identities. Actual handshake must match the hint. */
public final class AutomaticWifiContacts {
    private static final class Candidate {String id; long seen,retry; int failures;}
    private final String local; private final Map<String,Candidate> peers=new TreeMap<>(); private final Map<String,Long> served=new HashMap<>();
    public AutomaticWifiContacts(String local) {this.local=local;}
    public void seen(String address,String id,long now) {
        if(address==null||!address.matches("(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}")||id==null||!id.matches("[0-9a-f]{64}")||id.equals(local)) return;
        Candidate c=peers.get(address); if(c!=null&&!id.equals(c.id)&&now>=c.seen&&now-c.seen>180000) {peers.remove(address); c=null;} if(c==null) {if(peers.size()>=32) peers.remove(peers.keySet().iterator().next()); c=new Candidate(); c.id=id; peers.put(address,c);} if(!id.equals(c.id)) return; c.seen=now;
    }
    public String choose(long now) {
        return chooseOther(now,null);
    }
    public String chooseOther(long now,String excludedId) {
        String best=null; long oldest=Long.MAX_VALUE;
        for(Map.Entry<String,Candidate> entry:peers.entrySet()) {Candidate c=entry.getValue(); if(c.id.equals(excludedId)||now<c.seen||now-c.seen>180000||now<c.retry||local.compareTo(c.id)>=0) continue; Long last=served.get(c.id); long rank=last==null?Long.MIN_VALUE:last; if(best==null||rank<oldest) {best=entry.getKey(); oldest=rank;}}
        return best;
    }
    public String expected(String address) {Candidate c=candidate(address); return c==null?null:c.id;}
    public void attempted(String address,long now) {Candidate c=candidate(address); if(c!=null) {c.retry=now+30000; served.put(c.id,now); if(served.size()>64) served.clear();}}
    public void failed(String address,long now) {Candidate c=candidate(address); if(c!=null) {c.failures=Math.min(3,c.failures+1); c.retry=now+Math.min(180000,30000L*(1<<c.failures));}}
    /** No address (nothing selected at disconnect or stop) matches nothing; TreeMap rejects a null key. */
    private Candidate candidate(String address) {return address==null?null:peers.get(address);}
}
