# Phase 4 — real BLE application link

## What was built
- Native GATT server/client, compact service advertising and windowed scanning.
- Version/capability negotiation and two-way signed random challenges.
- Signed, session-bound application messages with replay counters.
- Bounded fragmentation and a manual encrypted-envelope transfer with commit outcome.

## How it works
Discovery is only a candidate. Confirmation requires both signed nonce proofs. This proves key possession, not rescuer role or truthful identity. Simultaneous connections collapse deterministically to one peer link. The client writes RX and polls TX; there is no CCC notification dependency. MTU 185 is requested; MTU 23 is supported. Missing/invalid frames, proof failures and timeouts close the link. A receiver acknowledges durability only after validated repository commit/retention.

## What you need
Two Android 6+ phones with usable BLE GATT server and advertising, same debug APK and lab trust assets. Install/open as Phase 3. Select DEBUG for manual send. Grant Bluetooth permissions on Android 12+, fine location on Android 6–11; older systems may also require the location toggle for scanning. Turn off mobile data/internet; enable Bluetooth separately after airplane mode. Wi-Fi is unnecessary. Each phone must run the native service, started from the visible app.

## How to test
1. Request Bluetooth permissions on both; start native service. Tap Inspect BLE peers / transfer after 10–40 seconds. Expect confirmed=1 on each, equal session ID and reciprocal GATT roles. DISCOVERED alone is not PASS.
2. Generate one encrypted synthetic record on A, or wait 65 seconds for a REAL encrypted observation. Inspect lab metadata and note selected record ID/hash. Tap DEBUG send selected encrypted envelope. Inspect on B after 2–20 seconds: matching ID/hash, STORED or DUPLICATE, durable=true. Inspect A: matching remote commit outcome. Default-MTU links may take longer; collect actual timing.
3. Read selected own-source on B: FOREIGN_SOURCE_READ_DENIED. B remains an unprovisioned survivor unless explicitly granted access. Envelope and diagnostic metadata never reveal plaintext.
4. Turn Bluetooth off on B. Inspect: BLUETOOTH_OFF/disconnection; retained records remain. Turn it back on; allow scan window and 30-second failed-link cooldown (up to about 70 seconds). Expect fresh signed session and useful exchange.
5. Start both simultaneously/repeat stop/start. Expect at most one confirmed peer per signing identity, no duplicate bulk link and no pairing behavior assumed. Record actual system prompts and OEM errors.

## What passes
Actual offline two-way confirmation, matching encrypted record IDs/hashes, commit outcomes, privacy denial and disconnect/recovery on two recorded phones. Host protocol tests cannot pass the real-radio gate.

## If it fails
Keep records. Inspect permission, Bluetooth and older-Android location toggles; stop/start from visible app after permission changes. ADVERTISE_FAILED/GATT_SERVER_UNAVAILABLE may mean hardware limits. Inspect BLE state and `adb -s SERIAL logcat -d -v threadtime > docs/evidence/phase-04-SERIAL-logcat.txt`. Export metadata-only lab diagnostics in DEBUG. Do not distribute grant/private key files.

## What remains
Hardware transfer/compatibility is NOT RUN. Small bounded prototype (eight pending links), no optimized GATT throughput, automatic pairing bypass, Wi-Fi transport or rescuer role negotiation. API/provider behavior must be tested on actual phones. Phase 5 adds timer-driven synchronization; manual send is not timed diffusion evidence.
