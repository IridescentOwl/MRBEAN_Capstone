package com.mrbean.backend.config;

import lombok.Getter;
import org.mrbean.engine.security.Crypto;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;

/**
 * The mesh engine's three key pairs (system-architecture.md section 4), loaded once at startup.
 * recipient: decrypt uploaded records and put into rescuer grants.
 * ingest: sign health replies and receipts.
 * issuer: sign rescuer grants.
 * Startup fails with a clear message when the folder or a file is missing, because phones
 * reject a server that cannot sign with the pinned keys.
 */
@Getter
@Component
public class KeyMaterial {

    private final PublicKey issuerPublic;
    private final PrivateKey issuerPrivate;
    private final PublicKey recipientPublic;
    private final PrivateKey recipientPrivate;
    private final PublicKey ingestPublic;
    private final PrivateKey ingestPrivate;

    public KeyMaterial(MrbeanProperties properties) {
        String folder = properties.getKeysDir();
        if (folder == null || folder.isBlank()) {
            throw new IllegalStateException(
                    "MRBEAN_KEY_DIR is not set. Point it at the folder with issuer/recipient/ingest "
                            + "*-private.der and *-public.der (mesh_engine/.tooling/lab-authority).");
        }
        Path root = Paths.get(folder);
        try {
            issuerPublic = Crypto.publicKey(read(root, "issuer-public.der"));
            issuerPrivate = Crypto.privateKey(read(root, "issuer-private.der"));
            recipientPublic = Crypto.publicKey(read(root, "recipient-public.der"));
            recipientPrivate = Crypto.privateKey(read(root, "recipient-private.der"));
            ingestPublic = Crypto.publicKey(read(root, "ingest-public.der"));
            ingestPrivate = Crypto.privateKey(read(root, "ingest-private.der"));
        } catch (IOException | GeneralSecurityException failure) {
            throw new IllegalStateException("Cannot load MRBEAN keys from " + root + ": " + failure.getMessage(), failure);
        }
        checkPair("issuer", issuerPublic, issuerPrivate);
        checkPair("recipient", recipientPublic, recipientPrivate);
        checkPair("ingest", ingestPublic, ingestPrivate);
    }

    public String recipientFingerprint() {
        return Crypto.fingerprint(recipientPublic);
    }

    private static byte[] read(Path root, String name) throws IOException {
        Path file = root.resolve(name);
        if (!Files.isRegularFile(file)) {
            throw new IOException("missing " + name);
        }
        return Files.readAllBytes(file);
    }

    private static void checkPair(String name, PublicKey publicKey, PrivateKey privateKey) {
        try {
            if (!Crypto.fingerprint(publicKey).equals(Crypto.fingerprint(Crypto.publicFromPrivate(privateKey)))) {
                throw new IllegalStateException("MRBEAN " + name + " public and private keys do not match");
            }
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("MRBEAN " + name + " key is invalid", failure);
        }
    }
}
