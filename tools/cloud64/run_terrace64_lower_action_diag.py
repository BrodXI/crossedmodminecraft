#!/usr/bin/env python3
"""Exact bounded terrace64 lower-hillside terrain-action admission diagnosis.

Uses the unchanged 480-frame fixture from 1cb9e7b. All Java instrumentation is
staged in-memory by this runner; no production source file is edited.
"""
from __future__ import annotations

import argparse
import json
import pathlib
import re
import subprocess
import sys

import run_cloud64 as cloud
import run_terrace64_bounded as bounded
import run_w11 as w11

ROOT = pathlib.Path(__file__).resolve().parents[2]
BASE = "1cb9e7b23b3c87e2b906f707fe28f4fab5afae74"
AI = ROOT / "src/main/java/com/branrod/crossednomad/entity/ai"
HELPER = ROOT / "tools/cloud64/lower_action/TerraceLowerActionDiagnostic.java"
MIXIN = ROOT / "src/main/java/com/branrod/crossednomad/mixin/W11PerfTickMixin.java"


def once(source: str, old: str, new: str) -> str:
    return w11.once(source, old, new)


def stage_fixture_with_tail(source: str) -> str:
    staged = bounded.stage_fixture(source)
    # The original measurement and original fixture are unchanged. Wait only
    # after the observer has atomically closed its 480-frame CSV artifacts.
    return once(
        staged,
        '        cmd(r,"debug stop")',
        '''        while (tick(r) or 0) < 930:
            time.sleep(0.10)
        print("LOWER_ACTION_POST_WINDOW",tick(r),flush=True)
        cmd(r,"debug stop")''',
    )


def patch_telemetry(source: str) -> str:
    source = once(
        source,
        "package com.branrod.crossednomad.entity.ai;\n",
        "package com.branrod.crossednomad.entity.ai;\n\nimport com.branrod.crossednomad.CrossedNomad;\n",
    )
    source = once(
        source,
        """public static boolean plan(Entity actor, long tick, boolean admitted) {
        if (!active || frames >= MATCHED_TICKS) return admitted;
        int i = slot(actor);""",
        """public static boolean plan(Entity actor, long tick, boolean admitted) {
        int i = slot(actor);
        if (i == 0 && frames >= MATCHED_TICKS) {
            CrossedNomad.LOGGER.info("[LowerPlanAdmission] tick={} actor={} pos={} admitted={} frames={}",
                    tick, actor == null ? -1 : actor.getId(), actor == null ? "none" : actor.getPos(),
                    admitted, frames);
        }
        if (!active || frames >= MATCHED_TICKS) return admitted;""",
    )
    source = once(
        source,
        """public static boolean probe(Entity actor, int cost, boolean admitted) {
        if (!active || frames >= MATCHED_TICKS) return admitted;
        int i = slot(actor);""",
        """public static boolean probe(Entity actor, int cost, boolean admitted) {
        int i = slot(actor);
        if (i == 0 && frames >= MATCHED_TICKS) {
            CrossedNomad.LOGGER.info("[LowerProbeAdmission] actor={} pos={} cost={} admitted={} frames={}",
                    actor == null ? -1 : actor.getId(), actor == null ? "none" : actor.getPos(),
                    cost, admitted, frames);
        }
        if (!active || frames >= MATCHED_TICKS) return admitted;""",
    )
    return source


def patch_tick_mixin(source: str) -> str:
    source = once(
        source,
        "package com.branrod.crossednomad.mixin;\n",
        "package com.branrod.crossednomad.mixin;\n\nimport com.branrod.crossednomad.entity.ai.TerraceLowerActionDiagnostic;\n",
    )
    return once(
        source,
        "        W11PerfTelemetry.head((MinecraftServer)(Object)this);",
        "        W11PerfTelemetry.head((MinecraftServer)(Object)this);\n"
        "        TerraceLowerActionDiagnostic.observe((MinecraftServer)(Object)this);",
    )


