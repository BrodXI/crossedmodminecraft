package com.branrod.crossednomad.population;

import java.util.UUID;

import net.minecraft.nbt.NbtCompound;

/**
 * Somebody who knows where a survivor lives keeps coming back to look. This is not a step towards a raid: nothing a watch
 * learns ever reaches the memories a leader judges an attack by. It lasts only as long as the one who knows is alive.
 */
public final class PopulationWatch {
	private final PopulationMemory base;
	/** Whose knowledge this is. */
	private final UUID holder;
	private final long startedAt;
	/** Visits that found somebody living there and were reported back. */
	int confirmed;
	/** Visits in a row that found nobody. */
	int empty;
	int lost;
	int sent;
	long nextVisitAt;
	/** The scout who is out, and when they should have been back. */
	UUID scout;
	long dueBack;

	PopulationWatch(PopulationMemory base, UUID holder, long startedAt) {
		this.base = base;
		this.holder = holder;
		this.startedAt = startedAt;
		this.nextVisitAt = startedAt;
	}

	public PopulationMemory base() { return this.base; }
	public UUID holder() { return this.holder; }
	public long startedAt() { return this.startedAt; }
	public int confirmed() { return this.confirmed; }

	/** The longer people keep living there, the less the signs leave to doubt. */
	int level() { return Math.min(MarkingPlan.CLOSEST_WATCH, this.confirmed + 1); }

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.put("Base", this.base.writeNbt());
		nbt.putUuid("Holder", this.holder);
		nbt.putLong("Started", this.startedAt);
		nbt.putInt("Confirmed", this.confirmed);
		nbt.putInt("Empty", this.empty);
		nbt.putInt("Lost", this.lost);
		nbt.putInt("Sent", this.sent);
		nbt.putLong("Next", this.nextVisitAt);
		PopulationGroup.putUuid(nbt, "Scout", this.scout);
		nbt.putLong("DueBack", this.dueBack);
		return nbt;
	}

	static PopulationWatch fromNbt(NbtCompound nbt) {
		PopulationMemory base = PopulationMemory.fromNbt(nbt.getCompound("Base"));
		if (base == null || !nbt.containsUuid("Holder")) { return null; }
		PopulationWatch watch = new PopulationWatch(base, nbt.getUuid("Holder"), nbt.getLong("Started"));
		watch.confirmed = nbt.getInt("Confirmed");
		watch.empty = nbt.getInt("Empty");
		watch.lost = nbt.getInt("Lost");
		watch.sent = nbt.getInt("Sent");
		watch.nextVisitAt = nbt.getLong("Next");
		watch.scout = PopulationGroup.getUuid(nbt, "Scout");
		watch.dueBack = nbt.getLong("DueBack");
		return watch;
	}
}
