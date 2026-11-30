# Evaluation methodology — MRBEAN offline disaster mesh

This document specifies the simulation study used to evaluate the MRBEAN engine (build `0.11.0-merkle-delivery-strategies-lab`) completely enough to be cited, reviewed and reproduced. Results: [simulation-results.md](simulation-results.md) (generated tables, confidence intervals, tests) and [evaluation.md](evaluation.md) (interpretation). Raw data: `raw-flood-runs.csv`, `raw-strategy-runs.csv`; provenance: `run-manifest.json`; analysis output: `statistics.json`.

> **Nature of the evidence.** All quantitative results are produced by a discrete-event simulation that executes the engine's real protocol code over a *modelled* environment. They characterise the design under stated assumptions. They are not field measurements of radio performance, battery consumption, or rescue outcomes. Section 9 lists what has and has not been validated against real phones.

---

## 1. Research questions

| ID | Question | Primary metric(s) |
|---|---|---|
| RQ1 | Does store-carry-forward diffusion between survivors' phones increase the share of survivors whose data reaches a rescuer, compared with a rescuer collecting only from phones it meets directly? | coverage, coverage of unvisited shelters, SOS delivery ratio, fresh coverage |
| RQ2 | How does the per-phone storage cap (open decision G3) affect delivery? | coverage, SOS delivery ratio, capacity rejections |
| RQ3 | How much does the second radio (Wi-Fi Direct) contribute? | coverage |
| RQ4 | What are the costs and benefits of hybrid checklist/Merkle reconciliation vs checklist-only in a disaster-like workload? | total sync bytes, records stored via sync, freshness |
| RQ5 | How do five cluster-formation strategies compare as coordinators for offline internet probing (G2)? | heads, singleton heads, role changes, head battery advantage, probes per phone-hour |
| RQ6 | How sensitive are RQ1 conclusions to the assumed radio, mobility and population parameters? | coverage difference mesh − direct across factor levels |

Disclosure: a pilot run (3 seeds, before the fixes listed in §8.3) was used to debug the simulator and to choose which comparisons to report. Pilot data are discarded and not used in any reported result. Hypotheses H1–H12 (§7) were fixed before the final run.

## 2. System under test

| Component | Source | In simulation |
|---|---|---|
| Record retention, caps, conflicts, transactional insert | `storage/RecordRepository.java` | **Real code** on SQLite (sqlite-jdbc 3.46.1.0, in-memory database per phone, same SQL as Android) |
| Reconciliation (checklist v1 + Merkle v1, negotiation, paging, durable ACK, 20 s session cap, 10 s inactivity, 30 s failure cooldown, one bulk session per phone, unretainable-record skipping) | `sync/ChecklistSync.java`, `sync/MerkleTree.java` | **Real code**, byte-exact messages |
| Diffusion timer (uniform 120–180 s, urgent trigger 5 s gap, peer rotation) | `sync/DiffusionScheduler.java` | **Real code**; urgent triggers on new contact and on new stored SOS exactly as in `NativeEngineService` |
| Cluster lifecycle and five strategies | `cluster/ClusterController.java`, `cluster/ClusterStrategies.java`, `cluster/CustomLocalStrategy.java` | **Real code**, wire-v3 heartbeats |
| Probe coordination (G2/G5) | `delivery/ProbeCoordinator.java` | **Real code**; every probe fails (no internet) |
| Radio links, BLE/Wi-Fi Direct handshakes, encryption, signatures | `transport/*`, `security/*` | **Modelled** (§3.4); record sizes measured from real crypto (§3.5) |
| Movement, geography, rescuer route, battery | — | **Modelled** (§3.2–3.3, §3.7) |

Simulator source: `engine/src/test/java/org/mrbean/engine/sim/MeshSimulator.java` (host-only test source set, never in the APK). Experiment runner: `SimulationReportTest.java`. Verification tests: `SimulatorVerificationTest.java`, `SimulationSmokeTest.java`.

## 3. Simulation model

