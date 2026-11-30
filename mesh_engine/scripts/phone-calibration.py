"""Calibrate the simulator's link model against real phone sync sessions (docs/evaluation/phone-calibration.md).

Input: one or more folders pulled from phones with
    adb -s SERIAL pull /sdcard/Android/data/org.mrbean.harness/files/metrics .\\metrics-X
Each contains sync.csv written by the engine (one row per finished session, metadata only).

Model being calibrated (methodology.md section 3.4): a session's busy time is approximately
    duration_ms ~= messages * o + (bytes + 280 * messages) * 1000 / r
=> duration_ms = messages * (o + 280000/r) + bytes * (1000/r)
Ordinary least squares on (messages, bytes) per transport gives a = o + 280000/r and b = 1000/r, hence
r = 1000/b bytes/s and o = a - 280*b ms. Only sessions that completed both directions are used
(interrupted sessions include waiting time). Standard library only.

Because the two-parameter fit is only identifiable when session sizes vary, the script also reports:
- a bootstrap (5 000 resamples, fixed seed) of the two-parameter fit; it is flagged NOT IDENTIFIABLE when
  fewer than 3 distinct (messages, bytes) sizes exist or more than 5 % of resamples give a non-positive throughput;
- a one-parameter fit of r with o held at the simulator baseline (80 ms BLE, 10 ms Wi-Fi Direct);
- the ratio observed duration / duration predicted by the simulator baseline for the identical session.
YIELDED_TO_PEER_INITIATOR rows (simultaneous-start resolution, the peer runs the session) are not failures
and are excluded from the completion denominator.

Usage: python scripts/phone-calibration.py metrics-A metrics-B [--since EPOCH_MS] [--out docs/evaluation/phone-calibration-results.md]
"""
import csv, math, random, statistics, sys
from pathlib import Path

BASELINE = {'BLE': (5000, 80), 'WIFI_DIRECT': (500000, 10)}  # MeshSimulator.Config defaults (r B/s, o ms)
FRAMING = 280


def rows(folders):
    out = []
    for folder in folders:
        for name in ('sync.1.csv', 'sync.csv'):
            p = Path(folder) / name
            if p.exists():
                with open(p, newline='', encoding='utf-8') as f:
                    for r in csv.DictReader(f):
                        r['_source'] = str(p); out.append(r)
    return out


def ols(points):
    """Least squares through the origin for y = a*x1 + b*x2; returns (a, b, r2, n)."""
    s11 = sum(x1 * x1 for x1, x2, y in points); s22 = sum(x2 * x2 for x1, x2, y in points); s12 = sum(x1 * x2 for x1, x2, y in points)
    s1y = sum(x1 * y for x1, x2, y in points); s2y = sum(x2 * y for x1, x2, y in points)
    det = s11 * s22 - s12 * s12
    if len(points) < 3 or det == 0: return None
    a = (s1y * s22 - s2y * s12) / det; b = (s2y * s11 - s1y * s12) / det
    mean = sum(y for _, _, y in points) / len(points)
    ss_tot = sum((y - mean) ** 2 for _, _, y in points); ss_res = sum((y - a * x1 - b * x2) ** 2 for x1, x2, y in points)
    return a, b, (1 - ss_res / ss_tot) if ss_tot else float('nan'), len(points)


def predicted(m, b, r, o):
    return m * o + (b + FRAMING * m) * 1000 / r


def r_squared(observed, fitted):
    mean = sum(observed) / len(observed); ss_tot = sum((y - mean) ** 2 for y in observed)
    return 1 - sum((y - f) ** 2 for y, f in zip(observed, fitted)) / ss_tot if ss_tot else float('nan')


def quantile(sorted_values, q):
    return sorted_values[min(len(sorted_values) - 1, max(0, int(q * len(sorted_values))))]


