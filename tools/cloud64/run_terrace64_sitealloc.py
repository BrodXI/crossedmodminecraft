#!/usr/bin/env python3
"""Opt-in cloud-only site allocation diagnostic of the original bounded terrace.

Production source is never committed with these hooks. The existing locked
480-tick, 64-original-UUID runner stages them into an ephemeral cloud checkout.
"""
import argparse
import json
import os
from pathlib import Path
import shutil

import run_cloud64 as cloud
import run_terrace64_bounded as bounded
import run_w11 as w11

check, once = w11.check, w11.once
SITE_FILE = "w11-sites.json"

FIELDS = r'''
    // Test JVM only. All counters are bounded aggregates; no hot-loop output.
    private static final boolean SITE_PROFILE = ENABLED && Boolean.getBoolean("crossed_nomad.w11_site_profile");
    private static final String[] SITE_NAMES = {"FRONT_WALL", "TERRAIN_EXACT", "TERRAIN_BREAK"};
    private static final String[] STAIR_NAMES = {"direct", "adjacent"};
    private static final long[] SITE_CALLS = new long[3], SITE_SUCCESSES = new long[3];
    private static final long[] SITE_NS = new long[3], SITE_ALLOC_BYTES = new long[3], SITE_ALLOC_SAMPLES = new long[3];
    private static final long[] STAIR_CALLS = new long[2], STAIR_SUCCESSES = new long[2], STAIR_WORK = new long[2];
    private static long SITE_STARTED_NS, SITE_STARTED_ALLOC;
    private static boolean SITE_RUNNING;
'''

METHODS = r'''
    /** One server-thread measurement starts after an actual planner slot grant. */
    public static void siteBegin() {
        if (!SITE_PROFILE || !active || frames >= MATCHED_TICKS) return;
        if (SITE_RUNNING) throw new IllegalStateException("Nested site timer");
        SITE_RUNNING = true;
        SITE_STARTED_ALLOC = allocated();
        SITE_STARTED_NS = System.nanoTime();
    }
    public static void siteEnd(int site, boolean success) {
        if (!SITE_PROFILE || !active || frames >= MATCHED_TICKS) return;
        if (!SITE_RUNNING || site < 0 || site >= SITE_NAMES.length)
            throw new IllegalStateException("Unmatched planner site timer");
        long elapsed = System.nanoTime() - SITE_STARTED_NS;
        long endBytes = allocated();
        SITE_RUNNING = false;
        SITE_CALLS[site]++;
        if (success) SITE_SUCCESSES[site]++;
        SITE_NS[site] += Math.max(0, elapsed);
        if (SITE_STARTED_ALLOC >= 0 && endBytes >= SITE_STARTED_ALLOC) {
            SITE_ALLOC_BYTES[site] += endBytes - SITE_STARTED_ALLOC;
            SITE_ALLOC_SAMPLES[site]++;
        }
    }
    /** Work units are exact shared PlannerWorkBudget debits, never new credits. */
    public static void frontWallAttempt(int kind, int units, boolean success) {
        if (!SITE_PROFILE || !active || frames >= MATCHED_TICKS) return;
        if (kind < 0 || kind >= STAIR_NAMES.length || units < 0)
            throw new IllegalStateException("Invalid frontwall measurement");
        STAIR_CALLS[kind]++;
        STAIR_WORK[kind] += units;
        if (success) STAIR_SUCCESSES[kind]++;
    }
    private static String siteSummary() {
        StringBuilder out = new StringBuilder("{\"enabled\":true,\"frames\":").append(frames).append(",\"sites\":{");
        for (int i=0; i<SITE_NAMES.length; i++) {
            if (i>0) out.append(',');
            out.append('"').append(SITE_NAMES[i]).append("\":{\"calls\":").append(SITE_CALLS[i]);
            out.append(",\"plans\":").append(SITE_SUCCESSES[i]);
            out.append(",\"nanos\":").append(SITE_NS[i]);
            out.append(",\"allocated_bytes\":");
            if (SITE_ALLOC_SAMPLES[i] == SITE_CALLS[i]) out.append(SITE_ALLOC_BYTES[i]);
            else out.append("null");
            out.append(",\"alloc_samples\":").append(SITE_ALLOC_SAMPLES[i]).append('}');
        }
        out.append("},\"front_wall_attempts\":{");
        for (int i=0; i<STAIR_NAMES.length; i++) {
            if (i>0) out.append(',');
            out.append('"').append(STAIR_NAMES[i]).append("\":{\"calls\":").append(STAIR_CALLS[i]);
            out.append(",\"plans\":").append(STAIR_SUCCESSES[i]);
            out.append(",\"work_units\":").append(STAIR_WORK[i]).append('}');
        }
        return out.append("}}\n").toString();
    }
'''


