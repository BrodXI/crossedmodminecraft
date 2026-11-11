#!/usr/bin/env python3
"""Ephemeral decision trace on the qualified bounded terrace; no behavior edits."""
import argparse
import json
import run_terrace64_bounded as bounded
import run_cloud64 as cloud
import run_w11 as w11

BASE="1cb9e7b23b3c87e2b906f707fe28f4fab5afae74"
once=w11.once


def stage_fixture_with_geometry_tail(source):
    staged=bounded.stage_fixture(source)
    # Preserve the exact geometry and original 480-tick observer window.
    # The atomic CSV close has already happened before this read-only tail;
    # keep the world alive long enough to reproduce ticks 859/862/866.
    return once(staged,'        cmd(r,"debug stop")', '''        while (tick(r) or 0) < 870:
            time.sleep(0.10)
        print("TERRACE_GEOMETRY_POST_WINDOW",tick(r),flush=True)
        cmd(r,"debug stop")''')


def trace_goal(s):
    # Read-only exact branch census. Split only the existing short-circuit
    # predicate; never call a planner or perform a second admission.
    start=s.index("\tprivate TerrainPlan certifyFrontWallPreference(")
    end=s.index("\tprivate boolean liveFrontWallStair(",start)
    method=s[start:end]
    method=once(method,"\t\t\treturn null;\n\t\t}\n\t\tBlockPos start",'''            terraceFrontWall("eligibility", next, detourEnd, now, null);
            return null;
        }
        BlockPos start''')
    method=once(method,"|| rise > this.mob.getBuildBlocksAvailable()) { return null; }",'''|| rise > this.mob.getBuildBlocksAvailable()) {
            terraceFrontWall("rise-material", next, detourEnd, now, null);
            return null;
        }''')
    method=once(method,"if (!face || !W11PerfTelemetry.plan(this.mob, world.getServer().getOverworld().getTime(), tryAcquirePlannerSlot(world, PlannerSite.FRONT_WALL))) { return null; }",'''if (!face) {
            terraceFrontWall("no-face", next, detourEnd, now, null);
            return null;
        }
        if (!W11PerfTelemetry.plan(this.mob, world.getServer().getOverworld().getTime(), tryAcquirePlannerSlot(world, PlannerSite.FRONT_WALL))) {
            terraceFrontWall("budget-denied", next, detourEnd, now, null);
            return null;
        }''')
    method=once(method,"\t\treturn plan;",'''        terraceFrontWall(plan == null ? "admitted-no-plan" : "certified", next, detourEnd, now, plan);
        return plan;''')
    method+='''    private void terraceFrontWall(String reason, TraversalObjective next, BlockPos end, long now, TerrainPlan plan) {
        if (!terraceInitialActor(next)) return;
        CrossedNomad.LOGGER.info("[TerraceFrontWall] tick={} tags={} reason={} actor={} target={} detour={} planAt={} ground={} build={} oldWitness={} oldTarget={} first={}",
            now,this.mob.getCommandTags(),reason,this.mob.getPos(),next.position(),end,this.nextTerrainPlanAt,
            this.mob.isOnGround(),this.mob.getBuildBlocksAvailable(),this.frontWallWitnessStand,
            this.frontWallWitnessObjective == null ? null : this.frontWallWitnessObjective.position(),firstMutation(plan));
    }

'''
    s=s[:start]+method+s[end:]
    s=once(s,'&& this.mob.getCommandTags().contains(GROUND_PURSUIT_DEBUG_TAG);',
        '&& (this.mob.getCommandTags().contains(GROUND_PURSUIT_DEBUG_TAG) || terraceTraceActor());')
    s=once(s,"\tprivate boolean isUsefulPartial(Path path, TraversalObjective destination) {",
        """\tprivate boolean terraceTraceActor() {
        var tags = this.mob.getCommandTags();
        return tags.contains("V7M0") || tags.contains("V7M16");
    }

    private boolean terraceCensusActor() {
        for (String tag : this.mob.getCommandTags()) {
            if (tag.startsWith("V7M")) return true;
        }
        return false;
    }

    private boolean terraceInitialActor(TraversalObjective dest) {
        return terraceCensusActor() && dest != null && dest.position().getX() <= 55;
    }

    private void terraceTracePartial(String reason, Path path, TraversalObjective dest) {
        if (!terraceTraceActor() && !terraceInitialActor(dest)
                && !(reason.equals("spent-terminal") && terraceCensusActor())) return;
        CrossedNomad.LOGGER.info("[TerraceDecision] tick={} mob={} tags={} reason={} actor={} target={} fresh={} owned={} actualRequest={} adopted={} spent={} ground={} collision={}",
            this.mob.getWorld().getTime(), this.mob.getId(), this.mob.getCommandTags(), reason, this.mob.getPos(),
            dest == null ? null : dest.position(), groundPursuitPathReceipt(path),
            groundPursuitPathReceipt(this.ownedPath), groundPursuitDebugRequestRevision(),
            this.adoptedPartialEnd, this.exhaustedPartialEnds, this.mob.isOnGround(), this.mob.horizontalCollision);
    }

\tprivate boolean isUsefulPartial(Path path, TraversalObjective destination) {""")
    s=once(s,"if (path == null || path.getEnd() == null || path.isFinished() || !isSafe(path)) {\n\t\t\treturn false;",
        'if (path == null || path.getEnd() == null || path.isFinished() || !isSafe(path)) {\n            terraceTracePartial("missing-finished-unsafe",path,destination);\n\t\t\treturn false;')
    s=once(s,"if (!partialHasDisplacedEndpoint(this.mob.getBlockPos(), path.getEnd().getBlockPos())) {\n\t\t\treturn false;",
        'if (!partialHasDisplacedEndpoint(this.mob.getBlockPos(), path.getEnd().getBlockPos())) {\n            terraceTracePartial("same-cell",path,destination);\n\t\t\treturn false;')
    s=once(s,"if (isExhaustedPartialEnd(this.exhaustedPartialEnds, path.getEnd().getBlockPos())) {\n\t\t\treturn false;",
        'if (isExhaustedPartialEnd(this.exhaustedPartialEnds, path.getEnd().getBlockPos())) {\n            terraceTracePartial("spent-terminal",path,destination);\n\t\t\treturn false;')
    s=once(s,"return end.squaredDistanceTo(this.mob.getPos()) > 0.25D\n\t\t\t\t&& end.squaredDistanceTo(goal) + 1.0D < this.mob.getPos().squaredDistanceTo(goal);",
        """boolean useful = end.squaredDistanceTo(this.mob.getPos()) > 0.25D
                && end.squaredDistanceTo(goal) + 1.0D < this.mob.getPos().squaredDistanceTo(goal);
        terraceTracePartial(useful ? "geometric-progress" : "no-geometric-progress",path,destination);
        return useful;""")
    s=once(s,"this.exhaustedPartialEnds.add(this.adoptedPartialEnd);",
        """if (terraceCensusActor()) CrossedNomad.LOGGER.info("[TerraceSpend] tick={} mob={} tags={} actor={} adopted={} objective={} spentBefore={}",
            this.mob.getWorld().getTime(),this.mob.getId(),this.mob.getCommandTags(),this.mob.getPos(),this.adoptedPartialEnd,
            this.objective == null ? null : this.objective.position(),this.exhaustedPartialEnds);
        this.exhaustedPartialEnds.add(this.adoptedPartialEnd);""")
    s=once(s,"? TraversalEscalation.Probe.USABLE : TraversalEscalation.Probe.FAILED;\n\t\t\t\tif (continuationPartial) {",
        """? TraversalEscalation.Probe.USABLE : TraversalEscalation.Probe.FAILED;
                if (terraceTraceActor() || terraceInitialActor(next)) CrossedNomad.LOGGER.info("[TerraceClassify] tick={} mob={} tags={} actor={} target={} useful={} complete={} liveComplete={} exhaustedFrontier={} sharedConflict={} v3={} frontWall={} probe={} fresh={} confirmed={} planAt={} pending={}",
                    now,this.mob.getId(),this.mob.getCommandTags(),this.mob.getPos(),next.position(),usefulPartial,complete,liveComplete,
                    exhaustedFrontier,sharedRouteConflict,v3Selection,frontWallPlan,this.lastProbe,
                    groundPursuitPathReceipt(fresh),this.escalation.isConfirmed(),this.nextTerrainPlanAt,this.pendingAction);
                if (continuationPartial) {""")
    s=once(s,"if (frontWallPlan == null) {\n\t\t\t\t\t\t// The ordinary witness",'''if (frontWallPlan == null) {
                        if (terraceInitialActor(next) && this.frontWallWitnessStand != null)
                            CrossedNomad.LOGGER.info("[TerraceFrontWallClear] tick={} tags={} actor={} target={} oldStand={} oldTarget={} detour={} useful={} complete={} liveComplete={} arrived={} pending={}",
                                now,this.mob.getCommandTags(),this.mob.getPos(),next.position(),this.frontWallWitnessStand,
                                this.frontWallWitnessObjective == null ? null : this.frontWallWitnessObjective.position(),
                                detourEnd,usefulPartial,complete,liveComplete,this.arrived,this.pendingAction);
                        // The ordinary witness''')
    s=once(s,"TerrainAction action = firstMutation(plan);\n\t\tp43GameTestResult",
        """TerrainAction action = firstMutation(plan);
        if (terraceTraceActor()) CrossedNomad.LOGGER.info("[TerracePlan] tick={} mob={} actor={} target={} stage=exact first={} frontWall={} build={} failures={}",
            now,this.mob.getId(),this.mob.getPos(),this.objective.position(),action,frontWallPlan != null,
            this.mob.getBuildBlocksAvailable(),failures.size());
        p43GameTestResult""")
    s=once(s,"if (shouldUseBreakingAlternative(plan, alternative)) {",
        """if (terraceTraceActor()) CrossedNomad.LOGGER.info("[TerracePlan] tick={} mob={} actor={} target={} stage=break first={}",
            now,this.mob.getId(),this.mob.getPos(),this.objective.position(),firstMutation(alternative));
        if (shouldUseBreakingAlternative(plan, alternative)) {""")
    s=once(s,"private void clearExhaustedPartialEnds() {\n\t\tthis.adoptedPartialEnd = null;",
        """private void clearExhaustedPartialEnds() {
        if (terraceInitialActor(this.objective) && (this.adoptedPartialEnd != null || !this.exhaustedPartialEnds.isEmpty()))
            CrossedNomad.LOGGER.info("[TerraceClear] tick={} mob={} tags={} actor={} objective={} adopted={} spent={}",
                this.mob.getWorld().getTime(),this.mob.getId(),this.mob.getCommandTags(),this.mob.getPos(),
                this.objective.position(),this.adoptedPartialEnd,this.exhaustedPartialEnds);
        this.adoptedPartialEnd = null;""")
    # Geometry-only trace at the reproduced post-window stall. Three extra
    # vanilla probes target real lower-floor and stair stands after the 480-frame
    # CrossedNaturalPathProbe restores the live navigator and neither result is
    # installed. No synthetic waypoint, Goal decision, or executor is changed.
    s=once(s,"boolean sharedRouteConflict = usefulPartial\n\t\t\t\t\t\t\t&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(\n\t\t\t\t\t\t\t\t\tthis.mob, next.position(), next.token());",
        """boolean sharedRouteConflict = usefulPartial
                            && CrossedTerrainCoordinator.shouldYieldToSharedRoute(
                                    this.mob, next.position(), next.token());
                    if (this.mob.getCommandTags().contains("V7M0") && !this.terraceGeometryCaptured
                            && next.target() != null
                            && !next.target().getCommandTags().contains("crossed_w11_perf_active")
                            && next.position().getX() >= 66 && next.position().getX() <= 68) {
                        this.terraceGeometryCaptured = true;
                        terraceGeometrySnapshot(world, fresh, next, now, sharedRouteConflict);
                    }""")
    geometry='''    private boolean terraceGeometryCaptured;

    private String terraceGeometryPath(ServerWorld world, Path path) {
        if (path == null) return "null";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < path.getLength(); i++) {
            BlockPos node = path.getNodePos(i);
            Vec3d center = Vec3d.ofBottomCenter(node);
            Box body = this.mob.getBoundingBox().offset(
                    center.x - this.mob.getX(), center.y - this.mob.getY(), center.z - this.mob.getZ());
            Box feet = new Box(body.minX, body.minY - 0.04D, body.minZ,
                    body.maxX, body.minY + 0.001D, body.maxZ);
            boolean bodyBlocked = world.getBlockCollisions(this.mob, body).iterator().hasNext();
            boolean supported = world.getBlockCollisions(this.mob, feet).iterator().hasNext();
            int entities = world.getOtherEntities(this.mob, body).size();
            if (!out.isEmpty()) out.append(';');
            out.append(node.toShortString()).append(":b").append(bodyBlocked ? 1 : 0)
                    .append(":s").append(supported ? 1 : 0).append(":e").append(entities)
                    .append(":box").append(body);
        }
        return out.toString();
    }

    private String terraceLocalTerrain(ServerWorld world) {
        StringBuilder out = new StringBuilder();
        for (int z = -20; z <= -14; z++) {
            for (int x = 30; x <= 58; x++) {
                StringBuilder column = new StringBuilder();
                for (int y = 76; y <= 84; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState state = world.getBlockState(p);
                    var shape = state.getCollisionShape(world, p);
                    if (shape.isEmpty() && state.getFluidState().isEmpty()) continue;
                    if (!column.isEmpty()) column.append(',');
                    column.append(y).append('=').append(state.getBlock().getTranslationKey())
                            .append(shape.isEmpty() ? "[fluid]" : shape.getBoundingBoxes());
                }
                if (!column.isEmpty()) {
                    if (!out.isEmpty()) out.append('|');
                    out.append(x).append('/').append(z).append('{').append(column).append('}');
                }
            }
        }
        return out.toString();
    }

    /** Static collision/support samples only; never creates or installs a route. */
    private String terraceLowerLaneGeometry(ServerWorld world) {
        StringBuilder out = new StringBuilder();
        for (int z : new int[] {-18, -17, -16, -15}) {
            for (int x = 33; x <= 56; x++) {
                Vec3d center = new Vec3d(x + 0.5D, 77.0D, z + 0.5D);
                Box body = this.mob.getBoundingBox().offset(
                        center.x - this.mob.getX(), center.y - this.mob.getY(), center.z - this.mob.getZ());
                Box feet = new Box(body.minX, body.minY - 0.04D, body.minZ,
                        body.maxX, body.minY + 0.001D, body.maxZ);
                boolean blocked = world.getBlockCollisions(this.mob, body).iterator().hasNext();
                boolean support = world.getBlockCollisions(this.mob, feet).iterator().hasNext();
                int entities = world.getOtherEntities(this.mob, body).size();
                if (!out.isEmpty()) out.append(';');
                out.append(x).append(',').append(z).append(':')
                        .append(blocked ? 'B' : '.').append(support ? 'S' : '_').append('E').append(entities);
            }
        }
        return out.toString();
    }

    private void terraceGeometrySnapshot(ServerWorld world, Path fresh, TraversalObjective next,
            long now, boolean sharedConflict) {
        CrossedNomad.LOGGER.info("[TerraceGeom] tick={} pos={} size={}x{} target={} targetPos={} shared={} fresh={} nodes={}",
                now, this.mob.getPos(), this.mob.getWidth(), this.mob.getHeight(),
                next == null ? null : next.position(), next == null || next.target() == null ? null : next.target().getPos(),
                sharedConflict, groundPursuitPathReceipt(fresh),
                terraceGeometryPath(world, fresh));
        if (next != null && next.target() != null) {
            // These are actual constructed stair stands from the locked fixture:
            // lower floor beyond the wall (55,77,0), stair bottom (54,78,0),
            // and upper stair landing (43,83,0).
            Path bottom = CrossedNaturalPathProbe.findFreshPathTo(this.mob, new BlockPos(54, 78, 0), 0);
            Path beyond = CrossedNaturalPathProbe.findFreshPathTo(this.mob, new BlockPos(55, 77, 0), 0);
            Path upper = CrossedNaturalPathProbe.findFreshPathTo(this.mob, new BlockPos(43, 83, 0), 0);
            CrossedNomad.LOGGER.info("[TerraceStairProbe] tick={} bottom={} safe={} nodes={} beyond={} safe={} nodes={} upper={} safe={} nodes={}",
                    now, groundPursuitPathReceipt(bottom), bottom != null && isSafe(bottom),
                    terraceGeometryPath(world, bottom), groundPursuitPathReceipt(beyond),
                    beyond != null && isSafe(beyond), terraceGeometryPath(world, beyond),
                    groundPursuitPathReceipt(upper),
                    upper != null && isSafe(upper), terraceGeometryPath(world, upper));
            CrossedNomad.LOGGER.info("[TerraceTerrain] tick={} columns={}", now, terraceLocalTerrain(world));
            CrossedNomad.LOGGER.info("[TerraceLane] tick={} staticSamples={}", now, terraceLowerLaneGeometry(world));
        }
    }

'''
    at=s.rfind("}")
    if at < 0: raise RuntimeError("Goal class closing brace not found")
    s=s[:at]+geometry+s[at:]
    return s


