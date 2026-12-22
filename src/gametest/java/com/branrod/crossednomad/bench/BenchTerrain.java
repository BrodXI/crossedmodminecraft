package com.branrod.crossednomad.bench;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Seeded heightmap arenas. Local coordinates; {@code top[x][z]} is the walkable feet height or VOID. */
final class BenchTerrain {
	enum Kind { FLAT, STAIRS_DOWN, STAIRS_UP, HILLS, MOUNTAIN_DOWN, FOREST, PASSAGES, RUINS, CANOPY }

	static final int LENGTH = 144;
	static final int WIDTH = 64;
	static final int VOID = Integer.MIN_VALUE;
	private static final int MARGIN = 3;

	final Kind kind;
	final int[][] top = new int[LENGTH][WIDTH];
	/** Trunk or wall height standing on the column; zero is open. */
	final int[][] obstacle = new int[LENGTH][WIDTH];
	private final Random random;

	BenchTerrain(Kind kind, long seed) {
		this.kind = kind;
		this.random = new Random(seed);
		double phaseA = this.random.nextDouble() * 50.0D;
		double phaseB = this.random.nextDouble() * 50.0D;
		for (int x = 0; x < LENGTH; x++) {
			for (int z = 0; z < WIDTH; z++) {
				double noise = 2.6D * Math.sin((x + phaseA) / 6.1D) * Math.cos((z + phaseB) / 7.3D)
						+ 1.5D * Math.sin((x * 0.7D + z + phaseB) / 3.7D)
						+ 0.7D * Math.cos((x - z * 1.3D + phaseA) / 2.3D);
				this.top[x][z] = switch (kind) {
					case FLAT, PASSAGES, RUINS -> 20;
					case FOREST -> 20 + (int) Math.round(noise * 0.35D);
					case HILLS -> 20 + (int) Math.round(noise);
					// A run of one- and two-deep treads, then a landing, repeated.
					case STAIRS_DOWN -> 60 - stairs(x);
					case STAIRS_UP -> 10 + stairs(x);
					case MOUNTAIN_DOWN -> 70 - (int) Math.round(Math.max(0, x - 12) * 0.42D - noise * 0.8D);
					case CANOPY -> VOID;
				};
			}
		}
		switch (kind) {
			case FOREST -> scatterTrunks(0.055D, 5);
			case RUINS -> ruins();
			case PASSAGES -> passages();
			case CANOPY -> canopy();
			default -> { }
		}
	}

	private static int stairs(int x) {
		int steps = 0;
		for (int i = 12; i <= x; i++) {
			int phase = (i - 12) % 28;
			if (phase < 12 || phase >= 12 && phase < 22 && phase % 2 == 0) {
				steps++;
			}
		}
		return steps;
	}

	private void scatterTrunks(double density, int height) {
		for (int x = 6; x < LENGTH - 2; x++) {
			for (int z = 1; z < WIDTH - 1; z++) {
				if (this.random.nextDouble() < density && !nearObstacle(x, z)) {
					this.obstacle[x][z] = height;
				}
			}
		}
	}

