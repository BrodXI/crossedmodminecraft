package com.branrod.crossednomad.population;

import java.util.UUID;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.registry.StructureBlocks;
import com.branrod.crossednomad.structure.block.LogBenchBlock;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Server interaction path, no client-only pose calls or direct mounting in the tests. */
public final class LogBenchGameTests implements FabricGameTest {
	private static BlockPos setup(TestContext context) {
		BlockPos pos = context.getAbsolutePos(new BlockPos(2, 2, 2));
		for (BlockPos ground : BlockPos.iterate(pos.add(-1,-1,-1), pos.add(1,-1,1))) {
			context.getWorld().setBlockState(ground, Blocks.STONE.getDefaultState());
		}
		context.getWorld().setBlockState(pos, StructureBlocks.LOG_BENCH.getDefaultState());
		return pos;
	}

	/** Fabric's FakePlayer deliberately refuses every startRiding call. Use real server players with in-memory connections. */
	private record Guest(CampLifeGameTests.Guest connection) implements AutoCloseable {
		static Guest join(TestContext context, BlockPos pos) {
			return new Guest(CampLifeGameTests.Guest.join(context.getWorld(), Vec3d.ofBottomCenter(pos.north()), GameMode.SURVIVAL,
					"bench-" + UUID.randomUUID().toString().substring(0, 8)));
		}
		ServerPlayerEntity player() { return connection.player(); }
		@Override public void close() { connection.leave(); }
	}

