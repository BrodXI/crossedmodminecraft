package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.world.PersistentState;

/** The whole living population: the single source of truth for who exists. */
public final class PopulationState extends PersistentState {
	public static final String KEY = "crossed_nomad_population";
	public static final Type<PopulationState> TYPE = new Type<>(PopulationState::new, PopulationState::fromNbt, null);

	/** Counters for balancing and for {@code /crossednomad population}. */
	public enum Metric {
		RAIDS_LAUNCHED, RAIDS_ENGAGED, RAIDS_SUCCEEDED, RAIDS_REPELLED, RAIDS_NOBODY_FOUND, RAIDS_ABORTED,
		WARNINGS_BEGUN, MARKING_VISITS, TAKEOVERS,
		WATCHES_BEGUN, WATCH_VISITS, WATCH_SIGNS, WATCH_SCOUTS_LOST, SILENT_DISCOVERIES,
		CAMPS_PITCHED, PARTIES_SENT, PARTIES_RETURNED,
		SCOUTS_SENT, REPORTS_DELIVERED, DISCOVERIES_TOLD, BASES_DISCOVERED,
		ENCOUNTER_INCIDENTAL, ENCOUNTER_PACK_ATTACK, ENCOUNTER_SCOUT, ENCOUNTER_RAID,
		DEATHS, REPLENISHED, VILLAGES_FALLEN, VILLAGES_DEFENDED, VILLAGES_RESETTLED
	}

	/** 512-block square. */
	static final class Region {
		/** Group count this land supports. */
		double capacity;
		/** Decaying memory of how many died here; keeps newcomers away for a while. */
		double recentLosses;
		long updatedAt;
	}

	/** Bodies on the ground that a passing group may find. */
	record Remains(int x, int y, int z, long at, int count) {
	}

	/** When a base last received any kind of mark, whoever left it, and how many signs of being watched it has had lately. */
	record Marked(int x, int z, long at, int signs) {
	}

	/** Crossed lost to one survivor. Fades with time. */
	static final class Losses {
		double count;
		long at;
	}

	/** A base that lived through raids. */
	record Withstood(int x, int z, int raids, long at) {
	}

	final Map<UUID, Losses> lostTo = new LinkedHashMap<>();
	final List<Withstood> withstood = new ArrayList<>();
	final List<Marked> marked = new ArrayList<>();
	final Map<UUID, PopulationGroup> groups = new LinkedHashMap<>();
	final Map<UUID, PopulationGroup> memberIndex = new HashMap<>();
	final Map<Long, Region> regions = new LinkedHashMap<>();
	final Map<UUID, PopulationVillage> villages = new LinkedHashMap<>();
	final Map<UUID, PopulationRaid> raids = new LinkedHashMap<>();
	final List<Remains> remains = new ArrayList<>();
	final List<PopulationCamp> camps = new ArrayList<>();
	final List<PendingMarks> pendingMarks = new ArrayList<>();
	final Map<Metric, Integer> metrics = new EnumMap<>(Metric.class);
	long clock;
	private Consumer<PopulationState> beforeSave;

	public long clock() { return this.clock; }
	public Collection<PopulationGroup> groups() { return this.groups.values(); }
	public Collection<PopulationVillage> villages() { return this.villages.values(); }
	public Collection<PopulationRaid> raids() { return this.raids.values(); }
	public Collection<PopulationCamp> camps() { return this.camps; }
	public PopulationGroup group(UUID id) { return id == null ? null : this.groups.get(id); }
	public PopulationGroup groupOf(UUID memberId) { return this.memberIndex.get(memberId); }
	public PopulationVillage village(UUID id) { return id == null ? null : this.villages.get(id); }
	public PopulationRaid raid(UUID id) { return id == null ? null : this.raids.get(id); }
	public int metric(Metric metric) { return this.metrics.getOrDefault(metric, 0); }
	public int population() { return this.memberIndex.size(); }

	void count(Metric metric) { this.metrics.merge(metric, 1, Integer::sum); }

	/** Lets the live side refresh the stored bodies of physical members right before they are written. */
	void setBeforeSave(Consumer<PopulationState> beforeSave) { this.beforeSave = beforeSave; }

