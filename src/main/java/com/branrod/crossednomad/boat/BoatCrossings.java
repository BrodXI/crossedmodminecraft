package com.branrod.crossednomad.boat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.Outcry;
import com.branrod.crossednomad.entity.ai.CrossedShoreRoute;
import com.branrod.crossednomad.population.PopulationDirector;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.ChestBoatEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.ChunkStatus;

/**
 * Whether water in somebody's way is worth a boat. Anyone of a group may notice it; whoever does thinks for all of them that
 * are there, so nobody has to lead. The crossing itself is a {@link BoatCrossing}.
 */
public final class BoatCrossings {
	static final int NARROWEST = 12;
	private static final int FARTHEST = 160;
	/** They think about it once the water is this near. */
	private static final double AT_THE_SHORE = 24.0D;
	private static final int LOOK_EVERY = 20;
	/** Ticks for a block, measured: at the oars, running, and swimming by {@link #swimTicks}. */
	static final double ROW_TICKS = 2.6D, RUN_TICKS = 4.0D;
	/** Getting the boats out, getting in, and getting out again. */
	private static final double FUSS_TICKS = 100.0D;
	private static final double CHASE_COMPANY = 32.0D, ROAD_COMPANY = 48.0D;
	static final double BOATS_WITHIN = 24.0D;

	private static final Map<ServerWorld, List<BoatCrossing>> UNDER_WAY = new HashMap<>();

	private BoatCrossings() { }

	public static void register() {
		ServerTickEvents.END_WORLD_TICK.register(BoatCrossings::tick);
		ServerWorldEvents.UNLOAD.register((server, world) -> UNDER_WAY.remove(world));
	}

	private static void tick(ServerWorld world) {
		List<BoatCrossing> all = UNDER_WAY.get(world);
		if (all == null) { return; }
		all.removeIf(crossing -> !crossing.tick());
		if (all.isEmpty()) { UNDER_WAY.remove(world); }
	}

	/** What the rower of that boat does in this tick. */
	public static Strokes strokes(BoatEntity boat, Crossed rower, float spin) {
		BoatCrossing crossing = rower.getBoatCrossing();
		return crossing == null ? Strokes.REST : crossing.strokes(boat, spin);
	}

	/** Where they want to get to, and whether it is after a player. */
	record Errand(Vec3d to, PlayerEntity quarry, boolean urgent) { }

	/** How much farther a player in open water may get before they are caught. */
	private static final double GETS_AWAY = 40.0D;

	static Errand errand(Crossed mob) {
		if (mob.getTarget() instanceof PlayerEntity player) { return new Errand(player.getPos(), player, true); }
		if (mob.getTarget() != null) { return null; }
		if (mob.hasActiveLastKnownTargetSearch()) { return new Errand(Vec3d.ofBottomCenter(mob.getLastKnownTargetPos()), mob.getSearchedPlayer(), true); }
		BlockPos to = mob.hasActiveHuntingPartyInvestigation() && !mob.hasMarkedHuntingPartyInvestigationReached() ? mob.getHuntingPartyInvestigationTarget() : PopulationDirector.heading(mob);
		if (to == null) { to = mob.getRoamDestination(); }
		return to == null ? null : new Errand(Vec3d.ofBottomCenter(to), null, false);
	}

