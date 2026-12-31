package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;

import net.minecraft.block.BlockState;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

/**
 * How Scattered and Packs without a place of their own move about while they have bodies. Nobody is in front. What they
 * share is where the band is going, the rest everybody works out from where the others are: a line of their own beside the
 * way, a pace that brings them back to the middle, a moment to stop and look. Nothing here decides for all of them at
 * once, so nobody sets off, turns or sits down because somebody else does.
 */
final class Wayfaring {
	/** How a band keeps together. All in blocks. */
	private record Bond(double lane, double slack, double lost, int linger, double camp, int hunters) {
		static Bond of(PopulationGroup group) { return group.highestTier() == CrossedArchetype.SCATTERED ? SCATTERED : PACK; }
	}

	private static final Bond SCATTERED = new Bond(11.0D, 12.0D, 44.0D, 420, 12.0D, 2);
	private static final Bond PACK = new Bond(5.5D, 7.0D, 28.0D, 200, 7.5D, 4);

	private static final double ARRIVED = 20.0D;
	private static final double NEAR_ENOUGH = 4.5D;
	/** Without a target nobody walks for longer than this without taking a new bearing. */
	private static final long BEARING_TICKS = 500L;
	private static final long HELD_UP_TICKS = 80L;
	/** Whoever gets no farther by themselves for so many bearings looks for a way as stragglers do. */
	private static final int LOST_BEARINGS = 5;
	/** The whole band gets no nearer for so long: another way. */
	private static final long NO_NEARER_TICKS = 900L;
	private static final long PREY_LOOK_TICKS = 60L;
	private static final double PREY_RANGE = 48.0D;
	/** An animal this near is heard, whatever is in between. */
	private static final double PREY_HEARD = 16.0D;
	private static final long PREY_KNOWN_TICKS = 300L;

	private static final class Walker {
		/** Which side of the way they keep to, and how far ahead of the middle or behind it they like to be, from -1 to 1. */
		final double side;
		final double place;
		final double pace;
		BlockPos to;
		Vec3d at;
		long since;
		long standing;
		int blocked;
		/** Until then they stay where they are, or go on with what they were doing. */
		long waits;
		long nextLook;
		boolean resting;

		Walker(UUID id, Random random) {
			var dice = new java.util.SplittableRandom(id.getLeastSignificantBits() ^ id.getMostSignificantBits());
			this.side = dice.nextDouble() * 2.0D - 1.0D;
			this.place = dice.nextDouble() * 2.0D - 1.0D;
			this.pace = 0.84D + dice.nextDouble() * 0.1D;
			this.nextLook = random.nextInt(600);
		}
	}

	private static final class Journey {
		double goalX;
		double goalZ;
		boolean onTheWay;
		double nearest = Double.MAX_VALUE;
		long nearestAt;
		/** Where they are taking a break, with what there is to sit on. */
		CampLife.Halt halt;
		PassiveEntity prey;
		long preySeen;
		long nextPrey;
	}

	private final ServerWorld world;
	private final PopulationDirector director;
	private final PopulationEngine engine;
	private final CampLife camps;
	private final Map<UUID, Journey> journeys = new HashMap<>();
	private final Map<UUID, Walker> walkers = new HashMap<>();

	Wayfaring(ServerWorld world, PopulationDirector director, PopulationEngine engine, CampLife camps) {
		this.world = world;
		this.director = director;
		this.engine = engine;
		this.camps = camps;
	}

	private Random random() { return this.world.getRandom(); }

	/** On the road, with nothing else going on. */
	boolean applies(PopulationGroup group) {
		boolean road = switch (group.objective()) {
			case REST, REGROUP, ROAM, MIGRATE, RELOCATE -> true;
			default -> false;
		};
		if (!road || !this.engine.wanders(group)) { return false; }
		PopulationCamp camp = this.engine.campOf(group);
		return !this.engine.athome(group, camp) && !this.engine.staying(group, camp);
	}

	void forget(Set<UUID> present, java.util.function.Predicate<UUID> gone) {
		this.walkers.keySet().retainAll(present);
		this.journeys.keySet().removeIf(gone);
	}

	/** Something else has come up. */
	void leave(PopulationGroup group, List<Crossed> here) {
		if (this.journeys.remove(group.id()) == null) { return; }
		for (Crossed body : here) {
			this.walkers.remove(body.getUuid());
			body.getCampRole().setWayfaring(false);
		}
	}

