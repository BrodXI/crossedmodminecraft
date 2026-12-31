package com.branrod.crossednomad.population;

import java.util.UUID;

import java.util.List;

import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampSite;
import com.branrod.crossednomad.structure.Blueprint;
import com.branrod.crossednomad.structure.LegacyCamp;

import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** The place a crew lives at, or camps at before an attack. The record exists long before anybody comes near enough to see it. */
public final class PopulationCamp {
	/** The group it belongs to. */
	UUID owner;
	/** Put up near somebody's base to prepare an attack, rather than to live in. */
	boolean siege;
	double x;
	double z;
	/** Once there is a site: the middle, on top of the ground. */
	int y;
	Direction facing = Direction.SOUTH;
	/** There is a site for it out in the world. How much stands there is another matter, see {@link #plan}. */
	boolean built;
	/** Nobody belongs here any more. What stands stays standing. */
	boolean abandoned;
	/** They left because of lava on its ground. Nobody lives here or comes to look until that is gone. */
	boolean scorched;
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
	/** For a place nobody means to keep: when they move on. 0 while nobody has thought about it. */
	long until;
	/** Days it has gone without the wood, rope and cloth that keep it standing. */
	double neglect;
	/** Patches of land the last parties found empty, and until when nobody goes there again. */
	final java.util.Map<Long, Long> barren = new java.util.LinkedHashMap<>();
	/** What this camp is to become. Null for one that stands or falls as a whole, like all those from before they were built bit by bit. */
	CampPlan plan;
	/** All the work and material that has gone into it so far, in the measure of the plan. Never goes down. */
	double work;
	/** How much of the plan there is material for on the site. Always for whole phases, so nothing is left half done for want of wood. */
	double stocked;
	/** Work their hands are owed: time that has passed and has not been used yet. */
	double labour;
	/** Steps of the plan that are out there in the world. Whatever is worked but not placed appears once nobody looks, or is put up by hand. */
	final java.util.BitSet placed = new java.util.BitSet();
	/** Steps somebody has paid for and begun, with how many of their blocks are done. */
	final java.util.Map<Integer, Integer> begun = new java.util.LinkedHashMap<>();
	/** How the land lay when the site was marked out. */
	byte[] ground = {};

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
	public boolean scorched() { return this.scorched; }
	public Direction facing() { return this.facing; }
	public CampPlan plan() { return this.plan; }

	/** Everything that was meant to be here has been worked for. */
	public boolean finished() { return this.plan == null || this.work >= this.plan.total() - 1.0E-6D; }

	/** From 0 to 1. */
	public double progress() { return finished() ? 1.0D : Math.max(0.0D, this.work / this.plan.total()); }

	/** Whether this part stands out there, as far as anybody here knows. */
	public boolean has(CampPlan.Part part) {
		if (this.plan == null) { return this.built; }
		if (!this.built || !this.plan.parts().contains(part)) { return false; }
		for (CampPlan.Step step : this.plan.steps()) { if (step.part() == part && !this.placed.get(step.id())) { return false; } }
		return true;
	}

	/** A phase is one part of the plan, and is finished before the next one begins. */
	private List<CampPlan.Part> phases() { return this.plan.steps().stream().map(CampPlan.Step::part).distinct().toList(); }

	/** Where the phase ends that so much work is in the middle of. */
	double phaseEnd(double work) {
		double end = 0.0D;
		for (CampPlan.Part part : phases()) {
			end += share(part);
			if (end > work + 1.0E-6D) { return end; }
		}
		return end;
	}

	double share(CampPlan.Part part) { return this.plan.steps().stream().filter(step -> step.part() == part).mapToDouble(CampPlan.Step::share).sum(); }

	/** Whether anything of that part is out there already. */
	boolean started(CampPlan.Part part) {
		for (CampPlan.Step step : this.plan.steps()) { if (step.part() == part && (this.placed.get(step.id()) || this.begun.containsKey(step.id()))) { return true; } }
		return false;
	}

	/** As much work as makes whole phases, the nearest number of them. */
	void roundToPhase() {
		double end = phaseEnd(this.work);
		double start = 0.0D;
		for (CampPlan.Part part : phases()) {
			if (start + share(part) > this.work + 1.0E-6D) { break; }
			start += share(part);
		}
		this.work = this.work - start < end - this.work ? start : end;
		this.stocked = this.work;
	}

	/** The most that any one thing takes that nobody has begun yet. */
	double nextShare() {
		double most = 0.0D;
		for (CampPlan.Step step : this.plan.steps()) { if (!this.placed.get(step.id()) && !this.begun.containsKey(step.id())) { most = Math.max(most, step.share()); } }
		return most + 1.0E-6D;
	}

	/** Which phase they are at and how many there are, both from one, or null when everything stands. */
	public int[] phase() {
		CampPlan.Part stage = stage();
		return stage == null ? null : new int[] {phases().indexOf(stage) + 1, phases().size()};
	}

	/** What they are at, or null when it is finished. */
	public CampPlan.Part stage() {
		if (this.plan == null) { return null; }
		for (CampPlan.Step step : this.plan.steps()) { if (!this.placed.get(step.id())) { return step.part(); } }
		return null;
	}

	/** Work that is paid for and not to be seen yet, without the steps somebody has begun. */
	double credit() {
		if (this.plan == null) { return 0.0D; }
		double open = this.work;
		for (CampPlan.Step step : this.plan.steps()) { if (this.placed.get(step.id()) || this.begun.containsKey(step.id())) { open -= step.share(); } }
		return open;
	}

