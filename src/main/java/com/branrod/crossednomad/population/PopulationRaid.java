package com.branrod.crossednomad.population;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.NbtCompound;

/** A deliberate attack one leader decided on, from the decision until everyone has gone home. */
public final class PopulationRaid {
	public enum Outcome {
		/** The survivor they came for died, and so did everybody who was there to defend the place. */
		SUCCEEDED,
		/** Losses broke the attack. */
		REPELLED,
		/** They got there and nobody was home. */
		NOBODY_FOUND,
		/** Lost, blocked or scattered on the way. */
		ABORTED
	}

	private final UUID id;
	private final UUID group;
	private final UUID discovery;
	private final UUID witness;
	private final UUID subject;
	private final int x;
	private final int y;
	private final int z;
	private final long startedAt;
	private final int initialMembers;
	int deaths;
	/** Physically faced a player at some point. */
	boolean engaged;
	/** Defenders they have killed, so that nobody who comes back holds the place for ever. Not saved: at worst somebody has to fall twice. */
	final Set<UUID> fallen = new HashSet<>();

	PopulationRaid(UUID id, UUID group, UUID discovery, UUID witness, UUID subject, int x, int y, int z, long startedAt, int initialMembers) {
		this.id = id;
		this.group = group;
		this.discovery = discovery;
		this.witness = witness;
		this.subject = subject;
		this.x = x;
		this.y = y;
		this.z = z;
		this.startedAt = startedAt;
		this.initialMembers = initialMembers;
	}

	public UUID id() { return this.id; }
	public UUID group() { return this.group; }
	public UUID discovery() { return this.discovery; }
	public UUID witness() { return this.witness; }
	public UUID subject() { return this.subject; }
	public int x() { return this.x; }
	public int y() { return this.y; }
	public int z() { return this.z; }
	public long startedAt() { return this.startedAt; }
	public int initialMembers() { return this.initialMembers; }
	public int deaths() { return this.deaths; }
	public boolean engaged() { return this.engaged; }

	/** Losses that end the attack for any leader worth following. */
	public boolean broken() { return this.deaths * 2 >= this.initialMembers; }

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Id", this.id);
		nbt.putUuid("Group", this.group);
		PopulationGroup.putUuid(nbt, "Discovery", this.discovery);
		PopulationGroup.putUuid(nbt, "Witness", this.witness);
		PopulationGroup.putUuid(nbt, "Subject", this.subject);
		nbt.putIntArray("Pos", new int[] {this.x, this.y, this.z});
		nbt.putLong("Started", this.startedAt);
		nbt.putInt("Initial", this.initialMembers);
		nbt.putInt("Deaths", this.deaths);
		nbt.putBoolean("Engaged", this.engaged);
		return nbt;
	}

	static PopulationRaid fromNbt(NbtCompound nbt) {
		int[] pos = nbt.getIntArray("Pos");
		if (!nbt.containsUuid("Id") || !nbt.containsUuid("Group") || pos.length != 3) { return null; }
		PopulationRaid raid = new PopulationRaid(nbt.getUuid("Id"), nbt.getUuid("Group"),
				PopulationGroup.getUuid(nbt, "Discovery"), PopulationGroup.getUuid(nbt, "Witness"),
				PopulationGroup.getUuid(nbt, "Subject"), pos[0], pos[1], pos[2], nbt.getLong("Started"), nbt.getInt("Initial"));
		raid.deaths = nbt.getInt("Deaths");
		raid.engaged = nbt.getBoolean("Engaged");
		return raid;
	}
}
