#!/usr/bin/env python3
"""Makes sense of roam.csv, the table the soak scenario "roam" writes: how a band without a camp moves.

    python3 tools/roam/measure.py [--each] run/roam.csv [more.csv ...]

still     share of the time a body moves less than 0.4 blocks in a second, without a target
idle      longest stretch, in seconds, in which somebody stays within 3 blocks of one spot (median and worst over bodies)
turns     sharp turns (over 100 degrees between one walked 2 s stretch and the next) a minute of walking
near      median distance to the nearest companion, while the band is on its way
packed    share of samples on the way with a companion within 1.5 blocks
spread    median distance from the middle of the band, on the way
straight  net distance over the distance walked, in windows of 60 s with at least 20 blocks walked
hour      blocks from where they were 5 minutes before, on average (what "getting anywhere" means)
together  share of starts after standing 3 s or more that fall into the same second as somebody else's
"""
import collections, csv, math, statistics, sys


def bands(path):
    table = collections.defaultdict(lambda: collections.defaultdict(dict))
    with open(path) as file:
        for row in csv.DictReader(file):
            table[row["group"]][row["id"]][int(row["tick"])] = row
    return table


def measure(bodies):
    out = collections.defaultdict(list)
    spots = {body: {t: (float(r["x"]), float(r["z"])) for t, r in rows.items()} for body, rows in bodies.items()}
    busy = {body: {t for t, r in rows.items() if r["target"]} for body, rows in bodies.items()}
    starts = collections.Counter()
    began = []
    for body, at in spots.items():
        ticks = sorted(at)
        if len(ticks) < 60: continue
        stood = 0
        anchor, since, longest = None, None, 0
        for a, b in zip(ticks, ticks[1:]):
            if b - a != 20: stood, anchor = 0, None; continue
            step = math.dist(at[a], at[b])
            if b not in busy[body]:
                out["still"].append(step < 0.4)
            if anchor is None or math.dist(anchor, at[b]) > 3 or b in busy[body]: anchor, since = at[b], b
            longest = max(longest, (b - since) / 20)
            if step < 0.4: stood += 1
            else:
                if stood >= 3: starts[b] += 1; began.append(b)
                stood = 0
        out["idle"].append(longest)
        last, walked, turns = None, 0, 0
        for t in ticks:
            if t % 40 or t - 40 not in at or t in busy[body]: last = None if t % 40 == 0 else last; continue
            move = (at[t][0] - at[t - 40][0], at[t][1] - at[t - 40][1])
            if math.hypot(*move) < 1.5: continue
            walked += 2
            heading = math.atan2(move[1], move[0])
            if last is not None and abs(math.remainder(heading - last, 2 * math.pi)) > math.radians(100): turns += 1
            last = heading
        out["walked"].append(walked); out["turned"].append(turns)
        for t in ticks:
            if t % 1200 == 0 and all(t - s in at for s in range(0, 1201, 20)):
                path = sum(math.dist(at[t - s], at[t - s - 20]) for s in range(0, 1200, 20))
                if path >= 20: out["straight"].append(math.dist(at[t], at[t - 1200]) / path)
            if t % 600 == 0 and t - 6000 in at: out["hour"].append(math.dist(at[t], at[t - 6000]))
    out["together"] = [starts[t] > 1 for t in began]
    everywhen = sorted({t for at in spots.values() for t in at})
    for t in everywhen:
        there = {body: at[t] for body, at in spots.items() if t in at}
        moving = [b for b in there if t - 20 in spots[b] and math.dist(spots[b][t - 20], there[b]) >= 1.0 and t not in busy[b]]
        if len(there) < 2 or len(moving) * 2 < len(there): continue
        middle = (statistics.fmean(p[0] for p in there.values()), statistics.fmean(p[1] for p in there.values()))
        for b, p in there.items():
            nearest = min(math.dist(p, q) for c, q in there.items() if c != b)
            out["near"].append(nearest); out["packed"].append(nearest < 1.5); out["spread"].append(math.dist(p, middle))
    return out


def line(name, out):
    mean = lambda key: statistics.fmean(out[key]) if out[key] else float("nan")
    median = lambda key: statistics.median(out[key]) if out[key] else float("nan")
    minutes = sum(out["walked"]) / 60
    return (f"{name:28} still {mean('still'):4.0%}  idle {median('idle'):4.0f}/{max(out['idle'], default=0):4.0f} s  turns {sum(out['turned']) / minutes if minutes else 0:4.1f}/min  "
            f"near {median('near'):4.1f}  packed {mean('packed'):4.0%}  spread {median('spread'):4.1f}  straight {mean('straight'):.2f}  5 min {mean('hour'):4.0f}  together {mean('together'):4.0%}")


if __name__ == "__main__":
    each = "--each" in sys.argv
    total = collections.defaultdict(lambda: collections.defaultdict(list))
    for path in (a for a in sys.argv[1:] if not a.startswith("--")):
        for group, bodies in bands(path).items():
            rows = [r for b in bodies.values() for r in b.values()]
            kind = rows[0].get("tier", "") or "all"
            out = measure(bodies)
            spent = collections.Counter(r["objective"] for r in rows)
            if each: print(line(f"{kind} {group} x{len(bodies)}", out), dict(spent))
            for key, values in out.items():
                total["all"][key] += values
                if kind != "all": total[kind][key] += values
    for kind, out in sorted(total.items()): print(line(kind, out))
