package com.branrod.crossednomad.population;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.branrod.crossednomad.boat.BoatCrossings;
import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.debug.CrossedDebugManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.CrossedTierGroups;
import com.branrod.crossednomad.raid.CrossedRaidManager;
import com.branrod.crossednomad.raid.RaidDestruction;
import com.branrod.crossednomad.raid.RaidOperation;
import com.branrod.crossednomad.raid.CrossedRaidTarget;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

/**
 * Connects the simulated population to a real world. A group that comes within reach of a player walks in as entities;
 * one that is left behind goes back to being a record. Each individual is always exactly one of the two.
 */
public final class PopulationDirector {
	private static final int PULSE_TICKS = 20;
	private static final int STEP_TICKS = 100;
	/** A body is kept a little beyond the range at which it would be created, so nobody flickers at the edge. */
	private static final double KEEP_RANGE = OverworldTerrain.PHYSICAL_RANGE + 32.0D;
	private static final int MISSING_LIMIT_TICKS = 200;
	private static final int ARRIVALS_PER_PULSE = 10;
	private static final int ARRIVAL_ATTEMPTS = 12;
	private static final int REENTRY_DELAY_TICKS = 200;
	private static final double RAID_RANGE = 160.0D;
	/** A live raid asks for one path to its target, which only works over a distance the ground can be searched for. */
	private static final double RAID_HANDOVER_RANGE = 64.0D;
	private static final double RAID_CLOSE_RANGE = 32.0D;
	private static final double STRAGGLER_RANGE = 72.0D;
	private static final long NO_NEARER_TICKS = 400L;
	private static final double IN_SIGHT = 24.0D;
	private static final double GATE_RANGE = 18.0D;
	private static final double FAR_BEHIND = 32.0D;
	private static final long HOMECOMING_TICKS = 2400L;
	private static final int OPEN_WAY_PROBES = 10;
	/** Slower than any of them walks. */
	private static final int GO_ROUND_TICKS = 500;
	private static final double GO_ROUND_BLOCKS = 40.0D;
	private static final double WAYPOINT_STRIDE = 28.0D;
	private static final int ROUTE_STRIDE = 14;
	private static final long ROUTE_RETRY_TICKS = 200L;
	/** Whoever wants to get away and gets no nearer for this long looks whether they are shut in. */
	private static final long SHUT_IN_TICKS = 200L;
	private static final int ROUTE_PLACES_PER_TICK = 500;
	private static final double NOTICE_RANGE = 64.0D;
	private static final double SPY_NEAREST = 10.0D;

	private static final List<PopulationDirector> DIRECTORS = new ArrayList<>();
	private static PopulationDirector primary;
	private static boolean registered;

	private final ServerWorld world;
	private final PopulationState state;
	private final Supplier<CrossedNomadConfig> config;
	private final boolean alwaysActive;
	private final OverworldTerrain terrain;
	private final PopulationEngine engine;
	private final VillageWatcher villages;
	private final BaseEvidence evidence;
	private final MarkingVisits markings;
	final CampLife camps;
	private final Wayfaring wayfaring;
	private final LooseOrder order;
	/** Live bodies of members, by member id. */
	private final Map<UUID, Crossed> bodies = new LinkedHashMap<>();
	private final Deque<Crossed> arrivals = new ArrayDeque<>();
	private final List<Crossed> strangers = new ArrayList<>();
	private final Map<UUID, Integer> missing = new HashMap<>();
	private final Map<UUID, Travel> travels = new HashMap<>();
	/** Whose way round is being looked for right now. */
	private Travel searching;
	private OverlandRoute.Search search;
	private final Map<UUID, Straggler> stragglers = new HashMap<>();
	/** Exact inhabited home of an original resident observed pursuing a player; never persistent across bodies. */
	private final Map<UUID, PopulationCamp> pursuedFromHome = new HashMap<>();
	private final Map<UUID, Homecoming> homecomings = new HashMap<>();
	private final Map<UUID, Long> nextEntry = new HashMap<>();
	private final Map<UUID, Integer> failedEntries = new HashMap<>();
	private final Map<UUID, Long> lastFight = new HashMap<>();
	private long ticks;
	private final Sneaking sneaking;

	/** Where a physical group is walking next. */
	private static final class Straggler {
		double closest = Double.MAX_VALUE;
		long since;
		int blocked;
		/** Held up for longer: the way, looked for as a band does it. */
		Travel route;
	}

	private static final class Travel {
		net.minecraft.util.math.Vec3d at;
		long standing;
		BlockPos waypoint;
		/** Which way it is from where the leader stood when they chose it. */
		double wayX = 1.0D;
		double wayZ;
		double goalX;
		double goalZ;
		double startDistance;
		long since;
		int blocked;
		OverlandRoute route;
		long routedAt = Long.MIN_VALUE / 2;
		int refused;
		/** The waypoint is on a way that somebody has looked for. */
		boolean known;
		/** As near to the goal as they have got, and when that was. */
		double nearest = Double.MAX_VALUE;
		long nearestAt;
		/** Where they got stuck before. The next way leads somewhere else. */
		final List<BlockPos> trouble = new ArrayList<>();
	}

