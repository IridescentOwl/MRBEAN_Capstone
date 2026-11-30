# Phase 2 laboratory security contract

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

## Status and trust boundary

This is **TEST_ONLY_RSA_AES_V1**. G1 recipient/provisioning policy and I2 real issuer remain OPEN. Lab fixture success does not select a production authority/team-key policy. No real online login, rescuer identity verification, hardware attestation or production enrollment is implemented.

Every installation defaults to survivor. The APK contains debug-only issuer/recipient **public** DER keys; issuer/recipient private DER files live only in `.tooling/lab-authority` on the desktop. Device source-signing, origin-decryption, proof and vault-wrapping keys are created through AndroidKeyStore. StrongBox is not required. Availability must be tested on actual devices; errors deny security operations instead of substituting plaintext or universal private keys.

## Envelope and confidentiality

Record IDs bind label, signing-key fingerprint, generation and sequence. The Android lab label is SHA-256 over `MRBEAN-SURVIVOR-V1:` plus trimmed/lowercase ANDROID_ID. This Android signing-key/user/device-scoped identifier is not a person identity or an immutable universal device identity. Different signer claims remain separate.

Payload confidentiality uses a fresh random 256-bit AES key and 96-bit nonce, AES-GCM with a 128-bit tag. Immutable envelope context is authenticated as AAD. The AES key is wrapped separately to the origin's public encryption key and lab recipient public key, allowing own-source reads without installing a rescuer private key on survivors. RSA-OAEP uses SHA-256 with an explicitly selected MGF1-SHA1 for Android API 23 interoperability; source/credential/proof signatures use RSA 2048–4096 and SHA256withRSA (PKCS#1). These are provider primitives, not hand-written cryptographic algorithms.

Signature verification occurs before repository persistence. Public signing-key DER must match the claimed fingerprint. The verifier rejects unknown security profiles, malformed/trailing payload bytes, recipient metadata mismatch, bad signatures and oversized records. Hashes cover immutable canonical signed content/signature; forwarders do not rewrite observations. Self-signing proves key possession and integrity, not truthful location or unique human identity.

The chosen versioned encoding is binary: 32-bit field lengths, UTF-8 metadata, exact decimal-string sequences and fixed field order. `EnvelopeCodec` requires re-encoding to exactly the same bytes, rejecting noncanonical alternatives. Canonical bytes are context + encrypted payload + signature. No JSON serializer order or floating-point sequence conversion is involved. This is the lab file exchange format; BLE and Wi-Fi signed session framing is described in radio-sync.md; SOS signed public closure evidence is described in sos-wifi-clusters.md.

## Credential, provisioning and proof

`Credential` signs a lab domain/version, grant UUID, device-proof public-key fingerprint and recipient public-key fingerprint. It deliberately contains no expiration date. `RescuerVault` pins its issuer public key from trusted configuration, validates signatures/device binding, checks recipient private-key correspondence and verifies possession of the local device proof key before persisting an import.

Each read consumes an engine-issued unpredictable nonce bound to the selected record ID and a proof signed by the device key. Outstanding challenges are limited to 32 and expire after 120 seconds of local elapsed time; backward elapsed movement, stale/replayed/wrong-record/forged/missing proofs fail. This short challenge timeout is not credential expiration. Restart removes pending challenges but preserves the encrypted valid authorization.

Read checks belong in the engine. There is no `isRescuer=true` input. The debug own-source read checks current source label/fingerprint before opening the origin wrap. Rescuer reads verify the credential/key/proof and exact recipient before decryption. A lab credential copied onto another device cannot pass device binding/possession; a copied vault cannot decrypt without the original AndroidKeyStore AES key.

Imported lab provisioning is encrypted/authenticated under a device-local AES-GCM wrapping key and atomically stored in `getNoBackupFilesDir`. Backup/device-transfer exclusions also cover all application data. Missing/deleted provisioning denies access; a surviving key alone cannot restore a role. The explicit Remove lab access action preserves records. Clearing/uninstalling a disposable test app removes the grant; actual Android lifecycle behavior is pending verification.

## Private UI, diagnostics and adapters

