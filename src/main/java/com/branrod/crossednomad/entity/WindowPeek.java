package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PaneBlock;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/**
 * Whoever has lost a player beside a house looks in at a window while they search. It is one more place to go to for the
 * search, reached by the ordinary traversal goal; nothing is built or broken for it.
 *
 * <p>Glass stops the sight of everybody who just walks past. Only whoever stands against it sees through, from there and no
 * farther to the side than a face against a window can see. Nothing tells them where a player is: they pick a window near
 * the place where they saw the player last.</p>
 */
public final class WindowPeek {
	record Window(BlockPos glass, Direction in) {
		/** Where the feet are. */
		BlockPos stand() { return this.glass.offset(this.in.getOpposite()).down(); }

		/** As close as the wall below lets anybody. */
		Vec3d place() { return Vec3d.ofBottomCenter(stand()).add(this.in.getOffsetX() * 0.15D, 0.0D, this.in.getOffsetZ() * 0.15D); }
	}

	private static final int REACH = 6;
	private static final double SOUGHT = 12.0D;
	/** At the place itself, or after having looked round there for a while. */
	private static final double THERE = 4.0D;
	private static final int LOOKED_ROUND = 100;
	private static final int SCAN_AGAIN = 80;
	private static final int PEEK_AGAIN = 600;
	private static final int WALK_LIMIT = 160;
	private static final int PATHS = 2;
	private static final double ARRIVED = 0.81D;
	private static final double STEP = 0.06D;
	private static final double SIDEWAYS = Math.cos(Math.toRadians(70.0D));

	/** One scan a tick for the whole server is enough. */
	private static World scannedWorld;
	private static long scannedAt;

	private final Crossed mob;
	private Window window;
	private int since;
	private int searching = -1;
	private int nextScan;
	private int looked = -1;
	private int until;

	WindowPeek(Crossed mob) { this.mob = mob; }

	/** Where the search goes next, or null if there is no window to look through. */
	public BlockPos stand() { return this.window == null ? null : this.window.stand(); }

	/** At the window, or shuffling up to it. */
	public boolean busy() { return this.window != null && (this.looked >= 0 || near(ARRIVED)); }

	Window window() { return this.window; }

	/** Every tick on the server, after the goals and before the look and move controls. */
	void tick() {
		if (this.window == null && this.searching < 0 && this.mob.getLastKnownTargetPos() == null) { return; }
		if (!(this.mob.getWorld() instanceof ServerWorld world) || !searches()) {
			stop();
			this.searching = -1;
			return;
		}
		if (this.searching < 0) { this.searching = this.mob.age; }
		if (this.window == null) {
			if (this.mob.age >= this.nextScan) { choose(world); }
			return;
		}
		if (this.looked < 0 && this.mob.age - this.since > WALK_LIMIT || !isWindow(world, this.window)) {
			finish();
			return;
		}
		if (busy()) { look(world); }
	}

	private boolean searches() {
		return this.mob.hasActiveLastKnownTargetSearch() && this.mob.isAlive() && this.mob.getTarget() == null && this.mob.hurtTime == 0 && !this.mob.isWithdrawing() && !this.mob.isMarching()
				&& this.mob.getActiveRaidId() == null && !this.mob.hasVehicle();
	}

	private void stop() {
		this.window = null;
		this.looked = -1;
		this.mob.getBodyLanguage().end(CrossedSignal.PEEK);
	}

	private void finish() {
		stop();
		this.nextScan = this.mob.age + PEEK_AGAIN;
	}

