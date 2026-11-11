#!/usr/bin/env python3
"""Read-only shared-route lease/owner trace on the qualified bounded terrace."""
import argparse
import subprocess

import run_terrace64_bounded as bounded
import run_terrace64_bounded_diag as frontwall
import run_w11 as w11
import run_cloud64 as cloud

BASE = "1cb9e7b23b3c87e2b906f707fe28f4fab5afae74"
COORD = cloud.ROOT / "src/main/java/com/branrod/crossednomad/util/CrossedTerrainCoordinator.java"
once = w11.once


def patch_coordinator(source):
    method = """
	/** Exact read-only lease snapshot for the isolated terrace diagnostic. */
	public static synchronized String getTerraceSharedRouteDetails(
			Crossed follower, BlockPos objective, UUID objectiveToken) {
		if (follower == null || objective == null || !(follower.getWorld() instanceof ServerWorld world)) {
			return "unavailable";
		}
		cleanup(world);
		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState state = serverState == null ? null : serverState.findDimension(world.getRegistryKey());
		if (state == null) { return "no-dimension-state"; }
		BlockPos actorPos = follower.getBlockPos();
		StringBuilder result = new StringBuilder("actor=").append(actorPos).append(" leases[");
		int included = 0;
		for (RouteLease route : state.routesNearAny(
				follower.getUuid(), actorPos, objective, MAX_ROUTE_CORRIDOR_RADIUS)) {
			boolean sameObjective = routesShareObjective(route, objective, objectiveToken);
			boolean corridorHit = routesShareCorridor(route, actorPos, actorPos, route.corridorRadius());
			if (!sameObjective && !corridorHit) { continue; }
			if (included++ > 0) { result.append(" || "); }
			double nearestSquared = Double.POSITIVE_INFINITY;
			BlockPos nearestCell = null;
			ArrayList<BlockPos> closeCells = new ArrayList<>();
			for (BlockPos cell : route.corridorCells()) {
				double distance = cell.getSquaredDistance(actorPos);
				if (distance < nearestSquared) { nearestSquared = distance; nearestCell = cell; }
				if (distance <= (route.corridorRadius() + 1.0D) * (route.corridorRadius() + 1.0D)
						&& closeCells.size() < 20) { closeCells.add(cell); }
			}
			List<BlockPos> committed = route.committedCells();
			List<BlockPos> committedTail = committed.subList(Math.max(0, committed.size() - 10), committed.size());
			TerrainClaim claim = state.claim(route.owner());
			String ownerState = "ownerEntity=missing";
			if (world.getEntity(route.owner()) instanceof Crossed owner) {
				var path = owner.getNavigation().getCurrentPath();
				String nav = path == null ? "null" : "id=" + System.identityHashCode(path)
						+ ",index=" + path.getCurrentNodeIndex() + "/" + path.getLength()
						+ ",finished=" + path.isFinished()
						+ ",end=" + (path.getEnd() == null ? "none" : path.getEnd().getBlockPos());
				ownerState = "ownerUuid=" + owner.getUuid()
						+ ",tags=" + owner.getCommandTags().stream().filter(tag -> tag.startsWith("V7M")).limit(2).toList()
						+ ",pos=" + owner.getPos() + ",block=" + owner.getBlockPos()
						+ ",alive=" + owner.isAlive() + ",ground=" + owner.isOnGround()
						+ ",target=" + (owner.getTarget() == null ? "none" : owner.getTarget().getUuid())
						+ ",nav=" + nav
						+ ",goal={" + owner.getTraversalGoal().getDebugStateKey() + "}"
						+ ",goalSummary={" + owner.getTraversalGoal().getDebugSummary() + "}";
			}
			result.append("{owner=").append(route.owner())
					.append(",self=").append(route.owner().equals(follower.getUuid()))
					.append(",group=").append(route.group())
					.append(",sameObjective=").append(sameObjective)
					.append(",corridorHit=").append(corridorHit)
					.append(",objective=").append(route.objective())
					.append(",objectiveToken=").append(route.objectiveToken())
					.append(",action=").append(route.actionType())
					.append(",actionBlock=").append(route.actionBlock())
					.append(",standCell=").append(route.standCell())
					.append(",sequence=").append(route.sequence())
					.append(",expiresAt=").append(route.expiresAt())
					.append(",ttl=").append(route.expiresAt() - world.getTime())
					.append(",corridorRadius=").append(route.corridorRadius())
					.append(",corridorCells=").append(route.corridorCells().size())
					.append(",committedCells=").append(committed.size())
					.append(",nearestCell=").append(nearestCell)
					.append(",nearestDistanceSquared=").append(nearestSquared)
					.append(",nearCells=").append(closeCells)
					.append(",committedTail=").append(committedTail)
					.append(",claim=").append(claim)
					.append(",").append(ownerState).append('}');
			if (included >= 8) { break; }
		}
		return result.append(']').append(",matched=").append(included).toString();
	}

"""
    return once(source, "	/** Package-visible core for deterministic ownership and handoff tests. */",
                method + "	/** Package-visible core for deterministic ownership and handoff tests. */")


def patch_goal(source):
    anchor = """					boolean sharedRouteConflict = usefulPartial
							&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
									this.mob, next.position(), next.token());"""
    traced = anchor + """
					if (this.mob.getCommandTags().contains("V7M0") && now >= 850L && now <= 870L) {
						CrossedNomad.LOGGER.info(
								"[TerraceSharedYield] tick={} actor={} actorBlock={} target={} targetPos={} fresh={} owned={} sharedConflict={} followerGoal={} leases={}",
								now, this.mob.getPos(), this.mob.getBlockPos(), next.position(),
								next.target() == null ? "none" : next.target().getPos(),
								groundPursuitPathReceipt(fresh), groundPursuitPathReceipt(this.ownedPath),
								sharedRouteConflict, getDebugStateKey(),
								CrossedTerrainCoordinator.getTerraceSharedRouteDetails(this.mob, next.position(), next.token()));
					}
"""
    return once(source, anchor, traced)


def patches():
    paths, sites = frontwall.patches()
    paths[COORD] = patch_coordinator(COORD.read_text(encoding="utf8"))
    paths[w11.GOAL] = patch_goal(paths[w11.GOAL])
    return paths, {
        **sites,
        "diagnostic": "M0 late shared-route lease owner/claim/action source/sequence/expiry/corridor snapshot at ticks850-870; no planner calls or movement changes",
        "exact_production_base": BASE,
        "lease_fields": ["owner","group","objectiveToken","action","actionBlock","standCell","sequence","expiresAt","corridorRadius","committedCells","claim","owner goal action source","owner position/navigation"],
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    subprocess.run(["git", "diff", "--exit-code", BASE, "--", "src", "research"], cwd=cloud.ROOT, check=True)
    if args.verify_only:
        paths, sites = patches()
        print("TERRACE64_SHARED_LEASE_LOCKS_OK", len(paths), sites)
    else:
        w11.run(
            fixture_source=bounded.original(),
            fixture_stage=bounded.stage_fixture,
            observer_patches=patches,
            summarizer=bounded.summarize,
            fixture_lock=bounded.LOCK,
        )


if __name__ == "__main__":
    main()
