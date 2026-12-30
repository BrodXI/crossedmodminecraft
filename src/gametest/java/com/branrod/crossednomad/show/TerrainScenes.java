package com.branrod.crossednomad.show;

import java.util.List;
import java.util.function.BiFunction;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** Up and down a hill of single blocks and over broken ground, hunting and at a walk. The land is cut open on the side of the camera. */
final class TerrainScenes {
	private static final int GROUND = ShowScene.FLOOR + 11;
	private static final double LANE = 7.5D;
	/** The height of the hill in every column from x = 6 on. */
	private static final int[] HILL = {0, 0, 0, 1, 1, 1, 2, 2, 3, 4, 4, 4, 4, 5, 6, 6, 6, 6, 5, 5, 5, 4, 3, 3, 2, 2, 1, 0, 0, 0, 0, 0};
	private static final Vec3d CAMERA = new Vec3d(0.9D, 0.7D, 4.3D);
	private static final Vec3d VIEW = new Vec3d(0.0D, -1.0D, 0.0D);

	private TerrainScenes() { }

	static List<ShowScene> all() {
		return List.of(
				new ShowScene("terrain-crowd", 120, TerrainScenes::hill, TerrainScenes::crowd, tick -> ahead(20.0D + 0.24D * tick), false, new Vec3d(18.0D, GROUND + 2.0D, 4.0D), new Vec3d(0.0D, 10.0D, 24.0D), true,
						(world, player, body, tick) -> { for (net.minecraft.entity.Entity other : world.iterateEntities()) { if (other instanceof Crossed mob && mob.getTarget() != player) { mob.setTarget(player); } } }),
				new ShowScene("terrain-chase", 150, TerrainScenes::hill, at(5.0D), tick -> ahead(11.0D + 0.24D * tick), true, VIEW, CAMERA, true, ShowScene.NOTHING),
				new ShowScene("terrain-walk", 260, TerrainScenes::hill, walker(7.0D), tick -> new Vec3d(39.5D, GROUND, 15.5D), true, VIEW, CAMERA, false, TerrainScenes::walk),
				new ShowScene("terrain-broken", 230, TerrainScenes::broken, walker(5.0D), tick -> new Vec3d(39.5D, GROUND, 15.5D), true, VIEW, CAMERA, false, TerrainScenes::walk),
				new ShowScene("terrain-broken-chase", 130, TerrainScenes::broken, at(5.0D), tick -> new Vec3d(Math.min(39.0D, 10.0D + 0.24D * tick), GROUND, LANE), true, VIEW, CAMERA, true, ShowScene.NOTHING));
	}

	private static Vec3d ahead(double x) {
		double to = Math.min(39.0D, x);
		return new Vec3d(to, GROUND + height((int) to), LANE);
	}

	private static int height(int x) { return x < 6 || x >= 6 + HILL.length ? 0 : HILL[x - 6]; }

	private static void walk(ServerWorld world, ServerPlayerEntity player, Crossed mob, int tick) {
		mob.setTarget(null);
		if (tick % 10 == 0) { mob.getNavigation().startMovingTo(37.5D, GROUND, LANE, 0.75D); }
	}

	private static BiFunction<ServerWorld, ServerPlayerEntity, MobEntity> at(double x) { return (world, player) -> put(world, x); }

	private static MobEntity crowd(ServerWorld world, ServerPlayerEntity player) {
		Crossed last = null;
		for (int i = 0; i < 100; i++) {
			last = ModEntities.HUNTER_CROSSED.create(world);
			double x = 1.5D + (i % 25), z = 1.0D + 2.0D * (i / 25);
			last.refreshPositionAndAngles(x, GROUND + height((int) x), z, -90.0F, 0.0F);
			last.setPersistent();
			world.spawnEntity(last);
			GameTestEntityAccess.clearTargetGoals(last);
		}
		return last;
	}

	private static BiFunction<ServerWorld, ServerPlayerEntity, MobEntity> walker(double x) {
		return (world, player) -> {
			Crossed mob = put(world, x);
			GameTestEntityAccess.replaceGoals(mob, 10, new LookAroundGoal(mob));
			return mob;
		};
	}

	private static Crossed put(ServerWorld world, double x) {
		Crossed mob = ModEntities.HUNTER_CROSSED.create(world);
		mob.refreshPositionAndAngles(x, GROUND, LANE, -90.0F, 0.0F);
		mob.setBodyYaw(-90.0F);
		mob.setHeadYaw(-90.0F);
		mob.setPersistent();
		world.spawnEntity(mob);
		GameTestEntityAccess.clearTargetGoals(mob);
		return mob;
	}

	private static void hill(ServerWorld world) {
		clear(world);
		for (int x = 6; x < 6 + HILL.length; x++) {
			for (int z = 0; z <= 8; z++) {
				for (int y = 0; y < height(x); y++) { set(world, x, GROUND + y, z, (y == height(x) - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).getDefaultState()); }
			}
		}
	}

	private static void broken(ServerWorld world) {
		clear(world);
		for (int z = 0; z <= 8; z++) {
			set(world, 9, GROUND, z, Blocks.STONE_SLAB.getDefaultState());
			set(world, 10, GROUND, z, Blocks.STONE.getDefaultState());
			set(world, 11, GROUND, z, Blocks.STONE_SLAB.getDefaultState());
			for (int step = 0; step < 3; step++) {
				for (int y = 0; y < step; y++) { set(world, 14 + step, GROUND + y, z, Blocks.STONE.getDefaultState()); }
				set(world, 14 + step, GROUND + step, z, Blocks.STONE_STAIRS.getDefaultState().with(StairsBlock.FACING, Direction.EAST));
			}
			for (int y = 0; y < 3; y++) { set(world, 17, GROUND + y, z, Blocks.STONE.getDefaultState()); }
			for (int y = 0; y < 2; y++) { set(world, 18, GROUND + y, z, Blocks.STONE.getDefaultState()); }
			set(world, 19, GROUND, z, Blocks.STONE.getDefaultState());
			// Lower on one side than on the other, so that every foot finds something else.
			for (int x = 21; x < 32; x++) {
				int deep = (x * 7 + z * 5 + x * z) % 6;
				if (deep > 0) { set(world, x, GROUND, z, Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, deep)); }
			}
		}
	}

	private static void clear(ServerWorld world) {
		for (int x = 0; x < 42; x++) {
			for (int z = -2; z < 18; z++) {
				for (int y = 0; y < GROUND + 10; y++) {
					set(world, x, y, z, (y < GROUND - 1 ? Blocks.DIRT : y < GROUND ? Blocks.GRASS_BLOCK : Blocks.AIR).getDefaultState());
				}
			}
		}
	}

	private static void set(ServerWorld world, int x, int y, int z, BlockState state) {
		world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
	}
}
