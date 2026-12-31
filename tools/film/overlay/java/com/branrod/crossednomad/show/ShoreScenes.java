package com.branrod.crossednomad.show;

import java.util.List;
import java.util.function.BiFunction;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** To and fro between deep water, shallows, a narrow sandbank and the beach. */
final class ShoreScenes {
	private static final int SHORE = ShowScene.FLOOR + 11;
	private static final double LANE = 7.5D;
	private static final Vec3d CAMERA = new Vec3d(0.6D, 1.1D, 4.4D);
	private static final Vec3d VIEW = new Vec3d(0.0D, SHORE + 0.2D, 0.0D);

	private ShoreScenes() { }

	static List<ShowScene> all() {
		return List.of(
				new ShowScene("shore-chase", 520, ShoreScenes::shore, cast(1, true), tick -> there(tick, 130), true, VIEW, CAMERA, true, ShowScene.NOTHING),
				new ShowScene("shore-walk", 440, ShoreScenes::shore, cast(1, false), tick -> new Vec3d(39.5D, SHORE, 15.5D), true, VIEW, CAMERA, false,
						(world, player, mob, tick) -> walk(mob, tick)),
				new ShowScene("shore-group", 420, ShoreScenes::shore, cast(4, true), tick -> there(tick, 105), false, new Vec3d(20.5D, SHORE + 0.3D, LANE), new Vec3d(3.5D, 2.2D, 7.5D), true,
						(world, player, mob, tick) -> { for (Crossed other : world.getEntitiesByClass(Crossed.class, mob.getBoundingBox().expand(40.0D), o -> true)) { if (other.getTarget() != player) { other.setTarget(player); } } }),
				new ShowScene("shore-jagged", 400, ShoreScenes::jagged, cast(4, true), tick -> new Vec3d(16.5D + 9.0D * Math.cos(tick * 0.05D), SHORE, LANE + 4.5D * Math.sin(tick * 0.083D)), false, new Vec3d(16.5D, SHORE, LANE), new Vec3d(2.0D, 6.0D, 9.5D), true,
						(world, player, mob, tick) -> { for (Crossed other : world.getEntitiesByClass(Crossed.class, mob.getBoundingBox().expand(40.0D), o -> true)) { if (other.getTarget() != player) { other.setTarget(player); } } }),
				new ShowScene("shore-bar", 320, ShoreScenes::bar, cast(1, true), tick -> new Vec3d(tick / 64 % 2 == 0 ? 27.5D : 13.5D, SHORE - 1.5D, LANE), true, VIEW, CAMERA, true, ShowScene.NOTHING),
				new ShowScene("shore-high", 360, ShoreScenes::high, cast(1, true), tick -> tick < 150 ? new Vec3d(22.5D, SHORE + 1.0D, LANE) : tick < 250 ? new Vec3d(12.5D, SHORE - 1.5D, LANE) : new Vec3d(22.5D, SHORE + 1.0D, LANE), true, VIEW, CAMERA, true, ShowScene.NOTHING),
				new ShowScene("hands-bar", 90, ShoreScenes::bar, cast(1, true), tick -> new Vec3d(27.5D, SHORE - 1.5D, LANE), false, new Vec3d(19.9D, SHORE + 0.4D, LANE), new Vec3d(-0.5D, 0.9D, 2.7D), true, ShowScene.NOTHING),
				new ShowScene("hands-high", 125, ShoreScenes::high, cast(1, true), tick -> new Vec3d(22.5D, SHORE + 1.0D, LANE), false, new Vec3d(17.9D, SHORE + 1.2D, LANE), new Vec3d(-0.5D, 0.9D, 3.0D), true, ShowScene.NOTHING),
				new ShowScene("hands-walk", 200, ShoreScenes::shore, cast(1, false), tick -> new Vec3d(39.5D, SHORE, 15.5D), false, new Vec3d(26.9D, SHORE + 0.4D, LANE), new Vec3d(-0.5D, 0.9D, 2.7D), false, (world, player, mob, tick) -> walk(mob, tick)),
				new ShowScene("shore-dither", 300, ShoreScenes::shore, cast(1, true), tick -> there(tick + 20, 23 + tick / 60 * 5), true, VIEW, CAMERA, true, ShowScene.NOTHING));
	}

