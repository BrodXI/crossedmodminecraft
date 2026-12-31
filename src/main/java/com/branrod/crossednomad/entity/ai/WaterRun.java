package com.branrod.crossednomad.entity.ai;

import java.util.HashSet;
import java.util.Set;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;

import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * Somebody on fire runs for the nearest water they can get to, whoever they were after. Without any nearby there is
 * nothing to run to, and they go on with what they were doing. Whoever is in reach of them on the way is still hit.
 */
final class WaterRun {
	private static final int REACH = 14, HEIGHT = 4;
	/** Water that a fire this small would not outlast. */
	private static final int NEARLY_OUT = 20;
	private static final int LOOK_AGAIN = 40;
	private static final int PLACES = 4;
	private static final double SPEED = 1.25D;
	/** Looking round for water is a lot of blocks. However many are alight, only so many look at once. */
	private static final int LOOKS_PER_TICK = 2;
	private static long lookedAt = Long.MIN_VALUE;
	private static int looks;

	private BlockPos water;
	private long nextLook;

	TraversalObjective objective(Crossed mob) {
		if (mob.getFireTicks() <= NEARLY_OUT || mob.isWet() || mob.hasStatusEffect(StatusEffects.FIRE_RESISTANCE) || mob.getCampRole().climbing()
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			this.water = null;
			return null;
		}
		long now = world.getTime();
		if (this.water != null && !isWater(world, this.water)) {
			// Gone, or lava has run over it. There may be more, and no time to stand about.
			this.water = null;
			this.nextLook = now;
		}
		if (this.water == null && now >= this.nextLook && mob.isOnGround() && mayLook(now)) {
			this.nextLook = now + LOOK_AGAIN;
			this.water = find(world, mob);
		}
		return this.water == null ? null : new TraversalObjective(TraversalObjective.Kind.ACTIVITY, null, world.getRegistryKey(), this.water, null,
				Math.max(SPEED, mob.getEffectiveHuntingPartyInvestigateSpeed()), 0.25D, false);
	}

	private static boolean mayLook(long now) {
		if (now != lookedAt) {
			lookedAt = now;
			looks = 0;
		}
		return looks++ < LOOKS_PER_TICK;
	}

	private static BlockPos find(ServerWorld world, Crossed mob) {
		Set<BlockPos> places = new HashSet<>();
		for (BlockPos pos : BlockPos.iterateOutwards(mob.getBlockPos(), REACH, HEIGHT, REACH)) {
			if (!isWater(world, pos) || places.stream().anyMatch(other -> other.isWithinDistance(pos, 4.0D))) { continue; }
			places.add(pos.toImmutable());
			if (places.size() == PLACES) { break; }
		}
		if (places.isEmpty()) { return null; }
		Path way = CrossedNaturalPathProbe.findFreshPathToAny(mob, places, 1);
		return way != null && way.reachesTarget() ? way.getTarget() : null;
	}

	/** Water they can get into. With lava on top of it they cannot. */
	private static boolean isWater(ServerWorld world, BlockPos pos) {
		if (!world.isChunkLoaded(pos) || !world.getFluidState(pos).isIn(FluidTags.WATER)) { return false; }
		BlockPos above = pos.up();
		return !world.getFluidState(above).isIn(FluidTags.LAVA) && world.getBlockState(above).getCollisionShape(world, above).isEmpty();
	}
}
