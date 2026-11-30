package org.mrbean.engine.cluster;
import org.junit.Test;
import static org.junit.Assert.*;
import org.mrbean.engine.transport.Peer;
import java.util.*;
import java.io.IOException;
public final class ClusterTest {
    static String id(char c) {char[] chars=new char[64]; Arrays.fill(chars,c); return new String(chars);}
    static ClusterController node(char c) {return new ClusterController(id(c),new CustomLocalStrategy(),0,()->0);}
    static Peer contact(char c,String transport) {return new Peer(id(c),id(c),true,transport);}
    void connect(ClusterController a,char aid,ClusterController b,char bid,String transport) {a.connected(contact(bid,transport)); b.connected(contact(aid,transport));}
    void exchange(ClusterController a,char aid,ClusterController b,char bid,String transport,long now) throws Exception {a.received(contact(bid,transport),b.heartbeat(now),now); b.received(contact(aid,transport),a.heartbeat(now),now);}
    @Test public void equalInputsChooseDeterministicTieRegardlessOfOrder() {
        ClusterStrategy s=new CustomLocalStrategy(); List<ClusterStrategy.Candidate> inputs=Arrays.asList(new ClusterStrategy.Candidate(id('b'),500),new ClusterStrategy.Candidate(id('a'),500)); assertEquals(id('a'),s.choose(inputs)); Collections.reverse(inputs); assertEquals(id('a'),s.choose(inputs));
        assertEquals(CustomLocalStrategy.score(5,null,0),CustomLocalStrategy.score(5,null,4999)); assertTrue(CustomLocalStrategy.score(10,null,0)>CustomLocalStrategy.score(5,null,0)); assertTrue(CustomLocalStrategy.score(5,4,120000)>CustomLocalStrategy.score(5,0,120000));
    }
    @Test public void wifiOnlyPeersJoinAndHeadIsCoordinator() throws Exception {
        ClusterController a=node('a'),b=node('b'); connect(a,'a',b,'b',"WIFI_DIRECT"); a.tick(0,10,null); b.tick(0,5,null); exchange(a,'a',b,'b',"WIFI_DIRECT",0); a.tick(5000,10,null); b.tick(5000,5,null); exchange(a,'a',b,'b',"WIFI_DIRECT",5000);
        assertEquals(id('a'),a.head()); assertEquals(a.head(),b.head()); assertEquals(b.head(),b.coordinator()); assertTrue(b.diagnostics(5000).contains("WIFI_DIRECT"));
    }
    @Test public void eitherRadioKeepsMembershipWhenOtherDisconnects() throws Exception {
        ClusterController a=node('a'),b=node('b'); connect(a,'a',b,'b',"BLE"); connect(a,'a',b,'b',"WIFI_DIRECT"); a.tick(0,10,null); b.tick(0,5,null); exchange(a,'a',b,'b',"BLE",0); exchange(a,'a',b,'b',"WIFI_DIRECT",0); a.tick(5000,10,null); b.tick(5000,5,null); b.disconnected(contact('a',"BLE")); exchange(a,'a',b,'b',"WIFI_DIRECT",15000); b.tick(15000,5,null); assertEquals(id('a'),b.head()); assertFalse(b.electing());
    }
    @Test public void leaderLossHasGraceThenSettlesAndSingletonRejoinsReturnedHead() throws Exception {
        ClusterController a=node('a'),b=node('b'); connect(a,'a',b,'b',"BLE"); a.tick(0,10,null); b.tick(0,5,null); exchange(a,'a',b,'b',"BLE",0); a.tick(5000,10,null); b.tick(5000,5,null);
        b.disconnected(contact('a',"BLE")); b.tick(6000,5,null); assertEquals(id('a'),b.head()); b.tick(16000,5,null); assertTrue(b.electing()); b.tick(21000,5,null); assertEquals(id('b'),b.head()); assertFalse(b.electing());
        connect(a,'a',b,'b',"BLE"); exchange(a,'a',b,'b',"BLE",22000); b.tick(22000,5,null); assertEquals(id('a'),b.head());
    }
    @Test public void lateTwoPhoneContactConvergesAfterBothSelfElected() throws Exception {
        ClusterController a=node('a'),b=node('b'); a.tick(5000,8,null); b.tick(5000,5,null); assertNotEquals(a.head(),b.head());
        connect(a,'a',b,'b',"WIFI_DIRECT"); exchange(a,'a',b,'b',"WIFI_DIRECT",10000); a.tick(11000,8,null); b.tick(11000,5,null); exchange(a,'a',b,'b',"WIFI_DIRECT",12000); assertEquals(a.head(),b.head()); assertEquals(b.head(),b.coordinator());
    }
    @Test public void twoEstablishedPartitionsDoNotForceMerge() throws Exception {
        ClusterController a=node('a'),b=node('b'),c=node('c'),d=node('d');
        connect(a,'a',b,'b',"BLE"); connect(c,'c',d,'d',"BLE"); a.tick(0,8,null); b.tick(0,5,null); c.tick(0,9,null); d.tick(0,5,null);
        exchange(a,'a',b,'b',"BLE",0); exchange(c,'c',d,'d',"BLE",0); a.tick(5000,8,null); b.tick(5000,5,null); c.tick(5000,9,null); d.tick(5000,5,null);
        exchange(a,'a',b,'b',"BLE",6000); exchange(c,'c',d,'d',"BLE",6000); connect(a,'a',c,'c',"WIFI_DIRECT"); exchange(a,'a',c,'c',"WIFI_DIRECT",10000);
        a.tick(10000,8,null); c.tick(10000,9,null); assertEquals(id('a'),a.head()); assertEquals(id('c'),c.head());
    }
    @Test public void staleHeartbeatUsesLocalElapsedTimeAndBoundedRecovery() throws Exception {
        ClusterController a=node('a'),b=node('b'); connect(a,'a',b,'b',"BLE"); a.tick(0,10,null); b.tick(0,5,null); exchange(a,'a',b,'b',"BLE",0); a.tick(5000,10,null); b.tick(5000,5,null); b.tick(60001,5,null); assertEquals(id('a'),b.head()); b.tick(70001,5,null); assertTrue(b.electing()); b.tick(75001,5,null); assertEquals(id('b'),b.head()); assertTrue(b.diagnostics(75001).contains("accepted only by a head with a configured endpoint"));
    }
    @Test public void unconfirmedMalformedAndStaleSessionControlsFail() throws Exception {
        ClusterController a=node('a'),b=node('b'); assertThrows(IOException.class,()->b.received(contact('a',"BLE"),a.heartbeat(),0)); b.connected(contact('a',"BLE")); byte[] malformed=a.heartbeat(); malformed[0]=41; assertThrows(IOException.class,()->b.received(contact('a',"BLE"),malformed,0)); assertThrows(IOException.class,()->b.received(new Peer(id('a'),id('c'),true),a.heartbeat(),0));
    }
}
