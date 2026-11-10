package com.branrod.crossednomad.entity.ai;

import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** Evidence only: a short, repeatedly exhausted lower frontier, not mutation authority. */
final class CrossedExhaustedFrontierWatch {
	private static final long MIN_SPAN = 80L;
	private static final long MAX_GAP = 120L;
	private static final long MAX_OBSERVED_GAP = 200L;
	private static final long MAX_WINDOW = 320L;
	private static final double NEAR_END_SQUARED = 9.0D;
	// A repeated terminal can be approached from opposite sides. Measure
	// displacement independently, while keeping every observation near it.
	private static final double FRONTIER_DISPLACEMENT_SQUARED = 16.0D;
	private UUID target;
	private BlockPos terminal;
	private Vec3d anchor;
	private Vec3d lastPlayer;
	private Vec3d lastPhysicalPlayer;
	private long first, last;
	private long lastPhysicalTick = Long.MIN_VALUE;
	private boolean continuousPhysicalEvidence;
	private int observations;
	private boolean exhausted, newlyExhausted;

	boolean observe(UUID id, Vec3d actor, Vec3d player, BlockPos end,
			int remaining, int maxY, long now) {
		newlyExhausted = false;
		if (id == null || actor == null || player == null || end == null
				|| player.y - actor.y < 4 || player.y - maxY < 3
				|| maxY - actor.y >= 1.6 || remaining < 1 || remaining > 4
				|| horizontal(actor, player) <= 64
				|| actor.squaredDistanceTo(Vec3d.ofBottomCenter(end)) > NEAR_END_SQUARED) {
			clear();
			return false;
		}
		if (!id.equals(target) || terminal == null || end.getSquaredDistance(terminal) > 2
				|| now < last || now - first > MAX_WINDOW
				|| now - last > (continuousPhysicalEvidence && lastPhysicalTick >= now - 1
						? MAX_OBSERVED_GAP : MAX_GAP) || anchor == null
				|| actor.squaredDistanceTo(anchor) > FRONTIER_DISPLACEMENT_SQUARED
				|| actor.y >= anchor.y + 0.9
				|| Math.abs(player.y - lastPlayer.y) > 2.5
				|| horizontal(player, lastPlayer) > Math.pow(2 + (now-last)*0.8, 2)) {
			target = id;
			terminal = end.toImmutable();
			anchor = actor;
			first = now;
			last = now;
			lastPlayer = player;
			observations = 1;
			exhausted = false;
			lastPhysicalTick = now;
			continuousPhysicalEvidence = true;
			lastPhysicalPlayer = player;
			return false;
		}
		if (now > last) observations++;
		last = now;
		lastPlayer = player;
		boolean previous = exhausted;
		exhausted = observations >= 4 && now - first >= MIN_SPAN;
		newlyExhausted = exhausted && !previous;
		return exhausted;
	}

	/** Called on real Goal ticks, not just admitted probes. Missing ticks
	 * cannot manufacture continuity across a sparse observation gap. */
	void observePhysicalTick(UUID id, Vec3d actor, Vec3d player, boolean grounded, long now) {
		if (target == null) return;
		if (!id.equals(target) || player.y - anchor.y < 4
				|| lastPhysicalPlayer != null && (Math.abs(player.y-lastPhysicalPlayer.y) > 2.5
					|| horizontal(player,lastPhysicalPlayer) > 49)
				|| (grounded && (actor.y >= anchor.y + 0.9
					|| actor.squaredDistanceTo(anchor) > FRONTIER_DISPLACEMENT_SQUARED
					|| actor.squaredDistanceTo(Vec3d.ofBottomCenter(terminal)) > NEAR_END_SQUARED))) {
			clear();
			return;
		}
		if (now > lastPhysicalTick + 1) continuousPhysicalEvidence = false;
		lastPhysicalTick = now;
		lastPhysicalPlayer = player;
	}

	boolean consumeNewExhaustion() {
		boolean result = newlyExhausted;
		newlyExhausted = false;
		return result;
	}

	boolean suppressesHorizontalProgress(UUID id, Vec3d actor, Vec3d player,
			boolean grounded, long now) {
		if (!exhausted || !id.equals(target) || now < last || now-first > MAX_WINDOW
				|| now-last > (continuousPhysicalEvidence && lastPhysicalTick >= now-1
						? MAX_OBSERVED_GAP : MAX_GAP)
				|| player.y-anchor.y < 4 || Math.abs(player.y-lastPlayer.y) > 2.5
				|| horizontal(player,lastPlayer) > Math.pow(2+(now-last)*0.8,2)
				|| (grounded && (actor.y >= anchor.y+0.9
					|| actor.squaredDistanceTo(anchor) > FRONTIER_DISPLACEMENT_SQUARED
					|| actor.squaredDistanceTo(Vec3d.ofBottomCenter(terminal)) > NEAR_END_SQUARED))) {
			if (exhausted) clear();
			return false;
		}
		return true;
	}

	void clear() {
		target = null; terminal = null; anchor = null; lastPlayer = null;
		first = last = 0; observations = 0; exhausted = newlyExhausted = false;
		lastPhysicalTick = Long.MIN_VALUE; continuousPhysicalEvidence = false; lastPhysicalPlayer = null;
	}

	private static double horizontal(Vec3d a, Vec3d b) {
		double x = a.x-b.x, z = a.z-b.z;
		return x*x+z*z;
	}
}
