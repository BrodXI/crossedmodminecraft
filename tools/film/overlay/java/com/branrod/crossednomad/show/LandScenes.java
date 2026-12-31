package com.branrod.crossednomad.show;

import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.CrewSkill;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Hits, bends, low walls, signs, a window and a fit of laughter. The player looks east all the time. */
final class LandScenes {
	private static final int GROUND = ShowScene.FLOOR + 11;
	private static final double LANE = 7.5D;
	private static final Vec3d AWAY = new Vec3d(38.5D, GROUND, 15.5D);

	private LandScenes() { }

	static List<ShowScene> all() {
		return List.of(
				new ShowScene("land-hits", 170, LandScenes::field, LandScenes::victim, tick -> AWAY, true, new Vec3d(0.0D, GROUND + 1.4D, 0.0D), new Vec3d(-2.1D, 0.6D, 3.6D), false, LandScenes::hits),
				new ShowScene("land-attack", 200, LandScenes::field, alone(ModEntities.HUNTER_CROSSED, 11.0D, LANE), tick -> new Vec3d(14.5D, GROUND, LANE), true, new Vec3d(0.0D, GROUND + 1.1D, 0.0D), new Vec3d(-0.6D, 0.7D, 3.8D), true, ShowScene.NOTHING),
				new ShowScene("land-bends", 200, LandScenes::field, alone(ModEntities.HUNTER_CROSSED, 12.5D, 2.5D), tick -> square(4.5D + 0.235D * tick), true,
						new Vec3d(0.0D, GROUND + 0.9D, 0.0D), new Vec3d(-1.0D, 2.6D, 3.6D), true, ShowScene.NOTHING),
				new ShowScene("land-vault", 130, LandScenes::walls, alone(ModEntities.HUNTER_CROSSED, 6.5D, LANE), tick -> new Vec3d(Math.min(39.0D, 11.0D + 0.24D * tick), GROUND, LANE), true,
						new Vec3d(0.0D, GROUND + 1.3D, 0.0D), new Vec3d(0.8D, 0.8D, 4.6D), true, ShowScene.NOTHING),
				new ShowScene("land-point", 70, LandScenes::field, LandScenes::pair, tick -> new Vec3d(19.5D, GROUND, 3.5D), false, new Vec3d(9.5D, GROUND + 1.0D, LANE), new Vec3d(3.2D, 0.9D, 3.0D), false,
						(world, player, mob, tick) -> { if (tick >= 20) { mob.setTarget(player); } }),
				new ShowScene("land-orders", 200, LandScenes::field, LandScenes::crew, tick -> new Vec3d(26.5D, GROUND, LANE), true, new Vec3d(0.0D, GROUND + 1.0D, 0.0D), new Vec3d(2.0D, 2.4D, 4.6D), true, ShowScene.NOTHING),
				new ShowScene("land-window", 230, LandScenes::house, alone(ModEntities.HUNTER_CROSSED, 5.5D, LANE), tick -> new Vec3d(14.5D, GROUND, LANE), false,
						new Vec3d(9.7D, GROUND + 1.2D, LANE), new Vec3d(-2.2D, 0.8D, 2.6D), false,
						(world, player, mob, tick) -> { if (tick == 25) { mob.startLastKnownTargetSearch(new BlockPos(8, GROUND, 7)); } }),
				// From inside. The player stands in the corner beside the window, where nobody at it can see them.
				new ShowScene("land-window-inside", 200, LandScenes::house, alone(ModEntities.HUNTER_CROSSED, 5.5D, LANE), tick -> new Vec3d(11.4D, GROUND, 10.5D), false,
						new Vec3d(9.6D, GROUND + 1.5D, LANE), new Vec3d(3.0D, 0.15D, -0.9D), false,
						(world, player, mob, tick) -> { if (tick == 25) { mob.startLastKnownTargetSearch(new BlockPos(8, GROUND, 7)); } }),
				new ShowScene("land-laugh", 120, LandScenes::field, LandScenes::pair, tick -> AWAY, false, new Vec3d(9.5D, GROUND + 1.0D, LANE), new Vec3d(3.0D, 0.6D, 2.4D), false,
						(world, player, mob, tick) -> { if (tick == 20) { laugh(mob); } }));
	}

	/** From a head to a leg, and once in the back. The player stands two blocks to the west of them and hits what they look at. */
	private static void hits(ServerWorld world, ServerPlayerEntity player, Crossed mob, int tick) {
		int round = tick / 35;
		float facing = round == 2 ? -90.0F : 90.0F;
		mob.setYaw(facing);
		mob.setBodyYaw(facing);
		mob.setHeadYaw(facing);
		double up = new double[] {0.12D, -0.35D, -0.35D, -1.35D, -0.75D}[Math.min(round, 4)];
		player.networkHandler.requestTeleport(mob.getX() - 2.0D, mob.getY() + up, mob.getZ() + (round == 1 ? 0.22D : 0.0D), -90.0F, 0.0F);
		if (tick % 35 == 20 && round < 5) {
			mob.damage(world.getDamageSources().playerAttack(player), round == 4 ? 9.0F : 3.0F);
		}
		mob.setTarget(null);
	}

