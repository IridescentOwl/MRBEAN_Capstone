# Evaluating MRBEAN: an offline, store-carry-forward Android mesh for collecting survivor data after cellular collapse

*Simulation study of engine build `0.11.0-merkle-delivery-strategies-lab`. Companion files in this folder: detailed specification [methodology.md](methodology.md); generated tables [simulation-results.md](simulation-results.md); machine-readable statistics `statistics.json`; raw per-run data `raw-flood-runs.csv`, `raw-strategy-runs.csv`; provenance `run-manifest.json`; figures `fig-*.svg`; phone calibration procedure [phone-calibration.md](phone-calibration.md).*

> **Nature of the evidence.** Every number in this document comes from a discrete-event simulation that executes the engine's real protocol, storage and clustering code over a *modelled* disaster area, *modelled* radios and *modelled* human movement. The results characterise the design under the stated assumptions (§3.9). They are not field measurements, battery measurements or rescue outcomes. The radio model has not yet been calibrated against phones (§7).

---

## Abstract

When hurricanes or floods disable cellular networks, rescuers lose the ability to learn who needs help and where. MRBEAN is an Android engine in which survivors' phones record their own encrypted status every minute, exchange encrypted copies with any phone they meet over Bluetooth Low Energy (BLE) or Wi-Fi Direct, and hand everything they carry to a verified rescuer phone that comes within range. We evaluate the engine in a simulated 800 m × 800 m flood area with 30 survivors in five shelters and one rescue boat that can reach only two shelters. The simulation runs the engine's actual synchronisation, retention, clustering and probe code; radios, movement and geography are modelled. Over 10 paired random scenarios, store-carry-forward raised the share of survivors whose data reached the rescuer from 40.3 % (direct collection only) to 99.0 % (mean difference +58.7 percentage points, 95 % CI [52.2, 65.1], exact Wilcoxon p_Holm = 0.023) and raised SOS delivery from 38.3 % to 93.3 %, almost entirely through relays. The benefit came with older data: the share of survivors with a record no older than 30 minutes did not differ significantly (44.7 % vs 40.3 %, p_Holm = 0.60). The benefit depends on people moving between shelters (with no walkers it fell to +4.7 points, CI [−0.1, 9.4]) and on the per-phone storage cap: the engine's current default of 15 records cut coverage to 48.0 % and prevented most survivors from even storing their own SOS. In this high-churn workload, checklist-only reconciliation delivered 56 % more records and fresher data than hybrid checklist/Merkle reconciliation at 18 % more bytes. Among five cluster-formation strategies used to coordinate offline internet probing, all cut probing by 58–64 % relative to every phone probing every minute; energy-weighted strategies (custom score, G-DMAC) placed the coordinator role on phones with 11–15 points more battery, while MOBIC changed roles most often.

## 1. Introduction

### 1.1 Problem
After a large disaster the cellular network is often the first infrastructure to fail and the last to be restored. People sheltering on roofs, in schools or on high ground still carry smartphones, but those phones cannot report anything. Rescue teams reach areas one at a time, often by boat, and cannot visit every street. The question this work addresses is: *can survivors' own phones, with no infrastructure at all, collect and carry survivor information so that a rescuer who reaches any one group learns about many other groups too?*

### 1.2 Approach in one paragraph
MRBEAN (the engine evaluated here) treats every phone as a small, private, encrypted database. Each phone writes one record per minute about itself (battery, last known location and how old that location is) and, if the person presses SOS, an emergency record. Records are signed by the phone and encrypted so that only an authorised rescuer key can read them; ordinary phones carry them without being able to read them. Whenever two phones are in radio range they reconcile their stores, so records spread through the population by people moving (store-carry-forward, as in delay-tolerant networking [6, 7]). A verified rescuer phone receives whatever the phones it meets are carrying. Phones also elect cluster heads that take responsibility for periodically checking whether the internet has returned, so that not every phone wastes battery checking.

### 1.3 Research questions
| ID | Question |
|---|---|
| RQ1 | Does survivor-to-survivor store-carry-forward increase how many survivors' data and SOS reach a rescuer, compared with a rescuer collecting only from phones it meets directly? |
| RQ2 | How does the per-phone storage cap (an open design decision, "G3") affect delivery? |
| RQ3 | How much does the second radio (Wi-Fi Direct) contribute? |
| RQ4 | In a disaster-like workload, what does hybrid checklist/Merkle reconciliation cost and gain compared with checklist-only? |
| RQ5 | How do five cluster-formation strategies compare as coordinators of offline internet probing? |
| RQ6 | How sensitive are the RQ1 conclusions to the assumed radio, mobility and population parameters? |

