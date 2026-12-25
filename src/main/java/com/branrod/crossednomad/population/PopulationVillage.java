package com.branrod.crossednomad.population;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.NbtCompound;

/** One generated village and what has become of it. */
public final class PopulationVillage {
	public enum State {
		PEACEFUL,
		UNDER_INVASION,
		OVERRUN,
		CLEARED,
		RESETTLED;

		/** Villagers live here. */
		public boolean inhabited() { return this == PEACEFUL || this == RESETTLED || this == UNDER_INVASION; }
	}

	static final double LARDER_PER_HOUSE = 6.0D;
	private final UUID id;
	private final int x;
	private final int y;
	private final int z;
	private final int radius;
	private final int houses;
	/** Existed before this system did; never changed while nobody is there. */
	private final boolean predatesUpdate;
	State state;
	boolean headquarters;
	int villagers;
	int golems;
	int settlersPending;
	long stateSince;
	/** What is left to eat in the houses. */
	double larder;
	long lastCrossedSeen;
	/** Chunks whose villagers died while unloaded and must not reappear when that chunk is next loaded. */
	final Set<Long> fallenChunks = new HashSet<>();

	PopulationVillage(UUID id, int x, int y, int z, int radius, int houses, boolean predatesUpdate, State state, long now) {
		this.id = id;
		this.x = x;
		this.y = y;
		this.z = z;
		this.radius = radius;
		this.houses = houses;
		this.predatesUpdate = predatesUpdate;
		this.state = state;
		this.stateSince = now;
		this.larder = houses * LARDER_PER_HOUSE * (state.inhabited() ? 1.0D : 0.4D);
	}

	public UUID id() { return this.id; }
	public int x() { return this.x; }
	public int y() { return this.y; }
	public int z() { return this.z; }
	public int radius() { return this.radius; }
	public int houses() { return this.houses; }
	public boolean predatesUpdate() { return this.predatesUpdate; }
	public State state() { return this.state; }
	public boolean headquarters() { return this.headquarters; }
	public int villagers() { return this.villagers; }
	public int golems() { return this.golems; }
	public int settlersPending() { return this.settlersPending; }
	public Set<Long> fallenChunks() { return this.fallenChunks; }

	public boolean contains(double px, double pz, int margin) {
		return Math.abs(px - this.x) <= this.radius + margin && Math.abs(pz - this.z) <= this.radius + margin;
	}

	double distanceSquared(double px, double pz) {
		double dx = this.x - px;
		double dz = this.z - pz;
		return dx * dx + dz * dz;
	}

	boolean become(State next, long now) {
		if (this.state == next) { return false; }
		this.state = next;
		this.stateSince = now;
		return true;
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Id", this.id);
		nbt.putIntArray("Pos", new int[] {this.x, this.y, this.z, this.radius, this.houses});
		nbt.putBoolean("Predates", this.predatesUpdate);
		nbt.putString("State", this.state.name());
		nbt.putBoolean("Headquarters", this.headquarters);
		nbt.putInt("Villagers", this.villagers);
		nbt.putInt("Golems", this.golems);
		nbt.putInt("Settlers", this.settlersPending);
		nbt.putDouble("Larder", this.larder);
		nbt.putLong("Since", this.stateSince);
		nbt.putLong("CrossedSeen", this.lastCrossedSeen);
		nbt.putLongArray("Fallen", this.fallenChunks.stream().mapToLong(Long::longValue).toArray());
		return nbt;
	}

	static PopulationVillage fromNbt(NbtCompound nbt) {
		int[] pos = nbt.getIntArray("Pos");
		if (!nbt.containsUuid("Id") || pos.length != 5) { return null; }
		State state;
		try {
			state = State.valueOf(nbt.getString("State"));
		} catch (IllegalArgumentException exception) {
			state = State.CLEARED;
		}
		PopulationVillage village = new PopulationVillage(nbt.getUuid("Id"), pos[0], pos[1], pos[2], pos[3], pos[4],
				nbt.getBoolean("Predates"), state, nbt.getLong("Since"));
		village.headquarters = nbt.getBoolean("Headquarters");
		if (nbt.contains("Larder")) { village.larder = nbt.getDouble("Larder"); }
		village.villagers = nbt.getInt("Villagers");
		village.golems = nbt.getInt("Golems");
		village.settlersPending = nbt.getInt("Settlers");
		village.lastCrossedSeen = nbt.getLong("CrossedSeen");
		for (long chunk : nbt.getLongArray("Fallen")) { village.fallenChunks.add(chunk); }
		return village;
	}
}
