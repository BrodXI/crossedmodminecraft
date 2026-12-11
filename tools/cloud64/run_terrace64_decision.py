#!/usr/bin/env python3
"""Opt-in, ephemeral bounded terrace decision witness; no gameplay change.

Retained dac0 run 48669295648 / audit 48671048592 showed 64/62/0
grounded rises of 1/2/3, all 64 reaching side exterior, but no decision
or paid-cell evidence. This observer does not rerun that source. The
verify-only mode stages strings in memory and never starts Minecraft.
A future explicitly approved consolidated production tree is required
for a measured diagnostic. Its timings include instrumentation overhead.
"""
import argparse
import json
import subprocess

import run_cloud64 as cloud
import run_terrace64_bounded as bounded
import run_w11 as w11

BASE = "1e36c26131c765c26db819bb1b6b635fd57fb735"
BASE_PRODUCTION_TREE = "40ddcf4503a0c4c43bbaf1b0b4b53e3992a5af97"
EXECUTOR = w11.AI / "CrossedTerrainActionExecutor.java"
COORDINATOR = w11.ROOT / "src/main/java/com/branrod/crossednomad/util/CrossedTerrainCoordinator.java"
TELEMETRY = w11.AI / "W11PerfTelemetry.java"
check, once = w11.check, w11.once
T = "W11PerfTelemetry"
Q = "com.branrod.crossednomad.entity.ai.W11PerfTelemetry"


def before(source, anchor, statement):
    return once(source, anchor, statement + "\n" + anchor)


def event(name, fields):
    return ('if (W11PerfTelemetry.terraceEnabled(this.mob.getUuid())) '
            'W11PerfTelemetry.terraceTrace(this.mob.getUuid(), "' + name + '", '
            + fields + ');')


