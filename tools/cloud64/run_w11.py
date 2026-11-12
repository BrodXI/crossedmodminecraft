#!/usr/bin/env python3
"""W11 480-tick observer, ephemeral cloud-only; no production source changes."""
import argparse
import csv
from datetime import datetime
import json
import math
import os
from pathlib import Path
import re
import shutil
import signal
import statistics
import struct
import subprocess
import sys
import time
import uuid

import run_cloud64 as cloud

ROOT = cloud.ROOT
ASSETS = Path(__file__).parent / "w11"
EVIDENCE = cloud.EVIDENCE
LOCKS = {
    "fixture.py": "17d909b7720ac025ab335617dd8306b5e4f19a683e6525a89ffc7c8f3f85ae43",
    "W11PerfTelemetry.java": "3fc5713e24dc14b39faaf20b4dfb57d3eefc2980dac197a39ab6516ff6b04007",
    "W11PerfTickMixin.java": "164d5fdcdfe01b281d2a46dab36ea7cff8746317541bbe7b8656c86ed7d68e49",
}
AI = ROOT / "src/main/java/com/branrod/crossednomad/entity/ai"
GOAL = AI / "CrossedTraversalGoal.java"
FAIR = AI / "CrossedFairPlannerBudget.java"
PLANNER = AI / "CrossedTerrainPlanner.java"
MIXINS = ROOT / "src/main/resources/crossed_nomad.mixins.json"
NAMES = ("w11-ticks.csv", "w11-actors.csv", "w11-identity.csv", "w11-closed.ack")
TICKS = 480
RECORDING = "CrossedW11"
JVM_PID_RECEIPT = "w11-jvm.pid"


def check(value, why):
    if not value:
        raise RuntimeError(why)


def verify_checked_out_source():
    """New immutable scenarios measure the exact clean dispatched commit."""
    check(not os.environ.get("CROSSED64_CANDIDATE", "").strip(),
          "This scenario requires an exact committed source, not an archive overlay")
    head = cloud.git_sha()
    if os.environ.get("GITHUB_ACTIONS") == "true":
        check(head == os.environ.get("GITHUB_SHA"), "Dispatched source commit mismatch")
    paths = ("src", "build.gradle", "settings.gradle", "gradle.properties", "gradle", "gradlew")
    subprocess.run(["git", "-c", "core.filemode=false", "diff", "--exit-code", "HEAD", "--", *paths],
                   cwd=ROOT, check=True)
    for options in (("--others", "--exclude-standard"), ("--others", "--ignored", "--exclude-standard")):
        extra = subprocess.check_output(["git", "ls-files", *options, "--", *paths], cwd=ROOT, text=True)
        check(not extra.strip(), "Uncommitted source/build files: " + extra)
    return {"commit": head, "git_trees": {p: subprocess.check_output(
        ["git", "rev-parse", "HEAD:" + p], cwd=ROOT, text=True).strip() for p in paths}}


def once(text, old, new):
    check(text.count(old) == 1, "Unexpected instrumentation anchor: " + old)
    return text.replace(old, new, 1)


def verify_assets():
    for name, digest in LOCKS.items():
        check(cloud.sha((ASSETS / name).read_bytes()) == digest, "W11 asset lock mismatch: " + name)


def stage_fixture(source):
    fixture = once(source, "import json\n", "import json\nimport os\n")
    fixture = once(fixture, "closed=wait_closed(HERE.parent)",
                   "closed=wait_closed(pathlib.Path(os.environ['CROSSED64_RUNTIME']))")
    # The driver dumps the recording after all final witnesses, before shutdown.
    fixture = once(fixture, '        mark=cmd(r,"tag V7P0 add crossed_w11_perf_active")',
        '''        for traced_slot in (30, 31, 34, 35, 39):
            selected = f"@e[tag=V7M{traced_slot},limit=1]"
            trace = cmd(r, f"tag {selected} add crossed_nomad.ground_pursuit_debug")
            if "Added tag" not in trace:
                raise AssertionError(f"W11 failed to tag original slot {traced_slot}: {trace}")
            print("W11_LOWER_RING_TRACE_SLOT", traced_slot, flush=True)
        mark=cmd(r,"tag V7P0 add crossed_w11_perf_active")''')
    return once(fixture, '        try:cmd(r,"stop")\n        except Exception as e:print("SERVER_STOP_WARNING",repr(e),flush=True)',
                '        print("W11_DRIVER_OWNS_SHUTDOWN",flush=True)')


def stage_telemetry(source):
    # Capture from the actual game JVM after all measured frames, not a Gradle
    # launcher or external attach process. The unchanged CSV ack follows dump.
    return once(source, '            Path pending = Path.of("w11-closed.ack.tmp");',
        '''            var recordings = jdk.jfr.FlightRecorder.getFlightRecorder().getRecordings().stream()
                    .filter(recording -> recording.getName().equals("CrossedW11")).toList();
            Path measuredProfile = Path.of("w11-measured.jfr");
            if (recordings.size() != 1 || Files.exists(measuredProfile))
                throw new IOException("Expected unique fresh W11 measurement recording");
            recordings.get(0).dump(measuredProfile);
            if (Files.size(measuredProfile) == 0) throw new IOException("Empty W11 measurement recording");
            Files.writeString(Path.of("w11-jvm.pid"), Long.toString(ProcessHandle.current().pid()),
                    java.nio.file.StandardOpenOption.CREATE_NEW);
            Path pending = Path.of("w11-closed.ack.tmp");''')


def server_jvm_identity(runtime, proc_root=Path("/proc"), readlink=os.readlink):
    """Use the measured JVM's own PID, not Gradle's process group or argv."""
    raw = (runtime/JVM_PID_RECEIPT).read_text(encoding="utf8").strip()
    check(raw.isdecimal() and int(raw) > 1, "Invalid measured JVM PID")
    pid = int(raw)
    entry = proc_root/str(pid)
    check(Path(readlink(entry/"cwd")).resolve() == runtime.resolve(), "Measured JVM runtime differs")
    check(Path(readlink(entry/"exe")).name == "java", "Measured PID is not a Java executable")
    # Linux proc(5): starttime is field 22. The parenthesized comm may contain spaces.
    fields = (entry/"stat").read_text(encoding="utf8").rsplit(")", 1)[1].split()
    check(len(fields) > 19 and fields[19].isdecimal(), "Invalid measured JVM start time")
    return pid, int(fields[19])


def capture_shutdown_threads(runtime, evidence, identity):
    """Best-effort post-measurement diagnostics; never convert a failed stop to success."""
    path = evidence / "shutdown-thread-dump.txt"
    try:
        check(identity is not None, "Measured JVM identity unavailable before shutdown")
        check(server_jvm_identity(runtime) == identity, "Measured JVM identity changed before attach")
        pid, starttime = identity
        result = subprocess.run(["jcmd", str(pid), "Thread.print", "-l"],
                                capture_output=True, text=True, timeout=20)
        path.write_text(f"server_pid={pid} starttime={starttime} exit={result.returncode}\n" +
                        result.stdout + result.stderr, encoding="utf8")
    except (OSError, RuntimeError, ValueError, IndexError, subprocess.TimeoutExpired) as exc:
        path.write_text(f"Shutdown diagnostic unavailable: {type(exc).__name__}: {exc}\n",
                        encoding="utf8")