def patch_planner(source: str) -> str:
    source = once(
        source,
        """\t\t\tWorldTerrainView terrain = new WorldTerrainView(mob, capabilities);
\t\t\tint singlePassWorkLimit = plannerSinglePassWorkLimit(capabilities);
\t\t\tPlannerWorkBudget outerWork = new PlannerWorkBudget(saturatingMultiply(singlePassWorkLimit, 2));
\t\t\treturn findPlan(
\t\t\t\t\tterrain,
\t\t\t\t\tterrain.normalizeStart(mob.getBlockPos(), !naturalFirst),""",
        """\t\t\tWorldTerrainView terrain = new WorldTerrainView(mob, capabilities);
\t\t\tBlockPos normalizedStart = terrain.normalizeStart(mob.getBlockPos(), !naturalFirst);
\t\t\tint singlePassWorkLimit = plannerSinglePassWorkLimit(capabilities);
\t\t\tPlannerWorkBudget outerWork = new PlannerWorkBudget(saturatingMultiply(singlePassWorkLimit, 2));
\t\t\tif (mob.getCommandTags().contains("V7M0")) {
\t\t\t\tCrossedNomad.LOGGER.info("[LowerPlannerCaps] tick={} mob={} pos={} start={} objective={} naturalFirst={} committedPillarBaseY={} worldMutationAllowed={} allowConstruction={} allowBreaking={} allowOpening={} forbidden={} capabilities={} singlePassWorkLimit={} outerWork={}",
\t\t\t\t\tmob.getWorld().getTime(), mob.getId(), mob.getPos(), normalizedStart, objective,
\t\t\t\t\tnaturalFirst, committedPillarBaseY, mutationsAllowed, allowConstruction, allowBreaking,
\t\t\t\t\tallowOpening, forbiddenActions == null ? 0 : forbiddenActions.size(),
\t\t\t\t\tcapabilities, singlePassWorkLimit, outerWork.remaining());
\t\t\t}
\t\t\treturn findPlan(
\t\t\t\t\tterrain,
\t\t\t\t\tnormalizedStart,""",
    )
    source = once(
        source,
        """\t\t\t\tTerrainPlan plan = reconstruct(current, start, objective, workBudget.totalUsed(), true);

\t\t\t\tif (!plan.actions().isEmpty() && plan.actions().size() <= capabilities.maxActions()) {""",
        """\t\t\t\tTerrainPlan plan = reconstruct(current, start, objective, workBudget.totalUsed(), true);
\t\t\t\tif (terrain instanceof WorldTerrainView worldTerrain
\t\t\t\t\t&& worldTerrain.mob.getCommandTags().contains("V7M0")) {
\t\t\t\t\tCrossedNomad.LOGGER.info("[LowerPlannerResult] tick={} mob={} mode=goal requireMutation={} start={} objective={} capabilities={} plan={} workUsed={} workRemaining={} expanded={} open={} fallbackCandidates={} naturalFrontiers={}",
\t\t\t\t\t\tworldTerrain.mob.getWorld().getTime(), worldTerrain.mob.getId(), requireMutation,
\t\t\t\t\t\tstart, objective, capabilities, plan, workBudget.totalUsed(),
\t\t\t\t\t\tworkBudget.remaining(), expanded, open.size(), fallbackCandidates.size(),
\t\t\t\t\t\tnaturalFrontierCandidates.size());
\t\t\t\t}

\t\t\t\tif (!plan.actions().isEmpty() && plan.actions().size() <= capabilities.maxActions()) {""",
    )
    source = once(
        source,
        """\t\tif (bestFallback == null) {
\t\t\tdebugSearchFailure(
\t\t\t\t\tterrain,
\t\t\t\t\t"no-fallback start={} objective={} expanded={}/{} open={} candidates={} naturalFrontiers={} verified={}",
\t\t\t\t\tstart,
\t\t\t\t\tobjective,
\t\t\t\t\texpanded,
\t\t\t\t\tcapabilities.maxExpandedNodes(),
\t\t\t\t\topen.size(),
\t\t\t\t\tfallbackCandidates.size(),
\t\t\t\t\tnaturalFrontierCandidates.size(),
\t\t\t\t\tverificationBudget.used());
\t\t\treturn Optional.empty();
\t\t}""",
        """\t\tif (bestFallback == null) {
\t\t\tdebugSearchFailure(
\t\t\t\t\tterrain,
\t\t\t\t\t"no-fallback requireMutation={} start={} objective={} capabilities={} expanded={}/{} open={} candidates={} naturalFrontiers={} verified={} workUsed={} workRemaining={}",
\t\t\t\t\trequireMutation,
\t\t\t\t\tstart,
\t\t\t\t\tobjective,
\t\t\t\t\tcapabilities,
\t\t\t\t\texpanded,
\t\t\t\t\tcapabilities.maxExpandedNodes(),
\t\t\t\t\topen.size(),
\t\t\t\t\tfallbackCandidates.size(),
\t\t\t\t\tnaturalFrontierCandidates.size(),
\t\t\t\t\tverificationBudget.used(),
\t\t\t\t\tworkBudget.totalUsed(),
\t\t\t\t\tworkBudget.remaining());
\t\t\treturn Optional.empty();
\t\t}""",
    )
    source = once(
        source,
        """\t\tTerrainPlan fallback = reconstruct(
\t\t\t\tbestFallback,
\t\t\t\tstart,
\t\t\t\tobjective,
\t\t\t\tworkBudget.totalUsed(),
\t\t\t\tisGoal(terrain, bestFallback, objective, capabilities));
\t\treturn fallback.actions().isEmpty() || fallback.actions().size() > capabilities.maxActions()""",
        """\t\tTerrainPlan fallback = reconstruct(
\t\t\t\tbestFallback,
\t\t\t\tstart,
\t\t\t\tobjective,
\t\t\t\tworkBudget.totalUsed(),
\t\t\t\tisGoal(terrain, bestFallback, objective, capabilities));
\t\tif (terrain instanceof WorldTerrainView worldTerrain
\t\t\t\t&& worldTerrain.mob.getCommandTags().contains("V7M0")) {
\t\t\tCrossedNomad.LOGGER.info("[LowerPlannerResult] tick={} mob={} mode=fallback requireMutation={} start={} objective={} capabilities={} plan={} workUsed={} workRemaining={} expanded={} open={} fallbackCandidates={} naturalFrontiers={} verified={}",
\t\t\t\t\tworldTerrain.mob.getWorld().getTime(), worldTerrain.mob.getId(), requireMutation,
\t\t\t\t\tstart, objective, capabilities, fallback, workBudget.totalUsed(),
\t\t\t\t\tworkBudget.remaining(), expanded, open.size(), fallbackCandidates.size(),
\t\t\t\t\tnaturalFrontierCandidates.size(), verificationBudget.used());
\t\t}
\t\treturn fallback.actions().isEmpty() || fallback.actions().size() > capabilities.maxActions()""",
    )
    source = once(
        source,
        """\t\tif (!(terrain instanceof WorldTerrainView worldTerrain)
\t\t\t\t|| !PressureSettings.isDebugLoggingEnabled()
\t\t\t\t|| !worldTerrain.mob.getCommandTags().contains(TERRAIN_DEBUG_COMMAND_TAG)) {""",
        """\t\tif (!(terrain instanceof WorldTerrainView worldTerrain)
\t\t\t\t|| !worldTerrain.mob.getCommandTags().contains("V7M0")) {""",
    )
    return source


