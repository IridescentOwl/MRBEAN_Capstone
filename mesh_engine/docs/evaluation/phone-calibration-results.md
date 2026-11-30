# Phone calibration results (generated)

Sources: ['metrics-A-1m\\sync.csv', 'metrics-B-1m\\sync.csv']
Rows: 41 (each session is logged by both phones; only initiator rows are analysed)

## BLE

- Sessions run (initiator rows, excluding 2 simultaneous-start yields): 20; completed both directions: 16 (80 %)
- Not completed: TIMED_OUT_RECONCILE_ON_NEXT_CONTACT/MERKLE=4
- Modes (sessions run): CHECKLIST=9, MERKLE=11
- Completed-session sizes: 15 distinct (messages, bytes): (7, 404), (7, 1492), (11, 3592), (19, 9875), (29, 16445), (30, 17322), (31, 16746), (44, 24518), (51, 18516), (63, 24437), (66, 25719), (67, 26792), (78, 31141), (88, 33689), (90, 34192)
- Application goodput per completed session (bytes/s): median 1794, min 279, max 2068
- **Observed / simulator-predicted duration** (baseline r=5000 B/s, o=80 ms, same messages and bytes): median 1.07, min 0.90, max 1.40, n=16; R² of the baseline prediction = 0.977
  - CHECKLIST: median 1.21, min 0.90, max 1.40, n=9
  - MERKLE: median 0.99, min 0.96, max 1.04, n=7
- **One-parameter fit, o held at 80 ms:** r = 4819 B/s (per-session r: median 4535, min 2656, max 6077)
- Two-parameter fit (n=16, R²=0.99): r = 2323 B/s, o = -74 ms; bootstrap: 0 % of resamples non-positive, r 95 % range 1894–3523 B/s → identifiable
  - Unconstrained o is negative (unphysical): the logged sessions do not split into the model's fixed 280-byte framing plus per-message overhead. Best fit with o ≥ 0: o = 0 ms, r = 3093 B/s, R² = 0.989. Report total-duration agreement, not the r/o split.
- Gaps between consecutive session starts (s): median 39, n=18 (routine timer is 120–180 s; urgent triggers and DEBUG buttons shorten gaps)