def drain_shutdown_tickets(r, evidence, *, clock=time.monotonic, sleep=time.sleep):
    """Release the ephemeral runner and forced tickets AFTER the final witness.

    Vanilla 1.21.1 can repeatedly requeue a chunk unload during shutdown when
    its saving future is done but its generation references have not drained.
    Give ordinary server ticks a bounded opportunity to finish those tasks
    before requesting a normal save-and-stop. Never change measured gameplay.
    """
    check((evidence/"w11-measured-verdict.json").is_file(), "Teardown before measured verdict")
    receipt = {"minimum_drain_ticks":100, "complete":False, "commands":[]}
    def command(value):
        response = r.cmd(value)
        receipt["commands"].append({"command":value,"response":response})
        return response
    def game_tick():
        response = command("time query gametime")
        match = re.search(r"(?i)\btime is\s+(\d+)\b", response)
        check(match is not None, "Cannot verify post-measurement server tick")
        return int(match.group(1))
    try:
        command("player V7P0 stop")
        command("player V7P0 kill")
        command("forceload remove all")
        deadline = clock() + 120
        start = None
        while clock() < deadline:
            players = command("list")
            match = re.search(r"(?i)\bthere are\s+(\d+)\s+of a max of\s+\d+\s+players online", players)
            check(match is not None, "Cannot verify ephemeral runner disconnect")
            tick = game_tick()
            if int(match.group(1)) == 0:
                if start is None:
                    start = tick
                    receipt["drain_start_tick"] = tick
                check(tick >= start, "Post-measurement server time regressed")
                if tick-start >= receipt["minimum_drain_ticks"]:
                    receipt["drain_end_tick"] = tick
                    receipt["complete"] = True
                    break
            else:
                start = None
            sleep(1)
        check(receipt["complete"], "Post-measurement ticket drain did not finish")
    finally:
        (evidence/"shutdown-drain.json").write_text(json.dumps(receipt,indent=2)+"\n",encoding="utf8")


def stop_server(proc, evidence):
    from rcon_client import Rcon
    r = Rcon()
    try:
        drain_shutdown_tickets(r,evidence)
        try: r.cmd("stop")
        except (OSError, ConnectionError): pass  # stop may close its socket
    finally:
        r.close()
    check(proc.wait(timeout=240)==0, "Server did not stop cleanly")