	public PopulationDirector(ServerWorld world, PopulationState state, Supplier<CrossedNomadConfig> config, long seed, boolean alwaysActive) {
		this.world = world;
		this.state = state;
		this.config = config;
		this.alwaysActive = alwaysActive;
		this.terrain = new OverworldTerrain(world);
		this.engine = new PopulationEngine(state, config, this.terrain, new java.util.SplittableRandom(seed));
		this.villages = new VillageWatcher(world, this.engine);
		this.evidence = new BaseEvidence(world);
		this.sneaking = new Sneaking(world);
		this.markings = new MarkingVisits(world, state, this.engine, config, this.sneaking);
		this.camps = new CampLife(world, state, this.engine, config);
		this.wayfaring = new Wayfaring(world, this, this.engine, this.camps);
		this.order = new LooseOrder(world, this);
		state.setBeforeSave(ignored -> captureBodies());
		this.engine.setCameIn(this::cameIn);
		this.engine.setByHand(this::handsAt);
		this.engine.setListener(new PopulationEngine.Listener() {
			@Override
			public void warningStarted(PopulationWarning warning, PopulationGroup group) {
				CrossedDebugManager.announce(world, "Attack announced: " + group.size() + " led by " + group.highestTier() + " will mark "
						+ warning.target().x() + ", " + warning.target().z() + " on " + warning.nights() + " nights");
			}

			@Override
			public void raidStarted(PopulationRaid raid, PopulationGroup group) {
				CrossedDebugManager.announce(world, "Raid decided: " + group.size() + " led by " + group.highestTier() + " -> "
						+ raid.x() + ", " + raid.z() + " (seen " + (raid.witness() == null ? "?" : raid.witness().toString().substring(0, 8)) + ")");
			}

			@Override
			public void raidFinished(PopulationRaid raid, PopulationRaid.Outcome outcome) {
				CrossedRaidManager.end(world, raid.id(), outcome.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
				CrossedDebugManager.announce(world, "Raid over: " + outcome + ", " + raid.deaths() + "/" + raid.initialMembers() + " lost");
			}

			@Override
			public void villageChanged(PopulationVillage village, PopulationVillage.State previous) {
				CrossedDebugManager.announce(world, "Village at " + village.x() + ", " + village.z() + ": " + previous + " -> " + village.state());
			}
		});
	}

	// ---------------------------------------------------------------- wiring

	public static void register() {
		if (registered) { return; }
		registered = true;
		ServerWorldEvents.LOAD.register((server, world) -> {
			if (world.getRegistryKey() == World.OVERWORLD) {
				PopulationState state = world.getPersistentStateManager().getOrCreate(PopulationState.TYPE, PopulationState.KEY);
				primary = new PopulationDirector(world, state, ConfigManager::get, world.getRandom().nextLong(), false);
				DIRECTORS.add(primary);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DIRECTORS.clear();
			primary = null;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (PopulationDirector director : List.copyOf(DIRECTORS)) { director.tick(); }
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity instanceof Crossed crossed) { entered(crossed, world); }
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
			if (entity instanceof Crossed crossed) {
				for (PopulationDirector director : DIRECTORS) { director.bodyLeft(crossed); }
			}
		});
		ServerChunkEvents.CHUNK_GENERATE.register((world, chunk) -> {
			if (primary != null && primary.world == world) { primary.villages.chunkArrived(chunk, true); }
		});
		ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
			if (primary != null && primary.world == world) { primary.villages.chunkArrived(chunk, false); }
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			for (PopulationDirector director : DIRECTORS) {
				if (entity instanceof Crossed crossed) {
					director.crossedDied(crossed, source);
				} else if (entity instanceof ServerPlayerEntity player) {
					director.survivorDied(player, source);
				}
			}
		});
		CrossedRaidManager.setEndListener((world, raidId, reachedTarget, reason) -> {
			for (PopulationDirector director : DIRECTORS) { director.liveRaidEnded(raidId, reachedTarget, reason); }
		});
	}

	/** The overworld's population, or null while no server runs. */
	public static PopulationDirector get() { return primary; }

	/** Resolve the actual live body: pending adoptions, stale chunk copies and folded members cannot hunt for a group. */
	private static PopulationDirector ownerOfBody(Crossed body) {
		for (PopulationDirector director : DIRECTORS) {
			if (director.world == body.getWorld() && director.body(body.getUuid()) == body) { return director; }
		}
		return null;
	}

	public static boolean needsMeat(Crossed body) {
		PopulationDirector director = ownerOfBody(body);
		return director != null && director.engine.needsMeat(director.state.groupOf(body.getUuid()));
	}

	/** Where their group is going, however far that is, or null while it stays where it is. */
	public static BlockPos heading(Crossed body) {
		PopulationDirector director = ownerOfBody(body);
		PopulationGroup group = director == null ? null : director.state.groupOf(body.getUuid());
		return group == null || !group.objective().travels() || group.distanceSquared(group.targetX(), group.targetZ()) <= 20.0D * 20.0D ? null
				: BlockPos.ofFloored(group.targetX(), body.getY(), group.targetZ());
	}

	/** Of one group, or one of them out for the other. */
	public static boolean sameCompany(Crossed one, Crossed other) {
		PopulationDirector director = ownerOfBody(one);
		PopulationGroup group = director == null ? null : director.state.groupOf(one.getUuid());
		PopulationGroup others = group == null ? null : director.state.groupOf(other.getUuid());
		return others != null && (group == others || group.id().equals(others.parent()) || others.id().equals(group.parent())
				|| group.parent() != null && group.parent().equals(others.parent()));
	}

	/** Consume only whole items from the actual victim's loot roll, up to the group's carrying capacity. */
	public static void harvestMeat(Crossed hunter, ItemStack drop) {
		if (!drop.isIn(ItemTags.MEAT) || !drop.contains(DataComponentTypes.FOOD)) { return; }
		PopulationDirector director = ownerOfBody(hunter);
		PopulationGroup group = director == null ? null : director.state.groupOf(hunter.getUuid());
		if (group == null || !director.engine.needsMeat(group)) { return; }
		GroupEconomy economy = director.engine.economy();
		double room = economy.needPerDay(group) * economy.settings().carryDays - group.food();
		int count = Math.min(drop.getCount(), (int) Math.floor((room + 1.0E-9D) / GroupEconomy.FOOD_PER_ITEM));
		if (count <= 0) { return; }
		drop.decrement(count);
		director.engine.plundered(hunter.getUuid(), count * GroupEconomy.FOOD_PER_ITEM, 0.0D);
	}

	/** For tests: a population of its own that ignores everybody it did not create or adopt. */
	public static void attach(PopulationDirector director) { DIRECTORS.add(director); }

	public static void detach(PopulationDirector director) { DIRECTORS.remove(director); }

	private static void entered(Crossed crossed, ServerWorld world) {
		for (PopulationDirector director : DIRECTORS) {
			if (director.world == world && director.state.groupOf(crossed.getUuid()) != null) {
				director.arrivals.add(crossed);
				return;
			}
		}
		if (primary != null && primary.world == world) {
			primary.arrivals.add(crossed);
		} else if (crossed.getPopulationGeneration() >= 0) {
			// Somewhere no population is kept. They live there as ordinary mobs until they come back.
			crossed.setPopulationGeneration(-1);
		}
	}

	public PopulationEngine engine() { return this.engine; }
	public PopulationState state() { return this.state; }
	VillageWatcher villages() { return this.villages; }
	ServerWorld world() { return this.world; }
	boolean keeps(ServerWorld world) { return this.world == world; }
	public int bodyCount() { return this.bodies.size(); }
	public Crossed body(UUID memberId) { return this.bodies.get(memberId); }

	public boolean active() {
		if (this.alwaysActive) { return true; }
		if (!this.config.get().spawning.crossedSpawningEnabled || this.world.getDifficulty() == Difficulty.PEACEFUL
				|| !this.world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING)) {
			return false;
		}
		return this.world.getServer().getCurrentPlayerCount() > 0;
	}

	// ---------------------------------------------------------------- time

	public void tick() {
		boolean active = active();
		processArrivals(active);
		if (!active) { return; }
		this.ticks++;
		lookForWays();
		if (this.ticks % PULSE_TICKS == 0L) { pulse(); }
		if (this.ticks % PULSE_TICKS == PULSE_TICKS / 2) { this.camps.hands(); }
		if (this.ticks % STEP_TICKS == STEP_TICKS / 2) { this.engine.step(STEP_TICKS); }
		if (this.ticks % 10L == 3L) {
			this.villages.registerFound();
			this.villages.clearFallen();
		}
		if (this.ticks % 200L == 150L) { this.villages.census(); }
	}

	/** One full round of upkeep, observation and movement. */
	void pulse() {
		this.terrain.refreshSurvivors();
		upkeepBodies();
		foldTheMissing();
		Map<PopulationGroup, List<Crossed>> present = new LinkedHashMap<>();
		for (Map.Entry<UUID, Crossed> entry : this.bodies.entrySet()) {
			PopulationGroup group = this.state.groupOf(entry.getKey());
			if (group != null) { present.computeIfAbsent(group, ignored -> new ArrayList<>()).add(entry.getValue()); }
		}
		comeUpon(present);
		present.forEach(this::conduct);
		for (Crossed body : List.copyOf(this.bodies.values())) { observe(body); }
		if (this.ticks % STEP_TICKS == 0L) {
			talk(present);
			lookForLava(present);
			this.travels.keySet().removeIf(id -> this.state.group(id) == null);
			this.nextEntry.keySet().removeIf(id -> this.state.group(id) == null);
			this.sneaking.forget(id -> this.state.group(id) == null || !this.state.group(id).objective().evasive());
			this.failedEntries.keySet().removeIf(id -> this.state.group(id) == null);
			this.lastFight.keySet().retainAll(this.bodies.keySet());
			this.camps.forget(this.bodies.keySet());
			this.wayfaring.forget(this.bodies.keySet(), id -> this.state.group(id) == null);
			this.order.forget(this.bodies.keySet());
			this.stragglers.keySet().retainAll(this.bodies.keySet());
			this.pursuedFromHome.keySet().retainAll(this.bodies.keySet());
			this.homecomings.keySet().removeIf(id -> this.state.group(id) == null || this.state.group(id).objective() != GroupObjective.HAUL);
		}
		this.markings.settle();
		this.camps.raise(this, this.ticks);
		bringIn();
	}

	/** Somebody has to be there to see it. A camp that was left over it is a place like any other once the lava is gone. */
	private void lookForLava(Map<PopulationGroup, List<Crossed>> present) {
		for (PopulationCamp camp : List.copyOf(this.state.camps())) {
			if (camp.abandoned()) {
				if (camp.scorched && CrossedNavigationHelper.isTerrainLoaded(this.world, (int) camp.x >> 4, (int) camp.z >> 4) && !CampLava.in(this.world, camp)) {
					camp.scorched = false;
					this.state.markDirty();
				}
				continue;
			}
			if (!camp.built()) { continue; }
			double sight = camp.reach() + 16.0D;
			boolean seen = present.entrySet().stream().anyMatch(entry -> (entry.getKey().id().equals(camp.owner()) || camp.owner().equals(entry.getKey().parent()))
					&& entry.getValue().stream().anyMatch(body -> camp.distanceSquared(body.getX(), body.getZ()) <= sight * sight));
			if (seen && CampLava.in(this.world, camp)) { this.engine.lavaIn(camp); }
		}
	}

	// ---------------------------------------------------------------- who is where

	private void processArrivals(boolean active) {
		Crossed crossed;
		while ((crossed = this.arrivals.poll()) != null) {
			if (crossed.isRemoved() || !crossed.isAlive()) { continue; }
			if (crossed.getPopulationGeneration() < 0) {
				this.strangers.add(crossed);
				continue;
			}
			PopulationGroup group = this.state.groupOf(crossed.getUuid());
			PopulationMember member = group == null ? null : group.member(crossed.getUuid());
			if (member != null && member.generation() == crossed.getPopulationGeneration()) {
				take(member, crossed);
			} else if (member != null || DIRECTORS.size() == 1) {
				// This individual has moved on, or died, since the chunk with this old copy was saved.
				crossed.discard();
			}
		}
		if (active && !this.strangers.isEmpty()) {
			for (Crossed stranger : List.copyOf(this.strangers)) {
				if (stranger.isAlive() && !stranger.isRemoved()) { adopt(stranger); }
			}
			this.strangers.clear();
		} else if (!active) {
			this.strangers.removeIf(Entity::isRemoved);
		}
	}

	private void take(PopulationMember member, Crossed body) {
		member.markPhysical();
		member.setPosition(body.getX(), body.getY(), body.getZ());
		body.setPersistent();
		this.bodies.put(member.id(), body);
		this.missing.remove(member.id());
	}

	/** Spawn eggs, converted villagers, commands and Crossed from before this system all join the living world. */
	public PopulationMember adopt(Crossed body) {
		UUID crew = body.getCrewId();
		PopulationMember member = this.engine.adopt(body.getUuid(), body.getArchetype(), crew, body.getX(), body.getY(), body.getZ());
		body.setPopulationGeneration(member.generation());
		take(member, body);
		if (body.isCrewLeader()) { this.state.groupOf(member.id()).leader = member.id(); }
		return member;
	}

	private void bodyLeft(Crossed body) {
		if (this.bodies.get(body.getUuid()) != body) { return; }
		this.bodies.remove(body.getUuid());
		PopulationGroup group = this.state.groupOf(body.getUuid());
		PopulationMember member = group == null ? null : group.member(body.getUuid());
		if (member == null) { return; }
		member.setPosition(body.getX(), body.getY(), body.getZ());
		Entity.RemovalReason reason = body.getRemovalReason();
		if (reason == Entity.RemovalReason.CHANGED_DIMENSION || reason == Entity.RemovalReason.KILLED) {
			this.engine.memberLeft(member.id());
		} else if (reason == Entity.RemovalReason.DISCARDED) {
			// Something else took the body away, such as a switch to Peaceful. The person still exists.
			member.fold(captured(body), this.state.clock());
		} else {
			// Saved with its chunk. If that chunk comes back soon the same body simply carries on.
			member.capture(captured(body));
		}
	}

	private static NbtCompound captured(Crossed body) {
		NbtCompound nbt = body.writeNbt(new NbtCompound());
		nbt.remove("Passengers");
		nbt.remove("Motion");
		return nbt;
	}

	private void captureBodies() {
		for (Map.Entry<UUID, Crossed> entry : this.bodies.entrySet()) {
			PopulationGroup group = this.state.groupOf(entry.getKey());
			PopulationMember member = group == null ? null : group.member(entry.getKey());
			if (member != null) {
				member.setPosition(entry.getValue().getX(), entry.getValue().getY(), entry.getValue().getZ());
				member.capture(captured(entry.getValue()));
			}
		}
	}

	/** Takes everybody the scene menu has brought out of the world again, wherever they are by now. */
	int dismissStaged() {
		int gone = 0;
		for (PopulationRaid raid : List.copyOf(this.state.raids())) {
			PopulationGroup group = this.state.group(raid.group());
			if (group == null || !group.leader().staged) { continue; }
			// Not a raid that failed: nobody is to learn anything from it.
			this.state.raids.remove(raid.id());
			group.raidId = null;
			this.engine.chooseRoutine(group);
			CrossedRaidManager.end(this.world, raid.id(), "cleared");
		}
		for (PopulationGroup group : List.copyOf(this.state.groups())) { gone += dismiss(group); }
		this.state.markDirty();
		return gone;
	}

	/** Those of them that the scene menu has brought. */
	int dismiss(PopulationGroup group) {
		int gone = 0;
		for (PopulationMember member : List.copyOf(group.members())) {
			if (!member.staged) { continue; }
			Crossed body = this.bodies.remove(member.id());
			this.state.loseMember(group, member);
			gone++;
			if (body == null) { continue; }
			BoatCrossings.stow(body);
			body.stopRiding();
			body.discard();
		}
		return gone;
	}

	/** Turns a body back into a record. Everything it carries and remembers goes with it. */
	void fold(PopulationMember member, Crossed body) {
		this.bodies.remove(member.id());
		this.pursuedFromHome.remove(member.id());
		this.camps.clearHomeEntry(body);
		BoatCrossings.stow(body);
		body.stopRiding();
		body.removeAllPassengers();
		member.setPosition(body.getX(), body.getY(), body.getZ());
		member.fold(captured(body), this.state.clock());
		body.discard();
	}

	private void upkeepBodies() {
		boolean anybodyHere = !this.terrain.survivors().isEmpty();
		for (Map.Entry<UUID, Crossed> entry : List.copyOf(this.bodies.entrySet())) {
			Crossed body = entry.getValue();
			PopulationGroup group = this.state.groupOf(entry.getKey());
			PopulationMember member = group == null ? null : group.member(entry.getKey());
			if (member == null || body.isRemoved() || !body.isAlive()) {
				this.bodies.remove(entry.getKey());
				continue;
			}
			member.setPosition(body.getX(), body.getY(), body.getZ());
			if (anybodyHere && (!this.world.shouldTickEntity(body.getBlockPos())
					|| this.terrain.nearestSurvivorSquared(body.getX(), body.getZ()) > KEEP_RANGE * KEEP_RANGE)) {
				fold(member, body);
				this.nextEntry.put(group.id(), this.ticks + REENTRY_DELAY_TICKS);
			}
		}
	}

	/** Records that say "physical" while no body is loaded: wait for the chunk a moment, then bring the person back as a record. */
	private void foldTheMissing() {
		Set<UUID> stillMissing = new HashSet<>();
		for (PopulationGroup group : this.state.groups()) {
			for (PopulationMember member : group.members()) {
				if (!member.physical() || this.bodies.containsKey(member.id())) { continue; }
				int waited = this.missing.merge(member.id(), PULSE_TICKS, Integer::sum);
				// Right after joining, the chunks around a player can take a while. Do not give up on anybody in them early.
				boolean expected = this.terrain.nearestSurvivorSquared(member.x(), member.z()) < 144.0D * 144.0D;
				if (waited >= (expected ? MISSING_LIMIT_TICKS * 6 : MISSING_LIMIT_TICKS)) {
					member.fold(null, this.state.clock());
				} else {
					stillMissing.add(member.id());
				}
			}
		}
		this.missing.keySet().retainAll(stillMissing);
	}

	// ---------------------------------------------------------------- walking in

	private void bringIn() {
		int budget = ARRIVALS_PER_PULSE;
		CrossedNomadConfig.Population limits = this.config.get().population;
		if (this.terrain.survivors().isEmpty()) { return; }
		int share = share(this.terrain.survivors(), limits);
		for (PopulationGroup group : List.copyOf(this.state.groups())) {
			if (budget <= 0 || this.bodies.size() >= limits.maxPhysicalTotal) { return; }
			if (group.physicalCount() == group.size() || this.nextEntry.getOrDefault(group.id(), 0L) > this.ticks) { continue; }
			PopulationCamp camp = this.engine.campOf(group);
			boolean athome = this.engine.athome(group, camp);
			// Their camp first, then they.
			if (athome && (this.camps.pending(camp) || this.camps.behind(camp)) && this.terrain.nearestSurvivorSquared(camp.x, camp.z) > 96.0D * 96.0D) { continue; }
			double[] entry = athome && this.terrain.ticking(camp.x, camp.z) ? new double[] {camp.x, camp.z} : entrance(group);
			if (entry == null) { continue; }
			int room = roomAround(entry[0], entry[1], share);
			if (room <= 0) { continue; }
			boolean already = group.physical();
			int came = bringIn(group, athome ? camp : null, entry[0], entry[1], Math.min(budget, room));
			budget -= came;
			if (came > 0) {
				this.failedEntries.remove(group.id());
			} else {
				this.nextEntry.put(group.id(), this.ticks + 3L * PULSE_TICKS);
				if (!already && this.failedEntries.merge(group.id(), 1, Integer::sum) >= 10) {
					this.failedEntries.remove(group.id());
					stepAside(group);
				}
			}
		}
	}

	/** Where this group crosses into the part of the world that is really running, or null if it does not. */
	private double[] entrance(PopulationGroup group) {
		if (this.terrain.ticking(group.x, group.z)) { return new double[] {group.x, group.z}; }
		if (!group.objective().travels()) { return null; }
		double dx = group.targetX() - group.x;
		double dz = group.targetZ() - group.z;
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance < 16.0D) { return null; }
		for (double ahead = 8.0D; ahead <= Math.min(40.0D, distance); ahead += 8.0D) {
			double x = group.x + dx / distance * ahead;
			double z = group.z + dz / distance * ahead;
			if (this.terrain.ticking(x, z)) { return new double[] {x, z}; }
		}
		return null;
	}

	/** How many may be around one survivor. Those far apart divide what the server can carry; those together have the same people around them. */
	static int share(List<PopulationWorld.Survivor> survivors, CrossedNomadConfig.Population limits) {
		List<PopulationWorld.Survivor> apart = new ArrayList<>();
		for (PopulationWorld.Survivor survivor : survivors) {
			if (apart.stream().allMatch(other -> Math.hypot(other.x() - survivor.x(), other.z() - survivor.z()) > KEEP_RANGE)) { apart.add(survivor); }
		}
		return Math.min(limits.maxPhysicalPerPlayer, Math.max(1, limits.maxPhysicalTotal / Math.max(1, apart.size())));
	}

	/** How many more may come in here before anybody near it has too many around. */
	private int roomAround(double x, double z, int limit) {
		int room = limit;
		for (PopulationWorld.Survivor survivor : this.terrain.survivors()) {
			double dx = survivor.x() - x;
			double dz = survivor.z() - z;
			if (dx * dx + dz * dz > KEEP_RANGE * KEEP_RANGE) { continue; }
			int near = 0;
			for (Crossed body : this.bodies.values()) {
				if (body.squaredDistanceTo(survivor.x(), body.getY(), survivor.z()) <= KEEP_RANGE * KEEP_RANGE) { near++; }
			}
			room = Math.min(room, limit - near);
		}
		return room;
	}

	private int bringIn(PopulationGroup group, PopulationCamp camp, double x, double z, int budget) {
		PopulationVillage home = this.state.village(group.homeVillage());
		boolean atHome = home != null && home.contains(x, z, 16);
		int spread = atHome ? Math.max(12, home.radius() * 2 / 3) : 5 + (int) Math.sqrt(group.size()) * 2 + (group.physical() ? 12 : 0);
		double minimum = this.config.get().population.minAppearDistance;
		int came = 0;
		List<PopulationMember> waiting = new ArrayList<>();
		PopulationMember leader = group.leader();
		for (PopulationMember member : group.members()) {
			// The body went out of sight somewhere. Nobody turns up elsewhere sooner than they could have walked there.
			if (!member.physical() && member.couldHaveReached(x, z, this.state.clock())) { waiting.add(member); }
		}
		waiting.sort(Comparator.comparing(member -> member != leader));
		LoadedSurface land = new LoadedSurface(this.world, this.camps, List.of());
		for (PopulationMember member : waiting) {
			if (came >= budget) { break; }
			for (int attempt = 0; attempt < ARRIVAL_ATTEMPTS; attempt++) {
				if (camp != null && camp.built()) {
					BlockPos at = this.camps.arrivalSpot(camp);
					if (at == null || !walkedTo(member, at) || !HiddenGround.unseen(this.world, at, minimum)) { continue; }
					Crossed body = embody(group, member, at);
					if (body != null) {
						this.camps.startInPlace(group, camp, body, minimum);
						came++;
					}
					break;
				}
				BlockPos spot = HiddenGround.at(this.world, (int) x + this.world.getRandom().nextBetween(-spread, spread),
						(int) z + this.world.getRandom().nextBetween(-spread, spread));
				if (spot != null && walkedTo(member, spot) && HiddenGround.unseen(this.world, spot, minimum) && (atHome || !HiddenGround.nearHome(this.world, spot) && !OverlandRoute.shutIn(land, spot.getX(), spot.getZ()))) {
					if (embody(group, member, spot) != null) { came++; }
					break;
				}
			}
			if (came == 0) { break; }
		}
		return came;
	}

	/** The very spot counts, not the middle of the group: around that they spread out a good way. */
	private boolean walkedTo(PopulationMember member, BlockPos spot) {
		return member.couldHaveReached(spot.getX() + 0.5D, spot.getZ() + 0.5D, this.state.clock());
	}

	/** Creates the body of a member that is only a record right now. */
	Crossed embody(PopulationGroup group, PopulationMember member, BlockPos spot) {
		Crossed body = typeOf(member.tier()).create(this.world);
		if (body == null) { return null; }
		boolean first = member.saved() == null;
		float yaw = this.world.getRandom().nextFloat() * 360.0F;
		if (first) {
			body.setUuid(member.id());
			body.refreshPositionAndAngles(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D, yaw, 0.0F);
			body.initialize(this.world, this.world.getLocalDifficulty(spot), SpawnReason.EVENT, null);
		} else {
			body.readNbt(member.saved());
			body.setUuid(member.id());
			body.refreshPositionAndAngles(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D, yaw, 0.0F);
			body.finishRaidAssignment();
			body.clearLastKnownTargetSearch();
			body.heal((this.state.clock() - member.foldedAt()) / 200.0F);
			if (this.state.clock() - member.foldedAt() > 1200L) { body.setPersistedCohesionValue(100); }
			body.fallDistance = 0.0F;
			body.setFireTicks(0);
		}
		body.setPopulationGeneration(member.generation());
		if (body.getHealth() <= 0.0F || !this.world.spawnEntity(body)) { return null; }
		take(member, body);
		joinSquad(group, member, body, first);
		return body;
	}

	private static EntityType<? extends Crossed> typeOf(CrossedArchetype tier) {
		return switch (tier) {
			case SCATTERED -> ModEntities.SCATTERED_CROSSED;
			case PACK -> ModEntities.PACK_CROSSED;
			case HUNTER -> ModEntities.HUNTER_CROSSED;
			case NAMED_CREW -> ModEntities.NAMED_CREW_CROSSED;
		};
	}

	/** The one place this group could not come in; it waits just outside and tries again from another side. */
	private void stepAside(PopulationGroup group) {
		PopulationWorld.Survivor nearest = null;
		double best = Double.MAX_VALUE;
		for (PopulationWorld.Survivor survivor : this.terrain.survivors()) {
			double distance = group.distanceSquared(survivor.x(), survivor.z());
			if (distance < best) {
				best = distance;
				nearest = survivor;
			}
		}
		if (nearest == null) { return; }
		double angle = Math.atan2(group.z - nearest.z(), group.x - nearest.x()) + (this.world.getRandom().nextDouble() - 0.5D);
		for (double out = 48.0D; out <= OverworldTerrain.PHYSICAL_RANGE + 24.0D; out += 16.0D) {
			double x = nearest.x() + Math.cos(angle) * out;
			double z = nearest.z() + Math.sin(angle) * out;
			if (out * out > best && !this.terrain.ticking(x, z)) {
				this.engine.setPhysicalPosition(group, x, z);
				if (group.raidId() == null && group.warning() == null && !group.objective().visits()) { this.engine.chooseRoutine(group); }
				return;
			}
		}
	}

	// ---------------------------------------------------------------- a physical group's life

	private void joinSquad(PopulationGroup group, PopulationMember member, Crossed body, boolean first) {
		UUID squad = group.squadId(member.tier(), member.squad());
		PopulationMember squadLeader = null;
		int index = 0;
		for (PopulationMember other : group.members()) {
			if (other.tier() != member.tier() || other.squad() != member.squad()) { continue; }
			if (other == member) { index = squadLeader == null ? 0 : Math.max(1, index); }
			if (squadLeader == null || other.id().equals(group.leaderId())) { squadLeader = other; }
			if (other != member) { index++; }
		}
		// Somebody on their own is not a crew of one.
		if (index > 0 || hasSquadMates(group, member)) { CrossedTierGroups.joinSquad(body, squad, squadLeader.id(), index, first); }
	}

	private static boolean hasSquadMates(PopulationGroup group, PopulationMember member) {
		for (PopulationMember other : group.members()) {
			if (other != member && other.tier() == member.tier() && other.squad() == member.squad()) { return true; }
		}
		return false;
	}

	private void conduct(PopulationGroup group, List<Crossed> present) {
		PopulationMember leader = group.leader();
		Crossed lead = leader == null ? null : this.bodies.get(leader.id());
		if (lead == null) { lead = present.get(0); }
		PopulationCamp home = this.engine.campOf(group);
		// A leader who has run after something does not take the camp along. After a player they all go.
		boolean dwelling = this.engine.staying(group, home);
		boolean staying = dwelling && !(lead.getTarget() instanceof ServerPlayerEntity);
		// On the road nobody is in front, so the band is where most of them are.
		boolean road = this.wayfaring.applies(group);
		net.minecraft.util.math.Vec3d middle = road ? Wayfaring.middle(present) : lead.getPos();
		this.engine.setPhysicalPosition(group, staying ? home.x : middle.x, staying ? home.z : middle.z);
		boolean settled = this.engine.hasWork(group, home);

		boolean leaderAway = !road && !lead.getUuid().equals(group.leaderId());
		boolean evasive = group.objective().evasive();
		List<Crossed> here = new ArrayList<>();
		for (Crossed body : present) {
			PopulationMember member = group.member(body.getUuid());
			// Record real player pursuit while the group has this home, independently of the radius at which
			// the target is eventually lost. This is not a memory of where the player went.
			UUID id = body.getUuid();
			if (!dwelling || !home.built || home.abandoned || this.pursuedFromHome.get(id) != null && this.pursuedFromHome.get(id) != home) {
				this.pursuedFromHome.remove(id);
			}
			if (dwelling && home.built && !home.abandoned && body.getTarget() instanceof ServerPlayerEntity) {
				this.pursuedFromHome.put(id, home);
			}
			if (!staying || body.getTarget() != null) {
				body.getCampRole().cancelHomeward();
				this.camps.clearHomeEntry(body);
			}
			// Left behind out of sight, or led by somebody who has already gone: they catch up as records.
			if ((leaderAway || (staying ? home.distanceSquared(body.getX(), body.getZ()) : body.squaredDistanceTo(middle)) > 96.0D * 96.0D) && body.getTarget() == null
					&& this.terrain.nearestSurvivorSquared(body.getX(), body.getZ()) > STRAGGLER_RANGE * STRAGGLER_RANGE
					&& HiddenGround.unseen(this.world, body.getBlockPos(), STRAGGLER_RANGE)) {
				fold(member, body);
				continue;
			}
			// Succession inside a crew that is out in the world is the crew's own business, and one whose nerve broke stays
			// broken for as long as anybody is looking. Only somebody who changed groups is told where they belong.
			UUID squad = group.squadId(member.tier(), member.squad());
			body.getCampRole().setForaging(group.foraging());
			if (!group.foraging() && squad.equals(group.signature()) && squad.equals(body.getCrewId()) && body.isCrewLeader()) {
				group.leader = member.id();
			} else if (!squad.equals(body.getCrewId()) && !body.hasBrokenCohesion()) {
				joinSquad(group, member, body, false);
			}
			body.setWithdrawing(evasive);
			body.setSettled(settled);
			body.setKnowingTheWay(false);
			here.add(body);
		}
		if (here.isEmpty()) { return; }
		if (road) {
			this.travels.remove(group.id());
			for (Crossed body : here) {
				body.setMarching(false);
				body.setSneaking(false);
			}
			this.wayfaring.conduct(group, here, this.ticks);
			return;
		}
		this.wayfaring.leave(group, here);
		for (Crossed body : here) { body.getCampRole().setWayfaring(false); }
		boolean raiding = group.raidId() != null && raidAtHand(group, here, lead);
		for (Crossed body : here) { body.setMarching(group.raidId() != null && !raiding); }
		if (raiding) {
			for (Crossed body : here) {
				this.camps.release(body);
				body.setRoamDestination(null, 1.0D);
			}
			return;
		}
		ravage(group, here);
		boolean close = group.objective() == GroupObjective.SPY || group.objective().visits()
				&& group.distanceSquared(group.targetX(), group.targetZ()) <= Sneaking.CROUCH_RANGE * Sneaking.CROUCH_RANGE;
		for (Crossed body : here) {
			body.setSneaking(close);
			if (close || group.raidId() != null) { this.camps.release(body); }
		}
		if (group.objective() == GroupObjective.SPY) {
			spy(group, here);
			return;
		}
		if (close && here.stream().anyMatch(body -> body.getTarget() == null && justHit(body))) {
			this.travels.remove(group.id());
			this.markings.hold(group, this.ticks, true);
			return;
		}
		if (close && this.sneaking.lieLow(group.id(), here, this.ticks, PULSE_TICKS)) {
			this.travels.remove(group.id());
			this.markings.hold(group, this.ticks, this.sneaking.outOfPatience(group.id()));
			return;
		}
		if (this.markings.work(group, here, this.ticks)) {
			this.travels.remove(group.id());
			return;
		}
		if (liveInCamp(group, lead, here)) { return; }
		walk(group, lead, here);
	}

	/** At home, or poking around out in the wild for those at home. Returns false if they have somewhere to go. */
	private boolean liveInCamp(PopulationGroup group, Crossed lead, List<Crossed> here) {
		PopulationCamp camp = this.engine.campOf(group);
		boolean rummaging = group.objective() == GroupObjective.SCAVENGE && group.distanceSquared(group.targetX(), group.targetZ()) <= 20.0D * 20.0D;
		if (rummaging || this.engine.athome(group, camp)) {
			this.travels.remove(group.id());
			if (!rummaging && group.objective() == GroupObjective.HAUL && camp.built) {
				comeIn(group, camp, here);
				return true;
			}
			double x = rummaging ? group.targetX() : camp.x;
			double z = rummaging ? group.targetZ() : camp.z;
			boolean work = !rummaging && camp.built && this.engine.hasWork(group, camp);
			List<Crossed> there = new ArrayList<>();
			for (Crossed body : here) {
				double dx = body.getX() - x;
				double dz = body.getZ() - z;
				// From up on the hill nobody gets at the work, and would only keep others from it.
				boolean near = work ? dx * dx + dz * dz <= square(camp.reach() + 7.0D) && Math.abs(body.getY() - camp.y) <= 5.0D : dx * dx + dz * dz <= square(rummaging ? 28.0D : camp.reach() + 15.0D);
				boolean returning = !rummaging && camp.built && this.engine.staying(group, camp) && body.getTarget() == null
						&& !this.camps.inside(camp, body) && (!near || body.getCampRole().homewardOrdered()
								|| this.pursuedFromHome.get(body.getUuid()) == camp);
				if (returning) {
					// Near the camp is not back inside it. Finish the same physical gate entry the scavengers use.
					if (body.getCampRole().orderHome(2 * PULSE_TICKS)) {
						this.stragglers.remove(body.getUuid());
						body.setRoamDestination(null, 1.0D);
					}
					walkIntoCamp(group, camp, body);
				} else if (near) {
					if (!rummaging && camp.built && this.engine.staying(group, camp) && body.getTarget() == null
							&& this.pursuedFromHome.get(body.getUuid()) == camp && this.camps.inside(camp, body)) {
						body.getCampRole().completeHomeward();
					} else { body.getCampRole().cancelHomeward(); }
					this.camps.clearHomeEntry(body);
					if (body.getTarget() == null) { this.pursuedFromHome.remove(body.getUuid()); }
					this.stragglers.remove(body.getUuid());
					there.add(body);
				} else {
					catchUp(group, body, x, z);
				}
			}
			if (there.isEmpty()) { return true; }
			if (rummaging) { this.camps.pokeAround(group, lead, there, this.ticks); } else { this.camps.live(group, camp, there, this.ticks); }
			return true;
		}
		for (Crossed body : here) { this.camps.release(body); }
		return false;
	}

	/** Back from scavenging: in through the gate, one after the other. Whoever is in finds something to do. */
	private void comeIn(PopulationGroup party, PopulationCamp camp, List<Crossed> here) {
		Homecoming homecoming = this.homecomings.computeIfAbsent(party.id(), ignored -> new Homecoming(this.ticks));
		List<Crossed> inside = new ArrayList<>();
		for (Crossed body : here) {
			// Whoever strolls out again before the others are in has to come in again.
			if (this.camps.inside(camp, body)) { homecoming.in.add(body.getUuid()); } else if (outside(camp, body)) { homecoming.in.remove(body.getUuid()); }
			if (homecoming.in.contains(body.getUuid())) {
				this.stragglers.remove(body.getUuid());
				inside.add(body);
				continue;
			}
			if (body.getTarget() != null) {
				this.camps.release(body);
				body.setRoamDestination(null, 1.0D);
				continue;
			}
			walkIntoCamp(party, camp, body);
		}
		if (!inside.isEmpty()) { this.camps.live(party, camp, inside, this.ticks); }
	}

	/** Ordinary navigation to the entrance followed by a reachable spot inside; no record changes or relocation. */
	private void walkIntoCamp(PopulationGroup party, PopulationCamp camp, Crossed body) {
		boolean residentReturn = body.getCampRole().homewardOrdered();
		if (residentReturn) {
			this.camps.forgetPursuit(body);
			if (this.camps.entering(body, camp)) {
				BlockPos step = this.camps.returnStep(camp, body);
				if (step != null || this.camps.entering(body, camp)) {
					body.setRoamDestination(step, 0.95D, 1.0D);
					return;
				}
			}
		}
		BlockPos front = this.camps.front(camp.x, camp.z);
		BlockPos now = body.getRoamDestination();
		// In the gate they may be too far from the front already. Whoever is on the way in is not called back out.
		boolean goingIn = now != null && camp.grounds(body.getX(), body.getZ()) && this.camps.inside(camp, now);
		if (front == null || !goingIn && !body.getBlockPos().isWithinDistance(front, 6.0D)) {
			catchUp(party, body, camp.x, camp.z);
		} else if (this.camps.onTheirWay(body)) {
			if (now == null || !this.camps.inside(camp, now) || body.getNavigation().isIdle()) {
				BlockPos spot = this.camps.wayIn(camp, body);
				if (residentReturn && spot == null) {
					spot = this.camps.returnStep(camp, body);
					if (this.camps.entering(body, camp)) {
						body.setRoamDestination(spot, 0.95D, 1.0D);
						return;
					}
				}
				if (residentReturn) { body.setRoamDestination(spot == null ? front : spot, 0.95D, 1.0D); }
				else { body.setRoamDestination(spot == null ? front : spot, 0.95D); }
			}
		}
	}

	/** Out there somebody may be held up for good. The others do not wait for them for ever. */
	private boolean cameIn(PopulationGroup party, PopulationCamp camp) {
		if (!camp.built) { return true; }
		Homecoming homecoming = this.homecomings.get(party.id());
		boolean bodies = false;
		boolean all = true;
		for (PopulationMember member : party.members()) {
			Crossed body = this.bodies.get(member.id());
			if (body == null) { continue; }
			bodies = true;
			all &= homecoming != null && homecoming.in.contains(member.id()) && (this.camps.inside(camp, body) || !outside(camp, body));
		}
		return !bodies || all || homecoming != null && this.ticks - homecoming.since > HOMECOMING_TICKS;
	}

	/** Whether somebody of theirs has a body at a camp that is really there, and so does the building themselves. */
	private boolean handsAt(PopulationGroup group, PopulationCamp camp) {
		if (!camp.built || !this.config.get().camps.structuresEnabled) { return false; }
		for (PopulationMember member : group.members()) {
			Crossed body = this.bodies.get(member.id());
			if (body != null && camp.distanceSquared(body.getX(), body.getZ()) < square(camp.reach() + 15.0D)) { return true; }
		}
		return false;
	}

	private static boolean outside(PopulationCamp camp, Crossed body) {
		return camp.distanceSquared(body.getX() - 0.5D, body.getZ() - 0.5D) > square(camp.reach() - 4.0D);
	}

	private static double square(double value) { return value * value; }

	/** Who of a party has already walked into the camp. */
	private static final class Homecoming {
		final long since;
		final Set<UUID> in = new java.util.HashSet<>();

		Homecoming(long since) { this.since = since; }
	}

	/**
	 * The others are there already. Whoever fell behind walks after them, stretch by stretch, tries another way when they
	 * get no closer, and in the end finds it out of sight, which takes them as long as the walk would.
	 */
	void catchUp(PopulationGroup group, Crossed body, double x, double z) {
		if (group.foraging() && !this.camps.onTheirWay(body)) { return; }
		BlockPos off = offFence(body, x, z);
		if (off != null) {
			body.setRoamDestination(off, 1.0D, 0.5D);
			return;
		}
		Straggler way = this.stragglers.computeIfAbsent(body.getUuid(), ignored -> new Straggler());
		double left = Math.hypot(x - body.getX(), z - body.getZ());
		boolean blocked = false;
		if (left < way.closest - 4.0D || body.getTarget() != null) {
			way.closest = left;
			way.since = this.ticks;
			way.blocked = 0;
		} else if (this.ticks - way.since > 200L) {
			way.since = this.ticks;
			way.blocked++;
			blocked = true;
		}
		if (way.blocked >= 4 && this.terrain.nearestSurvivorSquared(body.getX(), body.getZ()) > STRAGGLER_RANGE * STRAGGLER_RANGE
				&& HiddenGround.unseen(this.world, body.getBlockPos(), STRAGGLER_RANGE)) {
			this.stragglers.remove(body.getUuid());
			fold(group.member(body.getUuid()), body);
			return;
		}
		if (blocked && way.blocked >= 2 && group.objective() == GroupObjective.RETREAT) { RaidDestruction.breakOut(this.world, body, x, z); }
		if (way.blocked >= 2 && way.route == null) { way.route = new Travel(); }
		if (way.route != null) {
			// The way round leads away at first. Held up is only who does not move.
			if (way.route.at == null || !way.route.at.isInRange(body.getPos(), 3.0D) || body.getTarget() != null) {
				way.route.at = body.getPos();
				way.route.standing = this.ticks;
			}
			blocked = this.ticks - way.route.standing > 160L;
			if (blocked) { way.route.standing = this.ticks; }
		}
		BlockPos next = this.camps.gate(body);
		BlockPos now = body.getRoamDestination();
		boolean onward = blocked || now == null || body.getBlockPos().isWithinDistance(now, 5.0D) || body.getNavigation().isIdle() && this.ticks % 100L == 0L;
		// Nearly there, they see where to go. Looking for a way of a few steps again and again would only keep others from looking.
		if (next == null && onward && way.route != null && (blocked || left > IN_SIGHT)) {
			BlockPos front = this.camps.front(x, z);
			boolean elsewhere = Math.hypot(way.route.goalX - x, way.route.goalZ - z) > 24.0D;
			if (elsewhere) {
				way.route.goalX = x;
				way.route.goalZ = z;
			}
			next = alongRoute(way.route, body, front == null ? x : front.getX(), front == null ? z : front.getZ(), elsewhere, blocked);
			if (next == null && this.searching == way.route) { return; }
		}
		if (next == null && onward) {
			// One stretch aside, wider each time, and then towards them again: ever wider for good would lead away.
			next = nextWaypoint(body, x, z, blocked ? 1 + (way.blocked - 1) % 4 : 0, true);
		}
		if (next != null && !next.equals(now)) { body.setRoamDestination(next, 1.0D); }
	}


	String campBusiness(Crossed body) { return this.camps.describe(body); }
	String roadBusiness(Crossed body) { return this.wayfaring.describe(body); }

	/** Makes room for a camp that is about to be put up. Returns false while somebody of ours stands there in plain sight. */
	boolean clearOut(BlockPos middle, double radius) {
		List<Crossed> there = this.bodies.values().stream().filter(body -> body.getBlockPos().isWithinDistance(middle, radius)).toList();
		for (Crossed body : there) {
			if (body.getTarget() != null || !HiddenGround.unseen(this.world, body.getBlockPos(), STRAGGLER_RANGE)) { return false; }
		}
		for (Crossed body : there) {
			PopulationGroup group = this.state.groupOf(body.getUuid());
			fold(group.member(body.getUuid()), body);
		}
		return true;
	}

	/** Within reach of the target and with somebody there to defend it, the raid takes over. */
	private boolean raidAtHand(PopulationGroup group, List<Crossed> here, Crossed lead) {
		PopulationRaid raid = this.state.raid(group.raidId());
		if (raid == null) { return false; }
		boolean live = CrossedRaidManager.isRaidActive(raid.id());
		if (!live && (group.distanceSquared(raid.x(), raid.z()) > RAID_HANDOVER_RANGE * RAID_HANDOVER_RANGE
				|| this.terrain.nearestSurvivorSquared(raid.x(), raid.z()) > RAID_RANGE * RAID_RANGE
				|| !this.terrain.ticking(raid.x(), raid.z()) || !closeEnough(group, raid, here, lead))) {
			return false;
		}
		if (!live) {
			CrossedRaidManager.begin(this.world, raid.id(), new BlockPos(raid.x(), raid.y(), raid.z()), CrossedRaidTarget.Source.BASE,
					group.highestTier(), here, lead, group.size(), temper(group, raid.subject()));
			return true;
		}
		for (Crossed body : here) {
			if (!raid.id().equals(body.getActiveRaidId())) { CrossedRaidManager.join(this.world, raid.id(), body, lead); }
		}
		return true;
	}

	/** A raid heads straight for its target. Until that is a way they can walk, they are better off on the one they know. */
	private boolean closeEnough(PopulationGroup group, PopulationRaid raid, List<Crossed> here, Crossed lead) {
		if (group.distanceSquared(raid.x(), raid.z()) <= RAID_CLOSE_RANGE * RAID_CLOSE_RANGE) { return true; }
		Travel travel = this.travels.get(group.id());
		return travel != null && travel.blocked >= 3
				|| here.stream().anyMatch(body -> body.getTarget() instanceof ServerPlayerEntity)
				|| this.camps.reachable(lead, new BlockPos(raid.x(), raid.y(), raid.z()));
	}

	/** Violent leaders and old scores make for more broken doors. Some crews are known for fire. */
	private RaidOperation.Temper temper(PopulationGroup group, UUID subject) {
		double fury = switch (group.highestTier()) {
			case SCATTERED -> 0.65D;
			case PACK -> 0.9D;
			case HUNTER -> 1.05D;
			case NAMED_CREW -> 1.2D;
		};
		fury *= 0.8D + 0.4D * group.aggression() + 0.3D * this.engine.heat(subject);
		// Whoever is after food carries it off instead of burning it.
		double arson = group.hunger() > 0.5D ? 0.4D : 1.0D;
		if (this.engine.chronicle().has(group, NamedCrew.Temper.FIREBRAND)) { arson *= 2.5D; }
		if (this.engine.chronicle().has(group, NamedCrew.Temper.RUTHLESS)) { fury *= 1.2D; }
		return new RaidOperation.Temper(fury, arson);
	}

	/** Those who came for a village do to it what raiders do to a base. */
	private void ravage(PopulationGroup group, List<Crossed> here) {
		CrossedNomadConfig.RaidDestruction settings = this.config.get().raidDestruction;
		PopulationVillage village = group.objective() == GroupObjective.INVADE_VILLAGE ? this.state.village(group.subjectDiscovery) : null;
		if (village == null || !settings.villagesEnabled) { return; }
		List<Crossed> there = here.stream().filter(body -> body.squaredDistanceTo(village.x(), body.getY(), village.z()) <= 40.0D * 40.0D).toList();
		if (there.isEmpty()) { return; }
		RaidDestruction.open(this.world, village.id(), new BlockPos(village.x(), village.y(), village.z()), group.size(), temper(group, null));
		RaidDestruction.attend(this.world, village.id(), there, true);
		if (village.villagers() > 0 && (RaidDestruction.finished(this.world, village.id()) || RaidDestruction.defied(this.world, village.id()))) {
			CrossedNomad.LOGGER.info("[Population] group {} leaves village {}: nothing more to be had", group.id(), village.id());
			this.engine.leaveVillage(group, village);
			for (Crossed body : here) { body.setWithdrawing(group.objective().evasive()); }
		}
	}

	/** Food or supplies this one has carried off and that are gone from where they were. */
	public void plundered(Crossed body, double food, double supplies) { this.engine.plundered(body.getUuid(), food, supplies); }

	/** Nobody moves except into cover, and everybody looks at the house. */
	private void spy(PopulationGroup group, List<Crossed> here) {
		this.travels.remove(group.id());
		if (!this.sneaking.lieLow(group.id(), here, this.ticks, PULSE_TICKS)) {
			for (Crossed body : here) { body.setRoamDestination(null, Sneaking.PACE); }
		}
		for (Crossed body : here) {
			body.getLookControl().lookAt(group.targetX() + 0.5D, body.getEyeY(), group.targetZ() + 0.5D);
			// Hit, or about to be found: there is nothing to gain by staying.
			if (body.getTarget() != null || justHit(body) || this.sneaking.discovered(body)) {
				this.engine.slipAway(group);
				return;
			}
		}
	}

	/** Whoever is hit has been found out, however far away the archer stands. */
	private static boolean justHit(Crossed body) {
		return body.getAttacker() != null && body.age - body.getLastAttackedTime() <= 2 * PULSE_TICKS;
	}

	/** Coming upon somebody at home, those with any sense do not announce themselves. */
	private void comeUpon(Map<PopulationGroup, List<Crossed>> present) {
		for (Map.Entry<PopulationGroup, List<Crossed>> entry : present.entrySet()) {
			PopulationGroup group = entry.getKey();
			if (this.state.group(group.id()) != group || !this.engine.canSpy(group) || !unnoticed(entry.getValue())) { continue; }
			for (Crossed body : entry.getValue()) {
				if (MemoryRules.canCommunicate(body.getArchetype()) && comeUpon(group, body)) { break; }
			}
		}
	}

	private boolean comeUpon(PopulationGroup group, Crossed body) {
		for (ServerPlayerEntity player : this.world.getPlayers()) {
			if (player.isSpectator() || player.isCreative() || !player.isAlive() || !player.isInRange(body, NOTICE_RANGE)
					|| livesInVillageHouses(player)) { continue; }
			BlockPos home = this.evidence.seenBy(body, player);
			if (home != null && this.engine.spyOn(body.getUuid(), player.getUuid(), home.getX(), home.getY(), home.getZ())) {
				CrossedDebugManager.announce(this.world, body.getArchetype() + " " + body.getUuid().toString().substring(0, 8)
						+ " is silently watching a base at " + home.toShortString());
				return true;
			}
		}
		return false;
	}

	/** Nobody has come to blows, and nobody stands in front of a player. */
	private boolean unnoticed(List<Crossed> group) {
		for (Crossed body : group) {
			if (body.getAttacker() instanceof ServerPlayerEntity && body.age - body.getLastAttackedTime() < 200
					|| body.getTarget() instanceof ServerPlayerEntity player && player.isInRange(body, SPY_NEAREST)) { return false; }
		}
		return true;
	}

	private boolean lookingForWay(Crossed body) {
		Straggler way = this.stragglers.get(body.getUuid());
		return way != null && way.route != null;
	}

	/** Trying their luck did not get them home. From now on each of them looks for the way, until they are in. */
	private void findWayHome(PopulationGroup party, List<Crossed> here) {
		this.travels.remove(party.id());
		Crossed first = null;
		for (Crossed body : here) {
			Straggler way = this.stragglers.computeIfAbsent(body.getUuid(), ignored -> new Straggler());
			if (way.route == null) { way.route = new Travel(); }
			catchUp(party, body, party.targetX(), party.targetZ());
			// Nobody waits at the gate for a leader who comes last.
			double left = Math.hypot(party.targetX() - body.getX(), party.targetZ() - body.getZ());
			if (first == null && left <= GATE_RANGE) { first = body; }
		}
		if (first != null) { party.leader = first.getUuid(); }
	}

	private void walk(PopulationGroup group, Crossed lead, List<Crossed> here) {
		if (lead.getBoatCrossing() != null) {
			// Getting into boats or out of them is not being stuck. From the other side they go on afresh.
			this.travels.remove(group.id());
			return;
		}
		double goalX = group.targetX();
		double goalZ = group.targetZ();
		if (!group.objective().travels() || group.distanceSquared(goalX, goalZ) <= 20.0D * 20.0D && !wayLeft(group, lead)) {
			// Nowhere to be. Ordinary wandering takes over, but nobody drifts away from the others.
			this.travels.remove(group.id());
			for (Crossed body : here) {
				boolean strayed = body != lead && body.squaredDistanceTo(lead) > 28.0D * 28.0D;
				BlockPos to = strayed ? ground(lead.getX(), lead.getY(), lead.getZ()) : null;
				// Nobody makes themselves at home in the water.
				if (to == null && body.isTouchingWater() && body.getTarget() == null) { to = dry(body.getRoamDestination()) ? body.getRoamDestination() : ashore(body.getPos()); }
				body.setRoamDestination(to, 0.95D);
			}
			return;
		}
		boolean homeward = group.foraging() && group.objective() == GroupObjective.HAUL;
		if (homeward && lookingForWay(lead)) {
			findWayHome(group, here);
			return;
		}
		Travel travel = this.travels.computeIfAbsent(group.id(), ignored -> new Travel());
		boolean changedMind = travel.waypoint != null && (travel.goalX != goalX || travel.goalZ != goalZ);
		double distance = travel.waypoint == null ? 0.0D : Math.sqrt(lead.squaredDistanceTo(
				travel.waypoint.getX() + 0.5D, travel.waypoint.getY(), travel.waypoint.getZ() + 0.5D));
		boolean reached = travel.waypoint != null && distance <= 6.0D;
		long tried = this.ticks - travel.since;
		boolean stuck = travel.waypoint != null && !reached && distance > travel.startDistance - 4.0D
				&& (tried > 240L || tried > 100L && lead.getTarget() == null && lead.getNavigation().isIdle());
		// Whoever still has to get up is not held up by anything out there.
		if (lead.getCampRole().rising() || lead.getCampRole().steppingOut()) { travel.since = this.ticks; }
		// Nor whoever waits for one of them to open the way out.
		if (group.objective() == GroupObjective.RETREAT && here.stream().anyMatch(body -> RaidDestruction.current(body) != null)) { travel.since = this.ticks; }
		if (travel.at == null || !travel.at.isInRange(lead.getPos(), 1.0D) || travel.since == this.ticks) {
			travel.at = lead.getPos();
			travel.standing = this.ticks;
		}
		// Out for something to eat, nobody stands before an obstacle for long.
		if ((group.objective() == GroupObjective.SCAVENGE || group.objective() == GroupObjective.HAUL) && lead.getTarget() == null
				&& travel.waypoint != null && !reached && tried > 60L && this.ticks - travel.standing > 60L) { stuck = true; }
		// Nor does anybody who wants to get away.
		if (group.objective() == GroupObjective.RETREAT && lead.getTarget() == null && travel.waypoint != null && !reached && tried > 100L && this.ticks - travel.standing > 100L) { stuck = true; }
		if (stuck && !(lead.getTarget() instanceof ServerPlayerEntity)) { travel.blocked++; }
		if (group.objective() == GroupObjective.RETREAT) {
			// Up and down along a fence nobody is ever held up either.
			double left = Math.hypot(goalX - lead.getX(), goalZ - lead.getZ());
			if (changedMind || left < travel.nearest - 4.0D || lead.getTarget() != null) {
				travel.nearest = left;
				travel.nearestAt = this.ticks;
			} else if (this.ticks - travel.nearestAt > SHUT_IN_TICKS) {
				travel.nearestAt += SHUT_IN_TICKS / 2L;
				RaidDestruction.breakOut(this.world, lead, goalX, goalZ);
			}
		}
		if (stuck && travel.blocked >= 3 && goRound(group, here)) { return; }
		if (stuck && travel.blocked == 3 && group.foraging() && here.size() > 1) {
			// Fallen into a hole, or after some animal: the others do not wait at the edge.
			Crossed other = here.get((here.indexOf(lead) + 1) % here.size());
			group.leader = other.getUuid();
			this.travels.remove(group.id());
			return;
		}
		if (stuck && lead.getTarget() == null && travel.blocked >= 6) {
			this.travels.remove(group.id());
			this.engine.giveUpErrand(group);
			return;
		}
		if (homeward) {
			// Up and down in front of a cliff nobody is ever held up, and nobody gets home either.
			double left = Math.sqrt(group.distanceSquared(goalX, goalZ));
			if (changedMind || left < travel.nearest - 4.0D) {
				travel.nearest = left;
				travel.nearestAt = this.ticks;
			}
			if (stuck || this.ticks - travel.nearestAt > NO_NEARER_TICKS) {
				findWayHome(group, here);
				return;
			}
		}
		// One good step does not mean the obstacle is behind them.
		if (reached && travel.blocked > 0) { travel.blocked--; }
		if (travel.waypoint == null || changedMind || reached || stuck || this.ticks - travel.since > 600L) {
			travel.goalX = goalX;
			travel.goalZ = goalZ;
			travel.known = false;
			// With a player about, somebody who would rather not be seen goes from cover to cover.
			travel.waypoint = group.objective().evasive() && travel.blocked == 0
					&& this.terrain.nearestSurvivorSquared(lead.getX(), lead.getZ()) < 96.0D * 96.0D ? this.sneaking.next(lead, goalX, goalZ) : null;
			if (travel.waypoint == null) { travel.waypoint = this.camps.gate(lead); }
			if (travel.waypoint == null && looksForWays(group)) {
				travel.waypoint = alongRoute(travel, lead, goalX, goalZ, changedMind, stuck);
				travel.known = travel.waypoint != null;
			}
			// Better a moment's thought than the first thing that comes to mind.
			if (travel.waypoint == null && this.searching != travel) { travel.waypoint = nextWaypoint(lead, goalX, goalZ, stuck ? travel.blocked : 0, group.foraging()); }
			travel.since = this.ticks;
			travel.startDistance = travel.waypoint == null ? 0.0D : Math.sqrt(lead.getBlockPos().getSquaredDistance(travel.waypoint));
			double ahead = travel.waypoint == null ? 0.0D : Math.hypot(travel.waypoint.getX() + 0.5D - lead.getX(), travel.waypoint.getZ() + 0.5D - lead.getZ());
			if (ahead > 2.0D) {
				travel.wayX = (travel.waypoint.getX() + 0.5D - lead.getX()) / ahead;
				travel.wayZ = (travel.waypoint.getZ() + 0.5D - lead.getZ()) / ahead;
			}
		}
		double pace = switch (group.objective()) {
			case RAID, REPORT, RETREAT, MARK, STALK, SPY, INVADE_VILLAGE -> 1.12D;
			case ROAM, PATROL, MIGRATE, RELOCATE, OCCUPY, SCAVENGE, HAUL -> 0.92D;
			default -> 1.0D;
		};
		if (lead.isSneaking()) { pace = Sneaking.PACE; }
		// From cover to cover, and on a way that somebody had to look for, there is less room.
		double tight = lead.isSneaking() ? 0.5D : travel.route != null || group.objective().evasive() ? 0.7D : 1.0D;
		// Straight on may be down into a pit. Nobody runs ahead while the way is being looked for.
		boolean thinking = travel.waypoint == null && this.searching == travel;
		List<Crossed> ranks = LooseOrder.ranks(lead, here);
		LoadedSurface land = travel.route == null ? null : new LoadedSurface(this.world, this.camps, List.of());
		for (Crossed body : here) {
			if (group.foraging() && body != lead && (homeward && lookingForWay(body) || body.squaredDistanceTo(lead) > FAR_BEHIND * FAR_BEHIND)) {
				// Where the leader is heading is farther than anybody can see from here.
				catchUp(group, body, homeward ? goalX : lead.getX(), homeward ? goalZ : lead.getZ());
				continue;
			}
			if (group.objective() == GroupObjective.RETREAT && body != lead && body.squaredDistanceTo(lead) > FAR_BEHIND * FAR_BEHIND) {
				// The others got away. Nobody is left standing where it happened.
				catchUp(group, body, lead.getX(), lead.getZ());
				continue;
			}
			this.stragglers.remove(body.getUuid());
			BlockPos sought = body.getLastKnownTargetPos();
			body.setKnowingTheWay((travel.known || thinking) && (body.squaredDistanceTo(goalX, body.getY(), goalZ) > IN_SIGHT * IN_SIGHT || !level(body, goalX, goalZ))
					&& (sought == null || Math.hypot(sought.getX() - goalX, sought.getZ() - goalZ) <= IN_SIGHT));
			BlockPos off = offFence(body, goalX, goalZ);
			if (off != null) {
				body.setRoamDestination(off, pace, 0.5D);
				continue;
			}
			BlockPos own = travel.waypoint;
			double speed = pace;
			if (own != null && body != lead) {
				int rank = ranks.indexOf(body);
				// Their place keeps them together. Only whoever has lost touch goes to the leader first.
				body.getCampRole().setWayfaring(!LooseOrder.lost(lead, body));
				own = this.order.place(lead, body, rank, ranks.size(), own, travel.wayX, travel.wayZ, tight, group.objective().evasive(), land, this.ticks);
				if (!lead.isSneaking()) { speed = LooseOrder.pace(pace, lead, body, rank, ranks, travel.wayX, travel.wayZ, tight); }
			}
			BlockPos gate = body.getTarget() == null ? this.camps.gate(body) : null;
			if (gate != null) {
				if (!this.camps.onTheirWay(body)) { continue; }
				own = gate;
			}
			if (own == null) { own = travel.waypoint; }
			if (own == null || !own.equals(body.getRoamDestination()) || speed != body.getRoamSpeed()) { body.setRoamDestination(own, speed); }
		}
	}

	/**
	 * Boxed in by terrain, or held up by some animal out of reach, with no player anywhere near: they find their way round
	 * as records, at the same walking pace as any group out of sight, and come back as bodies farther along.
	 */
	boolean goRound(PopulationGroup group, List<Crossed> here) {
		for (Crossed body : here) {
			if (body.getTarget() instanceof ServerPlayerEntity
					|| !HiddenGround.unseen(this.world, body.getBlockPos(), STRAGGLER_RANGE)) {
				return false;
			}
		}
		double dx = group.targetX() - group.x;
		double dz = group.targetZ() - group.z;
		double distance = Math.hypot(dx, dz);
		double onward = Math.min(distance, GO_ROUND_BLOCKS);
		double x = group.x + dx / distance * onward;
		double z = group.z + dz / distance * onward;
		if (this.terrain.nearestSurvivorSquared(x, z) < STRAGGLER_RANGE * STRAGGLER_RANGE) { return false; }
		for (Crossed body : here) { fold(group.member(body.getUuid()), body); }
		this.engine.setPhysicalPosition(group, x, z);
		this.travels.remove(group.id());
		this.nextEntry.put(group.id(), this.ticks + GO_ROUND_TICKS);
		return true;
	}

	/** One band at a time, and only so much of the land every tick. */
	private void lookForWays() {
		if (this.searching == null || !this.search.advance(ROUTE_PLACES_PER_TICK)) { return; }
		this.searching.route = this.search.result();
		this.searching.routedAt = this.ticks;
		this.searching = null;
		this.search = null;
	}

	private static boolean looksForWays(PopulationGroup group) {
		return group.objective() == GroupObjective.RAID || group.objective() == GroupObjective.INVESTIGATE || group.objective() == GroupObjective.RETREAT || group.objective() == GroupObjective.INVADE_VILLAGE;
	}

	/** Right above or below the place, with a way to it that they know or are still looking for. */
	private boolean wayLeft(PopulationGroup group, Crossed lead) {
		Travel travel = this.travels.get(group.id());
		if (travel == null || !looksForWays(group) || level(lead, group.targetX(), group.targetZ())) { return false; }
		return travel.route == null ? this.searching == travel || travel.routedAt < 0L : travel.route.complete && !travel.route.finished();
	}

	private boolean level(Crossed body, double x, double z) {
		BlockPos at = BlockPos.ofFloored(x, 0.0D, z);
		return !this.world.isChunkLoaded(ChunkPos.toLong(at)) || Math.abs(surface(at.getX(), at.getZ()) - body.getY()) <= OverlandRoute.LEVEL;
	}

	/** Those who come to attack know the land and go round what is in the way. Null where no way is known. */
	private BlockPos alongRoute(Travel travel, Crossed lead, double goalX, double goalZ, boolean changedMind, boolean stuck) {
		if (changedMind) { travel.trouble.clear(); }
		if (stuck && travel.route != null) {
			// What holds them up is right in front of them, not where they were heading.
			avoid(travel, travel.route.next(lead.getX(), lead.getZ(), 4));
		}
		if (changedMind || stuck || travel.route != null && (travel.route.finished() || travel.route.lost(lead.getX(), lead.getZ()))) {
			travel.route = null;
			travel.routedAt = Long.MIN_VALUE / 2;
		}
		if (travel.route == null) {
			BlockPos out = intoTheOpen(lead);
			if (out != null) { return out; }
		}
		if (travel.route != null) {
			BlockPos spot = onRoute(travel.route, lead);
			// From the surface a bank or a ledge can look better than it is. Whoever stands in front of it knows, and says so three times at most.
			if (spot == null || !lead.isOnGround() && !lead.isTouchingWater()) { return spot; }
			if (travel.refused >= 3) {
				travel.refused = 0;
				return spot;
			}
			var path = CrossedNaturalPathProbe.findFreshPathTo(lead, spot, 0);
			if (path != null && path.reachesTarget() && CrossedNavigationHelper.isEntireTerrainSafePath(lead, path, lead.getMaximumPlannedDrop())) {
				travel.refused = 0;
				return spot;
			}
			travel.refused++;
			BlockPos end = path == null || path.getEnd() == null || path.reachesTarget() ? lead.getBlockPos() : path.getEnd().getBlockPos();
			avoid(travel, travel.route.past(end.getX() + 0.5D, end.getZ() + 0.5D));
			travel.route = null;
			travel.routedAt = Long.MIN_VALUE / 2;
		}
		if (this.searching == null && this.ticks - travel.routedAt >= ROUTE_RETRY_TICKS) {
			this.searching = travel;
			this.search = new OverlandRoute.Search(new LoadedSurface(this.world, this.camps, List.copyOf(travel.trouble)), lead.getBlockX(), lead.getBlockZ(),
					(int) Math.floor(goalX), (int) Math.floor(goalZ));
		}
		return null;
	}

	/** Ways are only known on the surface. Whoever is in a cave or under an overhang comes out first. Null for everybody else, or if there is no way out. */
	private BlockPos intoTheOpen(Crossed lead) {
		if (!lead.isOnGround() || surface(lead.getBlockX(), lead.getBlockZ()) <= lead.getBlockY() + 2) { return null; }
		java.util.Set<BlockPos> spots = new java.util.HashSet<>();
		for (int out = 6; out <= 18; out += 6) {
			for (int i = 0; i < 8; i++) {
				double angle = (i + out / 12.0D) * Math.PI / 4.0D;
				int x = lead.getBlockX() + (int) Math.round(Math.cos(angle) * out);
				int z = lead.getBlockZ() + (int) Math.round(Math.sin(angle) * out);
				if (!this.world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4)) || Math.abs(surface(x, z) - lead.getBlockY()) > out) { continue; }
				BlockPos spot = new BlockPos(x, surface(x, z), z);
				if (CrossedNavigationHelper.isValidGroundPos(this.world, spot)) { spots.add(spot); }
			}
		}
		var path = CrossedNaturalPathProbe.findFreshPathToAny(lead, spots, 0);
		return path != null && path.reachesTarget() && CrossedNavigationHelper.isEntireTerrainSafePath(lead, path, lead.getMaximumPlannedDrop()) ? path.getEnd().getBlockPos() : null;
	}

	private int surface(int x, int z) { return this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z); }

	private static void avoid(Travel travel, OverlandRoute.Step step) {
		if (travel.trouble.size() >= 8) { travel.trouble.remove(0); }
		travel.trouble.add(new BlockPos(step.x(), step.y(), step.z()));
	}

	private BlockPos onRoute(OverlandRoute route, Crossed lead) {
		// No farther than they can search on rough ground. Else every good way looks barred to the Scattered, who see 16 blocks.
		int stride = Math.min(ROUTE_STRIDE, (int) (lead.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE) * 0.6D));
		for (int ahead = stride; ahead <= ROUTE_STRIDE * 3; ahead += 3) {
			OverlandRoute.Step step = route.next(lead.getX(), lead.getZ(), ahead);
			BlockPos spot = ground(step.x(), step.y(), step.z());
			// Too wide to see across: they head for the open water first.
			if (spot == null) {
				BlockPos surface = new BlockPos(step.x(), step.y(), step.z());
				if (this.world.getFluidState(surface).isIn(FluidTags.WATER)) { spot = surface; }
			}
			if (spot != null && !spot.isWithinDistance(lead.getBlockPos(), 7.0D)) { return spot; }
		}
		return null;
	}

	/** The straightest way on that they can really walk, in shorter stretches where the land is rough. */
	private BlockPos openWay(Crossed lead, double heading, double left) {
		int probes = 0;
		for (double turn : new double[] {0.0D, 0.5D, -0.5D, 1.0D, -1.0D, 1.6D, -1.6D}) {
			for (double stride : new double[] {20.0D, 11.0D}) {
				if (probes >= OPEN_WAY_PROBES) { return null; }
				double onward = Math.min(left, stride);
				double x = lead.getX() + Math.cos(heading + turn) * onward;
				double z = lead.getZ() + Math.sin(heading + turn) * onward;
				if (onward < left && this.camps.standsAt(x, z) || !this.world.isChunkLoaded(ChunkPos.toLong(BlockPos.ofFloored(x, 0.0D, z)))) { continue; }
				BlockPos spot = ground(x, this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
				if (spot == null || spot.isWithinDistance(lead.getBlockPos(), 7.0D)) { continue; }
				probes++;
				if (this.camps.reachable(lead, spot)) { return spot; }
			}
		}
		return null;
	}

	BlockPos nextWaypoint(Crossed lead, double goalX, double goalZ, int blocked, boolean careful) {
		BlockPos front = this.camps.front(goalX, goalZ);
		if (front != null) {
			goalX = front.getX() + 0.5D;
			goalZ = front.getZ() + 0.5D;
		}
		double heading = Math.atan2(goalZ - lead.getZ(), goalX - lead.getX());
		double left = Math.hypot(goalX - lead.getX(), goalZ - lead.getZ());
		// Blocked ahead: try ever wider detours on alternating sides.
		if (blocked > 0 || careful) {
			BlockPos open = openWay(lead, heading, left);
			if (open != null) { return open; }
		}
		double detour = blocked == 0 ? 0.0D : (blocked % 2 == 0 ? 1 : -1) * (0.5D + blocked * 0.35D);
		for (double turn : new double[] {0.0D, 0.6D, -0.6D, 1.2D, -1.2D, 1.9D, -1.9D}) {
			for (double stride = Math.min(left, WAYPOINT_STRIDE); stride >= 10.0D || stride == left; stride -= 9.0D) {
				double angle = heading + detour + turn;
				double x = lead.getX() + Math.cos(angle) * stride;
				double z = lead.getZ() + Math.sin(angle) * stride;
				// Nobody aims for the roofs of a camp.
				if (stride < left && this.camps.standsAt(x, z)) { continue; }
				BlockPos spot = this.world.isChunkLoaded(ChunkPos.toLong(BlockPos.ofFloored(x, 0.0D, z)))
						? ground(x, this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z) : null;
				if (spot != null && Math.abs(spot.getY() - lead.getY()) <= 14.0D) { return spot; }
				if (stride == left && left < 10.0D) { break; }
			}
		}
		return null;
	}

	/** From the top of a fence or a wall there is no way along, only down. Where to, or null for whoever stands anywhere else. */
	BlockPos offFence(Crossed body, double goalX, double goalZ) {
		if (!body.isOnGround() || body.getTarget() != null) { return null; }
		BlockPos on = BlockPos.ofFloored(body.getX(), body.getY() - 1.0D, body.getZ());
		if (this.world.getBlockState(on).getCollisionShape(this.world, on).getMax(net.minecraft.util.math.Direction.Axis.Y) <= 1.0D) { return null; }
		BlockPos best = null;
		double least = Double.MAX_VALUE;
		for (net.minecraft.util.math.Direction side : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
			for (int down = -1; down <= 1; down++) {
				BlockPos feet = on.offset(side).down(down);
				if (!CrossedNavigationHelper.isValidGroundPos(this.world, feet)) { continue; }
				double left = Math.hypot(goalX - feet.getX(), goalZ - feet.getZ());
				if (left < least) {
					least = left;
					best = feet;
				}
				break;
			}
		}
		return best;
	}

	BlockPos ground(double x, double y, double z) {
		return CrossedNavigationHelper.findNearestLoadedGroundPos(this.world, BlockPos.ofFloored(x, y, z), 3, 4).orElse(null);
	}

	private boolean dry(BlockPos at) { return at != null && this.world.getFluidState(at).isEmpty(); }

	/** The nearest dry land, or null if there is none in sight. */
	BlockPos ashore(net.minecraft.util.math.Vec3d from) {
		double start = this.world.getRandom().nextDouble() * Math.PI * 2.0D;
		for (double out = 3.0D; out <= 60.0D; out *= 1.35D) {
			for (int i = 0; i < 12; i++) {
				double x = from.x + Math.cos(start + i * Math.PI / 6.0D) * out;
				double z = from.z + Math.sin(start + i * Math.PI / 6.0D) * out;
				if (!this.world.isChunkLoaded(ChunkPos.toLong(BlockPos.ofFloored(x, 0.0D, z)))) { continue; }
				BlockPos top = this.world.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, BlockPos.ofFloored(x, 0.0D, z));
				if (Math.abs(top.getY() - from.y) > 5.0D || !this.world.getFluidState(top.down()).isEmpty()) { continue; }
				BlockPos at = ground(x, top.getY(), z);
				if (dry(at)) { return at; }
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- seeing and telling

	private void observe(Crossed body) {
		if (!(body.getTarget() instanceof ServerPlayerEntity player) || body.squaredDistanceTo(player) > NOTICE_RANGE * NOTICE_RANGE
				|| !body.getVisibilityCache().canSee(player)) {
			if (body.getTarget() != null) { this.lastFight.put(body.getUuid(), this.ticks); }
			return;
		}
		UUID id = body.getUuid();
		this.lastFight.put(id, this.ticks);
		BlockPos at = player.getBlockPos();
		this.engine.sawSurvivor(id, player.getUuid(), at.getX(), at.getY(), at.getZ());
		this.engine.encounterStarted(id);
		if (!MemoryRules.canCommunicate(body.getArchetype())) { return; }
		BlockPos home = livesInVillageHouses(player) ? null : this.evidence.seenBy(body, player);
		boolean news = home != null && this.engine.sawBase(id, player.getUuid(), home.getX(), home.getY(), home.getZ());
		PopulationGroup group = this.state.groupOf(id);
		if (news) {
			CrossedDebugManager.announce(this.world, body.getArchetype() + " " + id.toString().substring(0, 8) + " found a base at " + home.toShortString());
			boolean alone = group.size() < this.config.get().raids.minRaidMembers;
			if (this.world.getRandom().nextFloat() < (alone ? 0.8F : 0.35F)) { this.engine.breakOffToReport(id); }
		} else if (body.getHealth() < body.getMaxHealth() * 0.4F) {
			this.engine.breakOffToReport(id);
		}
	}

	/** Beds and doors in a village are the village's. They only point at a player who has settled down there. */
	private boolean livesInVillageHouses(ServerPlayerEntity player) {
		if (this.engine.villageAt(player.getX(), player.getZ(), 0) == null) { return false; }
		BlockPos bed = player.getSpawnPointDimension() == this.world.getRegistryKey() ? player.getSpawnPointPosition() : null;
		return bed == null || bed.getSquaredDistance(player.getBlockPos()) > 24.0D * 24.0D;
	}

	/** Standing together with nobody to fight, those who can put things into words do. */
	private void talk(Map<PopulationGroup, List<Crossed>> present) {
		List<PopulationGroup> free = new ArrayList<>();
		for (Map.Entry<PopulationGroup, List<Crossed>> entry : present.entrySet()) {
			PopulationGroup group = entry.getKey();
			if (this.state.group(group.id()) != group || group.leader() == null) { continue; }
			Crossed lead = this.bodies.get(group.leaderId());
			if (lead == null || !atPeace(lead)) { continue; }
			free.add(group);
			for (Crossed body : entry.getValue()) {
				PopulationMember member = group.member(body.getUuid());
				if (member == null || body == lead || !atPeace(body) || body.squaredDistanceTo(lead) > 16.0D * 16.0D) { continue; }
				this.engine.tell(member, group.leader());
				if (MemoryRules.canCommunicate(member.tier())) { this.engine.tell(group.leader(), member); }
			}
		}
		for (int i = 0; i < free.size(); i++) {
			for (int j = i + 1; j < free.size(); j++) {
				PopulationGroup one = free.get(i);
				PopulationGroup other = free.get(j);
				if (this.state.group(one.id()) != one || this.state.group(other.id()) != other
						|| one.nextSocialAt > this.state.clock() || one.distanceSquared(other.x, other.z) > 24.0D * 24.0D) { continue; }
				one.nextSocialAt = this.state.clock() + 2400L;
				this.engine.meet(one, other);
			}
		}
	}

	private boolean atPeace(Crossed body) {
		return body.getTarget() == null && this.ticks - this.lastFight.getOrDefault(body.getUuid(), -MISSING_LIMIT_TICKS - 1L) > 200L;
	}

	// ---------------------------------------------------------------- deaths and raids

	private void crossedDied(Crossed dead, DamageSource source) {
		if (this.bodies.get(dead.getUuid()) != dead) { return; }
		this.bodies.remove(dead.getUuid());
		for (Crossed witness : this.bodies.values()) {
			if (witness.squaredDistanceTo(dead) <= 24.0D * 24.0D && witness.canSee(dead)) {
				this.engine.witnessedDeath(witness.getUuid(), dead.getBlockX(), dead.getBlockY(), dead.getBlockZ());
			}
		}
		dead.setPopulationGeneration(-1);
		this.engine.memberDied(dead.getUuid(), dead.getBlockX(), dead.getBlockY(), dead.getBlockZ(), killer(dead, source));
	}

	/** Also whoever knocked them off a cliff or set them alight. */
	private static UUID killer(Crossed dead, DamageSource source) {
		if (source.getAttacker() instanceof ServerPlayerEntity player) { return player.getUuid(); }
		return source.getAttacker() == null && dead.getPrimeAdversary() instanceof ServerPlayerEntity player ? player.getUuid() : null;
	}

	private void survivorDied(ServerPlayerEntity player, DamageSource source) {
		if (!(source.getAttacker() instanceof Crossed killer)) { return; }
		PopulationGroup group = this.state.groupOf(killer.getUuid());
		PopulationRaid raid = group == null ? null : this.state.raid(group.raidId());
		if (raid == null || !player.getUuid().equals(raid.subject()) && !defends(player, raid)) { return; }
		raid.fallen.add(player.getUuid());
		for (ServerPlayerEntity other : this.world.getPlayers()) {
			if (other.isAlive() && !other.isSpectator() && !other.isCreative() && !raid.fallen.contains(other.getUuid()) && defends(other, raid)) { return; }
		}
		this.engine.finishRaid(raid.id(), PopulationRaid.Outcome.SUCCEEDED);
	}

	private static boolean defends(ServerPlayerEntity player, PopulationRaid raid) {
		return player.squaredDistanceTo(raid.x(), player.getY(), raid.z()) <= 64.0D * 64.0D;
	}

	private void liveRaidEnded(UUID raidId, boolean reachedTarget, String reason) {
		CrossedNomad.LOGGER.info("[Population] raid {} ended: {} (reached target: {})", raidId, reason, reachedTarget);
		PopulationRaid raid = this.state.raid(raidId);
		if (raid == null) { return; }
		switch (reason) {
			// Out of everybody's sight again. The raid itself goes on as records.
			case "no loaded raiders", "players left area" -> { }
			case "most raiders dead", "cohesion collapsed" -> this.engine.finishRaid(raidId, PopulationRaid.Outcome.REPELLED);
			case "nobody found" -> this.engine.finishRaid(raidId, PopulationRaid.Outcome.NOBODY_FOUND);
			case "timer expired", "place wrecked" -> this.engine.finishRaid(raidId, reachedTarget && !raid.engaged()
					? PopulationRaid.Outcome.NOBODY_FOUND : PopulationRaid.Outcome.ABORTED);
			default -> this.engine.finishRaid(raidId, PopulationRaid.Outcome.ABORTED);
		}
	}

	/** Debug: sends the nearest group able to organize a raid after this player. Returns its size, 0 if nobody is able. */
	public int orderRaidOn(ServerPlayerEntity player) {
		PopulationGroup best = nearestAbleGroup(player);
		BlockPos at = player.getBlockPos();
		PopulationRaid raid = best == null ? null : this.engine.orderRaid(best, player.getUuid(), at.getX(), at.getY(), at.getZ());
		return raid == null ? 0 : raid.initialMembers();
	}

	/** Debug: the same group, but it marks this place first. */
	public int orderWarningOn(ServerPlayerEntity player) {
		PopulationGroup best = nearestAbleGroup(player);
		BlockPos at = player.getBlockPos();
		return best == null || this.engine.orderWarning(best, player.getUuid(), at.getX(), at.getY(), at.getZ()) == null ? 0 : best.size();
	}

	private PopulationGroup nearestAbleGroup(ServerPlayerEntity player) {
		PopulationGroup best = null;
		for (PopulationGroup group : this.state.groups()) {
			if (group.intelligent() && group.raidId() == null && group.warning() == null && group.size() >= this.config.get().raids.minRaidMembers
					&& (best == null || group.distanceSquared(player.getX(), player.getZ()) < best.distanceSquared(player.getX(), player.getZ()))) {
				best = group;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- inspection

	/** What somebody can make out on the planning board of the camp around {@code middle}. */
	public List<Text> readBoard(BlockPos middle, PlayerEntity reader) {
		for (PopulationCamp camp : this.state.camps()) {
			if (!camp.built() || camp.abandoned() || !camp.middle().equals(middle)) { continue; }
			PopulationGroup crew = this.state.group(camp.owner());
			PopulationMember leader = crew == null ? null : crew.leader();
			PopulationMemory target = null;
			if (crew != null && crew.warning() != null) {
				target = crew.warning().target();
			} else if (leader != null) {
				for (PopulationMemory memory : leader.memories()) {
					if (memory.kind() == PopulationMemory.Kind.BASE && (target == null || memory.observedAt() > target.observedAt())) { target = memory; }
				}
			}
			if (target == null) { return List.of(); }
			List<Text> lines = new ArrayList<>();
			boolean yours = reader.getUuid().equals(target.subject());
			// Nobody here writes down numbers more exactly than they need them.
			lines.add(Text.translatable("block.crossed_nomad.camp_board." + (yours ? "yours" : "other"), Math.round(target.x() / 10.0F) * 10, Math.round(target.z() / 10.0F) * 10));
			if (crew.warning() != null) {
				lines.add(Text.translatable("block.crossed_nomad.camp_board.nights", crew.warning().visits(), crew.warning().nights()));
			} else if (crew.watch() != null && crew.watch().confirmed() > 0) {
				lines.add(Text.translatable("block.crossed_nomad.camp_board.watched", crew.watch().confirmed()));
			}
			return lines;
		}
		return List.of();
	}

	/** The same for a board that is a block of its own and has to be found on the plan of its camp first. */
	public List<Text> readBoardAt(BlockPos pos, PlayerEntity reader) {
		PopulationCamp camp = reader.getWorld() == this.world ? owner(pos, this.world.getBlockState(pos)) : null;
		return camp == null ? List.of() : readBoard(camp.middle(), reader);
	}

	/** The inhabited camp this block is a part of, or null. */
	private PopulationCamp owner(BlockPos pos, net.minecraft.block.BlockState state) {
		for (PopulationCamp camp : this.state.camps()) { if (camp.built() && !camp.abandoned() && camp.owns(pos, state)) { return camp; } }
		return null;
	}

	/** Players yield an assigned bench even while its resident is walking to it. Called only on bench interaction. */
	public static boolean reservedLogBench(ServerWorld world, BlockPos pos) {
		for (PopulationDirector director : DIRECTORS) { if (director.world == world && director.camps.reservedLogBench(pos)) { return true; } }
		return false;
	}

	/** Nobody takes their own home apart to get somewhere faster. Once they have left it, it is only wood. */
	public static boolean protectsFromCrossed(net.minecraft.world.World world, BlockPos pos, net.minecraft.block.BlockState state) {
		for (PopulationDirector director : DIRECTORS) { if (director.world == world && director.owner(pos, state) != null) { return true; } }
		return false;
	}

	/** Where to go first on the way to somebody on the other side of a camp's wall, or null if there is nothing to go around. */
	public static BlockPos passage(Crossed body, net.minecraft.entity.LivingEntity target) {
		for (PopulationDirector director : DIRECTORS) {
			BlockPos way = director.world == body.getWorld() ? director.camps.passage(body, target) : null;
			if (way != null) { return way; }
		}
		return null;
	}

	/** Whether they are on their way around a camp's wall to this one, or were a moment ago. */
	public static boolean isGoingAround(Crossed body, net.minecraft.entity.LivingEntity target) {
		for (PopulationDirector director : DIRECTORS) { if (director.world == body.getWorld() && director.camps.goingAround(body, target)) { return true; } }
		return false;
	}

	/** Null while records and bodies agree; otherwise the first disagreement. */
	public String checkConsistency() {
		String records = this.engine.checkConsistency();
		if (records != null) { return records; }
		for (Map.Entry<UUID, Crossed> entry : this.bodies.entrySet()) {
			PopulationGroup group = this.state.groupOf(entry.getKey());
			if (group == null) { return "body without a record " + entry.getKey(); }
			if (!group.member(entry.getKey()).physical()) { return "body of somebody recorded as simulated " + entry.getKey(); }
			if (entry.getValue().getPopulationGeneration() != group.member(entry.getKey()).generation()) { return "stale body " + entry.getKey(); }
		}
		return null;
	}

	public List<String> describeNear(ServerPlayerEntity player, int limit) {
		List<PopulationGroup> nearest = new ArrayList<>(this.state.groups());
		nearest.sort(Comparator.comparingDouble(group -> group.distanceSquared(player.getX(), player.getZ())));
		List<String> lines = new ArrayList<>();
		Iterator<PopulationGroup> iterator = nearest.iterator();
		while (iterator.hasNext() && lines.size() < limit) {
			PopulationGroup group = iterator.next();
			int bases = 0;
			for (PopulationMemory memory : group.leader().memories()) {
				if (memory.kind() == PopulationMemory.Kind.BASE) { bases++; }
			}
			lines.add(PopulationSeeder.SizeClass.of(group) + " of " + group.size() + " (" + group.highestTier() + ") "
					+ group.objective() + " at " + (int) group.x() + ", " + (int) group.z()
					+ " | " + (int) Math.sqrt(group.distanceSquared(player.getX(), player.getZ())) + " blocks | here "
					+ group.physicalCount() + (group.warning() != null ? " | marking, visit " + group.warning().visits() + " of " + group.warning().nights() : "")
					+ (group.watch() != null ? " | watching a base, seen lived in " + group.watch().confirmed() + "x" : "") + (bases > 0 ? " | knows " + bases + " base" : ""));
		}
		return lines;
	}

	/** The mixture that somebody of this tier leads. */
	static void fill(PopulationGroup group, CrossedArchetype leader, int people, java.util.random.RandomGenerator random) {
		for (int i = 0; i < people; i++) {
			PopulationSeeder.add(group, switch (leader) {
				case SCATTERED -> CrossedArchetype.SCATTERED;
				case PACK -> i < Math.max(1, 2 * people / 3) ? CrossedArchetype.PACK : CrossedArchetype.SCATTERED;
				case HUNTER -> i < Math.max(1, people / 3) ? CrossedArchetype.HUNTER : CrossedArchetype.PACK;
				case NAMED_CREW -> i < Math.max(1, people / 3) ? CrossedArchetype.NAMED_CREW : i < 2 * people / 3 ? CrossedArchetype.HUNTER : CrossedArchetype.PACK;
			}, random);
		}
	}

	/** For trying things out: puts a camp and a crew of its own in front of a player, who may well watch. Null if there is no fitting ground. */
	public BlockPos settleInFrontOf(ServerPlayerEntity player, int size) { return settleInFrontOf(player, size, false); }

	/** @param building they have only just marked out the site, and have the material for all of it */
	public BlockPos settleInFrontOf(ServerPlayerEntity player, int size, boolean building) { return settleInFrontOf(player, size, building, CrossedArchetype.HUNTER); }

	/** @param leader who leads them, and so what kind of settlement it is; somebody Named comes with a crew */
	public BlockPos settleInFrontOf(ServerPlayerEntity player, int size, boolean building, CrossedArchetype leader) {
		return settle(player, player.getYaw(), 27.0D, size, building, leader);
	}

	/** @param off how much farther from the player than the camp itself reaches */
	BlockPos settle(ServerPlayerEntity player, float bearing, double off, int size, boolean building, CrossedArchetype leader) {
		double yaw = Math.toRadians(bearing);
		return settle(player, size, building, leader, 24, reach -> new BlockPos((int) (player.getX() - Math.sin(yaw) * (reach + off)), 0, (int) (player.getZ() + Math.cos(yaw) * (reach + off))));
	}

	/** @param search how far from this column the middle may be */
	BlockPos settle(ServerPlayerEntity player, int x, int z, int search, int size, boolean building, CrossedArchetype leader) {
		return settle(player, size, building, leader, search, reach -> new BlockPos(x, 0, z));
	}

	/** @param where the middle, by how far out the camp reaches */
	private BlockPos settle(ServerPlayerEntity player, int size, boolean building, CrossedArchetype leader, int search, java.util.function.IntFunction<BlockPos> where) {
		var kind = com.branrod.crossednomad.settlement.Settlement.of(leader, leader == CrossedArchetype.NAMED_CREW).kind();
		var random = new java.util.SplittableRandom(this.world.getRandom().nextLong());
		com.branrod.crossednomad.camp.CampPlan plan = building ? kind.home(random.nextInt(), size, leader) : kind.whole(random.nextInt(), size, leader);
		int reach = plan.blueprint().reach();
		BlockPos wanted = where.apply(reach);
		BlockPos middle = com.branrod.crossednomad.camp.CampSite.find(this.world, wanted.getX(), wanted.getZ(), search, reach);
		if (middle == null || player.getBlockPos().isWithinDistance(middle, reach + 1.0D)) { return null; }
		PopulationGroup crew = new PopulationGroup(PopulationSeeder.uuid(random), middle.getX(), middle.getZ(), this.state.clock());
		fill(crew, leader, size, random);
		crew.crew = leader == CrossedArchetype.NAMED_CREW;
		crew.leader();
		this.state.add(crew);
		crew.assign(GroupObjective.REST, crew.x, crew.z, this.state.clock() + 6000L);
		PopulationCamp camp = new PopulationCamp(crew.id(), false, middle.getX(), middle.getZ());
		camp.nextPartyAt = this.state.clock() + 2400L;
		this.state.camps.add(camp);
		camp.plan = plan;
		if (building) {
			this.engine.economy().receive(crew, 0.0D, camp.plan.total() * this.config.get().camps.constructionSupplies + 4.0D, PopulationState.Flow.BROUGHT);
			this.camps.found(camp, crew, new com.branrod.crossednomad.camp.CampSite.Place(middle, com.branrod.crossednomad.camp.CampSite.facing(this.world, middle, plan.blueprint(), random.nextInt(4))), com.branrod.crossednomad.camp.CampPlan.Shape.OPEN);
		} else {
			camp.work = plan.total();
			this.camps.found(camp, crew, new com.branrod.crossednomad.camp.CampSite.Place(middle, com.branrod.crossednomad.camp.CampSite.facing(this.world, middle, plan.blueprint(), random.nextInt(4))), com.branrod.crossednomad.camp.CampPlan.Shape.OPEN);
		}
		for (PopulationMember member : List.copyOf(crew.members())) {
			for (int attempt = 0; attempt < 24 && !member.physical(); attempt++) {
				BlockPos at = this.camps.arrivalSpot(camp);
				Crossed body = at == null ? null : embody(crew, member, at);
				if (body != null) { this.camps.startInPlace(crew, camp, body, -1.0D); }
			}
		}
		return middle;
	}

	/** Those who belong there, but whose body is still somewhere else. */
	private int late(PopulationGroup owner, PopulationCamp camp) {
		if (!this.engine.athome(owner, camp)) { return 0; }
		int late = 0;
		for (PopulationMember member : owner.members()) {
			Crossed body = this.bodies.get(member.id());
			if (body == null ? !member.couldHaveReached(camp.x, camp.z, this.state.clock()) : camp.distanceSquared(body.getX(), body.getZ()) > square(camp.reach() + 15.0D)) { late++; }
		}
		return late;
	}

	/** The nearest camps, who lives there and what is going on. */
	public List<String> campLines(ServerPlayerEntity player, int limit) {
		return this.state.camps().stream()
				.sorted(Comparator.comparingDouble(camp -> camp.distanceSquared(player.getX(), player.getZ())))
				.limit(limit)
				.map(camp -> {
					PopulationGroup owner = this.state.group(camp.owner);
					return (camp.siege ? "Camp before an attack" : "Camp") + " at " + (int) camp.x + ", " + (int) camp.z + " | "
							+ (int) Math.sqrt(camp.distanceSquared(player.getX(), player.getZ())) + " blocks | "
							+ (camp.abandoned || owner == null ? "deserted" : (owner.size() - late(owner, camp)) + " at home, " + (late(owner, camp) > 0 ? late(owner, camp) + " on their way back, " : "") + this.engine.away(owner) + " out scavenging, "
									+ camp.mood.name().toLowerCase(java.util.Locale.ROOT)
									+ (this.engine.economy().enabled() ? String.format(java.util.Locale.ROOT, ", food for %.1f days, supplies %.1f", this.engine.economy().daysLeft(owner, camp), camp.supplies) : ""))
							+ construction(camp) + (camp.built ? "" : " | not put up yet");
				}).toList();
	}

	private String construction(PopulationCamp camp) {
		if (camp.plan == null) { return ""; }
		var stage = camp.stage();
		int[] phase = camp.phase();
		return String.format(java.util.Locale.ROOT, " | %s%s, %d of %d steps stand", camp.finished() ? "finished" : String.format(java.util.Locale.ROOT, "%.0f%% built", 100.0D * camp.progress()),
				stage == null ? "" : ", phase " + phase[0] + " of " + phase[1] + " (" + stage.name().toLowerCase(java.util.Locale.ROOT) + (camp.started(stage) ? "" : ", not begun") + ")", camp.placed.cardinality(), camp.plan.steps().size())
				+ (camp.plan.shape() == com.branrod.crossednomad.camp.CampPlan.Shape.HILLSIDE ? ", in a hillside" : "");
	}

	/** Every Named crew this world has had, the living first. */
	public List<String> crewLines() {
		List<String> lines = new ArrayList<>();
		this.state.crews().stream().sorted(java.util.Comparator.comparing((NamedCrew crew) -> crew.status().over()).thenComparingLong(NamedCrew::founded)).limit(12).forEach(crew -> {
			PopulationGroup group = this.state.group(crew.group());
			lines.add(crew.name() + " (" + crew.temper().name().toLowerCase(java.util.Locale.ROOT) + ", " + crew.status().name().toLowerCase(java.util.Locale.ROOT) + ") since day "
					+ crew.founded() / PopulationEngine.DAY + " | riding " + crew.riding() + ", recruited " + crew.recruited() + ", dead " + crew.casualties() + " | leaders " + crew.reigns().size()
					+ " | raids " + crew.raids() + ", trails " + crew.leads().size() + " (lost " + crew.trailsLost() + ", found again " + crew.trailsRegained() + ")"
					+ (group == null ? "" : " | " + group.objective().name().toLowerCase(java.util.Locale.ROOT) + " at " + (int) group.x() + ", " + (int) group.z()));
		});
		return lines;
	}

	public List<String> summary() {
		int crews = 0;
		int hunters = 0;
		int named = 0;
		for (PopulationGroup group : this.state.groups()) {
			if (group.crew()) { crews++; }
			for (PopulationMember member : group.members()) {
				if (member.tier() == CrossedArchetype.HUNTER) { hunters++; }
				if (member.tier() == CrossedArchetype.NAMED_CREW) { named++; }
			}
		}
		List<String> lines = new ArrayList<>();
		lines.add("Population " + this.state.population() + " in " + this.state.groups().size() + " groups | crews " + crews
				+ " | Hunters " + hunters + " | Named " + named + " | physical " + this.bodies.size());
		lines.add("Encounters: incidental " + this.state.metric(PopulationState.Metric.ENCOUNTER_INCIDENTAL) + ", pack "
				+ this.state.metric(PopulationState.Metric.ENCOUNTER_PACK_ATTACK) + ", scouts " + this.state.metric(PopulationState.Metric.ENCOUNTER_SCOUT)
				+ " | bases found " + this.state.metric(PopulationState.Metric.BASES_DISCOVERED));
		lines.add("Raids: decided " + this.state.metric(PopulationState.Metric.RAIDS_LAUNCHED) + ", fought "
				+ this.state.metric(PopulationState.Metric.RAIDS_ENGAGED) + ", repelled " + this.state.metric(PopulationState.Metric.RAIDS_REPELLED)
				+ " | under way " + this.state.raids().size() + " | announced " + this.state.metric(PopulationState.Metric.WARNINGS_BEGUN)
				+ ", marking visits " + this.state.metric(PopulationState.Metric.MARKING_VISITS));
		lines.add("Watching: started " + this.state.metric(PopulationState.Metric.WATCHES_BEGUN) + ", visits " + this.state.metric(PopulationState.Metric.WATCH_VISITS)
				+ ", signs left " + this.state.metric(PopulationState.Metric.WATCH_SIGNS) + ", scouts lost " + this.state.metric(PopulationState.Metric.WATCH_SCOUTS_LOST)
				+ ", silent discoveries " + this.state.metric(PopulationState.Metric.SILENT_DISCOVERIES));
		lines.add("Camps: " + this.state.camps().stream().filter(camp -> !camp.abandoned).count() + " lived in, " + this.state.camps().stream().filter(camp -> camp.built).count()
				+ " standing, " + this.state.camps().stream().filter(camp -> !camp.abandoned && !camp.finished()).count() + " being built | parties sent " + this.state.metric(PopulationState.Metric.PARTIES_SENT) + ", returned " + this.state.metric(PopulationState.Metric.PARTIES_RETURNED));
		int[] tiers = new int[4];
		for (PopulationGroup group : this.state.groups()) { for (PopulationMember member : group.members()) { tiers[member.tier().ordinal()]++; } }
		double share = 100.0D / Math.max(1, this.state.population());
		lines.add(String.format(java.util.Locale.ROOT, "World age: day %.1f, %.0f%% mature | tiers %.1f / %.1f / %.1f / %.2f %%", this.engine.progression().age(),
				100.0D * this.engine.progression().maturity(), tiers[0] * share, tiers[1] * share, tiers[2] * share, tiers[3] * share));
		lines.add("Food: gathered " + Math.round(this.state.flow(PopulationState.Flow.GATHERED, true)) + ", eaten " + Math.round(this.state.flow(PopulationState.Flow.EATEN, true))
				+ ", lost " + Math.round(this.state.flow(PopulationState.Flow.LOST, true)) + " | hungry groups " + this.state.groups().stream().filter(group -> group.hunger() > 0.25D).count()
				+ ", starved " + this.state.metric(PopulationState.Metric.STARVED) + " | parties empty-handed " + this.state.metric(PopulationState.Metric.PARTIES_EMPTY)
				+ ", never back " + this.state.metric(PopulationState.Metric.PARTIES_LOST));
		for (ServerPlayerEntity player : this.world.getPlayers()) {
			lines.add(String.format(java.util.Locale.ROOT, "Heat on %s: %.0f%% (%.1f recent dead), raids survived here %d, takeovers %d", player.getName().getString(),
					100.0D * this.engine.heat(player.getUuid()), this.engine.lostTo(player.getUuid()),
					this.engine.raidsWithstood(player.getX(), player.getZ()), this.state.metric(PopulationState.Metric.TAKEOVERS)));
		}
		if (!active()) { lines.add("Paused: spawning is off, the world is peaceful or nobody is online."); }
		String fault = checkConsistency();
		if (fault != null) {
			lines.add("INCONSISTENT: " + fault);
			CrossedNomad.LOGGER.warn("Population records disagree: {}", fault);
		}
		return lines;
	}

	public List<String> villageLines(ServerPlayerEntity player, int limit) {
		return this.state.villages().stream()
				.sorted(Comparator.comparingDouble(village -> village.distanceSquared(player.getX(), player.getZ())))
				.limit(limit)
				.map(village -> village.state() + (village.headquarters() ? " crew headquarters" : "") + " at " + village.x() + ", " + village.z()
						+ " | houses " + village.houses() + " | villagers " + village.villagers() + " | golems " + village.golems())
				.toList();
	}
}
