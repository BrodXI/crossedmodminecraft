#!/usr/bin/env python3
"""Opt-in diagnostic overlay for a FUTURE materially improved water64 v2 head.

The locked physical fixture, input, 480-frame boundary, UUID census, and 4/32
caps are inherited unchanged. Records existing decisions, never acquires a
slot, searches a path, evaluates a safety certificate, or changes a return
value. Extra observer cost disqualifies its timings as a performance A/B arm.
"""
from __future__ import annotations

import argparse
import base64
import json
from pathlib import Path
import subprocess

import run_water64_open_bank_v2 as v2
import run_w11 as w

BASE = "1e36c26131c765c26db819bb1b6b635fd57fb735"
WATER_BASE = "dac0a355e1128323507b886e3915e614bbe4b547"
# Remote Git tree identities of src/main at the two verified baseline commits.
# Literal tree IDs also work in a depth-one hosted checkout.
BASE_PRODUCTION_TREES = frozenset({
    "40ddcf4503a0c4c43bbaf1b0b4b53e3992a5af97",
    "7e952430b599ead40c6d94bf15159dd626ba6dbc",
})
STATE_COL = "water_state_b64"
EVENT_COL = "water_events_b64"
EXECUTOR = w.AI / "CrossedTerrainActionExecutor.java"
SERVICE = w.AI / "CrossedWaterExitService.java"
TELEMETRY = w.AI / "W11PerfTelemetry.java"

# All additions are staged into the ephemeral diagnostic source, not shipped.
GOAL_RECEIPT = '''
    String waterPostExitReceipt() {
        var path = this.mob.getNavigation().getCurrentPath();
        long request = groundPursuitDebugRequestRevision();
        var target = this.mob.getTarget();
        var move = this.mob.getMoveControl();
        String aim = move instanceof CrossedGroundMoveControl c
                ? c.isSwimPursuitActive() + ":" + c.getTargetX() + ":" + c.getTargetY() + ":" + c.getTargetZ()
                : "none";
        return "tick=" + this.mob.getWorld().getTime() + "|uuid=" + this.mob.getUuid()
                + "|target=" + (target == null ? "none" : target.getUuid())
                + "|objective=" + (this.objective == null ? "none" : this.objective.kind()
                    + ":" + this.objective.token() + ":" + this.objective.position())
                + "|ownedPath=" + (path != null && path == this.ownedPath && request == this.ownedRequest)
                + "|request=" + request + "|ownedRequest=" + this.ownedRequest
                + "|path=" + groundPursuitPathReceipt(path)
                + "|freshCount=" + this.freshProbeCount + "|lastFresh=" + this.lastFreshProbeAt
                + "|lastProbe=" + this.lastProbe + "|nextProbe=" + this.nextProbeAt
                + "|nextTerrainPlan=" + this.nextTerrainPlanAt + "|arrived=" + this.arrived
                + "|pendingAction=" + this.pendingAction
                + "|swimWitness=" + (this.swimExitWitness == null ? "none"
                    : this.swimExitWitness.wetPosition() + ":" + this.swimExitWitness.wetAt())
                + "|aim=" + aim + "|velocity=" + this.mob.getVelocity()
                + "|yaw=" + this.mob.getYaw() + "|horizontalCollision=" + this.mob.horizontalCollision
                + "|exit=" + this.waterExit.waterPostExitReceipt();
    }

'''
EXECUTOR_RECEIPT = '''
    String waterPostExitReceipt() {
        TerrainAction action = this.plan != null && this.actionIndex >= 0
                && this.actionIndex < this.plan.actions().size()
                ? this.plan.actions().get(this.actionIndex) : null;
        return "active=" + (this.plan != null) + ":planId="
                + (this.plan == null ? 0 : System.identityHashCode(this.plan))
                + ":index=" + this.actionIndex + ":initialized=" + this.initializedActionIndex
                + ":claim=" + this.claimedActionIndex
                + ":count=" + (this.plan == null ? 0 : this.plan.actions().size())
                + ":action=" + (action == null ? "none" : action.type() + ":" + action.sourcePos()
                    + ":" + action.standPos() + ":" + action.blockPos())
                + ":invalid=" + this.lastInvalidation + ":invalidAt=" + this.lastInvalidationAt
                + ":retryAt=" + this.nextPlanAt + ":decision=" + this.lastDecision;
    }

'''
TELEMETRY_FIELDS = '''
    private static final String[][] WATER_STATE = new String[MATCHED_TICKS][N];
    private static final String[][] WATER_EVENTS = new String[MATCHED_TICKS][N];

    // Existing actor identity/capture boundary; no new admissions or queries.
    public static boolean waterPostExitObserved(Entity actor) {
        if (!active || finished || frames >= MATCHED_TICKS) return false;
        int i = slot(actor);
        return i >= 0 && actor.getUuid().equals(ORIGINAL[i]);
    }
    public static void waterPostExitEvent(Entity actor, String event) {
        if (!waterPostExitObserved(actor)) return;
        int i = slot(actor);
        String old = WATER_EVENTS[frames][i];
        WATER_EVENTS[frames][i] = old == null ? event : old + "\\n" + event;
    }
    private static String waterPostExitEncode(String value) {
        return value == null ? "" : java.util.Base64.getEncoder().encodeToString(
                value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
'''

