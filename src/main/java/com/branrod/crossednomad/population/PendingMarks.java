package com.branrod.crossednomad.population;

import java.util.UUID;

import net.minecraft.nbt.NbtCompound;

/**
 * Marks left where nobody was watching. They are painted as soon as that place is loaded and still out of sight.
 *
 * @param watching true for the signs of somebody who keeps an eye on the place, false for the warning before a raid
 * @param crew     whose habits and signature the marks show, or null
 */
record PendingMarks(int x, int y, int z, int stage, boolean named, boolean brute, UUID subject, long at, boolean watching, UUID crew) {
	/** A raid warning by nobody in particular. */
	PendingMarks(int x, int y, int z, int stage, boolean named, boolean brute, UUID subject, long at) {
		this(x, y, z, stage, named, brute, subject, at, false, null);
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putIntArray("Pos", new int[] {this.x, this.y, this.z});
		nbt.putInt("Stage", this.stage);
		nbt.putBoolean("Named", this.named);
		nbt.putBoolean("Brute", this.brute);
		PopulationGroup.putUuid(nbt, "Subject", this.subject);
		nbt.putLong("At", this.at);
		nbt.putBoolean("Watching", this.watching);
		PopulationGroup.putUuid(nbt, "Crew", this.crew);
		return nbt;
	}

	static PendingMarks fromNbt(NbtCompound nbt) {
		int[] pos = nbt.getIntArray("Pos");
		return pos.length != 3 ? null : new PendingMarks(pos[0], pos[1], pos[2], nbt.getInt("Stage"), nbt.getBoolean("Named"), nbt.getBoolean("Brute"),
				PopulationGroup.getUuid(nbt, "Subject"), nbt.getLong("At"), nbt.getBoolean("Watching"), PopulationGroup.getUuid(nbt, "Crew"));
	}
}