def patches():
    paths,sites=bounded.patches()
    paths[w11.GOAL]=trace_goal(paths[w11.GOAL])
    return paths,{**sites,"diagnostic":"all64 front-wall decision trace plus V7M0 exact local VoxelShape/body collision, entity occupancy, support samples and read-only vanilla probes to real lower landing, stair bottom and upper stair stands when post-window player target reaches x66..68; original 480-tick window unchanged; read-only post-window tail to world tick870",
                  "exact_production_base":BASE}


def main():
    import subprocess
    p=argparse.ArgumentParser(); p.add_argument("--verify-only",action="store_true"); a=p.parse_args()
    subprocess.run(["git","diff","--exit-code",BASE,"--","src","research"],cwd=cloud.ROOT,check=True)
    if a.verify_only:
        compile(stage_fixture_with_geometry_tail(bounded.original()),"terrace64_bounded_geometry_fixture.py","exec")
        _,sites=patches(); print("TERRACE64_BOUNDED_DIAG_LOCKS_OK",json.dumps(sites))
    else:
        w11.run(fixture_source=bounded.original(),fixture_stage=stage_fixture_with_geometry_tail,
                observer_patches=patches,summarizer=bounded.summarize,fixture_lock=bounded.LOCK)


if __name__=="__main__":
    main()
