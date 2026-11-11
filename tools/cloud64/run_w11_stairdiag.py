#!/usr/bin/env python3
"""Read-only W11 actor/stair admission witness. Ephemeral GitHub-hosted only.

The production ``src`` tree must exactly match the qualified 968bb06 source.
This script adds no behavior, movement, fixture, or planner permission changes.
It layers a bounded observational CSV onto the existing source-locked W11
observer, so the original 480-tick result is still independently qualified.
This run is diagnostic ONLY: instrumentation overhead must not be used as a
performance A/B claim.
"""
import argparse
import csv
from pathlib import Path
import subprocess

import run_w11 as w11

SOURCE = "968bb06978dc7414aa69bafdcdb0f5e2c4287b7e"
SOURCE_TREE = "4c33601ee6f287b2e0bfbacaeabb0d32ee26bc6f"
DIAG_NAME = "w11-stair-diagnostic.csv"


def assert_source_identical():
    # GitHub checkout is shallow and may not contain the old commit object.
    # A Git tree object name is content-addressed, so checking HEAD:src
    # against this exact historical tree proves identical source bytes
    # without a network fetch or a weakened filename/line-count heuristic.
    tree = subprocess.check_output(
        ["git", "rev-parse", "HEAD:src"], cwd=w11.ROOT, text=True
    ).strip()
    w11.check(tree == SOURCE_TREE,
              "W11 diagnostic requires exact 968bb06 source Git tree")


def patches():
    assert_source_identical()
    paths, sites = w11.patches()
    observer = w11.AI / "W11PerfTelemetry.java"
    original = paths[observer]
    revised = w11.once(original,
        "    private static final int[] REVERSALS = new int[MAX];",
        """    private static final int[] REVERSALS = new int[MAX];
    // Diagnostic only. No per-tick file IO; original observer caps the frames.
    private static final java.util.List<String> STAIR_ROWS = new java.util.ArrayList<>();""")
    revised = w11.once(revised,
        "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);",
        """            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);
            // Nearby original actor's actual navigation + exact Goal state;
            // no actor AI, velocity, path or terrain is changed by this read.
            if (f < MATCHED_TICKS && f % 10 == 0 &&
                    ((X[f][i] >= 12.0 && X[f][i] <= 19.5
                        && Z[f][i] >= -16.0 && Z[f][i] <= 16.0)
                        || i == 39)) {
                String goal64 = java.util.Base64.getEncoder().encodeToString(
                    named.getTraversalGoal().getDebugStateKey().getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));
                STAIR_ROWS.add("actor," + TICK[f] + "," + i + ","
                    + X[f][i] + "," + Y[f][i] + "," + Z[f][i] + ","
                    + GROUND[f][i] + "," + named.getBuildBlocksAvailable() + ","
                    + named.getNavigation().isIdle() + ","
                    + (named.getNavigation().getCurrentPath() != null) + ","
                    + goal64);
            }""")
    revised = w11.once(revised,
        "        startedNanos = 0;\n    }\n    public static void dump() {",
        """        // Exact original lower staging was cleared x<=17, y77..90.
        // Cobblestone below is therefore genuinely placed after activation;
        // include the x15..17 near-wall support region every 10 ticks.
        if (f < MATCHED_TICKS && f % 10 == 0) {
            for (int sx = 15; sx <= 17; sx++)
                for (int sy = 77; sy <= 83; sy++)
                    for (int sz = -15; sz <= 15; sz++) {
                        net.minecraft.util.math.BlockPos at =
                            new net.minecraft.util.math.BlockPos(sx, sy, sz);
                        if (world.getBlockState(at).isOf(net.minecraft.block.Blocks.COBBLESTONE))
                            STAIR_ROWS.add("support," + TICK[f] + ",-1," + sx
                                + "," + sy + "," + sz + ",,,,,");
                    }
        }
        startedNanos = 0;
    }
    public static void dump() {""")
    revised = w11.once(revised,
        '        } catch (IOException ex) { throw new IllegalStateException("W11 telemetry write failed", ex); }',
        """        } catch (IOException ex) { throw new IllegalStateException("W11 telemetry write failed", ex); }
        // Diagnostic is independent of the four original source-locked CSV
        // and close acknowledgment files; never replace or rewrite those.
        try (BufferedWriter diag = Files.newBufferedWriter(
                Path.of(System.getenv("CROSSED64_EVIDENCE_DIR"),
                        "w11-stair-diagnostic.csv"), StandardOpenOption.CREATE_NEW)) {
            diag.write("kind,tick,slot,x,y,z,ground,build_material,nav_idle,has_path,goal_b64");
            diag.newLine();
            for (String row : STAIR_ROWS) { diag.write(row); diag.newLine(); }
        } catch (IOException ex) {
            throw new IllegalStateException("W11 staircase observation write failed", ex);
        }""")
    w11.check(revised.count("w11-stair-diagnostic.csv") == 1,
              "Missing/duplicated cloud observer diagnostic target")
    paths[observer] = revised
    return paths, {**sites, "stair_observer": "read-only original actors and paid cobblestone"}


def verify_receipt():
    path = w11.EVIDENCE / "fixture" / DIAG_NAME
    w11.check(path.is_file(), "Missing W11 additional staircase diagnostic")
    with path.open(newline="", encoding="utf8") as stream:
        rows = list(csv.DictReader(stream))
    actor = [r for r in rows if r["kind"] == "actor"]
    supports = [r for r in rows if r["kind"] == "support"]
    w11.check(len(actor) >= 48 and any(r["slot"] == "39" for r in actor)
              and len({r["slot"] for r in actor}) >= 8,
              "Insufficient original near-wall Actor state observation")
    w11.check(all(r["goal_b64"] for r in actor) and
              all(0 <= int(r["slot"]) < 64 for r in actor),
              "Invalid actor stair diagnostic rows")
    print("W11_STAIR_DIAGNOSTIC_RECEIPT",
          {"actor_rows": len(actor), "support_rows": len(supports),
           "observed_actor_count": len({r["slot"] for r in actor}),
           "source": SOURCE}, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    if args.verify_only:
        _, sites = patches()
        print("W11_STAIR_DIAG_LOCKS_AND_SITES_OK", sites, SOURCE, flush=True)
    else:
        w11.run(observer_patches=patches,
                source_verifier=w11.verify_checked_out_source)
        verify_receipt()
