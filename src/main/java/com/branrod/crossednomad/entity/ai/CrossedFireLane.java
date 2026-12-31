package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.GolemEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Who else an arrow may hit. An arrow flies in an arc and strays by up to ten degrees, so this asks how likely each
 * teammate is to be hit, not whether they stand on a line. Decides only; {@link CrossedRangedAttackGoal} shoots and
 * {@link CrossedTraversalGoal} moves.
 */
public final class CrossedFireLane {
	/** So likely may an arrow hit a teammate whatever it does to the target. */
	private static final double MAX_RISK = 0.07D;
	/** A good shot is worth a little more: about one teammate for seven hits on somebody who stands still. */
	private static final double MAX_RISK_FOR_A_HIT = 0.15D;
	/** Wherever somebody walks on purpose has to be better than just good enough. */
	private static final double BETTER = 0.75D;
	private static final double DRAG = 0.99D;
	private static final double GRAVITY = 0.05D;
	/** Vanilla: how far a direction strays for each point of inaccuracy. */
	private static final double STRAY = 0.0172275D;
	/** Vanilla makes everybody this much wider for an arrow. */
	private static final double MARGIN = 0.3D;
	/** What misses the target flies on about as far before it comes down. */
	private static final double BEYOND_TARGET = 10.0D;
	private static final double WIDEST_STRAY = 4.0D;
	private static final int[] TURNS = {0, 15, -15, 30, -30, 50, -50, 75, -75, 110, -110, 150, -150};
	/** Nearer than that and it is a matter for blades. */
	private static final double NEAREST_STAND = 4.5D;
	/** Those who only shoot back off within seven blocks, and the ground they find can be a block and more off. */
	private static final double NEAREST_DEDICATED_STAND = 8.5D;
	private static final double BACKS_OFF = 7.0D;
	private static final double ARMS_LENGTH = 3.0D;
	private static final double FARTHEST_WALK = 18.0D;
	private static final int STANDS_LOOKED_AT = 4;
	private static final double HELP_RADIUS = 16.0D;

	private CrossedFireLane() {
	}

	/** The direction somebody aims in, before any straying: a little above the target, for the arrow to come down on it. */
	public static Vec3d aim(Vec3d launch, LivingEntity target) {
		double dx = target.getX() - launch.x;
		double dz = target.getZ() - launch.z;
		return new Vec3d(dx, target.getBodyY(0.3333333333333333D) - launch.y + Math.sqrt(dx * dx + dz * dz) * 0.2D, dz);
	}

	public static boolean isClear(Crossed shooter, LivingEntity target) {
		// The arrow starts so close that it may well not touch them, and goes into whoever is behind or beside.
		if (isAtArmsLength(shooter, target) && !around(shooter, shooter.getBoundingBox().expand(ARMS_LENGTH), target).isEmpty()) { return false; }
		Vec3d launch = launchFrom(shooter.getPos(), shooter);
		return risk(shooter, target) <= accepted(shooter, launch, target);
	}

	static boolean isAtArmsLength(Crossed shooter, LivingEntity target) { return shooter.squaredDistanceTo(target) < ARMS_LENGTH * ARMS_LENGTH; }

	private static double accepted(Crossed shooter, Vec3d launch, LivingEntity target) {
		return Math.max(MAX_RISK, MAX_RISK_FOR_A_HIT * chanceOn(shooter, launch, target));
	}

	private static double chanceOn(Crossed shooter, Vec3d launch, LivingEntity target) {
		return hitChance(launch, aim(launch, target), shooter.getArrowSpeed(), STRAY * shooter.getRangedInaccuracy(), target.getPos(), target.getWidth(), target.getHeight());
	}

	/** How likely an arrow loosed now hits a teammate; added up over all of them, so it can be more than one. */
	public static double risk(Crossed shooter, LivingEntity target) {
		Vec3d launch = launchFrom(shooter.getPos(), shooter);
		return risk(shooter, launch, target, around(shooter, new Box(launch, target.getPos()).expand(BEYOND_TARGET, WIDEST_STRAY, BEYOND_TARGET), target), true);
	}

	private static Vec3d launchFrom(Vec3d feet, Crossed shooter) { return feet.add(0.0D, shooter.getStandingEyeHeight() - 0.1D, 0.0D); }

