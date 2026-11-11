#!/usr/bin/env python3
"""Bounded read-only fingerprint of admitted exact terrain requests on terrace64.

The unchanged source is staged with temporary diagnostic Java only in the cloud
runner. The original source, fixture, actor identities and scheduler remain locked.
"""
import argparse
import csv
import json
import os
from pathlib import Path
import shutil

import run_cloud64 as cloud
import run_terrace64_bounded as bounded
import run_terrace64_sitealloc as sitealloc
import run_w11 as w11

check, once = w11.check, w11.once
FILENAME = "w11-terrain-fingerprints.csv"

FIELDS = r'''
    // Diagnostic only: at most four planner grants per tick for 480 ticks.
    private static final int MAX_REQUEST_FINGERPRINTS = 4 * MATCHED_TICKS;
    private static final java.util.ArrayList<String> REQUEST_FINGERPRINTS =
            new java.util.ArrayList<>(MAX_REQUEST_FINGERPRINTS);
'''

METHODS = r'''
    /** Called only AFTER a real planner grant, BEFORE its measured planner body.
     * This observes the precise original requests without changing their return. */
    public static void terrainFingerprint(int site, com.branrod.crossednomad.entity.Crossed mob,
            TraversalObjective objective, ServerWorld world,
            boolean canConstruct, boolean canBreak, boolean canOpen,
            java.util.Set<CrossedTerrainPlanner.TerrainActionKey> failed,
            int pillarBase, double goalRange, boolean freshFailed,
            long freshTick) {
        if (!SITE_PROFILE || !active || frames >= MATCHED_TICKS) return;
        if (site != 1 && site != 2 || REQUEST_FINGERPRINTS.size() >= MAX_REQUEST_FINGERPRINTS)
            throw new IllegalStateException("Unexpected terrain fingerprint site/capacity");
        var target = objective.target();
        net.minecraft.util.math.BlockPos stand = mob.getBlockPos();
        net.minecraft.util.math.BlockPos goal = objective.position();
        // The same regional revision scheme already exists in p43GameTestSnapshot.
        // This observation is outside SITE_NS and SITE_ALLOC_BYTES.
        net.minecraft.util.math.BlockPos min = new net.minecraft.util.math.BlockPos(
                Math.min(stand.getX(), goal.getX()) - 48,
                Math.min(stand.getY(), goal.getY()) - 24,
                Math.min(stand.getZ(), goal.getZ()) - 48);
        net.minecraft.util.math.BlockPos max = new net.minecraft.util.math.BlockPos(
                Math.max(stand.getX(), goal.getX()) + 48,
                Math.max(stand.getY(), goal.getY()) + 24,
                Math.max(stand.getZ(), goal.getZ()) + 48);
        long revision = com.branrod.crossednomad.util.ParkourTerrainRevision.revision(world, min, max);
        int minChunkX = min.getX() >> 4, maxChunkX = max.getX() >> 4;
        int minChunkZ = min.getZ() >> 4, maxChunkZ = max.getZ() >> 4;
        long loadedHash = 0xcbf29ce484222325L;
        int loadedCount = 0;
        for (int cx=minChunkX; cx<=maxChunkX; cx++) {
            for (int cz=minChunkZ; cz<=maxChunkZ; cz++) {
                boolean loaded = world.isChunkLoaded(net.minecraft.util.math.ChunkPos.toLong(cx,cz));
                if (loaded) loadedCount++;
                loadedHash = (loadedHash ^ (net.minecraft.util.math.ChunkPos.toLong(cx,cz)
                            + (loaded ? 0x9e3779b97f4a7c15L : 0))) * 0x100000001b3L;
            }
        }
        long nearbyBodies = 0L;
        int nearbyCount = 0;
        for (net.minecraft.entity.Entity entity : world.iterateEntities()) {
            if (entity == mob || !(entity instanceof NamedCrewCrossedEntity) || entity.isRemoved()
                    || entity.squaredDistanceTo(mob) > 64.0D) continue;
            nearbyCount++;
            nearbyBodies ^= Long.rotateLeft(entity.getUuid().getMostSignificantBits()
                    ^ entity.getUuid().getLeastSignificantBits()
                    ^ entity.getBlockPos().asLong(), 13);
        }
        net.minecraft.util.math.Vec3d targetVelocity = target == null ? net.minecraft.util.math.Vec3d.ZERO : target.getVelocity();
        String targetUuid = target == null ? "none" : target.getUuid().toString();
        String targetCell = target == null ? "none" : cell(target.getBlockPos());
        String dimension = objective.dimension().getValue().toString();
        long failuresHash = 0L;
        for (var key : failed) failuresHash += key.hashCode();
        String row = world.getTime()+","+site+","+mob.getUuid()+","+cell(stand)
                +","+targetUuid+","+targetCell+","+cell(goal)
                +","+velocitySign(targetVelocity.x)+":"+velocitySign(targetVelocity.y)+":"+velocitySign(targetVelocity.z)
                +","+targetVelocity.x+":"+targetVelocity.y+":"+targetVelocity.z
                +","+objective.kind()+","+objective.token()+","+dimension
                +","+objective.destructiveEntryAllowed()+","+(objective.advisoryActionPos()==null ? "none" : cell(objective.advisoryActionPos()))
                +","+revision+","+loadedCount+","+Long.toUnsignedString(loadedHash)
                +","+nearbyCount+","+Long.toUnsignedString(nearbyBodies)
                +","+canConstruct+","+canBreak+","+canOpen+","+mob.getBuildBlocksAvailable()
                +","+pillarBase+","+goalRange+","+failed.size()+","+failuresHash
                +","+mob.getTraversalTargetRevision()+","+mob.getTraversalEvidenceRevision()
                +","+freshFailed+","+freshTick;
        REQUEST_FINGERPRINTS.add(row);
    }
    private static String cell(net.minecraft.util.math.BlockPos p) {
        return p.getX()+":"+p.getY()+":"+p.getZ();
    }
    private static int velocitySign(double v) {
        return v > 0.04D ? 1 : v < -0.04D ? -1 : 0;
    }
    private static String fingerprintCsv() {
        StringBuilder out = new StringBuilder("tick,site,actor_uuid,stand,target_uuid,target_cell,objective_cell,course,velocity,kind,token,dimension,destructive_entry,advisory_cell,terrain_revision,loaded_count,loaded_hash,nearby_count,nearby_hash,can_construct,can_break,can_open,materials,pillar_base,goal_range,failed_count,failed_hash,target_revision,evidence_revision,fresh_failed,fresh_probe_tick\n");
        for (String row : REQUEST_FINGERPRINTS) out.append(row).append('\n');
        return out.toString();
    }
'''


