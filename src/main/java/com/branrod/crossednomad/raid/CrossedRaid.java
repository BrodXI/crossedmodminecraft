package com.branrod.crossednomad.raid;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.CrossedArchetype;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class CrossedRaid {
	public enum Tier {
		SMALL,
		MEDIUM,
		LARGE
	}

	private final UUID id;
	private final CrossedRaidTarget target;
	private final Tier tier;
	private final CrossedArchetype faction;
	private final List<UUID> memberUuids;
	private final UUID leaderUuid;
	private final long startedTick;
	private int initialMemberCount;
	private final Set<UUID> confirmedDeadMemberUuids = new HashSet<>();
	private CrossedRaidState state = CrossedRaidState.CREATED;
	private long stateStartedTick;
	private long lastProgressTick;
	private long lastTargetSeenTick;
	private long lastNearbyPlayerTick;
	private long lastLoadedMemberTick;
	private long terrainAccessGraceProgressTick = Long.MIN_VALUE;
	private long terrainAccessGraceUntil = -1L;
	private double bestDistanceSquared = Double.MAX_VALUE;
	private boolean reachedTargetArea;
	private int lastAliveMemberCount;
	private String endReason = "active";

	public CrossedRaid(UUID id, CrossedRaidTarget target, Tier tier, List<UUID> memberUuids, UUID leaderUuid, long startedTick) {
		this(id, target, tier, null, memberUuids, leaderUuid, startedTick);
	}

	public CrossedRaid(UUID id, CrossedRaidTarget target, Tier tier, CrossedArchetype faction,
			List<UUID> memberUuids, UUID leaderUuid, long startedTick) {
		this.id = id;
		this.target = target;
		this.tier = tier;
		this.faction = faction;
		this.memberUuids = new ArrayList<>(memberUuids);
		this.leaderUuid = leaderUuid;
		this.startedTick = startedTick;
		this.initialMemberCount = memberUuids.size();
		this.stateStartedTick = startedTick;
		this.lastProgressTick = startedTick;
		this.lastTargetSeenTick = startedTick;
		this.lastNearbyPlayerTick = startedTick;
		this.lastLoadedMemberTick = startedTick;
		this.lastAliveMemberCount = memberUuids.size();
	}

	public UUID getId() {
		return this.id;
	}

	public CrossedRaidTarget getTarget() {
		return this.target;
	}

	public Tier getTier() {
		return this.tier;
	}

	/** Null marks a pre-upgrade raid which may contain multiple archetypes. */
	public CrossedArchetype getFaction() {
		return this.faction;
	}

	public String getFactionLabel() {
		return this.faction == null ? "LEGACY_MIXED" : this.faction.name();
	}

	public CrossedRaidState getState() {
		return this.state;
	}

	public long getStartedTick() {
		return this.startedTick;
	}

	public long getStateStartedTick() {
		return this.stateStartedTick;
	}

	public long getLastProgressTick() {
		return this.lastProgressTick;
	}

	public long getLastTargetSeenTick() {
		return this.lastTargetSeenTick;
	}

	public long getLastNearbyPlayerTick() {
		return this.lastNearbyPlayerTick;
	}

	public long getLastLoadedMemberTick() {
		return this.lastLoadedMemberTick;
	}

	public List<UUID> getMemberUuids() {
		return this.memberUuids;
	}

	/** A raider that caught up with the others. Idempotent. */
	void addMember(UUID memberUuid) {
		if (!this.memberUuids.contains(memberUuid)) {
			this.memberUuids.add(memberUuid);
			this.initialMemberCount++;
		}
	}

	public UUID getLeaderUuid() {
		return this.leaderUuid;
	}

	public int getInitialMemberCount() {
		return this.initialMemberCount;
	}

	public int getLastAliveMemberCount() {
		return this.lastAliveMemberCount;
	}

	/**
	 * Returns the number of members not confirmed dead. Unloaded entities are not
	 * deaths: counting only {@code ServerWorld#getEntity(UUID)} results caused
	 * traveling raids to end as their rear members crossed the simulation boundary.
	 */
	public int getConfirmedAliveMemberCount() {
		return Math.max(0, this.initialMemberCount - this.confirmedDeadMemberUuids.size());
	}

	public boolean markMemberDead(UUID memberUuid) {
		return memberUuid != null
				&& this.memberUuids.contains(memberUuid)
				&& this.confirmedDeadMemberUuids.add(memberUuid);
	}

	public boolean isMemberConfirmedDead(UUID memberUuid) {
		return memberUuid != null && this.confirmedDeadMemberUuids.contains(memberUuid);
	}

	public String getEndReason() {
		return this.endReason;
	}

	public boolean hasLeader() {
		return this.leaderUuid != null;
	}

	public boolean hasReachedTargetArea() {
		return this.reachedTargetArea;
	}

	public void setLastAliveMemberCount(int lastAliveMemberCount) {
		this.lastAliveMemberCount = lastAliveMemberCount;
	}

	public void transitionTo(CrossedRaidState state, long worldTime) {
		if (this.state == state) {
			return;
		}

		this.state = state;
		this.stateStartedTick = worldTime;
	}

	public void markReachedTargetArea(long worldTime) {
		this.reachedTargetArea = true;
		markProgress(worldTime);
	}

	public void markTargetSeen(long worldTime) {
		this.lastTargetSeenTick = worldTime;
	}

	public void markNearbyPlayer(long worldTime) {
		this.lastNearbyPlayerTick = worldTime;
	}

	public void markLoadedMember(long worldTime) {
		this.lastLoadedMemberTick = worldTime;
	}

	public void recordClosestDistance(double distanceSquared, long worldTime) {
		if (distanceSquared + 16.0D < this.bestDistanceSquared) {
			this.bestDistanceSquared = distanceSquared;
			markProgress(worldTime);
		}
	}

	/**
	 * Opens one finite terrain-work grace period for the current real movement
	 * progress epoch. Recreated plans, repeated claim contention, and an entity
	 * remaining in an active terrain state cannot push the same grace period
	 * forward forever. A new period is available only after
	 * {@link #recordClosestDistance(double, long)} records meaningful approach
	 * progress.
	 */
	void observeTerrainAccess(boolean activeTerrainWork, long worldTime, long maximumGraceTicks) {
		if (!activeTerrainWork
				|| maximumGraceTicks <= 0L
				|| this.terrainAccessGraceProgressTick == this.lastProgressTick) {
			return;
		}

		this.terrainAccessGraceProgressTick = this.lastProgressTick;
		this.terrainAccessGraceUntil = saturatedAdd(worldTime, maximumGraceTicks);
	}

	boolean hasTerrainAccessGrace(long worldTime) {
		return this.terrainAccessGraceUntil >= 0L && worldTime <= this.terrainAccessGraceUntil;
	}

	long getTerrainAccessGraceUntil() {
		return this.terrainAccessGraceUntil;
	}

	public void end(String reason, long worldTime) {
		this.endReason = reason;
		transitionTo(CrossedRaidState.ENDING, worldTime);
	}

	public NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Id", this.id);
		nbt.putString("Dimension", this.target.dimension().getValue().toString());
		nbt.putInt("TargetX", this.target.center().getX());
		nbt.putInt("TargetY", this.target.center().getY());
		nbt.putInt("TargetZ", this.target.center().getZ());
		nbt.putString("Source", this.target.source().name());
		nbt.putString("Tier", this.tier.name());
		if (this.faction != null) {
			nbt.putString("Faction", this.faction.name());
		}
		nbt.putString("State", this.state.name());
		nbt.putLong("StartedTick", this.startedTick);
		nbt.putLong("StateStartedTick", this.stateStartedTick);
		nbt.putLong("LastProgressTick", this.lastProgressTick);
		nbt.putLong("LastTargetSeenTick", this.lastTargetSeenTick);
		nbt.putLong("LastNearbyPlayerTick", this.lastNearbyPlayerTick);
		nbt.putLong("LastLoadedMemberTick", this.lastLoadedMemberTick);
		nbt.putLong("TerrainAccessGraceProgressTick", this.terrainAccessGraceProgressTick);
		nbt.putLong("TerrainAccessGraceUntil", this.terrainAccessGraceUntil);
		nbt.putDouble("BestDistanceSquared", this.bestDistanceSquared);
		nbt.putBoolean("ReachedTargetArea", this.reachedTargetArea);
		nbt.putInt("LastAliveMemberCount", this.lastAliveMemberCount);
		nbt.putString("EndReason", this.endReason);

		if (this.leaderUuid != null) {
			nbt.putUuid("Leader", this.leaderUuid);
		}

		NbtList members = new NbtList();
		for (UUID memberUuid : this.memberUuids) {
			NbtCompound member = new NbtCompound();
			member.putUuid("Uuid", memberUuid);
			members.add(member);
		}
		nbt.put("Members", members);

		NbtList deadMembers = new NbtList();
		for (UUID memberUuid : this.confirmedDeadMemberUuids) {
			NbtCompound member = new NbtCompound();
			member.putUuid("Uuid", memberUuid);
			deadMembers.add(member);
		}
		nbt.put("ConfirmedDeadMembers", deadMembers);
		return nbt;
	}

	public static CrossedRaid fromNbt(NbtCompound nbt) {
		if (!nbt.containsUuid("Id") || !nbt.contains("Dimension") || !nbt.contains("Tier")) {
			return null;
		}

		try {
			RegistryKey<World> dimension = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(nbt.getString("Dimension")));
			BlockPos center = new BlockPos(nbt.getInt("TargetX"), nbt.getInt("TargetY"), nbt.getInt("TargetZ"));
			CrossedRaidTarget.Source source = readEnum(CrossedRaidTarget.Source.class, nbt.getString("Source"), CrossedRaidTarget.Source.BASE);
			CrossedRaidTarget target = new CrossedRaidTarget(dimension, center, source);
			Tier tier = readEnum(Tier.class, nbt.getString("Tier"), Tier.SMALL);
			CrossedArchetype faction = nbt.contains("Faction")
					? readEnum(CrossedArchetype.class, nbt.getString("Faction"), null) : null;
			NbtList memberList = nbt.getList("Members", NbtElement.COMPOUND_TYPE);
			List<UUID> memberUuids = new ArrayList<>();

			for (int i = 0; i < memberList.size(); i++) {
				NbtCompound member = memberList.getCompound(i);
				if (member.containsUuid("Uuid")) {
					memberUuids.add(member.getUuid("Uuid"));
				}
			}

			CrossedRaid raid = new CrossedRaid(
					nbt.getUuid("Id"),
					target,
					tier,
					faction,
					memberUuids,
					nbt.containsUuid("Leader") ? nbt.getUuid("Leader") : null,
					nbt.getLong("StartedTick"));
			raid.state = readEnum(CrossedRaidState.class, nbt.getString("State"), CrossedRaidState.APPROACHING);
			// Older raid saves predate some lifecycle clocks. NBT returns zero for a
			// missing long, which makes a restored raid in an established world look
			// immediately abandoned and unreachable. The constructor's start epoch is
			// the conservative backward-compatible default for every missing clock.
			raid.stateStartedTick = readLifecycleTick(nbt, "StateStartedTick", raid.startedTick);
			raid.lastProgressTick = readLifecycleTick(nbt, "LastProgressTick", raid.startedTick);
			raid.lastTargetSeenTick = readLifecycleTick(nbt, "LastTargetSeenTick", raid.startedTick);
			raid.lastNearbyPlayerTick = readLifecycleTick(nbt, "LastNearbyPlayerTick", raid.startedTick);
			raid.lastLoadedMemberTick = nbt.contains("LastLoadedMemberTick") ? nbt.getLong("LastLoadedMemberTick") : raid.startedTick;
			raid.terrainAccessGraceProgressTick = nbt.contains("TerrainAccessGraceProgressTick")
					? nbt.getLong("TerrainAccessGraceProgressTick")
					: Long.MIN_VALUE;
			raid.terrainAccessGraceUntil = nbt.contains("TerrainAccessGraceUntil")
					? nbt.getLong("TerrainAccessGraceUntil")
					: -1L;
			raid.bestDistanceSquared = nbt.contains("BestDistanceSquared") ? nbt.getDouble("BestDistanceSquared") : Double.MAX_VALUE;
			raid.reachedTargetArea = nbt.getBoolean("ReachedTargetArea");
			raid.lastAliveMemberCount = nbt.contains("LastAliveMemberCount")
					? Math.max(0, Math.min(raid.initialMemberCount, nbt.getInt("LastAliveMemberCount")))
					: raid.initialMemberCount;
			NbtList deadMemberList = nbt.getList("ConfirmedDeadMembers", NbtElement.COMPOUND_TYPE);
			for (int i = 0; i < deadMemberList.size(); i++) {
				NbtCompound member = deadMemberList.getCompound(i);
				if (member.containsUuid("Uuid")) {
					raid.markMemberDead(member.getUuid("Uuid"));
				}
			}
			raid.endReason = nbt.contains("EndReason") ? nbt.getString("EndReason") : "active";
			return raid;
		} catch (RuntimeException exception) {
			return null;
		}
	}

	private static long readLifecycleTick(NbtCompound nbt, String key, long fallback) {
		return nbt.contains(key) ? nbt.getLong(key) : fallback;
	}

	private static <E extends Enum<E>> E readEnum(Class<E> type, String value, E fallback) {
		try {
			return value == null || value.isBlank() ? fallback : Enum.valueOf(type, value);
		} catch (IllegalArgumentException exception) {
			return fallback;
		}
	}

	private void markProgress(long worldTime) {
		this.lastProgressTick = worldTime;
	}

	private static long saturatedAdd(long value, long amount) {
		return value > Long.MAX_VALUE - amount ? Long.MAX_VALUE : value + amount;
	}
}
