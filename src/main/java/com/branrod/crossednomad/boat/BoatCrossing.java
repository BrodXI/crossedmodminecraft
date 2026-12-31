package com.branrod.crossednomad.boat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.branrod.crossednomad.boat.BoatCrossings.Errand;
import com.branrod.crossednomad.boat.BoatCrossings.Water;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.ChestBoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

/**
 * One group crossing water in boats, from the shore they leave to the one they walk on from. It belongs to all of them: it
 * knows who sits where and where they are going, and nobody in it is the leader. On foot {@link #objective} tells their
 * ordinary traversal where to go; in a boat {@link #strokes} works the oars.
 *
 * <p>It is not saved. Whoever sits in a boat after a restart starts a new one from there.</p>
 */
public final class BoatCrossing {
	public enum Phase { BOARDING, ROWING, ASHORE, OVER }

	/** As far as a player reaches. */
	private static final double REACH = 3.0D;
	/** To put one into the water. They stop up to a block short of where they were going to stand. */
	private static final double PUTS_IT = 4.2D;
	/** Whoever is not aboard by then is left to swim. */
	private static final int CHASE_BOARDING = 260, ROAD_BOARDING = 500;
	private static final int GATHERING = 260;
	private static final double SEAT_WITHIN = 24.0D;
	private static final int CHASE_RESCUE = 120, ROAD_RESCUE = 240;
	private static final double STROKES_AHEAD = 20.0D;
	private static final int LONGEST_SWIM = 2400;
	private static final double SIGHT = 80.0D;
	private static final int UNSEEN = 40;
	private static final int SEARCH = 1200, SWEEP = 220;
	private static final double LANE = 4.5D;

	private static final class Rider {
		final Crossed mob;
		Craft craft;
		/** Nobody gets in or out at the same moment as the others. */
		long acts = -1L;
		long overboard = -1L;
		boolean ashore;
		boolean dives;
		/** No seat for them anywhere. They make for the same shore as the boats. */
		boolean swims;

		Rider(Crossed mob) { this.mob = mob; }
	}

	private static final class Craft {
		BoatEntity boat;
		/** Lies on dry land. Somebody has to carry it to the water. */
		BoatEntity beached;
		Rider carrier;
		BlockPos launch;
		BlockPos stand;
		double lane;
		double lag;
		List<Vec3d> route = List.of();
		int leg;
		Vec3d routeTo;
		long routedAt = Long.MIN_VALUE / 2;
		Vec3d movedFrom;
		long movedAt;
		int held;
		boolean lands;
		Vec3d sweep;
		long sweptAt;
		int sweeps;
		long underneath = -1L;
		double gap;
		float heading;
		boolean onward;
	}

	private final ServerWorld world;
	private final int level;
	private final Vec3d home;
	private final List<Rider> riders = new ArrayList<>();
	private final List<Craft> crafts = new ArrayList<>();
	private Phase phase = Phase.BOARDING;
	private long since;
	private Vec3d goal;
	private PlayerEntity quarry;
	private boolean urgent;
	private Vec3d lastSeen;
	private long seenAt;
	private long searchUntil = -1L;
	private Vec3d gather;
	private BoatWaters waters;
	private boolean routed;
	private boolean dirty;

	/** @param water what lies ahead, or null for those who already sit in the given boats */
	BoatCrossing(ServerWorld world, int level, Errand errand, Water water, List<Crossed> company, List<BoatEntity> boats) {
		this.world = world;
		this.level = level;
		this.since = world.getTime();
		this.waters = BoatWaters.of(world, level);
		company.forEach(mob -> this.riders.add(new Rider(mob)));
		this.home = water == null ? company.get(0).getPos() : water.entry();
		if (errand != null) {
			this.quarry = errand.quarry();
			this.urgent = errand.urgent();
			if (this.urgent) { this.lastSeen = errand.to(); }
			this.seenAt = this.quarry == null || errand.to() != this.quarry.getPos() ? this.since - UNSEEN : this.since;
		}
		this.goal = errand == null ? this.home : water != null && water.ends() ? water.exit() : errand.to();
		if (water == null) {
			this.phase = Phase.ROWING;
			adopt(boats.get(0));
			this.riders.get(0).craft = this.crafts.get(0);
		} else {
			allot(boats);
		}
	}

	ServerWorld world() { return this.world; }
	boolean hasBoats() { return !this.crafts.isEmpty(); }
	void begin() { this.riders.forEach(rider -> rider.mob.setBoatCrossing(this)); }
	boolean uses(BoatEntity boat) { return this.crafts.stream().anyMatch(craft -> craft.boat == boat || craft.beached == boat); }

	public Phase phase() { return this.phase; }
	public boolean isChase() { return this.urgent; }
	public boolean isSearching() { return this.searchUntil >= 0L; }
	public List<BoatEntity> boats() { return this.crafts.stream().filter(craft -> craft.boat != null).map(craft -> craft.boat).toList(); }

	private Random random() { return this.world.getRandom(); }

	// ---------------------------------------------------------------- who sits where

	private static int seats(Craft craft) { return craft.boat == null ? 2 : BoatCrossings.seats(craft.boat); }