	private boolean near(double squared) {
		BlockPos stand = stand();
		return stand != null && this.mob.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(stand)) <= squared;
	}

	// -------------------------------------------------------- which one

	private void choose(ServerWorld world) {
		BlockPos lost = this.mob.getLastKnownTargetPos();
		if (lost == null || !this.mob.isOnGround()) { return; }
		double away = this.mob.getPos().distanceTo(Vec3d.ofBottomCenter(lost));
		if (away > SOUGHT || away > THERE && this.mob.age - this.searching < LOOKED_ROUND) { return; }
		if (scannedWorld == world && scannedAt == world.getTime()) { return; }
		scannedWorld = world;
		scannedAt = world.getTime();
		this.nextScan = this.mob.age + SCAN_AGAIN + this.mob.getRandom().nextInt(40);
		List<Window> windows = windows(world, lost);
		if (windows.isEmpty()) { return; }
		List<Crossed> others = world.getEntitiesByClass(Crossed.class, this.mob.getBoundingBox().expand(2.0D * SOUGHT),
				other -> other != this.mob && other.getWindowPeek().window != null);
		windows.removeIf(found -> others.stream().anyMatch(other -> other.getWindowPeek().window.glass.isWithinDistance(found.glass, 2.5D)));
		windows.sort(Comparator.comparingDouble(found -> found.glass.getSquaredDistance(lost) + 0.5D * found.glass.getSquaredDistance(this.mob.getPos())));
		for (Window found : windows.subList(0, Math.min(PATHS, windows.size()))) {
			Path path = CrossedNaturalPathProbe.findFreshPathTo(this.mob, found.stand(), 0);
			if (path != null && path.reachesTarget() || this.mob.getBlockPos().equals(found.stand())) {
				this.window = found;
				this.since = this.mob.age;
				return;
			}
		}
	}

	private static List<Window> windows(World world, BlockPos around) {
		List<Window> found = new ArrayList<>();
		if (!world.isRegionLoaded(around.add(-REACH - 1, 0, -REACH - 1), around.add(REACH + 1, 0, REACH + 1))) { return found; }
		for (BlockPos pos : BlockPos.iterate(around.add(-REACH, 0, -REACH), around.add(REACH, 2, REACH))) {
			if (!isGlass(world.getBlockState(pos))) { continue; }
			for (Direction in : Direction.Type.HORIZONTAL) {
				Window window = new Window(pos.toImmutable(), in);
				if (isWindow(world, window)) { found.add(window); }
			}
		}
		return found;
	}

	private static boolean isGlass(BlockState state) {
		return state.isIn(BlockTags.IMPERMEABLE) && !state.isOf(Blocks.TINTED_GLASS) || state.getBlock() instanceof PaneBlock;
	}

	/** At the height of a face, with ground to stand on before it and a room under a roof behind it. */
	static boolean isWindow(World world, Window window) {
		BlockPos out = window.glass.offset(window.in.getOpposite());
		BlockPos in = window.glass.offset(window.in);
		return isGlass(world.getBlockState(window.glass)) && world.getBlockState(in).getCollisionShape(world, in).isEmpty()
				&& !world.isSkyVisible(in) && world.getLightLevel(LightType.SKY, in) < world.getLightLevel(LightType.SKY, out)
				&& CrossedNavigationHelper.isValidGroundPos(world, out.down());
	}

	// -------------------------------------------------------- at it

	private void look(ServerWorld world) {
		Vec3d place = this.window.place();
		if (!near(1.7D * ARRIVED)) {
			finish();
			return;
		}
		// The last small step, as with everything else they do in one place. Collisions apply as to any other.
		Vec3d left = place.subtract(this.mob.getPos()).multiply(1.0D, 0.0D, 1.0D);
		double far = left.length();
		if (far > 0.04D && this.mob.isOnGround()) { this.mob.move(MovementType.SELF, left.multiply(Math.min(STEP, far) / far)); }
		float yaw = this.window.in.asRotation();
		float turned = MathHelper.stepUnwrappedAngleTowards(this.mob.getYaw(), yaw, 12.0F);
		this.mob.setYaw(turned);
		this.mob.setBodyYaw(turned);
		Vec3d inside = Vec3d.ofCenter(this.window.glass).add(Vec3d.of(this.window.in.getVector()).multiply(3.0D));
		this.mob.getLookControl().lookAt(inside.x, inside.y, inside.z, 20.0F, 40.0F);
		if (this.looked < 0) {
			if (far > 0.2D || Math.abs(MathHelper.wrapDegrees(yaw - turned)) > 15.0F) { return; }
			this.looked = this.mob.age;
			this.until = this.mob.age + this.mob.getRandom().nextBetween(55, 95);
			this.mob.getBodyLanguage().show(CrossedSignal.PEEK, inside);
			return;
		}
		// It takes a moment to make anything out in there.
		if (this.mob.age - this.looked >= 15 && (this.mob.age - this.looked) % 5 == 0) {
			PlayerEntity seen = seen(world);
			if (seen != null) {
				finish();
				this.mob.getBodyLanguage().point(seen);
				this.mob.seeThroughWindow(seen);
				return;
			}
		}
		if (this.mob.age >= this.until) { finish(); }
	}

	private PlayerEntity seen(ServerWorld world) {
		Vec3d in = Vec3d.of(this.window.in.getVector());
		Vec3d eye = Vec3d.ofCenter(this.window.glass).add(in.multiply(0.52D));
		PlayerEntity closest = null;
		for (PlayerEntity player : world.getPlayers()) {
			if (!this.mob.wouldNotice(player) || closest != null && this.mob.squaredDistanceTo(player) >= this.mob.squaredDistanceTo(closest)) { continue; }
			Vec3d way = player.getEyePos().subtract(eye);
			if (way.normalize().dotProduct(in) < SIDEWAYS && way.length() > 0.7D) { continue; }
			if (world.raycast(new RaycastContext(eye, player.getEyePos(), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this.mob))
					.getType() == HitResult.Type.MISS) { closest = player; }
		}
		return closest;
	}
}