	private boolean nearObstacle(int x, int z) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (this.obstacle[x + dx][z + dz] > 0) {
					return true;
				}
			}
		}
		return false;
	}

	/** Wall fragments, pillars and one-block rubble the actor may either hop or round. */
	private void ruins() {
		for (int i = 0; i < 95; i++) {
			int x = 8 + this.random.nextInt(LENGTH - 16);
			int z = 2 + this.random.nextInt(WIDTH - 12);
			int length = 1 + this.random.nextInt(7);
			boolean alongX = this.random.nextBoolean();
			int height = this.random.nextInt(3) == 0 ? 3 : 1;
			for (int k = 0; k < length; k++) {
				int wx = Math.min(LENGTH - 2, alongX ? x + k : x);
				int wz = Math.min(WIDTH - 2, alongX ? z : z + k);
				if (height == 1) {
					this.top[wx][wz] = 21;
				} else {
					this.obstacle[wx][wz] = 3;
				}
			}
		}
	}

	/** Full-width walls every nine blocks, each with a single one-wide doorway. */
	private void passages() {
		for (int x = 14; x < LENGTH - 6; x += 9) {
			int door = 20 + this.random.nextInt(24);
			for (int z = 0; z < WIDTH; z++) {
				if (z != door) {
					this.obstacle[x][z] = 4;
				}
			}
		}
	}

	/** Elevated leaf crowns 1-2 block gaps apart along a wandering corridor, over a deep drop. */
	private void canopy() {
		int z = WIDTH / 2;
		int x = 2;
		int y = 34;
		boolean first = true;
		while (x < LENGTH - 10) {
			int half = 2 + this.random.nextInt(2);
			int length = first ? 12 : 4 + this.random.nextInt(4);
			for (int cx = x; cx < x + length; cx++) {
				for (int cz = z - half; cz <= z + half; cz++) {
					boolean corner = (cx == x || cx == x + length - 1) && Math.abs(cz - z) == half;
					if (!corner || first) {
						this.top[cx][cz] = y;
					}
				}
			}
			x += length + 1 + this.random.nextInt(2);
			z = Math.max(8, Math.min(WIDTH - 9, z + this.random.nextInt(5) - 2));
			y = Math.max(31, Math.min(37, y + this.random.nextInt(3) - 1));
			first = false;
		}
	}

	private static final int CLEAR_HEIGHT = 64;

	void build(ServerWorld world, BlockPos origin) {
		forEachChunk(origin, (cx, cz) -> {
			world.setChunkForced(cx, cz, true);
			world.getChunk(cx, cz);
		});
		BlockState leaves = Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
		int flags = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
		BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int x = 0; x < LENGTH; x++) {
			for (int z = 0; z < WIDTH; z++) {
				int feet = this.top[x][z];
				// The world outlives a run: another seed's hills or walls must not show through.
				for (int y = 0; y < CLEAR_HEIGHT; y++) {
					if (!world.getBlockState(set(pos, origin, x, y, z)).isAir()) {
						world.setBlockState(pos, Blocks.AIR.getDefaultState(), flags);
					}
				}
				if (this.kind == Kind.CANOPY) {
					world.setBlockState(set(pos, origin, x, 9, z), Blocks.STONE.getDefaultState(), flags);
				}
				if (feet == VOID) {
					continue;
				}
				BlockState body = this.kind == Kind.CANOPY ? leaves : Blocks.STONE.getDefaultState();
				int depth = this.kind == Kind.CANOPY ? 1 : 5;
				for (int y = feet - depth; y < feet; y++) {
					boolean surface = y == feet - 1 && this.kind != Kind.CANOPY;
					world.setBlockState(set(pos, origin, x, y, z),
							surface ? Blocks.GRASS_BLOCK.getDefaultState() : body, flags);
				}
				for (int h = 0; h < this.obstacle[x][z]; h++) {
					world.setBlockState(set(pos, origin, x, feet + h, z), this.kind == Kind.FOREST
							? Blocks.OAK_LOG.getDefaultState() : Blocks.STONE_BRICKS.getDefaultState(), flags);
				}
			}
		}
		if (this.kind == Kind.FOREST) {
			for (int x = 2; x < LENGTH - 2; x++) {
				for (int z = 2; z < WIDTH - 2; z++) {
					if (this.obstacle[x][z] == 0) {
						continue;
					}
					int crown = this.top[x][z] + this.obstacle[x][z] - 1;
					for (int dx = -2; dx <= 2; dx++) {
						for (int dz = -2; dz <= 2; dz++) {
							for (int dy = 0; dy <= 2; dy++) {
								if (Math.abs(dx) + Math.abs(dz) > (dy == 2 ? 1 : 3)) {
									continue;
								}
								set(pos, origin, x + dx, crown + dy, z + dz);
								if (world.getBlockState(pos).isAir()) {
									world.setBlockState(pos, leaves, flags);
								}
							}
						}
					}
				}
			}
		}
	}

	private static BlockPos.Mutable set(BlockPos.Mutable pos, BlockPos origin, int x, int y, int z) {
		return pos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
	}

	void unforce(ServerWorld world, BlockPos origin) {
		forEachChunk(origin, (cx, cz) -> world.setChunkForced(cx, cz, false));
	}

	private interface ChunkVisitor { void visit(int x, int z); }

	private static void forEachChunk(BlockPos origin, ChunkVisitor visitor) {
		for (int cx = (origin.getX() >> 4) - 2; cx <= (origin.getX() + LENGTH >> 4) + 2; cx++) {
			for (int cz = (origin.getZ() >> 4) - 2; cz <= (origin.getZ() + WIDTH >> 4) + 2; cz++) {
				visitor.visit(cx, cz);
			}
		}
	}

	boolean open(int x, int z) {
		return x >= MARGIN && z >= MARGIN && x < LENGTH - MARGIN && z < WIDTH - MARGIN
				&& this.top[x][z] != VOID && this.obstacle[x][z] == 0;
	}

	/** Nearest open column to a requested point. */
	int[] nearestOpen(int x, int z) {
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		boolean[][] seen = new boolean[LENGTH][WIDTH];
		x = Math.max(0, Math.min(LENGTH - 1, x));
		z = Math.max(0, Math.min(WIDTH - 1, z));
		queue.add(new int[] {x, z});
		seen[x][z] = true;
		while (!queue.isEmpty()) {
			int[] at = queue.poll();
			if (open(at[0], at[1])) {
				return at;
			}
			for (int[] d : new int[][] {{1, 0}, {0, 1}, {0, -1}, {-1, 0}}) {
				int nx = at[0] + d[0];
				int nz = at[1] + d[1];
				if (nx >= 0 && nz >= 0 && nx < LENGTH && nz < WIDTH && !seen[nx][nz]) {
					seen[nx][nz] = true;
					queue.add(new int[] {nx, nz});
				}
			}
		}
		throw new IllegalStateException("arena has no open column");
	}

	double[] startStand(int index, Random random) {
		int[] at = index == 0 ? nearestOpen(5, WIDTH / 2)
				: nearestOpen(4 + index % 6, WIDTH / 2 - 16 + index / 6 * 2);
		return new double[] {at[0] + 0.5D, this.top[at[0]][at[1]], at[1] + 0.5D};
	}

	/** Shortest eight-connected human route; canopy columns may be linked across a short jump. */
	List<int[]> route(int[] from, int[] to) {
		double[][] cost = new double[LENGTH][WIDTH];
		int[][] parent = new int[LENGTH][WIDTH];
		for (double[] row : cost) {
			Arrays.fill(row, Double.POSITIVE_INFINITY);
		}
		PriorityQueue<double[]> queue = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
		cost[from[0]][from[1]] = 0.0D;
		parent[from[0]][from[1]] = -1;
		queue.add(new double[] {0.0D, from[0], from[1]});
		int reach = this.kind == Kind.CANOPY ? 3 : 1;
		while (!queue.isEmpty()) {
			double[] entry = queue.poll();
			int x = (int) entry[1];
			int z = (int) entry[2];
			if (x == to[0] && z == to[1]) {
				List<int[]> path = new ArrayList<>();
				for (int key = x * WIDTH + z; key >= 0; key = parent[key / WIDTH][key % WIDTH]) {
					path.add(new int[] {key / WIDTH, key % WIDTH});
				}
				Collections.reverse(path);
				return path;
			}
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					int nx = x + dx;
					int nz = z + dz;
					if (dx == 0 && dz == 0 || !open(nx, nz)) {
						continue;
					}
					int rise = this.top[nx][nz] - this.top[x][z];
					boolean hop = Math.abs(dx) > 1 || Math.abs(dz) > 1;
					if (rise > 1 || rise < -3 || hop && dx != 0 && dz != 0) {
						continue;
					}
					if (!hop && dx != 0 && dz != 0 && (!open(x + dx, z) || !open(x, z + dz)
							|| this.top[x + dx][z] > this.top[x][z] + 1 || this.top[x][z + dz] > this.top[x][z] + 1)) {
						continue;
					}
					double next = cost[x][z] + Math.hypot(dx, dz) + (hop ? 1.5D : 0.0D) + Math.abs(rise) * 0.3D;
					if (next < cost[nx][nz] - 1.0e-9D) {
						cost[nx][nz] = next;
						parent[nx][nz] = x * WIDTH + z;
						queue.add(new double[] {next + Math.hypot(nx - to[0], nz - to[1]), nx, nz});
					}
				}
			}
		}
		return List.of();
	}

	void writeMap(Path path) throws IOException {
		try (BufferedWriter out = Files.newBufferedWriter(path)) {
			for (int x = 0; x < LENGTH; x++) {
				StringBuilder row = new StringBuilder();
				for (int z = 0; z < WIDTH; z++) {
					row.append(z == 0 ? "" : ",").append(this.top[x][z] == VOID ? -999 : this.top[x][z])
							.append(':').append(this.obstacle[x][z]);
				}
				out.write(row.append('\n').toString());
			}
		}
	}
}
