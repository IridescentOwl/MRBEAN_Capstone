# Automatic Wi-Fi / neighbor SOS update results

2026-10-10 / 0.10.0-auto-neighbor-sos-lab / READY_FOR_USER_CHECK.

Implemented automatic MRBEAN DNS-SD advertisement/discovery, deterministic initiator selection, bounded backoff/channel recovery and contact rotation; repaired late singleton cluster joining while retaining established bridges; added signed origin-bound one-hop SOS notifications and persistent deduplicated public inbox with closure reconciliation.

Automated:101 host tests pass,0 failures/errors/skips. Includes6 automatic contact policy tests,6 direct-neighbor alert/privacy/persistence tests and8 cluster tests including the reported late-contact regression. Debug APK/test APK/AAR/release static build pass. Debug lint0 errors/45 warnings (UI text composition and pinned test dependency notices). All49 harness controls documented. Debug signature/private-key/JDBC exclusion and release lab-asset exclusion pass. Exact XML/build/hash evidence: docs/evidence/automatic-neighbor-summary.json and adjacent files. First development run had an obsolete old-head-return expectation; updated behavior/test now verifies isolated rejoin and distinct established groups remain bridged.

Phone evidence: user reports previous manual Wi-Fi connection and differing head IDs on Nothing3a Lite Android16 / Redmi Note12 Pro LineageOS Android15. New automatic connection/reconnection, actual head convergence, Android notification/channel/permission behavior and third-phone relay filtering: NOT RUN. Run docs/automatic-wifi-neighbor-sos.md on both updated phones. No claim of universal compatibility, bypassed OS pairing, guaranteed distance or production encryption/provisioning. Phase9 remains unimplemented.
