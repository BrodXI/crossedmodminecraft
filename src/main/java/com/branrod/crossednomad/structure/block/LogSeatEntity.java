package com.branrod.crossednomad.structure.block;

import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.PopulationDirector;
import com.branrod.crossednomad.registry.ModEntities;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Dismounting;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** A transient, invisible riding point. The log is the furniture; this exists only while somebody sits there. */
public final class LogSeatEntity extends Entity {
	public LogSeatEntity(EntityType<? extends LogSeatEntity> type, World world) {
		super(type, world);
		this.noClip = true;
		setNoGravity(true);
		setInvisible(true);
		setInvulnerable(true);
	}

	/** One server interaction thread, so checking, spawning and mounting are atomic with respect to other uses. */
	static boolean sit(ServerWorld world, BlockPos pos, PlayerEntity player) {
		Vec3d top = Vec3d.ofBottomCenter(pos).add(0, LogBenchBlock.SEAT, 0);
		if (player.hasVehicle() || player.isSleeping() || occupied(world, pos)
				|| PopulationDirector.reservedLogBench(world, pos)
				|| !world.getEntitiesByClass(Crossed.class, new Box(pos), crossed -> crossed.isAlive()
						&& crossed.getCampPosture() == CampPosture.SEAT && pos.equals(crossed.getBlockPos())).isEmpty()
				|| !clearAbove(world, player, top)) {
			return false;
		}
		LogSeatEntity seat = new LogSeatEntity(ModEntities.LOG_SEAT, world);
		seat.setPosition(top);
		Direction.Axis axis = world.getBlockState(pos).get(LogBenchBlock.AXIS);
		Direction outward = axis == Direction.Axis.X
				? (player.getZ() < top.z ? Direction.NORTH : Direction.SOUTH)
				: (player.getX() < top.x ? Direction.WEST : Direction.EAST);
		seat.setYaw(outward.asRotation());
		if (!world.spawnEntity(seat)) { return false; }
		float oldYaw = player.getYaw();
		player.setYaw(seat.getYaw()); // Vanilla sends position and initial yaw together on a successful mount.
		if (!player.startRiding(seat)) { player.setYaw(oldYaw); seat.discard(); return false; }
		player.setHeadYaw(seat.getYaw());
		player.setBodyYaw(seat.getYaw()); // Initial position only: free look after the player sits down.
		return true;
	}

	private static boolean clearAbove(World world, PlayerEntity player, Vec3d top) {
		return Dismounting.canPlaceEntityAt(world, player, player.getDimensions(EntityPose.STANDING).getBoxAt(top).contract(1.0E-5));
	}

	public static boolean occupied(World world, BlockPos pos) {
		return !world.getEntitiesByClass(LogSeatEntity.class, new Box(pos),
				seat -> seat.hasPassengers() && !seat.isRemoved() && seat.getBlockPos().equals(pos)).isEmpty();
	}

	static void release(World world, BlockPos pos) {
		for (LogSeatEntity seat : world.getEntitiesByClass(LogSeatEntity.class, new Box(pos), seat -> seat.getBlockPos().equals(pos))) {
			seat.removeAllPassengers();
			seat.discard();
		}
	}

	@Override public void tick() {
		super.tick();
		// The anchor never travels, burns, falls or enters a portal.
		if (getWorld().isClient) { return; }
		BlockPos pos = getBlockPos();
		BlockState state = getWorld().getBlockState(pos);
		if (!(getFirstPassenger() instanceof PlayerEntity player) || !(state.getBlock() instanceof LogBenchBlock)
				|| state.get(LogBenchBlock.AXIS) == getHorizontalFacing().getAxis()
				|| ((!getWorld().getBlockState(pos.up()).isAir() || !getWorld().getBlockState(pos.up(2)).isAir())
						&& !clearAbove(getWorld(), player, getPos()))) {
			removeAllPassengers();
			discard();
		}
	}

	@Override protected boolean canAddPassenger(Entity entity) { return entity instanceof PlayerEntity && !hasPassengers(); }
	@Override public boolean canUsePortals(boolean allowVehicles) { return false; }
	// Vanilla writes RootVehicle even if the transient type refuses saveNbt; furniture must not ride home in playerdata.
	@Override public boolean hasPlayerRider() { return false; }

	@Override public Vec3d updatePassengerForDismount(LivingEntity passenger) {
		Direction forward = passenger.getHorizontalFacing();
		BlockPos pos = getBlockPos();
		for (Direction side : new Direction[]{forward, forward.rotateYClockwise(), forward.rotateYCounterclockwise(), forward.getOpposite()}) {
			Vec3d at = Dismounting.findRespawnPos(passenger.getType(), getWorld(), pos.offset(side), true);
			if (at != null && Dismounting.canPlaceEntityAt(getWorld(), at, passenger, EntityPose.STANDING)) { return at; }
		}
		return getPos(); // Standing on the log is safe too; we checked headroom before mounting.
	}

	@Override protected void initDataTracker(DataTracker.Builder builder) {}
	@Override protected void readCustomDataFromNbt(NbtCompound nbt) {}
	@Override protected void writeCustomDataToNbt(NbtCompound nbt) {}
}
