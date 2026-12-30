package com.branrod.crossednomad.raid;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.PopulationDirector;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.raid.RaidOperation.Temper;
import com.branrod.crossednomad.raid.RaidOperation.Want;
import com.branrod.crossednomad.registry.ModBlocks;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.GolemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameRules;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

/**
 * Raiders wrecking a place on purpose. Each attack has one {@link RaidOperation}; this looks for things worth wrecking a
 * slice at a time, hands them out, and is asked again before anything breaks. Every change also passes
 * {@link CrossedWorldModificationPolicy}, and movement stays with the traversal goal.
 */
public final class RaidDestruction {
	private static final String KEY = "crossed_nomad_raid_damage";
	private static final int SCAN_PER_TICK = 600;
	private static final long RESCAN_TICKS = 700L;
	private static final long ERRAND_TICKS = 700L;
	/** A village that was wrecked is left alone for a while, even by others. */
	private static final long REMEMBERED_TICKS = 3L * 24000L;
	private static final long UNSEEN_TICKS = 300L;
	private static final double REACH_SQUARED = 10.0D;
	/** Whoever gets no closer for this long tries something else. */
	private static final long STALLED_TICKS = 160L;
	private static final long LOOK_INTERVAL = 10L;
	/** How long after the last sight of a defender they stay on their guard. */
	private static final long GUARD_TICKS = 100L;
	/** Not one blow landed for this long: whoever it is cannot be got at, and some of them turn to the place instead. */
	private static final long STANDOFF_TICKS = 600L;
	private static final long STANDOFF_ENDS_TICKS = 3600L;
	private static final double DEFENDER_SIGHT = 32.0D;
	private static final double RALLY_RANGE_SQUARED = 48.0D * 48.0D;
	private static final double AT_HAND_SQUARED = 5.0D * 5.0D;
	private static final long WAY_IN_INTERVAL = 40L;
	/** Enough for the whole ground around a place. Looked at once per attempt at a fence at most. */
	private static final int WAY_AROUND_CELLS = 6000;
	private static final int PATIENCE = 8;
	private static final long FIRST_TORCH_TICKS = 200L;
	private static final long TORCH_INTERVAL = 300L;
	private static final double FIRES_APART_SQUARED = 5.0D * 5.0D;
	/** Nothing more was wrecked for this long: they are done here. */
	private static final long DONE_TICKS = 900L;

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	/** Something one raider is on their way to, or busy with. */
	public record Errand(UUID operation, BlockPos target, BlockPos stand, Want want, boolean torch, boolean breach, long since) {
	}

	private record Approach(double nearest, long at) {
	}

	private static final class Live {
		final RaidOperation operation;
		final RegistryKey<World> dimension;
		final Map<UUID, Errand> errands = new HashMap<>();
		final Map<UUID, Long> resting = new HashMap<>();
		/** Everybody taking part, and when they were last seen doing so. Several bands may be at it. */
		final Map<UUID, Long> members = new HashMap<>();
		final Map<UUID, Integer> failures = new HashMap<>();
		long searchedAt;
		long cursor;
		long nextScanAt;
		long lastSeenAt;
		boolean arrived;
		final Map<UUID, Approach> approaches = new HashMap<>();
		/** Who stands up to them right now, seen by at least one of them. */
		final Set<UUID> defenders = new HashSet<>();
		/** Those sent to wreck things while the others keep somebody at bay whom nobody can get at. */
		final Set<UUID> detail = new HashSet<>();
		final List<BlockPos> torched = new ArrayList<>();
		long defendedAt = -1L;
		long struckAt;
		long workedAt = -1L;
		long nextWayInAt;
		long nextTorchAt;
		boolean scanned;

		boolean defended(long now) { return this.defendedAt >= 0L && now - this.defendedAt <= GUARD_TICKS; }

		boolean standoff(long now) { return defended(now) && now - this.struckAt > STANDOFF_TICKS; }

		Live(RaidOperation operation, RegistryKey<World> dimension, long now) {
			this.operation = operation;
			this.dimension = dimension;
			this.lastSeenAt = now;
		}
	}

	private RaidDestruction() {
	}

	private static CrossedNomadConfig.RaidDestruction settings() { return ConfigManager.get().raidDestruction; }

