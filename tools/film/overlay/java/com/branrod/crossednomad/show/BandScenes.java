package com.branrod.crossednomad.show;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.CrossedTierGroups;
import com.branrod.crossednomad.population.CampShow;
import com.branrod.crossednomad.registry.ModEntities;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** A group attack, a yell, lava between them and the player, and lava in a camp. An armour stand shows where the player is. */
final class BandScenes {
	private static final int Y = -60;
	private static final List<Crossed> BAND = new ArrayList<>();
	private static ArmorStandEntity stand;
	private static boolean poured;
	private static final int YELL = 100, LAVA = 200, CAMP = 60;

	private BandScenes() { }

	static List<ShowScene> all() {
		return List.of(
				new ShowScene("attack", 420, world -> { }, (world, player) -> {
					ready(world, player);
					for (int i = 0; i < 6; i++) { add(world, -10.5D - i * 3.5D, 0.5D + i % 3 * 2 - 2); }
					CrossedTierGroups.assignOrganizedGroup(BAND);
					BAND.forEach(one -> one.setTarget(player));
					return BAND.getFirst();
				}, tick -> new Vec3d(0.5D, Y, 0.5D), false, new Vec3d(-5.0D, Y, 0.5D), new Vec3d(0.0D, 13.0D, 15.0D), false, (world, player, body, tick) -> { follow(player); strike(player); }),
				new ShowScene("yell", 420, world -> {
					// Between the rest and the player stands a wall, and along the other one the player gets away.
					wall(world, YELL - 13, -8, YELL - 13, 6);
					wall(world, YELL + 1, 2, YELL + 24, 2);
				}, (world, player) -> {
					ready(world, player);
					tier = ModEntities.SCATTERED_CROSSED;
					add(world, YELL - 17.5D, -2.5D);
					add(world, YELL - 9.5D, -6.5D);
					add(world, YELL - 18.5D, 0.5D);
					add(world, YELL - 20.5D, -1.5D);
					add(world, YELL - 20.5D, 2.5D);
					add(world, YELL - 18.5D, 3.5D);
					tier = ModEntities.PACK_CROSSED;
					CrossedTierGroups.assignOrganizedGroup(BAND);
					return BAND.getFirst();
				}, BandScenes::yellPath, false, new Vec3d(YELL - 5.0D, Y, 1.0D), new Vec3d(0.0D, 19.0D, 15.0D), false, (world, player, body, tick) -> {
					follow(player);
					if (tick == 40) { BAND.get(1).setTarget(player); }
				}),
				new ShowScene("lava", 420, world -> {
					for (int x = LAVA - 13; x <= LAVA - 9; x++) { for (int z = 5; z <= 8; z++) { set(world, x, Y - 1, z, Blocks.WATER.getDefaultState()); set(world, x, Y - 2, z, Blocks.WATER.getDefaultState()); } }
				}, (world, player) -> {
					ready(world, player);
					poured = false;
					for (int i = 0; i < 6; i++) { add(world, LAVA - 12.5D - i, 0.5D + i % 3 * 2 - 2); }
					CrossedTierGroups.assignOrganizedGroup(BAND);
					BAND.forEach(one -> one.setTarget(player));
					return BAND.getFirst();
				}, tick -> new Vec3d(LAVA + 0.5D, Y, 0.5D), false, new Vec3d(LAVA - 6.0D, Y, 2.0D), new Vec3d(0.0D, 13.0D, 14.0D), false, (world, player, body, tick) -> {
					follow(player);
					if (!poured && BAND.stream().filter(one -> one.squaredDistanceTo(player) < 8.0D * 8.0D).count() >= 2) {
						poured = true;
						ShowScene.mark("lava", tick);
						// Right where the first two stand.
						BAND.stream().sorted(Comparator.comparingDouble(player::squaredDistanceTo)).limit(2).map(Crossed::getBlockPos).toList()
								.forEach(pos -> set(world, pos.getX(), Y, pos.getZ(), Blocks.LAVA.getDefaultState()));
					}
				}),
				new ShowScene("camp", 900, world -> { }, (world, player) -> {
					player.changeGameMode(GameMode.SPECTATOR);
					BAND.clear();
					BAND.addAll(CampShow.start(world, new BlockPos(CAMP, Y, 0)));
					return BAND.getFirst();
				}, tick -> new Vec3d(CAMP + 20.5D, Y + 14.0D, 0.5D), false, new Vec3d(CAMP, Y, 0.5D), new Vec3d(0.0D, 15.0D, 17.0D), false, (world, player, body, tick) -> {
					if (tick == 120) { CampShow.pour(world); ShowScene.mark("lava", tick); }
				}));
	}

