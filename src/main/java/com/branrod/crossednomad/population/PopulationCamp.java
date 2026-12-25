package com.branrod.crossednomad.population;

import java.util.UUID;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** The place a crew lives at, or camps at before an attack. The record exists long before anybody comes near enough to see it. */
public final class PopulationCamp {
	/** The group it belongs to. */
	UUID owner;
	/** Put up near somebody's base to prepare an attack, rather than to live in. */
	boolean siege;
	double x;
	double z;
	/** Once it stands: the middle, on top of the ground. */
	int y;
	Direction facing = Direction.SOUTH;
	boolean built;
	/** Nobody belongs here any more. What stands stays standing. */
	boolean abandoned;
	long nextPartyAt;
	CampRoutine.Mood mood = CampRoutine.Mood.EVERYDAY;
	long moodUntil;
	/** Finds brought home that nobody has put away yet. */
	int hauls;
	/** How often the land here turned out to have no room for a camp. */
	int refused;
	/** What is kept here. It stays when they leave, for whoever comes next. */
	double food;
	double supplies;
	/** Days it has gone without the wood, rope and cloth that keep it standing. */
	double neglect;
	/** Patches of land the last parties found empty, and until when nobody goes there again. */
	final java.util.Map<Long, Long> barren = new java.util.LinkedHashMap<>();

	PopulationCamp(UUID owner, boolean siege, double x, double z) {
		this.owner = owner;
		this.siege = siege;
		this.x = x;
		this.z = z;
	}

	public UUID owner() { return this.owner; }
	public boolean siege() { return this.siege; }
	public boolean built() { return this.built; }
	public boolean abandoned() { return this.abandoned; }
	public Direction facing() { return this.facing; }
	public CampRoutine.Mood mood() { return this.mood; }
	public double food() { return this.food; }
	public double supplies() { return this.supplies; }
	public double x() { return this.x; }
	public double z() { return this.z; }
	/** The middle of the standing camp. */
	public BlockPos middle() { return new BlockPos((int) this.x, this.y, (int) this.z); }

	double distanceSquared(double px, double pz) {
		double dx = this.x - px;
		double dz = this.z - pz;
		return dx * dx + dz * dz;
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Owner", this.owner);
		nbt.putBoolean("Siege", this.siege);
		nbt.putDouble("X", this.x);
		nbt.putInt("Y", this.y);
		nbt.putDouble("Z", this.z);
		nbt.putByte("Facing", (byte) this.facing.getHorizontal());
		nbt.putBoolean("Built", this.built);
		nbt.putBoolean("Abandoned", this.abandoned);
		nbt.putLong("NextParty", this.nextPartyAt);
		nbt.putByte("Mood", (byte) this.mood.ordinal());
		nbt.putLong("MoodUntil", this.moodUntil);
		nbt.putByte("Hauls", (byte) this.hauls);
		nbt.putByte("Refused", (byte) this.refused);
		nbt.putDouble("Food", this.food);
		nbt.putDouble("Supplies", this.supplies);
		nbt.putDouble("Neglect", this.neglect);
		nbt.putLongArray("Barren", this.barren.entrySet().stream().flatMapToLong(entry -> java.util.stream.LongStream.of(entry.getKey(), entry.getValue())).toArray());
		return nbt;
	}

	static PopulationCamp fromNbt(NbtCompound nbt) {
		if (!nbt.containsUuid("Owner")) { return null; }
		PopulationCamp camp = new PopulationCamp(nbt.getUuid("Owner"), nbt.getBoolean("Siege"), nbt.getDouble("X"), nbt.getDouble("Z"));
		camp.y = nbt.getInt("Y");
		camp.facing = Direction.fromHorizontal(nbt.getByte("Facing"));
		camp.built = nbt.getBoolean("Built");
		camp.abandoned = nbt.getBoolean("Abandoned");
		camp.nextPartyAt = nbt.getLong("NextParty");
		camp.mood = CampRoutine.Mood.read(nbt.getByte("Mood"));
		camp.moodUntil = nbt.getLong("MoodUntil");
		camp.hauls = nbt.getByte("Hauls");
		camp.refused = nbt.getByte("Refused");
		camp.food = nbt.getDouble("Food");
		camp.supplies = nbt.getDouble("Supplies");
		camp.neglect = nbt.getDouble("Neglect");
		long[] barren = nbt.getLongArray("Barren");
		for (int i = 0; i + 1 < barren.length; i += 2) { camp.barren.put(barren[i], barren[i + 1]); }
		return camp;
	}
}
