package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.entity.CrossedArchetype;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;

/**
 * One persistent individual. It is either simulated (this record is the only copy) or physical (an entity with the same
 * UUID and {@link #generation} is out in the world). Folding an entity back bumps the generation, which is what makes
 * any copy still sitting in a saved chunk recognisably stale.
 */
public final class PopulationMember {
	private final UUID id;
	private CrossedArchetype tier;
	/** Days of hard living. What makes a Pack member of a Scattered in the end. */
	private float experience;
	private final List<PopulationMemory> memories = new ArrayList<>(1);
	private int generation;
	private boolean physical;
	private int squad;
	private float intelligence = 1.0F;
	private NbtCompound saved;
	private long foldedAt;
	private double x;
	private double y;
	private double z;
	/** Whether anybody has ever known where they are. */
	private boolean placed;
	/** Brought by the scene menu, and gone again with it. */
	boolean staged;

	public PopulationMember(UUID id, CrossedArchetype tier) {
		this.id = id;
		this.tier = tier;
	}

	public UUID id() { return this.id; }
	public CrossedArchetype tier() { return this.tier; }
	public List<PopulationMemory> memories() { return this.memories; }
	public int generation() { return this.generation; }
	public boolean physical() { return this.physical; }
	public int squad() { return this.squad; }
	public void setSquad(int squad) { this.squad = squad; }
	public float intelligence() { return this.intelligence; }
	public void setIntelligence(float intelligence) { this.intelligence = Math.max(0.3F, Math.min(1.5F, intelligence)); }
	public NbtCompound saved() { return this.saved; }
	public double x() { return this.x; }
	public double y() { return this.y; }
	public double z() { return this.z; }
	public long foldedAt() { return this.foldedAt; }

	/** Whether somebody last seen where this record says could have walked there by now. */
	boolean couldHaveReached(double x, double z, long now) {
		return this.foldedAt <= 0L || !this.placed || Math.hypot(x - this.x, z - this.z) <= 12.0D + 0.2D * Math.max(0L, now - this.foldedAt);
	}

	public void setPosition(double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.placed = true;
	}

	void markPhysical() {
		this.physical = true;
	}

	/** Back to a record. {@code nbt} may be null when nothing better than the last capture is known. */
	void fold(NbtCompound nbt, long now) {
		if (nbt != null) { this.saved = nbt; }
		this.physical = false;
		this.foldedAt = now;
		this.generation++;
	}

	/** Refreshes the stored body of a still-physical member, so a crash loses at most one save interval. */
	void capture(NbtCompound nbt) {
		if (nbt != null) { this.saved = nbt; }
	}

	public float experience() { return this.experience; }
	void live(double days) { this.experience = (float) Math.min(1000.0D, this.experience + days); }

	/**
	 * They have become somebody else. The person and what they know stay; the body they had is no longer theirs, so any copy
	 * of it is stale. Only for those without one.
	 */
	void harden(CrossedArchetype next) {
		if (this.physical) { throw new IllegalStateException("somebody out in the world does not change before everybody's eyes"); }
		this.tier = next;
		this.saved = null;
		this.generation++;
	}

	void dropSaved() { this.saved = null; }

	double strength() {
		return switch (this.tier) {
			case SCATTERED -> 0.5D;
			case PACK -> 0.8D;
			case HUNTER -> 1.3D;
			case NAMED_CREW -> 1.7D;
		};
	}

	long retention() { return MemoryRules.retention(this.tier, this.intelligence); }

	/** Same discovery, or the same subject/place seen again. */
	PopulationMemory findSimilar(PopulationMemory other) {
		for (PopulationMemory memory : this.memories) {
			if (memory.discovery().equals(other.discovery())) {
				return memory;
			}
			if (memory.kind() != other.kind()) {
				continue;
			}
			boolean samePlace = memory.distanceSquared(other.x(), other.z()) <= 48.0D * 48.0D;
			boolean samePlayer = memory.subject() != null && memory.subject().equals(other.subject());
			if (memory.kind() == PopulationMemory.Kind.SURVIVOR ? samePlayer : samePlace) {
				return memory;
			}
		}
		return null;
	}

