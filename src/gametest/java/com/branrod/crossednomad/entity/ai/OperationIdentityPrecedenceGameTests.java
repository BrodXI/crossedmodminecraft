package com.branrod.crossednomad.entity.ai;

import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EntityType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/** Production-topology regressions for operation identity taking precedence over synthetic Named crews. */
public final class OperationIdentityPrecedenceGameTests implements FabricGameTest {
	private static final String LARGE_EMPTY_STRUCTURE = "crossed_nomad_gametest:large_empty";

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "operation_identity_formation")
	public void externalOperationLeaderOwnsSingleNamedFollowerFormation(TestContext context) {
		AbstractCrossedEntity leader = actor(context, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity follower = actor(context, ModEntities.NAMED_CREW_CROSSED, new BlockPos(29, 2, 2));
		UUID partyId = UUID.randomUUID();
		assignOperation(leader, follower, partyId);
		NamedCrewCrossedEntity.assignHuntingPartyCrewRoles(List.of(leader, follower), leader, leader.getRandom());
		follower.setHuntingPartyInvestigationTarget(leader.getBlockPos(), 400L);

		context.assertTrue(follower.getCrewId() != null,
				"single Named operation member must retain its synthetic crew identity as a fallback");
		context.assertTrue(follower.getCrewLeader() == null,
				"external Pack leader must not masquerade as a same-crew Named leader");
		context.assertTrue(follower.getHuntingPartyLeader() == leader,
				"fixture must resolve the valid external operation leader");

		TraversalObjective objective = formationObjective(follower);
		context.assertTrue(objective != null && objective.kind() == TraversalObjective.Kind.GROUP_REJOIN,
				"a distant Named operation follower must receive the operation hard-return objective");
		context.assertEquals(objective.token(), leader.getUuid(),
				"formation must target the external operation leader rather than the synthetic crew");

		leader.discard();
		follower.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "operation_identity_cohesion", tickLimit = 140)
	public void externalOperationLeaderPreventsFalseMissingLeaderCohesion(TestContext context) {
		AbstractCrossedEntity leader = actor(context, ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity follower = actor(context, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 2, 2));
		UUID partyId = UUID.randomUUID();
		assignOperation(leader, follower, partyId);
		NamedCrewCrossedEntity.assignHuntingPartyCrewRoles(List.of(leader, follower), leader, leader.getRandom());
		leader.setPersistedCohesionValue(80);
		follower.setPersistedCohesionValue(80);
		long startedAt = context.getWorld().getServer().getTicks();

		context.runAtEveryTick(() -> {
			if (context.getWorld().getServer().getTicks() - startedAt < 105L) {
				return;
			}

			context.assertEquals(CrewCohesionManager.getValue(follower), CrewCohesionManager.getValue(leader),
					"single Named follower and external operation leader must share one live cohesion group");
			context.assertTrue(CrewCohesionManager.getValue(follower) >= 80,
					"a nearby healthy operation leader must not produce the missing-leader penalty");
			leader.discard();
			follower.discard();
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "operation_identity_chaotic_target")
	public void chaoticNamedFollowerDoesNotAdoptExternalOperationLeaderTarget(TestContext context) {
		AbstractCrossedEntity leader = actor(context, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity follower = actor(context, ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 2, 2));
		var target = context.spawnEntity(EntityType.VILLAGER, new BlockPos(4, 2, 2));
		UUID partyId = UUID.randomUUID();
		assignOperation(leader, follower, partyId);
		NamedCrewCrossedEntity.assignHuntingPartyCrewRoles(List.of(leader, follower), leader, leader.getRandom());
		follower.setPersistedCohesionValue(30);
		leader.setTarget(target);

		context.assertTrue(follower.getCohesionState().name().equals("CHAOTIC"),
				"fixture must exercise CHAOTIC Named operation behavior");
		context.assertTrue(follower.getCrewLeader() == null && follower.getHuntingPartyLeader() == leader,
				"fixture must resolve an external operation leader rather than a valid Named crew leader");

		CrossedTraversalGoal traversal = follower.getTraversalGoal();
		traversal.start();
		traversal.tick();
		context.assertTrue(follower.getTarget() == null,
				"CHAOTIC Named followers must not broaden legacy hunt-leader support into live-target adoption");
		traversal.stop();
		leader.discard();
		follower.discard();
		target.discard();
		context.complete();
	}

	@GameTest(templateName = LARGE_EMPTY_STRUCTURE, batchId = "operation_identity_named_fallback")
	public void electedNamedLeaderRemainsFormationFallbackWithoutExternalLeader(TestContext context) {
		AbstractCrossedEntity leader = actor(context, ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity follower = actor(context, ModEntities.NAMED_CREW_CROSSED, new BlockPos(29, 2, 2));
		UUID partyId = UUID.randomUUID();
		leader.setHuntingPartyId(partyId);
		follower.setHuntingPartyId(partyId);
		NamedCrewCrossedEntity.assignHuntingPartyCrewRoles(List.of(leader, follower), null, leader.getRandom());
		follower.setHuntingPartyInvestigationTarget(leader.getBlockPos(), 400L);

		context.assertTrue(leader.isCrewLeader() && follower.getCrewLeader() == leader,
				"fixture must elect a legitimate Named fallback leader");
		TraversalObjective objective = formationObjective(follower);
		context.assertTrue(objective != null && objective.kind() == TraversalObjective.Kind.GROUP_REJOIN,
				"operation without a valid hunt leader must retain elected-Named formation fallback");
		context.assertEquals(objective.token(), leader.getUuid(),
				"fallback formation must target the elected Named leader");

		leader.discard();
		follower.discard();
		context.complete();
	}

	private static void assignOperation(
			AbstractCrossedEntity leader,
			AbstractCrossedEntity follower,
			UUID partyId) {
		leader.setHuntingPartyId(partyId);
		leader.makeHuntLeader(leader.getRandom(), false);
		follower.setHuntingPartyId(partyId);
		follower.setHuntingPartyLeader(leader);
	}

	private static TraversalObjective formationObjective(AbstractCrossedEntity follower) {
		return CrossedObjectiveProviders.defaults().get(1).currentObjective(follower);
	}

	private static AbstractCrossedEntity actor(
			TestContext context,
			net.minecraft.entity.EntityType<? extends AbstractCrossedEntity> type,
			BlockPos position) {
		AbstractCrossedEntity actor = context.spawnEntity(type, position);
		actor.setAiDisabled(true);
		actor.setNoGravity(true);
		actor.setPersistent();
		return actor;
	}
}