	private static void use(ServerPlayerEntity player, BlockPos pos) {
		player.interactionManager.interactBlock(player, player.getServerWorld(), player.getMainHandStack(), Hand.MAIN_HAND,
				new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false));
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void emptyHandSeatsOnePlayerAtTheLogAndDismountFreesIt(TestContext context) {
		BlockPos pos = setup(context);
		Entity seat;
		try (Guest a = Guest.join(context, pos); Guest b = Guest.join(context, pos)) {
			ServerPlayerEntity first = a.player(), next = b.player();
			use(first, pos);
			seat = first.getVehicle();
			context.assertTrue(seat != null, "empty-hand use must mount the player");
			context.assertTrue(first.getHorizontalFacing() == Direction.NORTH, "sitter should initially face out over the nearest long edge");
			seat.updatePassengerPosition(first);
			Vec3d hip = first.getPos().add(first.getVehicleAttachmentPos(seat));
			context.assertTrue(hip.distanceTo(Vec3d.ofBottomCenter(pos).add(0, LogBenchBlock.SEAT, 0)) < 0.02,
					"riding anchor must align with the visible top of the log: " + hip);
			context.assertTrue(!seat.getType().isSaveable(), "seat must not survive a world reload");
			use(next, pos);
			context.assertTrue(next.getVehicle() == null && first.getVehicle() == seat, "a second player stole the seat");
			first.setSneaking(true);
			first.tickRiding();
			context.assertTrue(!first.hasVehicle(), "vanilla sneak input did not dismount");
			context.assertTrue(context.getWorld().isSpaceEmpty(first.getBoundingBox().contract(1.0E-5)), "dismount landed in solid blocks");
			use(next, pos);
			context.assertTrue(next.hasVehicle(), "seat was not released after dismount");
			next.stopRiding();
		}
		context.runAtTick(3, () -> {
			context.assertTrue(seat.isRemoved(), "dismount left an orphan seat");
			context.complete();
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void breakingASeatedLogDismountsItsPassenger(TestContext context) {
		BlockPos pos = setup(context);
		try (Guest guest = Guest.join(context, pos)) {
			ServerPlayerEntity player = guest.player();
			use(player, pos);
			Entity seat = player.getVehicle();
			context.assertTrue(seat != null, "player never sat");
			context.getWorld().breakBlock(pos, false);
			context.assertTrue(!player.hasVehicle() && seat.isRemoved(), "breaking the log must clear the ride");
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void sittingDoesNotStealItemOrSneakInteractions(TestContext context) {
		BlockPos pos = setup(context);
		try (Guest guest = Guest.join(context, pos)) {
			ServerPlayerEntity player = guest.player();
			player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.COBBLESTONE));
			use(player, pos);
			context.assertTrue(!player.hasVehicle() && player.getWorld().getBlockState(pos.up()).isOf(Blocks.COBBLESTONE),
					"using a block on a bench must still place it");
			player.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
			use(player, pos);
			context.assertTrue(!player.hasVehicle(), "player was seated inside a solid ceiling");
			player.getWorld().removeBlock(pos.up(), false);
			player.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.TORCH));
			use(player, pos);
			context.assertTrue(!player.hasVehicle(), "empty main hand intercepted an off-hand item");
			player.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
			player.setSneaking(true);
			use(player, pos);
			context.assertTrue(!player.hasVehicle(), "sneaking must opt out of sitting");
			player.setSneaking(false);
			player.getWorld().setBlockState(pos, Blocks.OAK_LOG.getDefaultState());
			use(player, pos);
			context.assertTrue(!player.hasVehicle(), "ordinary world logs must preserve their behavior");
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void residentSeatedOnOneLogDoesNotBlockAdjacentLog(TestContext context) {
		BlockPos pos = setup(context);
		BlockPos adjacent = pos.east();
		context.getWorld().setBlockState(adjacent, StructureBlocks.LOG_BENCH.getDefaultState());
		Crossed resident = ModEntities.PACK_CROSSED.create(context.getWorld());
		Vec3d place = Vec3d.ofBottomCenter(pos).add(0, LogBenchBlock.SEAT, 0);
		resident.setPosition(place);
		context.getWorld().spawnEntity(resident);
		resident.setCampPose(CampActivity.SIT, CampPosture.SEAT);
		try (Guest guest = Guest.join(context, pos)) {
			ServerPlayerEntity player = guest.player();
			use(player, pos);
			context.assertTrue(!player.hasVehicle(), "player took a resident's occupied bench");
			use(player, adjacent);
			context.assertTrue(player.hasVehicle(), "the adjacent unoccupied bench was refused");
			player.stopRiding();
			resident.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE)
	public void rotatedLogFacesTheOtherWayAndChangedHeadroomReleasesPlayer(TestContext context) {
		BlockPos pos = setup(context);
		context.getWorld().setBlockState(pos, StructureBlocks.LOG_BENCH.getDefaultState().with(LogBenchBlock.AXIS, Direction.Axis.Z));
		Guest guest = Guest.join(context, pos.east().south());
		Entity seat;
		try {
			use(guest.player(), pos);
			seat = guest.player().getVehicle();
			context.assertTrue(seat != null && guest.player().getHorizontalFacing() == Direction.EAST,
					"the other log orientation should seat toward the approaching side");
			context.getWorld().setBlockState(pos.up(), Blocks.STONE.getDefaultState());
		} catch (Throwable t) { guest.close(); throw t; }
		context.runAtTick(3, () -> {
			try (guest) {
				context.assertTrue(!guest.player().hasVehicle() && seat.isRemoved(), "a newly blocked seat failed to release its occupant");
				context.assertTrue(context.getWorld().isSpaceEmpty(guest.player().getBoundingBox().contract(1e-5)), "release inside a solid block");
				context.complete();
			}
		});
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "camp_seat_logout")
	public void connectedPlayerLogoutLeavesNoSavedOrOccupiedSeat(TestContext context) {
		BlockPos pos = setup(context);
		var guest = CampLifeGameTests.Guest.join(context.getWorld(), Vec3d.ofBottomCenter(pos.north()), GameMode.SURVIVAL);
		Entity seat;
		try {
			guest.use(pos, ItemStack.EMPTY);
			seat = guest.player().getVehicle();
			context.assertTrue(seat != null, "connected player never mounted");
			context.assertTrue(!guest.player().writeNbt(new NbtCompound()).contains("RootVehicle"), "a transient seat leaked into player data");
		} finally { guest.leave(); }
		context.runAtTick(4, () -> {
			context.assertTrue(seat.isRemoved(), "disconnect left a helper entity");
			try (Guest back = Guest.join(context, pos)) {
				use(back.player(), pos);
				context.assertTrue(back.player().hasVehicle(), "logged-out player still occupies the log");
			}
			context.complete();
		});
	}
}
