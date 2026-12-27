package com.branrod.crossednomad.population;

import java.util.UUID;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** How long somebody stays after a player they neither see nor get any closer to. */
public final class StalledPursuitGameTests implements FabricGameTest {
	private static final int FAR = 24;

	private static void run(TestContext context, boolean inSight, int limit) {
		ServerWorld world = context.getWorld();
		BlockPos middle = context.getAbsolutePos(new BlockPos(4, 2, 4));
		load(world, middle, true);
		for (BlockPos pos : BlockPos.iterate(middle.add(-6, -1, -6), middle.add(FAR + 6, 8, 6))) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
		for (BlockPos pos : BlockPos.iterate(middle.add(-6, -1, -6), middle.add(FAR + 6, -1, 6))) { world.setBlockState(pos, Blocks.BEDROCK.getDefaultState(), 18); }
		// Both shut in for good, with nothing that could be broken or built.
		shut(world, middle, inSight);
		shut(world, middle.add(FAR, 0, 0), inSight);
		CampLifeGameTests.Guest player = CampLifeGameTests.Guest.join(world, Vec3d.ofBottomCenter(middle.add(FAR, 0, 0)), GameMode.SURVIVAL);
		Crossed[] hunter = new Crossed[1];
		long[] lost = {-1L};
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick < 40L) { return; }
			player.player().setHealth(20.0F);
			if (tick == 40L) {
				hunter[0] = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 4));
				hunter[0].setPersistent();
				hunter[0].setTarget(player.player());
				context.assertTrue(hunter[0].getTarget() == player.player(), "there has to be a pursuit to give up");
			}
			if (hunter[0].getTarget() == null && lost[0] < 0L) { lost[0] = tick - 40L; }
			if (tick < limit && lost[0] < 0L) { return; }
			CrossedNomad.LOGGER.info("[Pursuit] in sight {}: given up after {}, alive {}", inSight, lost[0], hunter[0].isAlive());
			player.leave();
			hunter[0].discard();
			for (BlockPos pos : BlockPos.iterate(middle.add(-6, -1, -6), middle.add(FAR + 6, 8, 6))) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			load(world, middle, false);
			if (inSight) {
				context.assertTrue(lost[0] < 0L, "whoever is in plain sight is not forgotten: " + lost[0]);
			} else {
				context.assertTrue(lost[0] > 600L, "neither at once nor never: " + lost[0]);
			}
			context.complete();
		});
	}

	/** Somebody of the same crew keeps the player in plain sight. Whoever is stuck may not get the player back from them the moment they give up. */
	private static void runWithWitness(TestContext context, boolean stuckLeads) {
		ServerWorld world = context.getWorld();
		BlockPos middle = context.getAbsolutePos(new BlockPos(4, 2, 4));
		load(world, middle, true);
		for (BlockPos pos : BlockPos.iterate(middle.add(-6, -1, -6), middle.add(FAR + 6, 8, 6))) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
		for (BlockPos pos : BlockPos.iterate(middle.add(-6, -1, -6), middle.add(FAR + 6, -1, 6))) { world.setBlockState(pos, Blocks.BEDROCK.getDefaultState(), 18); }
		shut(world, middle, false);
		shut(world, middle.add(FAR - 6, 0, 0), true);
		shut(world, middle.add(FAR, 0, 0), true);
		CampLifeGameTests.Guest player = CampLifeGameTests.Guest.join(world, Vec3d.ofBottomCenter(middle.add(FAR, 0, 0)), GameMode.SURVIVAL);
		Crossed[] crew = new Crossed[2];
		long[] ticks = {-1L, 0L, -1L}; // given up at, ticks with the player back unseen, seen again at
		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (tick < 40L) { return; }
			player.player().setHealth(20.0F);
			if (tick == 40L) {
				crew[0] = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 4));
				crew[1] = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4 + FAR - 6, 2, 4));
				UUID id = UUID.randomUUID();
				UUID leader = crew[stuckLeads ? 0 : 1].getUuid();
				crew[stuckLeads ? 0 : 1].assignCrewRole(id, leader, CrewRole.LEADER);
				crew[stuckLeads ? 1 : 0].assignCrewRole(id, leader, CrewRole.GUARD);
				for (Crossed member : crew) {
					member.setPersistent();
					member.setTarget(player.player());
				}
			}
			boolean has = crew[0].getTarget() == player.player();
			if (ticks[0] < 0L && !has) { ticks[0] = tick - 40L; }
			if (ticks[0] >= 0L && tick < 1700L && has) { ticks[1]++; }
			if (tick == 1700L) {
				context.assertTrue(crew[1].getTarget() == player.player() && crew[1].canSee(player.player()), "the witness has to keep the player");
				shut(world, middle, true);
				for (BlockPos pos : BlockPos.iterate(middle.add(-1, 1, 0), middle.add(1, 1, 0))) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			}
			if (tick > 1700L && ticks[2] < 0L && has) { ticks[2] = tick - 1700L; }
			if (tick < 1900L && ticks[2] < 0L) { return; }
			CrossedNomad.LOGGER.info("[Pursuit] stuck leads {}: given up after {}, back unseen for {} ticks, taken up again {} after seeing them", stuckLeads, ticks[0], ticks[1], ticks[2]);
			player.leave();
			for (Crossed member : crew) { member.discard(); }
			for (BlockPos pos : BlockPos.iterate(middle.add(-6, -1, -6), middle.add(FAR + 6, 8, 6))) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18); }
			load(world, middle, false);
			context.assertTrue(ticks[0] > 600L, "they give up, but not at once: " + ticks[0]);
			context.assertTrue(ticks[1] == 0L, "the crew handed the player straight back, ticks: " + ticks[1]);
			context.assertTrue(ticks[2] > 0L, "whoever sees the player themselves goes after them again");
			context.complete();
		});
	}

	private static void shut(ServerWorld world, BlockPos in, boolean window) {
		for (BlockPos pos : BlockPos.iterate(in.add(-1, 0, -1), in.add(1, 3, 1))) {
			boolean inside = pos.getX() == in.getX() && pos.getZ() == in.getZ() && pos.getY() < in.getY() + 3;
			// Open at the height of their eyes only.
			boolean open = window && pos.getY() == in.getY() + 1 && pos.getZ() == in.getZ();
			if (!inside && !open) { world.setBlockState(pos, Blocks.BEDROCK.getDefaultState(), 18); }
		}
	}

	private static void load(ServerWorld world, BlockPos middle, boolean loaded) {
		for (int x = middle.getX() - 24 >> 4; x <= middle.getX() + FAR + 24 >> 4; x++) {
			for (int z = middle.getZ() - 24 >> 4; z <= middle.getZ() + 24 >> 4; z++) { world.setChunkForced(x, z, loaded); }
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "pursuit_stalled", tickLimit = 1800, required = true)
	public void nobodyStandsForeverAfterAPlayerOutOfSightAndReach(TestContext context) { run(context, false, 1700); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "pursuit_in_sight", tickLimit = 1800, required = true)
	public void whoeverIsInSightIsNotForgotten(TestContext context) { run(context, true, 1700); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "pursuit_stalled_member", tickLimit = 2000, required = true)
	public void aLeaderWhoSeesThemDoesNotHandThemBack(TestContext context) { runWithWitness(context, false); }

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "pursuit_stalled_leader", tickLimit = 2000, required = true)
	public void aMemberWhoSeesThemDoesNotHandThemBack(TestContext context) { runWithWitness(context, true); }
}
