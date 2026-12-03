# MRBEAN panel demonstration guide

App: MRBEAN Debug Harness. **Phone A** = Nothing Phone (3a) Lite (survivor). **Phone B** = Redmi Note 12 Pro
(helper, later rescuer). **Laptop** = server and proof screen. About 20 minutes. Names in bold are button labels.

Server setup details and troubleshooting: [demo-guide.md](../../mesh_engine/docs/demo-guide.md) (Appendix A).

## 0. The one sentence to open with

"When the network is down, phones record their owner's status, encrypt it, and pass copies to each other, so one
phone that reaches a rescuer or the internet carries everyone's data out."

## 1. Day before

- [ ] Same current app build on both phones (install command in section 8). An old build crashes on service stop.
- [ ] Both phones charged above 60 %, charger and USB cables packed.
- [ ] Redmi: Settings → Apps → MRBEAN Debug Harness → Restrict data usage → allow Wi-Fi and mobile data.
- [ ] Battery saver off; harness set to "no restrictions" for battery on both.
- [ ] All permissions granted on both (location, Bluetooth, Wi-Fi Direct, notifications).
- [ ] Server starts on the laptop; both phones can open `http://<laptop IP>:8080/swagger-ui.html` on the venue network.
      Venue networks often block phone-to-laptop traffic: test there, or bring a router.
- [ ] Each phone has registered or logged in once (that is what gives it the upload address).
- [ ] If showing rescuer access: do section 5 once in advance so you know it works.
- [ ] Rehearse the whole run twice. Record a screen video as a fallback.

## 2. Ten minutes before

1. Laptop window 1: `.\scripts\run-mongo.ps1`; window 2: `.\scripts\run.ps1` (folder `online-backend`).
2. Both phones: **Use DEBUG profile** (service stopped). Screens set not to sleep. Mirror them to the projector if
   you can (`scrcpy`, if installed).
3. Both phones: airplane mode ON, then Bluetooth ON. Location stays on. Native service stopped.

## 3. Act 1: the phone protects its own data (2 min)

| Do | Show | Say |
|---|---|---|
| A: **Start native sampling service** | ongoing notification | "A foreground service; the user can see and stop it." |
| A: wait 60 s, **Inspect native service / encrypted store** | record lines with id and hash, no location or battery in clear | "Every reading is encrypted and signed before it is stored." |

## 4. Act 2: offline SOS and real sharing (6 min), the core

| # | Do | Show | Say |
|---|---|---|---|
| 1 | Both in airplane mode | status bar | "No mobile network, no Wi-Fi network, no server." |
| 2 | B: **Start native sampling service**, hold phones close | | |
| 3 | A: **Create SOS with current real observation**, **Inspect native service / encrypted store** | newest `IMPORTANT` line; read out the first 8 characters of its id | "This is the SOS record." |
| 4 | B: **Inspect BLE peers / transfer** | `CONFIRMED` | "The phones proved their identities to each other." |
| 5 | B: **DEBUG sync now**, wait 20–30 s | | "Normally automatic every 2–3 minutes; I am forcing it." |
| 6 | B: **Inspect checklist sync / next timer** | `storedHere` above 0 | "B just received records." |
| 7 | B: **Inspect native service / encrypted store** | the same 8 characters | "B now carries A's SOS, but cannot read it." |

The neighbour SOS notification on B is a bonus. It is an alert, not the proof; step 7 is the proof.

### Reading `storedHere` and `peerStored`

A sync session moves records in one direction: the phone that starts it **pulls** what it is missing.

- On the phone that started the session: `storedHere` > 0 and `peerStored` = 0. This is normal.
- On the other phone, for that same session: `peerStored` > 0 and `storedHere` = 0.
- The other direction happens in a separate session. To force it, press **DEBUG sync now** on the other phone about
  30 s later.

`TIMED_OUT_RECONCILE_ON_NEXT_CONTACT` means the 20 s session limit was reached. Records already stored are kept and
the next session continues. With about 150 records stored, almost every session ends this way. SOS records go first.

### Optional laptop proof (very convincing)

Turn nothing on that gives network access; just plug both phones into the laptop by USB and run:

```powershell
python F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\docs\stage1\harness\compare-phones.py
```

