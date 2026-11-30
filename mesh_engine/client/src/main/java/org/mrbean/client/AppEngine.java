package org.mrbean.client;

/** The engine operations the account manager needs. On a phone this is MeshApi (wrapped synchronously);
 * in host tests it is a fake or an adapter over the engine's pure-Java classes. Errors are upper-case codes. */
public interface AppEngine {
    final class EngineException extends Exception {
        public final String code;
        public EngineException(String code) { super(code); this.code=code; }
    }
    /** MeshApi.identity() JSON: sourceFingerprint, sourceLabel, deviceFingerprint, devicePublicKey, originFingerprint, originPublicKey. */
    String identityJson() throws EngineException;
    void configureServer(String url,String token) throws EngineException;
    void importGrant(byte[] grant) throws EngineException;
    void removeRescuerAccess() throws EngineException;
}