	/** Where most of them are. One who has run off after something does not take the band along. */
	static Vec3d middle(List<Crossed> here) {
		double[] x = here.stream().mapToDouble(Crossed::getX).sorted().toArray();
		double[] z = here.stream().mapToDouble(Crossed::getZ).sorted().toArray();
		double midX = (x[(x.length - 1) / 2] + x[x.length / 2]) / 2.0D;
		double midZ = (z[(z.length - 1) / 2] + z[z.length / 2]) / 2.0D;
		Crossed nearest = here.stream().min(Comparator.comparingDouble(body -> square(body.getX() - midX) + square(body.getZ() - midZ))).orElseThrow();
		return new Vec3d(midX, nearest.getY(), midZ);
	}

	void conduct(PopulationGroup group, List<Crossed> here, long now) {
		Journey journey = this.journeys.computeIfAbsent(group.id(), ignored -> new Journey());
		Bond bond = Bond.of(group);
		Vec3d middle = middle(here);
		for (Crossed body : here) {
			body.getCampRole().setWayfaring(true);
			this.walkers.computeIfAbsent(body.getUuid(), id -> new Walker(id, random()));
		}
		// Getting into boats and out of them is not being held up.
		if (here.stream().anyMatch(body -> body.getBoatCrossing() != null)) { journey.nearestAt = now; }
		double left = Math.hypot(group.targetX() - middle.x, group.targetZ() - middle.z);
		boolean travelling = group.objective().travels() && left > ARRIVED;
		if (travelling != journey.onTheWay || travelling && (journey.goalX != group.targetX() || journey.goalZ != group.targetZ())) {
			turnTo(group, journey, bond, here, middle, travelling, now);
		}
		lookForPrey(group, journey, here, middle, travelling, now);
		List<Crossed> idle = new ArrayList<>();
		if (travelling && !gettingOn(group, journey, here, left, now)) { return; }
		boolean hunt = hunt(journey, bond, here, idle, now);
		for (Crossed body : here) {
			Walker walker = this.walkers.get(body.getUuid());
			if (idle.contains(body)) { continue; }
			if (body.getBoatCrossing() != null) {
				if (walker.resting) {
					this.camps.release(body);
					walker.resting = body.getCampRole().resident();
				}
				walker.to = null;
				continue;
			}
			if (body.getTarget() != null) {
				// The fight or the chase decides. After it they take their bearings afresh.
				if (walker.resting) { idle.add(body); }
				walker.to = null;
				walker.blocked = 0;
				walker.at = null;
				body.setRoamDestination(null, 1.0D);
				continue;
			}
			if (hunt && journey.prey != null && follows(journey, bond, here, body)) {
				stalk(journey, body, walker, now);
			} else if (now < walker.waits && walker.resting) {
				idle.add(body);
			} else if (travelling) {
				walk(group, journey, bond, body, walker, middle, left, now);
			} else if (now < walker.waits && body.getRoamDestination() != null) {
				// Not everybody stops where the first one does.
				if (near(body, walker.to)) { walker.waits = now; }
			} else {
				idle.add(body);
			}
		}
		rest(group, journey, bond, idle, middle, now);
	}

	/** A new stretch, or a halt. Everybody takes notice of it in their own time. */
	private void turnTo(PopulationGroup group, Journey journey, Bond bond, List<Crossed> here, Vec3d middle, boolean travelling, long now) {
		boolean change = travelling != journey.onTheWay;
		journey.onTheWay = travelling;
		journey.goalX = group.targetX();
		journey.goalZ = group.targetZ();
		journey.nearest = Double.MAX_VALUE;
		journey.nearestAt = now;
		if (!change) { return; }
		if (!travelling) { journey.halt = null; }
		for (Crossed body : here) {
			Walker walker = this.walkers.get(body.getUuid());
			walker.waits = now + random().nextInt(travelling ? bond.linger() : bond.linger() / 2);
			walker.blocked = 0;
		}
	}

	/** False if the way is given up, or they go round what is in it out of sight. */
	private boolean gettingOn(PopulationGroup group, Journey journey, List<Crossed> here, double left, long now) {
		boolean busy = here.stream().anyMatch(body -> body.getTarget() != null || this.walkers.get(body.getUuid()).resting);
		if (left < journey.nearest - 5.0D || busy) {
			journey.nearest = Math.min(left, journey.nearest);
			journey.nearestAt = now;
			return true;
		}
		if (now - journey.nearestAt <= NO_NEARER_TICKS) { return true; }
		journey.nearestAt = now;
		if (this.director.goRound(group, here)) { return false; }
		this.engine.giveUpErrand(group);
		return false;
	}

