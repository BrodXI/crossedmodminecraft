package com.branrod.crossednomad.show;

import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.RoadShow;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.BatEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Two in a boat after a player, close up from several sides. Next to them a player (the game's own Steve) rows with the same strokes, to compare. */
final class RowingScenes {
	private static final int TOP = -56;
	private static final double WATER = TOP - 0.55D;
	/** Straight on until then, then hard round to the side, and at last right beside the one they are after. */
	private static final int TURN = 130, STOP = 230;
	private static boolean built;
	private static BoatEntity boat, reference;
	private static final Vec3d[] trail = new Vec3d[8];

	private RowingScenes() { }

	static List<ShowScene> all() {
		return List.of(scene("row-side", 130, new Vec3d(0.3D, 0.9D, -4.2D)), scene("row-front", 130, new Vec3d(3.6D, 1.5D, 1.6D)), scene("row-behind", 130, new Vec3d(-3.4D, 2.6D, 1.6D)),
				scene("row-above", 130, new Vec3d(0.6D, 4.4D, -0.8D)), scene("row-turn", 330, new Vec3d(2.8D, 2.4D, -3.4D)));
	}

	private static ShowScene scene(String name, int ticks, Vec3d camera) {
		return new ShowScene(name, ticks, RowingScenes::lake, (world, player) -> {
			player.changeGameMode(GameMode.SURVIVAL);
			player.setInvulnerable(true);
			// Another place gives them other names: whoever was in an earlier scene is not let in again.
			RoadShow.start(world, CrossedArchetype.PACK, 2, new BlockPos(-20, TOP, (int) (camera.x * 10.0D)), false);
			boat = boat(world, 0.0D);
			for (Crossed body : RoadShow.bodies()) {
				body.refreshPositionAndAngles(0.0D, TOP, 0.0D, -90.0F, 0.0F);
				body.startRiding(boat, true);
			}
			reference = boat(world, 2.6D);
			steve(world).startRiding(reference, true);
			BatEntity bat = EntityType.BAT.create(world);
			bat.setAiDisabled(true);
			bat.setNoGravity(true);
			bat.setInvisible(true);
			bat.setSilent(true);
			bat.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.GENERIC_SCALE).setBaseValue(0.0625D);
			bat.refreshPositionAndAngles(0.0D, WATER, 0.0D, 0.0F, 0.0F);
			world.spawnEntity(bat);
			return (MobEntity) bat;
		}, RowingScenes::prey, true, new Vec3d(0.0D, -0.9D, 0.0D), camera, false, (world, player, body, tick) -> {
			if (tick == 2) { RoadShow.hunt(player); }
			reference.refreshPositionAndAngles(boat.getX(), boat.getY(), boat.getZ() + 2.6D, boat.getYaw(), 0.0F);
			reference.setPaddleMovings(boat.isPaddleMoving(0), boat.isPaddleMoving(1));
			for (BatEntity bat : world.getEntitiesByType(EntityType.BAT, one -> true)) {
				// The client draws a boat seven ticks later than a bat.
				trail[tick % trail.length] = boat.getPos();
				Vec3d at = trail[(tick + 1) % trail.length];
				if (at == null || tick < trail.length) { at = boat.getPos(); }
				bat.setPosition(at.x, at.y, at.z);
			}
		});
	}

	private static Vec3d prey(int tick) {
		if (boat == null) { return new Vec3d(12.0D, TOP - 0.7D, 0.0D); }
		Vec3d ahead = tick < TURN ? new Vec3d(12.0D, 0.0D, 0.0D) : tick < STOP ? new Vec3d(3.0D, 0.0D, -14.0D) : new Vec3d(1.2D, 0.0D, -1.6D);
		return new Vec3d(boat.getX() + ahead.x, TOP - 0.7D, boat.getZ() + ahead.z);
	}

	private static BoatEntity boat(ServerWorld world, double z) {
		BoatEntity made = new BoatEntity(world, 0.0D, WATER, z);
		made.setYaw(-90.0F);
		world.spawnEntity(made);
		return made;
	}

	private static ServerPlayerEntity steve(ServerWorld world) {
		ConnectedClientData data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "Rower"), false);
		ServerPlayerEntity player = new ServerPlayerEntity(world.getServer(), world, data.gameProfile(), data.syncedOptions());
		ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
		new EmbeddedChannel(connection);
		world.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
		player.changeGameMode(GameMode.CREATIVE);
		player.refreshPositionAndAngles(0.0D, TOP, 2.6D, -90.0F, 0.0F);
		return player;
	}

	private static void lake(ServerWorld world) {
		if (built) { return; }
		built = true;
		for (int x = -30; x < 150; x++) {
			for (int z = -70; z <= 24; z++) {
				boolean lake = x > -8 && x < 146 && z > -66 && z < 20;
				for (int y = TOP - 4; y < TOP; y++) {
					BlockState state = (lake && y > TOP - 4 ? Blocks.WATER : Blocks.SAND).getDefaultState();
					world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
				}
			}
		}
	}
}