def main(args):
    out = None
    if '--out' in args: i = args.index('--out'); out = args[i + 1]; args = args[:i] + args[i + 2:]
    since = None  # --since <wall-clock epoch ms>: keep only sessions that finished at or after it (separates runs)
    if '--since' in args: i = args.index('--since'); since = int(args[i + 1]); args = args[:i] + args[i + 2:]
    data = [r for r in rows(args) if since is None or int(r['wall_ms']) >= since]
    if not data: raise SystemExit('No sync.csv found in the given folders')
    lines = ['# Phone calibration results (generated)', '', f'Sources: {sorted(set(r["_source"] for r in data))}', f'Rows: {len(data)} (each session is logged by both phones; only initiator rows are analysed)', '']
    for transport in sorted(set(r['transport'] for r in data)):
        sel = [r for r in data if r['transport'] == transport]
        init = [r for r in sel if r['initiator'] == 'true']
        yielded = [r for r in init if r['outcome'] == 'YIELDED_TO_PEER_INITIATOR']
        attempted = [r for r in init if r['outcome'] != 'YIELDED_TO_PEER_INITIATOR']
        complete = [r for r in attempted if r['outcome'].startswith('COMPLETE')]
        others = {}
        for r in attempted:
            if not r['outcome'].startswith('COMPLETE'): key = f'{r["outcome"]}/{r["mode"]}'; others[key] = others.get(key, 0) + 1
        lines += [f'## {transport}', '',
                  f'- Sessions run (initiator rows, excluding {len(yielded)} simultaneous-start yields): {len(attempted)}; completed both directions: {len(complete)} ({(len(complete) / len(attempted) * 100 if attempted else float("nan")):.0f} %)',
                  f'- Not completed: ' + (', '.join(f'{k}={v}' for k, v in sorted(others.items())) or 'none'),
                  f'- Modes (sessions run): ' + ', '.join(f'{m}={sum(1 for r in attempted if r["mode"] == m)}' for m in sorted(set(r["mode"] for r in attempted)))]
        pts = [(int(r['messages_out']) + int(r['messages_in']), int(r['bytes_out']) + int(r['bytes_in']), int(r['duration_ms'])) for r in complete if int(r['duration_ms']) > 0]
        if not pts:
            lines += ['- No completed sessions', '']; continue
        sizes = sorted(set((m, b) for m, b, d in pts))
        goodput = [b * 1000 / d for m, b, d in pts]
        lines.append(f'- Completed-session sizes: {len(sizes)} distinct (messages, bytes): ' + ', '.join(f'({m}, {b})' for m, b in sizes))
        lines.append(f'- Application goodput per completed session (bytes/s): median {statistics.median(goodput):.0f}, min {min(goodput):.0f}, max {max(goodput):.0f}')
        base_r, base_o = BASELINE.get(transport, (None, None))
        if base_r:
            ratios = sorted(d / predicted(m, b, base_r, base_o) for m, b, d in pts)
            lines.append(f'- **Observed / simulator-predicted duration** (baseline r={base_r} B/s, o={base_o} ms, same messages and bytes): median {statistics.median(ratios):.2f}, min {ratios[0]:.2f}, max {ratios[-1]:.2f}, n={len(pts)}; R² of the baseline prediction = {r_squared([d for m, b, d in pts], [predicted(m, b, base_r, base_o) for m, b, d in pts]):.3f}')
            for mode in sorted(set(r['mode'] for r in complete)):
                mr = sorted(int(r['duration_ms']) / predicted(int(r['messages_out']) + int(r['messages_in']), int(r['bytes_out']) + int(r['bytes_in']), base_r, base_o) for r in complete if r['mode'] == mode and int(r['duration_ms']) > 0)
                if mr: lines.append(f'  - {mode}: median {statistics.median(mr):.2f}, min {mr[0]:.2f}, max {mr[-1]:.2f}, n={len(mr)}')
            x = [b + FRAMING * m for m, b, d in pts]; y = [d - base_o * m for m, b, d in pts]
            k = sum(a * c for a, c in zip(x, y)) / sum(a * a for a in x)
            per = sorted(1000 * a / c for a, c in zip(x, y) if c > 0)
            lines.append(f'- **One-parameter fit, o held at {base_o} ms:** r = {1000 / k:.0f} B/s (per-session r: median {statistics.median(per):.0f}, min {per[0]:.0f}, max {per[-1]:.0f})')
        fit = ols(pts)
        if fit:
            a, b, r2, n = fit
            rng = random.Random(1); boots = []
            for _ in range(5000):
                f = ols([rng.choice(pts) for _ in pts])
                if f: boots.append(f[1])
            bad = sum(1 for v in boots if v <= 0) / len(boots) if boots else 1.0
            positive = sorted(1000 / v for v in boots if v > 0)
            identifiable = len(sizes) >= 3 and bad <= 0.05 and b > 0
            fitted = f'r = {1000 / b:.0f} B/s, o = {a - FRAMING * b:.0f} ms' if b > 0 else 'non-positive byte coefficient'
            ci = f'{quantile(positive, 0.025):.0f}–{quantile(positive, 0.975):.0f} B/s' if positive else 'n/a'
            label = 'identifiable' if identifiable else '**NOT IDENTIFIABLE — do not report r and o from this fit**'
            lines.append(f'- Two-parameter fit (n={n}, R²={r2:.2f}): {fitted}; bootstrap: {bad * 100:.0f} % of resamples non-positive, r 95 % range {ci} → {label}')
            if identifiable and a - FRAMING * b < 0:
                # A negative per-message overhead is physically impossible: the best fit with o >= 0 is on the boundary o = 0.
                x = [b2 + FRAMING * m for m, b2, d in pts]; y = [d for m, b2, d in pts]
                k = sum(p * q for p, q in zip(x, y)) / sum(p * p for p in x)
                lines.append(f'  - Unconstrained o is negative (unphysical): the logged sessions do not split into the model\'s fixed {FRAMING}-byte framing plus per-message overhead. '
                             f'Best fit with o ≥ 0: o = 0 ms, r = {1000 / k:.0f} B/s, R² = {r_squared(y, [p * k for p in x]):.3f}. Report total-duration agreement, not the r/o split.')
        else:
            lines.append('- Two-parameter fit: not enough completed sessions (need ≥ 3 with different sizes)')
        starts = sorted((r['_source'], int(r['elapsed_ms']) - int(r['duration_ms'])) for r in attempted)
        gaps = [b[1] - a[1] for a, b in zip(starts, starts[1:]) if a[0] == b[0] and b[1] > a[1]]
        if gaps: lines.append(f'- Gaps between consecutive session starts (s): median {statistics.median(gaps) / 1000:.0f}, n={len(gaps)} (routine timer is 120–180 s; urgent triggers and DEBUG buttons shorten gaps)')
        lines.append('')
    text = '\n'.join(lines)
    if out: Path(out).write_text(text, encoding='utf-8')
    sys.stdout.buffer.write((text + '\n').encode('utf-8'))  # Windows consoles default to cp1252


if __name__ == '__main__':
    main(sys.argv[1:])
