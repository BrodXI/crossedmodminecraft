package com.branrod.crossednomad.show;

import java.util.List;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** The arms, the blows and the ways out of the water. */
final class SwimScenes {
	/** Lowest dry cell above the shelves. */
	private static final int SHORE = ShowScene.FLOOR + 11;
	private static final double SURFACE = SHORE - 1.5D;
	private static final double LANE = 7.5D;
	/** The first dry column of the far shelf. */
	private static final int BANK = 26;
	private static final Vec3d BESIDE = new Vec3d(0.9D, 1.5D, 2.9D);
	private static final Vec3d ABOVE = new Vec3d(-0.3D, 1.5D, 2.7D);
	private static final Vec3d BELOW = new Vec3d(-0.4D, -1.1D, 3.0D);
	private static final Vec3d AT_BANK = new Vec3d(BANK, SHORE + 0.1D, LANE);

	private SwimScenes() { }

	static List<ShowScene> all() {
		return List.of(
				new ShowScene("arms", 110, world -> tank(world, Blocks.GRASS_BLOCK.getDefaultState(), 0, 0), cast(ModEntities.NAMED_CREW_CROSSED, 8.5D, Items.AIR, false),
						tick -> new Vec3d(Math.min(30.0D, 13.0D + 0.17D * tick), SURFACE, LANE), true, new Vec3d(0.0D, SHORE - 0.3D, 0.0D), BESIDE),
				new ShowScene("arms-under", 90, world -> tank(world, Blocks.GRASS_BLOCK.getDefaultState(), 0, 0), cast(ModEntities.HUNTER_CROSSED, 8.5D, Items.AIR, false),
						tick -> new Vec3d(Math.min(30.0D, 13.0D + 0.17D * tick), SURFACE, LANE), true, new Vec3d(0.0D, SHORE - 0.7D, 0.0D), new Vec3d(1.6D, -1.1D, 3.0D)),
				attack("attack-bare", ModEntities.HUNTER_CROSSED, Items.AIR, false, ABOVE),
				attack("attack-under", ModEntities.HUNTER_CROSSED, Items.AIR, false, BELOW),
				attack("attack-armed", ModEntities.NAMED_CREW_CROSSED, Items.IRON_AXE, false, ABOVE),
				attack("attack-armed-under", ModEntities.NAMED_CREW_CROSSED, Items.IRON_AXE, false, BELOW),
				attack("attack-brute", ModEntities.NAMED_CREW_CROSSED, Items.AIR, true, ABOVE),
				out("out-low", 0, 0, ModEntities.NAMED_CREW_CROSSED, false, 110),
				out("out-slab", 0, 1, ModEntities.NAMED_CREW_CROSSED, false, 260),
				out("out-high", 1, 0, ModEntities.HUNTER_CROSSED, false, 260),
				out("out-brute", 0, 0, ModEntities.NAMED_CREW_CROSSED, true, 110),
				out("out-paddler", 0, 0, ModEntities.PACK_CROSSED, false, 220),
				new ShowScene("out-slanted", 120, world -> tank(world, Blocks.GRASS_BLOCK.getDefaultState(), 0, 0), cast(ModEntities.HUNTER_CROSSED, 19.5D, Items.AIR, false),
						tick -> new Vec3d(31.5D, SHORE, LANE + 5.0D), false, AT_BANK.add(0.0D, 0.0D, 3.0D), new Vec3d(-1.2D, 1.5D, 3.6D)));
	}

	private static ShowScene attack(String name, EntityType<? extends Crossed> type, net.minecraft.item.Item held, boolean brute, Vec3d camera) {
		Vec3d prey = new Vec3d(18.5D, SURFACE, LANE);
		return new ShowScene(name, 150, world -> {
			tank(world, Blocks.GRASS_BLOCK.getDefaultState(), 0, 0);
			// Somebody to look at in place of the player, who is not drawn.
			ArmorStandEntity stand = new ArmorStandEntity(world, prey.x, prey.y - 0.1D, prey.z);
			NbtCompound marker = new NbtCompound();
			stand.writeCustomDataToNbt(marker);
			marker.putBoolean("Marker", true);
			marker.putBoolean("ShowArms", true);
			marker.putBoolean("NoBasePlate", true);
			stand.readCustomDataFromNbt(marker);
			stand.setNoGravity(true);
			stand.setYaw(90.0F);
			stand.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.PLAYER_HEAD));
			stand.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
			world.spawnEntity(stand);
		}, cast(type, 13.5D, held, brute), tick -> prey, false, new Vec3d(17.6D, SHORE - 0.4D, LANE), camera);
	}

	private static ShowScene out(String name, int higher, int slab, EntityType<? extends Crossed> type, boolean brute, int ticks) {
		return new ShowScene(name, ticks, world -> tank(world, Blocks.GRASS_BLOCK.getDefaultState(), higher, slab), cast(type, type == ModEntities.PACK_CROSSED ? 22.5D : 19.5D, Items.AIR, brute),
				tick -> new Vec3d(32.5D, SHORE + higher + 0.5D * slab, LANE), false, AT_BANK.add(0.0D, 0.5D * higher, 0.0D), new Vec3d(-1.0D, 1.5D, 3.5D));
	}

	/** Four blocks of water over sand between two shelves; the far one may be a block or half of one higher. */
	private static void tank(ServerWorld world, BlockState top, int higher, int slab) {
		for (int x = 0; x < 42; x++) {
			for (int z = -2; z < 18; z++) {
				boolean water = x >= 6 && x < BANK && z >= -1 && z <= 16;
				for (int y = 0; y <= SHORE + 3; y++) {
					BlockState state = Blocks.AIR.getDefaultState();
					int ground = SHORE + (x >= BANK ? higher : 0);
					if (water && y > SHORE - 5 && y < SHORE) { state = Blocks.WATER.getDefaultState(); }
					else if (y < ground && !water) { state = y == ground - 1 ? top : Blocks.DIRT.getDefaultState(); }
					else if (water && y < SHORE) { state = Blocks.SAND.getDefaultState(); }
					else if (y == 0) { state = Blocks.STONE.getDefaultState(); }
					else if (slab > 0 && x >= BANK && y == ground) { state = Blocks.STONE_SLAB.getDefaultState(); }
					world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
				}
			}
		}
	}

	private static java.util.function.BiFunction<ServerWorld, ServerPlayerEntity, MobEntity> cast(EntityType<? extends Crossed> type, double from, net.minecraft.item.Item held, boolean brute) {
		return (world, player) -> {
			Crossed crossed = ShowScene.same(type.create(world));
			boolean ashore = from < 6.0D;
			crossed.refreshPositionAndAngles(from, ashore ? SHORE : SURFACE, LANE, -90.0F, 0.0F);
			if (brute) {
				NbtCompound data = new NbtCompound();
				crossed.writeCustomDataToNbt(data);
				data.putBoolean("Brute", true);
				crossed.readCustomDataFromNbt(data);
			}
			crossed.equipStack(EquipmentSlot.MAINHAND, new ItemStack(held));
			crossed.setPersistent();
			world.spawnEntity(crossed);
			GameTestEntityAccess.clearTargetGoals(crossed);
			crossed.setTarget(player);
			return crossed;
		};
	}
}
