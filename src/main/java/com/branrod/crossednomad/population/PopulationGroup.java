package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.settlement.Settlement;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;

/** A persistent band of Crossed with one position, one leader and one objective. */
public final class PopulationGroup {
	private final UUID id;
	private final List<PopulationMember> members = new ArrayList<>();
	double x;
	double z;
	UUID leader;
	boolean crew;
	GroupObjective objective = GroupObjective.REST;
	double targetX;
	double targetZ;
	long objectiveUntil;
	/** The discovery the current objective is about, or null. */
	UUID subjectDiscovery;
	UUID homeVillage;
	double territoryX;
	double territoryZ;
	/** For a scouting detail: the group that sent it. */
	UUID parent;
	UUID raidId;
	long recoveringUntil;
	long nextSocialAt;
	long nextIntelAt;
	long lastUpdate;
	long arrivedAt = -1L;
	int recruitAttempts;
	/** Size when an unwatched village fight began, to judge when it has gone badly. */
	int invadersAtStart;
	long lastEncounterAt = -24000L;
	int scoutAttempts;
	/** The attack this group is announcing, or null. */
	PopulationWarning warning;
	/** For those sent to mark a base: how far the threat has come. */
	int markStage;
	/** Out from the camp of {@link #parent} for a while, and expected back. */
	boolean foraging;
	/** The base this group keeps an eye on without meaning to attack it, or null. */
	PopulationWatch watch;
	/** A discovery this group has already thought about, so that the question is asked once. */
	UUID weighed;
	/** For a scout who has been to a watched base: null until then, and whether somebody lives there. */
	Boolean foundOccupied;
	/** What they carry with them. Negative: from before anybody kept count. */
	double food = -1.0D;
	double supplies;
	/** Days they had been living around here already when this land was first seen, until they have a camp to show for it. */
	double settled;
	/** Days they have gone without, 0 while they eat. */
	double hunger;
	/** For a party: patches of land already picked clean on this outing, and how often it has moved on. */
	Long barren;
	int stops;
	/** The Named crew all of them ride with, wherever each part of it happens to be. See {@link NamedCrew}. */
	UUID crewId;
	/** For those who live on the road: which way they have been going, as an angle. Not a number until they have set out once. */
	double heading = Double.NaN;
	/** When they last thought about where to go next. */
	long wanderedAt;
	/** Patches of land they have been to lately, the latest last. */
	private final java.util.ArrayDeque<Long> trail = new java.util.ArrayDeque<>();
	private static final int TRAIL = 8;

	public PopulationGroup(UUID id, double x, double z, long now) {
		this.id = id;
		this.x = x;
		this.z = z;
		this.territoryX = x;
		this.territoryZ = z;
		this.targetX = x;
		this.targetZ = z;
		this.lastUpdate = now;
	}

	public UUID id() { return this.id; }
	public List<PopulationMember> members() { return this.members; }
	public int size() { return this.members.size(); }
	public double x() { return this.x; }
	public double z() { return this.z; }
	public UUID leaderId() { return this.leader; }
	/** A named organized crew with its own territory. */
	public boolean crew() { return this.crew; }
	public GroupObjective objective() { return this.objective; }
	public double targetX() { return this.targetX; }
	public double targetZ() { return this.targetZ; }
	public UUID homeVillage() { return this.homeVillage; }
	public UUID raidId() { return this.raidId; }
	public long recoveringUntil() { return this.recoveringUntil; }
	public PopulationWarning warning() { return this.warning; }
	public PopulationWatch watch() { return this.watch; }
	public int markStage() { return this.markStage; }
	public UUID parent() { return this.parent; }
	public boolean foraging() { return this.foraging; }
	public double food() { return Math.max(0.0D, this.food); }
	public double supplies() { return this.supplies; }
	public double hunger() { return this.hunger; }
	public UUID crewId() { return this.crewId; }
	public UUID subjectDiscovery() { return this.subjectDiscovery; }

	public PopulationMember leader() {
		PopulationMember best = null;
		for (PopulationMember member : this.members) {
			if (member.id().equals(this.leader)) { return member; }
			if (best == null || member.tier().ordinal() > best.tier().ordinal()
					|| member.tier() == best.tier() && member.intelligence() > best.intelligence()) {
				best = member;
			}
		}
		this.leader = best == null ? null : best.id();
		return best;
	}

	public PopulationMember member(UUID memberId) {
		for (PopulationMember member : this.members) {
			if (member.id().equals(memberId)) { return member; }
		}
		return null;
	}

	public int physicalCount() {
		int count = 0;
		for (PopulationMember member : this.members) {
			if (member.physical()) { count++; }
		}
		return count;
	}

