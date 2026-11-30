# Phase 10 guide — optional internet: probes, gateway, receipts

Status: READY_FOR_USER_CHECK. Build `0.11.0-merkle-delivery-strategies-lab`. Technical contract: [delivery-gateway.md](../delivery-gateway.md).

## 1. What was built

- Phones can **check** whether the MRBEAN service is reachable (a "probe") once per minute — only the cluster head keeps doing this forever; other phones stop after 10 failures while the head covers them.
- A phone that reaches the service becomes a **gateway** and uploads encrypted records (SOS first), without changing who is head.
- The service answers with signed **receipts**. Phones pass receipts to each other, so other phones stop re-uploading the same records.
- A **lab ingest server** that runs on your laptop (TEST_ONLY, not the real MRBEAN backend).
- Lost answers, rejected items and wrong passwords are handled safely: nothing is deleted, nothing is marked delivered without a valid receipt.

## 2. How it works

A **probe** asks the laptop server: "sign this random number". Only the real lab server has the key to sign it, so a Wi-Fi login page ("captive portal") can't fool the phone. After a good probe, the phone has 90 seconds to upload. Each uploaded record gets a **receipt** (record ID + hash + server signature). The receipt says "the server stored it" — it does **not** mean the person was rescued and it does **not** close an SOS.
Example: 3 phones offline, B is head. A walks into the laptop's Wi-Fi. A's probe succeeds, A uploads 20 records, gets 20 receipts, and sends them to B and C at the next contact. B and C mark those 20 as delivered. (Hinglish: *jis phone ko network mila, wahi sabka data bhej deta hai; baaki phones ko receipt mil jaati hai.*)

## 3. What you need

- Laptop with this repository, on a Wi-Fi network (home router or the laptop's mobile hotspot). The phones join the **same Wi-Fi**. The laptop/router does not need real internet.
- 2 phones (3 for the gateway-follower check), build 0.11, profile DEBUG, mobile data **OFF**.
- Allow Java through Windows Firewall when Windows asks (private network).
- Start the server (PowerShell in project folder):

```powershell
. .\scripts\env.ps1
.\scripts\lab-ingest.ps1 -Port 8080 -Decrypt
```

It prints the laptop addresses. The phone URL is `http://ADDRESS:8080/mrbean`. Lab HQ view (only on the laptop): open `http://127.0.0.1:8080/mrbean/v1/lab/summary` in the laptop browser.

## 4. How to test

1. Install the APK on both phones (`adb -s SERIAL install -r artifacts\mrbean-foundations-debug.apk`). Start native service on both. Let them connect (BLE or Wi-Fi Direct) for 1 minute.
2. **No endpoint yet:** press **Inspect probes / gateway / upload**. Expected: `Probe role=NOT_CONFIGURED`. Mesh still works.
3. **Offline episode:** on phone A type `http://192.0.2.1:8080/mrbean` (an address that does not exist) → **DEBUG save lab ingest endpoint**. Do the same on B. Wait 2–3 minutes. Inspect probes. Expected: failures increase by about 1 per minute; outcome `NETWORK_UNAVAILABLE`/`TIMEOUT`/`SERVICE_UNAVAILABLE`; head shows `HEAD_PROBE_COORDINATOR_RESPONSIBILITY_ACCEPTED`, follower shows `FOLLOWER_INITIAL_BUDGET n/10`.
4. **Ten-failure pause:** wait until the follower shows `10/10` (about 10–11 minutes). Expected: `FOLLOWER_PAUSED_COVERED_BY_HEAD` while the head stays connected; its probe count stops rising. Restart the follower's service: failures stay at 10 (persisted).
5. **Head lost → follower resumes:** stop the head's service. After about 1–1.5 minutes the follower shows `FOLLOWER_EXHAUSTED_UNCOVERED_BOUNDED_RECOVERY` and probes again once per minute.
6. **Gateway upload:** connect phone A to the laptop's Wi-Fi (mobile data still OFF). Save the real URL `http://LAPTOP-IP:8080/mrbean` on A → within ~1 minute: `Last outcome=SUCCESS`, `Gateway available=true`, `Last upload batches=... accepted=... newReceipts=...`. Laptop log shows `STORED ...`. **Inspect delivery queue / receipts** shows pending going down, receipts going up. Failure count reset to 0. A did not become head because of this.
7. **Receipts reach replicas:** wait for A and B to be connected (heartbeat rounds every 15 s). On B, Inspect delivery queue: receipts > 0 and pending lower, although B never reached the server.
8. **SOS stays open:** create an SOS on A (Phase 6 section) while A is a gateway. After upload, **Inspect SOS states** still says `ACTIVE`. Only origin/rescuer closure closes it.
9. **Lost response and retry:** stop the server (Ctrl+C), restart with `.\scripts\lab-ingest.ps1 -Port 8080 -DropResponseEvery 2`. Create new records (wait 2 min). Expected: some uploads end `ambiguous>0`; next cycle retries; laptop log shows `DUPLICATE id=... -> same stored receipt`; laptop summary count does not double.
10. **Wrong token:** restart server with `-Token lab123`. Phone with no token: outcome `AUTH_REJECTED` (separate from network errors). Save `http://LAPTOP-IP:8080/mrbean lab123` → SUCCESS.
11. **Turn network off mid-way:** switch the laptop Wi-Fi off. Mesh sync/SOS/rescuer read continue; probes fail; switching on again resumes uploads.
12. Pull metrics: `adb -s SERIAL pull /sdcard/Android/data/org.mrbean.harness/files/metrics .\metrics-A` (`probes.csv`, `delivery.csv`).

## 5. What passes

- Steps 3–5: counts/roles exactly as described; follower never pauses without a connected head that accepted responsibility.
- Step 6: SUCCESS only against the real lab server; records stored on laptop; receipts on phone; failure count 0.
- Step 7: receipts on a phone that never reached the server.
- Step 8: SOS remains ACTIVE after upload.
- Step 9: one stored item per ID, stable receipt, no deletion on phone.
- Step 10: AUTH_REJECTED distinct from NETWORK/SERVICE.

## 6. If it fails

- Always `NETWORK_UNAVAILABLE` with the real URL: phone not on the same Wi-Fi, or Android kept mobile data as default. Turn mobile data off, reconnect Wi-Fi, accept "stay connected without internet".
- `SERVICE_UNAVAILABLE`: firewall blocked port 8080 or wrong IP; open `http://LAPTOP-IP:8080/mrbean/v1/health?nonce=` from another device to check reachability (expect HTTP 400 = reachable).
- `INGEST_KEY_ASSET_MISSING`: the APK was built before `lab-authority.ps1 initialize` created the ingest key; rebuild with `scripts\build.ps1`.
- Export **native / BLE / sync diagnostics** and keep the laptop console log. Never delete phone data as a first step.

## 7. What remains

- I3 OPEN: the real MRBEAN URL, auth and response format are unknown; this lab server is a stand-in. Real external delivery: NOT RUN.
- Lab HTTP is cleartext in DEBUG only (payloads still encrypted, receipts signed).
- No dispatch, no notification to authorities. A receipt ≠ rescue.