def patches():
    verify_assets()
    goal = GOAL.read_text(encoding="utf8")
    check(re.search(r"MAX_PLANS_PER_SERVER_TICK\s*=\s*4\s*;", goal) and
          re.search(r"MAX_PROBES_PER_SERVER_TICK\s*=\s*32\s*;", goal), "4/32 cap mismatch")
    plan = r"tryAcquirePlannerSlot\(world(?:,\s*PlannerSite\.[A-Z0-9_]+)?\)"
    probe = r"acquireProbe\(world,\s*now,\s*([A-Za-z0-9_]+|\d+),\s*(?:invalidated|false)\)"
    goal, np = re.subn(plan, lambda m: "W11PerfTelemetry.plan(this.mob, world.getServer().getOverworld().getTime(), " + m[0] + ")", goal)
    goal, nq = re.subn(probe, lambda m: "W11PerfTelemetry.probe(this.mob, " + m[1] + ", " + m[0] + ")", goal)
    check(np == len(re.findall(r"tryAcquirePlannerSlot\(world\b", goal)) and np >= 6 and
          nq == len(re.findall(r"acquireProbe\(world\b", goal)) and nq >= 2, "Unobserved Goal acquisition site")
    # Diagnostic only: dump the actual first-veto/first-accepted decision when
    # selected original actors reach the physically supported lower cliff ring.
    # This changes only the ephemeral cloud server source, not shipped gameplay.
    front_wall = '''\t\tif (!face) { return null; }
\t\treturn admitFrontWallCertification(world, next, detourEnd, now, null, null).plan();'''
    front_wall_trace = '''
\t\tif (groundPursuitDebugEnabled(next)) {
\t\t\tCrossedNomad.LOGGER.info(
\t\t\t\t"[GroundPursuitDebug] event=FRONT_WALL_GATE tick={} mob={} actor={} detourEnd={} target={} rise={} face={} plannerEligible={}",
\t\t\t\tnow, this.mob.getId(), this.mob.getBlockPos(), detourEnd,
\t\t\t\tnext.position(), rise, face, now >= this.nextTerrainPlanAt);
\t\t}
'''
    goal = once(goal, front_wall, front_wall_trace + front_wall)
    decision_anchor = '''\t\t\t\t\tboolean sharedRouteConflict = usefulPartial
\t\t\t\t\t\t\t&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
\t\t\t\t\t\t\t\t\tthis.mob, next.position(), next.token(),
\t\t\t\t\t\t\t\t\tremainingNaturalRouteCells(fresh));'''
    decision_trace = '''
\t\t\t\t\tif (groundPursuitDebugEnabled(next)) {
\t\t\t\t\t\tCrossedNomad.LOGGER.info(
\t\t\t\t\t\t\t"[GroundPursuitDebug] event=LOWER_RING_DECISION tick={} mob={} actor={} player={} live={} fresh={} usefulPartial={} exhausted={} conflict={} pending={} climb={} elevatedWatch={} exhaustedWatchUnchecked={} lease={}",
\t\t\t\t\t\t\tnow, this.mob.getId(), this.mob.getBlockPos(), next.position(),
\t\t\t\t\t\t\tgroundPursuitPathReceipt(live), groundPursuitPathReceipt(fresh),
\t\t\t\t\t\t\tusefulPartial, exhaustedFrontier, sharedRouteConflict,
\t\t\t\t\t\t\tthis.pendingAction != null, this.movementKit.isActive(),
\t\t\t\t\t\t\tthis.elevatedPartialStallWatch.isTracking(),
\t\t\t\t\t\t\tfalse /* no read-only tracking accessor in this source */,
\t\t\t\t\t\t\tCrossedTerrainCoordinator.getSharedRouteDebugSummary(
\t\t\t\t\t\t\t\tthis.mob, next.position(), next.token()));
\t\t\t\t\t}
'''
    goal = once(goal, decision_anchor, decision_anchor + decision_trace)
    # Additional isolated evidence for the exhausted lower-frontier path.
    gate = '''\t\t\t\t\tif (frontWallPlan == null && !liveComplete
\t\t\t\t\t\t\t&& (!usefulPartial || exhaustedFrontier)
\t\t\t\t\t\t\t&& this.lastProbe == TraversalEscalation.Probe.FAILED
\t\t\t\t\t\t\t&& fresh != null && (fresh.reachesTarget() || exhaustedFrontier)) {
\t\t\t\t\t\tfrontWallPlan = certifyExhaustedFrontWallTopOut(world, next, now);
\t\t\t\t\t}'''
    gate_trace = '''
\t\t\t\t\tif (groundPursuitDebugEnabled(next)) {
\t\t\t\t\t\tCrossedNomad.LOGGER.info(
\t\t\t\t\t\t\t"[GroundPursuitDebug] event=EXHAUSTED_GATE tick={} mob={} actor={} player={} useful={} exhausted={} probe={} escalation={} fresh={} nextPlanAt={}",
\t\t\t\t\t\t\tnow, this.mob.getId(), this.mob.getBlockPos(), next.position(),
\t\t\t\t\t\t\tusefulPartial, exhaustedFrontier, this.lastProbe, this.escalation.isConfirmed(),
\t\t\t\t\t\t\tgroundPursuitPathReceipt(fresh), this.nextTerrainPlanAt);
\t\t\t\t\t}
'''
    gate_out = '''
\t\t\t\t\tif (groundPursuitDebugEnabled(next)) {
\t\t\t\t\t\tCrossedNomad.LOGGER.info(
\t\t\t\t\t\t\t"[GroundPursuitDebug] event=EXHAUSTED_GATE_RESULT tick={} mob={} attempted={} plan={} mutation={}",
\t\t\t\t\t\t\tnow, this.mob.getId(), attemptedExhaustedTopOut,
\t\t\t\t\t\t\tfrontWallPlan != null, firstMutation(frontWallPlan));
\t\t\t\t\t}
'''
    replacement = gate_trace + '''\t\t\t\t\tboolean attemptedExhaustedTopOut = false;
''' + gate.replace(
        'frontWallPlan = certifyExhaustedFrontWallTopOut(world, next, now);',
        'attemptedExhaustedTopOut = true;\n\t\t\t\t\t\tfrontWallPlan = certifyExhaustedFrontWallTopOut(world, next, now);'
    ) + gate_out
    goal = once(goal, gate, replacement)
    proof = '''\t\tif (!adjacentSolidFace) { return null; }
\t\t// Reuse the existing FRONT_WALL admission site, not an extra planner
\t\t// callsite. Its shared hard cap, scheduler and telemetry remain exact.
\t\treturn admitFrontWallCertification(world, next, null, now, null, null, true).plan();'''
    proof_diagnostic = '''
\t\tif (this.mob.getCommandTags().contains(GROUND_PURSUIT_DEBUG_TAG)) {
\t\t\tCrossedNomad.LOGGER.info(
\t\t\t\t"[GroundPursuitDebug] event=EXHAUSTED_CERT_FACE tick={} mob={} actor={} target={} rise={} material={} face={} nextPlanAt={}",
\t\t\t\tnow, this.mob.getId(), start, next.position(), rise,
\t\t\t\tthis.mob.getBuildBlocksAvailable(), adjacentSolidFace, this.nextTerrainPlanAt);
\t\t}
\t\tif (!adjacentSolidFace) { return null; }
\t\t// Reuse the existing FRONT_WALL admission site, not an extra planner
\t\t// callsite. Its shared hard cap, scheduler and telemetry remain exact.
\t\tFrontWallCertification certificate = admitFrontWallCertification(world, next, null, now, null, null, true);
\t\tif (this.mob.getCommandTags().contains(GROUND_PURSUIT_DEBUG_TAG)) {
\t\t\tCrossedNomad.LOGGER.info(
\t\t\t\t"[GroundPursuitDebug] event=EXHAUSTED_CERT_RESULT tick={} mob={} admitted={} plan={} first={} actions={}",
\t\t\t\tnow, this.mob.getId(), certificate.admitted(), certificate.plan() != null,
\t\t\t\tfirstMutation(certificate.plan()),
\t\t\t\tcertificate.plan() == null ? 0 : certificate.plan().actions().size());
\t\t}
\t\treturn certificate.plan();'''
    goal = once(goal, proof, proof_diagnostic)
    planner = PLANNER.read_text(encoding="utf8")
    planner = once(planner, "private static Optional<TerrainPlan> findFrontWallTopOut(\n\t\t\tTerrainView terrain, BlockPos start, BlockPos objective, BlockPos detourEnd, Capabilities caps,\n\t\t\tSet<TerrainActionKey> forbidden, PlannerWorkBudget outerWork, boolean requireCrossedDetour) {\n\t\tlong dx = (long) objective.getX() - start.getX();\n\t\tlong dz = (long) objective.getZ() - start.getZ();\n\t\tint targetRise = objective.getY() - start.getY();\n\t\tboolean higherCrown = hasSupportedHigherFrontWallCrown(\n\t\t\t\tterrain, start, objective, detourEnd, caps, targetRise);\n\t\tint rise = targetRise + (higherCrown ? 1 : 0);\n\t\tint horizon = Math.min(MAX_VERIFIED_HORIZONTAL_FRONTIER, caps.horizontalRadius() * 4);\n\t\tif (rise < 1 || rise > caps.verticalRange() || rise > caps.maxPlacements()\n\t\t\t\t|| rise > caps.maxActions()\n\t\t\t\t|| exceedsManhattanHorizon(dx, dz, horizon)) {\n\t\t\treturn Optional.empty();\n\t\t}\n\t\t// This shortcut is specifically an exterior wall ascent, not a free-standing\n\t\t// tower. Every pillar and the landing are checked by the existing geometry.\n\t\tboolean besideWall = false;\n\t\tfor (Direction direction : HORIZONTAL_DIRECTIONS) {\n\t\t\tBlockPos wall = start.offset(direction);\n\t\t\tCell low = terrain.cell(wall);\n\t\t\tCell high = terrain.cell(wall.up());\n\t\t\tif ((long) direction.getOffsetX() * dx + (long) direction.getOffsetZ() * dz > 0\n\t\t\t\t\t&& low.loaded() && low.solid() && !low.hazardous()\n\t\t\t\t\t&& (rise == 1 || high.loaded() && high.solid() && !high.hazardous())) {\n\t\t\t\tbesideWall = true;\n\t\t\t\tbreak;\n\t\t\t}\n\t\t}\n\t\tCell floor = terrain.cell(start.down());\n\t\tCell feet = terrain.cell(start);\n\t\tCell head = terrain.cell(start.up());\n\t\tif (!besideWall || !floor.loaded() || !floor.solid() || floor.hazardous()\n\t\t\t\t|| !feet.loaded() || !feet.passable() || feet.hazardous()\n\t\t\t\t|| !head.loaded() || !head.passable() || head.hazardous() || !terrain.bodyClear(start)) {\n\t\t\treturn Optional.empty();\n\t\t}\n\t\t// The same bounded direct-vertical allowance used by the existing retry.\n\t\tPlannerWorkBudget work = outerWork.slice(Math.min(outerWork.remaining(),\n\t\t\t\tMath.max(32, saturatingMultiply(Math.max(1, caps.verticalRange()), 8))));\n\t\tCapabilities pillar = new Capabilities(false, false, true, false, BreakTier.NONE, false,\n\t\t\t\tcaps.maxPlacements(), 0, caps.maxSafeDrop(), 0, caps.verticalRange(),\n\t\t\t\tcaps.maxExpandedNodes(), caps.maxActions(), caps.goalRangeSquared(), caps.goalVerticalRange());\n\t\tCapabilities proofGoal = higherCrown\n\t\t\t\t? new Capabilities(caps.canPlaceSupport(), caps.canBuildUp(), caps.canPillar(), caps.canBreak(),\n\t\t\t\t\t\tcaps.maxBreakTier(), caps.canOpen(), caps.maxPlacements(), caps.maxBreaks(),\n\t\t\t\t\t\tcaps.maxSafeDrop(), caps.horizontalRadius(), caps.verticalRange(),\n\t\t\t\t\t\tcaps.maxExpandedNodes(), caps.maxActions(), Math.max(2.25D, caps.goalRangeSquared()),\n\t\t\t\t\t\tcaps.goalVerticalRange())\n\t\t\t\t: caps;\n\t\tNode top = Node.start(start, heuristic(start, objective));\n\t\tPriorityQueue<Node> queue = new PriorityQueue<>(Comparator.comparingDouble(Node::estimatedTotalCost));\n\t\tMap<StateKey, List<SearchLabel>> labels = new HashMap<>();\n\t\tSearchBudget generated = new SearchBudget(rise);\n\t\tfor (int step = 0; step < rise; step++) {\n\t\t\tif (!work.tryConsume() || !addPillarTransition(terrain, queue, labels, top,\n\t\t\t\t\tobjective, start, pillar, forbidden, generated)) { return Optional.empty(); }\n\t\t\ttop = queue.poll();\n\t\t\tif (top == null) { return Optional.empty(); }\n\t\t}\n\t\t// Both axis orderings are deterministic witnesses. A route must walk on\n\t\t// real solid support from the pillar top all the way to a valid goal stand.\n\t\tSet<List<Direction>> routes = new LinkedHashSet<>(2);\n\t\troutes.add(axisOrderedRoute(dx, dz, true, horizon));\n\t\troutes.add(axisOrderedRoute(dx, dz, false, horizon));\n\t\tfor (List<Direction> route : routes) {\n\t\t\tBlockPos cursor = top.feet();\n\t\t\tif (route.isEmpty()) { continue; }\n\t\t\tDirection first = route.get(0);\n\t\t\tif (requireCrossedDetour && !crossesFrontWallPlane(start, detourEnd, first)) { continue; }\n\t\t\tBlockPos face = start.offset(first);\n\t\t\tboolean fullFace = true;\n\t\t\tfor (int y = 0; y < rise; y++) {\n\t\t\t\tif (!work.tryConsume()) { return Optional.empty(); }\n\t\t\t\tCell wall = terrain.cell(face.up(y));\n\t\t\t\tif (!wall.loaded() || !wall.solid() || wall.hazardous() || wall.openable()) {\n\t\t\t\t\tfullFace = false;\n\t\t\t\t\tbreak;\n\t\t\t\t}\n\t\t\t}\n\t\t\tif (!fullFace) { continue; }\n\t\t\tfor (Direction direction : route) {\n\t\t\t\tif (!work.tryConsume()) { return Optional.empty(); }\n\t\t\t\tBlockPos next = cursor.offset(direction);\n\t\t\t\tCell nextFloor = terrain.cell(next.down());\n\t\t\t\tCell nextFeet = terrain.cell(next);\n\t\t\t\tCell nextHead = terrain.cell(next.up());\n\t\t\t\tif (!nextFloor.loaded() || !nextFloor.solid() || nextFloor.hazardous() || nextFloor.openable()\n\t\t\t\t\t\t|| !nextFeet.loaded() || !nextFeet.passable() || nextFeet.hazardous()\n\t\t\t\t\t\t|| !nextHead.loaded() || !nextHead.passable() || nextHead.hazardous()\n\t\t\t\t\t\t|| terrain.occupied(next) || !terrain.bodyClear(next, top.placed(), top.broken(), top.opened())\n\t\t\t\t\t\t|| !terrain.landTransitionClear(cursor, next, top.placed(), top.broken(), top.opened())\n\t\t\t\t\t\t|| isForbiddenAction(forbidden, ActionType.MOVE, next, cursor, next)) { break; }\n\t\t\t\tcursor = next;\n\t\t\t\tif (isVirtualGoal(terrain, cursor, objective, proofGoal,\n\t\t\t\t\t\ttop.placed(), top.broken(), top.opened())) {\n\t\t\t\t\treturn Optional.of(reconstruct(top, start, objective, outerWork.totalUsed(), false));\n\t\t\t\t}\n\t\t\t}\n\t\t}\n\t\treturn Optional.empty();\n\t}\n", "private static Optional<TerrainPlan> findFrontWallTopOut(\n\t\t\tTerrainView terrain, BlockPos start, BlockPos objective, BlockPos detourEnd, Capabilities caps,\n\t\t\tSet<TerrainActionKey> forbidden, PlannerWorkBudget outerWork, boolean requireCrossedDetour) {\n\t\tboolean traceW11 = terrain instanceof WorldTerrainView t && t.mob.getCommandTags().contains(\"crossed_nomad.ground_pursuit_debug\");\n\t\tlong dx = (long) objective.getX() - start.getX();\n\t\tlong dz = (long) objective.getZ() - start.getZ();\n\t\tint targetRise = objective.getY() - start.getY();\n\t\tboolean higherCrown = hasSupportedHigherFrontWallCrown(\n\t\t\t\tterrain, start, objective, detourEnd, caps, targetRise);\n\t\tint rise = targetRise + (higherCrown ? 1 : 0);\n\t\tint horizon = Math.min(MAX_VERIFIED_HORIZONTAL_FRONTIER, caps.horizontalRadius() * 4);\n\t\tif (rise < 1 || rise > caps.verticalRange() || rise > caps.maxPlacements()\n\t\t\t\t|| rise > caps.maxActions()\n\t\t\t\t|| exceedsManhattanHorizon(dx, dz, horizon)) {\n\t\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=LIMIT src={} obj={} rise={} vr={} maxPlace={} maxAct={} horizon={} dx={} dz={}\",\n\t\t\t\tstart, objective, rise, caps.verticalRange(), caps.maxPlacements(), caps.maxActions(), horizon, dx, dz);\n\t\t\treturn Optional.empty();\n\t\t}\n\t\t// This shortcut is specifically an exterior wall ascent, not a free-standing\n\t\t// tower. Every pillar and the landing are checked by the existing geometry.\n\t\tboolean besideWall = false;\n\t\tfor (Direction direction : HORIZONTAL_DIRECTIONS) {\n\t\t\tBlockPos wall = start.offset(direction);\n\t\t\tCell low = terrain.cell(wall);\n\t\t\tCell high = terrain.cell(wall.up());\n\t\t\tif ((long) direction.getOffsetX() * dx + (long) direction.getOffsetZ() * dz > 0\n\t\t\t\t\t&& low.loaded() && low.solid() && !low.hazardous()\n\t\t\t\t\t&& (rise == 1 || high.loaded() && high.solid() && !high.hazardous())) {\n\t\t\t\tbesideWall = true;\n\t\t\t\tbreak;\n\t\t\t}\n\t\t}\n\t\tCell floor = terrain.cell(start.down());\n\t\tCell feet = terrain.cell(start);\n\t\tCell head = terrain.cell(start.up());\n\t\tif (!besideWall || !floor.loaded() || !floor.solid() || floor.hazardous()\n\t\t\t\t|| !feet.loaded() || !feet.passable() || feet.hazardous()\n\t\t\t\t|| !head.loaded() || !head.passable() || head.hazardous() || !terrain.bodyClear(start)) {\n\t\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=SOURCE src={} obj={} wall={} floor={} feet={} head={} bodyClear={}\",\n\t\t\t\tstart, objective, besideWall, floor, feet, head, terrain.bodyClear(start));\n\t\t\treturn Optional.empty();\n\t\t}\n\t\t// The same bounded direct-vertical allowance used by the existing retry.\n\t\tPlannerWorkBudget work = outerWork.slice(Math.min(outerWork.remaining(),\n\t\t\t\tMath.max(32, saturatingMultiply(Math.max(1, caps.verticalRange()), 8))));\n\t\tCapabilities pillar = new Capabilities(false, false, true, false, BreakTier.NONE, false,\n\t\t\t\tcaps.maxPlacements(), 0, caps.maxSafeDrop(), 0, caps.verticalRange(),\n\t\t\t\tcaps.maxExpandedNodes(), caps.maxActions(), caps.goalRangeSquared(), caps.goalVerticalRange());\n\t\tCapabilities proofGoal = higherCrown\n\t\t\t\t? new Capabilities(caps.canPlaceSupport(), caps.canBuildUp(), caps.canPillar(), caps.canBreak(),\n\t\t\t\t\t\tcaps.maxBreakTier(), caps.canOpen(), caps.maxPlacements(), caps.maxBreaks(),\n\t\t\t\t\t\tcaps.maxSafeDrop(), caps.horizontalRadius(), caps.verticalRange(),\n\t\t\t\t\t\tcaps.maxExpandedNodes(), caps.maxActions(), Math.max(2.25D, caps.goalRangeSquared()),\n\t\t\t\t\t\tcaps.goalVerticalRange())\n\t\t\t\t: caps;\n\t\tNode top = Node.start(start, heuristic(start, objective));\n\t\tPriorityQueue<Node> queue = new PriorityQueue<>(Comparator.comparingDouble(Node::estimatedTotalCost));\n\t\tMap<StateKey, List<SearchLabel>> labels = new HashMap<>();\n\t\tSearchBudget generated = new SearchBudget(rise);\n\t\tfor (int step = 0; step < rise; step++) {\n\t\t\tif (!work.tryConsume()) {\n\t\t\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=PILLAR_BUDGET step={} remaining={}\", step, work.remaining());\n\t\t\t\treturn Optional.empty();\n\t\t\t}\n\t\t\tif (!addPillarTransition(terrain, queue, labels, top,\n\t\t\t\t\tobjective, start, pillar, forbidden, generated)) {\n\t\t\t\tif (traceW11) {\n\t\t\t\t\tBlockPos pos = top.feet();\n\t\t\t\t\tCrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=PILLAR_REFUSED step={} pos={} placement={} stand={} head={} blockOccupied={} standOccupied={} pillarBuildable={} remaining={}\",\n\t\t\t\t\t\tstep, pos, virtualCell(terrain, top, pos),\n\t\t\t\t\t\tvirtualCell(terrain, top, pos.up()),\n\t\t\t\t\t\tvirtualCell(terrain, top, pos.up(2)),\n\t\t\t\t\t\tterrain.blockOccupied(pos), terrain.occupied(pos.up()),\n\t\t\t\t\t\tterrain.pillarBuildable(pos), work.remaining());\n\t\t\t\t}\n\t\t\t\treturn Optional.empty();\n\t\t\t}\n\t\t\ttop = queue.poll();\n\t\t\tif (top == null) {\n\t\t\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=PILLAR_EMPTY_QUEUE step={}\", step);\n\t\t\t\treturn Optional.empty();\n\t\t\t}\n\t\t}\n\t\t// Both axis orderings are deterministic witnesses. A route must walk on\n\t\t// real solid support from the pillar top all the way to a valid goal stand.\n\t\tSet<List<Direction>> routes = new LinkedHashSet<>(2);\n\t\troutes.add(axisOrderedRoute(dx, dz, true, horizon));\n\t\troutes.add(axisOrderedRoute(dx, dz, false, horizon));\n\t\tfor (List<Direction> route : routes) {\n\t\t\tBlockPos cursor = top.feet();\n\t\t\tif (route.isEmpty()) { continue; }\n\t\t\tDirection first = route.get(0);\n\t\t\tif (requireCrossedDetour && !crossesFrontWallPlane(start, detourEnd, first)) { continue; }\n\t\t\tBlockPos face = start.offset(first);\n\t\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=ROUTE_CANDIDATE src={} target={} top={} first={} face={} count={} left={}\",\n\t\t\t\tstart, objective, cursor, first, face, route.size(), work.remaining());\n\t\t\tboolean fullFace = true;\n\t\t\tfor (int y = 0; y < rise; y++) {\n\t\t\t\tif (!work.tryConsume()) { return Optional.empty(); }\n\t\t\t\tCell wall = terrain.cell(face.up(y));\n\t\t\t\tif (!wall.loaded() || !wall.solid() || wall.hazardous() || wall.openable()) {\n\t\t\t\t\tfullFace = false;\n\t\t\t\t\tbreak;\n\t\t\t\t}\n\t\t\t}\n\t\t\tif (!fullFace) {\n\t\t\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=FACE_INVALID face={} first={} left={}\", face, first, work.remaining());\n\t\t\t\tcontinue;\n\t\t\t}\n\t\t\tfor (Direction direction : route) {\n\t\t\t\tif (!work.tryConsume()) {\n\t\t\t\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=ROUTE_BUDGET direction={} cursor={}\", direction, cursor);\n\t\t\t\t\treturn Optional.empty();\n\t\t\t\t}\n\t\t\t\tBlockPos next = cursor.offset(direction);\n\t\t\t\tCell nextFloor = terrain.cell(next.down());\n\t\t\t\tCell nextFeet = terrain.cell(next);\n\t\t\t\tCell nextHead = terrain.cell(next.up());\n\t\t\t\tboolean floorBad = !nextFloor.loaded() || !nextFloor.solid() || nextFloor.hazardous() || nextFloor.openable();\n\t\t\t\tboolean feetBad = !nextFeet.loaded() || !nextFeet.passable() || nextFeet.hazardous();\n\t\t\t\tboolean headBad = !nextHead.loaded() || !nextHead.passable() || nextHead.hazardous();\n\t\t\t\tboolean occupied = !floorBad && !feetBad && !headBad && terrain.occupied(next);\n\t\t\t\tboolean bodyBad = !floorBad && !feetBad && !headBad && !occupied\n\t\t\t\t\t\t&& !terrain.bodyClear(next, top.placed(), top.broken(), top.opened());\n\t\t\t\tboolean sweepBad = !floorBad && !feetBad && !headBad && !occupied && !bodyBad\n\t\t\t\t\t\t&& !terrain.landTransitionClear(cursor, next, top.placed(), top.broken(), top.opened());\n\t\t\t\tboolean forbiddenMove = !floorBad && !feetBad && !headBad && !occupied && !bodyBad && !sweepBad\n\t\t\t\t\t\t&& isForbiddenAction(forbidden, ActionType.MOVE, next, cursor, next);\n\t\t\t\tif (floorBad || feetBad || headBad || occupied || bodyBad || sweepBad || forbiddenMove) {\n\t\t\t\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=ROUTE_REJECT cursor={} next={} dir={} floorBad={} feetBad={} headBad={} occupied={} bodyBad={} sweepBad={} forbidden={} floor={} feet={} head={} remaining={}\",\n\t\t\t\t\t\tcursor, next, direction, floorBad, feetBad, headBad, occupied, bodyBad, sweepBad, forbiddenMove,\n\t\t\t\t\t\tnextFloor, nextFeet, nextHead, work.remaining());\n\t\t\t\t\tbreak;\n\t\t\t\t}\n\t\t\t\tcursor = next;\n\t\t\t\tif (isVirtualGoal(terrain, cursor, objective, proofGoal,\n\t\t\t\t\t\ttop.placed(), top.broken(), top.opened())) {\n\t\t\t\t\treturn Optional.of(reconstruct(top, start, objective, outerWork.totalUsed(), false));\n\t\t\t\t}\n\t\t\t}\n\t\t}\n\t\tif (traceW11) CrossedNomad.LOGGER.info(\"[W11PlannerDebug] stage=NO_FULL_UPPER_ROUTE src={} objective={} rise={} remaining={}\",\n\t\t\t\tstart, objective, rise, work.remaining());\n\t\treturn Optional.empty();\n\t}\n")
    fair = FAIR.read_text(encoding="utf8")
    # firstDeniedTick is already final and marks actual ticket creation in a5.
    check("this.firstDeniedTick = lastRequestTick;" in fair, "Unexpected scheduler age semantics")
    fair = once(fair, "                Ticket ticket = entry.getValue();", "                Ticket ticket = entry.getValue();\n                W11PerfTelemetry.ticket(entry.getKey().uuid(), now - ticket.firstDeniedTick, false);")
    fair = once(fair, "        this.used++;\n        pending.remove(caller);", "        this.used++;\n        if (existing != null) W11PerfTelemetry.ticket(caller.uuid(), now - existing.firstDeniedTick, true);\n        pending.remove(caller);")
    mixins = json.loads(MIXINS.read_text(encoding="utf8"))
    check("W11PerfTickMixin" not in mixins["mixins"], "Observer already installed")
    mixins["mixins"].append("W11PerfTickMixin")
    gradle = (ROOT / "build.gradle").read_text(encoding="utf8")
    gradle += '\nloom { runs { server {\n    vmArg "-Dcrossed_nomad.w11_perf=true"\n    vmArg "-XX:StartFlightRecording=name='+RECORDING+',filename=server.jfr,settings=profile,dumponexit=true"\n} } }\n'
    paths = {GOAL: goal, FAIR: fair, PLANNER: planner, MIXINS: json.dumps(mixins, indent=2) + "\n",
             ROOT / "build.gradle": gradle,
             AI / "W11PerfTelemetry.java": stage_telemetry((ASSETS / "W11PerfTelemetry.java").read_text(encoding="utf8")),
             ROOT / "src/main/java/com/branrod/crossednomad/mixin/W11PerfTickMixin.java": (ASSETS / "W11PerfTickMixin.java").read_text(encoding="utf8")}
    for p in paths:
        if p.name.startswith("W11Perf"):
            check(not p.exists(), "Existing staged observer: " + str(p))
    return paths, {"planner_callsites": np, "probe_callsites": nq}


