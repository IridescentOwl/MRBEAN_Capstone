package org.mrbean.engine.cluster;
import org.junit.Test;
import static org.junit.Assert.*;
import org.mrbean.engine.records.Bytes;
import org.mrbean.engine.transport.Peer;
import java.util.*;

/** Phase 11: each adapter shows its source rule on small deterministic topologies (real controller, fake links). */
public final class StrategyTest {
    static String id(char c) { char[] chars=new char[64]; Arrays.fill(chars,c); return new String(chars); }
    /** Tiny fixture: 1 s ticks, 15 s heartbeats over currently linked pairs. */
    static final class Net {
        final Map<Character,ClusterController> nodes=new TreeMap<>(); final Map<Character,Integer> battery=new HashMap<>(),mobility=new HashMap<>(); final Set<String> links=new TreeSet<>(); long now; final String strategy; final double random;
        Net(String strategy,double random) { this.strategy=strategy; this.random=random; }
        Net add(char c,int band) { nodes.put(c,new ClusterController(id(c),ClusterStrategies.create(strategy,()->random),now,()->0)); battery.put(c,band); mobility.put(c,0); return this; }
        static Peer peer(char c) { return new Peer(id(c),"s"+c,true,"BLE"); }
        void link(char a,char b) { if(links.add(""+(char)Math.min(a,b)+(char)Math.max(a,b))) { nodes.get(a).connected(peer(b)); nodes.get(b).connected(peer(a)); } }
        void unlink(char a,char b) { if(links.remove(""+(char)Math.min(a,b)+(char)Math.max(a,b))) { nodes.get(a).disconnected(peer(b)); nodes.get(b).disconnected(peer(a)); } }
        void run(long millis) throws Exception {
            for(long end=now+millis;now<end;now+=1000) {
                for(Map.Entry<Character,ClusterController> e:nodes.entrySet()) e.getValue().tick(now,battery.get(e.getKey()),null,mobility.get(e.getKey()));
                if(now%ClusterController.HEARTBEAT==0) for(String l:links) { char a=l.charAt(0),b=l.charAt(1); nodes.get(b).received(peer(a),nodes.get(a).heartbeat(now),now); nodes.get(a).received(peer(b),nodes.get(b).heartbeat(now),now); }
            }
        }
        String head(char c) { return nodes.get(c).head(); }
    }
    @Test public void everyStrategyConvergesTwoStaticPhonesToOneHeadAndRecoversFromHeadLoss() throws Exception {
        for(String name:ClusterStrategies.NAMES) {
            Net n=new Net(name,0.0).add('a',9).add('b',4); n.link('a','b'); n.run(120000);
            assertEquals(name,n.head('a'),n.head('b')); String head=n.head('a'); char headNode=head.equals(id('a'))?'a':'b',other=headNode=='a'?'b':'a';
            assertTrue(name,n.nodes.get(headNode).leading()); assertFalse(name,n.nodes.get(other).leading());
            n.unlink('a','b'); n.run(30000); assertEquals(name+" survivor re-elects itself after grace/settle",id(other),n.head(other));
            assertTrue(name,n.nodes.get(other).stats(n.now).headChanges>=1);
        }
    }
    @Test public void differentStrategiesNeverAffiliateButStayBridgeContacts() throws Exception {
        ClusterController a=new ClusterController(id('a'),ClusterStrategies.create("MOBIC_V1",()->0),0,()->0),b=new ClusterController(id('b'),new CustomLocalStrategy(),0,()->0);
        a.connected(Net.peer('b')); b.connected(Net.peer('a'));
        for(long t=0;t<60000;t+=1000) { a.tick(t,5,null,0); b.tick(t,9,null); if(t%15000==0) { a.received(Net.peer('b'),b.heartbeat(t),t); b.received(Net.peer('a'),a.heartbeat(t),t); } }
        assertEquals(id('a'),a.head()); assertEquals(id('b'),b.head()); assertTrue(a.diagnostics(60000).contains("STRATEGY_MISMATCH(CUSTOM_LOCAL_WEIGHTED_V1)"));
    }
    @Test public void legacyVersion2HeartbeatIsReadAsCustomBaseline() throws Exception {
        ClusterController b=new ClusterController(id('b'),new CustomLocalStrategy(),0,()->0); b.connected(Net.peer('a'));
        byte[] v2=Bytes.encode(out->{ out.writeByte(40); out.writeInt(2); Bytes.text(out,UUID.randomUUID().toString()); Bytes.text(out,id('a')); out.writeLong(1); out.writeInt(900); out.writeInt(0); });
        b.received(Net.peer('a'),v2,0); b.tick(0,1,null); b.tick(5000,1,null); assertEquals(id('a'),b.head());
    }
    @Test public void gdmacHysteresisIgnoresSmallWeightGainsButFollowsLargeOnesAfterHold() throws Exception {
        Net n=new Net("G_DMAC_V1",0).add('a',6).add('e',1).add('c',1); n.link('a','e'); n.link('a','c'); n.run(60000); assertEquals(id('a'),n.head('e'));
        n.add('b',6); n.link('b','e'); n.run(200000); assertEquals("weight gain within h=50 keeps affiliation",id('a'),n.head('e'));
        n.add('d',10); n.link('d','e'); n.run(200000); assertEquals("heavier by more than h switches after the hold",id('d'),n.head('e'));
    }
    @Test public void mobicLeastMobileWinsAndContentionIntervalAvoidsBriefReclustering() throws Exception {
        Net n=new Net("MOBIC_V1",0).add('a',5).add('b',5); n.mobility.put('a',600); n.mobility.put('b',100); n.link('a','b'); n.run(60000); assertEquals("lower relative mobility heads",id('b'),n.head('a'));
        Net heads=new Net("MOBIC_V1",0).add('1',5).add('2',5).add('3',5).add('4',5); heads.mobility.put('1',100); heads.mobility.put('3',400); heads.mobility.put('2',800); heads.mobility.put('4',800);
        heads.link('1','2'); heads.link('3','4'); heads.run(60000); assertEquals(id('1'),heads.head('2')); assertEquals(id('3'),heads.head('4'));
        heads.link('1','3'); heads.run(16000); assertEquals("brief head contact shorter than CCI keeps both",id('3'),heads.head('3'));
        heads.run(60000); assertEquals("after CCI the more mobile head gives up",id('1'),heads.head('3'));
    }
    @Test public void passiveFirstDeclarationWinsOverLaterBetterBattery() throws Exception {
        Net n=new Net("PASSIVE_CLUSTERING_V1",0).add('d',1).add('e',1); n.link('d','e'); n.run(60000); String first=n.head('d'); assertEquals(first,n.head('e'));
        n.add('f',10); n.link('f','d'); n.link('f','e'); n.run(60000);
        assertEquals("late high-battery singleton joins the first declared head",first,n.head('f')); assertEquals(first,n.head('d'));
    }
    @Test public void heedIteratesProbabilityDoublingAndJoinsLeastLoadedHead() throws Exception {
        ClusterStrategies.Heed heed=(ClusterStrategies.Heed)ClusterStrategies.create("HEED_INSPIRED_V1",()->0.99);
        ClusterStrategy.View alone=new ClusterStrategy.View(id('a'),id('a'),500,0,0,false,0,Collections.<ClusterStrategy.Neighbor>emptyList());
        int calls=0; String result=null; while(result==null) { result=heed.elect(alone); calls++; assertTrue(calls<10); }
        assertEquals(id('a'),result); assertEquals("0.125 -> 0.25 -> 0.5 -> 1.0",4,calls);
        List<ClusterStrategy.Neighbor> heads=Arrays.asList(new ClusterStrategy.Neighbor(id('b'),id('b'),900,5,ClusterStrategy.State.HEAD,0,0),new ClusterStrategy.Neighbor(id('c'),id('c'),300,1,ClusterStrategy.State.HEAD,0,0),new ClusterStrategy.Neighbor(id('d'),id('d'),1000,1,ClusterStrategy.State.ELECTING,-1,0));
        assertEquals("least intra-cluster cost (members), electing nodes are not heads",id('c'),heed.elect(new ClusterStrategy.View(id('a'),id('a'),500,0,0,false,0,heads)));
        Net n=new Net("HEED_INSPIRED_V1",0.0).add('a',8).add('b',3).add('c',3); n.link('a','b'); n.link('a','c'); n.link('b','c'); n.run(120000);
        assertEquals(n.head('a'),n.head('b')); assertEquals(n.head('a'),n.head('c'));
    }
    @Test public void wifiOnlyNeighborsAreEligibleForEveryStrategy() throws Exception {
        for(String name:ClusterStrategies.NAMES) {
            ClusterController a=new ClusterController(id('a'),ClusterStrategies.create(name,()->0),0,()->0),b=new ClusterController(id('b'),ClusterStrategies.create(name,()->0),0,()->0);
            Peer pa=new Peer(id('a'),"w",true,"WIFI_DIRECT"),pb=new Peer(id('b'),"w",false,"WIFI_DIRECT"); a.connected(pb); b.connected(pa);
            for(long t=0;t<90000;t+=1000) { a.tick(t,9,null,0); b.tick(t,3,null,0); if(t%15000==0) { a.received(pb,b.heartbeat(t),t); b.received(pa,a.heartbeat(t),t); } }
            assertEquals(name,a.head(),b.head());
        }
    }
}