def instrument_goal(source):
    source = before(source, "V3Selection v3Selection = deferV3ForTerrain ?",
        event("NATIVE_PROBE", '"tick=" + now + " actor=" + this.mob.getPos()'
              ' + " target=" + next.position() + " token=" + next.token()'
              ' + " complete=" + complete + " liveComplete=" + liveComplete'
              ' + " usefulPartial=" + usefulPartial + " freshAt=" + this.lastFreshProbeAt'
              ' + " fresh=" + W11PerfTelemetry.terracePath(fresh)'
              ' + " live=" + W11PerfTelemetry.terracePath(live)'
              ' + " owned=" + W11PerfTelemetry.terracePath(this.ownedPath)'))
    source = before(source, "if (v3Selection == V3Selection.STARTED) { return; }",
        event("V3_RESULT", '"tick=" + now + " selection=" + v3Selection'
              ' + " target=" + next.position() + " token=" + next.token()'))
    anchor = "&& tryStartCompletedStepContinuation(world, next, now)) {"
    source = once(source, anchor, anchor + "\n" +
        event("COMPLETED_STEP_SELECTED", '"tick=" + now + " target=" + next.position()'
              ' + " token=" + next.token() + " actor=" + this.mob.getPos()'))
    anchor = "if (frontWallPlan == null) {\n\t\t\t\t\tthis.frontWallWitnessStand = null;"
    source = before(source, anchor,
        event("FRONT_WALL_RESULT", '"tick=" + now + " actor=" + this.mob.getPos()'
              ' + " target=" + next.position() + " token=" + next.token()'
              ' + " detour=" + detourEnd + " usefulPartial=" + usefulPartial'
              ' + " complete=" + complete + " liveComplete=" + liveComplete'
              ' + " plan=" + frontWallPlan'))
    source = before(source, "return new FrontWallCertification(false, null);",
        event("FRONT_WALL_DENIED", '"tick=" + now + " target=" + next.position()'
              ' + " token=" + next.token() + " detour=" + detourEnd'))
    source = before(source, "return new FrontWallCertification(true, plan);",
        event("FRONT_WALL_ADMITTED", '"tick=" + now + " actor=" + this.mob.getPos()'
              ' + " target=" + next.position() + " token=" + next.token()'
              ' + " detour=" + detourEnd + " requiredFace=" + requiredFace'
              ' + " requiredSide=" + requiredSide + " raisedSource=" + recertifyRaisedSource'
              ' + " plan=" + plan'))
    source = before(source, "if (sharedRoutePreemptsUsefulPartial(complete, usefulPartial, sharedRouteConflict)) {",
        event("ROUTE_DECISION", '"tick=" + now + " actor=" + this.mob.getPos()'
              ' + " target=" + next.position() + " token=" + next.token()'
              ' + " complete=" + complete + " liveComplete=" + liveComplete'
              ' + " usefulPartial=" + usefulPartial + " exhausted=" + exhaustedFrontier'
              ' + " conflict=" + sharedRouteConflict + " fresh=" + W11PerfTelemetry.terracePath(fresh)'))
    source = before(source, 'cancelTerrainTask("shared-route-useful-partial");',
        event("SHARED_ROUTE_YIELD", '"tick=" + now + " target=" + next.position()'
              ' + " token=" + next.token()'))
    source = before(source, 'cancelTerrainTask("safe-live-complete-path");',
        event("LIVE_NATIVE_SELECTED", '"tick=" + now + " target=" + next.position()'
              ' + " token=" + next.token() + " path=" + W11PerfTelemetry.terracePath(live)'))
    source = before(source, 'cancelTerrainTask(complete ? "fresh-complete-path" : "fresh-useful-partial-path");',
        event("FRESH_NATIVE_CANDIDATE", '"tick=" + now + " target=" + next.position()'
              ' + " token=" + next.token() + " complete=" + complete'
              ' + " path=" + W11PerfTelemetry.terracePath(fresh)'))
    source = before(source, 'cancelTerrainTask("shared-route-failed-probe-yield");',
        event("FAILED_PROBE_SHARED_ROUTE_YIELD", '"tick=" + now + " target=" + next.position()'
              ' + " token=" + next.token() + " plan=" + frontWallPlan'))
    for guard, reason in [
        ("&& (this.mob.getBuildBlocksAvailable() == 0 || this.completedStairApproach != null)", "UNEQUIPPED_OR_OWNED"),
        ("&& completedStairCandidate != null", "EQUIPPED"),
    ]:
        anchor = guard + "\n\t\t\t\t\t\t\t&& tryCompletedStairApproach(world, next, fresh, completedStairCandidate, now)) {"
        source = once(source, anchor, anchor + "\n" +
            event("COMPLETED_STAIR_SELECTED_" + reason, '"tick=" + now + " target=" + next.position()'
                  ' + " token=" + next.token() + " candidate=" + completedStairCandidate'
                  ' + " actualPath=" + W11PerfTelemetry.terracePath(this.mob.getNavigation().getCurrentPath())'))
    anchor = "Path pathAfter) {\n\t\tif (!groundPursuitDebugEnabled(pursuit)) {"
    source = once(source, anchor, "Path pathAfter) {\n" +
        event("NATIVE_ADOPTED", '"tick=" + now + " reason=" + reason'
              ' + " target=" + pursuit.position() + " token=" + pursuit.token()'
              ' + " requestBefore=" + requestBefore'
              ' + " requestAfter=" + groundPursuitDebugRequestRevision()'
              ' + " pathBefore=" + W11PerfTelemetry.terracePath(pathBefore)'
              ' + " actualPath=" + W11PerfTelemetry.terracePath(pathAfter)') +
        "\n\t\tif (!groundPursuitDebugEnabled(pursuit)) {")
    return source


def instrument_coordinator(source):
    # Wrap each original evaluated predicate exactly once; preserve evaluation
    # order, short circuit, original result, and the caller's existing locks.
    for predicate, label in [
        ("routesShareCorridor(route, actorPos, actorPos, route.corridorRadius())", "NO_PATH_CORRIDOR"),
        ("remainingPathSharesRouteCorridor(route, remainingNaturalPath)", "CELL_CORRIDOR"),
        ("activeApproachLaneConflict(route, actorPos, remainingNaturalPath)", "ACTIVE_APPROACH_LANE"),
    ]:
        source = once(source, predicate, Q + '.terraceConflict(owner, "' + label + '", '
                      + predicate + ", actorPos, objective, objectiveToken, route, remainingNaturalPath)")
    anchor = "if (remainingNaturalPath != null && remainingNaturalPath.isEmpty()) {"
    source = once(source, anchor, anchor + "\n"
        + 'if (' + Q + '.terraceEnabled(owner)) ' + Q
        + '.terraceTrace(owner, "EMPTY_PATH_YIELD", "actor=" + actorPos'
          ' + " objective=" + objective + " token=" + objectiveToken);')
    return source


