package com.branrod.crossednomad.show;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

import com.branrod.crossednomad.entity.CrewRole;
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
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** Those with crossbows in a crowd around a player who stands still: nobody shoots into the crowd, and all of them end up striking. */
final class CampScenes {
	private static final int TICKS = 420;
	private static final int PLENTY = 1000;
	private static final int MIDDLE = 20;
	private static final int BOTTOM = ShowScene.FLOOR + 10;

	private static final List<Crossed> PEOPLE = new ArrayList<>();
	private static ServerPlayerEntity prey;

	private CampScenes() { }

	static List<ShowScene> all() {
		return List.of(scene("crossbows-level", x -> BOTTOM), scene("crossbows-slope", x -> BOTTOM + Math.max(0, Math.min(12, (x - 8) / 2))));
	}

	/** @param ground the lowest free cell of each column */
	private static ShowScene scene(String name, IntUnaryOperator ground) {
		Vec3d spot = new Vec3d(MIDDLE + 0.5D, ground.applyAsInt(MIDDLE), MIDDLE + 0.5D);
		return new ShowScene(name, TICKS, world -> stage(world, ground, spot), (world, player) -> cast(world, player, ground), tick -> {
			watch(name, tick);
			return spot;
		}, false, spot.add(0.0D, 0.8D, 0.0D), new Vec3d(-1.5D, 7.0D, 13.0D));
	}

	private static void stage(ServerWorld world, IntUnaryOperator ground, Vec3d spot) {
		for (int x = 0; x <= 2 * MIDDLE; x++) {
			int top = ground.applyAsInt(x);
			for (int z = 0; z <= 2 * MIDDLE; z++) {
				for (int y = 0; y <= BOTTOM + 18; y++) {
					BlockState state = y < top - 1 ? Blocks.DIRT.getDefaultState() : y == top - 1 ? Blocks.GRASS_BLOCK.getDefaultState() : Blocks.AIR.getDefaultState();
					world.setBlockState(new BlockPos(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
				}
			}
		}
		// Somebody to look at in place of the player, who is not drawn.
		ArmorStandEntity stand = new ArmorStandEntity(world, spot.x, spot.y, spot.z);
		NbtCompound marker = new NbtCompound();
		stand.writeCustomDataToNbt(marker);
		marker.putBoolean("Marker", true);
		marker.putBoolean("ShowArms", true);
		marker.putBoolean("NoBasePlate", true);
		stand.readCustomDataFromNbt(marker);
		stand.setNoGravity(true);
		stand.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.PLAYER_HEAD));
		stand.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
		world.spawnEntity(stand);
	}

	/** Four with crossbows, five with blades: on the slope half of them come from below and half from above. */
	private static MobEntity cast(ServerWorld world, ServerPlayerEntity player, IntUnaryOperator ground) {
		PEOPLE.clear();
		prey = player;
		Crossed first = person(world, ModEntities.HUNTER_CROSSED, MIDDLE - 10, MIDDLE - 2, Items.CROSSBOW, ground);
		person(world, ModEntities.NAMED_CREW_CROSSED, MIDDLE - 10, MIDDLE + 2, Items.CROSSBOW, ground);
		person(world, ModEntities.HUNTER_CROSSED, MIDDLE + 10, MIDDLE - 2, Items.CROSSBOW, ground);
		person(world, ModEntities.NAMED_CREW_CROSSED, MIDDLE + 10, MIDDLE + 2, Items.CROSSBOW, ground);
		person(world, ModEntities.PACK_CROSSED, MIDDLE - 5, MIDDLE - 1, Items.IRON_AXE, ground);
		person(world, ModEntities.PACK_CROSSED, MIDDLE - 5, MIDDLE + 1, Items.IRON_AXE, ground);
		person(world, ModEntities.PACK_CROSSED, MIDDLE + 5, MIDDLE - 1, Items.IRON_AXE, ground);
		person(world, ModEntities.PACK_CROSSED, MIDDLE + 5, MIDDLE + 1, Items.IRON_AXE, ground);
		person(world, ModEntities.PACK_CROSSED, MIDDLE, MIDDLE - 5, Items.IRON_AXE, ground);
		return first;
	}

	private static Crossed person(ServerWorld world, EntityType<? extends Crossed> type, int x, int z, Item weapon, IntUnaryOperator ground) {
		Crossed person = type.create(world);
		person.refreshPositionAndAngles(x + 0.5D, ground.applyAsInt(x), z + 0.5D, x < MIDDLE ? -90.0F : 90.0F, 0.0F);
		world.spawnEntity(person);
		GameTestEntityAccess.clearTargetGoals(person);
		person.setPersistent();
		// Whoever takes on that role gets a weapon of their own with it, so it comes first.
		if (weapon == Items.CROSSBOW && type == ModEntities.NAMED_CREW_CROSSED) { person.assignCrewRole(UUID.randomUUID(), null, CrewRole.RANGED); }
		person.equipStack(EquipmentSlot.MAINHAND, new ItemStack(weapon));
		if (weapon == Items.CROSSBOW) { person.setRangedShotsRemaining(PLENTY); }
		person.setTarget(prey);
		PEOPLE.add(person);
		return person;
	}

	/** All of them stay after the player and alive; what those with crossbows do goes to the log. */
	private static void watch(String name, int tick) {
		if (tick < 1) { return; }
		for (int i = 0; i < PEOPLE.size(); i++) {
			Crossed person = PEOPLE.get(i);
			person.setHealth(person.getMaxHealth());
			if (person.getTarget() != prey) { person.setTarget(prey); }
			if (i < 4 && (tick % 20 == 0 || person.handSwinging && person.handSwingTicks == 1)) {
				System.out.println(String.format(Locale.ROOT, "CAMPSHOW %s tick=%d crossbow=%d away=%.1f above=%.1f shots=%d swinging=%b", name, tick, i, person.distanceTo(prey),
						person.getY() - prey.getY(), PLENTY - person.getRangedShotsRemaining(), person.handSwinging));
			}
		}
	}
}
