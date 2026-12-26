package com.branrod.crossednomad.raid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.debug.CrossedDebugManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.pressure.PressureSettings;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

public final class CrossedRaidManager {
	private static final String STATE_KEY = "crossed_nomad_raids";
	private static final int RAID_UPDATE_INTERVAL_TICKS = 100;
	private static final int RAID_SEARCH_LIMIT_TICKS = 2400;
	private static final int RAID_TARGET_REACHED_DISTANCE_SQUARED = 18 * 18;
	private static final int RAID_PLAYER_KEEPALIVE_DISTANCE_SQUARED = 192 * 192;
	private static final int RAID_UNREACHABLE_TICKS = 2400;
	private static final int RAID_PLAYER_ABSENT_TICKS = 2400;
	private static final int RAID_SEARCH_WITHOUT_TARGET_TICKS = 1200;
	private static final int RAID_DEATH_GRACE_TICKS = 400;
	private static final int RAID_TERRAIN_CLAIM_WAIT_ALLOWANCE_TICKS = 400;
	private static final int RAID_TERRAIN_TRANSITION_ALLOWANCE_TICKS = 40;
	private static final int RAID_TERRAIN_BREAK_ACTION_ALLOWANCE_TICKS = 4200;
	private static final int RAID_TERRAIN_GRACE_ABSOLUTE_CAP_TICKS = 4800;
	private static final Map<UUID, CrossedRaid> ACTIVE_RAIDS = new HashMap<>();
	private static boolean registered;
	private static EndListener endListener = (world, raidId, reachedTarget, reason) -> { };