	/** Every tick for everybody; it hardly ever gets past the first lines. */
	public static void consider(Crossed mob) {
		if ((mob.age + mob.getId()) % LOOK_EVERY != 0 || mob.getBoatCrossing() != null || !(mob.getWorld() instanceof ServerWorld world)) { return; }
		boolean aboard = mob.getVehicle() instanceof BoatEntity;
		if (!aboard && (mob.hasVehicle() || mob.isOnFire() || mob.age < mob.getNextBoatLook())) { return; }
		Errand errand = errand(mob);
		if (aboard) {
			// Left over from before the world was closed. They go on, or get out.
			start(new BoatCrossing(world, MathHelper.floor(mob.getVehicle().getY() + 0.3D), errand, null, List.of(mob), List.of((BoatEntity) mob.getVehicle())));
			return;
		}
		if (errand == null || errand.quarry() == null && mob.getCampRole().resident()) { return; }
		Water water = ahead(world, mob.getPos(), errand);
		if (water == null) { return; }
		List<Crossed> company = company(world, mob, errand, water);
		if (company == null) { return; }
		List<BoatEntity> boats = lyingAbout(world, water.entry());
		int seats = boats.stream().mapToInt(BoatCrossings::seats).sum() + 2 * (int) company.stream().filter(one -> !one.getCarriedBoat().isEmpty()).count();
		// With seats for less than half of them they would rather stay together.
		if (seats == 0 || !errand.urgent() && seats * 2 < company.size() || !worthIt(mob, errand, water, company)) {
			company.forEach(one -> one.lookForBoatsAgainIn(errand.urgent() ? 40 : 200));
			return;
		}
		BoatCrossing crossing = new BoatCrossing(world, water.level(), errand, water, company, boats);
		if (crossing.hasBoats()) { start(crossing); } else { company.forEach(one -> one.lookForBoatsAgainIn(200)); }
	}

	private static void start(BoatCrossing crossing) {
		crossing.begin();
		UNDER_WAY.computeIfAbsent(crossing.world(), ignored -> new ArrayList<>()).add(crossing);
	}

	/** Faster than swimming, and than walking round if there is a way round. */
	private static boolean worthIt(Crossed mob, Errand errand, Water water, List<Crossed> company) {
		double walk = 0.0D, swim = 0.0D, width = water.width();
		if (errand.quarry() != null && !water.ends()) {
			// Out there the player goes on swimming away from them.
			Vec3d way = errand.to().subtract(mob.getPos()).multiply(1.0D, 0.0D, 1.0D).normalize();
			Water beyond = ahead((ServerWorld) mob.getWorld(), errand.to(), new Errand(errand.to().add(way.multiply(GETS_AWAY)), null, true));
			if (beyond != null) { width += beyond.width(); }
		}
		for (Crossed one : company) {
			double there = one.getPos().subtract(water.entry()).horizontalLength() * RUN_TICKS;
			walk = Math.max(walk, there);
			swim = Math.max(swim, there + width * swimTicks(one, errand.urgent()));
		}
		double boat = walk + FUSS_TICKS + width * ROW_TICKS;
		if (errand.quarry() != null && width == water.width()) { swim = Math.min(swim, CrossedShoreRoute.ticksTo(mob, errand.quarry())); }
		if (boat >= swim * 0.9D) { return false; }
		if (!water.ends() || mob.isTouchingWater()) { return true; }
		Path round = CrossedNaturalPathProbe.findFreshPathTo(mob, BlockPos.ofFloored(water.exit()), 2);
		if (round == null || !round.reachesTarget() || round.getLength() * RUN_TICKS > boat) { return true; }
		for (int i = 0; i < round.getLength(); i++) {
			if (mob.getWorld().getFluidState(round.getNodePos(i)).isIn(FluidTags.WATER)) { return true; }
		}
		return false;
	}

	/** Measured in {@code BoatGameTests}. */
	static double swimTicks(Crossed one, boolean chase) { return one.isStrongSwimmer() ? 5.7D : chase ? 29.0D : 10.0D; }

