package org.mrbean.engine.security;
import org.junit.Test;
import static org.junit.Assert.*;
import java.security.*;
import org.mrbean.engine.records.Bytes;
public final class RescuerEncounterTest {
    @Test public void credentialPossessionIsSessionBoundAndContainsNoPrivateKey() throws Exception {
        KeyPair issuer=Crypto.rsa(),recipient=Crypto.rsa(),device=Crypto.rsa(); Credential grant=Credential.issue("lab",device.getPublic(),recipient.getPublic(),issuer.getPrivate()); String session=Bytes.hash(new byte[]{1});
        byte[] proof=RescuerEncounter.issue(grant,device,session); assertTrue(RescuerEncounter.verify(issuer.getPublic(),recipient.getPublic(),session,proof));
        assertFalse(RescuerEncounter.verify(issuer.getPublic(),recipient.getPublic(),Bytes.hash(new byte[]{2}),proof));
        assertFalse(RescuerEncounter.verify(Crypto.rsa().getPublic(),recipient.getPublic(),session,proof));
        byte[] wrongDevice=RescuerEncounter.issue(grant,Crypto.rsa(),session); assertFalse(RescuerEncounter.verify(issuer.getPublic(),recipient.getPublic(),session,wrongDevice));
        assertFalse(contains(proof,recipient.getPrivate().getEncoded())); assertFalse(contains(proof,device.getPrivate().getEncoded())); proof[proof.length-1]^=1; assertFalse(RescuerEncounter.verify(issuer.getPublic(),recipient.getPublic(),session,proof));
    }
    private boolean contains(byte[] source,byte[] part) { outer: for(int i=0;i<=source.length-part.length;i++) { for(int j=0;j<part.length;j++) if(source[i+j]!=part[j]) continue outer; return true; } return false; }
}
