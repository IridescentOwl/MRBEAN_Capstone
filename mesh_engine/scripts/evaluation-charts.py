"""Render static SVG figures for docs/evaluation from the RAW per-run CSVs (standard library only).

Bars = mean over seeds; whiskers = 95 % confidence interval of the mean (Student t, same routine as
scripts/evaluation-stats.py, which is self-tested against published table values). SIMULATION results.
Usage: python scripts/evaluation-charts.py
"""
import csv, importlib.util
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
EVAL = ROOT / 'docs' / 'evaluation'
_spec = importlib.util.spec_from_file_location('evaluation_stats', ROOT / 'scripts' / 'evaluation-stats.py')
stats = importlib.util.module_from_spec(_spec); _spec.loader.exec_module(stats)

BLUE, ORANGE = '#2a78d6', '#eb6834'  # validated categorical slots 1-2 (light surface)
SURFACE, INK, INK2, GRID = '#fcfcfb', '#0b0b0b', '#52514e', '#e4e3df'
FONT = "font-family='Segoe UI, Arial, sans-serif'"


def load(name):
    with open(EVAL / name, newline='', encoding='utf-8') as f:
        return list(csv.DictReader(f))


def values(rows, metric, **where):
    return [float(r[metric]) for r in rows if all(r[k] == v for k, v in where.items()) and r[metric] not in ('NaN', '')]


def svg(width, height, body, title, subtitle):
    return (f"<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 {width} {height}' width='{width}' height='{height}' role='img' aria-label='{title}'>"
            f"<rect width='{width}' height='{height}' fill='{SURFACE}'/>"
            f"<text x='24' y='30' {FONT} font-size='17' font-weight='600' fill='{INK}'>{title}</text>"
            f"<text x='24' y='50' {FONT} font-size='12' fill='{INK2}'>{subtitle}</text>{body}</svg>")


def bar(x, y, w, h, color):
    r = min(4, w / 2, h)
    return (f"<path d='M{x:.1f},{y + h:.1f} V{y + r:.1f} Q{x:.1f},{y:.1f} {x + r:.1f},{y:.1f} H{x + w - r:.1f} "
            f"Q{x + w:.1f},{y:.1f} {x + w:.1f},{y + r:.1f} V{y + h:.1f} Z' fill='{color}'/>")


