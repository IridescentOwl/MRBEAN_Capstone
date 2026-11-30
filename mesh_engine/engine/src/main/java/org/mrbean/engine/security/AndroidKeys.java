package org.mrbean.engine.security;

import android.security.keystore.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.util.Arrays;

/** Private device keys remain in AndroidKeyStore; StrongBox is not required. */
public final class AndroidKeys implements RescuerVault.Protector {
    private final KeyStore store;
    private final String vaultAlias;
    public AndroidKeys() throws GeneralSecurityException,java.io.IOException { this("mrbean-lab-vault-v1"); }
    public AndroidKeys(String vaultAlias) throws GeneralSecurityException,java.io.IOException { this.vaultAlias=vaultAlias; store=KeyStore.getInstance("AndroidKeyStore"); store.load(null); }
    public KeyPair signing(String alias) throws GeneralSecurityException {
        if(!store.containsAlias(alias)) {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY).setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256).setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build()); generator.generateKeyPair();
        }
        return pair(alias);
    }
    public KeyPair origin() throws GeneralSecurityException {
        return origin("mrbean-lab-origin-v1");
    }
    public KeyPair origin(String alias) throws GeneralSecurityException {
        if(!store.containsAlias(alias)) {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_DECRYPT).setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA1).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP).build()); generator.generateKeyPair();
        }
        return pair(alias);
    }
    private KeyPair pair(String alias) throws GeneralSecurityException { return new KeyPair(store.getCertificate(alias).getPublicKey(),(PrivateKey)store.getKey(alias,null)); }
    private SecretKey wrappingKey() throws GeneralSecurityException {
        String alias=vaultAlias;
        if(!store.containsAlias(alias)) {
            KeyGenerator generator=KeyGenerator.getInstance("AES","AndroidKeyStore"); generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()); generator.generateKey();
        }
        return (SecretKey)store.getKey(alias,null);
    }
    public byte[] seal(byte[] plaintext,byte[] context) throws GeneralSecurityException {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,wrappingKey()); cipher.updateAAD(context); byte[] encrypted=cipher.doFinal(plaintext),iv=cipher.getIV();
        if(iv.length!=12) throw new GeneralSecurityException("UNSUPPORTED_GCM_NONCE_SIZE");
        byte[] output=new byte[iv.length+encrypted.length]; System.arraycopy(iv,0,output,0,iv.length); System.arraycopy(encrypted,0,output,iv.length,encrypted.length); return output;
    }
    public byte[] open(byte[] encrypted,byte[] context) throws GeneralSecurityException {
        if(encrypted.length<28 || encrypted.length>16384) throw new GeneralSecurityException("INVALID_VAULT");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE,wrappingKey(),new GCMParameterSpec(128,Arrays.copyOf(encrypted,12))); cipher.updateAAD(context); return cipher.doFinal(encrypted,12,encrypted.length-12);
    }
}
