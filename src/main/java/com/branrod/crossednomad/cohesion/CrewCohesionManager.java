package com.branrod.crossednomad.cohesion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.debug.CrossedDebugManager;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class CrewCohesionManager {
	private static final int UPDATE_INTERVAL_TICKS = 100;
	private static final int STALE_GROUP_TICKS = 600;
	/** Leaderless confusion a Named crew always suffers before anyone takes over. */
	private static final int SUCCESSION_DELAY_TICKS = 120;
	private static final int LEADER_NEAR_DISTANCE_SQUARED = 18 * 18;
	private static final int FAR_FROM_LEADER_DISTANCE_SQUARED = 32 * 32;
	private static final int ISOLATED_DISTANCE_SQUARED = 48 * 48;
	private static final int CLUSTER_DISTANCE_SQUARED = 16 * 16;
	private static final int STUCK_THRESHOLD_TICKS = 300;
	private static final int LOST_TARGET_THRESHOLD_TICKS = 400;
	private static final double MIN_GROUP_MOVE_SQUARED = 2.25D;
	private static final double BAD_HEALTH_RATIO = 0.40D;
	private static final double LOW_AVERAGE_HEALTH_RATIO = 0.65D;
	private static final Map<GroupKey, CrewCohesionData> GROUPS = new HashMap<>();
	private static final Map<UUID, GroupKey> ENTITY_GROUPS = new HashMap<>();
	private static boolean registered;
	// TODO: Add rare low-cohesion shove/infighting only after it can avoid RevengeGoal loops.

	private CrewCohesionManager() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(CrewCohesionManager::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Crossed crossed) {
				onCrossedDeath(crossed);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	public static void clear() {
		GROUPS.clear();
		ENTITY_GROUPS.clear();
	}

	public static CohesionState getState(Crossed crossed) {
		CrewCohesionData data = getData(crossed);
		return effectiveState(data, crossed.getPersistedCohesionValue());
	}

	public static int getValue(Crossed crossed) {
		CrewCohesionData data = getData(crossed);
		return effectiveValue(data, crossed.getPersistedCohesionValue());
	}

	static CohesionState effectiveState(CrewCohesionData data, int persistedValue) {
		return data == null ? CohesionState.fromValue(persistedValue) : data.getState();
	}

	static int effectiveValue(CrewCohesionData data, int persistedValue) {
		return data == null
				? Math.max(CrewCohesionData.MIN_COHESION, Math.min(CrewCohesionData.MAX_COHESION, persistedValue))
				: data.getCohesionValue();
	}

	public static void reportPathFailure(Crossed crossed) {
		adjustFor(crossed, -2, "path failure");
		CrewCohesionData data = getData(crossed);

		if (data != null) {
			data.addStuckTicks(UPDATE_INTERVAL_TICKS / 2);
		}
	}

	public static void reportSearchFailed(Crossed crossed) {
		adjustFor(crossed, -4, "search failed");
		CrewCohesionData data = getData(crossed);

		if (data != null) {
			data.addLostTargetTicks(UPDATE_INTERVAL_TICKS);
		}
	}

	public static void reportObjectiveReached(Crossed crossed) {
		adjustFor(crossed, 5, "objective reached");
	}

	public static List<String> getNearestDebugLines(ServerPlayerEntity player, int rangeBlocks) {
		ServerWorld world = player.getServerWorld();
		RegistryKey<World> dimension = world.getRegistryKey();
		BlockPos pos = player.getBlockPos();
		double maxDistanceSquared = rangeBlocks * rangeBlocks;
		Optional<CrewCohesionData> nearest = GROUPS.values().stream()
				.filter(data -> data.getCenterPos() != null && dimension.equals(data.getDimension()))
				.filter(data -> data.getCenterPos().getSquaredDistance(pos) <= maxDistanceSquared)
				.min(Comparator.comparingDouble(data -> data.getCenterPos().getSquaredDistance(pos)));

		if (nearest.isEmpty()) {
			return List.of("No loaded organized Crossed group within " + rangeBlocks + " blocks.");
		}

		CrewCohesionData data = nearest.get();
		int distance = (int) Math.sqrt(data.getCenterPos().getSquaredDistance(pos));
		List<String> lines = new ArrayList<>();
		lines.add("Nearest Crossed cohesion group");
		lines.add("Group: " + shortUuid(data.getGroupId()) + " | State: " + data.getState() + " | Value: " + data.getCohesionValue() + "/100");
		lines.add("Leader: " + (data.isLeaderAlive() ? "alive" : "missing/dead") + " | Members loaded: " + data.getLoadedMemberCount() + " | Distance: " + distance);
		lines.add("Stuck: " + data.getStuckTicks() + "t | Lost target: " + data.getLostTargetTicks() + "t | Deaths: " + data.getMemberDeathCount());
		lines.add("Far: " + data.getFarFromLeaderCount() + " | Isolated: " + data.getIsolatedMemberCount() + " | Hurt: " + data.getBadlyHurtMemberCount());
		lines.add("Visible target: " + data.hasVisibleTarget() + " | Objective: " + data.hasActiveObjective() + " | Reached: " + data.hasObjectiveReached());
		lines.add("Last change: " + signed(data.getLastDelta()) + " (" + data.getLastReason() + ")");
		return lines;
	}

	public static List<String> getNearestOverlayLines(ServerPlayerEntity player, int rangeBlocks) {
		ServerWorld world = player.getServerWorld();
		RegistryKey<World> dimension = world.getRegistryKey();
		BlockPos pos = player.getBlockPos();
		double maxDistanceSquared = rangeBlocks * rangeBlocks;
		Optional<CrewCohesionData> nearest = GROUPS.values().stream()
				.filter(data -> data.getCenterPos() != null && dimension.equals(data.getDimension()))
				.filter(data -> data.getCenterPos().getSquaredDistance(pos) <= maxDistanceSquared)
				.min(Comparator.comparingDouble(data -> data.getCenterPos().getSquaredDistance(pos)));

		if (nearest.isEmpty()) {
			return List.of("Cohesion: no organized group in " + rangeBlocks);
		}

		CrewCohesionData data = nearest.get();
		int distance = (int) Math.sqrt(data.getCenterPos().getSquaredDistance(pos));
		return List.of(
				"Cohesion: " + data.getState() + " " + data.getCohesionValue() + "/100 | members " + data.getLoadedMemberCount() + " | d " + distance,
				"Cohesion last: " + signed(data.getLastDelta()) + " " + data.getLastReason());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTicks() % UPDATE_INTERVAL_TICKS != 0) {
			return;
		}

		long now = server.getOverworld().getTime();
		Map<GroupKey, List<Crossed>> grouped = collectGroups(server);
		Set<GroupKey> seenGroups = new HashSet<>(grouped.keySet());

		for (Map.Entry<GroupKey, List<Crossed>> entry : grouped.entrySet()) {
			updateGroup(entry.getKey(), entry.getValue(), now);
		}

		GROUPS.entrySet().removeIf(entry -> !seenGroups.contains(entry.getKey()) && now - entry.getValue().getLastSeenTick() > STALE_GROUP_TICKS);
		ENTITY_GROUPS.entrySet().removeIf(entry -> !GROUPS.containsKey(entry.getValue()));
	}

	private static Map<GroupKey, List<Crossed>> collectGroups(MinecraftServer server) {
		List<Crossed> organized = new ArrayList<>();

		for (ServerWorld world : server.getWorlds()) {
			for (Entity entity : world.iterateEntities()) {
				if (entity instanceof Crossed crossed && crossed.isAlive() && crossed.isOrganizedForCohesion()) {
					organized.add(crossed);
				}
			}
		}

		Map<GroupKey, List<Crossed>> grouped = new HashMap<>();
		ENTITY_GROUPS.clear();

		for (Crossed crossed : organized) {
			UUID groupId = resolveGroupId(crossed);

			if (groupId == null) {
				continue;
			}

			GroupKey key = new GroupKey(groupId, crossed.getWorld().getRegistryKey());
			grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(crossed);
			ENTITY_GROUPS.put(crossed.getUuid(), key);
		}

		return grouped;
	}

	private static void updateGroup(GroupKey key, List<Crossed> members, long now) {
		if (members.isEmpty()) {
			return;
		}

		Crossed first = members.get(0);
		CrewCohesionData data = GROUPS.get(key);
		if (data != null) {
			resolveSuccession(data, members, now);
		}
		UUID leaderUuid = resolveLeaderUuid(members);

		if (data == null) {
			data = new CrewCohesionData(key.groupId(), leaderUuid, key.dimension(), now);
			int restoredValue = members.stream()
					.mapToInt(Crossed::getPersistedCohesionValue)
					.min()
					.orElse(CrewCohesionData.MAX_COHESION);
			data.restoreValue(restoredValue);
			GROUPS.put(key, data);
		}
		data.setLeaderUuid(leaderUuid);
		data.setDimension(key.dimension());
		data.setLastSeenTick(now);
		data.setLoadedMemberCount(members.size());

		GroupMetrics metrics = calculateMetrics(data, members, leaderUuid);
		applyMetrics(data, metrics);

		for (Crossed member : members) {
			member.setPersistedCohesionValue(data.getCohesionValue());
		}

		if (data.getState().isBroken() && !data.isBrokenApplied()) {
			data.setBrokenApplied(true);

			for (Crossed member : members) {
				member.collapseOrganizedCohesion();
				ENTITY_GROUPS.remove(member.getUuid());
			}

			if (first.getWorld() instanceof ServerWorld world) {
				CrossedDebugManager.announce(
						world,
						"Cohesion broken: group "
								+ shortUuid(data.getGroupId())
								+ " | members "
								+ data.getLoadedMemberCount()
								+ " | "
								+ data.getLastReason());
			}

			data.adjust(-1, "group broken; organization cleared");
		}
	}

	private static void resolveSuccession(CrewCohesionData data, List<Crossed> members, long now) {
		UUID fallen = data.fallenCrewLeaderDue(now, SUCCESSION_DELAY_TICKS);
		if (fallen == null || data.getState().isBroken()) {
			return;
		}
		data.clearFallenCrewLeader();
		NamedCrewCrossedEntity successor = NamedCrewCrossedEntity.promoteSuccessor(fallen, members);
		if (successor != null && successor.getWorld() instanceof ServerWorld world) {
			CrossedDebugManager.announce(world, "Crew " + successor.getNamedCrewName() + ": "
					+ shortUuid(successor.getUuid()) + " takes command");
		}
	}

	private static GroupMetrics calculateMetrics(CrewCohesionData data, List<Crossed> members, UUID leaderUuid) {
		Crossed leader = findLeader(members, leaderUuid);
		boolean leaderAlive = leader != null && leader.isAlive();
		boolean visibleTarget = false;
		boolean hasTarget = false;
		boolean activeObjective = false;
		boolean objectiveReached = false;
		boolean pursuing = false;
		boolean badTerrain = false;
		boolean badWeather = false;
		int farFromLeader = 0;
		int isolated = 0;
		int closeToLeader = 0;
		int closeToCenter = 0;
		int badlyHurt = 0;
		double healthRatioSum = 0.0D;
		double x = 0.0D;
		double y = 0.0D;
		double z = 0.0D;
		BlockPos objectivePos = null;

		for (Crossed member : members) {
			x += member.getX();
			y += member.getY();
			z += member.getZ();
			healthRatioSum += member.getHealth() / member.getMaxHealth();

			if (member.getWorld().isRaining()) {
				badWeather = true;
			}

			if (!member.getWorld().getFluidState(member.getBlockPos()).isEmpty()) {
				badTerrain = true;
			}

			LivingEntity target = member.getTarget();

			if (target != null && target.isAlive()) {
				hasTarget = true;
				objectivePos = target.getBlockPos();

				if (member.getVisibilityCache().canSee(target)) {
					visibleTarget = true;
				}
			}

			BlockPos memberObjective = getObjectivePos(member);

			if (memberObjective != null) {
				activeObjective = true;
				objectivePos = memberObjective;
			}

			if (member.isTravelingToHuntingGoal() || member.hasActiveLastKnownTargetSearch() || member.hasActiveVillageWarningInvestigation()) {
				pursuing = true;
			}

			if (member.hasReachedHuntingPartyInvestigation()) {
				objectiveReached = true;
			}

			if (member.getHealth() / member.getMaxHealth() < BAD_HEALTH_RATIO) {
				badlyHurt++;
			}

			if (leaderAlive && member != leader) {
				double distance = member.squaredDistanceTo(leader);

				if (distance <= LEADER_NEAR_DISTANCE_SQUARED) {
					closeToLeader++;
				}

				if (distance > FAR_FROM_LEADER_DISTANCE_SQUARED) {
					farFromLeader++;
				}

				if (distance > ISOLATED_DISTANCE_SQUARED) {
					isolated++;
				}
			}
		}

		BlockPos center = new BlockPos(
				(int) Math.round(x / members.size()),
				(int) Math.round(y / members.size()),
				(int) Math.round(z / members.size()));
		BlockPos lastCenter = data.getLastCenterPos();
		boolean moved = lastCenter == null || center.getSquaredDistance(lastCenter) > MIN_GROUP_MOVE_SQUARED;
		boolean movedTowardObjective = false;

		if (objectivePos != null && lastCenter != null) {
			movedTowardObjective = center.getSquaredDistance(objectivePos) + 1.0D < lastCenter.getSquaredDistance(objectivePos);
		}

		for (Crossed member : members) {
			if (member.getBlockPos().getSquaredDistance(center) <= CLUSTER_DISTANCE_SQUARED) {
				closeToCenter++;
			}
		}

		data.setCenterPos(center);
		data.setLastObjectivePos(objectivePos);

		return new GroupMetrics(
				leaderAlive,
				visibleTarget,
				hasTarget,
				activeObjective,
				objectiveReached,
				pursuing || activeObjective || hasTarget,
				badWeather,
				badTerrain,
				farFromLeader,
				isolated,
				closeToLeader,
				closeToCenter,
				badlyHurt,
				healthRatioSum / members.size(),
				moved,
				movedTowardObjective,
				leader != null && (leader.isHuntLeader() || leader.isCrewLeader()));
	}

	private static void applyMetrics(CrewCohesionData data, GroupMetrics metrics) {
		data.setLeaderAlive(metrics.leaderAlive());
		data.setVisibleTarget(metrics.visibleTarget());
		data.setActiveObjective(metrics.activeObjective());
		data.setObjectiveReached(metrics.objectiveReached());
		data.setFarFromLeaderCount(metrics.farFromLeader());
		data.setIsolatedMemberCount(metrics.isolated());
		data.setBadlyHurtMemberCount(metrics.badlyHurt());

		int delta = 0;
		List<String> reasons = new ArrayList<>();

		if (!metrics.leaderAlive()) {
			if (!data.hasLeaderMissingPenaltyApplied()) {
				delta -= 32;
				reasons.add("leader missing");
				data.setLeaderMissingPenaltyApplied(true);
			} else {
				delta -= 4;
				reasons.add("leader still missing");
			}
		} else {
			data.setLeaderMissingPenaltyApplied(false);
			delta += 2;
			reasons.add("leader alive");

			if (metrics.closeToLeader() >= Math.max(1, (data.getLoadedMemberCount() - 1) / 2)) {
				delta += 3;
				reasons.add("leader nearby");
			}

			if (metrics.strongLeader()) {
				delta += 2;
				reasons.add("strong leader");
			}
		}

		if (metrics.farFromLeader() > 0) {
			delta -= Math.min(12, metrics.farFromLeader() * 3);
			reasons.add("members far");
		}

		if (metrics.isolated() > 0) {
			delta -= Math.min(12, metrics.isolated() * 4);
			reasons.add("members isolated");
		}

		if (metrics.closeToCenter() >= Math.max(1, data.getLoadedMemberCount() - 1)) {
			delta += 2;
			reasons.add("group clustered");
		}

		if (metrics.badlyHurt() > 0) {
			delta -= Math.min(12, metrics.badlyHurt() * 3);
			reasons.add("members hurt");
		}

		if (metrics.averageHealthRatio() < LOW_AVERAGE_HEALTH_RATIO) {
			delta -= 5;
			reasons.add("heavy damage");
		}

		if (metrics.visibleTarget()) {
			delta += 3;
			reasons.add("visible target");
		}

		if (metrics.activeObjective() && metrics.movedTowardObjective()) {
			delta += 3;
			reasons.add("moving toward objective");
		}

		if (metrics.objectiveReached()) {
			delta += 3;
			reasons.add("objective reached");
		}

		if (metrics.pursuing() && !metrics.visibleTarget() && !metrics.hasTarget()) {
			data.addLostTargetTicks(UPDATE_INTERVAL_TICKS);
		} else {
			data.reduceLostTargetTicks(UPDATE_INTERVAL_TICKS * 2);
		}

		if (data.getLostTargetTicks() > LOST_TARGET_THRESHOLD_TICKS) {
			delta -= 5;
			reasons.add("lost target");
		}

		if (metrics.pursuing() && !metrics.moved() && !metrics.visibleTarget()) {
			data.addStuckTicks(UPDATE_INTERVAL_TICKS);
		} else {
			data.reduceStuckTicks(UPDATE_INTERVAL_TICKS);
		}

		if (data.getStuckTicks() > STUCK_THRESHOLD_TICKS) {
			delta -= 7;
			reasons.add("stuck");
		}

		if (metrics.pursuing() && metrics.badWeather()) {
			delta -= 2;
			reasons.add("bad weather");
		}

		if (metrics.pursuing() && metrics.badTerrain()) {
			delta -= 2;
			reasons.add("bad terrain");
		}

		if (delta > 8) {
			delta = 8;
		}

		data.adjust(delta, reasons.isEmpty() ? "stable" : String.join(", ", reasons));
	}

	private static void onCrossedDeath(Crossed crossed) {
		RegistryKey<World> dimension = crossed.getWorld().getRegistryKey();
		GroupKey key = selectGroupKey(
				ENTITY_GROUPS.get(crossed.getUuid()),
				dimension,
				resolveGroupId(crossed));

		if (key == null) {
			return;
		}

		UUID groupId = key.groupId();
		UUID leaderUuid = getLeaderUuid(crossed);
		CrewCohesionData data = GROUPS.computeIfAbsent(
				key,
				ignored -> new CrewCohesionData(groupId, leaderUuid, dimension, crossed.getWorld().getTime()));
		data.incrementMemberDeathCount();

		boolean leaderDied = crossed.isCrewLeader() || crossed.isHuntLeader() || crossed.getUuid().equals(data.getLeaderUuid());

		if (leaderDied) {
			data.setLeaderMissingPenaltyApplied(true);
			if (crossed instanceof NamedCrewCrossedEntity && crossed.isCrewLeader()) {
				data.markCrewLeaderFallen(crossed.getUuid(), crossed.getWorld().getTime());
			}
			data.adjust(-55, "leader died");
		} else {
			data.adjust(-8, "member died");
		}
	}

	private static void adjustFor(Crossed crossed, int delta, String reason) {
		CrewCohesionData data = getData(crossed);

		if (data != null) {
			data.adjust(delta, reason);
		}
	}

	private static CrewCohesionData getData(Crossed crossed) {
		RegistryKey<World> dimension = crossed.getWorld().getRegistryKey();
		UUID currentGroupId = resolveGroupId(crossed);
		if (currentGroupId == null) {
			return null;
		}

		return GROUPS.get(new GroupKey(currentGroupId, dimension));
	}

		static GroupKey selectGroupKey(GroupKey indexedKey, RegistryKey<World> dimension, UUID fallbackGroupId) {
			if (indexedKey != null
					&& indexedKey.dimension().equals(dimension)
					&& (fallbackGroupId == null || indexedKey.groupId().equals(fallbackGroupId))) {
				return indexedKey;
			}

			return fallbackGroupId == null ? null : new GroupKey(fallbackGroupId, dimension);
		}

	private static UUID resolveGroupId(Crossed crossed) {
		Crossed huntingLeader = crossed.getHuntingPartyLeader();
		if (huntingLeader != null) {
			return huntingLeader.getCrewId() != null ? huntingLeader.getCrewId() : huntingLeader.getUuid();
		}

		if (crossed.getCrewId() != null) {
			return crossed.getCrewId();
		}

		if (crossed.isHuntLeader()) {
			return crossed.getUuid();
		}

		return null;
	}

	private static UUID resolveLeaderUuid(List<Crossed> members) {
		for (Crossed member : members) {
			UUID leaderUuid = getLeaderUuid(member);

			if (leaderUuid != null) {
				return leaderUuid;
			}
		}

		return members.isEmpty() ? null : members.get(0).getUuid();
	}

	private static UUID getLeaderUuid(Crossed crossed) {
		Crossed huntingLeader = crossed.getHuntingPartyLeader();
		if (huntingLeader != null) {
			return huntingLeader.getUuid();
		}

		if (crossed.isCrewLeader() || crossed.isHuntLeader()) {
			return crossed.getUuid();
		}

		if (crossed.getCrewLeaderUuid() != null) {
			return crossed.getCrewLeaderUuid();
		}

		return crossed.getHuntingPartyLeaderUuid();
	}

	private static Crossed findLeader(List<Crossed> members, UUID leaderUuid) {
		if (leaderUuid == null) {
			return null;
		}

		for (Crossed member : members) {
			if (leaderUuid.equals(member.getUuid())) {
				return member;
			}
		}

		return null;
	}

	private static BlockPos getObjectivePos(Crossed member) {
		LivingEntity target = member.getTarget();

		if (target != null && target.isAlive() && !(target instanceof PlayerEntity player && (player.isCreative() || player.isSpectator()))) {
			return target.getBlockPos();
		}

		if (member.hasActiveHuntingPartyInvestigation()) {
			return member.getHuntingPartyInvestigationTarget();
		}

		if (member.hasActiveLastKnownTargetSearch()) {
			return member.getLastKnownTargetPos();
		}

		if (member.hasActiveVillageWarningInvestigation()) {
			return member.getVillageWarningInvestigationTarget();
		}

		return null;
	}

	private static String shortUuid(UUID uuid) {
		if (uuid == null) {
			return "none";
		}

		String text = uuid.toString();
		return text.substring(0, Math.min(8, text.length()));
	}

	private static String signed(int value) {
		return value >= 0 ? "+" + value : Integer.toString(value);
	}

	/** Runtime identity. Persisted crew IDs remain dimension-agnostic; spatial cohesion does not. */
	static record GroupKey(UUID groupId, RegistryKey<World> dimension) {
	}

	private record GroupMetrics(
			boolean leaderAlive,
			boolean visibleTarget,
			boolean hasTarget,
			boolean activeObjective,
			boolean objectiveReached,
			boolean pursuing,
			boolean badWeather,
			boolean badTerrain,
			int farFromLeader,
			int isolated,
			int closeToLeader,
			int closeToCenter,
			int badlyHurt,
			double averageHealthRatio,
			boolean moved,
			boolean movedTowardObjective,
			boolean strongLeader) {
	}
}
