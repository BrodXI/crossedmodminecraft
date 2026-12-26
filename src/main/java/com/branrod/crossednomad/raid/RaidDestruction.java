package com.branrod.crossednomad.raid;

import java.util.ArrayList;
import java.util.HashMap;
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
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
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

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	/** Something one raider is on their way to, or busy with. */
	public record Errand(UUID operation, BlockPos target, BlockPos stand, Want want, boolean torch, long since) {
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
		for (Live other : LIVE.values()) { if (other.members.containsKey(mob.getUuid())) { return other; } }
		return null;
	}

	/** Whether this one is part of an attack with a limit of its own. */
	public static boolean limited(Crossed mob) { return !LIVE.isEmpty() && of(mob) != null; }

	/**
	 * Whether they may still break their way through something here. Those not on a raid, or not at the place under attack yet,
	 * are bound by their usual rules only.
	 */
	public static boolean mayBreach(Crossed mob, BlockPos pos) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		return live == null || live.operation.closed() || !live.operation.inside(pos) || live.operation.mayBreach();
	}

	public static void breached(Crossed mob, BlockPos pos) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		if (live == null || live.operation.closed() || !live.operation.inside(pos) || !(mob.getWorld() instanceof ServerWorld world)) { return; }
		live.operation.recordBreach();
		Damage.of(world).markDirty();
	}

	// ---------------------------------------------------------------- errands

	public static Errand current(Crossed mob) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		return live == null ? null : live.errands.get(mob.getUuid());
	}

	private static boolean fit(Crossed mob, Live live, ServerWorld world) {
		return live.arrived && !live.operation.closed() && live.dimension.equals(world.getRegistryKey()) && mob.getTarget() == null && !mob.isWithdrawing()
				&& !mob.hasBrokenCohesion() && PressureSettings.isBlockBreakingEnabled() && PressureSettings.isRaidBlockDamageEnabled()
				&& settings().destructionEnabled && CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world);
	}

	/** What this one should be wrecking now, or null if they have better things to do. */
	public static Errand errand(Crossed mob) {
		Live live = LIVE.isEmpty() ? null : of(mob);
		if (live == null || !(mob.getWorld() instanceof ServerWorld world)) { return null; }
		UUID who = mob.getUuid();
		long now = world.getTime();
		Errand errand = live.errands.get(who);
		if (!fit(mob, live, world)) {
			drop(live, who);
			return null;
		}
		if (errand != null) {
			if (now - errand.since() > ERRAND_TICKS) {
				live.operation.giveUp(who, errand.target());
				live.errands.remove(who);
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
		BlockPos target = live.operation.pick(who, mob.getX(), mob.getY(), mob.getZ(), site(world, mob), now);
		if (target == null) {
			live.resting.put(who, now + 60L);
			return null;
		}
		live.searchedAt = now;
		BlockPos stand = stand(world, mob, target);
		if (stand == null) {
			live.operation.giveUp(who, target);
			live.resting.put(who, now + (10L << Math.min(4, live.failures.merge(who, 1, Integer::sum))));
			return null;
		}
		live.failures.remove(who);
		boolean torch = live.operation.mayLight() && burns(world, target) && world.getGameRules().getBoolean(GameRules.DO_FIRE_TICK) && !world.hasRain(target.up())
				&& kindling(world, target) != null && mob.getRandom().nextInt(4) == 0;
		errand = new Errand(live.operation.id(), target, stand, want(world, target, mob), torch, now);
		live.errands.put(who, errand);
		return errand;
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
		return live != null && mob.getWorld() instanceof ServerWorld world && live.operation.mayBreak(mob.getUuid(), pos, world.getTime());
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
		world.setBlockState(at, ModBlocks.RAID_FIRE.getDefaultState());
		world.playSound(null, at, SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.HOSTILE, 1.0F, 0.8F + mob.getRandom().nextFloat() * 0.4F);
		Damage.of(world).markDirty();
		return true;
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
			public boolean able(BlockPos pos) { return RaidDestruction.want(world, pos, mob) != null; }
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
