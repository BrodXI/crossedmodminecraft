package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/** Groups that walk into the world must never mix tiers inside a squad or give one squad two leaders. */
public final class GroupFactionGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_scattered_faction", required = true)
	public void scatteredGroupHasOnlyWeakScatteredAndItsOwnLeader(TestContext context) { verify(context, CrossedArchetype.SCATTERED); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_pack_faction", required = true)
	public void packGroupHasOnlyPackAndItsOwnLeader(TestContext context) { verify(context, CrossedArchetype.PACK); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_hunter_faction", required = true)
	public void hunterGroupHasOnlyHuntersAndItsOwnLeader(TestContext context) { verify(context, CrossedArchetype.HUNTER); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "raid_named_faction", required = true)
	public void namedCrewHasOnlyNamedAndItsOwnLeader(TestContext context) {
		var settings = com.branrod.crossednomad.config.ConfigManager.get().namedCrews;
		double bruteChance = settings.bruteLeaderChance;
		// An ordinary leader. The Brute has his own name, no banner and his own test.
		settings.bruteLeaderChance = 0.0D;
		try {
			verify(context, CrossedArchetype.NAMED_CREW);
		} finally {
			settings.bruteLeaderChance = bruteChance;
		}
	}

	private static void verify(TestContext context, CrossedArchetype faction) {
		BlockPos origin = new BlockPos(4, 2, 4);
		for (BlockPos floor : BlockPos.iterate(new BlockPos(1, 1, 1), new BlockPos(7, 1, 7))) { context.setBlockState(floor, Blocks.STONE); }
		BlockPos centre = context.getAbsolutePos(origin);
		SplittableRandom random = new SplittableRandom(12345L);
		PopulationState state = new PopulationState();
		PopulationDirector director = new PopulationDirector(context.getWorld(), state, CrossedNomadConfig::new, 1L, true);
		PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(random), centre.getX(), centre.getZ(), 0L);
		for (int i = 0; i < 5; i++) { PopulationSeeder.add(group, faction, random); }
		group.crew = faction == CrossedArchetype.NAMED_CREW;
		state.add(group);
		List<Crossed> members = new ArrayList<>();
		PopulationMember leading = group.leader();
		try {
			for (PopulationMember member : List.copyOf(group.members())) {
				members.add(director.embody(group, member, centre.add(members.size() % 3 - 1, 0, members.size() / 3)));
			}
			Crossed leader = director.body(leading.id());
			context.assertTrue(leader != null && leader.isCrewLeader() && leader.getCrewRole() == CrewRole.LEADER,
					"the group's recorded leader must lead its crew in the world");
			for (Crossed member : members) {
				context.assertEquals(member.getArchetype(), faction, "every member must be of the recorded tier");
				context.assertEquals(member.getCrewId(), leader.getCrewId(), "one squad must be one crew");
				if (member != leader) {
					context.assertEquals(member.getCrewLeaderUuid(), leader.getUuid(), "every follower must follow the recorded leader");
					context.assertTrue(member.getCrewRole() != CrewRole.LEADER, "one group must never have a second crew leader");
				}
				if (faction == CrossedArchetype.SCATTERED) {
					context.assertTrue(member.getMainHandStack().isEmpty() || member.getMainHandStack().isOf(Items.STICK)
							|| member.getMainHandStack().isOf(Items.WOODEN_SWORD), "Scattered weapons cannot exceed wooden swords");
				}
			}
			if (faction == CrossedArchetype.NAMED_CREW) {
				NamedCrewCrossedEntity namedLeader = (NamedCrewCrossedEntity) leader;
				context.assertTrue(namedLeader.getCustomName() != null && namedLeader.isCustomNameVisible(),
						"Named crew leader must be individually named");
				context.assertTrue(namedLeader.getCustomName().getString().contains(namedLeader.getNamedCrewName()),
						"Named crew leader must advertise its crew name");
				context.assertTrue(namedLeader.getEquippedStack(EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER),
						"Named crew must have one banner carrier");
				for (Crossed follower : members) {
					if (follower == leader) { continue; }
					NamedCrewCrossedEntity namedFollower = (NamedCrewCrossedEntity) follower;
					context.assertEquals(namedFollower.getNamedCrewName(), namedLeader.getNamedCrewName(),
							"all Named members must share their group name");
					context.assertTrue(!follower.getEquippedStack(EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER),
							"Named followers must not duplicate the leader's banner");
					context.assertTrue(namedFollower.canBuildToReach() && namedFollower.canOpenCrossedDoors(),
							"Named followers retain advanced AI");
				}
			}
		} finally {
			members.forEach(member -> { if (member != null) { member.discard(); } });
		}
		context.complete();
	}
}