	/** Stands there until the yell, then runs round the end of the wall and off behind it at a sprint. */
	private static Vec3d yellPath(int tick) {
		double way = Math.max(0, tick - 48) * 0.28D;
		if (way < 6.0D) { return new Vec3d(YELL - 0.5D, Y, -1.5D + way); }
		return new Vec3d(Math.min(YELL + 25.0D, YELL - 0.5D + way - 6.0D), Y, 4.5D);
	}

	private static EntityType<? extends Crossed> tier = ModEntities.PACK_CROSSED;

	private static void ready(ServerWorld world, ServerPlayerEntity player) {
		player.changeGameMode(GameMode.SURVIVAL);
		player.setInvulnerable(true);
		player.equipStack(EquipmentSlot.MAINHAND, Items.IRON_SWORD.getDefaultStack());
		BAND.clear();
		stand = EntityType.ARMOR_STAND.create(world);
		NbtCompound nbt = new NbtCompound();
		nbt.putBoolean("Marker", true);
		nbt.putBoolean("ShowArms", true);
		nbt.putBoolean("NoBasePlate", true);
		stand.readNbt(nbt);
		stand.setInvulnerable(true);
		stand.equipStack(EquipmentSlot.HEAD, Items.IRON_HELMET.getDefaultStack());
		stand.equipStack(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE.getDefaultStack());
		stand.equipStack(EquipmentSlot.LEGS, Items.IRON_LEGGINGS.getDefaultStack());
		stand.equipStack(EquipmentSlot.FEET, Items.IRON_BOOTS.getDefaultStack());
		stand.equipStack(EquipmentSlot.MAINHAND, Items.IRON_SWORD.getDefaultStack());
		stand.refreshPositionAndAngles(player.getX(), player.getY(), player.getZ(), 90.0F, 0.0F);
		world.spawnEntity(stand);
	}

	private static void follow(ServerPlayerEntity player) { stand.setPosition(player.getX(), player.getY(), player.getZ()); }

	/** Whoever is in reach gets the sword, whenever it is ready. */
	private static void strike(ServerPlayerEntity player) {
		BAND.stream().filter(one -> one.isAlive() && one.squaredDistanceTo(player) < 9.0D).min(Comparator.comparingDouble(player::squaredDistanceTo)).ifPresent(one -> {
			stand.setYaw((float) Math.toDegrees(Math.atan2(-(one.getX() - player.getX()), one.getZ() - player.getZ())));
			if (player.getAttackCooldownProgress(0.0F) >= 1.0F) {
				player.attack(one);
				player.resetLastAttackedTicks();
			}
		});
	}

	private static void add(ServerWorld world, double x, double z) {
		Crossed one = (Crossed) tier.create(world);
		ShowScene.same(one);
		one.initialize(world, world.getLocalDifficulty(BlockPos.ofFloored(x, Y, z)), net.minecraft.entity.SpawnReason.EVENT, null);
		one.refreshPositionAndAngles(x, Y, z, -90.0F, 0.0F);
		one.setPersistent();
		world.spawnEntity(one);
		BAND.add(one);
	}

	private static void wall(ServerWorld world, int x1, int z1, int x2, int z2) {
		for (int x = x1; x <= x2; x++) { for (int z = z1; z <= z2; z++) { for (int y = 0; y < 3; y++) { set(world, x, Y + y, z, Blocks.STONE_BRICKS.getDefaultState()); } } }
	}

	private static void set(ServerWorld world, int x, int y, int z, BlockState state) { world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_ALL); }
}