	private static void laugh(Crossed mob) {
		try {
			var language = Crossed.class.getDeclaredMethod("getBodyLanguage");
			language.setAccessible(true);
			var laugh = language.getReturnType().getDeclaredMethod("laugh");
			laugh.setAccessible(true);
			laugh.invoke(language.invoke(mob));
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}

	/** Round a square with sharp corners. */
	private static Vec3d square(double way) {
		double side = 10.0D, at = way % (4.0D * side);
		double x = at < side ? at : at < 2.0D * side ? side : at < 3.0D * side ? 3.0D * side - at : 0.0D;
		double z = at < side ? 0.0D : at < 2.0D * side ? at - side : at < 3.0D * side ? side : 4.0D * side - at;
		return new Vec3d(12.5D + x, GROUND, 2.5D + z);
	}

	private static BiFunction<ServerWorld, ServerPlayerEntity, MobEntity> alone(EntityType<? extends Crossed> type, double x, double z) {
		return (world, player) -> put(world, type, x, z);
	}

	private static MobEntity victim(ServerWorld world, ServerPlayerEntity player) {
		Crossed mob = put(world, ModEntities.HUNTER_CROSSED, 12.5D, LANE);
		GameTestEntityAccess.replaceGoals(mob, 10, new LookAroundGoal(mob));
		return mob;
	}

	private static MobEntity pair(ServerWorld world, ServerPlayerEntity player) {
		Crossed second = put(world, ModEntities.HUNTER_CROSSED, 8.5D, LANE + 1.6D);
		Crossed first = put(world, ModEntities.HUNTER_CROSSED, 9.5D, LANE);
		for (Crossed mob : List.of(first, second)) { GameTestEntityAccess.replaceGoals(mob, 10, new LookAroundGoal(mob)); }
		return first;
	}

	private static MobEntity crew(ServerWorld world, ServerPlayerEntity player) {
		UUID crew = UUID.randomUUID();
		NamedCrewCrossedEntity leader = put(world, ModEntities.NAMED_CREW_CROSSED, 11.5D, LANE);
		leader.makeCrewLeader(crew);
		for (int index = 0; index < 3; index++) {
			NamedCrewCrossedEntity member = put(world, ModEntities.NAMED_CREW_CROSSED, 10.0D, LANE - 2.0D + 2.0D * index);
			member.assignCrewRole(crew, leader.getUuid(), CrewRole.NORMAL);
			member.setCrewSkills(CrewSkill.REGULAR, CrewSkill.REGULAR);
			member.setTarget(player);
		}
		return leader;
	}

	private static <T extends Crossed> T put(ServerWorld world, EntityType<T> type, double x, double z) {
		T mob = ShowScene.same(type.create(world));
		mob.refreshPositionAndAngles(x, GROUND, z, -90.0F, 0.0F);
		mob.setBodyYaw(-90.0F);
		mob.setHeadYaw(-90.0F);
		mob.setPersistent();
		world.spawnEntity(mob);
		GameTestEntityAccess.clearTargetGoals(mob);
		return mob;
	}

	private static void field(ServerWorld world) {
		for (int x = 0; x < 42; x++) {
			for (int z = -2; z < 18; z++) {
				for (int y = 0; y < GROUND + 5; y++) {
					set(world, x, y, z, (y < GROUND - 1 ? Blocks.DIRT : y < GROUND ? Blocks.GRASS_BLOCK : Blocks.AIR).getDefaultState());
				}
			}
		}
	}

	private static void walls(ServerWorld world) {
		field(world);
		for (int z = -2; z < 18; z++) {
			set(world, 14, GROUND, z, Blocks.STONE_BRICKS.getDefaultState());
			set(world, 28, GROUND, z, Blocks.COBBLESTONE.getDefaultState());
		}
		for (int z = -2; z < 18; z++) {
			set(world, 21, GROUND, z, Blocks.IRON_BARS.getDefaultState().with(net.minecraft.block.PaneBlock.NORTH, true).with(net.minecraft.block.PaneBlock.SOUTH, true));
		}
	}

	private static void house(ServerWorld world) {
		field(world);
		for (int x = 10; x <= 17; x++) {
			for (int z = 4; z <= 11; z++) {
				for (int y = 0; y < 4; y++) {
					boolean wall = x == 10 || x == 17 || z == 4 || z == 11;
					if (y == 3 || wall) { set(world, x, GROUND + y, z, (x == 10 && z == MathHelper.floor(LANE) && y == 1 ? Blocks.GLASS : Blocks.SPRUCE_PLANKS).getDefaultState()); }
				}
			}
		}
		set(world, 15, GROUND, 9, Blocks.LANTERN.getDefaultState());
	}

	private static void set(ServerWorld world, int x, int y, int z, BlockState state) {
		world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
	}
}