def instrument_executor(source):
    # The two marks occur only after successful setBlockState, actual material
    # debit, and the original coordinator committed-cell notification.
    anchor = "recordCommittedTerrainCell(action.blockPos());\n\t\tcompleteAction(true);\n\t}\n\n\tprivate void tickPillar("
    source = once(source, anchor,
        "recordCommittedTerrainCell(action.blockPos());\n"
        "W11PerfTelemetry.terracePaid(this.mob, materialOwner, action.blockPos(), placement, now, action, this.objective);\n"
        "\t\tcompleteAction(true);\n\t}\n\n\tprivate void tickPillar(")
    anchor = "recordCommittedTerrainCell(base);\n\t\t\t\tthis.pillarPhase = PillarPhase.LANDING;"
    source = once(source, anchor, "recordCommittedTerrainCell(base);\n"
        "W11PerfTelemetry.terracePaid(this.mob, materialOwner, base, placement, now, action, this.objective);\n"
        "\t\t\t\tthis.pillarPhase = PillarPhase.LANDING;")
    anchor = "private void recordCommittedTerrainCell(BlockPos pos) {"
    source = once(source, anchor, anchor +
        "\nW11PerfTelemetry.terraceInvalidate(this.mob, pos);")
    return source


HELPERS = """
    private record TerracePaid(UUID actor, UUID materialOwner,
        net.minecraft.block.BlockState state, long tick, int frame) {}
    private static final Map<net.minecraft.util.math.BlockPos, TerracePaid> TERRACE_PAID = new HashMap<>();

    public static boolean terraceEnabled(UUID id) {
        return active && frames < MATCHED_TICKS && UUID_SLOTS.containsKey(id);
    }
    private static void terraceEmit(int frame, UUID id, String event, String fields) {
        System.out.println("TERRACE_DECISION frame=" + frame + " uuid=" + id
                + " event=" + event + " " + fields);
    }
    public static void terraceTrace(UUID id, String event, String fields) {
        if (terraceEnabled(id)) terraceEmit(frames, id, event, fields);
    }
    public static boolean terraceConflict(UUID id, String kind, boolean result,
            Object actor, Object objective, Object token, Object lease, Object path) {
        if (result && terraceEnabled(id)) {
            terraceTrace(id, "EXACT_ROUTE_CONFLICT", "kind=" + kind + " actor=" + actor
                    + " objective=" + objective + " token=" + token + " lease=" + lease + " path=" + path);
        }
        return result;
    }
    public static String terracePath(net.minecraft.entity.ai.pathing.Path path) {
        if (path == null) return "null";
        var nodes = new java.util.ArrayList<net.minecraft.util.math.BlockPos>();
        for (int n = path.getCurrentNodeIndex(); n < path.getLength(); n++) {
            nodes.add(path.getNodePos(n));
        }
        return "id=" + System.identityHashCode(path) + " index=" + path.getCurrentNodeIndex()
                + "/" + path.getLength() + " reaches=" + path.reachesTarget()
                + " finished=" + path.isFinished() + " remaining=" + nodes;
    }
    private static boolean terraceWorld(Entity actor) {
        return actor.getWorld().getRegistryKey().equals(net.minecraft.world.World.OVERWORLD);
    }
    public static void terraceInvalidate(Entity actor, net.minecraft.util.math.BlockPos pos) {
        if (!active || frames >= MATCHED_TICKS || !terraceWorld(actor)) return;
        TerracePaid previous = TERRACE_PAID.remove(pos);
        if (previous != null) {
            terraceEmit(frames, actor.getUuid(), "PAID_CELL_MUTATED",
                    "cell=" + pos + " previous=" + previous);
        }
    }
    public static void terracePaid(Entity actor, Entity materialOwner,
            net.minecraft.util.math.BlockPos pos, net.minecraft.block.BlockState state,
            long tick, Object action, Object objective) {
        if (!terraceEnabled(actor.getUuid()) || !terraceWorld(actor)) return;
        TerracePaid paid = new TerracePaid(actor.getUuid(), materialOwner.getUuid(), state, tick, frames);
        TERRACE_PAID.put(pos.toImmutable(), paid);
        terraceTrace(actor.getUuid(), "PAID_COMMIT", "cell=" + pos + " paid=" + paid
                + " action=" + action + " objective=" + objective);
    }
    // Report only a grounded actor with positive horizontal box overlap and
    // feet on the actual full cobble top, with the committed state still live.
    // This is physical contact, not a claim of exclusive vanilla support.
    private static void terraceContact(int f, ServerWorld world, Entity actor) {
        if (!active || f >= MATCHED_TICKS || TERRACE_PAID.isEmpty() || !actor.isOnGround()) return;
        var b = actor.getBoundingBox();
        int top = (int)Math.round(b.minY);
        if (Math.abs(b.minY - top) > 1e-6) return;
        for (int x = (int)Math.floor(b.minX); x < b.maxX; x++) {
            for (int z = (int)Math.floor(b.minZ); z < b.maxZ; z++) {
                double overlap = (Math.min(b.maxX, x + 1.0) - Math.max(b.minX, x))
                        * (Math.min(b.maxZ, z + 1.0) - Math.max(b.minZ, z));
                if (overlap <= 1e-8) continue;
                var pos = new net.minecraft.util.math.BlockPos(x, top - 1, z);
                TerracePaid paid = TERRACE_PAID.get(pos);
                if (paid == null || !paid.state().isOf(net.minecraft.block.Blocks.COBBLESTONE)
                        || !world.isChunkLoaded(new net.minecraft.util.math.ChunkPos(pos).toLong())) continue;
                if (!world.getBlockState(pos).equals(paid.state())) {
                    TERRACE_PAID.remove(pos);
                    terraceEmit(f, actor.getUuid(), "PAID_CELL_STATE_DRIFT", "cell=" + pos + " previous=" + paid);
                    continue;
                }
                terraceEmit(f, actor.getUuid(), "GROUNDED_PAID_CONTACT",
                        "tick=" + world.getTime() + " cell=" + pos + " paid=" + paid
                        + " feetY=" + b.minY + " overlap=" + overlap + " box=" + b);
            }
        }
    }
"""


