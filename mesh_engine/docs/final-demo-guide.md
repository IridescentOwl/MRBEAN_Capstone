# Final demo guide — MRBEAN offline rescue (build 0.11)

> **Superseded (2026-10-26).** For the current app (0.12, with the online server, automatic upload, rescuer login and the new SOS) use **[demo-guide.md](demo-guide.md)**. This page is kept as the record of the 0.11 offline-only demo.

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

This is the repeatable capstone demonstration (Phase 11 deliverable). It shows the core story: **phones with no cellular network collect survivor data, carry it phone-to-phone, and a verified rescuer who meets any one phone receives it — while other phones cannot read it.** Optional parts (Wi-Fi Direct, Merkle, gateway, strategies) are shown only after they have passed on your phones.

Everything is TEST_ONLY lab security (G1 OPEN). Use synthetic help text such as "TEST demo - 2 people on roof", never real personal data.

## Roles and equipment

| Role | Device | Needs |
|---|---|---|
| A — survivor (origin) | Phone 1 | build 0.11, DEBUG, location + Bluetooth + nearby Wi-Fi + notification permission |
| B — relay survivor | Phone 2 | same; **never provisioned** |
| R — verified rescuer | Phone 3 (or reuse a phone in a second pass, see note) | same + lab grant imported **before** internet is switched off |
| Laptop | Windows, this repo | builds/installs; optional lab ingest server (Phase 10) |

Two phones only: run A→B first, then provision B as R in a second pass. Say clearly in the report that the three-role simultaneous privacy check was not performed.

## 0. Prepare (internet allowed, ~15 min, once)

```powershell
. .\scripts\env.ps1
.\scripts\build.ps1
python scripts\verify-apk.py
adb devices -l
adb -s SERIAL_A install -r artifacts\mrbean-foundations-debug.apk
adb -s SERIAL_B install -r artifacts\mrbean-foundations-debug.apk
adb -s SERIAL_R install -r artifacts\mrbean-foundations-debug.apk
```

Provision R exactly as in [phase-02-guide.md](checkpoints/phase-02-guide.md) step 4 (export R's public device proof key → `lab-authority.ps1 -Mode issue` → push grant → **Import device-bound lab grant**). R must show `PROVISIONED_RESCUER`.

## 1. Go offline (the disaster)

On all three phones: **mobile data OFF**, Wi-Fi ON (not connected to any router), Bluetooth ON. Keep R **away** from A and B (other room, > 30 m, or R's Bluetooth OFF for now).

## 2. Survivor A records data and asks for help (~3 min)

1. A and B: **Start native sampling service**. Wait 60–70 s: A's **Inspect native service** shows `Last write=STORED durable=true` (a real battery + cached-location observation, encrypted).
2. A: type help text → **Create SOS with current real observation**. Expect `SOS STORED durable=true id=...`. Note the first 12 characters of the ID.
3. B gets a notification *Direct neighbor reported an SOS* (if notifications allowed). **Inspect direct-neighbor SOS alerts** lists the ID — status only, no private text.

## 3. Carry the data (store-carry-forward) (~3 min)

1. Wait up to 3 minutes or press **DEBUG sync now** on A. B: **Inspect SOS states** shows the same ID `ACTIVE`; **Inspect native service / encrypted store** lists A's records (metadata only).
2. Privacy check on B: select A's SOS ID (**DEBUG select retained record ID**) → **Read selected own-source lab record** → `FOREIGN_SOURCE_READ_DENIED`; **Read selected lab record as rescuer** → `RESCUER_NOT_PROVISIONED`.
3. **Disconnect A**: stop A's native service (A is "out of battery / swept away").

## 4. The rescuer meets B — not A (~2 min)

1. Bring R near B (Bluetooth ON). R and B: native service running.
2. Within ~10–60 s the verified rescuer encounter triggers an urgent sync (no 120–180 s wait, no head/leader needed). R: **Inspect SOS states** shows A's ID.
3. R: **Begin authorized rescuer collection (8 items)** → SOS first, then latest locations, each with creation time, fix age and accuracy or explicit `UNAVAILABLE`. Press **Next ... page** until `DONE`. Say aloud: "this is R's local copy, not guaranteed complete for the area".

## 5. Close the emergency (~2 min)

1. On R, select A's SOS creation ID → **Close selected SOS as origin or lab rescuer** → `STORED durable=true`; state `CLOSED`.
2. On B, try closing another event that is not B's → denied.
3. Sync R↔B: B shows `CLOSED`; B's alert inbox updates.
4. (Optional) restart A, create a second SOS, close it **on A** (origin closure).

## 6. Restart persistence (~2 min)

Force-stop and reopen R (or reboot). Start service. R still `PROVISIONED_RESCUER`; SOS still `CLOSED`; collection still works. B's record counts unchanged.

## 7. Optional features — show only if their phase passed on your phones

| Feature | Demo step | Guide |
|---|---|---|
| Wi-Fi Direct only | Bluetooth OFF on A and B, repeat step 3; `WIFI_CONFIRMED` | [phase-07-guide.md](checkpoints/phase-07-guide.md) |
| Clusters | **Inspect cluster roles**: one head, others members; stop head → recovery | [phase-08-guide.md](checkpoints/phase-08-guide.md), [phase-11-guide.md](checkpoints/phase-11-guide.md) |
| Merkle | after synthetic load, `Last session MERKLE` and tiny equal-store session | [phase-09-guide.md](checkpoints/phase-09-guide.md) |
| Gateway | B joins laptop Wi-Fi with lab server running → uploads, receipts flow to R; SOS stays ACTIVE until closed | [phase-10-guide.md](checkpoints/phase-10-guide.md) |

## 8. Show the numbers

- Phone metrics: `adb -s SERIAL pull /sdcard/Android/data/org.mrbean.harness/files/metrics .\metrics-X` (`sync.csv`, `roles.csv`, `probes.csv`, `delivery.csv`).
- Simulation tables and charts: [evaluation/evaluation.md](evaluation/evaluation.md).

## 9. Timing honesty

The demo above uses the NORMAL timers (60 s observation, 120–180 s diffusion) plus explicit DEBUG buttons where noted. Also do **one untouched NORMAL-profile run** of ≥10 minutes on two phones (no DEBUG buttons) and record from `sync.csv` how many automatic sessions happened and their intervals. Never present DEBUG-button sessions as timer evidence.

## What to say is NOT done

Real credential issuer/recipient keys (G1/I2), final storage cap (G3), SOS reopen/concurrent-change policy (G4), real MRBEAN backend (I3), production UI/map/dispatch, background restart after reboot, broad device certification. Tested devices: list exactly those you used.