	public static void register() {
		ServerTickEvents.END_WORLD_TICK.register(RaidDestruction::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			LIVE.clear();
			for (ServerWorld world : server.getWorlds()) {
				for (RaidOperation operation : Damage.of(world).operations.values()) { LIVE.put(operation.id(), new Live(operation, world.getRegistryKey(), world.getTime())); }
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LIVE.clear());
	}

	// ---------------------------------------------------------------- operations

	/** Begins what these may do to this place, once per raid or, for a village, once in a while. */
	public static RaidOperation open(ServerWorld world, UUID id, BlockPos center, int raiders, Temper temper) {
		Live known = LIVE.get(id);
		if (known != null) {
			if (known.operation.closed() && settings().destructionEnabled) {
				known.operation.resume();
				known.lastSeenAt = world.getTime();
				known.workedAt = -1L;
				known.scanned = false;
				Damage.of(world).markDirty();
			}
			return known.operation;
		}
		if (!settings().destructionEnabled) { return null; }
		RaidOperation operation = new RaidOperation(id, center, raiders, temper, settings(), world.getTime(), new java.util.SplittableRandom(world.getRandom().nextLong()));
		LIVE.put(id, new Live(operation, world.getRegistryKey(), world.getTime()));
		Damage damage = Damage.of(world);
		damage.operations.put(id, operation);
		damage.markDirty();
		return operation;
	}

	/** These are here and take part. */
	public static void attend(ServerWorld world, UUID id, List<? extends Crossed> present, boolean arrived) {
		Live live = LIVE.get(id);
		if (live == null || live.operation.closed()) { return; }
		long now = world.getTime();
		live.lastSeenAt = now;
		if (arrived && live.workedAt < 0L) {
			live.workedAt = now;
			live.nextTorchAt = now + FIRST_TORCH_TICKS;
		}
		live.arrived |= arrived;
		for (Crossed body : present) { live.members.put(body.getUuid(), now); }
		live.members.entrySet().removeIf(member -> {
			if (now - member.getValue() <= UNSEEN_TICKS) { return false; }
			drop(live, member.getKey());
			live.resting.remove(member.getKey());
			live.failures.remove(member.getKey());
			return true;
		});
	}

	public static void close(ServerWorld world, UUID id) {
		Live live = LIVE.get(id);
		if (live == null) { return; }
		live.operation.close(world.getTime());
		live.errands.clear();
		live.members.clear();
		live.resting.clear();
		live.failures.clear();
		live.approaches.clear();
		live.defenders.clear();
		live.detail.clear();
		live.defendedAt = -1L;
		Damage.of(world).markDirty();
	}

	public static RaidOperation operation(UUID id) {
		Live live = id == null ? null : LIVE.get(id);
		return live == null ? null : live.operation;
	}

	private static Live of(Crossed mob) {
		UUID raid = mob.getActiveRaidId();
		Live live = raid == null ? null : LIVE.get(raid);
		if (live != null) { return live; }
		Live present = null;
		for (Live other : LIVE.values()) {
			if (other.errands.containsKey(mob.getUuid())) { return other; }
			if (present == null && other.members.containsKey(mob.getUuid())) { present = other; }
		}
		return present;
	}

	/** Whether this one is part of an attack with a limit of its own. */
	public static boolean limited(Crossed mob) { return !LIVE.isEmpty() && of(mob) != null; }

	/**
	 * Whether they may still break their way through something here. Those not on a raid, or not at the place under attack yet,
	 * are bound by their usual rules only.
	 */
	public static boolean mayBreach(Crossed mob, BlockPos pos) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		if (live == null || live.operation.closed() || !live.operation.inside(pos)) { return true; }
		return live.operation.mayBreach() && !(mob.getWorld() instanceof ServerWorld world && kind(world.getBlockState(pos)) == Want.BARRICADE && live.operation.openedNear(pos, site(world, mob)));
	}