### 3.1 Time
Discrete time with a 1 s tick for movement, link state, record generation, cluster ticks, probe decisions and sync scheduling; message deliveries are events with millisecond timestamps processed in time order (ties by creation order) at each tick. A run lasts *T* = 150 min (flood) or 30 min (scripted cluster scenarios). Each phone's heartbeat phase is a random whole second in [0, 14].

### 3.2 Area and placement (flood scenario)
Square area *A* = 800 m × 800 m. *S* = 5 shelter centres are drawn uniformly in [60, 740]² by rejection sampling with minimum pairwise distance 150 m (≤500 attempts). *N* = 30 survivors are assigned round-robin to shelters (survivor *i* → shelter *i* mod *S*, so 6 per shelter) and placed uniformly within ±12 m of the centre on each axis.

### 3.3 Mobility
Each survivor is a **walker** with probability *m* = 0.2, otherwise static. Walkers follow a random-waypoint model restricted to shelters (Johnson & Maltz 1996; Camp et al. 2002): initial pause uniform in [0, 299] s; then repeatedly choose a shelter uniformly (possibly the same), a target uniformly within ±10 m of its centre, a speed uniform in [0.6, 1.2] m/s (walking through debris/water), walk in a straight line, then pause uniformly in [120, 300] s. Per-tick displacement never exceeds the speed (verified, §8.1). Static survivors never move.

**Rescuer.** One verified rescuer phone (on a boat) appears at *t* = 60 min at the area corner (0, 0), visits the *k* nearest-first shelters (*k* = 2 of 5 in the main scenario, *k* = 5 in the "all shelters" variant), stopping 8 m off each centre for 180 s, travelling at 2 m/s, then leaves through (800, 800) and departs. The rescuer runs the same engine (it also diffuses and participates in clustering) but generates no records. Results are measured at its **departure**.

### 3.4 Radio and link model
Unit-disc connectivity, evaluated every tick for every pair of present phones at Euclidean distance *d*:

- **BLE** link if *d* ≤ *R*_BLE = 40 m and both phones have < 8 BLE links (the engine's link limit).
- otherwise **Wi-Fi Direct** link if Wi-Fi is enabled, *d* ≤ *R*_WiFi = 80 m, *d* > *R*_BLE, and neither phone is already in a Wi-Fi Direct group (engine baseline: one group per phone).
- A link becomes usable ("confirmed") after a setup delay (BLE 4 s: scan, connect, signed handshake; Wi-Fi Direct 25 s: discovery window + group formation) and is torn down as soon as *d* exceeds its range; in-flight messages on a torn-down link are lost (the protocol's resume path then applies).
- Each link is a single half-duplex channel shared by both directions. A message of *b* bytes queued at time *t₀* starts at *s* = max(*t₀*, channel free time) and is delivered at

  *s* + *o* + ⌈(*b* + *f*) · 1000 / *r*⌉ ms

  with per-message overhead *o* (BLE 80 ms, Wi-Fi 10 ms), signing/framing bytes *f* = 280 (8-byte counter + length fields + 256-byte RSA-2048 signature of the signed session envelope), and throughput *r* (BLE 5 000 B/s, Wi-Fi 500 000 B/s).
- Cluster heartbeats and coordination status messages (bodies 40/42) are delivered after a fixed 100 ms and **do not occupy the data channel** (see threat T3).

Justification of the BLE values: the prototype uses a GATT client that writes with response and polls a read characteristic (≈10 ms after data, 250 ms idle) with MTU 185 (173 payload bytes per fragment, 12-byte fragment header). One write-or-read round trip per fragment at typical 15–45 ms connection intervals gives roughly 4–12 KB/s; 5 KB/s is a conservative central value. Wi-Fi Direct sockets are far faster than any record batch here, so its value barely matters; setup delay dominates. Ranges are conservative for phones held by people among debris and water. **These are assumptions**; §6.2 varies BLE throughput (2.5/10 KB/s), BLE range (25/60 m) and Wi-Fi range (50/120 m).

### 3.5 Traffic
- Every survivor creates one **routine record** every 60 s (first at a uniform random second in [0, 59]), as the engine's observation timer does.
- *K* = 6 survivors (chosen uniformly without replacement) each raise one **SOS** at a uniform random whole minute in [5, 50].
- Record sizes are measured once per JVM from the **real lab crypto** (RSA-2048 signatures and key wraps, AES-256-GCM): a routine record with a realistic location/battery observation JSON encodes to **1 787 B**, an SOS (observation only, nested SOS envelope; since 2026-10-25, previously 3 417 B with a 128-character help text) to **3 262 B** (values recorded in `run-manifest.json`). Simulated records are SYNTHETIC envelopes padded to exactly these sizes; the repository's validator accepts only SYNTHETIC records (signature verification is not executed in simulation; it is covered by unit tests).
- Retention is the engine's: latest 10 routine records per source stream, protected SOS records, global cap *C* (512 records in the baseline), byte cap max(128 KiB, *C* × 8 KiB).

### 3.6 Protocol behaviour mapped from the Android service
Each phone owns one `ChecklistSync` and one `DiffusionScheduler` (independent seeded RNG). Every tick: session timeout check; if an urgent request is pending (new contact, newly stored SOS, rescuer contact) it is retried until accepted, else the routine timer is consulted. On link confirmation both ends request an urgent session with that peer (the phone service does the same on `confirmed()`, and additionally on verified rescuer encounter). Hybrid mode uses the engine default crossover 4 096 encoded-inventory bytes; checklist-only disables Merkle. Protocol messages are the exact bytes produced by the engine.

**Direct-only baseline (`relay=false`).** Survivors do not open sessions with other survivors, their repositories reject records whose source is another survivor, and the rescuer advertises an empty inventory, so a survivor–rescuer session only *uploads* the survivor's own records (no rescuer time is spent sending records a survivor would discard; verified: `invalid_rejections` = 0). Survivors still sync with the rescuer through the same protocol, timers, session limits and radio model as in the mesh. This isolates the effect of survivor-to-survivor store-carry-forward while keeping everything else identical.

### 3.7 Clustering and probes
Every phone runs **all five strategies simultaneously**, each in its own `ClusterController` instance with its own heartbeats, so all strategies observe identical contacts in every run (common random numbers across strategies). Inputs per tick: battery band ⌊battery/10⌋, cellular signal unavailable, and for MOBIC the original received-power formulation: on each heartbeat from a neighbour, *M*_rel = 20·log₁₀(*d*_old/*d*_new) (free-space *P* ∝ *d*⁻²); the phone's mobility is E[*M*_rel²] over its current neighbours, scaled ×20 and capped at 1000 (the engine's metric is 1000 − mobility).

Battery is a model input only: initial uniform integer 30–100 %, linear drain 0.15 %/min for every phone regardless of role (so "head battery advantage" measures *which* phones a strategy selects, not energy consumed).

Probes: each survivor runs one `ProbeCoordinator` per strategy, configured with an endpoint; every probe immediately returns NETWORK_UNAVAILABLE. The uncoordinated reference is one probe per 60 s per phone = 60 probes per phone-hour.

### 3.8 Scripted cluster scenarios
12 phones, 30 min, no data traffic, identical script for all strategies: **STATIC** — 3 groups of 4, 300 m apart; **JOIN** — 4 phones at start, 2 more every 120 s until 12; **LEAVE** — 12 phones together, phones 0, 3, 6, 9 leave at 600, 780, 960, 1 140 s; **PARTITION** — two groups of 6 whose centres are 45 m apart (bridged by BLE/Wi-Fi), the second group moves 300 m away at 600 s and returns at 1 200 s.

## 4. Parameters (baseline and sensitivity levels)

| Parameter | Baseline | Sensitivity levels | Basis |
|---|---|---|---|
| Survivors *N* | 30 | 15, 60 | scenario assumption |
| Shelters *S* / min separation | 5 / 150 m | — | scenario assumption |
| Walker fraction *m* | 0.2 | 0, 0.1, 0.4 | scenario assumption |
| Walker speed / pause | 0.6–1.2 m/s / 120–300 s | — | walking in a flood zone (assumption) |
| BLE range | 40 m | 25, 60 | assumption (§3.4) |
| Wi-Fi Direct range | 80 m | 50, 120 | assumption |
| BLE throughput | 5 000 B/s | 2 500, 10 000 | derived from prototype GATT design (§3.4) |
| Wi-Fi throughput | 500 000 B/s | — | assumption, non-binding |
| Setup BLE / Wi-Fi | 4 s / 25 s | — | engine timeouts (10 s handshake, 20 s Wi-Fi connect) |
| Per-message overhead / framing | 80 ms (BLE), 10 ms (Wi-Fi) / 280 B | — | engine message format |
| Record interval / history | 60 s / 10 | — | engine configuration (spec §9) |
| Diffusion interval | U[120, 180] s | — | engine configuration |
| Session max / inactivity / cooldown | 20 s / 10 s / 30 s | — | engine configuration |
| Merkle crossover | 4 096 B | checklist-only variant | engine default (TEST_ONLY) |
| Storage cap *C* | 512 | 15, 64 (main variants) | G3 OPEN; 15 = current DEBUG default |
| SOS count / window | 6 / 5–50 min | — | scenario assumption |
| Rescuer arrival / speed / stop / shelters visited | 60 min / 2 m/s / 180 s / 2 of 5 | 5 of 5 (main variants) | scenario assumption |
| Heartbeat / stale / grace / settle / hold | 15 s / 60 s / 10 s / 5 s / 120 s | — | engine configuration |
| Strategy parameters | see [cluster-strategies.md](../cluster-strategies.md) | — | engine configuration |

## 5. Metrics (exact definitions)

Let *D* be the rescuer's departure time, *R* the set of records stored in the rescuer's repository by time *D* (by the engine's `STORED` outcome), *origin(x)* the creating survivor, *created(x)* the creation time.

| Metric | Definition |
|---|---|
| `coverage` | |{*origin(x)* : *x* ∈ *R*}| / *N* |
| `coverage_unvisited_shelters` | same, restricted to survivors whose home shelter the boat did not visit (home = initial shelter) |
| `coverage_fresh_30min` | fraction of all *N* survivors whose newest record in *R* satisfies *D* − *created* ≤ 30 min (unbiased: unreached survivors count as not fresh) |
| `rescuer_contacted_fraction` | survivors that had at least one confirmed link with the rescuer (descriptive, not a baseline) |
| `freshness_median_min`, `freshness_p90_min` | median / nearest-rank 90th percentile, over reached survivors, of *D* − *created*(newest record of that survivor in *R*) |
| `sos_attempted` | SOS creations attempted at origin with time ≤ *D* |
| `sos_stored` | of these, durably stored at the origin (may fail under the storage cap) |
| `sos_delivered` | of these, in *R* |
| `sos_delivered_via_relay` | delivered SOS whose message was received by the rescuer from a phone other than the origin (sender recorded at delivery) |
| `sos_delivery_ratio` | `sos_delivered` / `sos_attempted` |
| `sos_latency_after_arrival_median_min` | per run, median over delivered SOS of (rescuer store time − max(created, rescuer arrival)) |
| `sos_replication_at_rescuer_arrival` | at rescuer arrival, mean over stored SOS of (survivor phones holding it / *N*) |
| `sync_sessions` | sessions started (counted at initiators) |
| `sync_complete_fraction` | initiator sessions ending COMPLETE_* (both directions finished) / sessions |
| `sync_bytes_total` | Σ over initiator session reports of bytes sent + received (protocol message bytes, excluding the 280 B framing) |
| `records_stored_by_sync` | Σ over all session reports of records newly stored (`STORED`) |
| `sync_bytes_per_stored_record` | `sync_bytes_total` / `records_stored_by_sync` |
| `capacity_rejections` | inserts returning `CAPACITY` |
| `invalid_rejections` | records received by sync that the receiver's validator rejected (must be 0 in the direct-only baseline; fairness check) |
| `skipped_unretainable` | inventory entries skipped because the phone had already refused the same ID:hash as NOT_RETAINED/CONFLICT |
| `mean_heads` | mean over 1-min samples of the number of survivors in HEAD role |
| `mean_singleton_heads` | same, heads with zero members |
| `member_fraction` | survivor-samples in MEMBER role / all survivor-samples |
| `role_changes_per_node_hour` | Σ survivors' head-pointer changes / present survivor-hours |
| `head_battery_advantage` | mean battery of HEAD samples − mean battery of all samples (percentage points) |
| `probes_per_node_hour` | probes started by survivors / present survivor-hours (uncoordinated = 60) |
| `control_messages_per_node_hour` | heartbeat + coordination messages sent / present survivor-hours |

## 6. Experimental design

### 6.1 Main variants (flood scenario, seeds 1–10)
`MESH_HYBRID` (baseline), `MESH_CHECKLIST`, `DIRECT_ONLY`, `MESH_CAP64`, `MESH_CAP15`, `MESH_BLE_ONLY`, `MESH_ALL_SHELTERS`, `DIRECT_ONLY_ALL_SHELTERS`.

### 6.2 Sensitivity (seeds 1–5)
One factor at a time from the baseline, each level run for `MESH_HYBRID` and `DIRECT_ONLY`: BLE throughput {2 500, 10 000} B/s; BLE range {25, 60} m; Wi-Fi range {50, 120} m; walker fraction {0, 0.1, 0.4}; survivors {15, 60}. Interactions are not explored (threat T6).

### 6.3 Cluster scenarios (seeds 1–10)
STATIC, JOIN, LEAVE, PARTITION (§3.8), plus the clustering metrics of the 10 `MESH_HYBRID` flood runs.

### 6.4 Seeds and common random numbers
A seed fixes shelter positions, survivor placement, walker choice, walker trajectories, initial batteries, heartbeat phases, SOS times and owners, and all per-phone protocol RNG streams. Movement draws come from a stream that protocol behaviour never consumes, so **all protocol variants with the same seed see identical geography and trajectories** (verified, §8.1); paired tests therefore compare like with like. Variants that change *N* or *m* change the scenario itself and are compared only within their own level.

## 7. Statistical analysis

Implemented in `scripts/evaluation-stats.py` (Python standard library only); its numerical routines are checked at every run against published values (Student-t quantiles for df 4/9/29, χ² critical values, exact Wilcoxon table value for *n* = 10, a hand-computed Friedman statistic, a Holm example).

- **Descriptive:** mean, sample SD, two-sided 95 % confidence interval of the mean using Student's *t* with *n* − 1 df; median, min, max in `statistics.json`. In the Markdown tables, intervals of bounded metrics are clipped for display to the metric's range (fractions to [0, 1], counts to ≥ 0) because the symmetric *t* interval can exceed it when values sit at a bound; unclipped intervals are kept in `statistics.json`. Metrics identical across strategies by construction (control messages per phone-hour) are reported but not tested.
- **Planned paired comparisons H1–H12** (listed in `simulation-results.md` Table 2): difference treatment − baseline per seed; mean difference with 95 % *t* interval; **primary test** exact two-sided Wilcoxon signed-rank (zeros dropped, average ranks for ties, exact enumeration of the tied null distribution) with **Holm–Bonferroni** adjustment across H1–H12; paired *t*-test and Cohen's *d_z* reported for reference. With *n* = 10 the smallest attainable exact two-sided p is 2/1024 ≈ 0.002; when all paired differences are zero the test is reported as p = 1 (no difference observed).
- **Strategies:** Friedman test across the five strategies with seeds as blocks (average ranks, tie-corrected, χ² approximation with 4 df); for the flood scenario, pairwise exact Wilcoxon tests Holm-adjusted over the 10 pairs (`statistics.json`).
- **Sensitivity:** per level, means with 95 % CIs (*n* = 5) and the paired mesh − direct difference; no hypothesis tests (exploratory).
- Significance level α = 0.05 after adjustment. Effect sizes and intervals are emphasised over p-values; with 10 seeds, non-significant differences should be read as "not resolved", not "no effect".

## 8. Verification

### 8.1 Model verification tests (`SimulatorVerificationTest`, run on every build)
| Test | Property verified |
|---|---|
| `linkExistsExactlyWithinRangeAndConfirmsAfterSetupDelay` | link iff *d* ≤ range (39 m yes, 41 m no); unusable before setup delay, usable exactly at it; torn down when out of range |
| `wifiDirectOnlyBeyondBleRangeAndOneGroupPerPhone` | Wi-Fi Direct only beyond BLE range; one group per phone |
| `transferTimeFollowsTheStatedLinkModel` | first message delivery time equals the §3.4 formula |
| `moversRespectSpeedAndStaticSurvivorsNeverMove` | per-tick displacement ≤ 1.2 m for walkers, 0 for static survivors (10 simulated minutes, 20 phones) |
| `storeCarryForwardDeliversOriginSosThroughRelayWithExactSender` | hand-built line A–B–rescuer (A out of rescuer range): A's SOS delivered, sender recorded as B, coverage 1.0, contacted fraction 0.5 |
| `directOnlyBaselineNeverRelaysAndCannotReachTheFarOrigin` | same line with `relay=false`: SOS not delivered, coverage 0.5, every survivor stores only its own records, and no survivor downloads a record it must reject (also on a full 10-survivor scenario) |
| `metricsAreBoundedAndOrderedOnAFullScenario` | fractions in [0, 1]; relayed ≤ delivered ≤ stored ≤ attempted; attempted = stored + failures; fresh coverage ≤ coverage; node-hours = *N*·*T* |
| `protocolVariantsShareIdenticalGeographyAndMovementPerSeed` | common random numbers across relay/hybrid/cap/Wi-Fi/route variants |
| `mobicMobilitySampleMatchesHandComputedReceivedPowerRatio` | MOBIC mobility input equals the hand-computed value for a known 10 → 20 m move (725) and returns to 0 when movement stops |
| `medianAndPercentileHelpers` | median (even/odd), nearest-rank percentile |
| `SimulationSmokeTest` | bit-identical results for the same seed; mesh coverage ≥ direct-only on a small scenario; every strategy forms heads; probes ≤ uncoordinated rate |

Engine-level behaviour used by the simulator is covered by the engine's own unit tests (139 tests before this study; see `docs/evidence/phase-11-summary.json`), e.g. Merkle convergence and tamper rejection, retention and capacity, probe policy, strategy behaviour.

### 8.2 Validation status (what has NOT been validated)
- Radio parameters (range, setup, throughput) have **not** been calibrated against the prototype on phones. A calibration procedure is provided: [phone-calibration.md](phone-calibration.md) (computes effective BLE throughput and session statistics from the phones' `metrics/sync.csv`). Calibration run (2026-10-14; Redmi Note 12 Pro 5G + Nothing Phone (3a) Lite, 1 m, BLE, 16 completed sessions of 7–90 messages):
- **Agreement with the model:** the baseline link model predicts session durations with R² = 0.977 and no fitting; observed ÷ predicted had a median of 1.07 (0.90–1.40).
- **One-parameter fit:** holding o at 80 ms, r = 4 819 B/s.
- **Two-parameter fit:** gives an unphysical o < 0, so it is not interpreted.

An earlier pilot with uniform session sizes and simultaneous presses on both phones is discarded and disclosed in phone-calibration.md. Range, setup delay, longer BLE distances and Wi-Fi Direct remain unmeasured; for those, the parameters remain assumptions bounded by the sensitivity analysis.
- Movement and geography are synthetic.
- The rescuer-encounter verification and signature costs are not simulated (only their message size).

### 8.3 Defects found and fixed before the final run
| Found by | Defect | Effect on pilot data |
|---|---|---|
| Pilot run profiling | Engine: sync snapshot ranking O(n²) with repeated SHA-256 | Runtime only |
| Pilot run profiling | Engine: `records()` issued one SQL query per record | Runtime only |
| Pilot run metrics | Engine: phones re-downloaded unretainable old records every contact (~7 300 per run) | Inflated sync cost; fixed in engine |
| Review for this document | Simulator: "direct-only" was an inferred upper bound, not a protocol run | Replaced by a real baseline (§3.6) |
| Review | Simulator: relay attribution inferred from link timing | Replaced by recorded sender |
| Review | Simulator: upper-median for even lists; SOS attempts and deliveries used different time windows | Corrected (§5) |
| Review | Simulator: per-phone-hour rates divided by all phones × full duration (wrong in JOIN/LEAVE) | Presence-based node-hours |
| Writing verification tests | Simulator: walkers could move up to ~2.2 m in a tick on arrival; a second 2–5 min pause occurred after each pause | Movement corrected to the documented model |
| Inspection of the first complete 10-seed run | Direct-only baseline: survivors spent rescuer session time downloading other survivors' records from the rescuer and discarding them (rescuer linked to 44 % of survivors but collected from 18 %), which handicapped the baseline | Rescuer advertises nothing in the baseline (§3.6); fairness metric and test added; **that entire run (230 runs) was discarded and the experiment rerun with the corrected code**; only the rerun is reported |
| Line-by-line re-audit during the corrected rerun | MOBIC input: each heartbeat round carries five simultaneous strategy heartbeats, and every one updated the received-power history, so samples 2–5 overwrote the real sample with 0; MOBIC effectively ran with zero mobility (other strategies and all data metrics unaffected) | One sample per round (strategy 0's heartbeat); new test `mobicMobilitySampleMatchesHandComputedReceivedPowerRatio` (expects 725 for a 10 → 20 m move; **mutation check: with the defect reintroduced the test fails with 0**); that run was stopped at 105/230 and discarded |
| Same re-audit | When a survivor's SOS fell in the same second as its routine record, the routine record of that minute was skipped (the phone creates both) | Both records are created |

## 9. Threats to validity

**Internal validity.**
- *T1 Simulator fidelity.* The link model omits interference, contention among nearby links, BLE scan/advertise duty cycling, OS background restrictions, and variable connection intervals; real phones may be slower or less reliable.
- *T2 Abstracted security.* Handshake, encryption and signature CPU costs are not simulated; only their bytes are.
- *T1b Rescuer bottlenecks.* The rescuer has the engine's limits: at most 8 BLE links and one bulk sync session at a time (20 s maximum). With 60 survivors the rescuer was directly linked to only 8 phones, and in large populations delivery is limited by session time (SOS are prioritised, then each survivor's newest record). These are properties of the engine design under test, not of the model, but they make results depend on the rescuer's stop duration.
- *T3 Out-of-band control.* Heartbeat/coordination messages do not consume data-channel time (needed because five strategies run concurrently; a real phone runs one). Their volume is reported separately (1 798 messages per phone-hour per strategy in the flood scenario, up to 3 325 in LEAVE; 2 per link per 15 s).
- *T4 Implementation correctness.* Mitigated by §8.1 tests, the engine's unit tests, determinism, and dependency-free statistics with self-tests.

**External validity.**
- *T5 Scenario.* One synthetic flood geometry family (5 shelters, 30 people, one boat). Results may not transfer to dense urban debris, large camps, or multiple rescuers.
- *T6 One-factor sensitivity.* Interactions between factors (e.g. low BLE throughput *and* no walkers) are not explored.
- *T7 Human behaviour.* Phones are assumed always on, carried, and running the service; battery depletion never stops a phone.

**Construct validity.**
- *T8 Coverage* counts a survivor as reached if *any* of their records arrived, regardless of age; `coverage_fresh_30min` and freshness percentiles are reported to address this. Coverage is not "rescued".
- *T9 Battery* is a selection input, not a measured energy model; "head battery advantage" measures selection, not lifetime.
- *T10 Probe savings* assume the internet is absent throughout.

**Conclusion validity.**
- *T11 Sample size.* 10 seeds (5 for sensitivity); exact Wilcoxon p-values have a floor of 0.002; confidence intervals are reported for every mean.
- *T12 Multiplicity.* Holm correction across H1–H12; strategy pairwise tests Holm-corrected within each metric; sensitivity is exploratory.

## 10. Reproducibility and data availability

```powershell
. .\scripts\env.ps1
# 1. Engine + simulator verification (fast)
.\gradlew.bat --no-daemon :engine:testDebugUnitTest
# 2. Full experiment (writes raw CSVs + run-manifest.json; ~1 h with 6 threads on a Ryzen 5 5600H)
.\gradlew.bat --no-daemon :engine:testDebugUnitTest --tests org.mrbean.engine.sim.SimulationReportTest -Pmrbean.sim.out=F:/projects/capstone/mrbean/mesh_engine/docs/evaluation -Pmrbean.sim.threads=6 --rerun
# 3. Statistics (self-test runs first) and figures
python scripts\evaluation-stats.py
python scripts\evaluation-charts.py
```

Toolchain: JDK 17 (Azul Zulu 17.0.20.1), Gradle 8.11.1, AGP 8.9.2, JUnit 4.13.2, sqlite-jdbc 3.46.1.0, Python ≥ 3.8 (standard library only). Determinism: identical seeds and sources give bit-identical per-run results irrespective of thread count (each run is independent; verified by `SimulationSmokeTest`). `run-manifest.json` records JVM, OS, processor count, git HEAD, timing, record sizes and SHA-256 of every engine and simulator source file plus a combined hash; commit the working tree and rerun to bind results to a commit ID.

## 11. References

Verify bibliographic details against the publishers' records before submission.

1. S. Basagni, "Distributed and mobility-adaptive clustering for multimedia support in multi-hop wireless networks," *Proc. IEEE VTC 1999-Fall*, 1999. (G-DMAC)
2. P. Basu, N. Khan, T. D. C. Little, "A mobility based metric for clustering in mobile ad hoc networks," *Proc. IEEE ICDCS Workshops*, 2001. (MOBIC)
3. M. Gerla, T. J. Kwon, G. Pei, "On-demand routing in large ad hoc wireless networks with passive clustering," *Proc. IEEE WCNC*, 2000. (Passive clustering)
4. O. Younis, S. Fahmy, "HEED: a hybrid, energy-efficient, distributed clustering approach for ad hoc sensor networks," *IEEE Trans. Mobile Computing*, 3(4), 2004.
5. G. DeCandia et al., "Dynamo: Amazon's highly available key-value store," *Proc. ACM SOSP*, 2007. (Merkle anti-entropy)
6. S. Burleigh, K. Fall, E. Birrane, "Bundle Protocol Version 7," RFC 9171, 2022. (store-carry-forward)
7. A. Vahdat, D. Becker, "Epidemic routing for partially-connected ad hoc networks," Duke University Tech. Rep. CS-200006, 2000.
8. D. B. Johnson, D. A. Maltz, "Dynamic source routing in ad hoc wireless networks," in *Mobile Computing*, Kluwer, 1996. (random waypoint)
9. T. Camp, J. Boleng, V. Davies, "A survey of mobility models for ad hoc network research," *Wireless Communications and Mobile Computing*, 2(5), 2002.
10. F. Wilcoxon, "Individual comparisons by ranking methods," *Biometrics Bulletin*, 1(6), 1945.
11. M. Friedman, "The use of ranks to avoid the assumption of normality implicit in the analysis of variance," *JASA*, 32(200), 1937.
12. S. Holm, "A simple sequentially rejective multiple test procedure," *Scandinavian Journal of Statistics*, 6(2), 1979.
13. W. H. Press et al., *Numerical Recipes*, 3rd ed., Cambridge University Press, 2007. (incomplete beta/gamma)
14. Android Developers, "Bluetooth GATT transfer," "Wi-Fi Direct," "Foreground service types" (accessed 2026-10). Links in `docs/references/MRBEAN_Base_Architecture_Specification.md` §11.