def patches():
    paths, sites = v2.patches()
    once = w.once
    goal = paths[w.GOAL]
    anchor = "\tpublic long getFreshProbeCount() { return this.freshProbeCount; }"
    goal = once(goal, anchor, GOAL_RECEIPT + anchor)
    anchor = "p43GameTestAfterFairAdmission(world, observedSite, eventKey, admitted);"
    goal = once(goal, anchor, anchor + '''
        if (W11PerfTelemetry.waterPostExitObserved(this.mob)) {
            W11PerfTelemetry.waterPostExitEvent(this.mob,
                    "PLAN_ADMISSION site=" + site + " admitted=" + admitted);
        }''')
    anchor = "TerrainPlan route = waterExitPrefix(planned);"
    goal = once(goal, anchor, anchor + '''
        if (W11PerfTelemetry.waterPostExitObserved(this.mob)) {
            W11PerfTelemetry.waterPostExitEvent(this.mob,
                    "WATER_PLAN planned=" + (planned != null)
                    + " plannedCount=" + (planned == null ? 0 : planned.actions().size())
                    + " prefix=" + (route != null)
                    + " prefixCount=" + (route == null ? 0 : route.actions().size()));
        }''')
    anchor = "return this.waterExit.start(this.objective, route);"
    goal = once(goal, anchor, '''boolean waterPostExitStarted = this.waterExit.start(this.objective, route);
        if (W11PerfTelemetry.waterPostExitObserved(this.mob)) {
            W11PerfTelemetry.waterPostExitEvent(this.mob,
                    "WATER_START started=" + waterPostExitStarted
                    + " " + this.waterExit.waterPostExitReceipt());
        }
        return waterPostExitStarted;''')
    anchor = "boolean complete = fresh == live ? liveComplete : isComplete(fresh, next);"
    goal = once(goal, anchor, anchor + '''
                    if (W11PerfTelemetry.waterPostExitObserved(this.mob)) {
                        W11PerfTelemetry.waterPostExitEvent(this.mob,
                                "FRESH_NATIVE count=" + this.freshProbeCount
                                + " at=" + this.lastFreshProbeAt + " complete=" + complete
                                + " liveComplete=" + liveComplete
                                + " fresh=" + groundPursuitPathReceipt(fresh));
                    }''')
    anchor = "rememberBlockedProbeCadence(world, next, complete || liveComplete || this.arrived);"
    goal = once(goal, anchor, '''if (W11PerfTelemetry.waterPostExitObserved(this.mob)) {
                        W11PerfTelemetry.waterPostExitEvent(this.mob,
                                "FRESH_CLASSIFIED count=" + this.freshProbeCount
                                + " at=" + this.lastFreshProbeAt + " result=" + this.lastProbe
                                + " usefulPartial=" + usefulPartial + " exhausted=" + exhaustedFrontier);
                    }
                    ''' + anchor)
    anchor = "\tprivate void tickWaterExitTask(long now) {\n\t\tthis.waterExit.tick();"
    goal = once(goal, anchor, '''\tprivate void tickWaterExitTask(long now) {
        if (W11PerfTelemetry.waterPostExitObserved(this.mob)) {
            W11PerfTelemetry.waterPostExitEvent(this.mob,
                    "WATER_BEFORE " + this.waterExit.waterPostExitReceipt());
        }
        this.waterExit.tick();
        if (W11PerfTelemetry.waterPostExitObserved(this.mob)) {
            W11PerfTelemetry.waterPostExitEvent(this.mob,
                    "WATER_AFTER " + this.waterExit.waterPostExitReceipt());
        }''')
    paths[w.GOAL] = goal
    anchor = "\tString debug() { return this.executor.debug(); }"
    paths[SERVICE] = once(SERVICE.read_text(encoding="utf8"), anchor,
                          "\tString waterPostExitReceipt() { return this.executor.waterPostExitReceipt(); }\n" + anchor)
    anchor = "\tString debug() {"
    paths[EXECUTOR] = once(EXECUTOR.read_text(encoding="utf8"), anchor, EXECUTOR_RECEIPT + anchor)
    observer = paths[TELEMETRY]
    anchor = "    private static int reversals;"
    observer = once(observer, anchor, anchor + TELEMETRY_FIELDS)
    anchor = "        if (i >= 0 && frames < MATCHED_TICKS) { PROBES[i]++; if (admitted) PROBE_UNITS[i] += cost; }"
    observer = once(observer, anchor, anchor + '''
        waterPostExitEvent(actor, "PROBE_ADMISSION cost=" + cost + " admitted=" + admitted);''')
    anchor = "            double dx = X[f][i] - PX[f]"
    observer = once(observer, anchor, "            WATER_STATE[f][i] = named.getTraversalGoal().waterPostExitReceipt();\n" + anchor)
    observer = once(observer, 'ground,dist,wet,swim,fluid_height\\n");',
                    'ground,dist,wet,swim,fluid_height,water_state_b64,water_events_b64\\n");')
    observer = once(observer, '+DEPTH[f][i]+"\\n");',
                    '+DEPTH[f][i]+","+waterPostExitEncode(WATER_STATE[f][i])+","+waterPostExitEncode(WATER_EVENTS[f][i])+"\\n");')
    paths[TELEMETRY] = observer
    return paths, {**sites, "observer_mode": "water64_open_bank_v2_postexit_receipt",
                   "diagnostic_only": True, "additional_probe_calls": 0,
                   "receipt_columns": [STATE_COL, EVENT_COL]}


