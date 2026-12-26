package com.branrod.crossednomad.raid;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

import com.branrod.crossednomad.config.CrossedNomadConfig;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

/**
 * What one attack may do to one place, shared by everybody who takes part in it: where it ends, how much it may destroy,
 * who is busy with what, and how far its fires may eat. It reads the place through {@link Site} and changes nothing itself,
 * so a simulation and a live world follow the same rules.
 */
public final class RaidOperation {
	/** What there is to wreck, and how many blocks farther than something else they would walk to get at it. */
	public enum Want {
		BARRICADE(0.0D), DOOR(1.0D), WINDOW(4.0D), LIGHT(7.0D), CROPS(9.0D), FURNISHING(8.0D), WALL(13.0D);

		final double reluctance;

		Want(double reluctance) { this.reluctance = reluctance; }
	}

	/** The place as it is right now. */
	public interface Site {
		/** Null for whatever is none of their business: ground, trees, ore, chests, anything protected. */
		Want want(BlockPos pos);

		/** Whether this one could break it. What is beyond one of them may be easy for another. */
		boolean able(BlockPos pos);
	}

	/** What kind of attack it is: how violent, and how likely to bring fire. 1 is average. */
	public record Temper(double fury, double arson) {
		public static final Temper AVERAGE = new Temper(1.0D, 1.0D);
	}

	/** Wrecking for its own sake stops here; the rest is kept for getting at somebody who has walled themselves in. */
	private static final double WRECKING_SHARE = 0.75D;
	/** Walls are what makes a place worth repairing. */
	private static final double WALL_SHARE = 0.35D;
	private static final int DOWN = 6;
	private static final int UP = 14;
	private static final long CLAIM_TICKS = 900L;

	private final UUID id;
	private final BlockPos center;
	private final int radius;
	private final long openedAt;
	private int raiders;
	int maxBlocks;
	int broken;
	int walls;
	int breached;
	int maxFires;
	int lit;
	int spread;
	int maxBurned;
	int burned;
	boolean closed;
	long closedAt;
	private final double wreckerShare;
	private final Map<Long, Claim> claims = new HashMap<>();
	private final Map<Long, Want> targets = new HashMap<>();
	private final Set<Long> hopeless = new HashSet<>();

	private record Claim(UUID who, long until) {
	}

	public RaidOperation(UUID id, BlockPos center, int raiders, Temper temper, CrossedNomadConfig.RaidDestruction config, long now, RandomGenerator random) {
		this.id = id;
		this.center = center.toImmutable();
		this.radius = config.boundaryRadius;
		this.openedAt = now;
		this.raiders = raiders;
		this.wreckerShare = config.wreckerShare;
		this.maxBlocks = config.destructionEnabled ? (int) Math.min(config.maxBlocks, Math.round((config.baseBlocks + config.blocksPerRaider * raiders) * temper.fury())) : 0;
		boolean fire = config.destructionEnabled && config.arsonEnabled && random.nextDouble() < config.arsonChance * temper.arson();
		// A handful of raiders does not set a whole place alight.
		this.maxFires = fire ? Math.min(config.maxFires, 1 + raiders / 3) : 0;
		this.maxBurned = fire ? config.maxBurnedBlocks : 0;
	}

	private RaidOperation(NbtCompound nbt) {
		this.id = nbt.getUuid("Id");
		this.center = BlockPos.fromLong(nbt.getLong("Center"));
		this.radius = nbt.getInt("Radius");
		this.openedAt = nbt.getLong("Opened");
		this.wreckerShare = nbt.getDouble("Share");
		int[] counts = nbt.getIntArray("Counts");
		this.raiders = counts[0];
		this.maxBlocks = counts[1];
		this.broken = counts[2];
		this.walls = counts[3];
		this.breached = counts[4];
		this.maxFires = counts[5];
		this.lit = counts[6];
		this.maxBurned = counts[7];
		this.burned = counts[8];
		this.spread = counts.length > 9 ? counts[9] : 0;
		this.closed = nbt.getBoolean("Closed");
		this.closedAt = nbt.getLong("ClosedAt");
	}

	public UUID id() { return this.id; }
	public BlockPos center() { return this.center; }
	public int radius() { return this.radius; }
	public long openedAt() { return this.openedAt; }
	public int maxBlocks() { return this.maxBlocks; }
	public int broken() { return this.broken; }
	public int breached() { return this.breached; }
	public int maxFires() { return this.maxFires; }
	public int lit() { return this.lit; }
	public int spread() { return this.spread; }
	public int maxBurned() { return this.maxBurned; }
	public int burned() { return this.burned; }
	public boolean closed() { return this.closed; }

	/** The farthest corner anybody looks at, for scanning. */
	BlockPos low() { return this.center.add(-this.radius, -DOWN, -this.radius); }
	BlockPos high() { return this.center.add(this.radius, UP, this.radius); }

	public boolean inside(BlockPos pos) {
		long dx = pos.getX() - this.center.getX();
		long dz = pos.getZ() - this.center.getZ();
		int dy = pos.getY() - this.center.getY();
		return dx * dx + dz * dz <= (long) this.radius * this.radius && dy >= -DOWN && dy <= UP;
	}

	// ---------------------------------------------------------------- wrecking

	private int wreckable() { return (int) Math.round(this.maxBlocks * WRECKING_SHARE); }
	private int wrecked() { return this.broken - this.breached; }

