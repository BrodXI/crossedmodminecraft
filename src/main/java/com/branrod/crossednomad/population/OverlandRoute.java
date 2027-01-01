package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * The way round lakes, cliffs and ravines for a band that walks farther than vanilla can search. It only looks at the
 * surface, one block to a step, and only says where to go next: every stretch is still walked by the traversal goal,
 * which checks it for itself.
 */
final class OverlandRoute {
	/** Not loaded, or nothing to stand on. */
	static final int NOWHERE = Integer.MIN_VALUE;
	static final int MAX_LOOKED_AT = 60000;
	/** A good way soon is worth more than the very best one. */
	private static final double HASTE = 1.3D;
	/** Swimming works, but it is slow, and climbing out is where they get stuck. */
	private static final double SWIM = 8.0D;
	private static final double BANK = 12.0D;
	private static final int MAX_DROP = 3;
	/** In a crowd somebody always gets pushed. */
	private static final double BRINK = 4.0D;
	/** Where being pushed means tumbling on to the bottom of something. */
	private static final double ABYSS = 15.0D;
	private static final int DEEP = 7;
	/** Falling into water is no harm, if it is not at the bottom of a pit. */
	private static final int SPLASH = 8;
	/** The place itself may be walled in or under a roof. That is for the raid to deal with. */
	private static final double NEAR = 16.0D;
	/** On top of a cliff above it or at the foot of one below it nobody is there yet. */
	static final int LEVEL = 8;
	/** How much longer to look for a way to that height. Up a tower there may be none, and right below it is as good as it gets. */
	private static final int LOOK_ON = 20000;
	/** A way that ends early has to be worth walking. */
	private static final double WORTHWHILE = 12.0D;
	/** Whoever gets this far is not shut in. */
	private static final int AWAY = 48;

	interface Land {
		/** Height of the feet of somebody standing or swimming here, or {@link #NOWHERE}. Swimmers' feet are in the topmost water. */
		int height(int x, int z);

		boolean water(int x, int z);

		/** Extra cost of coming through here, for places that did not work before. */
		default double trouble(int x, int z) { return 0.0D; }
	}

	record Step(int x, int y, int z) {
		double distanceSquared(double px, double pz) {
			double dx = this.x + 0.5D - px;
			double dz = this.z + 0.5D - pz;
			return dx * dx + dz * dz;
		}
	}

	private record Open(long at, double estimate) {
	}

	private static final int[][] WAYS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

	final List<Step> steps;
	/** Whether it goes all the way, or only as far as the land let it. */
	final boolean complete;
	private int reached;

	private OverlandRoute(List<Step> steps, boolean complete) {
		this.steps = steps;
		this.complete = complete;
	}

	/** Returns null if there is no way that leads any closer. */
	static OverlandRoute find(Land land, int fromX, int fromZ, int toX, int toZ) {
		Search search = new Search(land, fromX, fromZ, toX, toZ);
		search.advance(MAX_LOOKED_AT);
		return search.result();
	}