def patches():
    paths, sites = bounded.patches()
    goal_path = w11.GOAL
    planner_path = w11.AI / "CrossedTerrainPlanner.java"
    telem_path = w11.AI / "W11PerfTelemetry.java"

    goal = paths[goal_path]
    goal = once(goal,
        'long started = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;\n\t\tTerrainPlan plan = CrossedTerrainPlanner.certifyFrontWallTopOut',
        'long started = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;\n\t\tW11PerfTelemetry.siteBegin();\n\t\tTerrainPlan plan = CrossedTerrainPlanner.certifyFrontWallTopOut')
    goal = once(goal,
        'next.arrivalDistanceSquared(), requiredFace, requiredSide).orElse(null);\n\t\tp43GameTestResult',
        'next.arrivalDistanceSquared(), requiredFace, requiredSide).orElse(null);\n\t\tW11PerfTelemetry.siteEnd(0, plan != null);\n\t\tp43GameTestResult')
    goal = once(goal,
        'long p43TerrainStarted = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;\n\t\tTerrainPlan plan = frontWallPlan',
        'long p43TerrainStarted = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;\n\t\tif (frontWallPlan == null) W11PerfTelemetry.siteBegin();\n\t\tTerrainPlan plan = frontWallPlan')
    goal = once(goal,
        'exactGoalRangeSquared, 1, committedPillarBaseY).orElse(null);\n\t\tlong p43TerrainElapsed',
        'exactGoalRangeSquared, 1, committedPillarBaseY).orElse(null);\n\t\tif (frontWallPlan == null) W11PerfTelemetry.siteEnd(1, plan != null);\n\t\tlong p43TerrainElapsed')
    goal = once(goal,
        'long p43BreakStarted = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;\n\t\t\tTerrainPlan alternative',
        'long p43BreakStarted = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;\n\t\t\tW11PerfTelemetry.siteBegin();\n\t\t\tTerrainPlan alternative')
    goal = once(goal,
        'committedPillarBaseY).orElse(null);\n\t\t\tp43GameTestResult(world, "TERRAIN_BREAK"',
        'committedPillarBaseY).orElse(null);\n\t\t\tW11PerfTelemetry.siteEnd(2, alternative != null);\n\t\t\tp43GameTestResult(world, "TERRAIN_BREAK"')
    paths[goal_path] = goal

    planner = planner_path.read_text(encoding="utf8")
    planner = once(planner,
        'Optional<TerrainPlan> staircase = findReusableFrontWallStaircase(terrain, start, objective,',
        'int directWorkBefore = stairWork.totalUsed();\n\t\tOptional<TerrainPlan> staircase = findReusableFrontWallStaircase(terrain, start, objective,')
    planner = once(planner,
        'detourEnd, caps, blocked, stairWork, requiredFace, requiredSide);\n\t\tif (staircase.isPresent())',
        'detourEnd, caps, blocked, stairWork, requiredFace, requiredSide);\n\t\tW11PerfTelemetry.frontWallAttempt(0, stairWork.totalUsed() - directWorkBefore, staircase.isPresent());\n\t\tif (staircase.isPresent())')
    planner = once(planner,
        'staircase = findAdjacentFrontWallStaircase(terrain, start, objective, detourEnd, caps, blocked, stairWork);',
        'int adjacentWorkBefore = stairWork.totalUsed();\n\t\tstaircase = findAdjacentFrontWallStaircase(terrain, start, objective, detourEnd, caps, blocked, stairWork);\n\t\tW11PerfTelemetry.frontWallAttempt(1, stairWork.totalUsed() - adjacentWorkBefore, staircase.isPresent());')
    paths[planner_path] = planner

    telemetry = paths[telem_path]
    telemetry = once(telemetry, '    private static long allocated() {', FIELDS + '\n    private static long allocated() {')
    telemetry = once(telemetry, '    public static void dump() {', METHODS + '\n    public static void dump() {')
    telemetry = once(telemetry,
        '            Path pending = Path.of("w11-closed.ack.tmp");',
        '            Files.writeString(Path.of("w11-sites.json"), siteSummary(), StandardOpenOption.CREATE_NEW);\n            Path pending = Path.of("w11-closed.ack.tmp");')
    paths[telem_path] = telemetry

    gradle_path = cloud.ROOT / 'build.gradle'
    paths[gradle_path] = once(paths[gradle_path],
        'vmArg "-Dcrossed_nomad.w11_perf=true"',
        'vmArg "-Dcrossed_nomad.w11_perf=true"\n    vmArg "-Dcrossed_nomad.w11_site_profile=true"')
    return paths, {**sites, 'site_profile':'sitealloc_v1', 'site_profile_opt_in':True,
                   'site_measurement_scope':'admitted exact-call body; no snapshot/prep/plan application',
                   'site_aggregate':'w11-sites.json'}