	// ---------------------------------------------------------------- walking

	private void walk(PopulationGroup group, Journey journey, Bond bond, Crossed body, Walker walker, Vec3d middle, double left, long now) {
		if (walker.resting) {
			this.camps.release(body);
			if (body.getCampRole().resident()) { return; }
			walker.resting = false;
			walker.to = null;
		}
		if (body.getCampRole().rising() || body.getCampRole().steppingOut()) { return; }
		BlockPos gate = this.camps.gate(body);
		if (gate != null) {
			if (this.camps.onTheirWay(body)) { body.setRoamDestination(gate, walker.pace); }
			return;
		}
		if (body.getCampRole().resident()) { this.camps.release(body); }
		BlockPos off = this.director.offFence(body, journey.goalX, journey.goalZ);
		if (off != null) {
			body.setRoamDestination(off, walker.pace, 0.5D);
			return;
		}
		double wayX = (journey.goalX - middle.x) / left;
		double wayZ = (journey.goalZ - middle.z) / left;
		double ahead = (body.getX() - middle.x) * wayX + (body.getZ() - middle.z) * wayZ;
		double aside = (body.getZ() - middle.z) * wayX - (body.getX() - middle.x) * wayZ;
		if (walker.blocked >= LOST_BEARINGS && Math.hypot(ahead, aside) > bond.slack()) {
			this.director.catchUp(group, body, middle.x, middle.z);
			if (Math.hypot(ahead, aside) < bond.lost()) { walker.blocked--; }
			return;
		}
		// Nobody treads water because they are in no hurry.
		if (now < walker.waits && !body.isTouchingWater()) { return; }
		if (walker.at == null || !walker.at.isInRange(body.getPos(), 1.0D)) {
			walker.at = body.getPos();
			walker.standing = now;
		}
		boolean reached = near(body, walker.to);
		boolean held = walker.to != null && !reached && now - walker.since > 100L && now - walker.standing > HELD_UP_TICKS;
		// Too far in front. They stop until the others have come up.
		boolean swims = body.isTouchingWater();
		boolean tooFar = !swims && ahead > bond.slack() + Math.max(0.0D, walker.place) * bond.slack() && left > bond.slack();
		if (tooFar && body.getRoamDestination() != null) {
			pause(body, walker, now + 40L + random().nextInt(80));
			return;
		}
		if (walker.to != null && !reached && !held && now - walker.since < BEARING_TICKS) { return; }
		if (reached) { walker.blocked = Math.max(0, walker.blocked - 1); }
		if (held) { walker.blocked++; }
		if (reached && !swims && now >= walker.nextLook && ahead > -bond.slack()) {
			// Something there? They stand and look, each for themselves.
			walker.nextLook = now + 700L + random().nextInt(2000);
			pause(body, walker, now + 40L + random().nextInt(120));
			double turn = random().nextDouble() * Math.PI * 2.0D;
			body.getLookControl().lookAt(body.getX() + Math.cos(turn) * 8.0D, body.getEyeY(), body.getZ() + Math.sin(turn) * 8.0D);
			return;
		}
		boolean lost = Math.hypot(ahead, aside) > bond.lost();
		double onward = 13.0D + random().nextInt(13);
		double drift = Math.sin((now + (body.getUuid().getLeastSignificantBits() & 0xFFFL)) / 700.0D) * 0.25D;
		double lane = lost ? 0.0D : (walker.side + drift) * bond.lane();
		// Up to the goal and no farther. There they spread out as they come.
		double along = Math.min(Math.max(ahead, lost ? 0.0D : -bond.slack()) + onward, left + walker.place * 0.5D * bond.slack());
		double goalX = middle.x + wayX * along - wayZ * lane;
		double goalZ = middle.z + wayZ * along + wayX * lane;
		walker.to = this.director.nextWaypoint(body, goalX, goalZ, held ? walker.blocked : 0, held);
		walker.since = now;
		walker.standing = now;
		if (walker.to == null) { walker.blocked++; }
		// Behind the others a little faster, in front of them a little slower.
		double pace = walker.pace + Math.max(-0.1D, Math.min(0.16D, (walker.place * 0.5D * bond.slack() - ahead) * 0.012D));
		body.setRoamDestination(walker.to, pace);
	}

	private void pause(Crossed body, Walker walker, long until) {
		walker.waits = until;
		walker.to = null;
		body.setRoamDestination(null, 1.0D);
	}

	private static boolean near(Crossed body, BlockPos to) {
		return to == null || square(to.getX() + 0.5D - body.getX()) + square(to.getZ() + 0.5D - body.getZ()) < NEAR_ENOUGH * NEAR_ENOUGH;
	}