	/** @param seen count only those the shooter can see now; behind a wall nobody is hit */
	private static double risk(Crossed shooter, Vec3d launch, LivingEntity target, List<Crossed> others, boolean seen) {
		if (others.isEmpty()) { return 0.0D; }
		Vec3d aim = aim(launch, target);
		double speed = shooter.getArrowSpeed();
		double stray = STRAY * shooter.getRangedInaccuracy();
		double reach = launch.subtract(target.getPos()).horizontalLength();
		double missesTarget = 1.0D - chanceOn(shooter, launch, target);
		double risk = 0.0D;
		for (Crossed other : others) {
			Vec3d at = other.getPos();
			double away = launch.subtract(at).horizontalLength();
			if (away > reach + BEYOND_TARGET) { continue; }
			// Where they are when it gets there, if they go on like this. It only sets off in the tick after the shot.
			Vec3d later = at.add(new Vec3d(other.getX() - other.prevX, 0.0D, other.getZ() - other.prevZ).multiply(1.0D + away / speed));
			double chance = Math.max(hitChance(launch, aim, speed, stray, at, other.getWidth(), other.getHeight()),
					hitChance(launch, aim, speed, stray, later, other.getWidth(), other.getHeight()));
			if (away > reach) { chance *= missesTarget; }
			if (chance > 0.005D && (!seen || shooter.getVisibilityCache().canSee(other))) { risk += chance; }
		}
		return risk;
	}

	/** How likely an arrow aimed that way passes through a body with its feet there. */
	static double hitChance(Vec3d launch, Vec3d aim, double speed, double stray, Vec3d feet, double width, double height) {
		Vec3d direction = aim.normalize();
		double level = direction.horizontalLength();
		if (level < 1.0E-4D) { return 0.0D; }
		double x = direction.x / level;
		double z = direction.z / level;
		double dx = feet.x - launch.x;
		double dz = feet.z - launch.z;
		double forward = dx * x + dz * z;
		// Whoever stands shoulder to shoulder with the shooter is not in front of them.
		if (forward < 0.35D) { return 0.0D; }
		double flown = 1.0D - forward * (1.0D - DRAG) / (speed * level);
		if (flown <= 0.0D) { return 0.0D; }
		double ticks = Math.log(flown) / Math.log(DRAG);
		double arrowY = launch.y + forward * direction.y / level - 0.5D * GRAVITY * ticks * ticks;
		double sideways = dx * z - dz * x;
		double upwards = feet.y + height * 0.5D - arrowY;
		double widest = Math.max(1.0E-6D, forward * stray);
		return within(sideways, width * 0.5D + MARGIN, widest) * within(upwards, height * 0.5D + MARGIN, widest);
	}

	/** Share of a triangular spread between {@code -widest} and {@code widest} that lies within {@code half} of {@code middle}. */
	private static double within(double middle, double half, double widest) {
		return below((middle + half) / widest) - below((middle - half) / widest);
	}

	private static double below(double at) {
		if (at <= -1.0D) { return 0.0D; }
		if (at >= 1.0D) { return 1.0D; }
		return at < 0.0D ? 0.5D * (1.0D + at) * (1.0D + at) : 1.0D - 0.5D * (1.0D - at) * (1.0D - at);
	}

	private static double nearestStand(Crossed shooter) { return shooter.isDedicatedRangedRole() ? NEAREST_DEDICATED_STAND : NEAREST_STAND; }

	/**
	 * How close somebody without any place to shoot from walks up, in steps along the grid. Most take to blades there.
	 * Those who only shoot back off from anybody within seven blocks. On a diagonal, and stopping most of a step further on, eleven steps are still that much; with ten they turned back at once.
	 */
	static int closeInTo(Crossed shooter) { return shooter.isDedicatedRangedRole() ? 11 : 2; }

	private record Stand(Vec3d feet, double walk, double risk, boolean good) {}