def patches():
    paths, metadata = sitealloc.patches()
    goal = paths[w11.GOAL]
    goal = once(goal, 'if (frontWallPlan == null) W11PerfTelemetry.siteBegin();',
        'if (frontWallPlan == null) {\n'
        '            W11PerfTelemetry.terrainFingerprint(1, this.mob, this.objective, world,\n'
        '                    constructionAllowed, false, exactOpeningAllowed, failures,\n'
        '                    committedPillarBaseY, exactGoalRangeSquared,\n'
        '                    this.lastProbe == TraversalEscalation.Probe.FAILED, this.lastFreshProbeAt);\n'
        '            W11PerfTelemetry.siteBegin();\n'
        '        }')
    goal = once(goal, 'W11PerfTelemetry.siteBegin();\n\t\t\tTerrainPlan alternative',
        'W11PerfTelemetry.terrainFingerprint(2, this.mob, this.objective, world,\n'
        '                    constructionAllowed, true, false, failures,\n'
        '                    committedPillarBaseY, exactGoalRangeSquared,\n'
        '                    this.lastProbe == TraversalEscalation.Probe.FAILED, this.lastFreshProbeAt);\n'
        '            W11PerfTelemetry.siteBegin();\n\t\t\tTerrainPlan alternative')
    paths[w11.GOAL] = goal

    path = w11.AI / "W11PerfTelemetry.java"
    telemetry = paths[path]
    telemetry = once(telemetry, '    private static long allocated() {', FIELDS + '\n    private static long allocated() {')
    telemetry = once(telemetry, '    public static void dump() {', METHODS + '\n    public static void dump() {')
    telemetry = once(telemetry,
        'Files.writeString(Path.of("w11-sites.json"), siteSummary(), StandardOpenOption.CREATE_NEW);',
        'Files.writeString(Path.of("w11-sites.json"), siteSummary(), StandardOpenOption.CREATE_NEW);\n'
        '            Files.writeString(Path.of("w11-terrain-fingerprints.csv"), fingerprintCsv(), StandardOpenOption.CREATE_NEW);')
    paths[path] = telemetry
    return paths, {**metadata, "fingerprint_profile":"exact-break-request-v1",
                   "fingerprint_cap":1920, "fingerprint_file":FILENAME}