def chart(labels, series, names, colors, title, subtitle, maximum, fmt, path, reference=None, ticks=4, minimum=0.0, width=780):
    """series[s][i] = stats.describe() dict; whiskers show the 95 % CI of the mean."""
    left, top, plot_h = 70, 92, 260
    group = (width - left - 30) / len(labels)
    bw = min(34, (group - 12) / len(series))
    scale = lambda v: top + plot_h - plot_h * (v - minimum) / (maximum - minimum)
    body = []
    for t in range(ticks + 1):
        value = minimum + (maximum - minimum) * t / ticks; y = scale(value)
        body.append(f"<line x1='{left}' x2='{width - 20}' y1='{y:.1f}' y2='{y:.1f}' stroke='{GRID}' stroke-width='1'/>")
        body.append(f"<text x='{left - 8}' y='{y + 4:.1f}' text-anchor='end' {FONT} font-size='11' fill='{INK2}'>{fmt(value)}</text>")
    if minimum < 0:
        body.append(f"<line x1='{left}' x2='{width - 20}' y1='{scale(0):.1f}' y2='{scale(0):.1f}' stroke='{INK2}' stroke-width='1'/>")
    if reference:
        value, text = reference; y = scale(value)
        body.append(f"<line x1='{left}' x2='{width - 20}' y1='{y:.1f}' y2='{y:.1f}' stroke='{INK2}' stroke-width='1.5' stroke-dasharray='5 4'/>")
        body.append(f"<text x='{width - 22}' y='{y - 6:.1f}' text-anchor='end' {FONT} font-size='11' fill='{INK2}'>{text}</text>")
    for i, label in enumerate(labels):
        gx = left + group * i + (group - bw * len(series) - 2 * (len(series) - 1)) / 2
        for s, column in enumerate(series):
            d = column[i]
            if d.get('n', 0) == 0: continue
            mean = d['mean']; zero = scale(max(minimum, 0.0)); y = scale(mean); x = gx + s * (bw + 2)
            body.append(bar(x, y, bw, max(1, zero - y), colors[s]) if mean >= 0 else f"<rect x='{x:.1f}' y='{zero:.1f}' width='{bw:.1f}' height='{max(1, y - zero):.1f}' fill='{colors[s]}'/>")
            label_y = min(y, zero)
            if d['n'] > 1:
                lo, hi = scale(max(minimum, d['ci95_low'])), scale(min(maximum, d['ci95_high'])); cx = x + bw / 2
                body.append(f"<line x1='{cx:.1f}' x2='{cx:.1f}' y1='{lo:.1f}' y2='{hi:.1f}' stroke='{INK}' stroke-width='1.5'/>"
                            f"<line x1='{cx - 5:.1f}' x2='{cx + 5:.1f}' y1='{lo:.1f}' y2='{lo:.1f}' stroke='{INK}' stroke-width='1.5'/>"
                            f"<line x1='{cx - 5:.1f}' x2='{cx + 5:.1f}' y1='{hi:.1f}' y2='{hi:.1f}' stroke='{INK}' stroke-width='1.5'/>")
                label_y = min(label_y, hi)
            body.append(f"<text x='{x + bw / 2:.1f}' y='{label_y - 6:.1f}' text-anchor='middle' {FONT} font-size='11' fill='{INK}'>{fmt(mean)}</text>")
        for k, part in enumerate(label.split('\n')):
            body.append(f"<text x='{left + group * i + group / 2:.1f}' y='{top + plot_h + 18 + 14 * k:.1f}' text-anchor='middle' {FONT} font-size='11' fill='{INK2}'>{part}</text>")
    if len(series) > 1:
        lx = left
        for s, name in enumerate(names):
            body.append(f"<rect x='{lx}' y='62' width='12' height='12' rx='2' fill='{colors[s]}'/><text x='{lx + 18}' y='72' {FONT} font-size='12' fill='{INK}'>{name}</text>")
            lx += 34 + 6.5 * len(name)
    (EVAL / path).write_text(svg(width, top + plot_h + 64, ''.join(body), title, subtitle), encoding='utf-8')


def paired_diff(flood, where_a, where_b, metric='coverage', max_seed=None):
    a = {int(r['seed']): float(r[metric]) for r in flood if all(r[k] == v for k, v in where_a.items())}
    b = {int(r['seed']): float(r[metric]) for r in flood if all(r[k] == v for k, v in where_b.items())}
    seeds = [s for s in sorted(set(a) & set(b)) if max_seed is None or s <= max_seed]
    return stats.describe([a[s] - b[s] for s in seeds])