	/** Those who go along. Null while one of them is still busy with something else and the others would have to leave them behind. */
	private static List<Crossed> company(ServerWorld world, Crossed mob, Errand errand, Water water) {
		double range = errand.urgent() ? CHASE_COMPANY : ROAD_COMPANY;
		List<Crossed> company = new ArrayList<>();
		for (Crossed one : world.getEntitiesByClass(Crossed.class, mob.getBoundingBox().expand(range, 24.0D, range), Entity::isAlive)) {
			boolean together = one == mob || Outcry.together(mob, one);
			if (!together && (errand.quarry() == null || one.getTarget() != errand.quarry())) { continue; }
			if (one.getBoatCrossing() != null || one.hasVehicle() || one.isOnFire()) { continue; }
			// Those on the other side already do not come back for it.
			if (water.ends() && one != mob && one.getPos().subtract(errand.to()).horizontalLength() < water.exit().subtract(errand.to()).horizontalLength() + water.width() / 2.0D) { continue; }
			Errand own = errand(one);
			boolean same = own != null && (errand.urgent() ? own.urgent() && (own.quarry() == null || errand.quarry() == null || own.quarry() == errand.quarry())
					: !own.urgent() && own.to().isInRange(errand.to(), 64.0D));
			if (same || errand.urgent() && one.getTarget() == null && !one.getCampRole().resident()) {
				company.add(one);
			} else if (!errand.urgent() && one.getTarget() != null) { return null; }
		}
		company.sort(Comparator.comparingInt(Entity::getId));
		return company;
	}

	/** Empty boats near there that nobody else has an eye on. Whose they are does not bother anybody. */
	static List<BoatEntity> lyingAbout(ServerWorld world, Vec3d at) {
		List<BoatEntity> boats = world.getEntitiesByClass(BoatEntity.class, Box.of(at, 2.0D * BOATS_WITHIN, 12.0D, 2.0D * BOATS_WITHIN),
				boat -> boat.isAlive() && !boat.hasPassengers() && UNDER_WAY.getOrDefault(world, List.of()).stream().noneMatch(crossing -> crossing.uses(boat)));
		boats.sort(Comparator.comparingInt((BoatEntity boat) -> -seats(boat)).thenComparingDouble(boat -> boat.squaredDistanceTo(at)));
		return boats;
	}

	static int seats(BoatEntity boat) { return boat instanceof ChestBoatEntity ? 1 : 2; }

	/** The first stretch of water on the straight way there that is worth talking about. */
	record Water(int level, Vec3d entry, Vec3d exit, double width, boolean ends) { }

	static Water ahead(ServerWorld world, Vec3d from, Errand errand) {
		Vec3d way = new Vec3d(errand.to().x - from.x, 0.0D, errand.to().z - from.z);
		double length = way.length();
		int level = 0, dry = 0;
		Vec3d entry = null, exit = null;
		BlockPos.Mutable at = new BlockPos.Mutable();
		for (int step = 0; step <= Math.min(length, FARTHEST); step++) {
			Vec3d here = from.add(way.multiply(length < 1.0E-3D ? 0.0D : step / length));
			int x = MathHelper.floor(here.x), z = MathHelper.floor(here.z);
			var chunk = world.getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
			if (chunk == null || !world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4))) { break; }
			int top = chunk.sampleHeightmap(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
			boolean wet = chunk.getFluidState(at.set(x, top, z)).isIn(FluidTags.WATER) && (entry == null || top == level);
			if (wet) {
				if (entry == null) {
					if (step > AT_THE_SHORE) { return null; }
					entry = here;
					level = top;
				}
				exit = here;
				dry = 0;
			} else if (entry != null && ++dry >= 3) {
				double width = exit.subtract(entry).horizontalLength() + 1.0D;
				if (width >= NARROWEST) { return new Water(level, entry, here, width, true); }
				entry = null;
				dry = 0;
			}
		}
		if (entry == null) { return null; }
		double width = exit.subtract(entry).horizontalLength() + 1.0D;
		// Nobody sets out over a sea without an end for a walk. After a player they do.
		boolean reached = length <= FARTHEST && exit.subtract(errand.to()).horizontalLength() < 4.0D;
		return width < NARROWEST || !errand.urgent() && !(reached && dry > 0) ? null : new Water(level, entry, exit, width, dry > 0);
	}

	/** Out of the world, but not out of the boat: whoever is the last in it takes it along. */
	public static void stow(Crossed body) {
		if (body.getVehicle() instanceof BoatEntity boat && boat.getPassengerList().size() == 1) { body.takeBoat(boat); }
	}
}
