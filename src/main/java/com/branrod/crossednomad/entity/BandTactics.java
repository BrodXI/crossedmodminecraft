package com.branrod.crossednomad.entity;

import java.util.Arrays;
import java.util.List;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;

/**
 * How those without a commander go for a survivor together. Nobody leads: whoever has heard nothing for a moment looks round
 * at who else is after the same one, and they fall in with each other. Everybody gets a side to come from, and the first to
 * get near keep out of reach until most of the others are there too.
 *
 * <p>Like the orders of a {@link CrewCommand} this is advice with a short life. It moves nobody, and whoever is hurt, is out
 * of sight of the straight way or sees the survivor run forgets about it.</p>
 */
final class BandTactics {
	/** How far from the survivor the first ones wait: out of reach of a sword, and a short dash away. */
	static final double RING = 7.0D;
	private static final double ARRIVED = RING + 2.0D;
	private static final double TOGETHER = 32.0D;
	private static final double CONTACT_SQUARED = 3.6D * 3.6D;
	private static final int LIFETIME = 25;
	private static final int WAIT_AGAIN = 240;
	private static final double IN_POSITION = Math.toRadians(45.0D);

	private final Crossed mob;
	private long heardAt = Long.MIN_VALUE / 2;
	private long waitUntil;
	private long nextWait;

	BandTactics(Crossed mob) { this.mob = mob; }

	/** Every tick on the server. */
	void tick() {
		if (!(this.mob.getTarget() instanceof PlayerEntity player) || !(this.mob.getWorld() instanceof ServerWorld world) || !takesPart(this.mob, player)) { return; }
		long now = world.getTime();
		if (now - this.heardAt < CrewCommand.ORDER_INTERVAL_TICKS) { return; }
		this.heardAt = now;
		if (this.mob.squaredDistanceTo(player) > TOGETHER * TOGETHER) { return; }
		List<Crossed> band = world.getEntitiesByClass(Crossed.class, player.getBoundingBox().expand(TOGETHER), other -> takesPart(other, player));
		if (!band.contains(this.mob)) { return; }
		agree(band, player, now);
	}

	private static boolean takesPart(Crossed one, LivingEntity player) {
		return one.getArchetype() != CrossedArchetype.NAMED_CREW && one.isAlive() && one.getTarget() == player && !one.isWithdrawing() && !one.isOnFire()
				&& !one.canUseRangedAttack();
	}

	private static void agree(List<Crossed> band, PlayerEntity player, long now) {
		double[] at = new double[band.size()];
		for (int i = 0; i < at.length; i++) {
			double kept = band.get(i).getCrewApproachBearing(player);
			at[i] = Double.isNaN(kept) ? bearing(player, band.get(i)) : kept;
		}
		double[] sides = sides(at);
		boolean wait = waits(band, player, sides, now);
		for (int i = 0; i < at.length; i++) {
			Crossed one = band.get(i);
			one.getBandTactics().heardAt = now;
			one.receiveOrder(at.length < 2 ? null : new CrewCommand.Order(player.getUuid(), sides[i], wait, now + LIFETIME));
		}
	}

	/** Once before the first blow, and only while there is somebody worth waiting for. */
	private static boolean waits(List<Crossed> band, PlayerEntity player, double[] sides, long now) {
		long until = 0L, next = 0L;
		int near = 0, placed = 0;
		boolean contact = false;
		for (int i = 0; i < sides.length; i++) {
			Crossed one = band.get(i);
			until = Math.max(until, one.getBandTactics().waitUntil);
			next = Math.max(next, one.getBandTactics().nextWait);
			contact |= one.hurtTime > 0 || one.squaredDistanceTo(player) < CONTACT_SQUARED;
			if (one.squaredDistanceTo(player) <= ARRIVED * ARRIVED) {
				near++;
				if (Math.abs(Math.IEEEremainder(sides[i] - bearing(player, one), Math.PI * 2.0D)) < IN_POSITION) { placed++; }
			}
		}
		int enough = sides.length - sides.length / 4;
		boolean waiting;
		if (contact) {
			until = Math.min(until, now);
			next = now + WAIT_AGAIN;
			waiting = false;
		} else if (near == 0) {
			waiting = now >= next;
		} else {
			if (now >= next) {
				until = now + patience(band);
				next = until + WAIT_AGAIN;
			}
			if (near >= enough && placed >= enough) { until = Math.min(until, now); }
			waiting = now < until;
		}
		for (Crossed one : band) {
			one.getBandTactics().waitUntil = until;
			one.getBandTactics().nextWait = next;
		}
		return waiting;
	}

	/** The most cunning of them sets how long they can keep themselves in check. */
	private static int patience(List<Crossed> band) {
		int most = 0;
		for (Crossed one : band) {
			most = Math.max(most, switch (one.getArchetype()) {
				case SCATTERED -> 70;
				case PACK -> 100;
				default -> 130;
			});
		}
		return most;
	}

	/**
	 * Spreads them evenly around, each as close as can be to where they are coming from, so that nobody has to cross the way
	 * of another. Whoever keeps the side they were given last time is given it again.
	 */
	static double[] sides(double[] at) {
		int n = at.length;
		Integer[] order = new Integer[n];
		Arrays.setAll(order, i -> i);
		double full = Math.PI * 2.0D;
		Arrays.sort(order, java.util.Comparator.comparingDouble(i -> CrewCommand.turn(0.0D, at[i])));
		int first = 0;
		double widest = -1.0D;
		for (int i = 0; i < n; i++) {
			double gap = CrewCommand.turn(at[order[(i + n - 1) % n]], at[order[i]]);
			if (gap > widest + 1.0E-6D) {
				widest = gap;
				first = i;
			}
		}
		double start = at[order[first]];
		double shift = 0.0D;
		for (int i = 0; i < n; i++) { shift += CrewCommand.turn(start, at[order[(first + i) % n]]) - full * i / n; }
		double[] sides = new double[n];
		for (int i = 0; i < n; i++) { sides[order[(first + i) % n]] = Math.IEEEremainder(start + shift / n + full * i / n, full); }
		return sides;
	}

	private static double bearing(LivingEntity center, LivingEntity one) { return Math.atan2(one.getZ() - center.getZ(), one.getX() - center.getX()); }
}
