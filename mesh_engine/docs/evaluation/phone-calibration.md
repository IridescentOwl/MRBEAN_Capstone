# Phone calibration of the link model (validation step)

**Why:** the simulator's BLE parameters (5 000 B/s, 80 ms per message) are assumptions ([methodology §3.4](methodology.md)). A paper should either calibrate them against the real prototype or present them as assumptions bounded by sensitivity analysis. This procedure produces the calibration from your phones in about 30 minutes.

**What it measures:** for every completed sync session the engine logs duration, messages and bytes (`metrics/sync.csv`, metadata only). `scripts/phone-calibration.py` fits the simulator's own equation

`duration_ms ≈ messages × (o + 280 000 / r) + bytes × 1 000 / r`

by least squares, giving the effective throughput *r* and per-message overhead *o* of your phones' actual BLE (and Wi-Fi Direct) links. The script was checked on synthetic sessions with known parameters (6 000 B/s, 60 ms → fitted 5 997 B/s, 60 ms).

## Procedure

1. Two phones, build 0.11, DEBUG profile, mobile data off, Bluetooth on, **Wi-Fi off** (for the BLE fit). Place them 1–2 m apart, then repeat at ~10 m and ~25 m if time allows (record the distances).
   On each phone, in this order: select **DEBUG** while everything is stopped (the profile cannot change while the service runs) → grant Bluetooth (and location on Android 6–11) and notification permissions → with the app on screen tap **Start native sampling service** → **Refresh native status** shows `RUNNING`. The service is required: BLE links, sync sessions and `metrics/sync.csv` all run inside it. After 10–40 s, **Inspect BLE peers / transfer** must show `confirmed=1` with the same session ID on both phones before continuing.
2. On **both** phones (Phase 9 section): set store cap `200` (otherwise new records are pruned at 15 and every session looks the same) and set sync crossover `70000` (forces checklist mode, which keeps sessions under the 20 s limit). The **responder (phone B) decides the mode**, so the crossover must be set on B. No preloading is needed.
3. Run 12 sessions in this pattern. Do everything on **phone A only**: never press sync on B, because a simultaneous start makes B yield, and its extra messages share the link during A's measured session.

   | Sessions | Before each sync, on A: add N synthetic records |
   |---|---|
   | 3 | none (just sync) |
   | 3 | N = 3 |
   | 3 | N = 8 |
   | 3 | N = 15 |

   For each session: add N (if any) → **DEBUG sync now** → wait until **Inspect checklist** shows `Last session ... COMPLETE_LOCAL_VIEW` (or `COMPLETE_WITH_REJECTIONS`) → next.

   Why sizes must differ: the fit separates time per message from time per byte, and that only works if sessions of clearly different sizes exist. The exact N values do not matter, because the script uses the messages and bytes actually logged, not N. Why three of each: durations of identical sessions vary by about 1 s, so one session per size would make the fit unstable. Automatic syncs and the 60 s real observations add a few extra sessions and records; that is fine.
   *Optional:* a few sessions with crossover `0` (forces Merkle) for a Merkle-specific comparison.
4. For Wi-Fi Direct: turn Bluetooth off, Wi-Fi on, wait for `WIFI_CONFIRMED`, repeat step 3 a few times.
5. Pull and fit. Each phone's `sync.csv` keeps earlier runs, so pull each run into a **new** folder and keep a note of the clock time the run started (to separate runs):

```powershell
adb -s SERIAL_A pull /sdcard/Android/data/org.mrbean.harness/files/metrics .\metrics-A
adb -s SERIAL_B pull /sdcard/Android/data/org.mrbean.harness/files/metrics .\metrics-B
python scripts\phone-calibration.py metrics-A metrics-B --out docs\evaluation\phone-calibration-results.md
```

