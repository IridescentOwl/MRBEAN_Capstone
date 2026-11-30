package org.mrbean.engine.records;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Versioned length-prefixed encoding; no serializer-dependent ordering. */
public final class Bytes {
    private Bytes() { }
    public interface Writer { void write(DataOutputStream out) throws IOException; }
    public static byte[] encode(Writer writer) {
        try { ByteArrayOutputStream buffer = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(buffer); writer.write(out); out.flush(); return buffer.toByteArray(); }
        catch (IOException failure) { throw new IllegalStateException("ENCODING_FAILURE", failure); }
    }
    public static void text(DataOutputStream out, String value) throws IOException { field(out, value.getBytes(StandardCharsets.UTF_8)); }
    public static void field(DataOutputStream out, byte[] value) throws IOException { out.writeInt(value.length); out.write(value); }
    public static String hash(byte[] bytes) {
        try { byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes); StringBuilder hex = new StringBuilder(); for (byte b : digest) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255)); return hex.toString(); }
        catch (java.security.GeneralSecurityException failure) { throw new IllegalStateException("SHA256_UNAVAILABLE", failure); }
    }
    public static String token(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_.:-]{1,128}")) throw new IllegalArgumentException("INVALID_METADATA_TOKEN");
        return value;
    }
}