### 1.4 Contributions of this evaluation
1. A simulation harness that executes the engine's real protocol code (not a re-implementation) against modelled radios and movement, with model-verification tests.
2. A fair direct-collection baseline that differs from the mesh *only* in survivor-to-survivor relaying.
3. Paired, multi-seed experiments with confidence intervals, exact non-parametric tests and multiple-comparison control, plus a one-factor sensitivity analysis.
4. Design findings that feed open engine decisions (storage cap, reconciliation mode, cluster strategy).

## 2. System under evaluation

The full as-built description (formats, parameters, deviations from the original specification, verification status) is [implemented_architecture.md](../implemented_architecture.md); the table below summarises the parts relevant to this evaluation.

| Component | What it does | Evaluated as |
|---|---|---|
| Records and retention (`RecordRepository`) | Signed, encrypted envelopes; keeps the newest 10 routine records per source phone; SOS records are protected; a global record cap; never silently deletes protected data | **Real code** on SQLite |
| Reconciliation (`ChecklistSync`, `MerkleTree`) | When two phones meet: exchange inventories (full list of record IDs + hashes — "checklist" — or a hash tree — "Merkle" — chosen per session by inventory size, crossover 4 096 bytes), request missing records one by one, store them transactionally, acknowledge durably; SOS first; one session per phone at a time; 20 s maximum per session; skip records already found unretainable | **Real code**, byte-exact messages |
| Diffusion timer (`DiffusionScheduler`) | Each phone starts a session with a rotating neighbour every uniformly random 120–180 s; immediate ("urgent") sessions on new contact and on new SOS | **Real code** |
| Clustering (`ClusterController` + 5 strategies) | One-hop clusters over direct neighbours; 15 s heartbeats; head = coordinator of internet probes | **Real code** |
| Probe coordination (`ProbeCoordinator`) | Head probes every 60 s; other phones stop after 10 failures while a head covers them | **Real code** (internet always down) |
| Radios, encryption, handshakes | BLE GATT and Wi-Fi Direct transports; RSA-2048 signatures; AES-256-GCM | **Modelled** (§3.3); record sizes taken from the real crypto |

## 3. Evaluation method

### 3.1 Why simulation, and what is real
A phone experiment with 30+ phones, a boat and repeatable movement is beyond this project's resources, and a single field run could not separate the effect of the mesh from the luck of where people stood. Simulation lets every variant be compared on *identical* geography and movement. To keep the results tied to the software that actually ships, the simulator calls the engine's own classes for everything except the physical world: storage (on SQLite, the same SQL as Android), reconciliation messages, timers, clustering and probe logic run unmodified. The simulator itself lives only in the host test source set and never enters the app.

### 3.2 Scenario
- **Area:** 800 m × 800 m. **Shelters:** 5, placed uniformly at random with at least 150 m between any two (so neighbouring shelters are out of radio range of each other).
- **Survivors:** 30, six per shelter, scattered within ±12 m of the shelter centre.
- **Movement:** each survivor independently is a *walker* with probability 0.2 (otherwise stays put). Walkers repeatedly walk to a randomly chosen shelter at 0.6–1.2 m/s and pause 2–5 minutes there (random-waypoint between shelters [8, 9]).
- **Rescuer:** one verified rescuer phone on a boat appears at minute 60 at a corner, travels at 2 m/s, stops 3 minutes at the **2 nearest shelters** (main case; a variant visits all 5), then leaves. Results are measured when it leaves: on average 16.8 minutes after arriving in the main case (range 15.8–17.6) and 34.1 minutes when it visits all five shelters.
- **Duration:** 150 minutes.
- **Traffic:** every survivor writes one routine record per minute. Six randomly chosen survivors each raise one SOS at a random minute between 5 and 50.

