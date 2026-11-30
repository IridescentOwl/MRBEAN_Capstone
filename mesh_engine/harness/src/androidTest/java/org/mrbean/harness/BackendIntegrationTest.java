package org.mrbean.harness;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import android.content.Context;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mrbean.engine.MeshApi;
import org.mrbean.engine.security.*;
import java.security.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

/** Phase 12 device checks for the parts only a real phone can prove (AndroidKeyStore keys behind MeshApi).
 * Non-destructive: no server settings, grants or records are changed on the phone. Not a PASS until
 * connectedDebugAndroidTest runs on a device. */
@RunWith(AndroidJUnit4.class)
public final class BackendIntegrationTest {
    private static String[] call(java.util.function.Consumer<MeshApi.Callback> action) throws InterruptedException {
        CountDownLatch done=new CountDownLatch(1); String[] out=new String[2];
        action.accept((json,error)->{ out[0]=json; out[1]=error; done.countDown(); });
        assertTrue("MeshApi timed out",done.await(30,TimeUnit.SECONDS)); return out;
    }
    private static MeshApi api() { Context context=InstrumentationRegistry.getInstrumentation().getTargetContext(); return new MeshApi(context); }
    private static byte[] hex(String text) { byte[] out=new byte[text.length()/2]; for(int i=0;i<out.length;i++) out[i]=(byte)Integer.parseInt(text.substring(2*i,2*i+2),16); return out; }

    @Test public void identityPublishesTheKeystoreKeysTheServerLinks() throws Exception {
        String[] result=call(api()::identity); assertNull(result[1]);
        JSONObject id=new JSONObject(result[0]);
        assertTrue(id.getString("sourceFingerprint").matches("[0-9a-f]{64}"));
        assertEquals(id.getString("deviceFingerprint"),Crypto.fingerprint(Crypto.publicKey(hex(id.getString("devicePublicKey")))));
        assertEquals(id.getString("originFingerprint"),Crypto.fingerprint(Crypto.publicKey(hex(id.getString("originPublicKey")))));
        assertNotEquals(id.getString("deviceFingerprint"),id.getString("originFingerprint"));
    }

    @Test public void sealedGrantOpensWithThisPhonesHardwareOriginKeyOnly() throws Exception {
        MeshApi api=api(); JSONObject id=new JSONObject(call(api::identity)[0]);
        PublicKey device=Crypto.publicKey(hex(id.getString("devicePublicKey"))),origin=Crypto.publicKey(hex(id.getString("originPublicKey")));
        KeyPair wrongIssuer=Crypto.rsa(),recipient=Crypto.rsa();
        byte[] bundle=RescuerVault.bundle(Credential.issue("instrument-grant",device,recipient.getPublic(),wrongIssuer.getPrivate()),recipient.getPrivate());
        // Opened by the AndroidKeyStore origin key, then refused by the vault because the issuer is not the pinned one.
        byte[] sealed=RescuerVault.sealGrant(origin,id.getString("deviceFingerprint"),bundle);
        assertEquals("UNAUTHORIZED_CREDENTIAL",call(callback->api.importGrant(sealed,callback))[1]);
        // Sealed to any other key: refused before decryption.
        byte[] elsewhere=RescuerVault.sealGrant(Crypto.rsa().getPublic(),id.getString("deviceFingerprint"),bundle);
        assertEquals("SEALED_RECIPIENT_MISMATCH",call(callback->api.importGrant(elsewhere,callback))[1]);
    }

    @Test public void statusIsAvailableInEveryProfileAndCarriesNoPrivateFacts() throws Exception {
        String[] result=call(api()::status); assertNull(result[1]);
        JSONObject status=new JSONObject(result[0]);
        for(String key:new String[]{"running","role","records","pendingUpload","receipts","serverConfigured","rescuer","ownSos","neighborSos"}) assertTrue(key,status.has(key));
        assertFalse(result[0].contains("latitude")); assertFalse(result[0].contains("help"));
    }
}
