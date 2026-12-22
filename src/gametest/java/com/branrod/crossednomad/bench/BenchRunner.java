package com.branrod.crossednomad.bench;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Scripted quarry with vanilla player kinematics: input acceleration, 0.546 ground and 0.91 air drag,
 * 0.08 gravity, 0.42 jumps, and collision-limited SELF movement. Positions are never assigned after spawn.
 */
final class BenchRunner {
	private static final double GROUND_DRAG = 0.6D * 0.91D;
	private final BenchTerrain terrain;
	private final double speed;
	private final int[] start;
	private final List<int[]> route = new ArrayList<>();
	private Vec3d velocity = Vec3d.ZERO;
	private int index;
	private int stuck;
	private boolean gapFlight;
	/** Sprint-jumping quarry: ground pace is a sprint, and every landing is another real jump. */
	private final boolean bounding;

	BenchRunner(BenchTerrain terrain, double speed, boolean erratic, double headStart, long seed) {
		this.terrain = terrain;
		this.bounding = speed > PursuitBenchmark.SPRINT + 0.01D;
		this.speed = this.bounding ? PursuitBenchmark.SPRINT : speed;
		Random random = new Random(seed * 17L + 3L);
		int middle = BenchTerrain.WIDTH / 2;
		int lateral = speed == 0.0D ? random.nextInt(21) - 10 : 0;
		this.start = terrain.nearestOpen(5 + (int) headStart, middle + lateral);
		int[] at = this.start;
		if (speed == 0.0D) {
			return;
		}
		if (!erratic) {
			int[] end = terrain.nearestOpen(BenchTerrain.LENGTH - 8, middle + random.nextInt(9) - 4);
			append(terrain.route(at, end));
			return;
		}
		// Unpredictable flight: short legs with sharp cuts, biased away from the pursuer's spawn.
		int guard = 0;
		while (this.route.size() < 160 && guard++ < 80) {
			double angle = (random.nextDouble() - 0.5D) * Math.PI * (random.nextInt(4) == 0 ? 2.0D : 1.15D);
			int length = 5 + random.nextInt(11);
			int[] next = terrain.nearestOpen(
					MathHelper.clamp(at[0] + (int) Math.round(Math.cos(angle) * length), 6, BenchTerrain.LENGTH - 7),
					MathHelper.clamp(at[1] + (int) Math.round(Math.sin(angle) * length), 6, BenchTerrain.WIDTH - 7));
			List<int[]> leg = terrain.route(at, next);
			if (leg.size() > 1) {
				append(leg);
				at = next;
			}
		}
	}

	private void append(List<int[]> leg) {
		for (int i = this.route.isEmpty() ? 0 : 1; i < leg.size(); i++) {
			this.route.add(leg.get(i));
		}
	}

	/** A void column between here and a rising crown is a gap jump, timed at the lip, not a step-up. */
	private boolean overVoid(double lx, double lz, Vec3d wish) {
		return this.terrain.top[MathHelper.floor(lx + wish.x * 0.9D)][MathHelper.floor(lz + wish.z * 0.9D)]
				== BenchTerrain.VOID;
	}

	void place(PlayerEntity player, BlockPos origin) {
		player.refreshPositionAndAngles(origin.getX() + this.start[0] + 0.5D,
				origin.getY() + this.terrain.top[this.start[0]][this.start[1]],
				origin.getZ() + this.start[1] + 0.5D, -90.0F, 0.0F);
		player.setOnGround(true);
	}

	void advance(PlayerEntity player, BlockPos origin, int tick) {
		player.age++;
		Vec3d pos = player.getPos();
		double lx = pos.x - origin.getX();
		double lz = pos.z - origin.getZ();
		while (this.index < this.route.size() - 1) {
			int[] node = this.route.get(this.index);
			if (Math.hypot(node[0] + 0.5D - lx, node[1] + 0.5D - lz) > 0.42D) {
				break;
			}
			this.index++;
		}
		Vec3d wish = Vec3d.ZERO;
		boolean jump = false;
		boolean gapJump = false;
		if (this.speed > 0.0D && this.index < this.route.size()) {
			int[] node = this.route.get(this.index);
			double dx = node[0] + 0.5D - lx;
			double dz = node[1] + 0.5D - lz;
			double length = Math.hypot(dx, dz);
			if (length > 0.05D) {
				wish = new Vec3d(dx / length, 0.0D, dz / length);
				int feet = MathHelper.floor(pos.y - origin.getY() + 0.01D);
				boolean rise = this.terrain.top[node[0]][node[1]] > feet && length < 1.45D && !overVoid(lx, lz, wish);
				// Take off with the feet at the lip: a human's latest reliable jump input.
				int aheadX = MathHelper.floor(lx + wish.x * 0.06D);
				int aheadZ = MathHelper.floor(lz + wish.z * 0.06D);
				boolean gap = this.terrain.top[aheadX][aheadZ] == BenchTerrain.VOID;
				gapJump = gap;
				jump = player.isOnGround() && (rise || gap || player.horizontalCollision);
			}
		}
		if (this.bounding && player.isOnGround() && wish != Vec3d.ZERO) {
			jump = true;
			gapJump = true;
		}
		player.setSprinting(this.speed > 0.25D);
		boolean grounded = player.isOnGround();
		double drag = grounded ? GROUND_DRAG : 0.91D;
		double acceleration = grounded ? this.speed * (1.0D - GROUND_DRAG) : 0.026D * 0.98D;
		double vy = jump ? 0.42D : this.velocity.y;
		Vec3d input = this.velocity.add(wish.multiply(acceleration));
		double horizontal = input.horizontalLength();
		if (jump && gapJump) {
			// LivingEntity.jump() while sprinting: the ordinary player impulse needed to clear a crown gap.
			input = input.add(wish.multiply(0.2D));
			horizontal = input.horizontalLength();
			this.gapFlight = true;
		} else if (grounded) {
			this.gapFlight = false;
		}
		// Air input steers but never exceeds the ground cap, so the quarry's pace is terrain independent.
		double cap = this.gapFlight ? 1.0D : Math.max(this.speed, 1.0e-6D);
		double scale = horizontal > cap ? cap / horizontal : 1.0D;
		Vec3d before = player.getPos();
		player.move(MovementType.SELF, new Vec3d(input.x * scale, vy, input.z * scale));
		Vec3d moved = player.getPos().subtract(before);
		if (wish != Vec3d.ZERO) {
			player.setYaw((float) (MathHelper.atan2(wish.z, wish.x) * 180.0D / Math.PI) - 90.0F);
		}
		double nextY = player.isOnGround() || moved.y == 0.0D ? 0.0D : vy;
		this.velocity = new Vec3d(moved.x * drag, (nextY - 0.08D) * 0.98D, moved.z * drag);
		// Skip an over-shot node instead of orbiting it.
		this.stuck = this.speed > 0.0D && moved.horizontalLength() < 0.03D ? this.stuck + 1 : 0;
		if (this.stuck > 15 && this.index < this.route.size() - 1) {
			this.index++;
			this.stuck = 0;
		}
	}
}
