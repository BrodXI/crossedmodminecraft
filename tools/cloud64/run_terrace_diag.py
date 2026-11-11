#!/usr/bin/env python3
'''Ephemeral read-only terrace route diagnostic on exact 590a154; never a production source edit.'''
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys

import run_cloud64 as cloud

BASE = "590a15445f536b6346f1000f964f001b56b77337"
BASE_TREE = "58b48e3926091802d3c78a7ca0715b3be964fe6a4fe5976b190703bb32cba7a7"
GOAL = cloud.ROOT / "src/main/java/com/branrod/crossednomad/entity/ai/CrossedTraversalGoal.java"

def once(s, old, new):
    if s.count(old) != 1:
        raise RuntimeError("Unexpected diagnostic anchor: " + old)
    return s.replace(old, new, 1)

def staged_goal(source):
    source = once(source, "&& this.mob.getCommandTags().contains(GROUND_PURSUIT_DEBUG_TAG);",
        "&& (this.mob.getCommandTags().contains(GROUND_PURSUIT_DEBUG_TAG) || terraceTraceActor());")
    source = once(source, "\t\treturn progressed;\n\t}\n\n\tstatic boolean isConstructionContinuation",
        '''\t\tif (terraceTraceActor() && now % 10L == 0L && this.mob.getX() >= 12.0D
                && this.objective != null && this.objective.target() != null) {
            terraceTraceProgress(now, live, pos, delta, progressed, verticalPartialStalled);
        }
        return progressed;
    }

    private boolean terraceTraceActor() {
        var tags = this.mob.getCommandTags();
        return tags.contains("crossed_nomad.terrain_debug")
                && (tags.contains("V7M0") || tags.contains("V7M16"));
    }

    private void terraceTraceProgress(long now, Path live, Vec3d pos, Vec3d delta,
            boolean progressed, boolean suppressed) {
        if (!(this.mob.getWorld() instanceof ServerWorld world)) return;
        BlockPos feet = this.mob.getBlockPos();
        // Loaded-only, bounded 5x5x5 actual block-state snapshot, no new path probes.
        StringBuilder geometry = new StringBuilder();
        for (int dy = -1; dy <= 3; dy++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dx = -2; dx <= 2; dx++) {
                    BlockPos p = feet.add(dx, dy, dz);
                    if (!world.isChunkLoaded(new ChunkPos(p).toLong())) {
                        geometry.append(dx).append(',').append(dy).append(',').append(dz).append("=UNLOADED;");
                        continue;
                    }
                    BlockState state = world.getBlockState(p);
                    if (!state.isAir()) {
                        geometry.append(dx).append(',').append(dy).append(',').append(dz)
                                .append('=').append(state).append(';');
                    }
                }
            }
        }
        CrossedNomad.LOGGER.info("[TerraceTrace] tick={} mob={} tags={} actor={} feet={} target={} ground={} horizontalCollision={} velocity={} delta={} progressed={} suppressed={} live={} owned={} ownedRequest={} actualRequest={} adoptedPartialEnd={} exhaustedEnds={} nextProbe={} deniedUntil={} freshAt={} yielding={} state={} geometry={}",
                now, this.mob.getId(), this.mob.getCommandTags(), pos, feet,
                this.objective.target().getPos(), this.mob.isOnGround(), this.mob.horizontalCollision,
                this.mob.getVelocity(), delta, progressed, suppressed, groundPursuitPathReceipt(live),
                groundPursuitPathReceipt(this.ownedPath), this.ownedRequest, groundPursuitDebugRequestRevision(),
                this.adoptedPartialEnd, this.exhaustedPartialEnds, this.nextProbeAt, this.probeDeniedUntil,
                this.lastFreshProbeAt, isCrowdPassageYielding(), getDebugStateKey(), geometry);
    }

    static boolean isConstructionContinuation''')
    source = once(source, "? TraversalEscalation.Probe.USABLE : TraversalEscalation.Probe.FAILED;\n\t\t\t\tif (continuationPartial) {",
        '''? TraversalEscalation.Probe.USABLE : TraversalEscalation.Probe.FAILED;
                if (terraceTraceActor() && this.mob.getX() >= 12.0D) {
                    CrossedNomad.LOGGER.info("[TerraceProbe] tick={} mob={} actor={} target={} liveComplete={} complete={} usefulPartial={} exhaustedFrontier={} sharedConflict={} continuationPartial={} v3={} classified={} live={} fresh={} ownedRequest={} actualRequest={} state={}",
                            now, this.mob.getId(), this.mob.getPos(), next.position(), liveComplete, complete,
                            usefulPartial, exhaustedFrontier, sharedRouteConflict, continuationPartial, v3Selection,
                            this.lastProbe, groundPursuitPathReceipt(live), groundPursuitPathReceipt(fresh),
                            this.ownedRequest, groundPursuitDebugRequestRevision(), getDebugStateKey());
                }
                if (continuationPartial) {''')
    return source

def preflight():
    subprocess.run(["git", "diff", "--exit-code", BASE, "--", "src", "build.gradle", "gradle.properties"], cwd=cloud.ROOT, check=True)
    fixture = cloud.fixture_bytes("terrace")
    source = GOAL.read_text(encoding="utf8")
    staged = staged_goal(source)
    if cloud.sha(fixture) != cloud.SCENARIOS["terrace"][1]:
        raise RuntimeError("Fixture lock mismatch")
    return source, staged

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--verify-only", action="store_true")
    args=parser.parse_args()
    original, staged = preflight()
    print("TERRACE_DIAG_PREFLIGHT_OK", cloud.git_sha(), flush=True)
    if args.verify_only:
        return
    if os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted" or sys.platform != "linux" or Path(os.environ.get("GITHUB_WORKSPACE","")).resolve() != cloud.ROOT.resolve():
        raise RuntimeError("Cloud-only execution")
    base_receipt = cloud.active_source_receipt()
    if base_receipt["active_source_tree_sha256"] != BASE_TREE:
        raise RuntimeError("Unexpected exact production tree")
    GOAL.write_text(staged, encoding="utf8")
    try:
        cloud.run_scenario("terrace")
    finally:
        if cloud.EVIDENCE.is_dir():
            (cloud.EVIDENCE/"terrace-diagnostic-lock.json").write_text(json.dumps({
                "exact_production_base":BASE, "unmodified_source":base_receipt,
                "instrumented_source":cloud.active_source_receipt(),
                "original_goal_sha256":cloud.sha(original.encode("utf8")),
                "instrumented_goal_sha256":cloud.sha(staged.encode("utf8")),
                "fixture_sha256":cloud.SCENARIOS["terrace"][1],
                "slots":[0,16], "geometry":"loaded-only 5x5x5, every tenth tick when x>=12",
                "no_behavior_change_claim":"diagnostic logging only, no new route/probe or world mutation"
            },indent=2)+"\n",encoding="utf8")

if __name__ == "__main__":
    main()
