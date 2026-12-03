package org.mrbean.engine.transport;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
public class AutomaticWifiContactsTest {
    static String id(char c){char[] chars=new char[64]; Arrays.fill(chars,c);return new String(chars);}
    static final String A="01:02:03:04:05:06",B="02:02:03:04:05:06";
    @Test public void onlyLowerIdentityInitiatesAndUnknownHintsAreIgnored(){AutomaticWifiContacts low=new AutomaticWifiContacts(id('a')),high=new AutomaticWifiContacts(id('b')); low.seen(A,id('b'),0); high.seen(B,id('a'),0); assertEquals(A,low.choose(0)); assertNull(high.choose(0)); assertEquals(id('b'),low.expected(A));}
    @Test public void selfMalformedAndExpiredCandidatesDoNotConnect(){AutomaticWifiContacts p=new AutomaticWifiContacts(id('a')); p.seen(A,id('a'),0); p.seen("bad",id('b'),0); p.seen(B,"bad",0); assertNull(p.choose(0)); p.seen(A,id('b'),0); assertNull(p.choose(180001));}
    @Test public void retryBackoffPreventsInvitationStorms(){AutomaticWifiContacts p=new AutomaticWifiContacts(id('a')); p.seen(A,id('b'),0); p.attempted(A,0); assertNull(p.choose(29999)); assertEquals(A,p.choose(30000)); p.failed(A,30000); assertNull(p.choose(89999)); p.seen(A,id('b'),90000); assertEquals(A,p.choose(90000));}
    @Test public void leastRecentlyServedRotationExcludesCurrentPeer(){AutomaticWifiContacts p=new AutomaticWifiContacts(id('a')); p.seen(A,id('b'),0); p.seen(B,id('c'),0); p.attempted(A,0); assertEquals(B,p.choose(30000)); assertEquals(B,p.chooseOther(30000,id('b'))); p.attempted(B,30000); assertEquals(A,p.choose(60000));}
    @Test public void freshAddressCannotSilentlyChangeExpectedIdentity(){AutomaticWifiContacts p=new AutomaticWifiContacts(id('a')); p.seen(A,id('b'),0); p.seen(A,id('c'),1); assertEquals(id('b'),p.expected(A));}
    @Test public void expiredAddressCanBeRediscoveredWithANewIdentity(){AutomaticWifiContacts p=new AutomaticWifiContacts(id('a')); p.seen(A,id('b'),0); p.seen(A,id('c'),180001); assertEquals(id('c'),p.expected(A)); assertEquals(A,p.choose(180001));}
    /** Disconnect and service stop report "no selected address"; this used to throw from TreeMap.get(null). */
    @Test public void missingAddressIsIgnored(){AutomaticWifiContacts p=new AutomaticWifiContacts(id('a')); p.seen(A,id('b'),0); p.failed(null,0); p.attempted(null,0); assertNull(p.expected(null)); assertEquals(A,p.choose(0));}
}
