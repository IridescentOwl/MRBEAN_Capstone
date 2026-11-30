package org.mrbean.engine.transport;
import org.junit.Test;
import static org.junit.Assert.*;
import org.mrbean.engine.security.Crypto;
import java.util.*;
public final class TransportTest {
    @Test public void fragmentationSupportsDefaultMtuAndMaximumMessage() { byte[] original=Crypto.random(Frames.MAX),result=null; Frames.Receiver receiver=new Frames.Receiver(); for(byte[] packet:Frames.split(1,original,20)) result=receiver.accept(packet,0); assertArrayEquals(original,result); }
    @Test public void reorderedTruncatedOversizedAndBadVersionRejected() { List<byte[]> packets=Frames.split(1,new byte[30],20); reject(()->new Frames.Receiver().accept(packets.get(1),0)); reject(()->new Frames.Receiver().accept(new byte[5],0)); reject(()->Frames.split(1,new byte[Frames.MAX+1],20)); byte[] bad=packets.get(0).clone(); bad[1]=2; reject(()->new Frames.Receiver().accept(bad,0)); }
    @Test public void reassemblyTimeoutAndDuplicateRejected() { List<byte[]> p=Frames.split(1,new byte[30],20); Frames.Receiver r=new Frames.Receiver(); r.accept(p.get(0),0); reject(()->r.accept(p.get(1),10001)); r.accept(p.get(0),10002); reject(()->r.accept(p.get(0),10003)); }
    @Test public void twoWayProofAndDeterministicSession() throws Exception { Handshake a=new Handshake(Crypto.rsa(),0),b=new Handshake(Crypto.rsa(),0); byte[] ap=a.receive(b.hello(),1),bp=b.receive(a.hello(),1); assertFalse(a.confirmed()); a.receive(bp,2); b.receive(ap,2); assertTrue(a.confirmed()); assertTrue(b.confirmed()); assertEquals(a.sessionId(),b.sessionId()); assertNotEquals(Handshake.preferClient(a.localId(),b.localId()),Handshake.preferClient(b.localId(),a.localId())); }
    @Test public void staleOrReplayedProofRejected() throws Exception { Handshake a=new Handshake(Crypto.rsa(),0),b=new Handshake(Crypto.rsa(),0); a.receive(b.hello(),0); byte[] proof=b.receive(a.hello(),0); a.receive(proof,0); try { a.receive(proof,1); fail(); } catch(java.io.IOException expected) { } Handshake stale=new Handshake(Crypto.rsa(),0); try { stale.receive(b.hello(),10001); fail(); } catch(java.security.GeneralSecurityException expected) { } }
    @Test public void changedChallengeSignatureAndVersionFail() throws Exception { Handshake a=new Handshake(Crypto.rsa(),0),b=new Handshake(Crypto.rsa(),0); a.receive(b.hello(),0); byte[] proof=b.receive(a.hello(),0); proof[proof.length-1]^=1; try { a.receive(proof,0); fail(); } catch(java.security.GeneralSecurityException expected) { } byte[] hello=new Handshake(Crypto.rsa(),0).hello(); hello[4]=2; try { new Handshake(Crypto.rsa(),0).receive(hello,0); fail(); } catch(java.io.IOException expected) { } }
    private void reject(Runnable work) { try { work.run(); fail("Malformed frame accepted"); } catch(IllegalArgumentException expected) { } }
    @Test public void applicationMessagesAreSessionBoundSignedAndReplayProtected() throws Exception {
        Handshake a=new Handshake(Crypto.rsa(),0),b=new Handshake(Crypto.rsa(),0); byte[] ap=a.receive(b.hello(),0),bp=b.receive(a.hello(),0); a.receive(bp,0); b.receive(ap,0);
        byte[] frame=a.wrap(new byte[]{20,1}); assertArrayEquals(new byte[]{20,1},b.unwrap(frame));
        try { b.unwrap(frame); fail(); } catch(java.security.GeneralSecurityException expected) { }
        byte[] changed=a.wrap(new byte[]{20,2}); changed[changed.length-1]^=1;
        try { b.unwrap(changed); fail(); } catch(java.security.GeneralSecurityException expected) { }
    }
}
