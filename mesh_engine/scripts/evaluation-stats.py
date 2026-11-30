"""Statistical analysis of the MRBEAN simulation (docs/evaluation/methodology.md, section "Statistical analysis").

Reads ONLY the raw per-run files written by SimulationReportTest:
    docs/evaluation/raw-flood-runs.csv, docs/evaluation/raw-strategy-runs.csv, docs/evaluation/run-manifest.json
and writes docs/evaluation/simulation-results.md and docs/evaluation/statistics.json.

Dependency-free (standard library only) so a reviewer can rerun it anywhere. The numerical routines are checked
against published table values by `--self-test` (also executed automatically before every analysis).

Usage:  python scripts/evaluation-stats.py            (self-test, then analysis)
        python scripts/evaluation-stats.py --self-test
"""
import csv, json, math, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
EVAL = ROOT / 'docs' / 'evaluation'

# ----------------------------------------------------------------------------- special functions
def _betacf(a, b, x):
    """Continued fraction for the incomplete beta function (modified Lentz; Press et al., Numerical Recipes 6.4)."""
    tiny, eps = 1e-300, 1e-15
    qab, qap, qam = a + b, a + 1.0, a - 1.0
    c, d = 1.0, 1.0 - qab * x / qap
    d = 1.0 / (d if abs(d) > tiny else tiny)
    h = d
    for m in range(1, 1000):
        m2 = 2 * m
        aa = m * (b - m) * x / ((qam + m2) * (a + m2))
        d = 1.0 + aa * d; d = 1.0 / (d if abs(d) > tiny else tiny)
        c = 1.0 + aa / c if abs(c) > tiny else 1.0 + aa / tiny
        h *= d * c
        aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
        d = 1.0 + aa * d; d = 1.0 / (d if abs(d) > tiny else tiny)
        c = 1.0 + aa / c if abs(c) > tiny else 1.0 + aa / tiny
        delta = d * c; h *= delta
        if abs(delta - 1.0) < eps:
            break
    return h


def betainc(a, b, x):
    """Regularised incomplete beta I_x(a, b)."""
    if x <= 0: return 0.0
    if x >= 1: return 1.0
    front = math.exp(math.lgamma(a + b) - math.lgamma(a) - math.lgamma(b) + a * math.log(x) + b * math.log(1 - x))
    if x < (a + 1) / (a + b + 2):
        return front * _betacf(a, b, x) / a
    return 1.0 - front * _betacf(b, a, 1 - x) / b


def t_sf_two_sided(t, df):
    """Two-sided p-value of Student's t: P(|T| >= |t|) = I_{df/(df+t^2)}(df/2, 1/2)."""
    return betainc(df / 2.0, 0.5, df / (df + t * t))


def t_quantile(p, df):
    """Quantile of Student's t (p in (0.5, 1)) by bisection on the CDF."""
    lo, hi = 0.0, 1000.0
    for _ in range(200):
        mid = (lo + hi) / 2
        if 1 - t_sf_two_sided(mid, df) / 2 < p: lo = mid
        else: hi = mid
    return (lo + hi) / 2


def gammainc_lower(s, x):
    """Regularised lower incomplete gamma P(s, x) (series / continued fraction, Numerical Recipes 6.2)."""
    if x <= 0: return 0.0
    if x < s + 1:
        term = total = 1.0 / s; n = s
        for _ in range(10000):
            n += 1; term *= x / n; total += term
            if abs(term) < abs(total) * 1e-15: break
        return total * math.exp(-x + s * math.log(x) - math.lgamma(s))
    tiny = 1e-300; b = x + 1 - s; c = 1 / tiny; d = 1 / b; h = d
    for i in range(1, 10000):
        an = -i * (i - s); b += 2
        d = an * d + b; d = tiny if abs(d) < tiny else d
        c = b + an / c; c = tiny if abs(c) < tiny else c
        d = 1 / d; delta = d * c; h *= delta
        if abs(delta - 1) < 1e-15: break
    return 1.0 - math.exp(-x + s * math.log(x) - math.lgamma(s)) * h


def chi2_sf(x, k):
    return 1.0 - gammainc_lower(k / 2.0, x / 2.0)

