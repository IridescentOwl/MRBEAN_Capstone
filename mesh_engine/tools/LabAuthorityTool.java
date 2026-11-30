import org.mrbean.engine.security.*;
import java.security.*;
import java.nio.file.*;
import java.util.UUID;

/** Desktop TEST_ONLY provisioning. Private authority/recipient keys never enter APK assets. */
public final class LabAuthorityTool {
    public static void main(String[] args) throws Exception {
        Path root=Paths.get(args[1]).toAbsolutePath().normalize(); Path privateDir=root.resolve(".tooling/lab-authority"); Path publicDir=root.resolve("harness/src/debug/assets/lab");
        if("initialize".equals(args[0])) {
            Files.createDirectories(privateDir); Files.createDirectories(publicDir);
            KeyPair issuer=loadOrGenerate(privateDir,"issuer"),recipient=loadOrGenerate(privateDir,"recipient"),ingest=loadOrGenerate(privateDir,"ingest");
            Files.write(publicDir.resolve("issuer-public.der"),issuer.getPublic().getEncoded()); Files.write(publicDir.resolve("recipient-public.der"),recipient.getPublic().getEncoded()); Files.write(publicDir.resolve("ingest-public.der"),ingest.getPublic().getEncoded());
            System.out.println("TEST_ONLY public trust assets (issuer, recipient, Phase10 ingest receipt key) generated; private keys remain in .tooling/lab-authority");
        } else if("issue".equals(args[0])) {
            KeyPair issuer=load(privateDir,"issuer"),recipient=load(privateDir,"recipient"); PublicKey device=Crypto.publicKey(Files.readAllBytes(Paths.get(args[2])));
            Credential credential=Credential.issue(UUID.randomUUID().toString(),device,recipient.getPublic(),issuer.getPrivate()); Path output=Paths.get(args[3]); Files.write(output,RescuerVault.bundle(credential,recipient.getPrivate()));
            System.out.println("TEST_ONLY device-bound lab grant written. This file contains a lab recipient private key; transfer only to its intended lab rescuer.");
        } else throw new IllegalArgumentException("Use initialize ROOT or issue ROOT DEVICE_PUBLIC_DER OUTPUT_GRANT");
    }
    private static KeyPair loadOrGenerate(Path directory,String name) throws Exception {
        if(Files.exists(directory.resolve(name+"-private.der"))) return load(directory,name);
        KeyPair pair=Crypto.rsa(); Files.write(directory.resolve(name+"-private.der"),pair.getPrivate().getEncoded()); Files.write(directory.resolve(name+"-public.der"),pair.getPublic().getEncoded()); return pair;
    }
    private static KeyPair load(Path directory,String name) throws Exception { return new KeyPair(Crypto.publicKey(Files.readAllBytes(directory.resolve(name+"-public.der"))),Crypto.privateKey(Files.readAllBytes(directory.resolve(name+"-private.der")))); }
}
