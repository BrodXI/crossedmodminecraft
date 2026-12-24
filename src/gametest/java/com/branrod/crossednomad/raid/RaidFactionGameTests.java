package com.branrod.crossednomad.raid;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.pressure.PlayerProgressionManager;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

/** The production raid spawner must never mix tiers or substitute a stronger leader. */
public final class RaidFactionGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_scattered_faction", required = true)
	public void scatteredRaidHasOnlyWeakScatteredAndItsOwnLeader(TestContext context) {
		verify(context, CrossedArchetype.SCATTERED, PlayerProgressionManager.Stage.EARLY);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_pack_faction", required = true)
	public void packRaidHasOnlyPackAndItsOwnLeader(TestContext context) {
		verify(context, CrossedArchetype.PACK, PlayerProgressionManager.Stage.STONE);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_hunter_faction", required = true)
	public void hunterRaidHasOnlyHuntersAndItsOwnLeader(TestContext context) {
		verify(context, CrossedArchetype.HUNTER, PlayerProgressionManager.Stage.IRON);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_named_faction", required = true)
	public void namedRaidHasOnlyNamedAndItsOwnLeader(TestContext context) {
		var settings = com.branrod.crossednomad.config.ConfigManager.get().namedCrews;
		double bruteChance = settings.bruteLeaderChance;
		// An ordinary leader. The Brute has his own name, no banner and his own test.
		settings.bruteLeaderChance = 0.0D;
		try {
			verify(context, CrossedArchetype.NAMED_CREW, PlayerProgressionManager.Stage.IRON);
		} finally {
			settings.bruteLeaderChance = bruteChance;
		}
	}

	private static void verify(TestContext context, CrossedArchetype faction,
			PlayerProgressionManager.Stage stage) {
		BlockPos origin = new BlockPos(6, 2, 6);
		context.setBlockState(origin.down(), Blocks.STONE);
		BlockPos spawnPos = context.getAbsolutePos(origin);
		CrossedRaidManager.SpawnedRaidGroup raid = CrossedRaidManager.spawnGroup(
				context.getWorld(), spawnPos, spawnPos.add(10, 0, 0), faction, stage, Random.create(12345L));
		try {
			context.assertTrue(raid.members().size() >= 2, "raid must spawn a leader and multiple raiders");
			Crossed leader = raid.members().get(0);
			context.assertEquals(leader.getUuid(), raid.leaderUuid(), "raid owner must be the first faction member");
			context.assertTrue(leader.isHuntLeader(), "raid leader must lead the operation");
			context.assertEquals(leader.getArchetype(), faction, "leader must belong to the raid's faction");
			for (Crossed member : raid.members()) {
				context.assertEquals(member.getArchetype(), faction, "every raider must be in the raid's faction");
				if (member != leader) {
					context.assertEquals(member.getHuntingPartyLeaderUuid(), leader.getUuid(),
							"every raider must follow its own faction leader");
					context.assertTrue(member.getCrewRole() != CrewRole.LEADER,
							"one raid must never have a second crew leader");
				}
				if (faction == CrossedArchetype.SCATTERED) {
					context.assertTrue(member.getMainHandStack().isEmpty()
							|| member.getMainHandStack().isOf(Items.STICK)
							|| member.getMainHandStack().isOf(Items.WOODEN_SWORD),
							"Scattered raid weapons cannot exceed wooden swords");
				}
			}
			context.assertTrue(leader.getCrewRole() == CrewRole.LEADER,
					"faction's hunting leader must also own the cohesion crew");
			if (faction == CrossedArchetype.NAMED_CREW) {
				NamedCrewCrossedEntity namedLeader = (NamedCrewCrossedEntity) leader;
				context.assertTrue(namedLeader.getCustomName() != null && namedLeader.isCustomNameVisible(),
						"Named raid leader must be individually named");
				context.assertTrue(namedLeader.getCustomName().getString().contains(namedLeader.getNamedCrewName()),
						"Named raid leader must advertise its crew name");
				context.assertTrue(namedLeader.getEquippedStack(net.minecraft.entity.EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER),
						"Named raid must have one banner carrier");
				for (Crossed follower : raid.members().subList(1, raid.members().size())) {
					NamedCrewCrossedEntity namedFollower = (NamedCrewCrossedEntity) follower;
					context.assertEquals(namedFollower.getNamedCrewName(), namedLeader.getNamedCrewName(),
							"all Named members must share their group name");
					context.assertTrue(!follower.getEquippedStack(net.minecraft.entity.EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER),
							"Named followers must not duplicate the leader's banner");
					context.assertTrue(namedFollower.canBuildToReach() && namedFollower.canOpenCrossedDoors(),
							"Named raid followers retain advanced AI");
				}
			}
		} finally {
			raid.members().forEach(Crossed::discard);
		}
		context.complete();
	}
}