	private Craft adopt(BoatEntity boat) {
		Craft craft = new Craft();
		craft.boat = boat;
		craft.launch = boat == null ? null : boat.getBlockPos();
		craft.movedFrom = boat == null ? Vec3d.ZERO : boat.getPos();
		craft.movedAt = this.world.getTime();
		craft.lag = random().nextDouble() * 4.0D;
		this.crafts.add(craft);
		double middle = (this.crafts.size() - 1) / 2.0D;
		for (int i = 0; i < this.crafts.size(); i++) { this.crafts.get(i).lane = (i - middle) * LANE + (random().nextDouble() - 0.5D) * 2.0D; }
		return craft;
	}

	/** As few boats as will do: first those that lie in the water, then those on land, then their own. */
	private void allot(List<BoatEntity> lying) {
		int seats = this.crafts.stream().mapToInt(BoatCrossing::seats).sum();
		List<BoatEntity> beached = new ArrayList<>();
		for (BoatEntity boat : lying) {
			if (seats >= this.riders.size()) { break; }
			if (Math.abs(boat.getY() - this.level - 0.5D) > 1.0D || !this.waters.open(boat.getBlockX(), boat.getBlockZ())) {
				if (!(boat instanceof ChestBoatEntity)) { beached.add(boat); }
				continue;
			}
			adopt(boat);
			seats += BoatCrossings.seats(boat);
		}
		int wanted = (this.riders.size() - seats + 1) / 2;
		List<BlockPos[]> shore = wanted <= 0 ? List.of() : shore(wanted);
		int spot = 0;
		Set<Rider> carriers = new HashSet<>();
		this.crafts.forEach(craft -> carriers.add(craft.carrier));
		for (; wanted > 0 && !shore.isEmpty(); wanted--) {
			BoatEntity found = beached.isEmpty() ? null : beached.remove(0);
			BlockPos[] place = shore.get(spot++ % shore.size());
			Rider carrier = this.riders.stream().filter(rider -> !carriers.contains(rider) && rider.mob.getCarriedBoat().isEmpty() == (found != null))
					.min(Comparator.comparingDouble(rider -> rider.mob.squaredDistanceTo(found != null ? found.getPos() : Vec3d.ofCenter(place[0])))).orElse(null);
			if (carrier == null) {
				if (found == null) { break; }
				wanted++;
				continue;
			}
			carriers.add(carrier);
			Craft craft = adopt(null);
			craft.beached = found;
			craft.carrier = carrier;
			craft.launch = place[0];
			craft.stand = place[1];
		}
		seat();
	}

	/** Whoever carries a boat rides in it, the others get into the nearest one. */
	private void seat() {
		for (Rider rider : this.riders) {
			Craft in = craftOf(rider);
			if (in != null) { rider.craft = in; } else if (!this.crafts.contains(rider.craft)) { rider.craft = null; }
		}
		for (Craft craft : this.crafts) { if (craft.boat == null && craft.carrier != null) { craft.carrier.craft = craft; } }
		for (Rider rider : this.riders) {
			if (rider.craft != null && taken(rider.craft) <= seats(rider.craft)) { continue; }
			if (craftOf(rider) != null) { continue; }
			rider.craft = null;
			rider.craft = this.crafts.stream().filter(craft -> taken(craft) < seats(craft))
					.min(Comparator.comparingDouble(craft -> rider.mob.squaredDistanceTo(Vec3d.ofCenter(craft.launch)))).orElse(null);
		}
	}

	private int taken(Craft craft) {
		int strangers = craft.boat == null ? 0 : (int) craft.boat.getPassengerList().stream().filter(one -> this.riders.stream().noneMatch(rider -> rider.mob == one)).count();
		return strangers + (int) this.riders.stream().filter(rider -> rider.craft == craft).count();
	}

	private Craft craftOf(Rider rider) {
		if (!(rider.mob.getVehicle() instanceof BoatEntity boat)) { return null; }
		return this.crafts.stream().filter(craft -> craft.boat == boat).findFirst().orElse(null);
	}