The lab record is explicitly synthetic (`location=12.34,56.78 battery=42`), never a real sensor measurement. Authorized plaintext is displayed only by the corresponding private read action. It is never written to Logcat or diagnostic exports. Repository diagnostics expose broad kind/profile, IDs, stream metadata, counts and content hashes only. The Phase 1 synthetic database is separate from encrypted Phase 2 records.

`DebugSecurity` serializes key/database/vault operations on one worker. Import buffers are bounded to 8192 bytes and cleared after handling; field decoders have their own bounds. Private JCA key objects are managed memory; this prototype does not claim complete memory erasure or resistance to a compromised/rooted device.

File-picker import/export and desktop lab grant issuance are labelled test adapters, not BLE transfer or a real online issuer. A transient lab grant file contains a private recipient key: transfer it only to the intended lab rescuer and remove the disposable copy after import. Do not bundle it in APKs, repositories, diagnostics or general survivor installs.

## Host checks and pending integration

Tests cover confidentiality, integrity, authorization, origin/rescuer positive reads, wrong/copy/mismatched device credentials, recipient/issuer mismatch, persistent grant semantics, clearing, ciphertext/vault tampering, nonce replay/scope/timeout, canonical decoder bounds and independent encryption nonces. SQLite relay files and diagnostics are checked for the synthetic private plaintext. Packaging checks scan APK contents for the actual lab private keys and exclude host JDBC artifacts.

Host keys/protectors are software fixtures. The earlier user's four-test phone report (A001T - 16) now proves tested native SQLite and Keystore signing/OAEP/GCM interoperability for that foundation run; see docs/evidence/foundation-phone-results. File-picker provisioning, actual reboot/data-clear, separate-phone privacy and new BLE/sampling/sync still need their stated device checks. G1/I2 integration remains BLOCKED. No formal security audit or broad device certification is claimed.

Phase 3 now stores REAL observations encrypted under the same explicitly TEST_ONLY lab recipient policy. Phase 1 unsigned fixtures stay separate. Phase 4 authenticates every application message to a fresh signed session with monotonic counters; relays still never decrypt foreign payloads. Phase 5's optional public rescuer encounter uses an issuer-signed credential and proof bound to that fresh BLE session; no private decryption material is sent. See radio-sync.md and debug-app.md. Provisioning file copying remains a test adapter alongside the new real BLE adapter, not real online sign-in.

Primary references: [Android Keystore](https://developer.android.com/privacy-and-security/keystore), [KeyGenParameterSpec](https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec), [OAEP parameters](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/javax/crypto/spec/OAEPParameterSpec.html), [backup rules](https://developer.android.com/identity/data/autobackup).

## SOS public authority evidence

Phase6 adds TEST_ONLY_SOS_V1: signed public creation/closure certificate around an existing independently encrypted/signed envelope. Public metadata reveals event identity/state and source, never help/location plaintext. Origin signing proof or a scoped issuer-verified device-bound rescuer proof authorizes closure; unrelated survivor, copied credential without key and reused closure proof fail. The encrypted repository validator pins issuer/recipient via SosEvent.validate; raw Crypto.validate checks crypto structure/signatures and alone is not an authority policy. Creation and closure stay protected; old active copies cannot override retained closure. Authorized local collection rechecks vault/proof for every page/item. See sos-wifi-clusters.md for encoding/scope and Phase06 guide for privacy checks. Cluster control publishes a derived coarse battery/stability score (potentially inferable); exact raw battery/location/help remain in encrypted records. This prototype does not freeze production G1/G3/G4.

## Current0.10 feature update

See [automatic contacts and neighbor SOS](automatic-wifi-neighbor-sos.md): MRBEAN DNS-SD auto-selection/retry replaces required address entry; isolated heads now join after late contact (cluster wire2, frozen head rank/member count), while established groups bridge. Body41 carries an origin-bound one-hop encrypted SOS assertion; receiver pins authority and requires event origin=authenticated peer, commits before alert, persists deduplicated public inbox and reconciles closure. Public emergency status is intentionally shared; private help/location remain encrypted. Notification permission/channel/DND still apply. No relay-as-nearby inference or distance claim. Current host/build evidence is automatic-neighbor-summary.json; phone checks remain pending. Older Phase08 artifacts/results are historical snapshots.