	void add(PopulationGroup group) {
		this.groups.put(group.id(), group);
		for (PopulationMember member : group.members()) { this.memberIndex.put(member.id(), group); }
	}

	void addMember(PopulationGroup group, PopulationMember member) {
		group.assignSquad(member);
		group.members().add(member);
		this.memberIndex.put(member.id(), group);
	}

	void removeMember(PopulationGroup group, PopulationMember member) {
		group.members().remove(member);
		this.memberIndex.remove(member.id());
		if (member.id().equals(group.leader)) { group.leader = null; }
		if (group.members().isEmpty()) { this.groups.remove(group.id()); }
	}

	void moveMember(PopulationGroup from, PopulationGroup to, PopulationMember member) {
		removeMember(from, member);
		addMember(to, member);
	}

	static long regionAt(double x, double z) {
		return regionKey((int) Math.floor(x / PopulationEngine.REGION_SIZE), (int) Math.floor(z / PopulationEngine.REGION_SIZE));
	}

	static long regionKey(int rx, int rz) { return rx & 0xFFFFFFFFL | (long) rz << 32; }
	static int regionX(long key) { return (int) key; }
	static int regionZ(long key) { return (int) (key >> 32); }

	@Override
	public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
		if (this.beforeSave != null) { this.beforeSave.accept(this); }
		nbt.putInt("Version", 1);
		nbt.putLong("Clock", this.clock);
		NbtList groupList = new NbtList();
		for (PopulationGroup group : this.groups.values()) { groupList.add(group.writeNbt()); }
		nbt.put("Groups", groupList);
		NbtList villageList = new NbtList();
		for (PopulationVillage village : this.villages.values()) { villageList.add(village.writeNbt()); }
		nbt.put("Villages", villageList);
		NbtList raidList = new NbtList();
		for (PopulationRaid raid : this.raids.values()) { raidList.add(raid.writeNbt()); }
		nbt.put("Raids", raidList);
		NbtList regionList = new NbtList();
		this.regions.forEach((key, region) -> {
			NbtCompound entry = new NbtCompound();
			entry.putLong("Key", key);
			entry.putDouble("Capacity", region.capacity);
			entry.putDouble("Losses", region.recentLosses);
			entry.putLong("At", region.updatedAt);
			regionList.add(entry);
		});
		nbt.put("Regions", regionList);
		NbtList remainsList = new NbtList();
		for (Remains site : this.remains) {
			NbtCompound entry = new NbtCompound();
			entry.putIntArray("Pos", new int[] {site.x(), site.y(), site.z(), site.count()});
			entry.putLong("At", site.at());
			remainsList.add(entry);
		}
		nbt.put("Remains", remainsList);
		NbtList markList = new NbtList();
		for (PendingMarks marks : this.pendingMarks) { markList.add(marks.writeNbt()); }
		nbt.put("PendingMarks", markList);
		NbtList campList = new NbtList();
		for (PopulationCamp camp : this.camps) { campList.add(camp.writeNbt()); }
		nbt.put("Camps", campList);
		NbtList markedList = new NbtList();
		for (Marked site : this.marked) {
			NbtCompound entry = new NbtCompound();
			entry.putInt("X", site.x());
			entry.putInt("Z", site.z());
			entry.putLong("At", site.at());
			entry.putInt("Signs", site.signs());
			markedList.add(entry);
		}
		nbt.put("Marked", markedList);
		NbtList lostList = new NbtList();
		this.lostTo.forEach((player, losses) -> {
			NbtCompound entry = new NbtCompound();
			entry.putUuid("Player", player);
			entry.putDouble("Count", losses.count);
			entry.putLong("At", losses.at);
			lostList.add(entry);
		});
		nbt.put("LostTo", lostList);
		NbtList withstoodList = new NbtList();
		for (Withstood base : this.withstood) {
			NbtCompound entry = new NbtCompound();
			entry.putInt("X", base.x());
			entry.putInt("Z", base.z());
			entry.putInt("Raids", base.raids());
			entry.putLong("At", base.at());
			withstoodList.add(entry);
		}
		nbt.put("Withstood", withstoodList);
		NbtCompound counters = new NbtCompound();
		this.metrics.forEach((metric, value) -> counters.putInt(metric.name(), value));
		nbt.put("Metrics", counters);
		return nbt;
	}

	public static PopulationState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
		PopulationState state = new PopulationState();
		state.clock = nbt.getLong("Clock");
		NbtList groupList = nbt.getList("Groups", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < groupList.size(); i++) {
			PopulationGroup group = PopulationGroup.fromNbt(groupList.getCompound(i));
			if (group != null) {
				// One individual, one record: a damaged file must not duplicate anybody.
				group.members().removeIf(member -> state.memberIndex.putIfAbsent(member.id(), group) != null);
				if (!group.members().isEmpty()) { state.groups.put(group.id(), group); }
			}
		}
		NbtList villageList = nbt.getList("Villages", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < villageList.size(); i++) {
			PopulationVillage village = PopulationVillage.fromNbt(villageList.getCompound(i));
			if (village != null) { state.villages.put(village.id(), village); }
		}
		NbtList raidList = nbt.getList("Raids", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < raidList.size(); i++) {
			PopulationRaid raid = PopulationRaid.fromNbt(raidList.getCompound(i));
			if (raid != null && state.groups.containsKey(raid.group())) { state.raids.put(raid.id(), raid); }
		}
		for (PopulationGroup group : state.groups.values()) {
			if (group.raidId != null && !state.raids.containsKey(group.raidId)) {
				group.raidId = null;
				group.assign(GroupObjective.REST, group.x, group.z, state.clock);
			}
		}
		NbtList regionList = nbt.getList("Regions", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < regionList.size(); i++) {
			NbtCompound entry = regionList.getCompound(i);
			Region region = new Region();
			region.capacity = entry.getDouble("Capacity");
			region.recentLosses = entry.getDouble("Losses");
			region.updatedAt = entry.getLong("At");
			state.regions.put(entry.getLong("Key"), region);
		}
		NbtList remainsList = nbt.getList("Remains", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < remainsList.size(); i++) {
			int[] pos = remainsList.getCompound(i).getIntArray("Pos");
			if (pos.length == 4) {
				state.remains.add(new Remains(pos[0], pos[1], pos[2], remainsList.getCompound(i).getLong("At"), pos[3]));
			}
		}
		NbtList markList = nbt.getList("PendingMarks", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < markList.size(); i++) {
			PendingMarks marks = PendingMarks.fromNbt(markList.getCompound(i));
			if (marks != null) { state.pendingMarks.add(marks); }
		}
		NbtList campList = nbt.getList("Camps", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < campList.size(); i++) {
			PopulationCamp camp = PopulationCamp.fromNbt(campList.getCompound(i));
			if (camp != null) { state.camps.add(camp); }
		}
		NbtList markedList = nbt.getList("Marked", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < markedList.size(); i++) {
			NbtCompound entry = markedList.getCompound(i);
			state.marked.add(new Marked(entry.getInt("X"), entry.getInt("Z"), entry.getLong("At"), entry.getInt("Signs")));
		}
		NbtList lostList = nbt.getList("LostTo", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < lostList.size(); i++) {
			NbtCompound entry = lostList.getCompound(i);
			if (!entry.containsUuid("Player")) { continue; }
			Losses losses = new Losses();
			losses.count = entry.getDouble("Count");
			losses.at = entry.getLong("At");
			state.lostTo.put(entry.getUuid("Player"), losses);
		}
		NbtList withstoodList = nbt.getList("Withstood", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < withstoodList.size(); i++) {
			NbtCompound entry = withstoodList.getCompound(i);
			state.withstood.add(new Withstood(entry.getInt("X"), entry.getInt("Z"), entry.getInt("Raids"), entry.getLong("At")));
		}
		NbtCompound counters = nbt.getCompound("Metrics");
		for (Metric metric : Metric.values()) {
			if (counters.contains(metric.name())) { state.metrics.put(metric, counters.getInt(metric.name())); }
		}
		return state;
	}
}