def patches():
    paths, sites = bounded.patches()
    paths[w11.GOAL] = instrument_goal(paths[w11.GOAL])
    paths[COORDINATOR] = instrument_coordinator(COORDINATOR.read_text(encoding="utf8"))
    paths[EXECUTOR] = instrument_executor(EXECUTOR.read_text(encoding="utf8"))
    paths[TELEMETRY] = once(paths[TELEMETRY], "    private W11PerfTelemetry() {}",
                            "    private W11PerfTelemetry() {}\n" + HELPERS)
    paths[TELEMETRY] = once(paths[TELEMETRY], "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);",
                            "            DIST[f][i] = Math.sqrt(dx*dx + dy*dy + dz*dz);\n"
                            "            terraceContact(f, world, e);")
    return paths, {**sites, "observer_mode": "bounded_terrace_decision_v1",
                   "diagnostic_only": True, "trace_prefix": "TERRACE_DECISION",
                   "contact_scope": "grounded live paid full-cobble geometric contact; not exclusive support"}


def source_verifier(expected_commit, measured):
    result = w11.verify_checked_out_source()
    check(result["commit"] == expected_commit, "Expected exact committed source mismatch")
    if measured:
        baseline = BASE_PRODUCTION_TREE
        current = subprocess.check_output(["git", "rev-parse", "HEAD:src/main"], cwd=w11.ROOT, text=True).strip()
        check(current != baseline, "Unchanged original production tree: no diagnostic physical rerun")
        result["baseline_production_tree"] = baseline
        result["measured_production_tree"] = current
    return result


def summarize(runtime, fixture_dir):
    result = bounded.summarize(runtime, fixture_dir)
    result["diagnostic_only"] = True
    result["diagnostic_timing_scope"] = "includes decision/contact logging; not performance qualification"
    return result


def main():
    p = argparse.ArgumentParser(description=__doc__)
    modes = p.add_mutually_exclusive_group(required=True)
    modes.add_argument("--verify-only", action="store_true")
    modes.add_argument("--run-approved", action="store_true",
                       help="Only after explicit approval of materially improved consolidated source")
    p.add_argument("--expected-commit", required=True)
    a = p.parse_args()
    check(len(a.expected_commit) == 40 and all(c in "0123456789abcdef" for c in a.expected_commit),
          "Expected full lowercase commit SHA")
    if a.verify_only:
        source_verifier(a.expected_commit, False)
        compile(bounded.stage_fixture(bounded.original()), "locked_terrace_fixture.py", "exec")
        _, sites = patches()
        print("TERRACE_DECISION_ANCHORS_OK", json.dumps(sites), cloud.git_sha())
    else:
        w11.run(fixture_source=bounded.original(), fixture_stage=bounded.stage_fixture,
                observer_patches=patches, summarizer=summarize, fixture_lock=bounded.LOCK,
                source_verifier=lambda: source_verifier(a.expected_commit, True))


if __name__ == "__main__":
    main()