	private static double square(double value) { return value * value; }

	// ---------------------------------------------------------------- something to eat

	/** Short of food, they keep an eye and an ear open for animals. What none of them could notice, none of them knows of. */
	private void lookForPrey(PopulationGroup group, Journey journey, List<Crossed> here, Vec3d middle, boolean travelling, long now) {
		if (journey.prey != null && (!journey.prey.isAlive() || journey.prey.isRemoved() || now - journey.preySeen > PREY_KNOWN_TICKS)) { journey.prey = null; }
		if (now < journey.nextPrey) { return; }
		journey.nextPrey = now + PREY_LOOK_TICKS;
		if (group.objective() == GroupObjective.REGROUP || !this.engine.needsMeat(group)) {
			journey.prey = null;
			return;
		}
		List<PassiveEntity> animals = this.world.getEntitiesByClass(PassiveEntity.class, Box.of(middle, 2.0D * PREY_RANGE, 32.0D, 2.0D * PREY_RANGE), Crossed::isPrey);
		animals.sort(Comparator.comparingDouble(animal -> animal.squaredDistanceTo(middle)));
		for (int i = 0; i < Math.min(4, animals.size()); i++) {
			PassiveEntity animal = animals.get(i);
			Crossed nearest = here.stream().filter(body -> !body.hasForgone(animal)).min(Comparator.comparingDouble(body -> body.squaredDistanceTo(animal))).orElse(null);
			if (nearest == null || !nearest.isInRange(animal, PREY_HEARD) && !nearest.canSee(animal)) { continue; }
			journey.prey = animal;
			journey.preySeen = now;
			if (!travelling && !here.stream().allMatch(body -> body.getTarget() != null)) { this.engine.cutShort(group); }
			return;
		}
	}

	/** Whether somebody is hunting. The rest wait for them, and pass the time. */
	private boolean hunt(Journey journey, Bond bond, List<Crossed> here, List<Crossed> idle, long now) {
		boolean chase = here.stream().anyMatch(body -> body.getTarget() instanceof PassiveEntity target && Crossed.isPrey(target));
		if (!chase && journey.prey == null) { return false; }
		for (Crossed body : here) {
			if (body.getTarget() != null || follows(journey, bond, here, body)) { continue; }
			idle.add(body);
			// When it is over they get going again one after another.
			Walker walker = this.walkers.get(body.getUuid());
			walker.waits = Math.max(walker.waits, now + Math.round((walker.place + 1.0D) * 0.3D * bond.linger()));
		}
		return true;
	}

	/** One or two go after it, in a pack a few more, whoever is nearest. */
	private static boolean follows(Journey journey, Bond bond, List<Crossed> here, Crossed body) {
		if (journey.prey == null || body.hasForgone(journey.prey)) { return false; }
		double own = body.squaredDistanceTo(journey.prey);
		int nearer = 0;
		for (Crossed other : here) {
			if (other != body && (other.getTarget() instanceof PassiveEntity || other.squaredDistanceTo(journey.prey) < own && !other.hasForgone(journey.prey))) { nearer++; }
		}
		return nearer < bond.hunters();
	}

	/** Up to where it can be seen from close by. From there on it is a hunt like any other. */
	private void stalk(Journey journey, Crossed body, Walker walker, long now) {
		if (walker.resting) {
			this.camps.release(body);
			if (body.getCampRole().resident()) { return; }
			walker.resting = false;
		}
		BlockPos at = journey.prey.getBlockPos();
		if (walker.to == null || !walker.to.isWithinDistance(at, 4.0D) || now - walker.since > 200L) {
			walker.to = at;
			walker.since = now;
			body.setRoamDestination(at, 1.0D);
		}
	}

	// ---------------------------------------------------------------- a break