	/** Places to put boats in, each with a spot beside it to stand on; or just the open water for those who are swimming already. */
	private List<BlockPos[]> shore(int wanted) {
		List<BlockPos[]> places = new ArrayList<>();
		BlockPos entry = BlockPos.ofFloored(this.home.x, this.level, this.home.z);
		// Whoever is swimming already does not go back for it.
		boolean swimming = this.riders.stream().allMatch(rider -> rider.mob.isTouchingWater());
		for (int out = 0; !swimming && out <= 14 && places.size() < wanted; out++) {
			for (int dx = -out; dx <= out && places.size() < wanted; dx++) {
				for (int dz = -out; dz <= out && places.size() < wanted; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != out) { continue; }
					BlockPos spot = entry.add(dx, 0, dz);
					if (!this.waters.floats(spot.getX(), spot.getZ()) || places.stream().anyMatch(place -> place[0].isWithinDistance(spot, 3.5D))) { continue; }
					BlockPos stand = stand(spot);
					if (stand != null) { places.add(new BlockPos[] {spot, stand}); }
				}
			}
		}
		if (!places.isEmpty()) { return places; }
		for (Rider rider : this.riders) {
			BlockPos spot = new BlockPos(rider.mob.getBlockX(), this.level, rider.mob.getBlockZ());
			if (rider.mob.isTouchingWater() && this.waters.floats(spot.getX(), spot.getZ()) && places.stream().noneMatch(place -> place[0].isWithinDistance(spot, 3.0D))) {
				places.add(new BlockPos[] {spot, spot});
			}
		}
		return places;
	}

	private BlockPos stand(BlockPos water) {
		for (BlockPos at : BlockPos.iterateOutwards(water.up(), 2, 1, 2)) {
			if (this.world.getFluidState(at).isEmpty() && CrossedNavigationHelper.isValidGroundPos(this.world, at)) { return at.toImmutable(); }
		}
		return null;
	}

	// ---------------------------------------------------------------- every tick

	/** False when it is over. */
	boolean tick() {
		long now = this.world.getTime();
		this.waters = BoatWaters.of(this.world, this.level);
		this.routed = false;
		for (Rider rider : List.copyOf(this.riders)) {
			Crossed mob = rider.mob;
			if (mob.isRemoved() || !mob.isAlive() || mob.getWorld() != this.world || mob.getBoatCrossing() != this) {
				this.riders.remove(rider);
				if (mob.getBoatCrossing() == this) { mob.setBoatCrossing(null); }
				this.dirty = true;
			}
		}
		for (Craft craft : List.copyOf(this.crafts)) {
			boolean gone = craft.boat != null && craft.boat.isRemoved() || craft.beached != null && (craft.beached.isRemoved() || craft.beached.hasPassengers())
					|| craft.boat == null && !this.riders.contains(craft.carrier);
			if (gone) {
				this.crafts.remove(craft);
				this.dirty = true;
			}
		}
		if (this.riders.isEmpty()) { return finish(); }
		watch(now);
		switch (this.phase) {
			case BOARDING -> board(now);
			case ROWING -> row(now);
			case ASHORE -> gather(now);
			case OVER -> { }
		}
		return this.phase != Phase.OVER || finish();
	}

	private boolean finish() {
		for (Rider rider : List.copyOf(this.riders)) { release(rider, 60); }
		this.phase = Phase.OVER;
		return false;
	}

	/** They are on their own again. After a player they carry on looking where that was seen last. */
	private void release(Rider rider, int again) {
		this.riders.remove(rider);
		if (rider.mob.getBoatCrossing() != this) { return; }
		rider.mob.setBoatCrossing(null);
		rider.mob.lookForBoatsAgainIn(again);
		if (rider.mob.hasVehicle()) { rider.mob.stopRiding(); }
		if (this.urgent && this.lastSeen != null && rider.mob.getTarget() == null && !rider.mob.hasActiveLastKnownTargetSearch()) {
			rider.mob.startLastKnownTargetSearch(BlockPos.ofFloored(this.lastSeen));
		}
	}

	private void enter(Phase next, long now) {
		this.phase = next;
		this.since = now;
		for (Rider rider : this.riders) { rider.acts = -1L; }
	}

	/** Whether any of them has the player in sight. They all know where that is, since the ones who see them point. */
	private void watch(long now) {
		if (now % 5 != 0) {
			if (this.quarry != null && now - this.seenAt < 5L) { this.lastSeen = this.quarry.getPos(); }
			return;
		}
		if (this.quarry == null || !this.riders.get(0).mob.isValidLiveTarget(this.quarry)) {
			this.quarry = null;
			for (Rider rider : this.riders) {
				if (rider.mob.getTarget() instanceof PlayerEntity player) {
					this.quarry = player;
					this.urgent = true;
					break;
				}
			}
			if (this.quarry == null) { return; }
		}
		boolean seen = false;
		for (Rider rider : this.riders) {
			if (rider.mob.isInRange(this.quarry, SIGHT) && rider.mob.getVisibilityCache().canSee(this.quarry)) {
				seen = true;
				break;
			}
		}
		if (seen) {
			this.lastSeen = this.quarry.getPos();
			this.seenAt = now;
			this.searchUntil = -1L;
			for (Rider rider : this.riders) {
				if (rider.mob.getTarget() != this.quarry && rider.mob.isInRange(this.quarry, 24.0D) && rider.mob.canSee(this.quarry)) { rider.mob.setTarget(this.quarry); }
			}
		}
	}

	private boolean seesQuarry(long now) { return this.quarry != null && now - this.seenAt < UNSEEN; }

	// ---------------------------------------------------------------- getting in

	private void board(long now) {
		if (this.dirty) {
			this.dirty = false;
			allot(BoatCrossings.lyingAbout(this.world, this.home));
		}
		for (Rider rider : List.copyOf(this.riders)) {
			// They set out at once, since it takes them longer.
			if (rider.craft == null) { swim(rider, now); }
		}
		int seated = (int) this.riders.stream().filter(rider -> rider.craft != null).count();
		if (this.crafts.isEmpty() || seated == 0) {
			this.phase = Phase.OVER;
			return;
		}
		if (this.urgent && (now - this.since) % 20 == 19 && !stillAcross()) {
			callOff(now);
			return;
		}
		int aboard = 0;
		for (Rider rider : this.riders) {
			if (craftOf(rider) != null) { aboard++; } else if (rider.craft != null) { getIn(rider, now); }
		}
		for (Craft craft : this.crafts) { pushOff(craft); }
		boolean late = now - this.since > (this.urgent ? CHASE_BOARDING : ROAD_BOARDING);
		if (aboard < seated && !late) { return; }
		if (aboard * 2 < seated) {
			callOff(now);
			return;
		}
		for (Rider rider : List.copyOf(this.riders)) { if (craftOf(rider) == null && !rider.swims) { swim(rider, now); } }
		this.crafts.removeIf(craft -> craft.boat == null || !craft.boat.hasPassengers());
		enter(Phase.ROWING, now);
		for (Craft craft : this.crafts) {
			craft.movedFrom = craft.boat.getPos();
			craft.movedAt = now;
		}
	}

	/** The player may have come back meanwhile. */
	private boolean stillAcross() {
		Vec3d out = this.goal.subtract(this.home).multiply(1.0D, 0.0D, 1.0D).normalize();
		return this.lastSeen.subtract(this.home).dotProduct(out) > 4.0D;
	}

	private void callOff(long now) {
		if (this.urgent) {
			this.phase = Phase.OVER;
			return;
		}
		for (Rider rider : this.riders) { rider.mob.stopRiding(); }
		this.gather = this.riders.get(0).mob.getPos();
		this.riders.forEach(rider -> {
			rider.ashore = true;
			rider.mob.lookForBoatsAgainIn(1200);
		});
		enter(Phase.ASHORE, now);
	}

	private void getIn(Rider rider, long now) {
		Crossed mob = rider.mob;
		Craft craft = rider.craft;
		// Whoever is in the middle of a jump or lays a block finishes that first.
		if (!mob.getTraversalGoal().canStop() || !mob.isOnGround() && !mob.isTouchingWater()) { return; }
		if (craft.beached != null && craft.carrier == rider) {
			if (reaches(mob, craft.beached) && mob.takeBoat(craft.beached)) { craft.beached = null; }
			return;
		}
		if (craft.boat == null) {
			if (craft.carrier == rider && near(mob.getPos(), Vec3d.ofCenter(craft.launch), PUTS_IT) && hasActed(rider, now, 8)) {
				craft.boat = put(mob, craft.launch);
				if (craft.boat != null) { rider.acts = -1L; }
			}
			return;
		}
		if (reaches(mob, craft.boat) && hasActed(rider, now, 14)) {
			mob.setSneaking(false);
			if (mob.startRiding(craft.boat)) { rider.acts = -1L; }
		}
	}

	private boolean hasActed(Rider rider, long now, int slowest) {
		if (rider.acts < 0L) { rider.acts = now + 3L + random().nextInt(slowest); }
		return now >= rider.acts;
	}

	private static boolean reaches(Crossed mob, BoatEntity boat) { return reaches(mob.getEyePos(), boat, REACH); }

	private static boolean reaches(Vec3d eyes, BoatEntity boat, double reach) { return boat.getBoundingBox().squaredMagnitude(eyes) <= reach * reach; }

	private static boolean near(Vec3d one, Vec3d other, double range) { return other.subtract(one).horizontalLengthSquared() <= range * range; }

	/** Out of their pack and into the water. The one in the pack is gone then. */
	private BoatEntity put(Crossed mob, BlockPos at) {
		for (int[] off : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			if (!this.waters.floats(at.getX() + off[0], at.getZ() + off[1])) { continue; }
			ItemStack stack = mob.getCarriedBoat();
			BoatEntity boat = new BoatEntity(this.world, at.getX() + off[0] + 0.5D, this.level + 0.9D, at.getZ() + off[1] + 0.5D);
			for (BoatEntity.Type type : BoatEntity.Type.values()) {
				boat.setVariant(type);
				if (stack.isOf(boat.asItem())) { break; }
			}
			boat.setYaw(bearing(boat.getPos(), this.goal));
			boat.setCustomName(stack.get(net.minecraft.component.DataComponentTypes.CUSTOM_NAME));
			if (!this.world.isSpaceEmpty(boat, boat.getBoundingBox()) || !this.world.spawnEntity(boat)) { continue; }
			mob.setCarriedBoat(ItemStack.EMPTY, false);
			mob.getLookControl().lookAt(boat);
			mob.swingHand(Hand.MAIN_HAND);
			this.world.playSound(null, boat.getBlockPos(), SoundEvents.ENTITY_BOAT_PADDLE_WATER, SoundCategory.HOSTILE, 1.0F, 0.8F);
			return boat;
		}
		return null;
	}

	/** A full boat makes room for the next one and waits a little way out. */
	private void pushOff(Craft craft) {
		craft.onward = false;
		if (craft.boat == null || this.crafts.size() < 2 || this.riders.stream().anyMatch(rider -> rider.craft == craft && rider.mob.getVehicle() != craft.boat)) { return; }
		Vec3d way = new Vec3d(this.goal.x - this.home.x, 0.0D, this.goal.z - this.home.z).normalize();
		Vec3d out = Vec3d.ofCenter(craft.launch).add(way.multiply(5.0D));
		if (!this.waters.clear(craft.boat.getPos(), out) || near(craft.boat.getPos(), out, 2.0D)) { return; }
		steer(craft, out, true);
	}

	// ---------------------------------------------------------------- on the water

	private void row(long now) {
		for (Rider rider : List.copyOf(this.riders)) {
			Craft in = craftOf(rider);
			if (in != null) {
				rider.craft = in;
				rider.overboard = -1L;
				rider.dives = false;
			} else if (!rider.ashore) { overboard(rider, now); }
		}
		if (this.riders.isEmpty()) {
			this.phase = Phase.OVER;
			return;
		}
		if (this.riders.stream().allMatch(rider -> rider.ashore || rider.swims)) {
			if (this.gather == null) { this.gather = this.riders.stream().filter(rider -> rider.ashore).findFirst().map(rider -> rider.mob.getPos()).orElse(this.goal); }
			if (this.urgent) { this.phase = Phase.OVER; } else { enter(Phase.ASHORE, now); }
			return;
		}
		search(now);
		List<Craft> afloat = this.crafts.stream().filter(craft -> craft.boat != null && craft.boat.hasPassengers()).toList();
		if (afloat.isEmpty()) { return; }
		Vec3d middle = Vec3d.ZERO;
		for (Craft craft : afloat) { middle = middle.add(craft.boat.getPos().multiply(1.0D / afloat.size())); }
		for (Craft craft : afloat) {
			craft.onward = false;
			if (craft.lands) { getOut(craft, now); } else { navigate(craft, afloat, middle, now); }
		}
	}

	/** Where that boat is wanted right now. */
	private Vec3d destination(Craft craft, long now) {
		if (this.lastSeen != null && this.urgent) {
			if (craft.sweep != null && this.searchUntil >= 0L) { return craft.sweep; }
			return this.lastSeen;
		}
		return this.goal;
	}

	private void navigate(Craft craft, List<Craft> afloat, Vec3d middle, long now) {
		BoatEntity boat = craft.boat;
		Vec3d at = boat.getPos();
		Rider swimmer = this.riders.stream().filter(rider -> rider.craft == craft && rider.overboard >= 0L && !rider.dives).findFirst().orElse(null);
		if (swimmer != null) {
			// Somebody is on their way to a seat in here. They come up to them and hold still.
			steer(craft, swimmer.mob.getPos(), !near(at, swimmer.mob.getPos(), 5.0D) && this.waters.clear(at, swimmer.mob.getPos()));
			craft.movedAt = now;
			return;
		}
		Vec3d to = destination(craft, now);
		boolean afterPlayer = this.urgent && this.quarry != null && this.searchUntil < 0L && this.quarry.getPos().isInRange(to, 6.0D);
		boolean wet = this.waters.open(MathHelper.floor(to.x), MathHelper.floor(to.z)) || afterPlayer && (this.quarry.isTouchingWater() || this.quarry.getVehicle() instanceof BoatEntity);
		if (afterPlayer && wet && near(at, to, 9.0D) && strike(craft, to, now)) { return; }
		if (!wet) { to = to.add(across(at, to).multiply(craft.lane)); }
		if (!route(craft, at, to, wet, now)) { return; }
		while (craft.leg < craft.route.size() - 1 && near(at, craft.route.get(craft.leg), 3.0D)) { craft.leg++; }
		boolean last = craft.leg == craft.route.size() - 1;
		Vec3d next = craft.route.get(craft.leg);
		if (last && near(at, next, 2.2D)) {
			if (!wet || !this.urgent) { land(craft); }
			craft.movedAt = now;
			return;
		}
		if (!near(at, craft.movedFrom, 1.0D)) {
			craft.movedFrom = at;
			craft.movedAt = now;
			if (now % 100 == 0) { craft.held = 0; }
		} else if (now - craft.movedAt > 50L) {
			craft.movedAt = now;
			craft.routedAt = Long.MIN_VALUE / 2;
			craft.routeTo = null;
			// Up against a bank that is not the one they wanted, or in some corner. On foot there is always a way.
			if (++craft.held >= 4) { land(craft); }
		}
		Vec3d way = new Vec3d(next.x - at.x, 0.0D, next.z - at.z);
		double left = way.length();
		way = way.multiply(1.0D / Math.max(0.01D, left));
		Vec3d side = new Vec3d(-way.z, 0.0D, way.x);
		double drift = Math.sin((now + craft.lag * 400.0D) / 60.0D) * 0.8D;
		double aside = at.subtract(middle).dotProduct(side);
		double shift = left < 10.0D ? 0.0D : MathHelper.clamp(craft.lane + drift - aside, -4.0D, 4.0D);
		for (Craft other : afloat) {
			Vec3d apart = at.subtract(other.boat.getPos());
			if (other != craft && apart.horizontalLengthSquared() < 9.0D) { shift += apart.dotProduct(side) >= 0.0D ? 2.5D : -2.5D; }
		}
		Vec3d aim = at.add(way.multiply(Math.min(left, 8.0D))).add(side.multiply(shift));
		if (!this.waters.clear(at, aim)) { aim = next; }
		// Whoever is far ahead of the others lets the boat run for a moment. Close behind a player nobody does.
		double ahead = at.subtract(middle).dotProduct(way);
		boolean waits = afloat.size() > 1 && ahead > 4.0D + craft.lag && !(afterPlayer && near(at, to, 24.0D));
		steer(craft, aim, !waits);
	}

	private static Vec3d across(Vec3d from, Vec3d to) {
		Vec3d way = new Vec3d(to.x - from.x, 0.0D, to.z - from.z).normalize();
		return new Vec3d(-way.z, 0.0D, way.x);
	}

	/** One search for a way each tick for all of them. Straight ahead costs next to nothing. */
	private boolean route(Craft craft, Vec3d at, Vec3d to, boolean wet, long now) {
		boolean fresh = craft.routeTo != null && craft.routeTo.isInRange(to, wet && this.urgent ? 3.0D : 6.0D);
		if (fresh && now - craft.routedAt < 200L || !craft.route.isEmpty() && now - craft.routedAt < 10L) { return !craft.route.isEmpty(); }
		Vec3d water = this.waters.landing(to, at);
		if (water != null && craft.held == 0 && this.waters.clear(at, water)) {
			craft.route = List.of(water);
		} else if (this.routed || now - craft.routedAt < 20L) {
			return !craft.route.isEmpty();
		} else {
			this.routed = true;
			craft.route = this.waters.route(at, water == null ? to : water);
		}
		craft.leg = 0;
		craft.routeTo = to;
		craft.routedAt = now;
		if (craft.route.isEmpty()) { land(craft); }
		return !craft.route.isEmpty();
	}

	/** Beside a player in the water: near enough to strike, and not over their head. True if that is all there is to steer for. */
	private boolean strike(Craft craft, Vec3d to, long now) {
		Vec3d at = craft.boat.getPos();
		boolean deep = this.quarry.getEyeY() < this.level - 1.0D;
		if (!deep) {
			craft.underneath = -1L;
		} else if (near(at, to, 5.0D)) {
			if (craft.underneath < 0L) { craft.underneath = now; }
			if (now - craft.underneath > 50L) {
				// Down there no blade reaches them. Whoever can swim goes in after them and comes back for the seat later.
				for (Rider rider : this.riders) {
					if (rider.craft == craft && rider.mob.getVehicle() == craft.boat && rider.mob.isStrongSwimmer() && !rider.mob.isHoldingRangedWeapon()) {
						rider.mob.stopRiding();
						rider.dives = true;
						rider.overboard = now;
					}
				}
			}
		}
		if (!this.waters.clear(at, to)) { return false; }
		// How fast it comes nearer decides when to ship the oars: a boat runs on for a good while.
		double gap = to.subtract(at).horizontalLength();
		double closing = Math.max(0.0D, craft.gap - gap);
		craft.gap = gap;
		craft.movedAt = now;
		// Whoever has an archer aboard leaves the blades to the others and stays at a distance.
		boolean shoots = !this.quarry.isSubmergedInWater() && this.crafts.stream().anyMatch(other -> other.boat != null && !archer(other)) && archer(craft);
		if (shoots) {
			// From behind the others there is no clear shot, from the side there is.
			Vec3d side = across(at, to).multiply(craft.lane < 0.0D ? -6.5D : 6.5D);
			for (Vec3d spot : new Vec3d[] {to.add(side), to.subtract(side)}) {
				if (!this.waters.clear(at, spot)) { continue; }
				steer(craft, spot, !near(at, spot, 2.5D));
				return true;
			}
		}
		steer(craft, to, gap > (shoots ? 7.0D : 1.1D) + closing * 6.0D);
		return true;
	}

	private boolean archer(Craft craft) { return this.riders.stream().anyMatch(rider -> rider.mob.getVehicle() == craft.boat && rider.mob.canUseRangedAttack()); }

	private void steer(Craft craft, Vec3d to, boolean onward) {
		craft.heading = bearing(craft.boat.getPos(), to);
		craft.onward = onward;
	}

	private static float bearing(Vec3d from, Vec3d to) { return (float) Math.toDegrees(Math.atan2(from.x - to.x, to.z - from.z)); }

	Strokes strokes(BoatEntity boat, float spin) {
		for (Craft craft : this.crafts) {
			if (craft.boat != boat) { continue; }
			if (this.phase == Phase.ASHORE || !craft.onward) { return Strokes.REST; }
			return Strokes.toward(MathHelper.wrapDegrees(craft.heading - boat.getYaw()), spin, true);
		}
		return Strokes.REST;
	}

	/** Out of sight: they go where the player was seen last, and from there each boat looks somewhere else. */
	private void search(long now) {
		if (!this.urgent || this.lastSeen == null || seesQuarry(now)) { return; }
		if (this.searchUntil < 0L) {
			boolean there = this.crafts.stream().anyMatch(craft -> craft.boat != null && craft.boat.hasPassengers() && near(craft.boat.getPos(), this.lastSeen, 8.0D));
			if (!there || !this.waters.open(MathHelper.floor(this.lastSeen.x), MathHelper.floor(this.lastSeen.z))) { return; }
			this.searchUntil = now + SEARCH;
		}
		if (now >= this.searchUntil) {
			giveUp();
			return;
		}
		for (int i = 0; i < this.crafts.size(); i++) {
			Craft craft = this.crafts.get(i);
			if (craft.boat == null || craft.sweep != null && !near(craft.boat.getPos(), craft.sweep, 4.0D) && now - craft.sweptAt < SWEEP) { continue; }
			craft.sweptAt = now;
			craft.sweep = null;
			for (int look = 0; look < 8 && craft.sweep == null; look++) {
				double angle = Math.PI * 2.0D * i / this.crafts.size() + craft.sweeps * 2.1D + look * 0.8D + random().nextDouble() * 0.5D;
				double out = Math.min(44.0D, 14.0D + craft.sweeps * 6.0D) * (1.0D - look * 0.08D);
				Vec3d spot = this.lastSeen.add(Math.cos(angle) * out, 0.0D, Math.sin(angle) * out);
				if (this.waters.floats(spot)) { craft.sweep = spot; }
			}
			craft.sweeps++;
		}
	}

	/** Nothing to be found. Back to what they were doing, or else to the nearest land. */
	private void giveUp() {
		this.urgent = false;
		this.quarry = null;
		this.searchUntil = -1L;
		Vec3d from = this.riders.get(0).mob.getPos();
		for (Rider rider : this.riders) {
			if (rider.mob.getTarget() instanceof PlayerEntity player && !rider.mob.canSee(player)) { rider.mob.setTarget(null); }
			rider.mob.clearLastKnownTargetSearch();
		}
		Errand errand = BoatCrossings.errand(this.riders.get(0).mob);
		Water water = errand == null || errand.urgent() ? null : BoatCrossings.ahead(this.world, from, errand);
		this.goal = water != null && water.ends() ? water.exit() : nearestLand(from);
		this.lastSeen = null;
	}

	private Vec3d nearestLand(Vec3d from) {
		Vec3d best = this.home;
		double least = Double.MAX_VALUE;
		for (int i = 0; i < 16; i++) {
			double angle = i * Math.PI / 8.0D;
			Water water = BoatCrossings.ahead(this.world, from, new Errand(from.add(Math.cos(angle) * 150.0D, 0.0D, Math.sin(angle) * 150.0D), null, true));
			if (water != null && water.ends() && water.width() < least) {
				least = water.width();
				best = water.exit();
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- in the water without a boat

	private void overboard(Rider rider, long now) {
		Crossed mob = rider.mob;
		if (rider.swims) {
			reachesLand(rider, now);
			return;
		}
		if (rider.dives && this.quarry != null && mob.isInRange(this.quarry, 12.0D) && this.quarry.isTouchingWater()) { return; }
		if (rider.overboard < 0L || rider.dives) {
			rider.overboard = now;
			rider.dives = false;
			rider.craft = null;
			rider.acts = -1L;
		}
		if (!mob.isTouchingWater() && mob.isOnGround()) {
			// Washed up somewhere.
			rider.ashore = true;
			rider.craft = null;
			return;
		}
		if (now - rider.overboard > (this.urgent ? CHASE_RESCUE : ROAD_RESCUE)) {
			swim(rider, now);
			return;
		}
		if (rider.craft != null && (!this.crafts.contains(rider.craft) || rider.craft.lands || taken(rider.craft) > seats(rider.craft))) { rider.craft = null; }
		if (rider.craft == null) {
			rider.craft = this.crafts.stream().filter(craft -> craft.boat != null && !craft.lands && taken(craft) < seats(craft) && craft.boat.isInRange(mob, SEAT_WITHIN))
					.min(Comparator.comparingDouble(craft -> craft.boat.squaredDistanceTo(mob))).orElse(null);
		}
		if (rider.craft == null) {
			for (BoatEntity boat : now % 10 == 0 ? BoatCrossings.lyingAbout(this.world, mob.getPos()) : List.<BoatEntity>of()) {
				if (this.waters.open(boat.getBlockX(), boat.getBlockZ()) && Math.abs(boat.getY() - this.level - 0.5D) <= 1.0D) {
					rider.craft = adopt(boat);
					return;
				}
			}
			if (!mob.getCarriedBoat().isEmpty() && now - rider.overboard > 15L) {
				BoatEntity boat = put(mob, new BlockPos(mob.getBlockX(), this.level, mob.getBlockZ()));
				if (boat != null) { rider.craft = adopt(boat); }
			} else if (now - rider.overboard > 20L) { swim(rider, now); }
			return;
		}
		if (reaches(mob, rider.craft.boat) && hasActed(rider, now, 8) && mob.startRiding(rider.craft.boat)) { rider.acts = -1L; }
	}

	private void swim(Rider rider, long now) {
		if (this.urgent) {
			release(rider, 200);
			return;
		}
		rider.swims = true;
		rider.craft = null;
		rider.overboard = now;
	}

	private void reachesLand(Rider rider, long now) {
		if (rider.mob.isOnGround() && !rider.mob.isTouchingWater() && near(rider.mob.getPos(), this.goal, 14.0D)) {
			rider.ashore = true;
			rider.swims = false;
		} else if (this.urgent || now - rider.overboard > LONGEST_SWIM) { release(rider, 200); }
	}

	// ---------------------------------------------------------------- getting out

	private void land(Craft craft) {
		craft.lands = true;
		for (Rider rider : this.riders) { if (rider.craft == craft) { rider.acts = -1L; } }
	}

	private void getOut(Craft craft, long now) {
		for (Rider rider : List.copyOf(this.riders)) {
			if (rider.mob.getVehicle() != craft.boat || !hasActed(rider, now, 12)) { continue; }
			BlockPos dry = stand(new BlockPos(craft.boat.getBlockX(), this.level, craft.boat.getBlockZ()));
			// The game puts them down on the side they are looking at.
			if (dry != null) { rider.mob.setYaw(bearing(craft.boat.getPos(), Vec3d.ofCenter(dry))); }
			rider.mob.stopRiding();
			rider.ashore = true;
			if (this.gather == null) { this.gather = dry == null ? rider.mob.getPos() : Vec3d.ofBottomCenter(dry); }
			if (this.urgent) { release(rider, 60); }
		}
	}

	/** On the other side they wait for each other, and somebody takes the boats along. */
	private void gather(long now) {
		boolean over = this.urgent || now - this.since > GATHERING;
		for (Rider rider : List.copyOf(this.riders)) { if (rider.swims) { reachesLand(rider, now); } }
		boolean busy = false;
		for (Craft craft : List.copyOf(this.crafts)) {
			if (craft.boat == null || craft.boat instanceof ChestBoatEntity || craft.boat.hasPassengers()) {
				this.crafts.remove(craft);
				continue;
			}
			if (craft.carrier == null || !this.riders.contains(craft.carrier) || !craft.carrier.mob.getCarriedBoat().isEmpty()) {
				craft.carrier = this.riders.stream().filter(rider -> rider.mob.getCarriedBoat().isEmpty() && this.crafts.stream().noneMatch(other -> other != craft && other.carrier == rider))
						.min(Comparator.comparingDouble(rider -> rider.mob.squaredDistanceTo(craft.boat))).orElse(null);
			}
			if (craft.carrier == null) {
				this.crafts.remove(craft);
				continue;
			}
			busy = true;
			if (reaches(craft.carrier.mob, craft.boat) && hasActed(craft.carrier, now, 20) && craft.carrier.mob.takeBoat(craft.boat)) {
				craft.carrier.acts = -1L;
				this.crafts.remove(craft);
			}
		}
		if (over || !busy && this.riders.stream().allMatch(rider -> near(rider.mob.getPos(), this.gather, 9.0D) && !rider.mob.isTouchingWater())) {
			// Whoever is still in the water goes on to the shore. The others know best themselves how to wait for them.
			for (Rider rider : List.copyOf(this.riders)) { if (!rider.swims) { release(rider, 60); } }
			if (this.riders.isEmpty()) { this.phase = Phase.OVER; }
		}
	}

	// ---------------------------------------------------------------- for everybody else

	/** Whether they may get into that boat. The game would have anybody who touches one sit down in it. */
	public boolean expects(Crossed mob, BoatEntity boat) {
		return (this.phase == Phase.BOARDING || this.phase == Phase.ROWING)
				&& this.riders.stream().anyMatch(rider -> rider.mob == mob && rider.craft != null && rider.craft.boat == boat);
	}

	/** Where somebody on foot or in the water goes because of this, or null if they can go about their own business. */
	public TraversalObjective objective(Crossed mob) {
		Rider rider = this.riders.stream().filter(one -> one.mob == mob).findFirst().orElse(null);
		if (rider == null || mob.hasVehicle()) { return null; }
		BlockPos to = null;
		double arrival = 1.0D;
		if (rider.swims) {
			Vec3d way = this.goal.subtract(mob.getPos()).multiply(1.0D, 0.0D, 1.0D);
			to = BlockPos.ofFloored(way.length() <= STROKES_AHEAD ? this.goal : mob.getPos().add(way.normalize().multiply(STROKES_AHEAD))).withY(way.length() <= STROKES_AHEAD ? this.level + 1 : this.level);
			arrival = 4.0D;
		} else if (this.phase == Phase.BOARDING && rider.craft != null) {
			Craft craft = rider.craft;
			to = craft.beached != null && craft.carrier == rider ? craft.beached.getBlockPos()
					: craft.boat != null ? beside(craft.boat) : craft.stand;
		} else if (this.phase == Phase.ROWING && rider.ashore || this.phase == Phase.ASHORE) {
			if (this.urgent) { return null; }
			Craft mine = this.phase != Phase.ASHORE ? null : this.crafts.stream().filter(craft -> craft.carrier == rider && craft.boat != null).findFirst().orElse(null);
			to = mine != null ? beside(mine.boat) : this.gather == null ? null : BlockPos.ofFloored(this.gather);
			arrival = mine != null ? 1.0D : 16.0D;
		} else if (this.phase == Phase.ROWING && !rider.dives && rider.craft != null && rider.craft.boat != null) {
			to = rider.craft.boat.getBlockPos();
		}
		return to == null ? null : new TraversalObjective(TraversalObjective.Kind.ACTIVITY, null, this.world.getRegistryKey(), to, null,
				this.urgent ? mob.getTraversalPursuitSpeed() : 1.0D, arrival, false);
	}

	private BlockPos beside(BoatEntity boat) {
		BlockPos stand = stand(new BlockPos(boat.getBlockX(), this.level, boat.getBlockZ()));
		return stand != null && reaches(Vec3d.ofBottomCenter(stand).add(0.0D, 1.62D, 0.0D), boat, REACH - 0.6D) ? stand : boat.getBlockPos();
	}
}