6. Report in the paper: phone models/Android versions, distance, *n* sessions, observed ÷ simulator-predicted duration (median, range) with the R² of the baseline prediction, the one-parameter *r* (o held at the model value), goodput range, and timeouts. Report the two-parameter *r*/*o* only if the script marks it identifiable **and** physical (o ≥ 0). If fitted BLE *r* lies within 2 500–10 000 B/s, the sensitivity analysis (Table 3) already covers your phones. If it lies outside, rerun the experiment with the fitted values:

```powershell
# edit MeshSimulator.Config defaults bleBytesPerSecond / bleOverheadMs, then:
.\gradlew.bat --no-daemon :engine:testDebugUnitTest --tests org.mrbean.engine.sim.SimulationReportTest -Pmrbean.sim.out=F:/projects/capstone/mrbean/mesh_engine/docs/evaluation --rerun
python scripts\evaluation-stats.py
```


## Results

| Date | Phones / Android | Transport | Distance | Sessions run (completed) | Observed ÷ simulator-predicted duration | One-parameter fit (o = 80 ms) | Within sensitivity range? |
|---|---|---|---|---|---|---|---|
| 2026-10-14 (05:29–05:45) | A Redmi Note 12 Pro 5G (LineageOS, Android 15) · B Nothing Phone (3a) Lite (Android 16) | BLE | 1 m | 20 (16) | median **1.07** (0.90–1.40); R² of baseline prediction **0.977** | r = **4 819 B/s** | **Yes** (2 500–10 000 B/s) |
| | | BLE | ~10 m / ~25 m | | | | NOT RUN |
| | | Wi-Fi Direct | | | | | NOT RUN |

Leave NOT RUN until measured. Do not fill from the simulator. Android versions were recorded for these phones in earlier phases; confirm them if either phone has been updated since.

### Calibration run (2026-10-14, BLE, 1 m)

**Data.** Raw logs: `metrics-A-1m/sync.csv`, `metrics-B-1m/sync.csv` (app data cleared on both phones before the run, so the files contain only this run). Generated analysis: [phone-calibration-results.md](phone-calibration-results.md), produced by

```powershell
python scripts\phone-calibration.py metrics-A-1m metrics-B-1m --out docs\evaluation\phone-calibration-results.md
```

**Sessions.** Each session is logged by both phones and only the initiator's row is analysed. 22 initiator rows:
- 2 were simultaneous-start yields (the automatic new-contact sync at the start, resolved by the engine's rule; not failures);
- of the 20 sessions run, **16 completed** in both directions and 4 Merkle sessions reached the 20 s session limit.

The completed sessions cover **15 distinct sizes**, from 7 messages / 404 bytes (empty stores) to 90 messages / 34 192 bytes (up to 9 records transferred), with stores growing from 0 to 88 records. 9 sessions ran in checklist mode and 7 in Merkle mode (see the note on the crossover below).

**Result 1 — the simulator's link model predicts real session durations well.** For each completed session, the duration was predicted from the simulator's baseline BLE model (5 000 B/s, 80 ms per message, 280 framing bytes per message) using the session's logged messages and bytes. Across the 16 sessions:

| | Observed ÷ predicted, median (range) | n |
|---|---|---|
| All sessions | **1.07** (0.90–1.40) | 16 |
| Checklist mode | 1.21 (0.90–1.40) | 9 |
| Merkle mode | 0.99 (0.96–1.04) | 7 |

The baseline prediction explains 97.7 % of the variance in session duration (R² = 0.977), with no parameter fitted to these data. Real sessions were on average 7 % slower than modelled. Checklist sessions, which are smaller, were about 20 % slower. The largest relative deviations (1.38–1.40) are the two smallest sessions (7 messages), where fixed start-up costs dominate.

**Result 2 — fitted throughput.** Holding the per-message overhead at the model's 80 ms, the fitted effective throughput is **r = 4 819 B/s** (per-session median 4 535, range 2 656–6 077). This is within 4 % of the baseline (5 000 B/s) and inside the evaluation's sensitivity range (2 500–10 000 B/s, Table 3), where the main result did not change. This is the comparable quantity, because the sensitivity analysis varied r with o fixed at 80 ms.

**Result 3 — throughput and overhead cannot be separated physically.** The unconstrained two-parameter fit is statistically stable (R² = 0.99; bootstrap 95 % range for r 1 894–3 523 B/s) but gives a **negative** per-message overhead (o = −74 ms), which is physically impossible. Constrained to o ≥ 0, the best fit is o = 0, r = 3 093 B/s (R² = 0.989).

What this means: on these phones, the per-message cost is smaller than the model's fixed 280 framing bytes at the marginal byte rate would imply. A likely cause is that BLE moves data in 173-byte fragments with polled reads, so cost scales with fragments, not with "messages + bytes" as the model separates them. The model's *total* duration is accurate (Result 1), but its internal split into r and o should not be interpreted as the phones' true radio parameters. **Report Result 1 and Result 2, not the two-parameter split.**

**Result 4 — application goodput and the session limit.**
- **Goodput** (bytes moved ÷ duration) was median 1 794 B/s (279–2 068). The low value is the near-empty first session. Durations are end to end, so they include signing, verification and database time on the phones (threat T2).
- **Merkle at the 20 s limit:** 4 of 11 Merkle sessions reached the engine's 20 s session limit (`TIMED_OUT_RECONCILE_ON_NEXT_CONTACT`). This happened with stores of 55–88 records and 3–14 records missing. Committed records were kept and the next session continued. On these phones, a 20 s session carries about 35–40 KB of total traffic. A Merkle reconciliation with roughly 8 or more missing records therefore needs two contacts.
- **Consistency:** this matches the simulator, which runs the same engine code with a link speed that Result 1 shows to be close to the phones'.

**Deviations from the procedure (disclosed):**
- The crossover `70000` was not in effect on phone B. The responder (B) chooses the mode, so sessions switched to Merkle once stores exceeded about 30 records. This does not affect the link-model check, which uses logged messages and bytes regardless of mode. It also provides a per-mode comparison.
- The exact N values added before each sync were not recorded. The analysis does not need them, because it uses the logged session sizes.

**Limitations:**
- One phone pair, one distance (1 m), BLE only, 16 completed sessions.
- Range, link setup delay and Wi-Fi Direct parameters remain unmeasured.
- A real disaster setting adds obstacles, interference and many nearby phones, none of which this bench test includes.

**Earlier pilot (discarded).** A first attempt on the same day (05:01–05:08, raw logs `metrics-A/`, `metrics-B/`) is not used. It deviated from the procedure in two ways that made it unsuitable for fitting. First, the store cap had not been raised, so almost all sessions had the same size, and the two-parameter fit was not identifiable (43 % of bootstrap resamples gave a non-positive throughput). Second, sync was pressed on both phones at once, so 11 of 12 sessions overlapped with the other phone's competing start. It is disclosed here for completeness. Its direction (sessions somewhat slower than modelled) agrees with this run.

**Bonus observation (not a calibration result).** The `roles.csv` files show strategy 0 (custom) reaching agreement within about 10–25 s: B became head and A joined as member. This is partial phone evidence for Phase 11 check P11-M1. Head-loss recovery was not exercised, so P11-M1 stays NOT RUN.