It prints how many records both phones hold, that they are byte-identical, and every SOS with the phones holding it.
Say: "Two separate databases on two phones, same record IDs, same bytes."

## 5. Act 3: rescuer reads offline (4 min)

Prepare while online, before the panel:

1. B registers (server running). Laptop: `.\scripts\set-role.ps1 -Email <B email> -Role RESCUER`.
2. B: **Refresh role from server (RESCUER gets offline key)** → `offlineRescuerAccess: true`.
3. B: **Stop native service**, then start it again, then airplane mode.

During the demo:

| Do | Show | Say |
|---|---|---|
| A: **Rescuer offline: decrypt everything on this phone** | `RESCUER_NOT_PROVISIONED` | "A survivor phone cannot read others." |
| B: same button | A's SOS with battery and location | "An authorised rescuer reads it with no internet." |

Use test names and be aware that real coordinates appear on screen.

## 6. Act 4: the internet comes back (5 min)

| # | Do | Show | Say |
|---|---|---|---|
| 1 | A stays in airplane mode. B: Wi-Fi on | | "Only the helper finds internet." |
| 2 | B, wait about 1–2 min: **Inspect delivery queue / receipts** | pending falls, receipts rise | "Upload is automatic; the server signs a receipt per record." |
| 3 | Laptop: `.\scripts\show-data.ps1 -What sos` | A's SOS | "A was offline the whole time. B delivered A's SOS." |
| 4 | A: Wi-Fi on, wait 1–2 min; run the command again | `uploads` rises, still one SOS | "Two phones delivered it; the server keeps one copy." |
| 5 | A (survivor account): **Rescuer online: server SOS queue** | refused (403) | "Survivors cannot read other people's data." |

Note: phones that already exchanged receipts will not resend those records. Create a **new** SOS in Act 2 so there
is something fresh to upload.

## 7. If something goes wrong

| Problem | Do |
|---|---|
| No `CONFIRMED` peer | Bluetooth off and on, restart service on both, keep within 1–2 m |
| Sync shows 0 both ways | Wait 30 s (cooldown), press again; or create a new SOS first |
| SOS id not on B yet | Press **DEBUG sync now** again; check again after 30 s |
| No upload | Server window running? Phone on same network? Has that phone logged in once? |
| App crashes on stop | That phone has the old build |
| Radio will not cooperate | Show the recorded video and the laptop comparison; say it is a recording |

## 8. Installing the current build

```powershell
adb -s <serial> install -r F:\projects\capstone\mrbean\_stage1_verify\repo\mesh_engine\harness\build\outputs\apk\debug\harness-debug.apk
```

`-r` keeps data. If it reports a signature mismatch, do not uninstall without deciding to lose that phone's records.
Serials: run `adb devices -l` to see them; match by model name.

## 9. What to claim, and what not to

| Safe to claim (tested on hardware) | Say "implemented, tested in simulation or on a PC" | Do not claim |
|---|---|---|
| SOS and routine records pass between two phones over Bluetooth | Multi-hop relay through three phones | Wi-Fi Direct transfer as demonstrated now |
| Records encrypted on the phone | Cluster-head election and head-loss recovery | Production security |
| Automatic upload with signed receipts, retry after server outage | Large-group behaviour (simulation) | Range, battery life or group size figures that were not measured |

## 10. Likely questions

- **Why can B carry but not read?** Each record is encrypted for its owner and the single rescue key; B holds neither
  for A's records unless it has a rescuer grant.
- **What if the same record arrives many times?** It has a fixed ID; duplicates are dropped on phones and server.
- **How fast does it spread?** SOS is prioritised; routine sync runs every 2–3 minutes, and one session is limited to
  20 s, so a large backlog takes several sessions.
- **Does it need the internet?** No for recording, SOS, sharing and offline rescue reading. Yes for registration,
  getting a rescuer grant, and the online dashboard.
- **Is the security production ready?** No. One shared rescue key, no grant revocation, lab keys, and a known gap in
  linking a phone to an account ([validation report](validation-report.md), B2 and section 8). Say this plainly.
- **Does old data survive?** Only the newest 10 routine readings per phone are kept; SOS records are protected.