### 3.3 Radio and link model
- **Connectivity** is decided every second from distance alone (unit disc): BLE if within 40 m (at most 8 BLE links per phone, the engine's limit); otherwise Wi-Fi Direct if within 80 m and neither phone is already in a Wi-Fi Direct group (the engine's one-group baseline).
- **Setup delay:** a link becomes usable 4 s (BLE) or 25 s (Wi-Fi Direct) after phones come in range; it breaks as soon as they move out of range, losing messages in flight.
- **Transfer time:** each link is one shared channel. A message of *b* bytes takes *o* + (*b* + 280)/*r* seconds, where 280 bytes is the signed-session framing (mostly a 256-byte signature), *o* is per-message overhead (BLE 80 ms, Wi-Fi 10 ms) and *r* is throughput (BLE 5 000 B/s, Wi-Fi 500 000 B/s).
- **Control messages** (cluster heartbeats and probe-coordination status) arrive after 100 ms and do not use the data channel, because the simulator runs all five strategies at once whereas a phone runs one (threat T3).

### 3.4 Record sizes
Sizes were measured by encrypting realistic content with the engine's real lab cryptography: a routine record is **1 787 bytes**, an SOS record **3 262 bytes** (observation only, since 2026-10-25; 3 417 bytes with the earlier 128-character help text). Simulated records are padded to exactly these sizes. Signature checking is not executed inside the simulation (it is covered by the engine's unit tests).

### 3.5 Compared configurations
| Name | What differs from the baseline |
|---|---|
| `MESH_HYBRID` (baseline) | Full engine: relaying on, hybrid reconciliation, cap 512 records, both radios, boat visits 2/5 shelters |
| `DIRECT_ONLY` | **No survivor-to-survivor relaying.** Survivors never sync with each other and never store others' records; the rescuer collects only from phones it meets. Same radios, timers, session limits, rescuer route. The rescuer advertises nothing, so its limited session time is spent only on uploads (verified: zero wasted downloads) |
| `MESH_CHECKLIST` | Merkle disabled (checklist inventory always) |
| `MESH_CAP64`, `MESH_CAP15` | Storage cap 64 / 15 records per phone (15 is the engine's current DEBUG default) |
| `MESH_BLE_ONLY` | Wi-Fi Direct disabled |
| `MESH_ALL_SHELTERS`, `DIRECT_ONLY_ALL_SHELTERS` | Boat stops at all 5 shelters |

### 3.6 Sensitivity analysis
Starting from the baseline, one factor at a time, with both the mesh and the direct-only baseline: BLE throughput 2 500 / 10 000 B/s; BLE range 25 / 60 m; Wi-Fi range 50 / 120 m; walker fraction 0 / 0.1 / 0.4; survivors 15 / 60.

### 3.7 Cluster-strategy comparison
Every phone runs all five strategies at the same time (each with its own heartbeats), so all strategies see exactly the same contacts. Strategies: custom weighted score (battery 60 / signal 25 / stability 15; signal unavailable), G-DMAC [1] (weight hysteresis h = 50, k = 1), MOBIC [2] (lowest relative mobility; mobility from received-power ratios between successive heartbeats, Cluster Contention Interval 30 s), passive clustering [3] (first declaration wins; lowest ID resolves conflicts after 30 s), and HEED-inspired [4] (battery-weighted head probability doubling each round; join the least-loaded head). Besides the flood, four scripted 12-phone, 30-minute scenarios are used: STATIC (three groups), JOIN (phones arrive two at a time), LEAVE (four phones leave), PARTITION (a group splits off and returns). Battery is a selection input only (start 30–100 %, drain 0.15 %/min for every phone regardless of role).

### 3.8 Metrics
Measured when the rescuer departs (*D*). *Coverage*: fraction of the 30 survivors with at least one record stored on the rescuer phone. *Coverage of unvisited shelters*: same, restricted to survivors whose home shelter the boat did not visit. *Fresh coverage*: fraction of all survivors whose newest record on the rescuer phone is ≤ 30 min old (survivors not reached count as not fresh). *Freshness*: median age, over reached survivors, of their newest record on the rescuer phone. *SOS delivery ratio*: SOS delivered / SOS attempted (attempts counted even if the phone could not store them). *Via relay*: delivered SOS that the rescuer received from a phone other than the originating phone (the actual sender is recorded). *SOS latency after arrival*: time from rescuer arrival (or SOS creation, if later) to the SOS being stored on the rescuer phone. *Sync cost*: total protocol bytes and records newly stored by reconciliation, all phones. *Strategy metrics*: mean number of heads, singleton heads (no members), head-pointer changes per phone-hour, battery of heads minus population average, probes per phone-hour (uncoordinated reference: 60). Exact definitions: [methodology.md §5](methodology.md).

### 3.9 Assumptions (complete list)
| ID | Assumption | Why this value | How its influence is examined |
|---|---|---|---|
| A1 | Unit-disc radio: link iff distance ≤ 40 m (BLE) / 80 m (Wi-Fi Direct); no walls, water, bodies or interference | Conservative ranges for handheld phones among debris | Ranges varied 25–60 m / 50–120 m (§4.6) |
| A2 | BLE effective throughput 5 000 B/s and 80 ms per message | Derived from the prototype's design: writes with response plus polled reads, MTU 185 (173 payload bytes per fragment), typical 15–45 ms connection intervals ⇒ roughly 4–12 KB/s | Varied 2 500–10 000 B/s. **Phone check (§4.5):** 16 real BLE sessions took a median 1.07× the modelled time (R² = 0.977 with no fitting); with o = 80 ms the fitted r = 4 819 B/s, inside the varied range |
| A3 | Wi-Fi Direct 500 000 B/s, 10 ms; one group per phone | Sockets far faster than record batches; group limit is the engine baseline | Not binding; setup delay dominates |
| A4 | Link setup 4 s (BLE) / 25 s (Wi-Fi Direct) | Engine timeouts (10 s handshake, 20 s Wi-Fi connect) and discovery windows | Fixed |
| A5 | Control messages use no data-channel time | Five strategies run at once in simulation; a phone runs one | Volume reported separately (§4.7) |
| A6 | 30 survivors in 5 shelters ≥ 150 m apart, 6 per shelter | Plausible neighbourhood-scale flood | Survivors varied 15 / 60 |
| A7 | 20 % of survivors walk between shelters at 0.6–1.2 m/s, pausing 2–5 min | People fetching water, searching for family | Varied 0 / 10 / 40 % |
| A8 | Phones always on, carried, running the engine; battery never runs out | Upper bound on participation | Not varied (threat T7) |
| A9 | One rescuer, arrives at minute 60, 2 m/s, 3-minute stops at 2 of 5 shelters | A boat cannot reach every street | All-shelters variant |
| A10 | One routine record per survivor per minute; 6 SOS between minutes 5 and 50 | Engine's observation interval; occasional emergencies | Fixed |
| A11 | Record sizes 1 787 / 3 262 bytes (SOS was 3 417 before 2026-10-25) | Measured from real crypto | Fixed |
| A12 | Engine limits as shipped: 8 BLE links, one sync session at a time, 20 s per session, 10 s inactivity, 30 s cooldown, 120–180 s diffusion, cap 512 | Properties of the design under test | Cap varied (15 / 64 / 512) |
| A13 | Battery: uniform 30–100 % start, linear 0.15 %/min drain for all phones | Only used to see *which* phones become heads | Not a consumption model (threat T9) |
| A14 | No internet for the whole run | Worst-case disaster | Probe savings are conditional on this |

### 3.10 Experimental design and statistics
- **Replication and pairing.** Each main configuration was run with seeds 1–10; sensitivity cells with seeds 1–5; scripted cluster scenarios with seeds 1–10. A seed fixes the shelters, placements, who walks and where, batteries, SOS times and every random stream. Movement uses a random stream that protocol behaviour never touches, so **all protocol variants with the same seed see identical geography and movement** (verified by a test). Comparisons are therefore *paired by seed*.
- **Descriptive statistics.** Mean with a two-sided 95 % confidence interval (Student *t*, *n* − 1 degrees of freedom). Displayed intervals of fractions are clipped to [0, 1].
- **Planned comparisons H1–H12** (fixed before the final run): per-seed differences; primary test exact two-sided Wilcoxon signed-rank [10]; Holm–Bonferroni correction across all twelve [12]; paired *t*-test and Cohen's *d_z* for reference. With 10 seeds the smallest possible exact two-sided p is 0.002, which becomes 0.023 after Holm correction across 12 tests; this is why many results share p_Holm = 0.023.
- **Strategies.** Friedman test across the five strategies with seeds as blocks [11]; pairwise exact Wilcoxon tests, Holm-corrected over the 10 pairs, in `statistics.json`.
- **Sensitivity.** Exploratory: means and paired-difference intervals, no hypothesis tests.
- **Software.** Statistics are computed by a dependency-free Python script whose numerical routines are checked against published table values (Student *t*, χ², exact Wilcoxon, Friedman, Holm) before every analysis.

### 3.11 Verification of the simulator
Ten automated verification tests (plus two smoke tests) check the model against hand-computed expectations: links appear exactly at 40 m and become usable exactly after the setup delay; Wi-Fi Direct obeys the one-group rule; message delivery time equals the formula of §3.3; walkers never exceed their speed and static survivors never move; on a hand-built line A — B — rescuer (A out of the rescuer's range) A's SOS reaches the rescuer through B and is attributed to B; the direct-only baseline never relays, cannot reach A, and wastes no transfers; all fractions stay in [0, 1] and delivered ≤ stored ≤ attempted; protocol variants share identical trajectories; MOBIC's mobility input equals the hand-computed value for a known movement; runs are bit-for-bit reproducible. The engine's own unit tests cover the protocol code the simulator calls (Merkle convergence and tamper rejection, retention and capacity, probe policy, strategy behaviour, and more).

**Defects found and fixed before the reported run** (full log in [methodology.md §8.3](methodology.md)): an inferred rather than simulated direct-only baseline; an unfair baseline that wasted rescuer time on downloads (that complete 230-run experiment was discarded); a MOBIC input that was overwritten to zero by simultaneous heartbeats (caught on re-audit, confirmed by a test that fails when the defect is reintroduced; that run was discarded); a walker speed overshoot and double pause; inconsistent SOS counting windows; an upper-median; wrong per-phone-hour denominators; two engine performance defects and repeated re-download of unretainable records. Only the final run, produced after all fixes, is reported.

## 4. Results

All values: mean [95 % CI] over 10 seeds unless stated; "pp" = percentage points. Full tables: [simulation-results.md](simulation-results.md).

### 4.1 RQ1 — The mesh reaches survivors the rescuer never meets

![Mesh vs direct-only collection](fig-coverage.svg)

| Metric (boat visits 2 of 5 shelters) | Mesh | Direct only | Difference | p_Holm |
|---|---|---|---|---|
| Survivors reached | 99.0 % [96.7, 100] | 40.3 % [34.9, 45.8] | **+58.7 pp [52.2, 65.1]** (H1, d_z = 6.5) | 0.023 |
| Survivors reached in unvisited shelters | 98.3 % [94.6, 100] | 12.8 % [7.1, 18.4] | **+85.6 pp [79.0, 92.1]** (H3) | 0.023 |
| SOS delivered / attempted | 93.3 % [85.0, 100] | 38.3 % [24.5, 52.2] | **+55.0 pp [37.2, 72.8]** (H2) | 0.023 |
| Survivors with data ≤ 30 min old | 44.7 % [35.7, 53.6] | 40.3 % [34.9, 45.8] | +4.3 pp [−2.6, 11.3] (H4) | 0.60 (n.s.) |
| Median age of newest record per reached survivor | 31.4 min [26.6, 36.2] | 8.1 min [7.0, 9.3] | — | — |
| SOS latency after boat arrival (median of runs) | 4.0 min [2.6, 5.4] | 8.2 min [6.6, 9.8] | — | — |

- The rescuer was in direct radio contact with 43.7 % of survivors; direct collection obtained data from 40.3 %, i.e. almost everyone it met. The mesh added nearly everyone else.
- Of the 5.6 SOS delivered per run on average, 5.3 came **from a phone other than the one that raised them**. When the boat arrived, each SOS was already on 69.1 % [58.5, 79.6] of survivors' phones.
- **The gain is in reach, not freshness.** Data that arrives by relay was carried for a while, so the newest record per survivor was typically about half an hour old, against about 8 minutes for the people the rescuer met directly. Measured as "survivors with a record ≤ 30 minutes old", the mesh was not significantly better.

![Survivors reached vs rescuer route](fig-route.svg)

When the boat can reach all five shelters, direct collection already reaches 88.7 % [82.8, 94.5]; the mesh still reaches 100 % (+11.3 pp [5.5, 17.2], H5, p_Holm = 0.023) and delivers every SOS (100 % vs 88.3 %). In that case direct collection gives *fresher* data (82.0 % of survivors with ≤ 30-min data vs 50.7 % with the mesh), because the rescuer spends its limited session time on relayed backlog as well as on fresh local records.

### 4.2 RQ2 — The storage cap decides whether emergencies survive

![Storage cap](fig-storage-cap.svg)

| Cap (records per phone) | Survivors reached | SOS delivered / attempted | SOS stored at origin (of 6) | Capacity rejections per run |
|---|---|---|---|---|
| 15 (current DEBUG default) | 48.0 % [46.3, 49.7] | 10.0 % [1.7, 18.3] | 1.8 [1.0, 2.6] | 5 429 |
| 64 | 99.3 % [97.8, 100] | 95.0 % [87.0, 100] | 6.0 | 0 |
| 512 (baseline) | 99.0 % [96.7, 100] | 93.3 % [85.0, 100] | 6.0 | 0 |

With 15 records, phones fill up with other survivors' latest records (which retention protects), so most survivors cannot store **their own** SOS: coverage falls by 51.0 pp [47.8, 54.2] and SOS delivery by 83.3 pp [68.5, 98.2] (H6, H7, both p_Holm = 0.023). Between 64 and 512 no difference was detectable (+0.3 pp [−0.4, 1.1], H8, p = 1.0), but 64 records would be exhausted by ~60 survivors in range. At ≤ 3.4 KB per record, 512 records need under 2 MB.

### 4.3 RQ3 — Wi-Fi Direct bridges shelters

Disabling Wi-Fi Direct cut coverage from 99.0 % to 59.0 % [44.5, 73.5] (−40.0 pp [−54.0, −26.0], H9, p_Holm = 0.023) and fresh coverage to 12.7 %, with a median data age of 46.4 min. With shelters ≥ 150 m apart, BLE alone relies entirely on walkers; Wi-Fi Direct's longer range lets walkers in transit hand data over sooner.

### 4.4 RQ4 — Checklist vs hybrid checklist/Merkle reconciliation

| Metric (all phones, per run) | Hybrid (default) | Checklist only | Difference (H) |
|---|---|---|---|
| Total sync bytes | 105.6 MB [84.8, 126.4] | 124.9 MB [102.4, 147.4] | +19.3 MB [17.2, 21.3] (+18 %), H10 |
| Records newly stored by sync | 22 056 [16 917, 27 194] | 34 399 [28 600, 40 198] | +12 343 [11 542, 13 145] (+56 %), H11 |
| Median age of newest record at rescuer | 31.4 min | 20.1 min | −11.3 min [−14.2, −8.3], H12 |
| Survivors with data ≤ 30 min old | 44.7 % | 77.3 % | descriptive |
| Bytes per newly stored record | 4 876 | 3 617 | descriptive |

All three differences are significant (p_Holm = 0.023). In this workload every phone gains a new record every minute, so two neighbours' stores are rarely nearly equal. Merkle comparison then needs many small round trips (each carrying 80 ms and 280 bytes of overhead on BLE) before records start to move, and the 20-second session cap ends the session sooner; only 12 % of sessions completed both directions. Merkle's advantage — confirming equal stores with one exchange — is real (shown by the engine's unit tests) but rarely applies here. **Hybrid mode with the 4 096-byte crossover is the wrong default for this scenario; checklist-only was better on every delivery metric at a modest byte cost.**

### 4.5 RQ6 — Sensitivity of the main result

![Sensitivity](fig-sensitivity.svg)

Coverage gain of the mesh over direct collection (mean [95 % CI], 5 paired seeds per level; baseline seeds 1–5: +60.7 pp):

| Factor | Levels → gain (pp) |
|---|---|
| BLE throughput | 2 500 B/s: +60.7 [48.8, 72.5]; 10 000 B/s: +59.3 [45.8, 72.9] |
| BLE range | 25 m: +62.7 [51.6, 73.8]; 60 m: +56.7 [42.6, 70.7] |
| Wi-Fi Direct range | 50 m: +42.7 [16.3, 69.1]; 120 m: +56.0 [38.1, 73.9] |
| Walkers | 0 %: **+4.7 [−0.1, 9.4]**; 10 %: +58.7 [52.4, 64.9]; 40 %: +58.7 [51.7, 65.6] |
| Survivors | 15: +58.7 [51.7, 65.6]; 60: +67.0 [28.9, 100] |

- The main result is **insensitive to the uncertain radio parameters**: BLE throughput (×4 range) and BLE range barely change the gain. Throughput does change freshness (fresh coverage 26.7 % at 2 500 B/s vs 56.7 % at 10 000 B/s).
- The result **depends on movement**. With nobody walking between shelters the shelters are isolated islands (150 m apart, beyond the 80 m Wi-Fi range) and the mesh can only help within the visited shelters. Even 10 % walkers restores the full benefit.
- Shorter Wi-Fi range (50 m) reduces and destabilises the gain.
- **Phone check of the BLE assumption** ([phone-calibration.md](phone-calibration.md)).
  - *Setup:* 16 completed BLE sync sessions were logged between a Redmi Note 12 Pro 5G and a Nothing Phone (3a) Lite at 1 m on 2026-10-14. Sizes ranged from 7 to 90 messages and from 0.4 to 34 KB.
  - *Agreement:* the simulator's baseline link model, applied to each session's logged messages and bytes without any fitting, predicted the real durations with R² = 0.977. Observed ÷ predicted had a median of 1.07 (range 0.90–1.40): checklist sessions 1.21, Merkle sessions 0.99.
  - *Fitted throughput:* holding the per-message overhead at the model's 80 ms, the fitted effective throughput is 4 819 B/s, within 4 % of the baseline and inside the range above.
  - *Free two-parameter fit:* it gave a physically impossible negative overhead, so throughput and overhead are not interpreted separately. Only the total-duration agreement is claimed.
  - *Session limit:* 4 of 11 Merkle sessions on stores of 55–88 records reached the 20 s session limit and finished on the next contact. The simulator models this with the same engine code.
  - *Scope:* one pair, one distance, BLE only. This supports the link model at short range; it does not calibrate range, setup delay or Wi-Fi Direct.
- With 60 survivors the gain persists on average but varies widely between seeds (one seed reached only 30 %): the rescuer can hold at most 8 BLE links and one 20-second session at a time, so in large crowds its 3-minute stops limit how much it can download. SOS are prioritised and still arrived (96.7 %).

### 4.6 RQ5 — Cluster strategies as offline probe coordinators

![Probes per phone-hour](fig-probes.svg)
![Head battery advantage](fig-head-battery.svg)
![Role changes](fig-role-churn.svg)

Flood scenario (10 seeds; Friedman p < 0.001 for every metric except control messages, which are identical by design):

| Strategy | Heads (of 30) | Singleton heads | Role changes / phone-hour | Head battery − average (pp) | Probes / phone-hour | Probe reduction vs 60 |
|---|---|---|---|---|---|---|
| Custom weighted | 9.16 | 3.30 | 4.34 | **+11.2** | 22.6 | 62 % |
| G-DMAC | 10.39 | 4.64 | 4.68 | **+15.4** | 25.5 | 58 % |
| MOBIC | 9.57 | 4.21 | **7.22** | +1.7 | 25.2 | 58 % |
| Passive clustering | 8.82 | 3.40 | 5.03 | +1.4 | 22.4 | 63 % |
| HEED-inspired | **8.36** | **2.91** | **3.96** | +6.8 | **21.4** | **64 %** |

- **All strategies cut offline probing by 58–64 %** relative to every phone probing every minute (the probe coordination design itself is what saves battery).
- **HEED-inspired** formed the fewest heads and singletons, changed roles least, and probed least (fewer probes than every other strategy, pairwise p_Holm ≤ 0.039).
- **G-DMAC and custom weighted** put the coordinator role on clearly fuller phones (G-DMAC higher than every other strategy, pairwise p_Holm = 0.020); in the scripted scenarios heads averaged +13 to +25 pp above average battery, versus about 0 for MOBIC, passive and HEED. G-DMAC's hysteresis, however, leaves more singleton heads and so more probing.
- **MOBIC** changed roles most (more than custom, passive and HEED, pairwise p_Holm ≤ 0.029): walking survivors make relative mobility noisy, which repeatedly reshuffles heads.
- In the scripted scenarios, role changes did not differ significantly in STATIC (p = 0.30) and LEAVE (p = 0.25); G-DMAC consistently kept the most singleton heads.
- Control traffic was 1 798 messages per phone-hour in the flood (two per link per 15 s), identical for all strategies.

No strategy is best on every axis. For a battery-starved disaster deployment, the trade-off is between *energy-aware placement* (custom, G-DMAC) and *frugality and stability* (HEED-inspired).

## 5. Discussion

**What the mesh is good for.** The clearest effect is reach: people in places the rescuer cannot get to are still represented in the rescuer's data, and almost every SOS gets through, usually within minutes of the rescuer's arrival, because by then most phones are carrying it. This directly serves the project goal of letting a rescuer who reaches any one group learn about the others.

**What it is not good for.** Relayed data is old. The engine already shows each record's creation time and location age, and rescuers must read relayed locations as "last known", not "current". When rescuers can reach everyone, direct contact gives fresher information.

**Design implications for the engine (inputs to open decisions).**
1. *Storage cap (G3):* the current default of 15 records is unsafe for groups larger than about ten; 512 records (the sync snapshot bound, < 2 MB) showed no downside here. Recommended default: 512, pending the project owner's decision.
2. *Reconciliation mode:* in high-churn disaster workloads, checklist-only delivered more and fresher data. Either raise the Merkle crossover substantially or make the choice adaptive (use Merkle only when the previous session with that peer found few differences).
3. *Keep both radios:* Wi-Fi Direct contributed 40 pp of coverage.
4. *Cluster strategy:* the choice matters for probing cost and for which phones carry the coordinator burden, not for data delivery (clustering never gates data).
5. *Rescuer phone:* in large crowds the rescuer's own session limits become the bottleneck; a rescuer-specific profile (more parallel sessions, longer sessions, SOS-only first pass) is worth investigating.

## 6. Threats to validity

**Internal.** *T1* The radio model omits interference, contention between nearby links, scan duty-cycling and operating-system background limits; real phones may achieve less. *T1b* Results inherit the engine's own limits (8 BLE links, one session at a time); these are design properties, not model artefacts, but they couple results to rescuer stop time. *T2* Encryption and signature CPU time are not simulated, only their bytes. *T3* Control messages do not consume data-channel time. *T4* Simulator correctness is supported by ten verification tests, the engine's unit tests, a mutation check, determinism and self-tested statistics, but cannot be proven.

**External.** *T5* One synthetic scenario family (5 shelters, one boat); dense urban debris, camps of thousands, or several rescuers may behave differently. *T6* Sensitivity varies one factor at a time; interactions (e.g. slow BLE *and* few walkers) are untested. *T7* Every phone is assumed always on and participating.

**Construct.** *T8* "Coverage" counts a survivor as reached by any record regardless of age; fresh coverage and age percentiles are reported to compensate. Reaching data is not rescuing a person. *T9* Battery is a selection input, not an energy model; "head battery advantage" says which phones are chosen, not how long they last. *T10* Probe savings assume the internet never returns.

**Conclusion.** *T11* Ten seeds (five for sensitivity); exact p-values cannot go below 0.002 (0.023 after Holm); intervals are reported throughout. *T12* Twelve planned comparisons are Holm-corrected; pairwise strategy tests are Holm-corrected per metric; sensitivity is exploratory. A three-seed pilot informed which comparisons to plan (disclosed; pilot data unused).

## 7. Limitations and future work

- **Calibration against phones.** The BLE link model (A2) was checked on one phone pair at 1 m ([phone-calibration.md](phone-calibration.md)): R² = 0.977 for predicted vs real session durations, median ratio 1.07. Still unmeasured: BLE at longer distances (~10 m, ~25 m), link setup delay, radio range (A1) and Wi-Fi Direct throughput. The procedure and script are provided for these.
- **Field trial** with several phones and real movement.
- Factorial (not one-at-a-time) sensitivity; more seeds for the wide 60-survivor cells; an adaptive checklist/Merkle policy; a rescuer-specific session profile; energy measurement of probing and radio use on phones.

## 8. Reproducibility and data availability

```powershell
. .\scripts\env.ps1
.\gradlew.bat --no-daemon :engine:testDebugUnitTest
.\gradlew.bat --no-daemon :engine:testDebugUnitTest --tests org.mrbean.engine.sim.SimulationReportTest -Pmrbean.sim.out=F:/projects/capstone/mrbean/mesh_engine/docs/evaluation -Pmrbean.sim.threads=6 --rerun
python scripts\evaluation-stats.py
python scripts\evaluation-charts.py
```

Reported run: 230 runs (80 main, 110 sensitivity, 40 scripted cluster), 2 094 s wall time on 6 threads (AMD Ryzen 5 5600H, 12 logical processors), Azul Zulu JDK 17.0.20.1, Windows 10, Gradle 8.11.1, sqlite-jdbc 3.46.1.0, Python 3 standard library. Git HEAD c9a1165 plus uncommitted changes; `run-manifest.json` records SHA-256 hashes of all 53 engine and simulator source files (combined `326e9d1b…`), and they were checked to match the sources after the run. Identical seeds and sources give bit-identical results. All raw per-run data, the analysis output and the figures are in this folder.

**Reproduction after the integration batch (2026-10-24).** The engine gained integration changes E1–E8 ([../integration-plan.md](../integration-plan.md)): API, sealed grants, default cap, GPS refresh, service helpers. None of them is used by the simulator, which sets its own store cap. The full 230-run evaluation was rerun on the changed sources. Outcomes:
- Every result column of `raw-flood-runs.csv` and `raw-strategy-runs.csv` is identical to the reported run. Only `runtime_s` (wall-clock time per run) differs.
- `simulation-results.md`, `statistics.json` and all seven figures are unchanged, apart from the provenance lines.
- `run-manifest.json` now records the new source hashes (55 source files, was 53, combined `aa1e5844…`).
- That rerun's wall time (22 124 s) includes host sleep and is not a performance figure. The 2 094 s above remains the representative wall time.

**Rerun after the SOS change (2026-10-25).** An SOS now carries only the observation: no help text and no open/close ([../decisions.md](../decisions.md)). The measured SOS record is therefore **3 262 bytes** (was 3 417); routine records are unchanged at 1 787 bytes. The full 230-run evaluation was rerun (2 001 s, 6 threads). Outcomes:
- Coverage, SOS delivery and 30-minute freshness are identical in every scenario except BLE-only, where coverage rose from 59.0 % to 59.3 % (unvisited shelters 55.0 % → 55.6 %). The smaller SOS fits the slow radio slightly better.
- Byte counts and SOS latency changed by under 1 % (e.g. H10 sync-byte difference 19.26 M → 19.28 M).
- All 12 hypothesis conclusions are unchanged, with the same Holm-adjusted p-values. The numbers quoted in the text above come from the earlier run and still hold to the stated precision, apart from BLE-only coverage and the SOS size (updated in §3.4).
- `simulation-results.md`, `statistics.json`, the figures and `run-manifest.json` (combined hash `0ded367a…`) now come from this run.

## 9. References

*Verify bibliographic details against publishers' records before submission.*

1. S. Basagni, "Distributed and mobility-adaptive clustering for multimedia support in multi-hop wireless networks," *Proc. IEEE VTC 1999-Fall*, 1999.
2. P. Basu, N. Khan, T. D. C. Little, "A mobility based metric for clustering in mobile ad hoc networks," *Proc. IEEE ICDCS Workshops*, 2001.
3. M. Gerla, T. J. Kwon, G. Pei, "On-demand routing in large ad hoc wireless networks with passive clustering," *Proc. IEEE WCNC*, 2000.
4. O. Younis, S. Fahmy, "HEED: a hybrid, energy-efficient, distributed clustering approach for ad hoc sensor networks," *IEEE Trans. Mobile Computing*, 3(4), 2004.
5. G. DeCandia et al., "Dynamo: Amazon's highly available key-value store," *Proc. ACM SOSP*, 2007.
6. S. Burleigh, K. Fall, E. Birrane, "Bundle Protocol Version 7," RFC 9171, 2022.
7. A. Vahdat, D. Becker, "Epidemic routing for partially-connected ad hoc networks," Duke Univ. Tech. Rep. CS-200006, 2000.
8. D. B. Johnson, D. A. Maltz, "Dynamic source routing in ad hoc wireless networks," in *Mobile Computing*, Kluwer, 1996.
9. T. Camp, J. Boleng, V. Davies, "A survey of mobility models for ad hoc network research," *Wireless Communications and Mobile Computing*, 2(5), 2002.
10. F. Wilcoxon, "Individual comparisons by ranking methods," *Biometrics Bulletin*, 1(6), 1945.
11. M. Friedman, "The use of ranks to avoid the assumption of normality implicit in the analysis of variance," *JASA*, 32(200), 1937.
12. S. Holm, "A simple sequentially rejective multiple test procedure," *Scandinavian Journal of Statistics*, 6(2), 1979.
13. W. H. Press et al., *Numerical Recipes*, 3rd ed., Cambridge University Press, 2007.
