#!/usr/bin/env python3
"""Ephemeral decision trace on the qualified bounded terrace; no behavior edits."""
import argparse
import json
import run_terrace64_bounded as bounded
import run_cloud64 as cloud
import run_w11 as w11

BASE="1cb9e7b23b3c87e2b906f707fe28f4fab5afae74"
once=w11.once


def trace_goal(s):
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
    return s


def patches():
    paths,sites=bounded.patches()
    paths[w11.GOAL]=trace_goal(paths[w11.GOAL])
    return paths,{**sites,"diagnostic":"all64 initial decisions (target x<=55), all spent events, slots V7M0/V7M16 full trace",
                  "exact_production_base":BASE}


def main():
    import subprocess
    p=argparse.ArgumentParser(); p.add_argument("--verify-only",action="store_true"); a=p.parse_args()
    subprocess.run(["git","diff","--exit-code",BASE,"--","src","research"],cwd=cloud.ROOT,check=True)
    if a.verify_only:
        _,sites=patches(); print("TERRACE64_BOUNDED_DIAG_LOCKS_OK",json.dumps(sites))
    else:
        w11.run(fixture_source=bounded.original(),fixture_stage=bounded.stage_fixture,
                observer_patches=patches,summarizer=bounded.summarize,fixture_lock=bounded.LOCK)


if __name__=="__main__":
    main()