	private CrossedRaidManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Crossed crossed) {
				recordConfirmedRaiderDeath(crossed);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(CrossedRaidManager::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(CrossedRaidManager::loadActiveRaids);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	private static void recordConfirmedRaiderDeath(Crossed crossed) {
		UUID raidId = crossed.getActiveRaidId();
		CrossedRaid raid = raidId == null ? null : ACTIVE_RAIDS.get(raidId);
		if (raid == null || !raid.markMemberDead(crossed.getUuid())) {
			return;
		}

		if (crossed.getWorld() instanceof ServerWorld world) {
			RaidState state = getState(world.getServer());
			state.putActiveRaid(raid);
			state.markDirty();
		}
	}

	public static void clear() {
		ACTIVE_RAIDS.clear();
	}

	public static boolean isRaidActive(UUID raidId) {
		return raidId != null && ACTIVE_RAIDS.containsKey(raidId);
	}

	public static boolean isRaidAssignmentActive(UUID raidId, UUID memberUuid, RegistryKey<World> dimension) {
		CrossedRaid raid = raidId == null ? null : ACTIVE_RAIDS.get(raidId);
		return raid != null
				&& raid.getState() != CrossedRaidState.ENDING
				&& memberUuid != null
				&& raid.getMemberUuids().contains(memberUuid)
				&& dimension != null
				&& dimension.equals(raid.getTarget().dimension());
	}

	static boolean shouldRestoreActiveRaid(CrossedRaid raid) {
		return raid != null
				&& raid.getState() != CrossedRaidState.ENDING
				&& !raid.getMemberUuids().isEmpty();
	}

	/** Hears how a live raid ended; the population decides what that means for the people in it. */
	@FunctionalInterface
	public interface EndListener {
		void raidEnded(ServerWorld world, UUID raidId, boolean reachedTarget, String reason);
	}

	public static void setEndListener(EndListener listener) {
		endListener = listener;
	}

	/**
	 * Turns a raiding party that has physically come within reach of its target into a live raid. Nobody is spawned:
	 * the members already exist and walked here.
	 */
	public static CrossedRaid begin(ServerWorld world, UUID raidId, BlockPos target, CrossedRaidTarget.Source source,
			CrossedArchetype faction, List<? extends Crossed> members, Crossed leader, int plannedSize) {
		return begin(world, raidId, target, source, faction, members, leader, plannedSize, RaidOperation.Temper.AVERAGE);
	}

	/** @param temper how violent these are and how fond of fire */
	public static CrossedRaid begin(ServerWorld world, UUID raidId, BlockPos target, CrossedRaidTarget.Source source,
			CrossedArchetype faction, List<? extends Crossed> members, Crossed leader, int plannedSize, RaidOperation.Temper temper) {
		CrossedRaid existing = ACTIVE_RAIDS.get(raidId);
		if (existing != null) {
			return existing;
		}
		if (members.isEmpty() || leader == null) {
			return null;
		}
		long worldTime = world.getTime();
		CrossedRaid.Tier tier = plannedSize <= 6 ? CrossedRaid.Tier.SMALL : plannedSize <= 10 ? CrossedRaid.Tier.MEDIUM : CrossedRaid.Tier.LARGE;
		CrossedRaid raid = new CrossedRaid(raidId, new CrossedRaidTarget(world.getRegistryKey(), target, source), tier, faction,
				List.of(), leader.getUuid(), worldTime);
		ACTIVE_RAIDS.put(raidId, raid);
		if (!leader.isHuntLeader()) {
			leader.makeHuntLeader(world.getRandom(), faction == CrossedArchetype.NAMED_CREW);
		}
		for (Crossed member : members) {
			join(world, raidId, member, leader);
		}
		RaidDestruction.open(world, raidId, target, Math.max(members.size(), plannedSize), temper);
		// Not only at the raid's next round: whoever they see until then would be nobody's business.
		RaidDestruction.attend(world, raidId, members, false);
		transitionRaid(world, raid, CrossedRaidState.APPROACHING, worldTime);
		RaidState state = getState(world.getServer());
		state.putActiveRaid(raid);
		state.markDirty();
		CrossedDebugManager.announce(world, "Raid arriving: " + faction + " " + tier + " " + members.size() + "/" + plannedSize
				+ " -> " + target.toShortString() + " (" + source.getLabel() + ")");
		return raid;
	}

	/** Adds a raider that arrived later, or restores the assignment of one that was unloaded. */
	public static boolean join(ServerWorld world, UUID raidId, Crossed member, Crossed leader) {
		CrossedRaid raid = ACTIVE_RAIDS.get(raidId);
		if (raid == null || raid.getState() == CrossedRaidState.ENDING || !world.getRegistryKey().equals(raid.getTarget().dimension())) {
			return false;
		}
		raid.addMember(member.getUuid());
		if (!raidId.equals(member.getActiveRaidId())) {
			member.setActiveRaidId(raidId);
			if (member != leader && leader != null) {
				member.setHuntingPartyLeader(leader);
			}
			member.setHuntingPartyInvestigationTarget(raid.getTarget().center(), PressureSettings.getRaidInvestigationDurationTicks());
		}
		return true;
	}

	/** Ends a live raid whose outcome was already decided elsewhere. The listener is not told again. */
	public static void end(ServerWorld world, UUID raidId, String reason) {
		CrossedRaid raid = raidId == null ? null : ACTIVE_RAIDS.remove(raidId);
		if (raid == null) {
			return;
		}
		finishRaid(world, raid, reason, world.getTime());
		RaidState state = getState(world.getServer());
		state.removeActiveRaid(raidId);
		state.markDirty();
	}

	public static int stopNearestRaid(ServerPlayerEntity player) {
		Optional<CrossedRaid> raid = findNearestRaid(player, 256);

		if (raid.isEmpty()) {
			return 0;
		}

		ServerWorld world = player.getServerWorld();
		end(world, raid.get().getId(), "stopped by command");
		endListener.raidEnded(world, raid.get().getId(), raid.get().hasReachedTargetArea(), "stopped by command");
		return 1;
	}

	public static List<String> getNearestOverlayLines(ServerPlayerEntity player, int rangeBlocks) {
		Optional<CrossedRaid> nearest = findNearestRaid(player, rangeBlocks);

		if (nearest.isEmpty()) {
			return List.of("Raid: none in " + rangeBlocks);
		}

		CrossedRaid raid = nearest.get();
		BlockPos center = raid.getTarget().center();
		int distance = (int) Math.sqrt(center.getSquaredDistance(player.getBlockPos()));
		return List.of(
					"Raid: " + raid.getFactionLabel() + " " + raid.getTier() + " " + raid.getState() + " | alive " + raid.getLastAliveMemberCount() + "/" + raid.getInitialMemberCount() + " | d " + distance,
				"Raid target: " + center.toShortString() + " | " + raid.getTarget().source().getLabel());
	}

	public static List<String> getNearestDebugLines(ServerPlayerEntity player, int rangeBlocks) {
		Optional<CrossedRaid> nearest = findNearestRaid(player, rangeBlocks);
		List<String> lines = new ArrayList<>();
		lines.add("Crossed raid status");

		if (nearest.isEmpty()) {
			lines.add("No active raid within " + rangeBlocks + " blocks.");
			return lines;
		}

		CrossedRaid raid = nearest.get();
		BlockPos center = raid.getTarget().center();
		int distance = (int) Math.sqrt(center.getSquaredDistance(player.getBlockPos()));
		lines.add("Raid: " + shortUuid(raid.getId()) + " | State: " + raid.getState()
				+ " | Faction: " + raid.getFactionLabel() + " | Size: " + raid.getTier());
		lines.add("Target: " + center.toShortString() + " | Source: " + raid.getTarget().source().getLabel() + " | Distance: " + distance);
		lines.add("Raiders loaded: " + raid.getLastAliveMemberCount() + "/" + raid.getInitialMemberCount() + " | Leader: " + (raid.hasLeader() ? shortUuid(raid.getLeaderUuid()) : "none"));
		RaidOperation damage = RaidDestruction.operation(raid.getId());
		if (damage != null) {
			lines.add("Damage: " + damage.broken() + "/" + damage.maxBlocks() + " blocks (" + damage.breached() + " to get in) | Fires lit " + damage.lit() + "/" + damage.maxFires()
					+ ", spread " + damage.spread() + ", burned " + damage.burned() + "/" + damage.maxBurned());
		}
		lines.add("Age: " + formatTicks(player.getWorld().getTime() - raid.getStartedTick()));
		lines.add("Last end reason: " + raid.getEndReason());
		return lines;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTicks() % RAID_UPDATE_INTERVAL_TICKS == 0 && !ACTIVE_RAIDS.isEmpty()) {
			updateActiveRaids(server);
		}
	}

	private static void updateActiveRaids(MinecraftServer server) {
		RaidState state = getState(server);
		for (CrossedRaid raid : new ArrayList<>(ACTIVE_RAIDS.values())) {
			ServerWorld world = server.getWorld(raid.getTarget().dimension());

			if (world == null) {
				state.removeActiveRaid(raid.getId());
				ACTIVE_RAIDS.remove(raid.getId());
				continue;
			}

			Optional<String> endReason = updateRaid(world, raid);

			if (endReason.isPresent()) {
				end(world, raid.getId(), endReason.get());
				endListener.raidEnded(world, raid.getId(), raid.hasReachedTargetArea(), endReason.get());
			}
		}
		state.markDirty();
	}

	private static Optional<String> updateRaid(ServerWorld world, CrossedRaid raid) {
		long worldTime = world.getTime();
		List<Crossed> aliveMembers = getAliveMembers(world, raid);
		raid.setLastAliveMemberCount(aliveMembers.size());

		if (aliveMembers.isEmpty()) {
			if (hasNearbyPlayer(world, raid.getTarget().center())) {
				raid.markNearbyPlayer(worldTime);
			}

			if (worldTime - raid.getLastLoadedMemberTick() > 1200L) {
				return Optional.of("no loaded raiders");
			}

			return Optional.empty();
		}

		raid.markLoadedMember(worldTime);

		if (worldTime - raid.getStartedTick() > getRaidDurationLimitTicks(raid.getTier())) {
			return Optional.of("timer expired");
		}

		if (shouldEndForConfirmedDeaths(raid, worldTime)) {
			return Optional.of("most raiders dead");
		}

		boolean anyTarget = false;
		boolean reachedArea = false;
		boolean nearbyPlayer = hasNearbyPlayer(world, raid.getTarget().center());
		int brokenMembers = 0;
		int organizedMembers = 0;
		boolean anyRaidTerrainWork = false;
		double closestDistance = Double.MAX_VALUE;

		for (Crossed member : aliveMembers) {
			LivingEntity target = member.getTarget();

			if (target != null && target.isAlive() && !(target instanceof Crossed)) {
				anyTarget = true;
			}

			if (member.hasBrokenCohesion()) {
				brokenMembers++;
			}

			if (isOrganizedRaidMember(raid, member)) {
				organizedMembers++;
			}

			if (!member.hasBrokenCohesion()
					&& raid.getId().equals(member.getActiveRaidId())
					&& member.isTravelingToRaidGoal()
					&& member.isTerrainAccessActive()) {
				anyRaidTerrainWork = true;
			}

			double distance = member.squaredDistanceTo(
					raid.getTarget().center().getX() + 0.5D,
					raid.getTarget().center().getY(),
					raid.getTarget().center().getZ() + 0.5D);
			closestDistance = Math.min(closestDistance, distance);

			if (distance <= RAID_TARGET_REACHED_DISTANCE_SQUARED || member.hasReachedHuntingPartyInvestigation()) {
				reachedArea = true;
			}
		}

		raid.recordClosestDistance(closestDistance, worldTime);
		raid.observeTerrainAccess(anyRaidTerrainWork, worldTime, getRaidTerrainAccessGraceTicks());

		if (nearbyPlayer) {
			raid.markNearbyPlayer(worldTime);
		} else if (worldTime - raid.getLastNearbyPlayerTick() > RAID_PLAYER_ABSENT_TICKS) {
			return Optional.of("players left area");
		}

		if (reachedArea) {
			raid.markReachedTargetArea(worldTime);
		}
		RaidDestruction.attend(world, raid.getId(), aliveMembers, raid.hasReachedTargetArea());

		if (anyTarget) {
			raid.markTargetSeen(worldTime);
			transitionRaid(world, raid, CrossedRaidState.ATTACKING, worldTime);
		}

		if (raid.hasLeader()
				&& (brokenMembers >= Math.max(1, aliveMembers.size() / 2)
						|| (organizedMembers == 0 && worldTime - raid.getStartedTick() > RAID_DEATH_GRACE_TICKS))) {
			return Optional.of("cohesion collapsed");
		}

		if (!raid.hasReachedTargetArea()
				&& worldTime - raid.getLastProgressTick() > RAID_UNREACHABLE_TICKS
				&& !raid.hasTerrainAccessGrace(worldTime)) {
			CrewCohesionManager.reportSearchFailed(aliveMembers.get(0));
			return Optional.of("target unreachable");
		}

		if (raid.getState() == CrossedRaidState.CREATED) {
			transitionRaid(world, raid, CrossedRaidState.APPROACHING, worldTime);
		}

		if (raid.getState() == CrossedRaidState.APPROACHING && raid.hasReachedTargetArea()) {
			transitionRaid(world, raid, CrossedRaidState.ATTACKING, worldTime);
		}

		if (raid.getState() == CrossedRaidState.ATTACKING
				&& raid.hasReachedTargetArea()
				&& !anyTarget
				&& worldTime - raid.getLastTargetSeenTick() > RAID_SEARCH_WITHOUT_TARGET_TICKS) {
			transitionRaid(world, raid, CrossedRaidState.SEARCHING, worldTime);
		}

		if (raid.getState() == CrossedRaidState.SEARCHING && anyTarget) {
			transitionRaid(world, raid, CrossedRaidState.ATTACKING, worldTime);
		}

		// Whoever has wrecked nothing at all goes on looking for somebody as long as ever.
		if (raid.getState() == CrossedRaidState.SEARCHING && RaidDestruction.finished(world, raid.getId()) && RaidDestruction.operation(raid.getId()).broken() > 0) {
			return Optional.of("place wrecked");
		}
		if (RaidDestruction.defied(world, raid.getId())) {
			return Optional.of("defenders out of reach");
		}

		if (raid.getState() == CrossedRaidState.SEARCHING
				&& worldTime - raid.getStateStartedTick() > RAID_SEARCH_LIMIT_TICKS) {
			return Optional.of("nobody found");
		}

		refreshRaidObjectives(raid, aliveMembers);
		return Optional.empty();
	}

	static boolean shouldEndForConfirmedDeaths(CrossedRaid raid, long worldTime) {
		return raid != null
				&& worldTime - raid.getStartedTick() > RAID_DEATH_GRACE_TICKS
				&& raid.getConfirmedAliveMemberCount() <= Math.max(1, raid.getInitialMemberCount() / 3);
	}

	static boolean isOrganizedRaidMember(CrossedRaid raid, Crossed member) {
		if (raid == null || member == null || !member.isOrganizedForCohesion()) {
			return false;
		}

		UUID leaderUuid = member.getHuntingPartyLeaderUuid();
		return member.getCrewId() != null
				|| member.isHuntLeader()
				|| !raid.isMemberConfirmedDead(leaderUuid);
	}

	private static List<Crossed> getAliveMembers(ServerWorld world, CrossedRaid raid) {
		List<Crossed> members = new ArrayList<>();

		for (UUID uuid : raid.getMemberUuids()) {
			Entity entity = world.getEntity(uuid);

			if (entity instanceof Crossed crossed
					&& crossed.isAlive()
					&& raid.getId().equals(crossed.getActiveRaidId())
					&& world.getRegistryKey().equals(raid.getTarget().dimension())) {
				members.add(crossed);
			}
		}

		return members;
	}

	private static void refreshRaidObjectives(CrossedRaid raid, List<Crossed> aliveMembers) {
		long durationTicks = PressureSettings.getRaidInvestigationDurationTicks();

		for (Crossed member : aliveMembers) {
			if (member.hasBrokenCohesion()) {
				continue;
			}

			BlockPos currentTarget = member.getHuntingPartyInvestigationTarget();

			if (!member.hasActiveHuntingPartyInvestigation()
					|| currentTarget == null
					|| currentTarget.getSquaredDistance(raid.getTarget().center()) > 16 * 16) {
				member.setHuntingPartyInvestigationTarget(raid.getTarget().center(), durationTicks);
			}
		}
	}

	private static void finishRaid(ServerWorld world, CrossedRaid raid, String reason, long worldTime) {
		boolean wasEnding = raid.getState() == CrossedRaidState.ENDING;
		raid.end(reason, worldTime);
		RaidDestruction.close(world, raid.getId());

		if (!wasEnding) {
			CrossedDebugManager.announce(world, "Raid " + shortUuid(raid.getId()) + " -> ENDING (" + reason + ")");
		}

		CrossedDebugManager.announce(
				world,
				"Raid ended: "
						+ raid.getTier()
						+ " at "
						+ raid.getTarget().center().toShortString()
						+ " | "
						+ reason);

		for (Crossed member : getAliveMembers(world, raid)) {
			BlockPos currentTarget = member.getHuntingPartyInvestigationTarget();

			if (raid.getId().equals(member.getActiveRaidId())) {
				member.finishRaidAssignment();
			} else if (currentTarget != null && currentTarget.getSquaredDistance(raid.getTarget().center()) <= 16 * 16) {
				member.clearHuntingPartyInvestigation();
			}
		}
	}

	private static void transitionRaid(ServerWorld world, CrossedRaid raid, CrossedRaidState state, long worldTime) {
		CrossedRaidState previous = raid.getState();
		raid.transitionTo(state, worldTime);

		if (previous != state) {
			CrossedDebugManager.announce(world, "Raid " + shortUuid(raid.getId()) + " -> " + state);
		}
	}

	private static boolean hasNearbyPlayer(ServerWorld world, BlockPos center) {
		for (ServerPlayerEntity player : world.getPlayers()) {
			if (!player.isSpectator() && player.squaredDistanceTo(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D) <= RAID_PLAYER_KEEPALIVE_DISTANCE_SQUARED) {
				return true;
			}
		}

		return false;
	}

	private static Optional<CrossedRaid> findNearestRaid(ServerPlayerEntity player, int rangeBlocks) {
		double rangeSquared = rangeBlocks * rangeBlocks;
		BlockPos playerPos = player.getBlockPos();

		return ACTIVE_RAIDS.values().stream()
				.filter(raid -> player.getWorld().getRegistryKey().equals(raid.getTarget().dimension()))
				.filter(raid -> raid.getTarget().center().getSquaredDistance(playerPos) <= rangeSquared)
				.min(Comparator.comparingDouble(raid -> raid.getTarget().center().getSquaredDistance(playerPos)));
	}

	private static int getRaidDurationLimitTicks(CrossedRaid.Tier tier) {
		int max = PressureSettings.getRaidMaxDurationTicks();

		return switch (tier) {
			case SMALL -> Math.max(2400, max * 2 / 3);
			case MEDIUM -> Math.max(3600, max * 5 / 6);
			case LARGE -> max;
		};
	}

	static int getRaidTerrainAccessGraceTicks() {
		long maximumRecovery = Math.max(
				RAID_TERRAIN_CLAIM_WAIT_ALLOWANCE_TICKS,
				Math.max(
						PressureSettings.getTerrainBuildBudgetRecoveryTicks(),
						PressureSettings.getBreachRecoveryTicks()));
		long configuredGrace = Math.max(
				RAID_TERRAIN_BREAK_ACTION_ALLOWANCE_TICKS,
				maximumRecovery
				+ PressureSettings.getTerrainPlanTimeoutTicks()
				+ (long) PressureSettings.getTerrainReplanCooldownTicks() * 2L
				+ RAID_TERRAIN_TRANSITION_ALLOWANCE_TICKS);
		return (int) Math.max(
				RAID_UPDATE_INTERVAL_TICKS * 2L,
				Math.min(RAID_TERRAIN_GRACE_ABSOLUTE_CAP_TICKS, configuredGrace));
	}

	private static RaidState getState(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(RaidState.TYPE, STATE_KEY);
	}

	private static void loadActiveRaids(MinecraftServer server) {
		ACTIVE_RAIDS.clear();
		ACTIVE_RAIDS.putAll(getState(server).getActiveRaids());
	}

	private static String formatTicks(long ticks) {
		if (ticks <= 0L) {
			return "ready";
		}

		long seconds = (ticks + 19L) / 20L;
		return (seconds / 60L) + "m " + (seconds % 60L) + "s";
	}

	private static String shortUuid(UUID uuid) {
		if (uuid == null) {
			return "none";
		}

		String value = uuid.toString();
		return value.substring(0, Math.min(8, value.length()));
	}

	private static final class RaidState extends PersistentState {
		private static final Type<RaidState> TYPE = new Type<>(RaidState::new, RaidState::fromNbt, null);

		private final Map<UUID, CrossedRaid> activeRaids = new HashMap<>();

		private Map<UUID, CrossedRaid> getActiveRaids() {
			return new HashMap<>(this.activeRaids);
		}

		private void putActiveRaid(CrossedRaid raid) {
			this.activeRaids.put(raid.getId(), raid);
		}

		private void removeActiveRaid(UUID raidId) {
			this.activeRaids.remove(raidId);
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			NbtList activeRaidList = new NbtList();
			for (CrossedRaid raid : this.activeRaids.values()) {
				activeRaidList.add(raid.writeNbt());
			}
			nbt.put("ActiveRaids", activeRaidList);
			return nbt;
		}

		private static RaidState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
			RaidState state = new RaidState();
			NbtList activeRaidList = nbt.getList("ActiveRaids", NbtElement.COMPOUND_TYPE);
			for (int i = 0; i < activeRaidList.size(); i++) {
				CrossedRaid raid = CrossedRaid.fromNbt(activeRaidList.getCompound(i));
				if (shouldRestoreActiveRaid(raid)) {
					state.activeRaids.put(raid.getId(), raid);
				}
			}
			return state;
		}
	}
}