	public boolean physical() {
		for (PopulationMember member : this.members) {
			if (member.physical()) { return true; }
		}
		return false;
	}

	public double strength() {
		double strength = 0.0D;
		for (PopulationMember member : this.members) { strength += member.strength(); }
		return strength;
	}

	/** Led by somebody who can plan. */
	public boolean intelligent() {
		PopulationMember leader = leader();
		return leader != null && MemoryRules.canCommunicate(leader.tier());
	}

	/** How they live once they stay somewhere. */
	public Settlement settlement() { return Settlement.of(highestTier(), this.crew); }

	public CrossedArchetype highestTier() {
		PopulationMember leader = leader();
		return leader == null ? CrossedArchetype.SCATTERED : leader.tier();
	}

	/** Only known once that leader has had a body. */
	boolean ledByBrute() {
		PopulationMember leader = leader();
		return leader != null && leader.saved() != null && leader.saved().getBoolean("Brute");
	}

	/** Whose marks these are. Only a named crew has a name to sign with, everybody has habits. */
	UUID signature() { return this.crewId != null && this.parent == null ? this.crewId : this.id; }

	/** A stable temperament in 0..1, so different leaders really do decide differently. */
	double aggression() {
		UUID key = this.leader == null ? this.id : this.leader;
		return Math.floorMod(key.getLeastSignificantBits() ^ key.getMostSignificantBits() >>> 17, 1000L) / 1000.0D;
	}

	/** This patch of land holds nothing new for a while. */
	void beenTo(long patch) {
		this.trail.remove(patch);
		this.trail.addLast(patch);
		while (this.trail.size() > TRAIL) { this.trail.removeFirst(); }
	}

	boolean knows(long patch) { return this.trail.contains(patch); }

	double distanceSquared(double px, double pz) {
		double dx = this.x - px;
		double dz = this.z - pz;
		return dx * dx + dz * dz;
	}

	void assign(GroupObjective next, double targetX, double targetZ, long until) {
		this.objective = next;
		this.targetX = targetX;
		this.targetZ = targetZ;
		this.objectiveUntil = until;
		this.arrivedAt = -1L;
		this.subjectDiscovery = null;
	}

	/** Same-tier squads of eight, so a horde moves as several bands instead of one column behind one leader. */
	void assignSquad(PopulationMember newcomer) {
		int[] counts = new int[16];
		for (PopulationMember member : this.members) {
			if (member != newcomer && member.tier() == newcomer.tier() && member.squad() < counts.length) {
				counts[member.squad()]++;
			}
		}
		int squad = 0;
		while (squad < counts.length - 1 && counts[squad] >= 8) { squad++; }
		newcomer.setSquad(squad);
	}

	/** Stable crew identity of a squad; the Named squad shares the crew's own id and therefore its name. */
	public UUID squadId(CrossedArchetype tier, int squad) {
		if (tier == highestTier() && squad == 0) { return signature(); }
		long salt = (tier.ordinal() + 1L) * 0x9E3779B97F4A7C15L + squad * 0xC2B2AE3D27D4EB4FL;
		return new UUID(this.id.getMostSignificantBits() ^ salt, this.id.getLeastSignificantBits() ^ Long.rotateLeft(salt, 31));
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Id", this.id);
		nbt.putDouble("X", this.x);
		nbt.putDouble("Z", this.z);
		putUuid(nbt, "Leader", this.leader);
		nbt.putBoolean("Crew", this.crew);
		nbt.putByte("Objective", (byte) this.objective.ordinal());
		nbt.putDouble("TargetX", this.targetX);
		nbt.putDouble("TargetZ", this.targetZ);
		nbt.putLong("Until", this.objectiveUntil);
		putUuid(nbt, "Discovery", this.subjectDiscovery);
		putUuid(nbt, "Home", this.homeVillage);
		nbt.putDouble("TerritoryX", this.territoryX);
		nbt.putDouble("TerritoryZ", this.territoryZ);
		putUuid(nbt, "Parent", this.parent);
		putUuid(nbt, "Raid", this.raidId);
		nbt.putLong("Recovering", this.recoveringUntil);
		nbt.putLong("NextSocial", this.nextSocialAt);
		nbt.putLong("NextIntel", this.nextIntelAt);
		nbt.putLong("LastUpdate", this.lastUpdate);
		nbt.putLong("ArrivedAt", this.arrivedAt);
		nbt.putByte("RecruitAttempts", (byte) this.recruitAttempts);
		nbt.putByte("ScoutAttempts", (byte) this.scoutAttempts);
		nbt.putByte("Invaders", (byte) this.invadersAtStart);
		nbt.putLong("Encounter", this.lastEncounterAt);
		if (this.warning != null) { nbt.put("Warning", this.warning.writeNbt()); }
		nbt.putBoolean("Foraging", this.foraging);
		nbt.putByte("MarkStage", (byte) this.markStage);
		if (this.watch != null) { nbt.put("Watch", this.watch.writeNbt()); }
		putUuid(nbt, "Weighed", this.weighed);
		if (this.foundOccupied != null) { nbt.putBoolean("FoundOccupied", this.foundOccupied); }
		nbt.putDouble("Food", this.food);
		nbt.putDouble("Supplies", this.supplies);
		nbt.putDouble("Hunger", this.hunger);
		if (this.settled > 0.0D) { nbt.putDouble("Settled", this.settled); }
		if (this.barren != null) { nbt.putLong("Barren", this.barren); }
		nbt.putByte("Stops", (byte) this.stops);
		putUuid(nbt, "CrewId", this.crewId);
		if (!Double.isNaN(this.heading)) { nbt.putDouble("Heading", this.heading); }
		nbt.putLong("Wandered", this.wanderedAt);
		if (!this.trail.isEmpty()) { nbt.putLongArray("Trail", this.trail.stream().mapToLong(Long::longValue).toArray()); }
		NbtList list = new NbtList();
		for (PopulationMember member : this.members) { list.add(member.writeNbt()); }
		nbt.put("Members", list);
		return nbt;
	}

