package com.branrod.crossednomad.entity.ai;

import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/** Search evidence must direct a cohesive party before its older travel assignment. */
public final class CrossedSearchPriorityGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "search_leader_priority", tickLimit = 40)
	public void leaderAndFollowerInvestigateSameLostPlayerPositionBeforeOlderHuntWaypoint(TestContext context) {
		Crossed leader = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2));
		Crossed follower = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, 2));
		leader.setAiDisabled(true);
		follower.setAiDisabled(true);

		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		BlockPos originalWaypoint = context.getAbsolutePos(new BlockPos(6, 2, 6));
		BlockPos lastObserved = context.getAbsolutePos(new BlockPos(4, 2, 5));
		leader.setHuntingPartyInvestigationTarget(originalWaypoint, 400L);
		leader.startLastKnownTargetSearch(lastObserved);

		context.assertTrue(follower.getHuntingPartyLeader() == leader,
				"fixture must preserve the real same-party leader identity");
		context.assertTrue(leader.hasActiveHuntingPartyInvestigation() && leader.hasActiveLastKnownTargetSearch(),
				"a leader can retain the old hunt waypoint while searching fresh last-known evidence");
		TraversalObjective leaderChoice = leader.getTraversalGoal().rawObjective();
		TraversalObjective followerChoice = follower.getTraversalGoal().rawObjective();
		context.assertTrue(leaderChoice != null && leaderChoice.kind() == TraversalObjective.Kind.SEARCH
				&& leaderChoice.position().equals(lastObserved),
				"the leader must search the recent last-known player position");
		context.assertTrue(followerChoice != null && followerChoice.kind() == TraversalObjective.Kind.SEARCH
				&& followerChoice.position().equals(lastObserved),
				"the follower must use the leader's current SEARCH instead of the older HUNT waypoint");

		leader.clearLastKnownTargetSearch();
		TraversalObjective fallback = follower.getTraversalGoal().rawObjective();
		context.assertTrue(fallback != null && fallback.kind() == TraversalObjective.Kind.HUNT
				&& fallback.position().equals(originalWaypoint),
				"when direct search expires, the still-active party hunt waypoint remains available");
		leader.discard();
		follower.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "search_direct_evidence_priority", tickLimit = 40)
	public void followersOwnWitnessedPlayerPositionPrecedesLeadersOlderHuntWaypoint(TestContext context) {
		Crossed leader = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2));
		Crossed follower = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, 2));
		leader.setAiDisabled(true);
		follower.setAiDisabled(true);

		UUID party = UUID.randomUUID();
		leader.setHuntingPartyId(party);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(party);
		follower.setHuntingPartyLeader(leader);
		BlockPos oldHunt = context.getAbsolutePos(new BlockPos(6, 2, 6));
		BlockPos witnessed = context.getAbsolutePos(new BlockPos(4, 2, 5));
		leader.setHuntingPartyInvestigationTarget(oldHunt, 400L);
		follower.setHuntingPartyInvestigationTarget(oldHunt, 400L);

		// Round-trip a genuine persisted direct-player observation rather than a
		// synthetic unbound startLastKnownTargetSearch(...) coordinate.
		NbtCompound saved = new NbtCompound();
		follower.writeCustomDataToNbt(saved);
		saved.putInt("LastKnownTargetX", witnessed.getX());
		saved.putInt("LastKnownTargetY", witnessed.getY());
		saved.putInt("LastKnownTargetZ", witnessed.getZ());
		saved.putUuid("LastKnownTargetPlayer", UUID.randomUUID());
		saved.putLong("LastKnownTargetPlayerRevision", 1L);
		saved.putLong("LastKnownTargetSeenAt", context.getWorld().getTime());
		saved.putLong("LastKnownTargetSearchUntil", context.getWorld().getTime() + 300L);
		follower.readCustomDataFromNbt(saved);

		context.assertTrue(follower.getHuntingPartyLeader() == leader
				&& leader.hasActiveHuntingPartyInvestigation()
				&& follower.hasRecentDirectPlayerSearchEvidence(240L),
				"follower must have valid firsthand player search evidence and a leader with an older hunt waypoint");
		TraversalObjective objective = follower.getTraversalGoal().rawObjective();
		context.assertTrue(objective != null && objective.kind() == TraversalObjective.Kind.SEARCH
				&& objective.position().equals(witnessed),
				"the follower must investigate the player it personally witnessed, even if its leader is still traveling to an older HUNT");

		follower.clearLastKnownTargetSearch();
		TraversalObjective fallback = follower.getTraversalGoal().rawObjective();
		context.assertTrue(fallback != null && fallback.kind() == TraversalObjective.Kind.HUNT
				&& fallback.position().equals(oldHunt),
				"once firsthand evidence expires, the valid leader hunt waypoint becomes available again");

		leader.discard();
		follower.discard();
		context.complete();
	}
}