# ----------------------------------------------------------------------------- descriptive / inferential
def clean(values):
    return [v for v in values if v is not None and not math.isnan(v)]


def describe(values):
    v = clean(values); n = len(v)
    if n == 0: return {'n': 0}
    mean = sum(v) / n
    sd = math.sqrt(sum((x - mean) ** 2 for x in v) / (n - 1)) if n > 1 else 0.0
    half = t_quantile(0.975, n - 1) * sd / math.sqrt(n) if n > 1 else float('nan')
    s = sorted(v)
    med = s[n // 2] if n % 2 else (s[n // 2 - 1] + s[n // 2]) / 2
    return {'n': n, 'mean': mean, 'sd': sd, 'ci95_low': mean - half, 'ci95_high': mean + half, 'median': med, 'min': s[0], 'max': s[-1]}


def wilcoxon_exact(diffs):
    """Two-sided exact Wilcoxon signed-rank test; zero differences dropped, ties get average ranks
    (exact null distribution enumerated over the actual tied ranks)."""
    d = [x for x in diffs if x != 0]
    n = len(d)
    if n == 0: return {'n_nonzero': 0, 'W_plus': 0.0, 'p': 1.0}
    order = sorted(range(n), key=lambda i: abs(d[i]))
    ranks = [0.0] * n; i = 0
    while i < n:
        j = i
        while j + 1 < n and abs(d[order[j + 1]]) == abs(d[order[i]]): j += 1
        for k in range(i, j + 1): ranks[order[k]] = (i + j + 2) / 2.0
        i = j + 1
    w_plus = sum(r for r, x in zip(ranks, d) if x > 0)
    doubled = [int(round(2 * r)) for r in ranks]
    dist = {0: 1}
    for r in doubled:
        nxt = dict(dist)
        for s, c in dist.items(): nxt[s + r] = nxt.get(s + r, 0) + c
        dist = nxt
    total = 2 ** n; mean2 = sum(doubled) / 2.0; observed = 2 * w_plus
    extreme = sum(c for s, c in dist.items() if abs(s - mean2) >= abs(observed - mean2) - 1e-9)
    return {'n_nonzero': n, 'W_plus': w_plus, 'p': min(1.0, extreme / total)}


def paired(a, b):
    """Paired comparison of b - a over seeds present in both (NaN pairs dropped)."""
    pairs = [(x, y) for x, y in zip(a, b) if not (math.isnan(x) or math.isnan(y))]
    diffs = [y - x for x, y in pairs]; n = len(diffs)
    out = {'n': n}
    if n < 2: return out
    mean = sum(diffs) / n; sd = math.sqrt(sum((x - mean) ** 2 for x in diffs) / (n - 1))
    out.update({'mean_diff': mean, 'sd_diff': sd})
    half = t_quantile(0.975, n - 1) * sd / math.sqrt(n)
    out.update({'ci95_low': mean - half, 'ci95_high': mean + half})
    if sd == 0:
        out.update({'t': float('inf') if mean != 0 else 0.0, 'p_t': 0.0 if mean != 0 else 1.0, 'dz': float('inf') if mean != 0 else 0.0})
    else:
        t = mean / (sd / math.sqrt(n)); out.update({'t': t, 'p_t': t_sf_two_sided(t, n - 1), 'dz': mean / sd})
    w = wilcoxon_exact(diffs); out.update({'p_wilcoxon': w['p'], 'W_plus': w['W_plus'], 'n_nonzero': w['n_nonzero']})
    return out


def friedman(blocks):
    """Friedman test; blocks = list of per-seed lists (one value per treatment). Average ranks for ties, tie-corrected."""
    blocks = [b for b in blocks if not any(math.isnan(x) for x in b)]
    n = len(blocks)
    if n < 2: return {'n': n}
    k = len(blocks[0]); rank_sums = [0.0] * k; tie_term = 0.0
    for b in blocks:
        order = sorted(range(k), key=lambda i: b[i]); i = 0
        while i < k:
            j = i
            while j + 1 < k and b[order[j + 1]] == b[order[i]]: j += 1
            for m in range(i, j + 1): rank_sums[order[m]] += (i + j + 2) / 2.0
            t = j - i + 1; tie_term += t ** 3 - t; i = j + 1
    q = 12.0 / (n * k * (k + 1)) * sum(r * r for r in rank_sums) - 3.0 * n * (k + 1)
    correction = 1 - tie_term / (n * (k ** 3 - k))
    if correction <= 0: return {'n': n, 'k': k, 'chi2': 0.0, 'p': 1.0, 'mean_ranks': [r / n for r in rank_sums]}
    q /= correction
    return {'n': n, 'k': k, 'chi2': q, 'df': k - 1, 'p': chi2_sf(q, k - 1), 'mean_ranks': [r / n for r in rank_sums]}


def holm(pvalues):
    """Holm-Bonferroni step-down adjusted p-values (same order as input; None stays None)."""
    idx = [i for i, p in enumerate(pvalues) if p is not None]
    order = sorted(idx, key=lambda i: pvalues[i]); m = len(order); adjusted = [None] * len(pvalues); running = 0.0
    for rank, i in enumerate(order):
        running = max(running, min(1.0, (m - rank) * pvalues[i])); adjusted[i] = running
    return adjusted

# ----------------------------------------------------------------------------- self-test against published values
def self_test():
    checks = [
        ('I_0.5(2,3) = 0.6875', betainc(2, 3, 0.5), 0.6875, 1e-9),
        ('t_0.975,4 = 2.7764 (t table)', t_quantile(0.975, 4), 2.7764, 5e-4),
        ('t_0.975,9 = 2.2622 (t table)', t_quantile(0.975, 9), 2.2622, 5e-4),
        ('t_0.975,29 = 2.0452 (t table)', t_quantile(0.975, 29), 2.0452, 5e-4),
        ('chi2 sf(3.841,1) = 0.05', chi2_sf(3.841, 1), 0.05, 2e-4),
        ('chi2 sf(9.488,4) = 0.05', chi2_sf(9.488, 4), 0.05, 2e-4),
        ('chi2 sf(8,2) = e^-4', chi2_sf(8, 2), math.exp(-4), 1e-9),
        ('Wilcoxon n=10 all positive p = 2/1024', wilcoxon_exact(list(range(1, 11)))['p'], 2 / 1024, 1e-12),
        ('Wilcoxon n=10 T-=8 two-sided p = 0.04883 (exact table)', wilcoxon_exact([-1, -3, -4, 2, 5, 6, 7, 8, 9, 10])['p'], 0.048828125, 1e-9),
        ('Friedman perfect ranking n=4,k=3: Q=8', friedman([[1, 2, 3]] * 4)['chi2'], 8.0, 1e-9),
        ('Holm (0.01,0.04,0.03) -> (0.03,0.06,0.06)', holm([0.01, 0.04, 0.03]), [0.03, 0.06, 0.06], 1e-12),
    ]
    ok = True
    for name, got, want, tol in checks:
        good = all(abs(g - w) <= tol for g, w in zip(got, want)) if isinstance(want, list) else abs(got - want) <= tol
        ok &= good
        print(('PASS ' if good else 'FAIL ') + name + f'  (got {got})')
    if not ok: raise SystemExit('statistics self-test failed; refusing to analyse')
    return checks

# ----------------------------------------------------------------------------- analysis
def num(v):
    try: return float(v)
    except (TypeError, ValueError): return float('nan')


def load(name):
    with open(EVAL / name, newline='', encoding='utf-8') as f:
        return list(csv.DictReader(f))


def series(rows, variant, metric, group='main', factor=None, level=None):
    out = {}
    for r in rows:
        if r['group'] == group and r['variant'] == variant and (factor is None or r['factor'] == factor) and (level is None or r['level'] == level):
            out[int(r['seed'])] = num(r.get(metric))
    return out


def aligned(x, y):
    seeds = sorted(set(x) & set(y)); return [x[s] for s in seeds], [y[s] for s in seeds]


def fmt(v, digits=2):
    if v is None or (isinstance(v, float) and math.isnan(v)): return 'n/a'
    if isinstance(v, float) and math.isinf(v): return '∞'
    if abs(v) >= 1000: return f'{v:,.0f}'
    return f'{v:.{digits}f}'


def ci(d, digits=2, low=None, high=None):
    """mean [95% CI]; the displayed interval is clipped to the metric's natural range (low/high) when given.
    Raw (unclipped) intervals stay in statistics.json."""
    if d.get('n', 0) == 0: return 'n/a'
    if d['n'] == 1: return fmt(d['mean'], digits)
    lo, hi = d['ci95_low'], d['ci95_high']
    if low is not None: lo = max(low, lo)
    if high is not None: hi = min(high, hi)
    return f"{fmt(d['mean'], digits)} [{fmt(lo, digits)}, {fmt(hi, digits)}]"


def bounds(metric):
    """Natural range used only for display clipping: fractions in [0, 1], other metrics non-negative."""
    if metric in ('head_battery_advantage',): return (None, None)
    if any(k in metric for k in ('coverage', 'fraction', 'ratio', 'replication')): return (0.0, 1.0)
    return (0.0, None)


def pfmt(p):
    if p is None or math.isnan(p): return 'n/a'
    return '<0.001' if p < 0.001 else f'{p:.3f}'


MAIN_METRICS = [
    ('coverage', 'Coverage: survivors with ≥1 record at rescuer (fraction)'),
    ('coverage_unvisited_shelters', 'Coverage of survivors in shelters the boat did not visit'),
    ('coverage_fresh_30min', 'Survivors with a record ≤30 min old at rescuer departure'),
    ('rescuer_contacted_fraction', 'Survivors the rescuer was directly linked to'),
    ('sos_delivery_ratio', 'SOS delivered / SOS attempted'),
    ('sos_attempted', 'SOS attempted (count)'), ('sos_stored', 'SOS durably stored at origin'), ('sos_delivered', 'SOS delivered'),
    ('sos_delivered_via_relay', 'SOS delivered by a phone other than the origin'),
    ('sos_latency_after_arrival_median_min', 'SOS latency after rescuer arrival, median of run (min)'),
    ('sos_replication_at_rescuer_arrival', 'Mean fraction of survivor phones holding each SOS at rescuer arrival'),
    ('freshness_median_min', 'Age of newest record per reached survivor, median (min)'),
    ('freshness_p90_min', 'Age of newest record per reached survivor, 90th percentile (min)'),
    ('sync_sessions', 'Sync sessions started'), ('sync_complete_fraction', 'Sessions completed both directions (fraction)'),
    ('sync_bytes_total', 'Total sync bytes (all phones)'), ('records_stored_by_sync', 'Records newly stored via sync (all phones)'),
    ('sync_bytes_per_stored_record', 'Sync bytes per newly stored record'), ('invalid_rejections', 'Downloaded records the receiver had to reject (baseline fairness check)'),
    ('capacity_rejections', 'Inserts rejected for capacity'), ('skipped_unretainable', 'Unretainable records skipped (re-download avoided)'),
]
MAIN_VARIANTS = ['MESH_HYBRID', 'MESH_CHECKLIST', 'DIRECT_ONLY', 'MESH_CAP64', 'MESH_CAP15', 'MESH_BLE_ONLY', 'MESH_ALL_SHELTERS', 'DIRECT_ONLY_ALL_SHELTERS']
HYPOTHESES = [
    ('H1', 'Mesh improves coverage over direct-only collection (boat reaches 2/5 shelters)', 'DIRECT_ONLY', 'MESH_HYBRID', 'coverage'),
    ('H2', 'Mesh improves SOS delivery ratio over direct-only', 'DIRECT_ONLY', 'MESH_HYBRID', 'sos_delivery_ratio'),
    ('H3', 'Mesh improves coverage in unvisited shelters over direct-only', 'DIRECT_ONLY', 'MESH_HYBRID', 'coverage_unvisited_shelters'),
    ('H4', 'Mesh improves fresh (≤30 min) coverage over direct-only', 'DIRECT_ONLY', 'MESH_HYBRID', 'coverage_fresh_30min'),
    ('H5', 'Mesh improves coverage over direct-only when the boat reaches all shelters', 'DIRECT_ONLY_ALL_SHELTERS', 'MESH_ALL_SHELTERS', 'coverage'),
    ('H6', 'Store cap 15 (vs 512) changes coverage', 'MESH_HYBRID', 'MESH_CAP15', 'coverage'),
    ('H7', 'Store cap 15 (vs 512) changes SOS delivery ratio', 'MESH_HYBRID', 'MESH_CAP15', 'sos_delivery_ratio'),
    ('H8', 'Store cap 64 (vs 512) changes coverage', 'MESH_HYBRID', 'MESH_CAP64', 'coverage'),
    ('H9', 'Disabling Wi-Fi Direct changes coverage', 'MESH_HYBRID', 'MESH_BLE_ONLY', 'coverage'),
    ('H10', 'Checklist-only (vs hybrid) changes total sync bytes', 'MESH_HYBRID', 'MESH_CHECKLIST', 'sync_bytes_total'),
    ('H11', 'Checklist-only (vs hybrid) changes records stored via sync', 'MESH_HYBRID', 'MESH_CHECKLIST', 'records_stored_by_sync'),
    ('H12', 'Checklist-only (vs hybrid) changes median freshness', 'MESH_HYBRID', 'MESH_CHECKLIST', 'freshness_median_min'),
]
STRATEGY_METRICS = [
    ('mean_heads', 'Mean number of heads'), ('mean_singleton_heads', 'Mean singleton heads (no members)'), ('member_fraction', 'Phone-samples in MEMBER role'),
    ('role_changes_per_node_hour', 'Head-pointer changes per phone-hour'), ('head_battery_advantage', 'Head battery minus population battery (points)'),
    ('probes_per_node_hour', 'Offline probes per phone-hour (uncoordinated = 60)'), ('control_messages_per_node_hour', 'Control messages per phone-hour'),
]
STRATEGIES = ['CUSTOM_LOCAL_WEIGHTED_V1', 'G_DMAC_V1', 'MOBIC_V1', 'PASSIVE_CLUSTERING_V1', 'HEED_INSPIRED_V1']
SHORT = {'CUSTOM_LOCAL_WEIGHTED_V1': 'Custom', 'G_DMAC_V1': 'G-DMAC', 'MOBIC_V1': 'MOBIC', 'PASSIVE_CLUSTERING_V1': 'Passive', 'HEED_INSPIRED_V1': 'HEED-insp.'}


def analyse():
    checks = self_test()
    flood, strat = load('raw-flood-runs.csv'), load('raw-strategy-runs.csv')
    manifest = json.loads((EVAL / 'run-manifest.json').read_text(encoding='utf-8'))
    stats = {'self_test': [c[0] for c in checks], 'manifest': manifest, 'main': {}, 'hypotheses': [], 'sensitivity': [], 'strategies': {}}
    md = ['# Simulation results (generated — do not edit by hand)', '',
          f"Generated by `scripts/evaluation-stats.py` from `raw-flood-runs.csv` / `raw-strategy-runs.csv` (run manifest: {manifest['runs']} runs, finished {manifest['finished']}, sources SHA-256 `{manifest['sources_combined_sha256'][:16]}…`).",
          '**SIMULATION results under stated model assumptions — not field measurements.** Method, metric definitions and threats to validity: [methodology.md](methodology.md). Interpretation: [evaluation.md](evaluation.md).', '',
          "Notation: mean [95% confidence interval of the mean, Student t], n = number of seeds. Displayed intervals are clipped to each metric's natural range (fractions to [0, 1], counts to ≥ 0); unclipped intervals are in `statistics.json`. Paired tests compare the same seeds (same geography and movement).", '']
    # Table 1
    md += ['## Table 1 — Flood scenario, main variants (n = 10 seeds each)', '', '| Metric | ' + ' | '.join(MAIN_VARIANTS) + ' |', '|---|' + '---|' * len(MAIN_VARIANTS)]
    for metric, label in MAIN_METRICS:
        cells = []
        for v in MAIN_VARIANTS:
            d = describe(list(series(flood, v, metric).values())); stats['main'].setdefault(v, {})[metric] = d; lo, hi = bounds(metric); cells.append(ci(d, 3 if hi == 1.0 else 1, lo, hi))
        md.append(f'| {label} (`{metric}`) | ' + ' | '.join(cells) + ' |')
    # Table 2
    rows = []
    for hid, text, a, b, metric in HYPOTHESES:
        x, y = aligned(series(flood, a, metric), series(flood, b, metric)); r = paired(x, y); r.update({'id': hid, 'claim': text, 'baseline': a, 'treatment': b, 'metric': metric}); rows.append(r)
    adj = holm([r.get('p_wilcoxon') for r in rows])
    for r, p in zip(rows, adj): r['p_wilcoxon_holm'] = p
    stats['hypotheses'] = rows
    md += ['', '## Table 2 — Planned paired comparisons (treatment − baseline, same seeds)', '',
           'Two-sided tests. Primary test: exact Wilcoxon signed-rank (no normality assumption), Holm-adjusted across H1–H12; paired t-test and Cohen\'s d_z reported for reference. With n = 10 the smallest attainable exact two-sided Wilcoxon p is 0.002.', '',
           '| ID | Claim | Metric | n | Mean difference [95% CI] | d_z | p (t) | p (Wilcoxon) | p (Holm) |', '|---|---|---|---|---|---|---|---|---|']
    for r in rows:
        diff = f"{fmt(r.get('mean_diff'), 3)} [{fmt(r.get('ci95_low'), 3)}, {fmt(r.get('ci95_high'), 3)}]" if 'mean_diff' in r else 'n/a'
        md.append(f"| {r['id']} | {r['claim']} | `{r['metric']}` | {r['n']} | {diff} | {fmt(r.get('dz'))} | {pfmt(r.get('p_t'))} | {pfmt(r.get('p_wilcoxon'))} | {pfmt(r.get('p_wilcoxon_holm'))} |")
    # Table 3 sensitivity
    md += ['', '## Table 3 — One-factor-at-a-time sensitivity (n = 5 seeds per cell; all other parameters at baseline)', '',
           '| Factor | Level | Mesh coverage | Direct-only coverage | Mesh − direct [95% CI] | Mesh SOS ratio | Direct SOS ratio | Mesh fresh ≤30 min |', '|---|---|---|---|---|---|---|---|']
    levels = []
    for r in flood:
        if r['group'] == 'sensitivity' and (r['factor'], r['level']) not in levels: levels.append((r['factor'], r['level']))
    baseline = {'ble_bytes_per_second': '5000', 'ble_range_m': '40', 'wifi_range_m': '80', 'mover_fraction': '0.2', 'survivors': '30'}
    for factor in baseline:
        md.append(f"| {factor} | **{baseline[factor]} (baseline, seeds 1–5 of main)** | " + ' | '.join([
            ci(describe([v for s, v in series(flood, 'MESH_HYBRID', 'coverage').items() if s <= 5]), 3, 0, 1),
            ci(describe([v for s, v in series(flood, 'DIRECT_ONLY', 'coverage').items() if s <= 5]), 3, 0, 1),
            '—', ci(describe([v for s, v in series(flood, 'MESH_HYBRID', 'sos_delivery_ratio').items() if s <= 5]), 3, 0, 1),
            ci(describe([v for s, v in series(flood, 'DIRECT_ONLY', 'sos_delivery_ratio').items() if s <= 5]), 3, 0, 1),
            ci(describe([v for s, v in series(flood, 'MESH_HYBRID', 'coverage_fresh_30min').items() if s <= 5]), 3, 0, 1)]) + ' |')
        for f, level in levels:
            if f != factor: continue
            mesh = series(flood, 'MESH_HYBRID', 'coverage', 'sensitivity', f, level); direct = series(flood, 'DIRECT_ONLY', 'coverage', 'sensitivity', f, level)
            x, y = aligned(direct, mesh); p = paired(x, y)
            entry = {'factor': f, 'level': level, 'mesh_coverage': describe(list(mesh.values())), 'direct_coverage': describe(list(direct.values())), 'paired': p,
                     'mesh_sos_ratio': describe(list(series(flood, 'MESH_HYBRID', 'sos_delivery_ratio', 'sensitivity', f, level).values())),
                     'direct_sos_ratio': describe(list(series(flood, 'DIRECT_ONLY', 'sos_delivery_ratio', 'sensitivity', f, level).values())),
                     'mesh_fresh30': describe(list(series(flood, 'MESH_HYBRID', 'coverage_fresh_30min', 'sensitivity', f, level).values()))}
            stats['sensitivity'].append(entry)
            diff = f"{fmt(p.get('mean_diff'), 3)} [{fmt(p.get('ci95_low'), 3)}, {fmt(p.get('ci95_high'), 3)}]" if 'mean_diff' in p else 'n/a'
            md.append(f"| {f} | {level} | {ci(entry['mesh_coverage'], 3, 0, 1)} | {ci(entry['direct_coverage'], 3, 0, 1)} | {diff} | {ci(entry['mesh_sos_ratio'], 3, 0, 1)} | {ci(entry['direct_sos_ratio'], 3, 0, 1)} | {ci(entry['mesh_fresh30'], 3, 0, 1)} |")
    # Table 4 strategies
    md += ['', '## Table 4 — Cluster strategies (all five on identical contacts within each run; n = 10 seeds per scenario)', '',
           'Friedman test across the five strategies (blocks = seeds). For the flood scenario, pairwise exact Wilcoxon tests (Holm-adjusted over the 10 pairs) are given in `statistics.json`.', '']
    for scenario in ['FLOOD', 'STATIC', 'JOIN', 'LEAVE', 'PARTITION']:
        md += [f'### {scenario}', '', '| Metric | ' + ' | '.join(SHORT[s] for s in STRATEGIES) + ' | Friedman χ² (df 4) | p |', '|---|' + '---|' * (len(STRATEGIES) + 2)]
        scen = {}
        for metric, label in STRATEGY_METRICS:
            per = {s: {int(r['seed']): num(r[metric]) for r in strat if r['scenario'] == scenario and r['strategy'] == s} for s in STRATEGIES}
            seeds = sorted(set.intersection(*[set(v) for v in per.values()])) if all(per.values()) else []
            fr = friedman([[per[s][seed] for s in STRATEGIES] for seed in seeds])
            desc = {s: describe(list(per[s].values())) for s in STRATEGIES}
            pairwise = []
            if scenario == 'FLOOD':
                pairs = [(i, j) for i in range(5) for j in range(i + 1, 5)]
                res = [paired([per[STRATEGIES[i]][s] for s in seeds], [per[STRATEGIES[j]][s] for s in seeds]) for i, j in pairs]
                adj = holm([r.get('p_wilcoxon') for r in res])
                for (i, j), r, p in zip(pairs, res, adj): pairwise.append({'a': STRATEGIES[i], 'b': STRATEGIES[j], 'mean_diff_b_minus_a': r.get('mean_diff'), 'p_wilcoxon': r.get('p_wilcoxon'), 'p_holm': p})
            scen[metric] = {'describe': desc, 'friedman': fr, 'pairwise': pairwise}
            lo, hi = bounds(metric); identical = len({round(desc[s].get('mean', 0), 9) for s in STRATEGIES}) == 1 and metric == 'control_messages_per_node_hour'
            test = '— | identical by design (periodic heartbeats per link)' if identical else f"{fmt(fr.get('chi2'))} | {pfmt(fr.get('p'))}"
            md.append(f'| {label} | ' + ' | '.join(ci(desc[s], 2, lo, hi) for s in STRATEGIES) + f" | {test} |")
        stats['strategies'][scenario] = scen; md.append('')
    md += ['## Reproduce', '', '```powershell', '. .\\scripts\\env.ps1',
           '.\\gradlew.bat --no-daemon :engine:testDebugUnitTest --tests org.mrbean.engine.sim.SimulationReportTest -Pmrbean.sim.out=<ABSOLUTE>/docs/evaluation --rerun',
           'python scripts\\evaluation-stats.py', 'python scripts\\evaluation-charts.py', '```', '']
    (EVAL / 'simulation-results.md').write_text('\n'.join(md), encoding='utf-8')
    (EVAL / 'statistics.json').write_text(json.dumps(stats, indent=1, default=lambda o: None if isinstance(o, float) and math.isnan(o) else str(o)), encoding='utf-8')
    print('Wrote simulation-results.md and statistics.json')


if __name__ == '__main__':
    if '--self-test' in sys.argv: self_test()
    else: analyse()