	static PopulationGroup fromNbt(NbtCompound nbt) {
		if (!nbt.containsUuid("Id")) { return null; }
		PopulationGroup group = new PopulationGroup(nbt.getUuid("Id"), nbt.getDouble("X"), nbt.getDouble("Z"), nbt.getLong("LastUpdate"));
		group.leader = getUuid(nbt, "Leader");
		group.crew = nbt.getBoolean("Crew");
		group.objective = GroupObjective.read(nbt.getByte("Objective"));
		group.targetX = nbt.getDouble("TargetX");
		group.targetZ = nbt.getDouble("TargetZ");
		group.objectiveUntil = nbt.getLong("Until");
		group.subjectDiscovery = getUuid(nbt, "Discovery");
		group.homeVillage = getUuid(nbt, "Home");
		group.territoryX = nbt.getDouble("TerritoryX");
		group.territoryZ = nbt.getDouble("TerritoryZ");
		group.parent = getUuid(nbt, "Parent");
		group.raidId = getUuid(nbt, "Raid");
		group.recoveringUntil = nbt.getLong("Recovering");
		group.nextSocialAt = nbt.getLong("NextSocial");
		group.nextIntelAt = nbt.getLong("NextIntel");
		group.arrivedAt = nbt.getLong("ArrivedAt");
		group.recruitAttempts = nbt.getByte("RecruitAttempts");
		group.scoutAttempts = nbt.getByte("ScoutAttempts");
		group.invadersAtStart = nbt.getByte("Invaders");
		group.lastEncounterAt = nbt.getLong("Encounter");
		if (nbt.contains("Warning")) { group.warning = PopulationWarning.fromNbt(nbt.getCompound("Warning")); }
		group.foraging = nbt.getBoolean("Foraging");
		group.markStage = nbt.getByte("MarkStage");
		if (nbt.contains("Watch")) { group.watch = PopulationWatch.fromNbt(nbt.getCompound("Watch")); }
		group.weighed = getUuid(nbt, "Weighed");
		if (nbt.contains("FoundOccupied")) { group.foundOccupied = nbt.getBoolean("FoundOccupied"); }
		if (nbt.contains("Food")) { group.food = nbt.getDouble("Food"); }
		group.supplies = nbt.getDouble("Supplies");
		group.hunger = nbt.getDouble("Hunger");
		group.settled = nbt.getDouble("Settled");
		if (nbt.contains("Barren")) { group.barren = nbt.getLong("Barren"); }
		group.stops = nbt.getByte("Stops");
		group.crewId = getUuid(nbt, "CrewId");
		if (nbt.contains("Heading")) { group.heading = nbt.getDouble("Heading"); }
		group.wanderedAt = nbt.getLong("Wandered");
		for (long patch : nbt.getLongArray("Trail")) { group.beenTo(patch); }
		NbtList list = nbt.getList("Members", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < list.size(); i++) {
			PopulationMember member = PopulationMember.fromNbt(list.getCompound(i));
			if (member != null) { group.members.add(member); }
		}
		return group;
	}

	static void putUuid(NbtCompound nbt, String key, UUID value) {
		if (value != null) { nbt.putUuid(key, value); }
	}

	static UUID getUuid(NbtCompound nbt, String key) {
		return nbt.containsUuid(key) ? nbt.getUuid(key) : null;
	}
}