def closed(runtime):
    ack = runtime / NAMES[-1]
    check(ack.is_file(), "Missing atomic post-close acknowledgment")
    sizes = [int(x) for x in ack.read_text(encoding="utf8").strip().split(",")]
    check(len(sizes) == 4 and sizes[0] >= TICKS and all(x > 0 for x in sizes[1:]), "Malformed close acknowledgment")
    paths = [runtime / n for n in NAMES[:-1]]
    check([p.stat().st_size for p in paths] == sizes[1:], "Closed CSV sizes differ")
    rows = []
    for path in paths:
        with path.open(encoding="utf8", newline="") as f:
            rows.append(list(csv.DictReader(f)))
    check([len(r) for r in rows] == [sizes[0], sizes[0]*64, 64], "Closed CSV row counts differ")
    return rows


def rcon_uuid(raw):
    parts = re.findall(r"-?\d+", raw)
    check(len(parts) == 4, "Malformed RCON UUID")
    return str(uuid.UUID(bytes=struct.pack(">iiii", *(int(p) for p in parts))))


def pct(values, p):
    return sorted(values)[max(0, math.ceil(len(values)*p)-1)]


def cpu_metrics(raw, first_ms, last_ms):
    """JFR sampled CPU-load fractions within the actual tick exposure."""
    events = raw["recording"]["events"]
    samples = []
    for event in events:
        if event["type"] != "jdk.CPULoad": continue
        v = event["values"]
        when = datetime.fromisoformat(v["startTime"].replace("Z", "+00:00")).timestamp()*1000
        if first_ms <= when <= last_ms:
            samples.append((float(v["jvmUser"])+float(v["jvmSystem"]),float(v["machineTotal"])))
    check(samples, "No JFR CPU load samples inside measured chase")
    return {"cpu_sample_count":len(samples),"mean_jvm_cpu_load_fraction":statistics.mean(s[0] for s in samples),"p95_jvm_cpu_load_fraction":pct([s[0] for s in samples],.95),"mean_machine_cpu_load_fraction":statistics.mean(s[1] for s in samples)}


