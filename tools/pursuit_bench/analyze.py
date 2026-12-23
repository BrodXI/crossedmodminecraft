#!/usr/bin/env python3
"""Score raw PursuitBenchmark telemetry. Usage: analyze.py LABEL=DIR [LABEL=DIR ...] [--json FILE]

All pursuit metrics cover the *chase phase* only: ticks 10+ while the pursuer is farther than
CONTACT blocks from its quarry, so standing next to a caught player is never scored as a stall.
"""
import csv, json, math, sys
from collections import defaultdict
from pathlib import Path

CONTACT = 2.5
CATCH = 2.0
NOMINAL = 0.2614  # Named steady ground speed at pursuit pace 1.16, blocks/tick


def percentile(values, q):
    values = sorted(values)
    return values[min(len(values) - 1, int(q * len(values)))] if values else 0.0


def load(path):
    actors, ticks = defaultdict(list), {}
    with open(path) as handle:
        for r in csv.DictReader(handle):
            t = int(r["t"])
            actors[int(r["mob"])].append((t, float(r["x"]), float(r["y"]), float(r["z"]), int(r["ground"]),
                                          float(r["px"]), float(r["py"]), float(r["pz"]), r["state"],
                                          int(r["probes"]), int(r["jumps"]), int(r["target"])))
            ticks[t] = float(r["mspt"])
    return actors, [ticks[t] for t in sorted(ticks)]


def score_actor(rows, elevated):
    chase = moving = stops = stop_ticks = slow = reversals = stuck = 0
    path = turn = 0.0
    stuck_lengths, catch, near = [], None, 0
    speeds, headings, efficiency = [], [], []
    stopped = 0
    stuck_run = 0
    fell = False
    for i in range(1, len(rows)):
        t, x, y, z, ground, px, py, pz = rows[i][:8]
        lx, lz = rows[i - 1][1], rows[i - 1][3]
        gap = math.hypot(px - x, pz - z)
        if elevated and y < 25:
            fell = True
        if catch is None and gap <= CATCH and abs(py - y) <= 1.5:
            catch = t
        if gap <= 6 and abs(py - y) <= 3:
            near += 1
        speed = math.hypot(x - lx, z - lz)
        if t < 10 or gap <= CONTACT and abs(py - y) <= 1.5:
            stopped = 0
            stuck_run = 0
            continue
        chase += 1
        path += speed
        speeds.append(speed)
        if speed < 0.04:
            stop_ticks += 1
            stopped += 1
            if stopped == 3:
                stops += 1
        else:
            stopped = 0
        if speed < 0.5 * NOMINAL:
            slow += 1
        if speed > 0.05 and i > 1:
            ox, oz = lx - rows[i - 2][1], lz - rows[i - 2][3]
            if math.hypot(ox, oz) > 0.05:
                delta = abs(math.degrees(math.atan2(ox * (z - lz) - oz * (x - lx), ox * (x - lx) + oz * (z - lz))))
                turn += delta
                moving += 1
        if i >= 5 and speed > 0.05:
            back = rows[i - 5]
            prior = rows[i - 4]
            ax, az = prior[1] - back[1], prior[3] - back[3]
            if math.hypot(ax, az) > 0.05 and (ax * (x - lx) + az * (z - lz)) < -0.3 * math.hypot(ax, az) * speed:
                reversals += 1
        if i >= 20:
            old = rows[i - 20]
            if math.dist(old[1:4], (x, y, z)) < 0.75:
                stuck_run += 1
                if stuck_run == 1:
                    stuck += 1
                    stuck_lengths.append(20)
                else:
                    stuck_lengths[-1] += 1
            else:
                stuck_run = 0
            length = sum(math.hypot(rows[k][1] - rows[k - 1][1], rows[k][3] - rows[k - 1][3]) for k in range(i - 19, i + 1))
            if length > 1.0:
                efficiency.append(math.hypot(x - old[1], z - old[3]) / length)
    last = rows[-1]
    gaps = [math.hypot(r[5] - r[1], r[7] - r[3]) for r in rows]
    return dict(gap0=gaps[0], gap_end=sum(gaps[-20:]) / len(gaps[-20:]), caught=catch is not None, catch=catch if catch is not None else last[0], chase=chase,
                pace=sum(speeds) / len(speeds) if speeds else float("nan"), stops=stops,
                stop_pct=100 * stop_ticks / chase if chase else 0, slow_pct=100 * slow / chase if chase else 0,
                turn=turn / moving if moving else 0, reversals=reversals, stuck=stuck,
                stuck_ticks=sum(stuck_lengths) / len(stuck_lengths) if stuck_lengths else 0,
                straight=100 * sum(efficiency) / len(efficiency) if efficiency else float("nan"),
                near6=100 * near / len(rows), fell=fell, probes=last[9], jumps=last[10],
                lost=sum(1 for r in rows if not r[11]))


def mean(items):
    items = [v for v in items if not (isinstance(v, float) and math.isnan(v))]
    return sum(items) / len(items) if items else float("nan")


def score_dir(directory):
    groups = defaultdict(lambda: ([], []))
    for path in sorted(Path(directory).glob("*.csv")):
        if path.name.endswith(".map.csv"):
            continue
        actors, ticks = load(path)
        name = path.stem.rsplit("-", 1)[0]
        groups[name][0].extend(score_actor(rows, name.startswith("canopy")) for rows in actors.values())
        groups[name][1].extend(ticks[20:])
    result = {}
    for name, (scores, ticks) in groups.items():
        row = {key: mean([float(s[key]) for s in scores]) for key in scores[0]}
        row.update(n=len(scores), caught=100 * row["caught"], fell=100 * row["fell"],
                   mspt=mean(ticks), p95=percentile(ticks, .95), p99=percentile(ticks, .99))
        result[name] = row
    return result


COLUMNS = [("gap0", "gap0", 1), ("gap_end", "gapEnd", 1), ("caught", "catch%", 0), ("catch", "tCatch", 0), ("pace", "pace", 3), ("straight", "strt%", 1),
           ("stops", "stops", 2), ("stop_pct", "stop%", 1), ("slow_pct", "slow%", 1), ("turn", "deg/t", 1),
           ("reversals", "rev", 1), ("stuck", "stuck", 2), ("stuck_ticks", "stkT", 0), ("near6", "near6%", 0),
           ("fell", "fell%", 0), ("jumps", "pkour", 1), ("probes", "probe", 0), ("mspt", "mspt", 2), ("p95", "p95", 1), ("p99", "p99", 1)]


def main():
    args, out = sys.argv[1:], None
    if "--json" in args:
        at = args.index("--json")
        out = args[at + 1]
        del args[at:at + 2]
    arms = {a.split("=", 1)[0]: score_dir(a.split("=", 1)[1]) for a in args}
    print(f"{'scenario':<15}{'arm':<9}{'n':>3} " + "".join(f"{c[1]:>8}" for c in COLUMNS))
    for name in sorted({n for arm in arms.values() for n in arm}):
        for label, rows in arms.items():
            if name in rows:
                r = rows[name]
                print(f"{name:<15}{label:<9}{r['n']:>3} " + "".join(f"{r[k]:>8.{d}f}" for k, _, d in COLUMNS))
    if out:
        Path(out).write_text(json.dumps(arms, indent=1))


if __name__ == "__main__":
    main()