def main():
    flood = load('raw-flood-runs.csv'); strat = load('raw-strategy-runs.csv')
    d = lambda v, m: stats.describe(values(flood, m, group='main', variant=v))
    pct = lambda v: f'{v * 100:.0f}%'
    metrics = [('coverage', 'Survivors\nreached'), ('coverage_unvisited_shelters', 'Survivors in\nunvisited shelters'), ('coverage_fresh_30min', 'Survivors with data\n≤30 min old'), ('sos_delivery_ratio', 'SOS delivered\n/ attempted')]
    chart([m[1] for m in metrics], [[d('MESH_HYBRID', m[0]) for m in metrics], [d('DIRECT_ONLY', m[0]) for m in metrics]],
          ['MRBEAN mesh (store-carry-forward)', 'Direct-only collection (baseline)'], [BLUE, ORANGE],
          'Rescue boat reaches 2 of 5 shelters: mesh vs direct-only collection',
          'SIMULATION, 30 survivors, 150 min, n = 10 paired seeds; bars = mean, whiskers = 95% CI', 1.0, pct, 'fig-coverage.svg')
    chart(['Boat reaches\n2 of 5 shelters', 'Boat reaches\nall 5 shelters'],
          [[d('MESH_HYBRID', 'coverage'), d('MESH_ALL_SHELTERS', 'coverage')], [d('DIRECT_ONLY', 'coverage'), d('DIRECT_ONLY_ALL_SHELTERS', 'coverage')]],
          ['MRBEAN mesh', 'Direct-only collection'], [BLUE, ORANGE], 'Survivors reached vs rescuer route',
          'SIMULATION, n = 10 paired seeds; whiskers = 95% CI', 1.0, pct, 'fig-route.svg', width=560)
    caps = [('MESH_CAP15', '15 records\n(current DEBUG default)'), ('MESH_CAP64', '64 records'), ('MESH_HYBRID', '512 records\n(sync snapshot bound)')]
    chart([c[1] for c in caps], [[d(c[0], 'coverage') for c in caps], [d(c[0], 'sos_delivery_ratio') for c in caps]],
          ['Survivors reached', 'SOS delivered / attempted'], [BLUE, ORANGE], 'Per-phone storage cap (open decision G3)',
          'SIMULATION, 30 survivors, n = 10 paired seeds; whiskers = 95% CI', 1.0, pct, 'fig-storage-cap.svg')
    # Sensitivity: paired (mesh - direct) coverage per level, n = 5; baseline uses main seeds 1-5.
    names = {'ble_bytes_per_second': 'BLE B/s', 'ble_range_m': 'BLE range m', 'wifi_range_m': 'Wi-Fi range m', 'mover_fraction': 'Walkers', 'survivors': 'Survivors'}
    labels = ['Baseline']; cells = [paired_diff(flood, {'group': 'main', 'variant': 'MESH_HYBRID'}, {'group': 'main', 'variant': 'DIRECT_ONLY'}, max_seed=5)]
    seen = []
    for r in flood:
        if r['group'] == 'sensitivity' and (r['factor'], r['level']) not in seen: seen.append((r['factor'], r['level']))
    for factor, level in seen:
        labels.append(f'{names[factor]}\n{level}')
        cells.append(paired_diff(flood, {'group': 'sensitivity', 'variant': 'MESH_HYBRID', 'factor': factor, 'level': level}, {'group': 'sensitivity', 'variant': 'DIRECT_ONLY', 'factor': factor, 'level': level}))
    chart(labels, [cells], ['Mesh − direct'], [BLUE], 'Sensitivity: coverage gain of the mesh over direct-only collection',
          'SIMULATION, one factor varied at a time, n = 5 paired seeds per level; percentage points; whiskers = 95% CI', 1.0,
          lambda v: f'{v * 100:+.0f}' if abs(v) > 1e-9 else '0', 'fig-sensitivity.svg', minimum=-0.2, ticks=6, width=1000)
    short = ['Custom\nweighted', 'G-DMAC', 'MOBIC', 'Passive\nclustering', 'HEED-\ninspired']
    names5 = ['CUSTOM_LOCAL_WEIGHTED_V1', 'G_DMAC_V1', 'MOBIC_V1', 'PASSIVE_CLUSTERING_V1', 'HEED_INSPIRED_V1']
    s = lambda name, m: stats.describe(values(strat, m, scenario='FLOOD', strategy=name))
    chart(short, [[s(n, 'probes_per_node_hour') for n in names5]], ['Probes'], [BLUE], 'Offline internet probes per phone-hour, by cluster strategy',
          'SIMULATION flood, no internet, n = 10 seeds; dashed = every phone probes every 60 s; whiskers = 95% CI', 80, lambda v: f'{v:.0f}', 'fig-probes.svg', reference=(60, 'uncoordinated 60'))
    chart(short, [[s(n, 'head_battery_advantage') for n in names5]], ['Advantage'], [BLUE], 'Battery of cluster heads minus average battery (percentage points)',
          'SIMULATION flood, n = 10 seeds; positive = coordinator role on fuller phones; whiskers = 95% CI', 25, lambda v: f'{v:+.0f}' if abs(v) > 1e-9 else '0', 'fig-head-battery.svg', minimum=-5, ticks=6)
    chart(short, [[s(n, 'role_changes_per_node_hour') for n in names5]], ['Role changes'], [BLUE], 'Head-pointer changes per phone-hour (lower = more stable)',
          'SIMULATION flood with 20% walkers, n = 10 seeds; whiskers = 95% CI', 8, lambda v: f'{v:.1f}', 'fig-role-churn.svg')
    print('Wrote', ', '.join(sorted(p.name for p in EVAL.glob('fig-*.svg'))))


if __name__ == '__main__':
    main()