	/** @param was what stood there */
	public static void breached(Crossed mob, BlockPos pos, BlockState was) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		if (live == null || live.operation.closed() || !live.operation.inside(pos) || !(mob.getWorld() instanceof ServerWorld world)) { return; }
		live.operation.opened(pos, kind(was) == Want.BARRICADE);
		live.workedAt = world.getTime();
		live.nextScanAt = world.getTime();
		live.resting.clear();
		Damage.of(world).markDirty();
	}

	// ---------------------------------------------------------------- errands

	public static Errand current(Crossed mob) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		return live == null ? null : live.errands.get(mob.getUuid());
	}

	private static boolean allowed(ServerWorld world) {
		return PressureSettings.isBlockBreakingEnabled() && PressureSettings.isRaidBlockDamageEnabled() && settings().destructionEnabled && CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world);
	}

	private static boolean fit(Crossed mob, Live live, ServerWorld world) {
		return live.arrived && !live.operation.closed() && live.dimension.equals(world.getRegistryKey()) && (!live.defended(world.getTime()) || live.detail.contains(mob.getUuid()))
				&& mob.getTarget() == null && !mob.isWithdrawing()
				&& !mob.hasBrokenCohesion() && allowed(world);
	}

	/** What this one should be wrecking now, or null if they have better things to do. */
	public static Errand errand(Crossed mob) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		if (live == null || !(mob.getWorld() instanceof ServerWorld world)) { return null; }
		UUID who = mob.getUuid();
		long now = world.getTime();
		Errand errand = live.errands.get(who);
		if (errand != null && live.operation.closed()) { return leaving(mob, live, world, errand, now); }
		if (!fit(mob, live, world)) {
			drop(live, who);
			return null;
		}
		if (errand != null) {
			if (now - errand.since() > ERRAND_TICKS || stalled(mob, live, errand, now)) {
				live.operation.giveUp(who, errand.target());
				live.errands.remove(who);
				live.resting.put(who, now + 20L);
			} else if (live.operation.claimedBy(who, errand.target(), now) && want(world, errand.target(), mob) == errand.want()) {
				return errand;
			} else {
				drop(live, who);
			}
		}
		// Nobody plans a way in mid-air, and one search a tick is enough for all of them.
		if (!mob.isOnGround() || live.searchedAt == now) { return null; }
		if (now < live.resting.getOrDefault(who, 0L) || !live.operation.knowsTargets()
				|| live.errands.size() >= live.operation.wreckers(live.members.size())
				|| !live.operation.inside(mob.getBlockPos()) && live.operation.center().getSquaredDistance(mob.getBlockPos()) > 40.0D * 40.0D) { return null; }
		RaidOperation.Site site = site(world, mob);
		boolean torch = mayTorch(live, world, now);
		BlockPos target = torch ? live.operation.pick(who, mob.getX(), mob.getY(), mob.getZ(), site, now, pos -> takesFire(live, world, pos)) : null;
		torch = target != null;
		if (!torch) { target = live.operation.pick(who, mob.getX(), mob.getY(), mob.getZ(), site, now); }
		if (target == null) {
			live.resting.put(who, now + 60L);
			return null;
		}
		live.searchedAt = now;
		BlockPos stand = stand(world, mob, target);
		if (stand == null) {
			live.operation.giveUp(who, target);
			errand = wayIn(world, mob, live, target, site, now);
			if (errand != null) {
				live.failures.remove(who);
				live.errands.put(who, errand);
				return errand;
			}
			live.resting.put(who, now + (10L << Math.min(4, live.failures.merge(who, 1, Integer::sum))));
			return null;
		}
		live.failures.remove(who);
		errand = new Errand(live.operation.id(), target, stand, want(world, target, mob), torch, false, now);
		live.errands.put(who, errand);
		return errand;
	}

	/** One torch at a time, and not all of them in the first minute. */
	private static boolean mayTorch(Live live, ServerWorld world, long now) {
		return now >= live.nextTorchAt && live.operation.mayLight() && world.getGameRules().getBoolean(GameRules.DO_FIRE_TICK)
				&& live.errands.values().stream().noneMatch(Errand::torch);
	}

	private static boolean takesFire(Live live, ServerWorld world, BlockPos pos) {
		return burns(world, pos) && !world.hasRain(pos.up()) && kindling(world, pos) != null
				&& live.torched.stream().noneMatch(fire -> fire.getSquaredDistance(pos) < FIRES_APART_SQUARED);
	}

	private static boolean stalled(Crossed mob, Live live, Errand errand, long now) {
		double distance = Math.sqrt(errand.stand().getSquaredDistance(mob.getPos()));
		Approach approach = live.approaches.get(mob.getUuid());
		if (approach == null || approach.at() < errand.since() || distance < 2.0D || distance < approach.nearest() - 1.0D) {
			live.approaches.put(mob.getUuid(), new Approach(distance, now));
			return false;
		}
		return now - approach.at() > STALLED_TICKS;
	}

	/**
	 * What they want lies behind a fence. One of them opens it where it is shortest, everybody else waits for that gap.
	 * Only a block that can be walked past on both sides and leads towards the target will do.
	 */
	private static Errand wayIn(ServerWorld world, Crossed mob, Live live, BlockPos target, RaidOperation.Site site, long now) {
		if (now < live.nextWayInAt || !live.operation.mayBreach() || live.operation.breaching(now)) { return null; }
		live.nextWayInAt = now + WAY_IN_INTERVAL;
		List<BlockPos> fences = new ArrayList<>(live.operation.barricades());
		fences.sort(java.util.Comparator.comparingDouble(pos -> Math.sqrt(pos.getSquaredDistance(mob.getPos())) + Math.sqrt(pos.getSquaredDistance(target))));
		Map<BlockPos, BlockPos> sides = new java.util.LinkedHashMap<>();
		for (BlockPos fence : fences) {
			if (sides.size() >= 12) { break; }
			if (!site.able(fence) || live.operation.openedNear(fence, site)) { continue; }
			for (Direction side : Direction.Type.HORIZONTAL) {
				BlockPos near = fence.offset(side);
				BlockPos far = fence.offset(side.getOpposite());
				if (far.getSquaredDistance(target) < near.getSquaredDistance(target) && world.isChunkLoaded(new ChunkPos(near).toLong()) && world.isChunkLoaded(new ChunkPos(far).toLong())
						&& Double.isFinite(CrossedTerrainGeometry.findStandY(world, near, mob.getWidth())) && Double.isFinite(CrossedTerrainGeometry.findStandY(world, far, mob.getWidth()))) {
					sides.putIfAbsent(near, fence);
				}
			}
		}
		if (sides.isEmpty()) { return null; }
		Path path = CrossedNaturalPathProbe.findFreshPathToAny(mob, Set.copyOf(sides.keySet()), 0);
		BlockPos fence = path == null || !path.reachesTarget() ? null : sides.get(path.getTarget());
		if (fence == null) { return null; }
		BlockPos near = path.getTarget();
		// Too far to find on foot from here is not the same as closed. Only somebody who keeps failing breaks it all the same.
		if (live.failures.getOrDefault(mob.getUuid(), 0) < PATIENCE && wayAround(world, live, near, fence.add(fence.subtract(near)), mob.getWidth())) { return null; }
		if (!live.operation.claimBreach(mob.getUuid(), fence, site, now)) { return null; }
		return new Errand(live.operation.id(), fence, path.getTarget(), Want.BARRICADE, false, true, now);
	}

	/** Whether one can walk from one side of a fence to the other without breaking anything. */
	private static boolean wayAround(ServerWorld world, Live live, BlockPos from, BlockPos to, double width) {
		Map<BlockPos, Double> ground = around(world, live, from, to, width);
		return ground != null && ground.containsKey(to);
	}

	/**
	 * All the ground that can be walked to from here at this place, or only until {@code to} is found.
	 * Without {@code to}: null as soon as it leads away from the place, or is too much to look at.
	 */
	private static Map<BlockPos, Double> around(ServerWorld world, Live live, BlockPos from, BlockPos to, double width) {
		BlockPos center = live.operation.center();
		int reach = live.operation.radius() + 6;
		Map<BlockPos, Double> known = new HashMap<>();
		java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>();
		known.put(from, CrossedTerrainGeometry.findStandY(world, from, width));
		open.add(from);
		while (!open.isEmpty() && known.size() < WAY_AROUND_CELLS) {
			BlockPos at = open.poll();
			double height = known.get(at);
			for (Direction side : Direction.Type.HORIZONTAL) {
				for (int dy = 1; dy >= -2; dy--) {
					BlockPos next = at.offset(side).up(dy);
					if (known.containsKey(next)) { break; }
					if (Math.abs(next.getX() - center.getX()) > reach || Math.abs(next.getZ() - center.getZ()) > reach || !world.isChunkLoaded(new ChunkPos(next).toLong())) {
						if (to == null) { return null; }
						continue;
					}
					// They swim and open doors. Whoever can do that is not shut in.
					if (to == null && (!world.getFluidState(next).isEmpty() || world.getBlockState(next).getBlock() instanceof DoorBlock)) { return null; }
					double y = to != null || CrossedNavigationHelper.isValidGroundPos(world, next) ? CrossedTerrainGeometry.findStandY(world, next, width) : Double.NaN;
					if (!Double.isFinite(y) || y - height > 1.0D || height - y > 3.0D) { continue; }
					known.put(next, y);
					if (next.equals(to)) { return known; }
					open.add(next);
					break;
				}
			}
		}
		return to == null && !open.isEmpty() ? null : known;
	}

	// ---------------------------------------------------------------- getting out again

	private static Errand leaving(Crossed mob, Live live, ServerWorld world, Errand errand, long now) {
		UUID who = mob.getUuid();
		if (mob.isWithdrawing() && mob.getTarget() == null && allowed(world) && now - errand.since() <= ERRAND_TICKS && !stalled(mob, live, errand, now)
				&& live.operation.mayOpen(who, errand.target(), now) && want(world, errand.target(), mob) == errand.want()) { return errand; }
		drop(live, who);
		return null;
	}

	/**
	 * It is over and this one wants to leave, but dropped over a fence on the way in and cannot get out. If there really is no
	 * way, one of them opens one fence on the side they are heading for, out of what the attack was allowed to break anyway.
	 */
	public static boolean breakOut(ServerWorld world, Crossed mob, double goalX, double goalZ) {
		long now = world.getTime();
		if (LIVE.isEmpty() || !mob.isWithdrawing() || mob.getTarget() != null || !mob.isOnGround() || !allowed(world)) { return false; }
		for (Live live : LIVE.values()) {
			if (!live.dimension.equals(world.getRegistryKey()) || !live.operation.mayLeave() || !live.operation.inside(mob.getBlockPos())) { continue; }
			if (live.operation.breaching(now) || now < live.nextWayInAt) { return false; }
			live.nextWayInAt = now + WAY_IN_INTERVAL;
			Errand errand = wayOut(world, mob, live, goalX, goalZ, now);
			if (errand == null || !live.operation.claimExit(mob.getUuid(), errand.target(), now)) { return false; }
			live.errands.put(mob.getUuid(), errand);
			live.approaches.remove(mob.getUuid());
			return true;
		}
		return false;
	}

	/**
	 * The cell whose floor they stand on. Pressed against a fence the middle of the body is over the fence itself, and from
	 * its top both sides are in reach.
	 */
	private static BlockPos footing(ServerWorld world, Crossed mob) {
		BlockPos at = mob.getBlockPos();
		if (CrossedNavigationHelper.isValidGroundPos(world, at)) { return at; }
		Box box = mob.getBoundingBox();
		BlockPos best = at;
		double nearest = Double.POSITIVE_INFINITY;
		for (BlockPos pos : BlockPos.iterate(BlockPos.ofFloored(box.minX, mob.getY(), box.minZ), BlockPos.ofFloored(box.maxX, mob.getY(), box.maxZ))) {
			double far = Math.hypot(pos.getX() + 0.5D - mob.getX(), pos.getZ() + 0.5D - mob.getZ());
			if (far < nearest && CrossedNavigationHelper.isValidGroundPos(world, pos) && Math.abs(CrossedTerrainGeometry.findStandY(world, pos, mob.getWidth()) - mob.getY()) < 0.6D) {
				nearest = far;
				best = pos.toImmutable();
			}
		}
		return best;
	}

	private static Errand wayOut(ServerWorld world, Crossed mob, Live live, double goalX, double goalZ, long now) {
		Map<BlockPos, Double> ground = around(world, live, footing(world, mob), null, mob.getWidth());
		if (ground == null) { return null; }
		RaidOperation.Site site = site(world, mob);
		record Gap(BlockPos near, BlockPos fence, BlockPos far, double cost) {
		}
		List<Gap> gaps = new ArrayList<>();
		for (BlockPos near : ground.keySet()) {
			for (Direction side : Direction.Type.HORIZONTAL) {
				BlockPos fence = near.offset(side);
				BlockPos far = fence.offset(side);
				if (site.want(fence) != Want.BARRICADE || !site.able(fence) || !live.operation.inside(fence) || ground.containsKey(far)
						|| !CrossedNavigationHelper.isValidGroundPos(world, far)) { continue; }
				gaps.add(new Gap(near, fence, far, Math.sqrt(near.getSquaredDistance(mob.getPos())) + Math.hypot(goalX - far.getX(), goalZ - far.getZ())));
			}
		}
		gaps.sort(java.util.Comparator.comparingDouble(Gap::cost));
		Map<BlockPos, BlockPos> sides = new java.util.LinkedHashMap<>();
		int looked = 0;
		for (Gap gap : gaps) {
			if (looked >= 6 || sides.size() >= 3) { break; }
			if (sides.containsKey(gap.near())) { continue; }
			looked++;
			// What lies behind it must lead somewhere.
			if (around(world, live, gap.far(), null, mob.getWidth()) == null) { sides.put(gap.near(), gap.fence()); }
		}
		if (sides.isEmpty()) { return null; }
		Path path = CrossedNaturalPathProbe.findFreshPathToAny(mob, Set.copyOf(sides.keySet()), 0);
		BlockPos fence = path == null || !path.reachesTarget() ? null : sides.get(path.getTarget());
		return fence == null ? null : new Errand(live.operation.id(), fence, path.getTarget(), Want.BARRICADE, false, true, now);
	}

	// ---------------------------------------------------------------- resistance

	private static List<Crossed> bodies(ServerWorld world, Live live) {
		List<Crossed> bodies = new ArrayList<>();
		for (UUID member : live.members.keySet()) {
			if (world.getEntity(member) instanceof Crossed body && body.isAlive() && !body.isWithdrawing() && !body.hasBrokenCohesion()) { bodies.add(body); }
		}
		return bodies;
	}

	private static boolean hitBy(LivingEntity victim, LivingEntity attacker, int ticks) {
		return victim.getAttacker() == attacker && victim.age - victim.getLastAttackedTime() <= ticks;
	}

	/** Players and golems at the place whom one of them can see or is after already, and whoever has just hit one of them. Hidden ones stay hidden. */
	private static List<LivingEntity> defenders(ServerWorld world, Live live, List<Crossed> bodies) {
		Set<LivingEntity> found = new java.util.LinkedHashSet<>();
		double range = live.operation.radius() + 8.0D;
		for (Crossed body : bodies) {
			LivingEntity target = body.getTarget();
			if ((target instanceof PlayerEntity || target instanceof GolemEntity) && target.getBlockPos().isWithinDistance(live.operation.center(), range)) { found.add(target); }
			LivingEntity attacker = body.getAttacker();
			if (attacker != null && !(attacker instanceof Crossed) && hitBy(body, attacker, 100) && body.isValidLiveTarget(attacker) && body.squaredDistanceTo(attacker) <= RALLY_RANGE_SQUARED) { found.add(attacker); }
		}
		List<LivingEntity> about = new ArrayList<>(world.getEntitiesByClass(GolemEntity.class, new Box(live.operation.center()).expand(range), LivingEntity::isAlive));
		for (ServerPlayerEntity player : world.getPlayers()) {
			if (player.getBlockPos().isWithinDistance(live.operation.center(), range)) { about.add(player); }
		}
		for (LivingEntity one : about) {
			for (Crossed body : bodies) {
				if (!found.contains(one) && body.isValidLiveTarget(one) && body.isInRange(one, DEFENDER_SIGHT) && body.getVisibilityCache().canSee(one)) { found.add(one); }
			}
		}
		return new ArrayList<>(found);
	}

	/** Whoever defends the place is everybody's business, before anything is wrecked. */
	private static void lookOut(ServerWorld world, Live live, long now) {
		List<Crossed> bodies = bodies(world, live);
		List<LivingEntity> defenders = defenders(world, live, bodies);
		live.defenders.clear();
		for (Crossed body : bodies) {
			LivingEntity target = body.getTarget();
			if (target != null && struckLately(target)) { live.struckAt = now; }
		}
		if (defenders.isEmpty()) {
			if (!live.defended(now)) { live.detail.clear(); }
			return;
		}
		if (!live.defended(now)) { live.struckAt = now; }
		live.defendedAt = now;
		for (LivingEntity defender : defenders) {
			live.defenders.add(defender.getUuid());
			if (struckLately(defender)) { live.struckAt = now; }
		}
		if (live.standoff(now)) {
			detach(live, bodies, defenders);
		} else {
			live.detail.clear();
		}
		for (Crossed body : bodies) {
			if (live.detail.contains(body.getUuid())) { continue; }
			drop(live, body.getUuid());
			LivingEntity target = body.getTarget();
			if (target != null && defenders.contains(target)) { continue; }
			LivingEntity nearest = nearest(body, defenders);
			if (body.squaredDistanceTo(nearest) <= RALLY_RANGE_SQUARED && (target == null || body.squaredDistanceTo(target) > AT_HAND_SQUARED)) { body.setTarget(nearest); }
		}
	}

	private static boolean struckLately(LivingEntity victim) { return victim.getAttacker() instanceof Crossed && victim.age - victim.getLastAttackedTime() <= 100; }

	private static LivingEntity nearest(Crossed body, List<LivingEntity> defenders) {
		return defenders.stream().min(java.util.Comparator.comparingDouble(body::squaredDistanceTo)).orElseThrow();
	}

	/** Those farthest from the fight, no more than would wreck things anyway. They stay at it as long as this lasts. */
	private static void detach(Live live, List<Crossed> bodies, List<LivingEntity> defenders) {
		live.detail.retainAll(bodies.stream().map(Crossed::getUuid).toList());
		// Somebody always stays on guard.
		int wanted = Math.min(live.operation.wreckers(bodies.size()), bodies.size() - 1);
		if (!live.operation.wrecking()) {
			live.detail.clear();
			return;
		}
		List<Crossed> others = new ArrayList<>(bodies.stream().filter(body -> !live.detail.contains(body.getUuid())).toList());
		others.sort(java.util.Comparator.comparingDouble(body -> -body.squaredDistanceTo(nearest(body, defenders))));
		for (Crossed body : others) { if (live.detail.size() < wanted) { live.detail.add(body.getUuid()); } }
	}

	/** Whether this is somebody defending the place these are attacking. */
	public static boolean defending(Crossed mob, LivingEntity target) {
		Live live = LIVE.isEmpty() || target == null ? null : of(mob);
		return live != null && live.defenders.contains(target.getUuid());
	}

	/** With defenders about, nobody runs after a villager. */
	public static boolean fighting(Crossed mob) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		return live != null && !live.defenders.isEmpty();
	}

	/** Whether the others see to this one while this raider wrecks things. Up close everybody fights for themselves. */
	public static boolean leftToOthers(Crossed mob, LivingEntity target) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		return live != null && live.detail.contains(mob.getUuid()) && live.defenders.contains(target.getUuid()) && mob.squaredDistanceTo(target) > AT_HAND_SQUARED;
	}

	// ---------------------------------------------------------------- done

	/** Where nothing may be broken there is nothing to be done with either, and the older rules alone end a raid. */
	private static boolean idle(ServerWorld world, Live live, long now) {
		return live != null && !live.operation.closed() && allowed(world) && live.arrived && live.workedAt >= 0L
				&& (live.scanned || !live.operation.wrecking()) && now - live.workedAt > DONE_TICKS;
	}

	/** Nothing more to be had here: the limit is used up, or whatever is left is out of reach, and there is nobody left to hit either. */
	public static boolean finished(ServerWorld world, UUID id) {
		Live live = LIVE.get(id);
		long now = world.getTime();
		return idle(world, live, now) && !live.defended(now) && now - live.struckAt > DONE_TICKS;
	}

	/** Somebody defies them where nobody can get at them, and there is nothing left to do about it. */
	public static boolean defied(ServerWorld world, UUID id) {
		Live live = LIVE.get(id);
		long now = world.getTime();
		return idle(world, live, now) && live.standoff(now) && now - live.struckAt > STANDOFF_ENDS_TICKS;
	}

	private static void drop(Live live, UUID who) {
		if (live.errands.remove(who) != null) { live.operation.release(who); }
	}

	/** Somewhere next to it that they can walk to without breaking anything first. */
	private static BlockPos stand(ServerWorld world, Crossed mob, BlockPos target) {
		List<BlockPos> spots = new ArrayList<>();
		for (int dy = 0; dy >= -2; dy--) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos feet = target.add(dx, dy, dz);
					if (dx == 0 && dz == 0 && dy != -2 || !world.isChunkLoaded(new ChunkPos(feet).toLong())) { continue; }
					double y = CrossedTerrainGeometry.findStandY(world, feet, mob.getWidth());
					if (!Double.isFinite(y) || reach(feet.getX() + 0.5D, y, feet.getZ() + 0.5D, target) > REACH_SQUARED) { continue; }
					spots.add(feet);
				}
			}
		}
		spots.sort(java.util.Comparator.comparingDouble(spot -> spot.getSquaredDistance(mob.getPos())));
		for (BlockPos spot : spots) { if (mob.getBlockPos().equals(spot)) { return spot; } }
		if (spots.isEmpty()) { return null; }
		Path path = CrossedNaturalPathProbe.findFreshPathToAny(mob, Set.copyOf(spots), 0);
		return path == null || !path.reachesTarget() ? null : path.getTarget();
	}

	private static double reach(double x, double y, double z, BlockPos target) {
		double dx = target.getX() + 0.5D - x;
		double dy = target.getY() + 0.5D - y - 1.0D;
		double dz = target.getZ() + 0.5D - z;
		return dx * dx + dy * dy + dz * dz;
	}

	/** Checked again right before it breaks. */
	public static boolean mayBreak(Crossed mob, BlockPos pos) {
		Live live = of(mob);
		Errand errand = live == null ? null : live.errands.get(mob.getUuid());
		if (errand == null || !(mob.getWorld() instanceof ServerWorld world)) { return false; }
		return errand.breach() ? live.operation.mayOpen(mob.getUuid(), pos, world.getTime()) : live.operation.mayBreak(mob.getUuid(), pos, world.getTime());
	}

	/** The effort it takes, or NONE if it is not what they were sent for or beyond them. */
	public static BreakTier effort(Crossed mob, ServerWorld world, BlockPos pos, BlockState state) {
		Errand errand = current(mob);
		if (errand == null || !errand.target().equals(pos) || want(world, pos, mob) != errand.want()) { return BreakTier.NONE; }
		return CrossedBlockBreakHelper.isDoorLike(state) ? BreakTier.WEAK : CrossedBlockBreakHelper.allows(CrossedBlockBreakHelper.classify(world, pos, state), mob.getMaxBreakTier());
	}

	/** It is broken. Called once, by whoever broke it. */
	public static void wrecked(Crossed mob, BlockPos pos, BlockState state) {
		Live live = of(mob);
		Errand errand = live == null ? null : live.errands.remove(mob.getUuid());
		if (errand == null || !(mob.getWorld() instanceof ServerWorld world)) { return; }
		if (errand.breach()) {
			// Everybody looks again at what was out of reach until now.
			live.operation.release(mob.getUuid());
			live.operation.opened(pos, true);
			live.workedAt = world.getTime();
			live.nextScanAt = world.getTime();
			live.resting.clear();
			live.failures.clear();
			Damage.of(world).markDirty();
			return;
		}
		live.workedAt = world.getTime();
		live.operation.wrecked(mob.getUuid(), pos, errand.want());
		live.resting.put(mob.getUuid(), world.getTime() + 15L + mob.getRandom().nextInt(40));
		PopulationDirector population = PopulationDirector.get();
		if (errand.want() == Want.CROPS && population != null && state.getBlock() instanceof CropBlock crop && crop.isMature(state)) { population.plundered(mob, 0.5D, 0.0D); }
		Damage.of(world).markDirty();
	}

	/** Sets it alight instead. The torch is held to it for as long as breaking would have taken a moment. */
	public static boolean ignite(Crossed mob) {
		Live live = of(mob);
		Errand errand = live == null ? null : live.errands.get(mob.getUuid());
		if (errand == null || !errand.torch() || !(mob.getWorld() instanceof ServerWorld world)) { return false; }
		BlockPos at = live.operation.mayLight() ? kindling(world, errand.target()) : null;
		drop(live, mob.getUuid());
		live.resting.put(mob.getUuid(), world.getTime() + 100L);
		if (at == null || !CrossedWorldModificationPolicy.canModifyAt(world, at, mob)) { return false; }
		live.operation.recordFire();
		live.torched.add(at.toImmutable());
		live.workedAt = world.getTime();
		live.nextTorchAt = world.getTime() + TORCH_INTERVAL;
		world.setBlockState(at, ModBlocks.RAID_FIRE.getDefaultState());
		world.playSound(null, at, SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.HOSTILE, 1.0F, 0.8F + mob.getRandom().nextFloat() * 0.4F);
		Damage.of(world).markDirty();
		return true;
	}

	/** Nobody puts their hands into a fire, and what burns needs no breaking. */
	private static boolean burning(ServerWorld world, BlockPos pos) {
		for (Direction side : Direction.values()) { if (world.getBlockState(pos.offset(side)).isOf(ModBlocks.RAID_FIRE)) { return true; } }
		return false;
	}

	private static BlockPos kindling(ServerWorld world, BlockPos target) {
		for (Direction side : new Direction[] {Direction.UP, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
			BlockPos beside = target.offset(side);
			if (world.isChunkLoaded(new ChunkPos(beside).toLong()) && world.getBlockState(beside).isAir() && ModBlocks.RAID_FIRE.getDefaultState().canPlaceAt(world, beside)) { return beside; }
		}
		return null;
	}

	// ---------------------------------------------------------------- fire

	/** What a fire does next. Returns false if it goes out. */
	static boolean burn(ServerWorld world, BlockPos fire) {
		RaidOperation operation = null;
		for (Live live : LIVE.values()) {
			if (live.dimension.equals(world.getRegistryKey()) && live.operation.maxFires() > 0 && live.operation.inside(fire)) { operation = live.operation; }
		}
		if (operation == null || !world.getGameRules().getBoolean(GameRules.DO_FIRE_TICK) || !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
				|| world.hasRain(fire)) { return false; }
		List<BlockPos> fuel = new ArrayList<>();
		for (Direction side : Direction.values()) {
			BlockPos beside = fire.offset(side);
			if (operation.mayBurn(beside) && burns(world, beside)) { fuel.add(beside); }
		}
		if (fuel.isEmpty()) { return false; }
		if (world.getRandom().nextInt(3) != 0) { return true; }
		BlockPos eaten = fuel.get(world.getRandom().nextInt(fuel.size()));
		// Asked once more, because something may have been put next to it since.
		if (!CrossedWorldModificationPolicy.canBreak(world, eaten, null)) { return true; }
		world.breakBlock(eaten, false);
		operation.recordBurned(eaten);
		if (operation.maySpread(eaten) && world.getRandom().nextDouble() < settings().fireSpreadChance
				&& ModBlocks.RAID_FIRE.getDefaultState().canPlaceAt(world, eaten)) {
			operation.recordSpread();
			world.setBlockState(eaten, ModBlocks.RAID_FIRE.getDefaultState());
		}
		Damage.of(world).markDirty();
		return true;
	}

	static boolean burns(net.minecraft.world.BlockView world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		return FlammableBlockRegistry.getDefaultInstance().get(state.getBlock()).getBurnChance() > 0 && kind(state) != null;
	}

	// ---------------------------------------------------------------- what is worth wrecking

	/** Only what somebody built. Earth, stone, trees and anything holding things are not on the list. */
	static Want kind(BlockState state) {
		if (state.isAir() || state.hasBlockEntity()) { return null; }
		if (state.getBlock() instanceof DoorBlock) { return state.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? Want.DOOR : null; }
		if (state.isIn(BlockTags.TRAPDOORS)) { return Want.DOOR; }
		if (state.isIn(BlockTags.FENCES) || state.isIn(BlockTags.FENCE_GATES) || state.isIn(BlockTags.WALLS) || state.isOf(Blocks.IRON_BARS)) { return Want.BARRICADE; }
		if (CrossedBlockBreakHelper.isGlassLike(state)) { return Want.WINDOW; }
		if (state.isOf(Blocks.TORCH) || state.isOf(Blocks.WALL_TORCH) || state.isOf(Blocks.LANTERN) || state.isOf(Blocks.SOUL_TORCH) || state.isOf(Blocks.SOUL_WALL_TORCH)
				|| state.isOf(Blocks.SOUL_LANTERN) || state.isOf(Blocks.JACK_O_LANTERN)) { return Want.LIGHT; }
		if (state.isIn(BlockTags.CROPS)) { return Want.CROPS; }
		if (state.isOf(Blocks.CRAFTING_TABLE) || state.isOf(Blocks.BOOKSHELF) || state.isOf(Blocks.COMPOSTER) || state.isOf(Blocks.HAY_BLOCK) || state.isOf(Blocks.LOOM)
				|| state.isOf(Blocks.CARTOGRAPHY_TABLE) || state.isOf(Blocks.FLETCHING_TABLE) || state.isIn(BlockTags.WOOL) || state.isIn(BlockTags.WOOL_CARPETS)
				|| state.isOf(Blocks.SCAFFOLDING)) { return Want.FURNISHING; }
		return state.isIn(BlockTags.PLANKS) || state.isIn(BlockTags.WOODEN_STAIRS) || state.isIn(BlockTags.WOODEN_SLABS) ? Want.WALL : null;
	}

	private static Want want(ServerWorld world, BlockPos pos, Crossed mob) {
		if (!world.isChunkLoaded(new ChunkPos(pos).toLong())) { return null; }
		BlockState state = world.getBlockState(pos);
		Want want = kind(state);
		if (want == null || !CrossedWorldModificationPolicy.canBreak(world, pos, state, mob)) { return null; }
		return want == Want.DOOR && CrossedBlockBreakHelper.isDoorLike(state)
				|| CrossedBlockBreakHelper.allows(CrossedBlockBreakHelper.classify(world, pos, state), mob.getMaxBreakTier()) != BreakTier.NONE ? want : null;
	}

	private static RaidOperation.Site site(ServerWorld world, Crossed mob) {
		return new RaidOperation.Site() {
			@Override
			public Want want(BlockPos pos) { return world.isChunkLoaded(new ChunkPos(pos).toLong()) ? kind(world.getBlockState(pos)) : null; }

			@Override
			public boolean able(BlockPos pos) { return RaidDestruction.want(world, pos, mob) != null && !burning(world, pos); }
		};
	}

	// ---------------------------------------------------------------- looking around

	private static void tick(ServerWorld world) {
		if (LIVE.isEmpty()) { return; }
		long now = world.getTime();
		int budget = SCAN_PER_TICK;
		List<UUID> forgotten = null;
		for (Live live : LIVE.values()) {
			if (!live.dimension.equals(world.getRegistryKey())) { continue; }
			if (live.operation.closed()) {
				if (now - live.operation.closedAt > REMEMBERED_TICKS) { (forgotten == null ? forgotten = new ArrayList<>() : forgotten).add(live.operation.id()); }
				continue;
			}
			// A raid is ended by the raid; whoever attacks a village just stops coming.
			if (now - live.lastSeenAt > 1200L && !CrossedRaidManager.isRaidActive(live.operation.id())) {
				close(world, live.operation.id());
				continue;
			}
			if (Math.floorMod(now + live.operation.id().hashCode(), LOOK_INTERVAL) == 0L) { lookOut(world, live, now); }
			if (live.arrived && live.operation.wrecking() && now >= live.nextScanAt && budget > 0) { budget = scan(world, live, now, budget); }
		}
		if (forgotten != null) {
			for (UUID id : forgotten) {
				LIVE.remove(id);
				Damage.of(world).operations.remove(id);
			}
			Damage.of(world).markDirty();
		}
	}

	private static int scan(ServerWorld world, Live live, long now, int budget) {
		BlockPos low = live.operation.low();
		BlockPos high = live.operation.high();
		int width = high.getX() - low.getX() + 1;
		int depth = high.getZ() - low.getZ() + 1;
		long volume = (long) width * depth * (high.getY() - low.getY() + 1);
		BlockPos.Mutable pos = new BlockPos.Mutable();
		while (budget-- > 0) {
			if (live.cursor >= volume) {
				live.cursor = 0L;
				live.scanned = true;
				live.nextScanAt = now + RESCAN_TICKS;
				live.operation.reconsider();
				return budget;
			}
			long at = live.cursor++;
			pos.set(low.getX() + (int) (at % width), low.getY() + (int) (at / ((long) width * depth)), low.getZ() + (int) (at / width % depth));
			if (!world.isInBuildLimit(pos) || !live.operation.inside(pos)) { continue; }
			// Never loads anything.
			if (!world.isChunkLoaded(new ChunkPos(pos).toLong())) { continue; }
			Want want = kind(world.getBlockState(pos));
			if (want != null) { live.operation.found(pos.toImmutable(), want); }
		}
		return 0;
	}

	/** Kept so that neither a restart nor walking away and back buys a raid a second budget. */
	private static final class Damage extends PersistentState {
		private static final Type<Damage> TYPE = new Type<>(Damage::new, Damage::fromNbt, null);
		final Map<UUID, RaidOperation> operations = new HashMap<>();

		static Damage of(ServerWorld world) { return world.getPersistentStateManager().getOrCreate(TYPE, KEY); }

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
			NbtList list = new NbtList();
			for (RaidOperation operation : this.operations.values()) { list.add(operation.writeNbt()); }
			nbt.put("Operations", list);
			return nbt;
		}

		static Damage fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
			Damage damage = new Damage();
			NbtList list = nbt.getList("Operations", NbtElement.COMPOUND_TYPE);
			for (int i = 0; i < list.size(); i++) {
				RaidOperation operation = RaidOperation.fromNbt(list.getCompound(i));
				if (operation != null) { damage.operations.put(operation.id(), operation); }
			}
			return damage;
		}
	}
}