	private void rest(PopulationGroup group, Journey journey, Bond bond, List<Crossed> idle, Vec3d middle, long now) {
		if (idle.isEmpty()) { return; }
		// Arrived, they go through the place, spread out. Any other stop is a break.
		boolean searching = group.objective() == GroupObjective.ROAM && !journey.onTheWay;
		if (journey.halt == null || !journey.halt.middle().isInRange(middle, 64.0D)) { journey.halt = halt(idle, middle, bond); }
		if (journey.halt.searching() != searching) {
			journey.halt = searching ? new CampLife.Halt(journey.halt.middle(), journey.halt.logs(), 2.0D * bond.camp(), true) : halt(idle, middle, bond);
		}
		List<Crossed> there = new ArrayList<>();
		for (Crossed body : idle) {
			Walker walker = this.walkers.get(body.getUuid());
			if (body.getTarget() == null && body.isTouchingWater()) {
				// Out of the water first. Nobody takes a break in there.
				this.camps.release(body);
				if (walker.to == null || near(body, walker.to) || now - walker.since > BEARING_TICKS) {
					walker.to = this.director.ashore(walker.to == null ? body.getPos() : journey.halt.middle());
					walker.since = now;
				}
				if (walker.to != null) { body.setRoamDestination(walker.to, 1.0D); }
				continue;
			}
			if (body.getTarget() == null && !body.getPos().isInRange(journey.halt.middle(), journey.halt.radius() + 16.0D)) {
				this.camps.release(body);
				this.director.catchUp(group, body, journey.halt.middle().x, journey.halt.middle().z);
				continue;
			}
			walker.resting = true;
			walker.to = null;
			there.add(body);
		}
		this.camps.takeBreak(group, journey.halt, there, now);
	}

	/** Somewhere near that is dry and level, best of all where there is a log to sit on or a few trees around. */
	private CampLife.Halt halt(List<Crossed> here, Vec3d middle, Bond bond) {
		BlockPos shore = surface(middle.x, middle.y, middle.z) != null ? null : this.director.ashore(middle);
		if (shore != null) { middle = Vec3d.ofBottomCenter(shore); }
		BlockPos best = BlockPos.ofFloored(middle);
		double most = -Double.MAX_VALUE;
		List<BlockPos> seats = List.of();
		for (int look = 0; look < 9; look++) {
			double angle = random().nextDouble() * Math.PI * 2.0D;
			double off = look == 0 ? 0.0D : 4.0D + random().nextDouble() * 12.0D;
			BlockPos at = surface(middle.x + Math.cos(angle) * off, middle.y, middle.z + Math.sin(angle) * off);
			if (at == null) { continue; }
			double worth = -0.03D * off;
			int trees = 0;
			for (int i = 0; i < 12; i++) {
				double turn = i * Math.PI / 6.0D;
				double out = (i & 1) == 0 ? 0.5D * bond.camp() : bond.camp();
				BlockPos round = surface(at.getX() + Math.cos(turn) * out, at.getY(), at.getZ() + Math.sin(turn) * out);
				worth -= round == null ? 0.35D : Math.min(4, Math.abs(round.getY() - at.getY())) * 0.12D;
				if (round != null && !this.world.isSkyVisible(round.up())) { trees++; }
			}
			worth += trees == 0 ? 0.0D : trees < 9 ? 0.5D : 0.2D;
			List<BlockPos> logs = logs(at, (int) Math.ceil(bond.camp()));
			worth += Math.min(3, logs.size()) * 0.5D;
			if (worth > most) {
				most = worth;
				best = at;
				seats = logs;
			}
		}
		return new CampLife.Halt(Vec3d.ofBottomCenter(best), seats, bond.camp(), false);
	}

	private BlockPos surface(double x, double y, double z) {
		if (!this.world.isChunkLoaded(ChunkPos.toLong(BlockPos.ofFloored(x, y, z)))) { return null; }
		BlockPos at = this.director.ground(x, y, z);
		return at == null || !this.world.getFluidState(at).isEmpty() ? null : at;
	}

	/** Trunks that lie on the ground, or what is left of a felled tree: one block high, with nothing on top. */
	private List<BlockPos> logs(BlockPos middle, int reach) {
		List<BlockPos> logs = new ArrayList<>();
		if (!this.world.isRegionLoaded(middle.add(-reach, 0, -reach), middle.add(reach, 0, reach))) { return logs; }
		BlockPos.Mutable at = new BlockPos.Mutable();
		for (int dx = -reach; dx <= reach && logs.size() < 8; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				int x = middle.getX() + dx;
				int z = middle.getZ() + dz;
				at.set(x, this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
				if (Math.abs(at.getY() - middle.getY()) > 2) { continue; }
				BlockState state = this.world.getBlockState(at);
				if (state.isIn(BlockTags.LOGS)) { logs.add(at.toImmutable()); }
			}
		}
		return logs;
	}

	/** For a look behind the scenes. */
	String describe(Crossed body) {
		Walker walker = this.walkers.get(body.getUuid());
		return walker == null ? "" : walker.resting ? "RESTING" : walker.to == null ? "WAITING" : walker.blocked > 0 ? "HELD UP " + walker.blocked : "WALKING";
	}
}