def decode(value):
    return base64.b64decode(value, validate=True).decode("utf8")


def receipt_census(actors, ids):
    """Fail closed on missing, stale or misattributed state. Event absence is valid."""
    counts = {}
    per_actor = {int(row["slot"]): {} for row in ids}
    identities = {int(row["slot"]): row["uuid"] for row in ids}
    w.check(len(identities) == 64 and len(actors) == 480 * 64,
            "Water receipt requires the original 64x480 identity exposure")
    for row in actors:
        slot = int(row["slot"])
        state = decode(row[STATE_COL])
        prefix = f"tick={row['tick']}|uuid={identities[slot]}|"
        w.check(state.startswith(prefix), "Water receipt actor/tick identity mismatch")
        events = decode(row[EVENT_COL]).splitlines()
        for event in events:
            name = event.split(" ", 1)[0]
            w.check(name in {"PLAN_ADMISSION", "WATER_PLAN", "WATER_START", "FRESH_NATIVE",
                             "FRESH_CLASSIFIED", "WATER_BEFORE", "WATER_AFTER", "PROBE_ADMISSION"},
                    "Unknown water receipt event: " + name)
            counts[name] = counts.get(name, 0) + 1
            p = per_actor[slot]
            p[name] = p.get(name, 0) + 1
    return {"rows": len(actors), "events": counts, "per_actor_event_counts": per_actor}


def summarize(runtime, fixture_dir):
    result = v2.summarize(runtime, fixture_dir)
    _, actors, ids = w.closed(runtime)
    result["water_decision_receipt"] = receipt_census(actors, ids)
    result["diagnostic_only"] = True
    result["matched_performance_claim"] = False
    return result


def source_tree(ref):
    return subprocess.check_output(
        ["git", "rev-parse", ref + ":src/main"], cwd=w.ROOT, text=True).strip()


def verify_future_head(expected):
    receipt = v2.verify_source()
    w.check(receipt["commit"] == expected, "Future source head differs from explicitly authorized SHA")
    current = source_tree(expected)
    w.check(current not in BASE_PRODUCTION_TREES,
            "Refusing an unchanged baseline production tree; requires a future materially improved candidate")
    return receipt


def main():
    p = argparse.ArgumentParser()
    mode = p.add_mutually_exclusive_group(required=True)
    mode.add_argument("--verify-only", action="store_true")
    mode.add_argument("--stage-only", action="store_true",
                      help="Stage observer on a disposable hosted runner for compile verification, no game")
    mode.add_argument("--analyze-only", type=Path)
    mode.add_argument("--run-on-future-head", metavar="EXACT_AUTHORIZED_SHA",
                      help="Explicit future physical run only; baseline production trees rejected")
    a = p.parse_args()
    if a.verify_only or a.stage_only:
        v2.verify_source()
        paths, sites = patches()
        if a.stage_only:
            import os
            import sys
            w.check(os.environ.get("GITHUB_ACTIONS") == "true"
                    and os.environ.get("RUNNER_ENVIRONMENT") == "github-hosted"
                    and sys.platform == "linux"
                    and Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve() == w.ROOT.resolve(),
                    "Stage-only requires a disposable GitHub-hosted runner")
            for path, data in paths.items():
                path.write_text(data, encoding="utf8")
        print("WATER_POSTEXIT_RECEIPT_STAGED" if a.stage_only else "WATER_POSTEXIT_RECEIPT_LOCKS_OK",
              json.dumps(sites, sort_keys=True), w.cloud.git_sha())
    elif a.analyze_only:
        print(json.dumps(summarize(a.analyze_only, a.analyze_only / "fixture"), indent=2))
    else:
        expected = a.run_on_future_head
        verify_future_head(expected)
        w.run(fixture_source=v2.FIXTURE.read_text(encoding="utf8"), fixture_stage=v2.stage_fixture,
              observer_patches=patches, summarizer=summarize, fixture_lock=v2.LOCK,
              source_verifier=lambda: verify_future_head(expected))


if __name__ == "__main__":
    main()