	/** Adds or replaces, evicting the least useful entry when full. Returns the entry now held, or null if refused. */
	PopulationMemory learn(PopulationMemory memory, long now) {
		if (!MemoryRules.canRemember(this.tier, memory.kind()) || now - memory.observedAt() > retention()) {
			return null;
		}
		PopulationMemory known = findSimilar(memory);
		if (known != null) {
			if (known.observedAt() >= memory.observedAt()) {
				return known;
			}
			memory.corroborate(known);
			this.memories.remove(known);
		} else if (this.memories.size() >= MemoryRules.capacity(this.tier)) {
			PopulationMemory oldest = this.memories.get(0);
			for (PopulationMemory candidate : this.memories) {
				if (worth(candidate, now) < worth(oldest, now)) { oldest = candidate; }
			}
			if (worth(oldest, now) >= worth(memory, now)) {
				return null;
			}
			this.memories.remove(oldest);
		}
		this.memories.add(memory);
		return memory;
	}

	private static double worth(PopulationMemory memory, long now) {
		return MemoryRules.confidence(memory, now) + (memory.kind() == PopulationMemory.Kind.BASE ? 0.5D : 0.0D);
	}

	void forgetExpired(long now) {
		long retention = retention();
		Iterator<PopulationMemory> iterator = this.memories.iterator();
		while (iterator.hasNext()) {
			if (now - iterator.next().observedAt() > retention) { iterator.remove(); }
		}
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Id", this.id);
		nbt.putByte("Tier", (byte) this.tier.ordinal());
		if (this.generation != 0) { nbt.putInt("Gen", this.generation); }
		if (this.physical) { nbt.putBoolean("Physical", true); }
		if (this.staged) { nbt.putBoolean("Staged", true); }
		if (this.squad != 0) { nbt.putInt("Squad", this.squad); }
		if (this.intelligence != 1.0F) { nbt.putFloat("Int", this.intelligence); }
		if (this.experience != 0.0F) { nbt.putFloat("Exp", this.experience); }
		if (this.saved != null) {
			nbt.put("Body", this.saved);
			nbt.putLong("FoldedAt", this.foldedAt);
		}
		// Out of sight as well: otherwise they would be in the middle of the world after a restart, days from their camp.
		if (this.placed) {
			nbt.putDouble("X", this.x);
			nbt.putDouble("Y", this.y);
			nbt.putDouble("Z", this.z);
		}
		if (!this.memories.isEmpty()) {
			NbtList list = new NbtList();
			for (PopulationMemory memory : this.memories) { list.add(memory.writeNbt()); }
			nbt.put("Memories", list);
		}
		return nbt;
	}

	static PopulationMember fromNbt(NbtCompound nbt) {
		int tier = nbt.getByte("Tier");
		if (!nbt.containsUuid("Id") || tier < 0 || tier >= CrossedArchetype.values().length) {
			return null;
		}
		PopulationMember member = new PopulationMember(nbt.getUuid("Id"), CrossedArchetype.values()[tier]);
		member.generation = nbt.getInt("Gen");
		member.physical = nbt.getBoolean("Physical");
		member.squad = nbt.getInt("Squad");
		member.staged = nbt.getBoolean("Staged");
		if (nbt.contains("Int")) { member.setIntelligence(nbt.getFloat("Int")); }
		member.experience = nbt.getFloat("Exp");
		if (nbt.contains("Body", NbtElement.COMPOUND_TYPE)) {
			member.saved = nbt.getCompound("Body");
			member.foldedAt = nbt.getLong("FoldedAt");
		}
		if (nbt.contains("X")) { member.setPosition(nbt.getDouble("X"), nbt.getDouble("Y"), nbt.getDouble("Z")); }
		NbtList list = nbt.getList("Memories", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < list.size(); i++) {
			PopulationMemory memory = PopulationMemory.fromNbt(list.getCompound(i));
			if (memory != null) { member.memories.add(memory); }
		}
		return member;
	}
}
