package com.branrod.crossednomad.entity.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Short-lived evidence of player parkour that a Named pursuer actually observed.
 * This class records movement only; it never steers navigation or owns MOVE.
 */
final class PlayerParkourTrail {
	static final long LINK_TTL_TICKS = 100L;
	private static final int MAX_LINKS = 8;
	private static final long MAX_AIRBORNE_TICKS = 30L;
	private static final double MIN_HORIZONTAL_DISTANCE_SQUARED = 0.75D * 0.75D;
	private static final double MAX_HORIZONTAL_DISTANCE_SQUARED = 5.0D * 5.0D;
	private static final double MIN_JUMP_RISE = 0.20D;
	private static final int MIN_VERTICAL_DELTA = -2;
	private static final int MAX_VERTICAL_DELTA = 1;

	private final ArrayDeque<Link> links = new ArrayDeque<>(MAX_LINKS);
	private UUID playerUuid;
	private BlockPos previousFeet;
	private Vec3d previousPos;
	private boolean previousOnGround;
	private long previousTick = Long.MIN_VALUE;
	private boolean airborne;
	private BlockPos launchFeet;
	private Vec3d launchPos;
	private long launchTick = Long.MIN_VALUE;
	private double airbornePeakY;

	Link observe(UUID playerUuid, BlockPos feet, Vec3d pos, boolean onGround, long tick) {
		if (playerUuid == null || feet == null || pos == null) {
			reset();
			return null;
		}
		if (!playerUuid.equals(this.playerUuid)) {
			reset();
			this.playerUuid = playerUuid;
		}
		prune(tick);
		if (tick == this.previousTick) {
			return null;
		}
		Link recorded = null;

		if (this.previousPos != null && this.previousTick != Long.MIN_VALUE) {
			if (this.previousOnGround && !onGround) {
				this.airborne = true;
				this.launchFeet = this.previousFeet;
				this.launchPos = this.previousPos;
				this.launchTick = this.previousTick;
				this.airbornePeakY = Math.max(this.previousPos.y, pos.y);
			} else if (this.airborne) {
				this.airbornePeakY = Math.max(this.airbornePeakY, pos.y);
				if (onGround) {
					recorded = recordLanding(feet, pos, tick);
					clearAirborne();
				} else if (tick - this.launchTick > MAX_AIRBORNE_TICKS) {
					clearAirborne();
				}
			}
		}

		this.previousFeet = feet.toImmutable();
		this.previousPos = pos;
		this.previousOnGround = onGround;
		this.previousTick = tick;
		return recorded;
	}

	List<Link> links(long now) {
		prune(now);
		return List.copyOf(new ArrayList<>(this.links));
	}

	Link latest(long now) {
		prune(now);
		return this.links.peekLast();
	}

	void reset() {
		this.links.clear();
		this.playerUuid = null;
		this.previousFeet = null;
		this.previousPos = null;
		this.previousOnGround = false;
		this.previousTick = Long.MIN_VALUE;
		clearAirborne();
	}

	private Link recordLanding(BlockPos landingFeet, Vec3d landingPos, long landingTick) {
		if (this.launchFeet == null || this.launchPos == null || this.launchTick == Long.MIN_VALUE) {
			return null;
		}
		double dx = landingPos.x - this.launchPos.x;
		double dz = landingPos.z - this.launchPos.z;
		double horizontalDistanceSquared = dx * dx + dz * dz;
		int verticalDelta = landingFeet.getY() - this.launchFeet.getY();
		boolean actualJump = this.airbornePeakY >= this.launchPos.y + MIN_JUMP_RISE;
		if (!actualJump
				|| horizontalDistanceSquared < MIN_HORIZONTAL_DISTANCE_SQUARED
				|| horizontalDistanceSquared > MAX_HORIZONTAL_DISTANCE_SQUARED
				|| verticalDelta < MIN_VERTICAL_DELTA || verticalDelta > MAX_VERTICAL_DELTA) {
			return null;
		}
		if (this.links.size() >= MAX_LINKS) {
			this.links.removeFirst();
		}
		Link link = new Link(
				this.launchFeet, landingFeet.toImmutable(), this.launchTick, landingTick,
				horizontalDistanceSquared, verticalDelta);
		this.links.addLast(link);
		return link;
	}

	private void prune(long now) {
		while (!this.links.isEmpty() && now - this.links.peekFirst().landingTick() > LINK_TTL_TICKS) {
			this.links.removeFirst();
		}
	}

	private void clearAirborne() {
		this.airborne = false;
		this.launchFeet = null;
		this.launchPos = null;
		this.launchTick = Long.MIN_VALUE;
		this.airbornePeakY = Double.NEGATIVE_INFINITY;
	}

	record Link(
			BlockPos launch,
			BlockPos landing,
			long launchTick,
			long landingTick,
			double horizontalDistanceSquared,
			int verticalDelta) { }
}