	/**
	 * The nearest place from where the way is free: around the target, and closer to it, where an arrow strays less.
	 * Weighs them all with one look at who is about; blocks are only asked about for the few that would do.
	 */
	public static Optional<BlockPos> findClearStand(Crossed shooter, LivingEntity target) {
		Vec3d away = shooter.getPos().subtract(target.getPos()).multiply(1.0D, 0.0D, 1.0D);
		double distance = away.horizontalLength();
		if (distance < 0.1D) { return Optional.empty(); }
		double nearest = nearestStand(shooter);
		List<Crossed> others = around(shooter, new Box(shooter.getPos(), target.getPos()).expand(distance + WIDEST_STRAY, WIDEST_STRAY, distance + WIDEST_STRAY), target);
		List<Stand> stands = new ArrayList<>();
		for (double from : new double[] {Math.max(distance, nearest), Math.max(distance * 0.6D, nearest), nearest}) {
			for (int turn : TURNS) {
				Vec3d feet = target.getPos().add(away.multiply(from / distance).rotateY(turn * MathHelper.RADIANS_PER_DEGREE));
				feet = new Vec3d(feet.x, shooter.getY(), feet.z);
				double walk = feet.distanceTo(shooter.getPos());
				if (walk < 1.0D || walk > FARTHEST_WALK) { continue; }
				// Right past the target they would turn back half way.
				if (shooter.isDedicatedRangedRole() && closest(shooter.getPos(), feet, target.getPos()) < Math.min(distance - 0.1D, BACKS_OFF)) { continue; }
				Vec3d launch = launchFrom(feet, shooter);
				double risk = risk(shooter, launch, target, others, false);
				stands.add(new Stand(feet, walk, risk, risk <= accepted(shooter, launch, target) * BETTER));
			}
		}
		if (stands.stream().anyMatch(Stand::good)) {
			stands.removeIf(stand -> !stand.good());
			stands.sort(Comparator.comparingDouble(Stand::walk));
		} else {
			// Nowhere is good enough yet. From a better place it takes less for the way to open.
			double here = risk(shooter, target);
			stands.removeIf(stand -> stand.risk() > here * 0.5D);
			stands.sort(Comparator.comparingDouble(Stand::risk));
		}
		return stands.stream().limit(STANDS_LOOKED_AT).map(stand -> groundAt(shooter, target, stand.feet())).flatMap(Optional::stream).findFirst();
	}

	/** How near a straight walk comes to somebody, on the level. */
	static double closest(Vec3d from, Vec3d to, Vec3d somebody) {
		Vec3d way = to.subtract(from).multiply(1.0D, 0.0D, 1.0D);
		Vec3d there = somebody.subtract(from).multiply(1.0D, 0.0D, 1.0D);
		double along = way.lengthSquared() < 1.0E-6D ? 0.0D : MathHelper.clamp(there.dotProduct(way) / way.lengthSquared(), 0.0D, 1.0D);
		return there.subtract(way.multiply(along)).length();
	}

	private static Optional<BlockPos> groundAt(Crossed shooter, LivingEntity target, Vec3d at) {
		Optional<BlockPos> ground = CrossedNavigationHelper.findNearestLoadedGroundPos(shooter.getWorld(), BlockPos.ofFloored(at), 1, 3);
		if (ground.isEmpty() || ground.get().equals(shooter.getBlockPos())) { return Optional.empty(); }
		Vec3d feet = Vec3d.ofBottomCenter(ground.get());
		if (feet.squaredDistanceTo(target.getPos()) > shooter.getRangedAttackRangeSquared() || !around(shooter, new Box(ground.get()), target).isEmpty()) { return Optional.empty(); }
		return shooter.getWorld().raycast(new RaycastContext(launchFrom(feet, shooter), target.getEyePos(), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, shooter))
				.getType() == HitResult.Type.MISS ? ground : Optional.empty();
	}

	private static List<Crossed> around(Crossed shooter, Box box, LivingEntity target) {
		return shooter.getWorld().getEntitiesByClass(Crossed.class, box, other -> other != shooter && other != target && other.isAlive());
	}

	/**
	 * Somebody a teammate is already fighting, in the open for this shooter. Only the shot goes there: whom the shooter
	 * is after, and so where they walk and what they remember, stays the same.
	 */
	static LivingEntity findTeammatesFoe(Crossed shooter, LivingEntity blocked) {
		if (shooter.isBoundToOnePlayer()) { return null; }
		LivingEntity best = null;
		double nearest = Double.MAX_VALUE;
		for (Crossed mate : shooter.getWorld().getEntitiesByClass(Crossed.class, shooter.getBoundingBox().expand(HELP_RADIUS), mate -> mate != shooter && mate.isAlive())) {
			LivingEntity foe = mate.peekTarget();
			if (foe == null || foe == blocked || foe == best) { continue; }
			if (!(foe instanceof PlayerEntity || foe instanceof GolemEntity || foe instanceof MerchantEntity)) { continue; }
			double distance = shooter.squaredDistanceTo(foe);
			if (distance < nearest && shooter.mayAlsoShootAt(foe) && shooter.shouldUseRangedAttack(foe) && isClear(shooter, foe)) {
				best = foe;
				nearest = distance;
			}
		}
		return best;
	}
}
