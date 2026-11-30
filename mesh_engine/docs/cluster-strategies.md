# Phase 11 — five cluster strategies

Status: IMPLEMENTED, host-tested, compared in simulation; phone runs READY_FOR_USER_CHECK. Version 0.11.

## Why clusters exist in MRBEAN (and what they must never do)

In MRBEAN a cluster is **not** a routing structure and **not** a data owner. Every phone keeps diffusing encrypted records to every reachable phone regardless of affiliation (spec §6: "cluster affiliation cannot prohibit useful cross-boundary transfer"). Clusters exist to pick **one coordinator per neighbourhood** (G2: head = external probe coordinator) so that, while the internet is down, followers can stop wasting battery on probes and the head watches for connectivity for everyone. A good strategy for a flood/hurricane therefore:

- keeps few heads and few singletons (each head/uncovered follower keeps probing → battery),
- rarely changes roles (churn re-opens probe budgets and costs heartbeats),
- prefers heads with more battery (a head with 5 % battery dies soon),
- tolerates phones walking between shelters.

## Common contract

`ClusterStrategy` (generalised in 0.11): `metric(Inputs)` → the public value announced in heartbeats; `elect(View)` → head after settling (null = iterate again next heartbeat round); `maintain(View)` → optional re-affiliation while healthy. `View` lists only **fresh, authenticated, direct, same-strategy** neighbours with their announced head, metric, member count, role state, and how long they have continuously declared themselves head (local clock).

`ClusterController` keeps the Phase 8 lifecycle unchanged for every strategy: 15 s maintained-link heartbeats, 60 s staleness, 10 s grace, 0–5 s recovery jitter, 5 s settling, 120 s stability hold (only an isolated self-head may re-affiliate during the hold), process-incarnation generations, no indirect heads. Cluster wire **v3** adds strategy code + role state (ELECTING/HEAD/MEMBER); v2 heartbeats are still accepted as the custom baseline. Phones running different strategies never affiliate (`STRATEGY_MISMATCH`) but still exchange data.

## The five adapters

| Strategy (code) | Source rule kept | Phone adaptation (named) | Parameters |
|---|---|---|---|
| `CUSTOM_LOCAL_WEIGHTED_V1` (0) | Phase 8 baseline: highest weighted score heads; isolated singletons join late contacts | — | battery 60 / signal 25 / stability 15, signal unavailable on phones |
| `G_DMAC_V1` (1) — Basagni 1999 | Weight-based: join heaviest neighbouring clusterhead else become head; **h** = weight hysteresis for re-affiliation; **k** = neighbouring heads tolerated before a head resigns | One-hop clusters; weight = custom battery/stability score | h = 50 score units, k = 1 |
| `MOBIC_V1` (2) — Basu, Khan, Little 2001 | Lowest aggregate relative mobility M = E[Mrel²], Mrel = 10·log10(Pr_new/Pr_old), becomes head; members don't re-elect on hearing a less-mobile head; heads in contact longer than the **Cluster Contention Interval** resolve, more mobile gives up | Phones: received power isn't available on both GATT roles or Wi-Fi Direct, so M is approximated by **neighbour-set churn** (changes per 2 min). Simulator feeds the original power-ratio form from modelled distances. | CCI = 30 s (paper: 4 s with 1 s hellos; scaled to 15 s heartbeats) |
| `PASSIVE_CLUSTERING_V1` (3) — Gerla, Kwon & Pei 2000 (IEEE WCNC) | No election rounds: **first declaration wins**; hearing a declared head → join it; hearing two heads → gateway (shown as bridge contact); head-head conflict → lowest ID | State piggybacks on the existing heartbeat instead of data packets (MRBEAN has no per-packet routing); conflict waits 30 s | contention 30 s, metric unused (0) |
| `HEED_INSPIRED_V1` (4) — Younis & Fahmy 2004 | CH probability = max(Cprob·E/Emax, pmin), doubling each iteration until 1; nodes join the reachable head with least intra-cluster cost | One iteration per heartbeat round; cost = announced member count (load distribution); tentative/final heads not distinguished on the wire; re-cluster only on head loss (no periodic T_CP rounds) | Cprob = 0.25, pmin = 0.05, E = battery band |

All parameters are prototype values chosen to fit 15 s heartbeats, not tuned optima.

## Evidence

- Unit tests [`StrategyTest`](../engine/src/test/java/org/mrbean/engine/cluster/StrategyTest.java) (8): every strategy converges two static phones to one head and recovers after head loss; Wi-Fi-only neighbours eligible for all; mixed strategies never affiliate; v2 heartbeat read as custom; G-DMAC ignores a gain within h but follows a heavier head after the hold; MOBIC least-mobile wins and a brief head contact (< CCI) keeps both heads; passive first declaration beats a later high-battery phone; HEED probability doubling (0.125→0.25→0.5→1) and least-loaded head choice.
- Original Phase 8 [`ClusterTest`](../engine/src/test/java/org/mrbean/engine/cluster/ClusterTest.java) (8) still passes on the generalised controller.
- Simulation comparison (identical contacts, all five side by side): [evaluation/evaluation.md](evaluation/evaluation.md).

## How to switch on phones

Harness → *Phase 11 - Cluster strategy comparison* → type 0–4 → **DEBUG select cluster strategy** → Stop and Start native service. Do it on **every** phone. Role transitions are written to `metrics/roles.csv` (strategy, role, short head ID, members, cumulative role changes/elections/heartbeats).

## Honest limits

- Algorithms are adapted to one-hop phone clusters; multi-hop variants (e.g. k-hop DMAC, HEED's multi-level) are out of scope.
- No universal winner is claimed; the simulator compares behaviour under one modelled scenario family.
- Phone comparison with 2–3 phones only demonstrates that each adapter runs; meaningful role statistics need the simulator.