	/** Looking for a way, a little every tick: the whole of it takes longer than a tick may. */
	static final class Search {
		private final Land land;
		private final int toX;
		private final int toZ;
		private final int toY;
		private final Long2DoubleOpenHashMap cost = new Long2DoubleOpenHashMap();
		private final Long2DoubleOpenHashMap edges = new Long2DoubleOpenHashMap();
		private final Long2LongOpenHashMap before = new Long2LongOpenHashMap();
		private final PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.estimate, b.estimate));
		private final long start;
		private final double first;
		private long nearest;
		private double nearestLeft;
		private int looked;
		private boolean there;
		/** The first place right above or below it, and how many had been looked at by then. */
		private long beside;
		private int besideAt = MAX_LOOKED_AT;

		Search(Land land, int fromX, int fromZ, int toX, int toZ) {
			this.land = land;
			this.toX = toX;
			this.toZ = toZ;
			this.toY = land.height(toX, toZ);
			this.start = key(fromX, fromZ);
			this.first = left(fromX, fromZ, toX, toZ);
			this.nearest = this.start;
			this.nearestLeft = this.first;
			this.cost.defaultReturnValue(Double.MAX_VALUE);
			this.edges.defaultReturnValue(-1.0D);
			if (land.height(fromX, fromZ) == NOWHERE) { return; }
			this.cost.put(this.start, 0.0D);
			this.open.add(new Open(this.start, this.first * HASTE));
		}

		/** Returns true once there is nothing more to look at. */
		boolean advance(int places) {
			for (int i = 0; i < places && !done(); i++) { look(); }
			return done();
		}

		private double edge(int x, int z) {
			long at = key(x, z);
			double edge = this.edges.get(at);
			if (edge < 0.0D) {
				edge = OverlandRoute.edge(this.land, x, z);
				this.edges.put(at, edge);
			}
			return edge;
		}

		private boolean done() { return this.there || this.open.isEmpty() || this.looked >= Math.min(MAX_LOOKED_AT, this.besideAt + LOOK_ON); }

		private void look() {
			Open next = this.open.poll();
			int x = x(next.at);
			int z = z(next.at);
			double spent = this.cost.get(next.at);
			double left = left(x, z, this.toX, this.toZ);
			if (next.estimate > spent + left * HASTE + 1.0E-6D) { return; }
			this.looked++;
			if (left < this.nearestLeft) {
				this.nearest = next.at;
				this.nearestLeft = left;
			}
			int y = this.land.height(x, z);
			if (left <= NEAR) {
				if (this.toY == NOWHERE || Math.abs(y - this.toY) <= LEVEL) {
					this.nearest = next.at;
					this.there = true;
					return;
				}
				if (this.besideAt == MAX_LOOKED_AT) {
					this.beside = next.at;
					this.besideAt = this.looked;
				}
			}
			boolean wet = this.land.water(x, z);
			for (int[] way : WAYS) {
				int nx = x + way[0];
				int nz = z + way[1];
				double step = step(this.land, y, wet, nx, nz);
				if (step < 0.0D) { continue; }
				boolean across = way[0] != 0 && way[1] != 0;
				// Around a corner only if there is room on both sides of it.
				if (across && (step(this.land, y, wet, nx, z) < 0.0D || step(this.land, y, wet, x, nz) < 0.0D)) { continue; }
				double total = spent + step * (across ? 1.4142D : 1.0D) + this.land.trouble(nx, nz) + edge(nx, nz);
				long at = key(nx, nz);
				if (total >= this.cost.get(at)) { continue; }
				this.cost.put(at, total);
				this.before.put(at, next.at);
				this.open.add(new Open(at, total + left(nx, nz, this.toX, this.toZ) * HASTE));
			}
		}

		OverlandRoute result() {
			if (!this.there && this.besideAt < MAX_LOOKED_AT) {
				this.nearest = this.beside;
				this.there = true;
			}
			if (!this.there && this.first - this.nearestLeft < WORTHWHILE) { return null; }
			List<Step> steps = new ArrayList<>();
			for (long at = this.nearest; at != this.start; at = this.before.get(at)) { steps.add(new Step(x(at), this.land.height(x(at), z(at)), z(at))); }
			java.util.Collections.reverse(steps);
			return steps.isEmpty() ? null : new OverlandRoute(steps, this.there);
		}
	}

	/** What it is worth to stay away from here because of what is beside it: a sheer drop, or a side so steep that nobody stops on it. */
	static double edge(Land land, int x, int z) {
		int y = land.height(x, z);
		double worst = 0.0D;
		for (int i = 0; i < 4; i++) {
			for (int out = 1; out <= 3; out++) {
				int bx = x + WAYS[i][0] * out;
				int bz = z + WAYS[i][1] * out;
				int beside = land.height(bx, bz);
				if (beside == NOWHERE) { break; }
				int down = y - beside;
				if (down <= MAX_DROP + 2 * (out - 1) || down <= SPLASH && land.water(bx, bz)) { continue; }
				if (down > DEEP) { return ABYSS; }
				worst = BRINK;
			}
		}
		return worst;
	}

	/** Whether nobody can walk away from here: down in a pit, or up on a rock with sheer sides. */
	static boolean shutIn(Land land, int x, int z) {
		LongOpenHashSet seen = new LongOpenHashSet();
		LongArrayList open = new LongArrayList();
		seen.add(key(x, z));
		open.add(key(x, z));
		while (!open.isEmpty()) {
			// The last one first: straight away from here where the land is open.
			long at = open.removeLong(open.size() - 1);
			int ax = x(at);
			int az = z(at);
			if (Math.max(Math.abs(ax - x), Math.abs(az - z)) >= AWAY) { return false; }
			int y = land.height(ax, az);
			if (y == NOWHERE) { continue; }
			for (int i = 0; i < 4; i++) {
				int nx = ax + WAYS[i][0];
				int nz = az + WAYS[i][1];
				if (step(land, y, false, nx, nz) >= 0.0D && seen.add(key(nx, nz))) { open.add(key(nx, nz)); }
			}
		}
		return true;
	}

	/** What this step costs, or less than nothing if nobody can take it. */
	private static double step(Land land, int y, boolean wet, int nx, int nz) {
		int ny = land.height(nx, nz);
		if (ny == NOWHERE) { return -1.0D; }
		boolean toWater = land.water(nx, nz);
		int up = ny - y;
		if (up > 1 || -up > MAX_DROP) { return -1.0D; }
		return (toWater ? SWIM : 1.0D) + (wet != toWater ? BANK : 0.0D) + (up == 0 ? 0.0D : up > 0 ? 0.4D : -up * 0.3D);
	}

	/** The next place to head for: a bit along the way from where they are now. */
	Step next(double x, double z, int ahead) {
		int best = this.reached;
		double closest = Double.MAX_VALUE;
		for (int i = this.reached; i < Math.min(this.steps.size(), this.reached + 48); i++) {
			double distance = this.steps.get(i).distanceSquared(x, z);
			if (distance < closest) {
				closest = distance;
				best = i;
			}
		}
		this.reached = best;
		return this.steps.get(Math.min(this.steps.size() - 1, best + ahead));
	}

	/** The place on it just past where they could get to. */
	Step past(double x, double z) {
		int best = this.reached;
		for (int i = this.reached; i < Math.min(this.steps.size(), this.reached + 48); i++) {
			if (this.steps.get(i).distanceSquared(x, z) <= this.steps.get(best).distanceSquared(x, z)) { best = i; }
		}
		return this.steps.get(Math.min(this.steps.size() - 1, best + 2));
	}

	/** Too far off it for it to be of any use. */
	boolean lost(double x, double z) { return next(x, z, 0).distanceSquared(x, z) > 14.0D * 14.0D; }

	boolean finished() { return this.reached >= this.steps.size() - 4; }

	private static double left(int x, int z, int toX, int toZ) {
		double dx = Math.abs(x - toX);
		double dz = Math.abs(z - toZ);
		return Math.max(dx, dz) + 0.4142D * Math.min(dx, dz);
	}

	private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
	private static int x(long key) { return (int) (key >> 32); }
	private static int z(long key) { return (int) key; }
}
