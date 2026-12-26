#!/usr/bin/env python3
"""List sustained stalls: stalls.py DIR [SCENARIO_PREFIX] [MIN_TICKS]. A stall is <0.6 blocks net per 10 ticks with the target >5 away."""
import collections
import csv
import glob
import math
import os
import sys


def main():
    root = sys.argv[1]
    prefix = sys.argv[2] if len(sys.argv) > 2 else ""
    minimum = int(sys.argv[3]) if len(sys.argv) > 3 else 40
    for path in sorted(glob.glob(os.path.join(root, prefix + "*.csv"))):
        if path.endswith(".map.csv"):
            continue
        mobs = collections.defaultdict(list)
        with open(path) as handle:
            for row in csv.DictReader(handle):
                mobs[row["mob"]].append(row)
        for mob, rows in mobs.items():
            at = [(float(r["x"]), float(r["y"]), float(r["z"])) for r in rows]
            gap = [math.hypot(float(r["px"]) - p[0], float(r["pz"]) - p[2]) for r, p in zip(rows, at)]
            run, best, end = 0, 0, 0
            for i in range(10, len(rows)):
                still = math.hypot(at[i][0] - at[i - 10][0], at[i][2] - at[i - 10][2]) < 0.6 and gap[i] > 5
                run = run + 1 if still else 0
                if run > best:
                    best, end = run, i
            if best >= minimum:
                print("%-22s mob %-3s %4d ticks to t=%-4s at %6.2f %5.2f %6.2f gap %5.1f %s" % (
                    os.path.basename(path)[:-4], mob, best, rows[end]["t"], *at[end], gap[end], rows[end]["state"]))


if __name__ == "__main__":
    main()
