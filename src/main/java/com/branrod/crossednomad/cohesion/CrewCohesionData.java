package com.branrod.crossednomad.cohesion;

import java.util.UUID;

import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class CrewCohesionData {
	public static final int MAX_COHESION = 100;
	public static final int MIN_COHESION = 0;

	private final UUID groupId;
	private UUID leaderUuid;
	private RegistryKey<World> dimension;
	private BlockPos centerPos;
	private BlockPos lastCenterPos;
	private BlockPos lastObjectivePos;
	private int cohesionValue = MAX_COHESION;
	private CohesionState state = CohesionState.ORGANIZED;
	private int stuckTicks;
	private int lostTargetTicks;
	private int memberDeathCount;
	private int loadedMemberCount;
	private int isolatedMemberCount;
	private int farFromLeaderCount;
	private int badlyHurtMemberCount;
	private boolean leaderAlive;
	/** Named crew leader whose death was witnessed and not yet answered by a successor. */
	private UUID fallenCrewLeader;
	private long fallenCrewLeaderTick;
	private boolean visibleTarget;
	private boolean activeObjective;
	private boolean objectiveReached;
	private boolean leaderMissingPenaltyApplied;
	private boolean brokenApplied;
	private long lastSeenTick;
	private int lastDelta;
	private String lastReason = "created";

	CrewCohesionData(UUID groupId, UUID leaderUuid, RegistryKey<World> dimension, long now) {
		this.groupId = groupId;
		this.leaderUuid = leaderUuid;
		this.dimension = dimension;
		this.lastSeenTick = now;
	}

	public UUID getGroupId() {
		return this.groupId;
	}

	void markCrewLeaderFallen(UUID leader, long now) {
		this.fallenCrewLeader = leader;
		this.fallenCrewLeaderTick = now;
	}

	/** The fallen leader once the crew has had {@code delay} ticks without command, otherwise null. */
	UUID fallenCrewLeaderDue(long now, int delay) {
		return this.fallenCrewLeader != null && now - this.fallenCrewLeaderTick >= delay ? this.fallenCrewLeader : null;
	}

	void clearFallenCrewLeader() {
		this.fallenCrewLeader = null;
	}

	public UUID getLeaderUuid() {
		return this.leaderUuid;
	}

	void setLeaderUuid(UUID leaderUuid) {
		if (leaderUuid != null) {
			this.leaderUuid = leaderUuid;
		}
	}

	public RegistryKey<World> getDimension() {
		return this.dimension;
	}

	void setDimension(RegistryKey<World> dimension) {
		this.dimension = dimension;
	}

	public BlockPos getCenterPos() {
		return this.centerPos;
	}

	void setCenterPos(BlockPos centerPos) {
		this.lastCenterPos = this.centerPos;
		this.centerPos = centerPos == null ? null : centerPos.toImmutable();
	}

	BlockPos getLastCenterPos() {
		return this.lastCenterPos;
	}

	public BlockPos getLastObjectivePos() {
		return this.lastObjectivePos;
	}

	void setLastObjectivePos(BlockPos lastObjectivePos) {
		this.lastObjectivePos = lastObjectivePos == null ? null : lastObjectivePos.toImmutable();
	}

	public int getCohesionValue() {
		return this.cohesionValue;
	}

	public CohesionState getState() {
		return this.state;
	}

	void restoreValue(int value) {
		this.cohesionValue = clamp(value);
		this.state = CohesionState.fromValue(this.cohesionValue);
	}

	public int getStuckTicks() {
		return this.stuckTicks;
	}

	void addStuckTicks(int ticks) {
		this.stuckTicks = Math.min(2400, this.stuckTicks + Math.max(0, ticks));
	}

	void reduceStuckTicks(int ticks) {
		this.stuckTicks = Math.max(0, this.stuckTicks - Math.max(0, ticks));
	}

	public int getLostTargetTicks() {
		return this.lostTargetTicks;
	}

	void addLostTargetTicks(int ticks) {
		this.lostTargetTicks = Math.min(2400, this.lostTargetTicks + Math.max(0, ticks));
	}

	void reduceLostTargetTicks(int ticks) {
		this.lostTargetTicks = Math.max(0, this.lostTargetTicks - Math.max(0, ticks));
	}

	public int getMemberDeathCount() {
		return this.memberDeathCount;
	}

	void incrementMemberDeathCount() {
		this.memberDeathCount++;
	}

	public int getLoadedMemberCount() {
		return this.loadedMemberCount;
	}

	void setLoadedMemberCount(int loadedMemberCount) {
		this.loadedMemberCount = Math.max(0, loadedMemberCount);
	}

	public int getIsolatedMemberCount() {
		return this.isolatedMemberCount;
	}

	void setIsolatedMemberCount(int isolatedMemberCount) {
		this.isolatedMemberCount = Math.max(0, isolatedMemberCount);
	}

	public int getFarFromLeaderCount() {
		return this.farFromLeaderCount;
	}

	void setFarFromLeaderCount(int farFromLeaderCount) {
		this.farFromLeaderCount = Math.max(0, farFromLeaderCount);
	}

	public int getBadlyHurtMemberCount() {
		return this.badlyHurtMemberCount;
	}

	void setBadlyHurtMemberCount(int badlyHurtMemberCount) {
		this.badlyHurtMemberCount = Math.max(0, badlyHurtMemberCount);
	}

	public boolean isLeaderAlive() {
		return this.leaderAlive;
	}

	void setLeaderAlive(boolean leaderAlive) {
		this.leaderAlive = leaderAlive;
	}

	public boolean hasVisibleTarget() {
		return this.visibleTarget;
	}

	void setVisibleTarget(boolean visibleTarget) {
		this.visibleTarget = visibleTarget;
	}

	public boolean hasActiveObjective() {
		return this.activeObjective;
	}

	void setActiveObjective(boolean activeObjective) {
		this.activeObjective = activeObjective;
	}

	public boolean hasObjectiveReached() {
		return this.objectiveReached;
	}

	void setObjectiveReached(boolean objectiveReached) {
		this.objectiveReached = objectiveReached;
	}

	boolean hasLeaderMissingPenaltyApplied() {
		return this.leaderMissingPenaltyApplied;
	}

	void setLeaderMissingPenaltyApplied(boolean leaderMissingPenaltyApplied) {
		this.leaderMissingPenaltyApplied = leaderMissingPenaltyApplied;
	}

	public boolean isBrokenApplied() {
		return this.brokenApplied;
	}

	void setBrokenApplied(boolean brokenApplied) {
		this.brokenApplied = brokenApplied;
	}

	public long getLastSeenTick() {
		return this.lastSeenTick;
	}

	void setLastSeenTick(long lastSeenTick) {
		this.lastSeenTick = lastSeenTick;
	}

	public int getLastDelta() {
		return this.lastDelta;
	}

	public String getLastReason() {
		return this.lastReason;
	}

	void adjust(int delta, String reason) {
		this.lastDelta = delta;
		this.lastReason = reason == null || reason.isBlank() ? "stable" : reason;

		if (delta == 0) {
			return;
		}

		this.cohesionValue = clamp(this.cohesionValue + delta);
		this.state = CohesionState.fromValue(this.cohesionValue);
	}

	private static int clamp(int value) {
		return Math.max(MIN_COHESION, Math.min(MAX_COHESION, value));
	}
}
