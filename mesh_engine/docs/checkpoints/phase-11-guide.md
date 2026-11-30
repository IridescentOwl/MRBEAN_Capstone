# Phase 11 guide — five strategies, evaluation and final demo

Status: READY_FOR_USER_CHECK. Build `0.11.0-merkle-delivery-strategies-lab`. Strategy contract: [cluster-strategies.md](../cluster-strategies.md). Simulation results: [evaluation/evaluation.md](../evaluation/evaluation.md). Final demo script: [final-demo-guide.md](../final-demo-guide.md).

## 1. What was built

- Five ways for phones to choose a group leader ("head"): Custom, G-DMAC, MOBIC, Passive clustering, HEED-inspired. You pick one in the harness.
- A **simulator** on the laptop that runs the real engine code for 30 survivors in a flooded area plus a rescue boat, and compares all five strategies on exactly the same movements.
- Generated result tables (CSV + Markdown) you can put in your report, with honest notes about what is modelled.
- A final demo guide that walks through the whole offline rescue story.

## 2. How it works

All phones keep sharing data with everybody in range — the head choice never blocks data. The head only matters for **who keeps checking for internet** and for stable coordination. Each strategy picks heads differently: Custom/G-DMAC by battery score, MOBIC by "who moves least", Passive by "who said it first", HEED by battery-weighted chance and smallest group. The simulator measures: how many heads, how often roles change, the battery of heads, control traffic, and how many internet probes are saved compared with "every phone checks every minute". It also measures the rescue result: how many survivors' data the rescue boat collected with the mesh vs. only by meeting people directly.

## 3. What you need

- Laptop with the repository (simulation). Command (takes several minutes):

```powershell
. .\scripts\env.ps1
.\gradlew.bat --no-daemon :engine:testDebugUnitTest --tests org.mrbean.engine.sim.SimulationReportTest -Pmrbean.sim.out=F:/projects/capstone/mrbean/mesh_engine/docs/evaluation -Pmrbean.sim.threads=6 --rerun
```

- For the phone part: 2–3 phones, build 0.11, DEBUG profile, Bluetooth ON, mobile data OFF.

## 4. How to test

1. **Simulation:** run the command above. Expected: `BUILD SUCCESSFUL` (about 35 min with 6 threads); `raw-flood-runs.csv`, `raw-strategy-runs.csv` and `run-manifest.json` are rewritten. Then run `python scripts\evaluation-stats.py` (self-test + tables) and `python scripts\evaluation-charts.py` (figures). Same seeds give the same numbers (determinism is a unit test). Method and results: [evaluation.md](../evaluation/evaluation.md).
2. **Strategy on phones:** on every phone, type a strategy number (0–4) in *Phase 11* → **DEBUG select cluster strategy** → **Stop native service** → **Start native sampling service**.
3. Wait 1–2 minutes with phones connected. **Inspect cluster roles** on each phone. Expected: `Strategy=<chosen>`, exactly one phone `HEAD_AND_PROBE_COORDINATOR`, others `MEMBER` with the same `Head=`. Contacts show `SAME_AFFILIATION`.
4. Set phone B to a different number only. Expected after restart: B's contacts show `STRATEGY_MISMATCH(...)`, B leads itself, and records still sync between them (check sync diagnostics).
5. Repeat step 2–3 for each of the five strategies (about 3 minutes each). Stop the head's service once per strategy; within ~20 s the others recover (ELECTING → new head).
6. Pull `metrics/roles.csv` from each phone (command as in Phase 9). It lists every role change with the strategy name.

## 5. What passes

- Simulation finishes and produces all three files; smoke test asserts mesh coverage ≥ direct-only coverage and probes ≤ baseline.
- On phones, each of the five strategies reaches one agreed head among connected phones, recovers from head loss, and never stops data sync. Mismatched strategies stay bridge contacts.

## 6. If it fails

- Two heads with the same strategy for more than 2 minutes: check heartbeat age in diagnostics (must be < 60 s); BLE congestion can delay heartbeats — note it as an observation. G-DMAC may legitimately keep two heads when their scores differ by less than 50 (its hysteresis) — compare the Metric values.
- Simulation out of memory: close other programs; heap is 1.5 GB.
- Keep `runtime-diagnostics.txt` and `roles.csv` for any failure.

## 7. What remains

- Simulation = model assumptions (ranges, throughput, movement). It is not a measured battery or field result.
- Phone strategy runs with 2–3 phones show the adapters work, not their statistics.
- G1 (real keys), G3 (final cap), G4 (reopen/concurrent SOS) and I3 (real server) stay OPEN.
