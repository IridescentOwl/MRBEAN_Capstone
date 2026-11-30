# Phase 2 results

Gate: **BLOCKED** for final security integration (G1/I2 and separate-install privacy/reboot checks pending). Lab status: **READY_FOR_USER_CHECK**. Host/build/package checks pass; the earlier user's foundation phone report now confirms Keystore interoperability. Manual privacy/provisioning checks remain NOT RUN.

Setup: Windows 10 x64/JDK 17.0.20.1, JCA software key fixtures, AES protector fixture, real disk SQLite through JDBC; TEST_ONLY security profile. AndroidKeyStore and native SQLite instrumentation tests are compiled but not run.

| ID | Expected | Observed | Status | Evidence |
|---|---|---|---|---|
| P2-A01 | Origin and valid provisioned rescuer decrypt | Correct synthetic bytes | PASS | `engine/build/test-results/testDebugUnitTest/TEST-org.mrbean.engine.security.SecurityTest.xml` |
| P2-A02 | Survivor/foreign key/no role flag cannot grant read | Reads denied; no boolean role input | PASS | Same XML |
| P2-A03 | Copied credential/mismatched device private key fail | Rejected before persist | PASS | Same XML |
| P2-A04 | Credential/key correspondence and pinned issuer enforced | Wrong recipient/issuer/tampered credential rejected | PASS | Same XML |
| P2-A05 | Recreated vault keeps access without date expiry; clear removes it | Matched with stable software device keys/protector | PASS | Same XML; not Android reboot proof |
| P2-A06 | Copied/tampered vault cannot decrypt | Denied with wrong wrapping key or changed bytes | PASS | Same XML |
| P2-A07 | Proof is single-use, scoped, fresh and signed | Replay/stale/foreign record/forged/missing proof denied | PASS | Same XML |
| P2-A08 | Changed ciphertext/signature/source claim rejected before storage | INVALID, no retained record | PASS | Same XML |
| P2-A09 | Correctly signed but changed GCM tag still fails decryption | Provider rejected tag | PASS | Same XML |
| P2-A10 | Relay database/diagnostics/vault expose no sample plaintext | Synthetic private string absent | PASS | Same XML |
| P2-A11 | Codec bounds/canonical bytes/immutable arrays/independent nonces | Matched | PASS | Same XML |
| P2-A12 | APK/test APK/AAR and lint pass, package excludes private lab keys/JDBC | Debug/release compile, both lint variants zero errors; signature and public-only packaging checks passed | PASS | `docs/evidence/phase-02-build.txt`, `phase-02-release-build.txt`, `phase-02-package-verification.txt`, `phase-02-apk-verification.txt` |
| P2-A13 | Android native provider/SQLite checks execute | Both foundation native tests passed on A001T - 16 | PASS | docs/evidence/foundation-phone-results |

16 security tests pass; combined core suite currently has 38 tests (6 lifecycle + 16 repository + 16 security). Later verification may update artifacts/results but not invent manual observations.

Final reports are preserved in `docs/evidence/phase-02-unit-results/`. Debug and release lint each report zero errors and 24 warnings: two notices about newer test dependency versions (versions intentionally pinned) and 22 English-only debug UI text warnings. No runtime/device coverage is implied by lint.

Desktop provisioning CLI smoke check passed: it issued a grant file using a host public-key fixture as the device key (`docs/evidence/phase-02-provisioning-cli.txt`). This checks command-line/file handling only; the fixture grant stays in ignored `.tooling` and is not a phone credential or device provisioning result. `docs/evidence/foundations-summary.json` records final suite totals, lint categories and artifact hashes.

Current deliverable: `artifacts/mrbean-foundations-debug.apk`, version `0.3.0-foundations-lab`, SHA-256 `9d6f2d1843d78b0de6f08db8a0b7e241b31879f9d8f25e6ec53a09791e56a9a0`. Engine library: `engine/build/outputs/aar/engine-debug.aar`. The debug signing certificate is for installation/testing only. Source, build instructions, guides and evidence are maintained in the project; no private lab authority keys belong in handoff documents or APK assets.

## Manual observations — intentionally blank

| ID | Setup/profile | Expected | User observation | Status | Evidence/defects |
|---|---|---|---|---|---|
| P2-U01 | A/R separate installs / DEBUG TEST_ONLY | Survivor foreign read denied | | NOT RUN | |
| P2-U02 | R with issued lab grant / DEBUG TEST_ONLY | Decrypt authorized fixture | | NOT RUN | |
| P2-U03 | A importing R grant / DEBUG TEST_ONLY | Device binding denies grant | | NOT RUN | |
| P2-U04 | R restart/reboot / DEBUG TEST_ONLY | Access persists | | NOT RUN | |
| P2-U05 | Disposable install cleared / DEBUG TEST_ONLY | Access removed | | NOT RUN | |
| P2-U06 | A/R diagnostics / DEBUG TEST_ONLY | No private payload | | NOT RUN | |

The earlier phone run proves tested foundation provider interoperability on A001T - 16 only. It does not prove hardware-backed protection, OEM backup behavior, cross-install privacy/reboot provisioning or new radio paths. G1/I2 remain unresolved. User subsequently authorized Phases3–5 with phone checks at the end; those are implemented with their own pending gates. The APK/hash above are the historical Phase2 snapshot; current0.6 build/evidence is recorded in Phase05 results.
