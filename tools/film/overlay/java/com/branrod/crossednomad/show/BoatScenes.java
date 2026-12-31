package com.branrod.crossednomad.show;

import java.util.List;

import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.RoadShow;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** A band at a lake: on their way, and after a player who swims away. An armour stand shows where the player is. */
final class BoatScenes {
	private static final int GROUND = -56, WEST = 24, EAST = 104;
	private static boolean built;
	private static ArmorStandEntity stand;

	private BoatScenes() { }

	static List<ShowScene> all() { return List.of(scene("boat-chase", 700, 4, 14, 0, true), scene("boat-lake", 800, 7, 5, 0, false)); }

	private static ShowScene scene(String name, int ticks, int people, int x, int z, boolean chase) {
		return new ShowScene(name, ticks, BoatScenes::land, (world, player) -> {
			player.changeGameMode(chase ? GameMode.SURVIVAL : GameMode.SPECTATOR);
			player.setInvulnerable(true);
			RoadShow.start(world, CrossedArchetype.PACK, people, new BlockPos(x, GROUND, z), false);
			RoadShow.giveBoats(people);
			BatEntity bat = EntityType.BAT.create(world);
			bat.setAiDisabled(true);
			bat.setNoGravity(true);
			bat.setInvisible(true);
			bat.setSilent(true);
			bat.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.GENERIC_SCALE).setBaseValue(0.0625D);
			bat.refreshPositionAndAngles(x, GROUND, z, 0.0F, 0.0F);
			world.spawnEntity(bat);
			if (chase) {
				stand = EntityType.ARMOR_STAND.create(world);
				stand.setNoGravity(true);
				stand.setInvulnerable(true);
				world.spawnEntity(stand);
			}
			return (MobEntity) bat;
		}, tick -> chase ? new Vec3d(Math.min(EAST - 8.0D, WEST + 12.0D + tick * 0.11D), GROUND - 0.7D, z) : RoadShow.middle().add(0.0D, 13.0D, 14.0D),
				true, new Vec3d(0.0D, -1.0D, 0.0D), new Vec3d(-4.0D, 13.0D, 15.0D), false, (world, player, body, tick) -> {
			if (chase) { stand.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), -90.0F, 0.0F); }
			if (chase && tick == 5) { RoadShow.hunt(player); }
			if (!chase && tick == 20) { RoadShow.go(EAST + 50.0D, z); }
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
		int from = -32;
		for (int x = -16; x < EAST + 60; x++) {
			for (int z = from; z <= from + 64; z++) {
				int bend = (int) Math.round(2.0D * Math.sin(z / 7.0D));
				boolean lake = x >= WEST + bend && x < EAST + bend && z > from && z < from + 64;
				boolean bank = !lake && x >= WEST - 2 + bend && x < EAST + 2 + bend;
				for (int y = GROUND - 4; y < GROUND; y++) {
					BlockState state = (lake && y > GROUND - 4 ? Blocks.WATER : bank ? Blocks.SAND : y == GROUND - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).getDefaultState();
					world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
				}
			}
		}
	}
}