	public boolean wrecking() { return !this.closed && wrecked() < wreckable() && this.broken < this.maxBlocks; }

	/** Whether another block may go so that somebody gets through. */
	public boolean mayBreach() { return !this.closed && this.broken < this.maxBlocks; }

	void recordBreach() {
		this.broken++;
		this.breached++;
	}

	/** How many of them wreck things at the same time. The others keep looking for whoever lives here. */
	public int wreckers(int present) { return present <= 2 ? present : Math.max(1, (int) Math.round(present * this.wreckerShare)); }

	void found(BlockPos pos, Want want) {
		if (inside(pos) && !this.hopeless.contains(pos.asLong())) { this.targets.put(pos.asLong(), want); }
	}

	boolean knowsTargets() { return !this.targets.isEmpty(); }

	/**
	 * The best thing for this one to go for, or null. Nobody goes where somebody else is already at it, and they rather
	 * spread along the front than crowd at one window.
	 */
	public BlockPos pick(UUID who, double x, double y, double z, Site site, long now) {
		if (!wrecking()) { return null; }
		this.claims.values().removeIf(claim -> claim.until() < now || claim.who().equals(who));
		if (wrecked() + this.claims.size() >= wreckable()) { return null; }
		BlockPos best = null;
		double least = Double.MAX_VALUE;
		boolean spareWalls = this.walls >= Math.round(this.maxBlocks * WALL_SHARE);
		for (Iterator<Map.Entry<Long, Want>> iterator = this.targets.entrySet().iterator(); iterator.hasNext();) {
			Map.Entry<Long, Want> entry = iterator.next();
			if (this.claims.containsKey(entry.getKey()) || spareWalls && entry.getValue() == Want.WALL) { continue; }
			BlockPos pos = BlockPos.fromLong(entry.getKey());
			double dx = pos.getX() + 0.5D - x;
			double dy = pos.getY() - y;
			double dz = pos.getZ() + 0.5D - z;
			double cost = Math.sqrt(dx * dx + dy * dy * 4.0D + dz * dz) + entry.getValue().reluctance;
			for (long taken : this.claims.keySet()) {
				if (BlockPos.fromLong(taken).getSquaredDistance(pos) < 9.0D) { cost += 4.0D; }
			}
			if (cost >= least) { continue; }
			if (site.want(pos) != entry.getValue()) {
				iterator.remove();
				continue;
			}
			if (!site.able(pos)) { continue; }
			least = cost;
			best = pos;
		}
		if (best != null) { this.claims.put(best.asLong(), new Claim(who, now + CLAIM_TICKS)); }
		return best;
	}

	public boolean claimedBy(UUID who, BlockPos pos, long now) {
		Claim claim = this.claims.get(pos.asLong());
		return claim != null && claim.who().equals(who) && claim.until() >= now;
	}

	public void release(UUID who) { this.claims.values().removeIf(claim -> claim.who().equals(who)); }

	/** Nobody gets there. They leave it alone for the rest of the attack. */
	public void giveUp(UUID who, BlockPos pos) {
		release(who);
		this.targets.remove(pos.asLong());
		this.hopeless.add(pos.asLong());
	}

	/** Things change while a place is taken apart, so now and then they look at everything again. */
	void reconsider() { this.hopeless.clear(); }

	/** Asked again right before the block goes. */
	public boolean mayBreak(UUID who, BlockPos pos, long now) { return wrecking() && inside(pos) && claimedBy(who, pos, now); }

	public void wrecked(UUID who, BlockPos pos, Want want) {
		this.broken++;
		if (want == Want.WALL) { this.walls++; }
		this.targets.remove(pos.asLong());
		release(who);
	}

	// ---------------------------------------------------------------- fire

	public boolean mayLight() { return !this.closed && this.lit < this.maxFires && fires() && this.burned < this.maxBurned; }
	public boolean mayBurn(BlockPos pos) { return this.burned < this.maxBurned && inside(pos); }
	/** Lit and spread together stay below twice what may be lit, so a fire that moves on uses up what is left for others. */
	private boolean fires() { return this.lit + this.spread < this.maxFires * 2; }
	public boolean maySpread(BlockPos pos) { return fires() && this.burned < this.maxBurned && inside(pos); }
	void recordFire() { this.lit++; }
	void recordSpread() { this.spread++; }

	void recordBurned(BlockPos pos) {
		this.burned++;
		this.targets.remove(pos.asLong());
	}

	/** They are back at it. What was done before still counts. */
	void resume() { this.closed = false; }

	void close(long now) {
		if (this.closed) { return; }
		this.closed = true;
		this.closedAt = now;
		this.claims.clear();
		this.targets.clear();
		this.hopeless.clear();
	}

	NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putUuid("Id", this.id);
		nbt.putLong("Center", this.center.asLong());
		nbt.putInt("Radius", this.radius);
		nbt.putLong("Opened", this.openedAt);
		nbt.putDouble("Share", this.wreckerShare);
		nbt.putIntArray("Counts", new int[] {this.raiders, this.maxBlocks, this.broken, this.walls, this.breached, this.maxFires, this.lit, this.maxBurned, this.burned, this.spread});
		nbt.putBoolean("Closed", this.closed);
		nbt.putLong("ClosedAt", this.closedAt);
		return nbt;
	}

	static RaidOperation fromNbt(NbtCompound nbt) {
		return nbt.containsUuid("Id") && nbt.getIntArray("Counts").length >= 9 ? new RaidOperation(nbt) : null;
	}
}