def summarize(runtime, fixture_dir):
    result = sitealloc.summarize(runtime, fixture_dir)
    source = runtime / FILENAME
    check(source.is_file(), "Missing bounded fingerprint CSV")
    with source.open(encoding="utf8", newline="") as f:
        rows = list(csv.DictReader(f))
    check(len(rows) <= 4 * 480, "Fingerprint capacity exceeded")
    check(all(r["site"] in ("1","2") and r["actor_uuid"] and r["stand"] and r["target_uuid"]
              for r in rows), "Unexpected fingerprint site or missing fresh FAILED evidence")
    sites = result["site_profile"]["sites"]
    count_exact = sum(r["site"] == "1" for r in rows)
    count_break = sum(r["site"] == "2" for r in rows)
    check(count_exact == sites["TERRAIN_EXACT"]["calls"] and
          count_break == sites["TERRAIN_BREAK"]["calls"],
          "Fingerprints do not match admitted site counts")
    ticks, _, ids = w11.closed(runtime)
    check(all(r["actor_uuid"] in {x["uuid"] for x in ids} for r in rows),
          "Fingerprint references nonoriginal Named")
    check(all(int(ticks[0]["tick"]) <= int(r["tick"]) <= int(ticks[-1]["tick"]) for r in rows),
          "Fingerprint outside original 480 ticks")
    dest = cloud.EVIDENCE / FILENAME
    shutil.copy2(source, dest)
    result["fingerprint_profile"] = {
        "file":FILENAME, "sha256":cloud.sha(dest.read_bytes()),
        "total":len(rows), "exact":count_exact, "break":count_break,
        "observed_original_actors":len(set(r["actor_uuid"] for r in rows)),
        "scope":"Only admitted searches after fresh FAILED probe; passive observation; no gameplay intervention"
    }
    return result


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--verify-only",action="store_true")
    p.add_argument("--stage-only",action="store_true")
    args=p.parse_args()
    if args.verify_only:
        w11.verify_checked_out_source()
        compile(bounded.stage_fixture(bounded.original()), "terrace-bounded-fixture.py", "exec")
        staged, sites=patches()
        check(len(staged) >= 7, "Missing fingerprint instrumentation")
        print("TERRACE64_FINGERPRINT_LOCKS_OK", json.dumps(sites), cloud.git_sha(), flush=True)
    elif args.stage_only:
        check(os.environ.get("GITHUB_ACTIONS") == "true" and
              os.environ.get("RUNNER_ENVIRONMENT") == "github-hosted" and
              Path(os.environ["GITHUB_WORKSPACE"]).resolve() == cloud.ROOT.resolve(),
              "Cloud-only Java staging")
        w11.verify_checked_out_source()
        staged, sites=patches()
        before=cloud.active_source_receipt()
        for path, code in staged.items(): path.write_text(code,encoding="utf8")
        receipt={"source_commit":cloud.git_sha(),"unmodified_source":before,
                 "staged_source":cloud.active_source_receipt(),
                 "staged_files":{p.relative_to(cloud.ROOT).as_posix():cloud.sha(p.read_bytes()) for p in staged},
                 **sites}
        out=cloud.ROOT/"build/cloud64/fingerprint-java-source-lock.json"
        out.parent.mkdir(parents=True,exist_ok=True)
        out.write_text(json.dumps(receipt,indent=2)+"\n",encoding="utf8")
        print("TERRACE64_FINGERPRINT_JAVA_STAGED", cloud.git_sha(),flush=True)
    else:
        w11.run(fixture_source=bounded.original(),fixture_stage=bounded.stage_fixture,
                observer_patches=patches,summarizer=summarize,
                fixture_lock=bounded.LOCK,source_verifier=w11.verify_checked_out_source)


if __name__=="__main__":
    main()
