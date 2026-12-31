package com.branrod.crossednomad.show;

import java.util.List;
import java.util.SplittableRandom;

import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.RoadShow;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Bands without a camp from above: on the way, over a river, on a break, on a hunt. The camera hangs on an unseen bat in their middle. */
final class RoadScenes {
	/** Four layers of earth on top of the flat world, so that the river can be deep enough to swim in. */
	private static final int GROUND = -56;
	private static final int RIVER = 62;
	private static boolean built;

	private RoadScenes() { }

	static List<ShowScene> all() {
		return List.of(
				scene("led-river", 800, CrossedArchetype.HUNTER, 13, 30, 20, false),
				scene("road-scattered", 900, CrossedArchetype.SCATTERED, 6, 8, 20, false),
				scene("road-pack-river", 900, CrossedArchetype.PACK, 11, 36, 20, false),
				scene("road-break", 1500, CrossedArchetype.PACK, 6, 100, 1000, false),
				scene("road-search", 700, CrossedArchetype.PACK, 6, 122, -20, false),
				scene("road-hunt", 700, CrossedArchetype.PACK, 5, 100, 1000, true));
	}

	private static ShowScene scene(String name, int ticks, CrossedArchetype tier, int people, int x, int leaves, boolean hungry) {
		return new ShowScene(name, ticks, RoadScenes::land, (world, player) -> {
			player.changeGameMode(GameMode.SPECTATOR);
			RoadShow.start(world, tier, people, new BlockPos(x, GROUND, 0), hungry);
			if (hungry) {
				for (int i = 0; i < 5; i++) {
					CowEntity cow = EntityType.COW.create(world);
					cow.refreshPositionAndAngles(x + 24.5D + i % 2 * 3, GROUND, -5.5D + 2 * i, 0.0F, 0.0F);
					world.spawnEntity(cow);
				}
			}
			BatEntity bat = EntityType.BAT.create(world);
			bat.setAiDisabled(true);
			bat.setNoGravity(true);
			bat.setInvisible(true);
			bat.setSilent(true);
			bat.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.GENERIC_SCALE).setBaseValue(0.0625D);
			Vec3d middle = RoadShow.middle();
			bat.refreshPositionAndAngles(middle.x, middle.y, middle.z, 0.0F, 0.0F);
			world.spawnEntity(bat);
			return (MobEntity) bat;
		}, tick -> RoadShow.middle().add(0.0D, 13.0D, 14.0D), true, new Vec3d(0.0D, -1.0D, 0.0D), new Vec3d(-3.0D, 13.0D, 15.0D), false, (world, player, body, tick) -> {
			if (leaves < 0 && tick == 20) { RoadShow.go(126.0D, 0.0D); }
			if (tick == leaves) { RoadShow.go(170.0D, 0.0D); }
			for (BatEntity bat : world.getEntitiesByType(EntityType.BAT, one -> true)) {
				Vec3d middle = RoadShow.middle();
				Vec3d at = bat.getPos().lerp(new Vec3d(middle.x, GROUND, middle.z), 0.06D);
				bat.setPosition(at.x, at.y, at.z);
			}
		});
	}

	private static void land(ServerWorld world) {
		if (built) { return; }
		built = true;
		SplittableRandom dice = new SplittableRandom(41L);
		for (int x = -20; x < 190; x++) {
			for (int z = -36; z <= 36; z++) {
				int bend = (int) Math.round(3.0D * Math.sin(z / 9.0D));
				boolean river = x >= RIVER + bend && x < RIVER + 13 + bend;
				boolean bank = !river && x >= RIVER - 2 + bend && x < RIVER + 15 + bend;
				for (int y = GROUND - 4; y < GROUND; y++) {
					set(world, x, y, z, (river && y > GROUND - 4 ? Blocks.WATER : bank ? Blocks.SAND : y == GROUND - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).getDefaultState());
				}
				if (river || bank) { continue; }
				int roll = dice.nextInt(900);
				if (roll < 3 && Math.abs(z) > 2) { tree(world, x, z, 5 + dice.nextInt(2)); }
				else if (roll < 5) { trunk(world, x, z, dice.nextBoolean()); }
				else if (roll < 200 && world.getBlockState(new BlockPos(x, GROUND, z)).isAir()) { set(world, x, GROUND, z, Blocks.SHORT_GRASS.getDefaultState()); }
			}
		}
		trunk(world, 101, 4, true);
		trunk(world, 97, -5, false);
	}

	private static void trunk(ServerWorld world, int x, int z, boolean east) {
		for (int i = 0; i < 3; i++) {
			set(world, east ? x + i : x, GROUND, east ? z : z + i, Blocks.OAK_LOG.getDefaultState().with(PillarBlock.AXIS, east ? Direction.Axis.X : Direction.Axis.Z));
		}
	}

	private static void tree(ServerWorld world, int x, int z, int height) {
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				for (int y = height - 2; y <= height + 1; y++) {
					int wide = y >= height ? 1 : 2;
					if (Math.abs(dx) > wide || Math.abs(dz) > wide || Math.abs(dx) == wide && Math.abs(dz) == wide) { continue; }
					set(world, x + dx, GROUND + y, z + dz, Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true));
				}
			}
		}
		for (int y = 0; y < height; y++) { set(world, x, GROUND + y, z, Blocks.OAK_LOG.getDefaultState()); }
	}

	private static void set(ServerWorld world, int x, int y, int z, BlockState state) {
		world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
	}
}
