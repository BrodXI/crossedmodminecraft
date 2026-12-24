package com.branrod.crossednomad.population;

import java.util.UUID;

import net.minecraft.nbt.NbtCompound;

/**
 * One thing one Crossed knows. Every entry starts as somebody's own observation ({@code hops == 0}); a copy made by
 * telling another Crossed keeps the original observation time and gains a hop, so retelling never refreshes it.
 */
public final class PopulationMemory {
	public enum Kind {
		/** Where a survivor was last seen. */
		SURVIVOR,
		/** A structure a survivor was seen living in. */
		BASE,
		/** Where Crossed died, or where their bodies were found. */
		DANGER,
		/** A settlement with living villagers. */
		VILLAGE
	}

	private final UUID discovery;
	private final Kind kind;
	private final UUID witness;
	private final UUID subject;
	private int x;
	private int y;
	private int z;
	private long observedAt;
	private int hops;
	/** Weight of a home seen only from hiding. */
	static final float GLIMPSE = 0.5F;
	private float weight;
	private int failedAttacks;

	public PopulationMemory(UUID discovery, Kind kind, UUID witness, UUID subject, int x, int y, int z, long observedAt,
			int hops, float weight, int failedAttacks) {
		this.discovery = discovery;
		this.kind = kind;
		this.witness = witness;
		this.subject = subject;
		this.x = x;
		this.y = y;
		this.z = z;
		this.observedAt = observedAt;
		this.hops = hops;
		this.weight = weight;
		this.failedAttacks = failedAttacks;
	}

	/** The retold version. A second-hand place is a little vaguer than a witnessed one. */
	PopulationMemory retold(int errorX, int errorZ) {
		return new PopulationMemory(this.discovery, this.kind, this.witness, this.subject, this.x + errorX, this.y,
				this.z + errorZ, this.observedAt, this.hops + 1, this.weight, this.failedAttacks);
	}

	PopulationMemory copy() {
		return new PopulationMemory(this.discovery, this.kind, this.witness, this.subject, this.x, this.y, this.z,
				this.observedAt, this.hops, this.weight, this.failedAttacks);
	}

	/** A later first-hand look at the same thing. */
	void refresh(int x, int y, int z, long now) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.observedAt = now;
		this.hops = 0;
	}

	/** Newer word about something already known: independent sightings and old scars both still count. */
	void corroborate(PopulationMemory earlier) {
		boolean separate = this.observedAt - earlier.observedAt > 2400L;
		if (this.kind == Kind.BASE) { this.weight = Math.min(4.0F, Math.max(this.weight, earlier.weight + (separate ? 1.0F : 0.0F))); }
		this.failedAttacks = Math.max(this.failedAttacks, earlier.failedAttacks);
	}

	void addWeight(float amount) { this.weight = Math.min(40.0F, this.weight + amount); }
	void recordFailedAttack() { this.failedAttacks++; }

	public UUID discovery() { return this.discovery; }
	public Kind kind() { return this.kind; }
	/** Who saw it originally. */
	public UUID witness() { return this.witness; }
	/** The player it is about, or null. */
	public UUID subject() { return this.subject; }
	public int x() { return this.x; }
	public int y() { return this.y; }
	public int z() { return this.z; }
	public long observedAt() { return this.observedAt; }
	public int hops() { return this.hops; }
	public float weight() { return this.weight; }
	public int failedAttacks() { return this.failedAttacks; }

	double distanceSquared(double px, double pz) {
		double dx = this.x - px;
		double dz = this.z - pz;
		return dx * dx + dz * dz;
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Id", this.discovery);
		nbt.putByte("Kind", (byte) this.kind.ordinal());
		if (this.witness != null) { nbt.putUuid("Witness", this.witness); }
		if (this.subject != null) { nbt.putUuid("Subject", this.subject); }
		nbt.putIntArray("Pos", new int[] {this.x, this.y, this.z});
		nbt.putLong("At", this.observedAt);
		nbt.putByte("Hops", (byte) Math.min(100, this.hops));
		nbt.putFloat("Weight", this.weight);
		nbt.putByte("Failed", (byte) Math.min(100, this.failedAttacks));
		return nbt;
	}

	static PopulationMemory fromNbt(NbtCompound nbt) {
		int kind = nbt.getByte("Kind");
		int[] pos = nbt.getIntArray("Pos");
		if (!nbt.containsUuid("Id") || kind < 0 || kind >= Kind.values().length || pos.length != 3) {
			return null;
		}
		return new PopulationMemory(nbt.getUuid("Id"), Kind.values()[kind],
				nbt.containsUuid("Witness") ? nbt.getUuid("Witness") : null,
				nbt.containsUuid("Subject") ? nbt.getUuid("Subject") : null,
				pos[0], pos[1], pos[2], nbt.getLong("At"), nbt.getByte("Hops"), nbt.getFloat("Weight"),
				nbt.getByte("Failed"));
	}
}