def patches():
    paths, sites = bounded.patches()
    paths[AI / "W11PerfTelemetry.java"] = patch_telemetry(paths[AI / "W11PerfTelemetry.java"])
    paths[MIXIN] = patch_tick_mixin(paths[MIXIN])
    paths[AI / "CrossedTerrainPlanner.java"] = patch_planner(
        (AI / "CrossedTerrainPlanner.java").read_text(encoding="utf-8")
    )
    paths[AI / "TerraceLowerActionDiagnostic.java"] = HELPER.read_text(encoding="utf-8")
    return paths, {
        **sites,
        "diagnostic": (
            "exact bounded terrace64 480-frame fixture; read-only lower V7M0 permission/material, "
            "fresh path, actual planner pass/work/cap/result, nonurgent break-decline reason/chance, custom climb and "
            "supported exterior path trace; post-window observer only; no production logic change"
        ),
        "exact_production_base": BASE,
        "worker10_overlap": "none; no front-wall crown GameTest or worker10 script/file is changed",
    }


def analyze() -> dict:
    log_path = cloud.EVIDENCE / "server-console.log"
    lines = log_path.read_text(encoding="utf-8", errors="replace").splitlines()
    snapshot = next((line for line in lines if "[LowerActionSnapshot]" in line), "")
    actor_match = re.search(r"\bactor=(\d+)", snapshot)
    actor_id = actor_match.group(1) if actor_match else ""
    climb = next((line for line in lines if "[LowerActionClimb]" in line), "")
    planner_lines = [
        line for line in lines
        if actor_id and (f"mob={actor_id}" in line)
        and any(tag in line for tag in ("[LowerPlannerCaps]", "[LowerPlannerResult]", "[TerrainPlannerDebug]"))
    ]
    decline_lines = [
        line for line in lines
        if "nonurgent-break-attempt-declined" in line and actor_id and f"mob={actor_id}" in line
    ]
    exterior_lines = [line for line in lines if "[LowerActionExterior]" in line]
    admission_lines = [line for line in lines if "[LowerPlanAdmission]" in line]
    monitor_lines = [line for line in lines if "[LowerActionMonitor]" in line]

    path_failed = "freshPath=" in snapshot and "reaches=false" in snapshot
    legal_medium_break = (
        "worldModify=true" in snapshot
        and "tier=MEDIUM" in snapshot
        and "canModify=true" in snapshot
        and "safeGravity=true" in snapshot
        and "maxBreakTier=STRONG" in snapshot
    )
    planner_break = any("mode=fallback" in line and "type=BREAK" in line for line in planner_lines) or any(
        "mode=goal" in line and "type=BREAK" in line for line in planner_lines
    )
    declined = bool(decline_lines)
    complete_exterior = any("reaches=true" in line for line in exterior_lines)
    no_custom_climb = (
        bool(climb)
        and "targetYGate=false" in climb
        and "customClimb=null" in climb
        and "nearbyTaggedClimbables=[]" in climb
    )
    red = bool(snapshot and path_failed and legal_medium_break and planner_break and declined
               and not complete_exterior and no_custom_climb)

    result = {
        "status": "AUTONOMOUS_RED" if red else "DIAGNOSTIC_ONLY_NO_RED",
        "exact_production_base": BASE,
        "actor_entity_id": actor_id,
        "snapshot": snapshot,
        "climb": climb,
        "planner": planner_lines,
        "break_attempt_declines": decline_lines,
        "exterior_paths": exterior_lines,
        "planner_admissions": admission_lines,
        "post_window_monitor": monitor_lines,
        "criteria": {
            "fresh_native_path_failed": path_failed,
            "medium_break_policy_and_gravity_safe": legal_medium_break,
            "actual_planner_returned_break": planner_break,
            "actual_nonurgent_roll_declined": declined,
            "no_complete_sampled_exterior_path": not complete_exterior,
            "no_custom_climb": no_custom_climb,
        },
    }
    (cloud.EVIDENCE / "lower-action-diagnostic.json").write_text(
        json.dumps(result, indent=2), encoding="utf-8"
    )
    print("LOWER_ACTION_DIAGNOSTIC", json.dumps(result, separators=(",", ":")), flush=True)
    return result


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    if args.verify_only:
        compile(stage_fixture_with_tail(bounded.original()), "terrace64_lower_action_fixture.py", "exec")
        staged, sites = patches()
        source_status = subprocess.run(
            ["git", "status", "--porcelain", "--", "src/main/java"],
            cwd=ROOT,
            check=True,
            capture_output=True,
            text=True,
        ).stdout.strip()
        if source_status:
            raise RuntimeError("diagnostic runner must not leave production Java source edits: " + source_status)
        print("TERRACE64_LOWER_ACTION_LOCKS_OK", json.dumps(sites), "staged_paths", len(staged))
        return 0

    w11.run(
        fixture_source=bounded.original(),
        fixture_stage=stage_fixture_with_tail,
        observer_patches=patches,
        summarizer=bounded.summarize,
        fixture_lock=bounded.LOCK,
    )
    result = analyze()
    if result["status"] == "AUTONOMOUS_RED":
        print("LOWER_ACTION_AUTONOMOUS_RED", flush=True)
        return 1
    print("LOWER_ACTION_NO_RED", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