def summarize(runtime, fixture_dir):
    ticks, actors, ids = closed(runtime)
    summary = {s["case"]: s for s in json.loads((fixture_dir / "summary-unprofiled-post.json").read_text(encoding="utf8"))}
    main = summary["cliffclear_fixed_sixty_four_named_ONE_player_pursuit"]
    final = summary["all_64_final_check"]
    witness = summary["w11_original_uuid_witness"]
    check(witness["initial"] == witness["final"] and len(set(witness["initial"])) == 64, "RCON original UUID lifecycle mismatch")
    check([r["uuid"] for r in ids] == [rcon_uuid(x) for x in witness["initial"]] and [int(r["slot"]) for r in ids] == list(range(64)), "Observer UUID mismatch")
    check(main["server_ticks"] >= TICKS and main["w7_long_player_path_length"] >= 48 and main["w7_long_player_reversals"] >= 1 and main["w7_long_uuid_masks_passed"] >= 10 and final["all64_present"] and final["all64_safe_y"], "RCON physical fixture failed")
    check(all(int(r["named_count"]) == 64 and int(r["bad_identity"]) == 0 and r["survival"] == "true" for r in ticks), "Per-tick original actors/Survival continuity failed")
    ix = [int(r["tick"]) for r in ticks]
    check(ix == list(range(ix[0], ix[0]+len(ix))), "Nonconsecutive tick frames")
    check(all(0 <= int(r["planner_admits"]) <= 4 and 0 <= int(r["probe_units"]) <= 32 for r in ticks), "Global budget violation")
    check(all(int(r["requests"]) == int(r["admitted"])+int(r["denied"]) for r in ids), "Actor admissions inconsistent")
    check(all(abs(float(r["initial_x"])-(0.5+(i%8)*1.1))<=.25 and abs(float(r["initial_y"])-77)<=.2 and abs(float(r["initial_z"])-(-4.5+(i//8)*1.1))<=.25 for i,r in enumerate(ids)), "Spawn positions changed")
    xyz = lambda r, pre="": tuple(float(r[pre+s]) for s in ("x","y","z"))
    t = ticks[:TICKS]
    players = [xyz(r, "player_") for r in t]
    travel = sum(math.dist(x,y) for x,y in zip(players,players[1:]))
    dx = [y[0]-x[0] for x,y in zip(players,players[1:])]
    grounded = sum(r["player_ground"] == "true" for r in t)
    check(all(29<=x<=110 and 83.5<=y<=86 and abs(z-.5)<=3 for x,y,z in players), "Runner left deck")
    check(travel>=48 and grounded>=math.ceil(.60*TICKS) and sum(v for v in dx if v>0)>=12 and sum(-v for v in dx if v<0)>=12 and int(t[-1]["runner_reversals"])>=1, "Insufficient actual runner motion")
    near6=near10=upper6=upper=0
    per_actor=[{"slot":i,"uuid":r["uuid"],"near6_ticks":0,"near10_ticks":0,"first_near6_tick":None,"first_near10_tick":None} for i,r in enumerate(ids)]
    per_tick=[{"tick":int(r["tick"]),"near6":0,"near10":0,"upper_ground":0,"upper_ground_near6":0} for r in t]
    for j,r in enumerate(actors):
        f,i=divmod(j,64)
        check(int(r["slot"])==i and int(r["tick"])==ix[f], "Missing/misordered actor frame")
        x,y,z=xyz(r); d=float(r["dist"])
        check(math.isfinite(d) and abs(math.dist((x,y,z),xyz(ticks[f],"player_"))-d)<1e-6 and y>=75, "Invalid actor distance/fall")
        if f>=TICKS: continue
        up=r["ground"]=="true" and y>=83.9 and 18<=x<=140 and -15<=z<=15
        upper+=up; upper6+=up and d<=6
        per_tick[f]["upper_ground"]+=up
        per_tick[f]["upper_ground_near6"]+=up and d<=6
        for radius in (6,10):
            if d<=radius:
                per_tick[f][f"near{radius}"]+=1
                a=per_actor[i]; a[f"near{radius}_ticks"]+=1
                if a[f"first_near{radius}_tick"] is None: a[f"first_near{radius}_tick"]=f
        near6+=d<=6; near10+=d<=10
    work=[int(r["work_ns"])/1e6 for r in t]; heap=[int(r["heap_used"]) for r in t]; alloc=[int(r["server_thread_alloc_bytes"]) for r in t]
    elapsed=int(t[-1]["elapsed_ns"])/1e9
    check(elapsed>0 and all(v>0 for v in work) and min(heap)>=0 and min(alloc)>=0, "Unavailable timing/heap/allocation measurements")
    return {"fixture_qualified":True,"pursuit_success_claim":False,"ticks":TICKS,"retained_frames":len(ticks),"actor_tick_denominator":64*TICKS,"near6_pairs":near6,"near10_pairs":near10,"near6_fraction":near6/(64*TICKS),"near10_fraction":near10/(64*TICKS),"upper_ground_pairs":upper,"upper_ground_near6_pairs":upper6,"per_actor":per_actor,"per_tick":per_tick,"runner_travel":travel,"runner_grounded_ticks":grounded,"elapsed_s":elapsed,"tps":TICKS/elapsed,"mean_mspt":statistics.mean(work),"median_mspt":statistics.median(work),"p95_mspt":pct(work,.95),"p99_mspt":pct(work,.99),"mean_heap_bytes":statistics.mean(heap),"peak_heap_bytes":max(heap),"p95_heap_bytes":pct(heap,.95),"mean_server_thread_alloc_bytes_per_tick":statistics.mean(alloc),"gc_count_delta":int(t[-1]["gc_count"])-int(t[0]["gc_count"]),"gc_ms_delta":int(t[-1]["gc_ms"])-int(t[0]["gc_ms"]),"planner_peak":max(int(r["planner_admits"]) for r in t),"probe_peak":max(int(r["probe_units"]) for r in t),"ticket_max_age":max(int(r["ticket_max_age"]) for r in t),"ticket_admit_max_age":max(int(r["ticket_admit_max_age"]) for r in t),"identity_census":ids,"timing_scope":"first 480 consecutive MinecraftServer.tick frames; observer and RCON exposure included; no matched A/B claim"}


def run(*, fixture_source=None, fixture_stage=stage_fixture, observer_patches=patches,
        summarizer=summarize, fixture_lock=None, source_verifier=None):
    # Reuse cloud helper guard before any source or world mutation.
    check(os.environ.get("GITHUB_ACTIONS")=="true" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted" and sys.platform=="linux" and Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve()==ROOT.resolve(), "Cloud-only execution")
    check(not EVIDENCE.exists(), "Existing evidence directory")
    exact_source = source_verifier() if source_verifier is not None else None
    paths, sites = observer_patches()
    source=cloud.active_source_receipt(); source["commit"]=cloud.git_sha()
    EVIDENCE.mkdir(parents=True)
    fixture_dir=EVIDENCE/"fixture"; fixture_dir.mkdir()
    fixture=fixture_stage((ASSETS/"fixture.py").read_text(encoding="utf8") if fixture_source is None else fixture_source)
    fixture_path=fixture_dir/"fixture.py"; fixture_path.write_text(fixture,encoding="utf8")
    shutil.copy2(ROOT/"tools/cloud64/rcon_client.py",fixture_dir/"rcon_client.py")
    for path, data in paths.items(): path.write_text(data,encoding="utf8")
    receipt={"unmodified_source":source,"staged_source":cloud.active_source_receipt(),"asset_locks":LOCKS,"actual_fixture_sha256":cloud.sha(fixture_path.read_bytes()),"staged_files":{p.relative_to(ROOT).as_posix():cloud.sha(p.read_bytes()) for p in paths},**sites,"carpet_sha256":cloud.CARPET_SHA256}
    if fixture_lock is not None: receipt["original_fixture"] = fixture_lock
    if exact_source is not None: receipt["checked_out_source"] = exact_source
    (EVIDENCE/"source-lock.json").write_text(json.dumps(receipt,indent=2)+"\n",encoding="utf8")
    runtime,password=cloud.setup_ephemeral_server()
    env=dict(os.environ,CROSSED64_RCON_HOST="127.0.0.1",CROSSED64_RCON_PORT="25673",CROSSED64_RCON_PASSWORD=password,CROSSED64_EVIDENCE_DIR=str(fixture_dir),CROSSED64_RUNTIME=str(runtime))
    proc=None
    with (EVIDENCE/"server-console.log").open("w",encoding="utf8") as log:
        try:
            proc=subprocess.Popen([str(ROOT/"gradlew"),"runServer","--no-daemon","--max-workers=2","--console=plain"],cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
            cloud.wait_for_rcon(proc,env)
            with (EVIDENCE/"fixture-console.log").open("w",encoding="utf8") as out:
                result=subprocess.run([sys.executable,"-u",str(fixture_path)],cwd=fixture_dir,env=env,stdout=out,stderr=subprocess.STDOUT,timeout=600)
            check(result.returncode==0,"W11 physical fixture failed; inspect fixture-console.log")
            check("W11_OBSERVER_ARTIFACTS_COMPLETE" in (EVIDENCE/"fixture-console.log").read_text(encoding="utf8"),"Missing fixture close witness")
            metrics=summarizer(runtime,fixture_dir)
            measured_profile=runtime/"w11-measured.jfr"
            check(measured_profile.is_file() and measured_profile.stat().st_size > 0, "Missing in-JVM measurement recording")
            shutil.copy2(measured_profile,EVIDENCE/"server.jfr")
            jfr=subprocess.run(["jfr","summary",str(EVIDENCE/"server.jfr")],capture_output=True,text=True,check=True)
            (EVIDENCE/"jfr-summary.txt").write_text(jfr.stdout,encoding="utf8")
            cpu=subprocess.run(["jfr","print","--json","--events","jdk.CPULoad",str(EVIDENCE/"server.jfr")],capture_output=True,text=True,check=True)
            (EVIDENCE/"jfr-cpu-load.json").write_text(cpu.stdout,encoding="utf8")
            with (runtime/"w11-ticks.csv").open(encoding="utf8",newline="") as f: window=list(csv.DictReader(f))[:TICKS]
            metrics.update(cpu_metrics(json.loads(cpu.stdout),int(window[0]["epoch_ms"])-round(int(window[0]["work_ns"])/1e6),int(window[-1]["epoch_ms"])))
            metrics["jfr_sha256"]=cloud.sha((EVIDENCE/"server.jfr").read_bytes())
            metrics["cpu_scope"]="JFR sampled JVM and machine CPU load fractions within exact tick window; raw execution samples retained; no matched CPU gain claim"
            metrics["raw_sha256"]={n:cloud.sha((runtime/n).read_bytes()) for n in NAMES}
            metrics["source_lock"]=receipt
            metrics["shutdown_qualified"]=False
            (EVIDENCE/"w11-measured-verdict.json").write_text(json.dumps(metrics,indent=2)+"\n",encoding="utf8")
            identity = None
            try:
                identity = server_jvm_identity(runtime)
                (EVIDENCE/"shutdown-jvm-identity.json").write_text(json.dumps({"pid":identity[0],"starttime":identity[1]})+"\n",encoding="utf8")
            except (OSError, RuntimeError, ValueError, IndexError) as exc:
                (EVIDENCE/"shutdown-jvm-identity.json").write_text(json.dumps({"unavailable":str(exc)})+"\n",encoding="utf8")
            try:
                stop_server(proc,EVIDENCE)
            except (subprocess.TimeoutExpired, OSError, RuntimeError):
                capture_shutdown_threads(runtime, EVIDENCE, identity)
                raise
            metrics["shutdown_qualified"]=True
            (EVIDENCE/"w11-verdict.json").write_text(json.dumps(metrics,indent=2)+"\n",encoding="utf8")
            check(metrics["fixture_qualified"], "Physical fixture unqualified; measured raw evidence retained")
            print("W11_CLOUD_QUALIFIED",json.dumps({k:v for k,v in metrics.items() if k not in ("per_actor","per_tick","identity_census","source_lock")}),flush=True)
        finally:
            if proc and proc.poll() is None:
                os.killpg(proc.pid,signal.SIGTERM)
                try: proc.wait(timeout=25)
                except subprocess.TimeoutExpired: os.killpg(proc.pid,signal.SIGKILL); proc.wait()
            for n in (*NAMES,JVM_PID_RECEIPT):
                if (runtime/n).is_file(): shutil.copy2(runtime/n,EVIDENCE/n)
            for profile in ("w11-measured.jfr", "server.jfr"):
                if (runtime/profile).is_file() and (runtime/profile).stat().st_size > 0 and not (EVIDENCE/"server.jfr").exists():
                    shutil.copy2(runtime/profile,EVIDENCE/"server.jfr")


if __name__=="__main__":
    p=argparse.ArgumentParser(); p.add_argument("--verify-only",action="store_true"); p.add_argument("--analyze-only",type=Path,help="Read downloaded cloud artifact directory without launching Minecraft"); a=p.parse_args()
    if a.verify_only:
        _,sites=patches(); print("W11_ASSETS_AND_SITES_OK",json.dumps(sites),cloud.git_sha())
    elif a.analyze_only:
        root=a.analyze_only.resolve()
        verdict=json.loads((root/"w11-verdict.json").read_text(encoding="utf8"))
        check(all(cloud.sha((root/n).read_bytes())==verdict["raw_sha256"][n] for n in NAMES),"Downloaded raw evidence hash mismatch")
        result=summarize(root,root/"fixture")
        print(json.dumps(result,indent=2))
    else: run()
