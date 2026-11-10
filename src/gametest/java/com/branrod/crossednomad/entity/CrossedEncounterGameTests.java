package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.List;

import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/** Checks actual natural-spawn group data, tier leaders and equipment in Minecraft. */
public final class CrossedEncounterGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "crossed_scattered_encounter", required = true)
	public void naturalScatteredGroupHasItsOwnWeakLeader(TestContext context) {
		List<Crossed> spawned = new ArrayList<>();
		try {
			NaturalSpawn leader = natural(context, ModEntities.SCATTERED_CROSSED, new BlockPos(2, 2, 2), null, spawned);
			NaturalSpawn follower = natural(context, ModEntities.SCATTERED_CROSSED, new BlockPos(3, 2, 2), leader.data(), spawned);
			context.assertTrue(leader.entity().isCrewLeader(), "first Scattered is its group's leader");
			context.assertEquals(follower.entity().getCrewRole(), CrewRole.SCOUT, "next Scattered is a scout");
			context.assertTrue(leader.entity().getUuid().equals(follower.entity().getCrewLeaderUuid()),
					"Scattered follower must retain its Scattered leader");
			for (Crossed mob : spawned) {
				context.assertTrue(mob.getMainHandStack().isEmpty() || mob.getMainHandStack().isOf(Items.STICK)
						|| mob.getMainHandStack().isOf(Items.WOODEN_SWORD),
						"Scattered hand must be empty, stick or wooden sword, including its leader");
				context.assertTrue(!mob.canPickUpLoot(), "Scattered cannot scavenge stronger weapons later");
			}
		} finally {
			spawned.forEach(Crossed::discard);
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "crossed_pack_roles", required = true)
	public void naturalPackGetsItsOwnLeaderAndRangedSpecialist(TestContext context) {
		List<Crossed> spawned = new ArrayList<>();
		try {
			NaturalSpawn leader = natural(context, ModEntities.PACK_CROSSED, new BlockPos(2, 2, 2), null, spawned);
			NaturalSpawn guard = natural(context, ModEntities.PACK_CROSSED, new BlockPos(3, 2, 2), leader.data(), spawned);
			NaturalSpawn scout = natural(context, ModEntities.PACK_CROSSED, new BlockPos(4, 2, 2), guard.data(), spawned);
			NaturalSpawn archer = natural(context, ModEntities.PACK_CROSSED, new BlockPos(5, 2, 2), scout.data(), spawned);
			context.assertTrue(leader.entity().isCrewLeader(), "Pack starts with a Pack leader");
			context.assertEquals(guard.entity().getCrewRole(), CrewRole.GUARD, "first follower guards");
			context.assertEquals(scout.entity().getCrewRole(), CrewRole.SCOUT, "second follower scouts");
			context.assertEquals(archer.entity().getCrewRole(), CrewRole.RANGED, "third follower is a limited ranged unit");
			context.assertTrue(archer.entity().getMainHandStack().isOf(Items.BOW), "Pack archer carries a bow");
			context.assertTrue(archer.entity().getRangedShotsRemaining() <= 6 && archer.entity().getRangedShotsRemaining() >= 4,
					"Pack archer's ammunition is limited");
		} finally {
			spawned.forEach(Crossed::discard);
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "crossed_hunter_leader", required = true)
	public void naturalHunterGetsItsOwnLeader(TestContext context) {
		List<Crossed> spawned = new ArrayList<>();
		try {
			NaturalSpawn leader = natural(context, ModEntities.HUNTER_CROSSED, new BlockPos(2, 2, 2), null, spawned);
			NaturalSpawn follower = natural(context, ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, 2), leader.data(), spawned);
			context.assertTrue(leader.entity().isCrewLeader(), "Hunter group begins with Hunter leader");
			context.assertTrue(follower.entity().getCrewLeaderUuid().equals(leader.entity().getUuid()),
					"Hunter follower follows its own tier leader");
		} finally {
			spawned.forEach(Crossed::discard);
		}
		context.complete();
	}

	private static NaturalSpawn natural(TestContext context, EntityType<? extends Crossed> type,
			BlockPos pos, EntityData groupData, List<Crossed> spawned) {
		Crossed mob = type.create(context.getWorld());
		context.assertTrue(mob != null, "natural encounter creates mob");
		BlockPos absolute = context.getAbsolutePos(pos);
		mob.refreshPositionAndAngles(absolute.getX() + 0.5D, absolute.getY(), absolute.getZ() + 0.5D, 0.0F, 0.0F);
		EntityData result = mob.initialize(context.getWorld(), context.getWorld().getLocalDifficulty(absolute),
				SpawnReason.NATURAL, groupData);
		mob.setAiDisabled(true);
		mob.setNoGravity(true);
		mob.setPersistent();
		context.assertTrue(context.getWorld().spawnEntity(mob), "natural mob joins test world");
		spawned.add(mob);
		return new NaturalSpawn(mob, result);
	}

	private record NaturalSpawn(Crossed entity, EntityData data) {
	}
}