	/** What stands here, or is going to, on paper. */
	public Blueprint blueprint() { return this.plan == null ? LegacyCamp.OPEN : this.plan.blueprint(); }

	/** A point in the world, on the plan of this camp. */
	Vec3d onPlan(double px, double pz) { return CampLayout.unturn(px - (int) this.x, pz - (int) this.z, this.facing); }

	/** How far from the middle this camp goes. */
	int reach() { return blueprint().reach(); }

	/** Nothing anybody builds goes farther than this. */
	private static final double FARTHEST = 40.0D;

	/** Whether something is so near that the plan has to be asked. */
	private boolean around(double px, double pz) {
		double away = distanceSquared(px, pz);
		return this.built && away < FARTHEST * FARTHEST && (away < 18.0D * 18.0D || away < (reach() + 5.0D) * (reach() + 5.0D));
	}

	/** Not farther than this from its edge. The plan is only asked for when they are near, there may be hundreds of camps. */
	boolean beside(double px, double pz, double farther) {
		double away = distanceSquared(px, pz);
		return this.built && away < (FARTHEST + farther) * (FARTHEST + farther) && away < (reach() + farther) * (reach() + farther);
	}

	/** Behind the wall. */
	boolean inside(double px, double pz) {
		if (!around(px, pz)) { return false; }
		Vec3d at = onPlan(px, pz);
		return blueprint().inside(at.x, at.z);
	}

	/** Behind how many walls. */
	int depth(double px, double pz) {
		if (!around(px, pz)) { return 0; }
		Vec3d at = onPlan(px, pz);
		return blueprint().depth(at.x, at.z);
	}

	/** On ground that has been levelled for it, walls included. */
	boolean grounds(double px, double pz) {
		if (!around(px, pz)) { return false; }
		Vec3d at = onPlan(px, pz);
		return blueprint().grounds(at.x, at.z);
	}

	/** So close that the camp is in the way. */
	boolean near(double px, double pz) {
		if (!around(px, pz)) { return false; }
		Vec3d at = onPlan(px, pz);
		return blueprint().near(at.x, at.z);
	}

	/** Whether this very block is part of the camp, and still what it was put there as. */
	boolean owns(BlockPos pos, BlockState state) {
		return around(pos.getX(), pos.getZ()) && pos.getY() >= this.y && blueprint().expected(CampLayout.unturn(pos.subtract(middle()), this.facing)) == state.getBlock();
	}

	CampSite.Place place() { return new CampSite.Place(middle(), this.facing); }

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
		if (this.scorched) { nbt.putBoolean("Scorched", true); }
		if (this.until != 0L) { nbt.putLong("Until", this.until); }
		nbt.putLongArray("Barren", this.barren.entrySet().stream().flatMapToLong(entry -> java.util.stream.LongStream.of(entry.getKey(), entry.getValue())).toArray());
		if (this.plan != null) {
			nbt.put("Plan", this.plan.writeNbt());
			nbt.putDouble("Work", this.work);
			nbt.putDouble("Stocked", this.stocked);
			nbt.putDouble("Labour", this.labour);
			nbt.putByteArray("Placed", this.placed.toByteArray());
			nbt.putIntArray("Begun", this.begun.entrySet().stream().flatMapToInt(entry -> java.util.stream.IntStream.of(entry.getKey(), entry.getValue())).toArray());
			nbt.putByteArray("Ground", this.ground.clone());
		}
		return nbt;
	}

	static PopulationCamp fromNbt(NbtCompound nbt) {
		if (!nbt.containsUuid("Owner")) { return null; }
		PopulationCamp camp = new PopulationCamp(nbt.getUuid("Owner"), nbt.getBoolean("Siege"), nbt.getDouble("X"), nbt.getDouble("Z"));
		camp.y = nbt.getInt("Y");
		camp.facing = Direction.fromHorizontal(nbt.getByte("Facing"));
		camp.built = nbt.getBoolean("Built");
		camp.abandoned = nbt.getBoolean("Abandoned");
		camp.scorched = nbt.getBoolean("Scorched");
		camp.nextPartyAt = nbt.getLong("NextParty");
		camp.mood = CampRoutine.Mood.read(nbt.getByte("Mood"));
		camp.moodUntil = nbt.getLong("MoodUntil");
		camp.hauls = nbt.getByte("Hauls");
		camp.refused = nbt.getByte("Refused");
		camp.food = nbt.getDouble("Food");
		camp.supplies = nbt.getDouble("Supplies");
		camp.neglect = nbt.getDouble("Neglect");
		camp.until = nbt.getLong("Until");
		long[] barren = nbt.getLongArray("Barren");
		for (int i = 0; i + 1 < barren.length; i += 2) { camp.barren.put(barren[i], barren[i + 1]); }
		if (nbt.contains("Plan") && CampPlan.known(nbt.getCompound("Plan"))) {
			camp.plan = CampPlan.fromNbt(nbt.getCompound("Plan"));
			camp.work = nbt.getDouble("Work");
			camp.stocked = Math.max(camp.work, nbt.getDouble("Stocked"));
			camp.labour = nbt.getDouble("Labour");
			camp.placed.or(java.util.BitSet.valueOf(nbt.getByteArray("Placed")));
			int[] begun = nbt.getIntArray("Begun");
			for (int i = 0; i + 1 < begun.length; i += 2) { if (begun[i] >= 0 && begun[i] < camp.blueprint().steps().size()) { camp.begun.put(begun[i], begun[i + 1]); } }
			camp.ground = nbt.getByteArray("Ground").clone();
		}
		return camp;
	}
}
