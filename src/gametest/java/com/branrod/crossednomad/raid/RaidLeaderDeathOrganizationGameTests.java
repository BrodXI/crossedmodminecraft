package com.branrod.crossednomad.raid;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.Entity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.server.world.ServerWorld;

/** Paired raid lifecycle coverage for confirmed leader death versus temporary unload. */
public final class RaidLeaderDeathOrganizationGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_confirmed_leader_death")
	public void confirmedDeadLeaderLinksCannotSuppressCohesionCollapse(TestContext context) {
		RaidFixture fixture = fixture(context);
		context.assertTrue(fixture.raid().markMemberDead(fixture.leader().getUuid()),
				"fixture must record the operation leader as a confirmed raid death");
		UUID leaderUuid = fixture.leader().getUuid();
		fixture.leader().setRemoved(Entity.RemovalReason.KILLED);

			assertLeaderAbsentAndUnresolved(context, fixture, leaderUuid);
			for (AbstractCrossedEntity follower : fixture.followers()) {
				context.assertTrue(follower.isOrganizedForCohesion(),
						"raw entity state intentionally retains the stale leader UUID before raid-local validation");
				context.assertTrue(!CrossedRaidManager.isOrganizedRaidMember(fixture.raid(), follower),
						"confirmed-dead operation leader links must not count as raid organization");
			}

			Optional<String> endReason = invokeRaidUpdate(context.getWorld(), fixture.raid());
			context.assertEquals(endReason.orElse(null), "cohesion collapsed",
					"after the death grace, stale leader UUIDs must not suppress raid cohesion collapse");
			fixture.discardFollowers();
			context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_unloaded_leader_control")
	public void unloadedLeaderPreservesUnconfirmedOperationOrganization(TestContext context) {
		RaidFixture fixture = fixture(context);
		UUID leaderUuid = fixture.leader().getUuid();
		fixture.leader().setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);

			assertLeaderAbsentAndUnresolved(context, fixture, leaderUuid);
			context.assertTrue(!fixture.raid().isMemberConfirmedDead(leaderUuid),
					"temporary unload must not become a confirmed death");

			for (AbstractCrossedEntity follower : fixture.followers()) {
				context.assertTrue(CrossedRaidManager.isOrganizedRaidMember(fixture.raid(), follower),
						"unresolved but unconfirmed leader links must preserve raid organization");
			}

			Optional<String> endReason = invokeRaidUpdate(context.getWorld(), fixture.raid());
			context.assertTrue(endReason.isEmpty(),
					"temporary leader unload alone must not take the confirmed-death cohesion-collapse path");
			fixture.discardFollowers();
			context.complete();
	}

	private static void assertLeaderAbsentAndUnresolved(
			TestContext context,
			RaidFixture fixture,
			UUID leaderUuid) {
		context.assertTrue(context.getWorld().getEntity(leaderUuid) == null,
				"removed raid leader must be absent from ServerWorld UUID lookup");
		for (AbstractCrossedEntity follower : fixture.followers()) {
			context.assertTrue(follower.getHuntingPartyLeader() == null,
					"an absent operation leader must be unresolved by validated follower lookup");
		}
	}

	private static RaidFixture fixture(TestContext context) {
		AbstractCrossedEntity leader = actor(context, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2));
		AbstractCrossedEntity first = actor(context, ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, 2));
		AbstractCrossedEntity second = actor(context, ModEntities.HUNTER_CROSSED, new BlockPos(4, 2, 2));
		UUID raidId = UUID.randomUUID();
		for (AbstractCrossedEntity member : List.of(leader, first, second)) {
			member.setActiveRaidId(raidId);
		}
		leader.makeHuntLeader(leader.getRandom(), false);
		first.setHuntingPartyLeader(leader);
		second.setHuntingPartyLeader(leader);

		CrossedRaid raid = new CrossedRaid(
				raidId,
				new CrossedRaidTarget(
						context.getWorld().getRegistryKey(),
						context.getAbsolutePos(new BlockPos(6, 2, 2)),
						CrossedRaidTarget.Source.DEBUG,
						0.0D,
						0.0D),
				CrossedRaid.Tier.MEDIUM,
				List.of(leader.getUuid(), first.getUuid(), second.getUuid()),
				leader.getUuid(),
				context.getWorld().getTime() - 401L);
		return new RaidFixture(raid, leader, List.of(first, second));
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

	@SuppressWarnings("unchecked")
	private static Optional<String> invokeRaidUpdate(ServerWorld world, CrossedRaid raid) {
		try {
			var method = CrossedRaidManager.class.getDeclaredMethod("updateRaid", ServerWorld.class, CrossedRaid.class);
			method.setAccessible(true);
			return (Optional<String>) method.invoke(null, world, raid);
		} catch (InvocationTargetException exception) {
			throw new AssertionError(exception.getCause());
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError(exception);
		}
	}

	private record RaidFixture(
			CrossedRaid raid,
			AbstractCrossedEntity leader,
			List<AbstractCrossedEntity> followers) {
		private void discardFollowers() {
			for (AbstractCrossedEntity follower : this.followers) {
				follower.discard();
			}
		}
	}
}