	/** Now out at sea, now on the beach. */
	private static Vec3d there(int tick, int each) { return tick / each % 2 == 0 ? new Vec3d(33.5D, SHORE, LANE) : new Vec3d(8.5D, SHORE - 1.5D, LANE); }

	private static void walk(Crossed mob, int tick) {
		mob.setTarget(null);
		boolean out = tick / 110 % 2 == 1;
		if (tick % 10 == 0) { mob.getNavigation().startMovingTo(out ? 33.5D : 24.5D, SHORE - (out ? 0 : 1), LANE, 0.75D); }
	}

	/** Shallows full of single blocks of sand and corners, with a few deep holes. */
	private static void jagged(ServerWorld world) {
		land(world, true);
		for (int x = 5; x < 36; x++) {
			for (int z = -2; z < 18; z++) {
				int kind = Math.floorMod(x * 7 + z * 13 + x * z * 3, 11);
				int deep = kind < 3 ? 0 : kind == 5 ? 3 : 1;
				for (int y = SHORE - 5; y < SHORE; y++) { world.setBlockState(new BlockPos(x, y, z), (y >= SHORE - deep ? Blocks.WATER : Blocks.SANDSTONE).getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE); }
				if (deep == 0) { world.setBlockState(new BlockPos(x, SHORE - 1, z), Blocks.SAND.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE); }
			}
		}
	}

	private static BiFunction<ServerWorld, ServerPlayerEntity, MobEntity> cast(int number, boolean hunts) {
		return (world, player) -> {
			Crossed first = null;
			for (int i = 0; i < number; i++) {
				Crossed mob = ModEntities.HUNTER_CROSSED.create(world);
				// The same person in every take.
				ShowScene.same(mob);
				mob.refreshPositionAndAngles(12.5D - i, SHORE - 1.5D, LANE + (i % 2 == 0 ? 0 : 1.6D) - (i > 1 ? 2.4D : 0.0D), -90.0F, 0.0F);
				mob.setPersistent();
				world.spawnEntity(mob);
				GameTestEntityAccess.clearTargetGoals(mob);
				if (hunts) { mob.setTarget(player); } else { GameTestEntityAccess.replaceGoals(mob, 10, new LookAroundGoal(mob)); GameTestEntityAccess.addGoal(mob, 0, new net.minecraft.entity.ai.goal.SwimGoal(mob)); mob.refreshPositionAndAngles(31.5D, SHORE, LANE, 90.0F, 0.0F); }
				if (first == null) { first = mob; }
			}
			return first;
		};
	}

	/** Deep to x = 15, two steps up through the shallows, a bank of two blocks at 20, shallows again, and the beach from 27 on. */
	private static void shore(ServerWorld world) { land(world, false); }

	/** A bank one whole block above deep water, with room to walk on. */
	private static void high(ServerWorld world) {
		land(world, true);
		for (int x = 18; x < 24; x++) { for (int z = -2; z < 18; z++) { for (int y = SHORE - 3; y <= SHORE; y++) { world.setBlockState(new BlockPos(x, y, z), Blocks.SAND.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE); } } }
	}

	/** A bank of a single block with deep water on both sides. */
	private static void bar(ServerWorld world) { land(world, true); }

	private static void land(ServerWorld world, boolean bar) {
		for (int x = 0; x < 42; x++) {
			for (int z = -2; z < 18; z++) {
				int deep = bar ? x < 5 || x == 20 || x > 35 ? 0 : 3 : x < 5 ? 0 : x < 15 ? 4 : x < 17 ? 2 : x < 20 ? 1 : x < 22 ? 0 : x < 24 ? 3 : x < 27 ? 1 : 0;
				for (int y = 0; y <= SHORE + 6; y++) {
					BlockState state = y >= SHORE ? Blocks.AIR.getDefaultState() : y >= SHORE - deep ? Blocks.WATER.getDefaultState() : y == 0 ? Blocks.STONE.getDefaultState() : y < SHORE - 6 ? Blocks.STONE.getDefaultState() : Blocks.SANDSTONE.getDefaultState();
					if (y < SHORE - deep && y >= SHORE - deep - 1) { state = Blocks.SAND.getDefaultState(); }
					world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
				}
			}
		}
	}
}