def summarize(runtime, fixture_dir):
    result = bounded.summarize(runtime, fixture_dir)
    raw = runtime / SITE_FILE
    check(raw.is_file(), 'Missing final site aggregate')
    aggregate = json.loads(raw.read_text(encoding='utf8'))
    check(aggregate['enabled'] and aggregate['frames'] == 480, 'Site profile window mismatch')
    check(set(aggregate['sites']) == {'FRONT_WALL','TERRAIN_EXACT','TERRAIN_BREAK'}, 'Site names changed')
    check(set(aggregate['front_wall_attempts']) == {'direct','adjacent'}, 'Frontwall names changed')
    check(all(0 <= x['plans'] <= x['calls'] for x in aggregate['sites'].values()), 'Site outcome counts inconsistent')
    check(all(0 <= x['plans'] <= x['calls'] and x['work_units'] >= 0
              for x in aggregate['front_wall_attempts'].values()), 'Stair outcomes/work inconsistent')
    ticks, _, _ = w11.closed(runtime)
    check(sum(x['calls'] for x in aggregate['sites'].values()) <= sum(int(t['planner_admits']) for t in ticks),
          'Measured site calls exceed actual planner grants')
    check(aggregate['front_wall_attempts']['direct']['calls'] <= aggregate['sites']['FRONT_WALL']['calls'],
          'Frontwall search count exceeds admitted site calls')
    dest = cloud.EVIDENCE / SITE_FILE
    shutil.copy2(raw, dest)
    result['site_profile'] = aggregate
    result['site_profile_sha256'] = cloud.sha(dest.read_bytes())
    result['site_profile_scope'] = ('Single opt-in diagnostic arm. Values include measurement overhead; '
                                   'not directly comparable to earlier uninstrumented MSPT.')
    return result


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--verify-only', action='store_true')
    parser.add_argument('--stage-only', action='store_true')
    args = parser.parse_args()
    if args.verify_only:
        w11.verify_checked_out_source()
        compile(bounded.stage_fixture(bounded.original()), 'terrace64-bounded-fixture.py', 'exec')
        staged, sites = patches()
        check(len(staged) >= 7 and all(data for data in staged.values()), 'Missing observer source')
        print('TERRACE64_SITE_PROFILE_LOCKS_OK', json.dumps(sites), cloud.git_sha(), flush=True)
    elif args.stage_only:
        check(os.environ.get('GITHUB_ACTIONS') == 'true' and
              os.environ.get('RUNNER_ENVIRONMENT') == 'github-hosted' and
              Path(os.environ['GITHUB_WORKSPACE']).resolve() == cloud.ROOT.resolve(), 'Cloud-only Java staging')
        w11.verify_checked_out_source()
        staged, sites = patches()
        before = cloud.active_source_receipt()
        for path, data in staged.items():
            path.write_text(data, encoding='utf8')
        after = cloud.active_source_receipt()
        receipt = {'source_commit':cloud.git_sha(),'before':before,'after':after,
                   'staged_files':{p.relative_to(cloud.ROOT).as_posix():cloud.sha(p.read_bytes()) for p in staged},
                   **sites}
        target = cloud.ROOT/'build/cloud64/sitealloc-java-source-lock.json'
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(json.dumps(receipt, indent=2)+'\n', encoding='utf8')
        print('TERRACE64_SITE_PROFILE_JAVA_STAGED', cloud.git_sha(), flush=True)
    else:
        w11.run(fixture_source=bounded.original(), fixture_stage=bounded.stage_fixture,
                observer_patches=patches, summarizer=summarize,
                fixture_lock=bounded.LOCK, source_verifier=w11.verify_checked_out_source)


if __name__ == '__main__':
    main()
