package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;

/** World-backed edges for one bounded on-server-thread search, never a world mutation. */
final class CrossedRouteWorldView implements CrossedRoutePlanner.View {
	private static final int MAX_PHYSICS_PROBES = 96;
	private static final int[][] DIRECTIONS = {
		{1, 0}, {-1, 0}, {0, 1}, {0, -1},
		{1, 1}, {1, -1}, {-1, 1}, {-1, -1}
	};
	private final ServerWorld world;
	private final Crossed mob;
	private final double speed;
	private final BlockPos goal;
	private final long now;
	private final BiPredicate<BlockPos, BlockPos> rejectedJump;
	private int physicsChecks;
	private boolean deferred;
	// A world search runs synchronously on one server tick. Cache only within that
	// search; execution creates a fresh View and revalidates changed geometry.
	private final Map<BlockPos, Double> standHeights = new HashMap<>();
	private final Map<BlockPos, Boolean> straightSprintChecks = new HashMap<>();
	private record StandPair(BlockPos from, BlockPos to) { }
	private final Map<StandPair, Boolean> walkChecks = new HashMap<>();
	// Level-diagonal endpoints share the exact same centered body box across
	// edges in this one synchronous search. Interior samples never use this cache.
	private final Map<BlockPos, Boolean> diagonalEndpointClear = new HashMap<>();
	private final Map<StandPair, Optional<CrossedMotionModel.JumpPrediction>> jumpChecks = new HashMap<>();
	private int collisionQueries;

	CrossedRouteWorldView(ServerWorld world, Crossed mob, BlockPos goal, double speed, long now) {
		this(world, mob, goal, speed, now, (from, to) -> false);
	}

	CrossedRouteWorldView(ServerWorld world, Crossed mob, BlockPos goal, double speed, long now,
			BiPredicate<BlockPos, BlockPos> rejectedJump) {
		this.world = world;
		this.mob = mob;
		this.goal = goal;
		this.speed = speed;
		this.now = now;
		this.rejectedJump = rejectedJump == null ? (from, to) -> false : rejectedJump;
	}

	@Override
	public boolean budgetExhausted() { return this.deferred; }
	int collisionQueries() { return this.collisionQueries; }
	int simulatedJumps() { return this.physicsChecks; }

	@Override
	public double heuristic(BlockPos from, BlockPos target) {
		// A provable lower bound: assume the fastest plausible ground sprint on
		// every remaining horizontal cell and ignore elevation cost. The generic
		// 0.1 ticks/block lower bound wastes expansion budget on wide open floors.
		double fastest = Math.max(0.6D, moveSpeed() * 1.3D);
		return Math.hypot(from.getX() - target.getX(), from.getZ() - target.getZ()) / fastest;
	}

	@Override
	public boolean safeStand(BlockPos pos) {
		return Double.isFinite(standY(pos));
	}

	private boolean loaded(BlockPos pos) {
		return pos != null && this.world.isInBuildLimit(pos)
				&& this.world.getWorldBorder().contains(pos)
				&& this.world.isChunkLoaded(new ChunkPos(pos).toLong());
	}

	private double standY(BlockPos pos) {
		if (pos == null) { return Double.NaN; }
		return this.standHeights.computeIfAbsent(pos.toImmutable(), cell ->
				loaded(cell) && loaded(cell.up()) && loaded(cell.down())
						? CrossedMotionModel.safeParkourStandY(this.world, cell, this.mob.getWidth())
						: Double.NaN);
	}

	@Override
	public List<CrossedRoutePlanner.Edge> neighbors(BlockPos from) {
		if (!safeStand(from)) { return List.of(); }
		List<CrossedRoutePlanner.Edge> edges = new ArrayList<>();
		for (int[] direction : DIRECTIONS) {
			for (int rise : new int[] {0, 1, -1}) {
				BlockPos to = from.add(direction[0], rise, direction[1]);
				if (!safeWalkEdge(from, to)) { continue; }
				double distance = Math.hypot(direction[0], direction[1]);
				double time = distance / Math.max(0.045D, moveSpeed());
				edges.add(new CrossedRoutePlanner.Edge(from, to,
						CrossedRoutePlanner.Action.WALK, time + (rise == 0 ? 0.5D : 2.0D)));
				break;
			}
		}
		// Vanilla sprinting is a real movement state, not a synthetic A* discount.
		// Each two-cell edge requires both supported steps and a clear body corridor.
		for (int[] direction : DIRECTIONS) {
			// Sprint only on a certified uninterrupted *straight supported route*
			// to the goal. Do not put sprint edges before gap launches, corners or
			// climb approaches: those need individually aligned WALK/JUMP actions.
			if (!allowsStraightSprint(from)) { break; }
			if (Math.abs(direction[0]) + Math.abs(direction[1]) != 1) { continue; }
			BlockPos middle = from.add(direction[0], 0, direction[1]);
			BlockPos end = middle.add(direction[0], 0, direction[1]);
			if (!safeWalkEdge(from, middle) || !safeWalkEdge(middle, end)) { continue; }
			double sprintSpeed = Math.max(0.06D, moveSpeed() * 1.3D);
			edges.add(new CrossedRoutePlanner.Edge(from, end,
					CrossedRoutePlanner.Action.SPRINT, 2.0D / sprintSpeed + 0.6D));
		}
		// Only physically simulated, gap-crossing hops. Never add optimistic ballistic links.
		for (int[] direction : DIRECTIONS) {
			if (this.goal != null && (direction[0] * (this.goal.getX() - from.getX())
					+ direction[1] * (this.goal.getZ() - from.getZ())) <= 0) { continue; }
			// A supported neighboring step should be reached through WALK, not repeated
			// expensive jump simulations on ordinary open ground.
			if (safeStand(from.add(direction[0], 0, direction[1]))) { continue; }
			for (int range = 2; range <= 4; range++) {
				if (this.physicsChecks >= MAX_PHYSICS_PROBES) {
					this.deferred = true;
					return edges;
				}
				for (int dy : new int[] {0, -1, 1}) {
					BlockPos landing = from.add(direction[0] * range, dy, direction[1] * range);
						if (this.rejectedJump.test(from, landing)
								|| !safeStand(landing) || from.getSquaredDistance(landing) > 4.5D * 4.5D) {
						continue;
					}
					// The existing parkour planner first proves that the edge actually crosses unsupported ground.
					AutonomousParkourPlanner.View jumpView = new AutonomousParkourPlanner.View() {
						@Override public boolean safeStand(BlockPos stand) { return CrossedRouteWorldView.this.safeStand(stand); }
						@Override public boolean jumpClear(BlockPos takeoff, BlockPos destination) {
							return jumpPrediction(takeoff, destination) != null;
						}
					};
					boolean sprint = CrossedMotionModel.jumpKind(from, landing) == CrossedMotionModel.JumpKind.SPRINT;
					// The one-hop edge has no certified sprint run-up. Publishing it as a
					// SPRINT_JUMP makes A* choose an action that its own executor rejects.
					// Extended supported approaches are handled by the loop below.
					if (sprint) { continue; }
					boolean valid = AutonomousParkourPlanner.hopFrom(
							jumpView, from, landing, this.now, false, false).isPresent();
					if (!valid) { continue; }
					CrossedMotionModel.JumpPrediction prediction = jumpPrediction(from, landing);
					if (prediction != null) {
						edges.add(new CrossedRoutePlanner.Edge(from, landing,
								CrossedRoutePlanner.Action.JUMP,
								prediction.ticks() + 4.0D));
					}
				}
			}
		}
		// An extended sprint jump starts from a *supported two-cell approach*, not
		// an impossible instantaneous sprint impulse at the launch edge. Its A*
		// edge includes the real approach time and retains the distinct takeoff pose.
		for (int[] heading : DIRECTIONS) {
			if (Math.abs(heading[0]) + Math.abs(heading[1]) != 1
					|| this.goal == null
					|| heading[0] * (this.goal.getX() - from.getX())
							+ heading[1] * (this.goal.getZ() - from.getZ()) <= 0) { continue; }
			BlockPos runup = from.add(heading[0], 0, heading[1]);
			BlockPos launch = runup.add(heading[0], 0, heading[1]);
			if (!safeWalkEdge(from, runup) || !safeWalkEdge(runup, launch)
					|| safeStand(launch.add(heading[0], 0, heading[1]))) { continue; }
			for (int side : new int[] {-2, 2}) {
				BlockPos land = launch.add(heading[0] * 4 - heading[1] * side,
						0, heading[1] * 4 + heading[0] * side);
					if (this.rejectedJump.test(launch, land)
							|| !safeStand(land) || this.physicsChecks >= MAX_PHYSICS_PROBES) { continue; }
				AutonomousParkourPlanner.View jumpView = new AutonomousParkourPlanner.View() {
					@Override public boolean safeStand(BlockPos cell) { return CrossedRouteWorldView.this.safeStand(cell); }
					@Override public boolean jumpClear(BlockPos start, BlockPos destination) {
						return jumpPrediction(start, destination) != null;
					}
				};
				if (AutonomousParkourPlanner.hopFrom(jumpView, launch, land, this.now, true, true).isEmpty()) {
					continue;
				}
				CrossedMotionModel.JumpPrediction prediction = jumpPrediction(launch, land);
				if (prediction != null) {
					edges.add(new CrossedRoutePlanner.Edge(from, land,
							CrossedRoutePlanner.Action.SPRINT_JUMP,
							2.0D / Math.max(0.045D, moveSpeed()) + prediction.ticks() + 4.0D,
							launch));
				}
			}
		}
		// A climb is an atomic climb + top-out in CrossedMovementKit. Its target stand
		// is world-proven; TOP_OUT is an execution phase, not a zero-cost graph shortcut.
		if (this.goal != null && this.goal.getY() > from.getY() + 1) {
			CrossedMovementKit.findClimb(this.world, this.mob, from, this.goal).ifPresent(climb -> {
				int rise = climb.topStand().getY() - from.getY();
				edges.add(new CrossedRoutePlanner.Edge(from, climb.topStand(),
						CrossedRoutePlanner.Action.CLIMB, rise / 0.11D + 16.0D));
			});
		}
		return edges;
	}

	private double moveSpeed() {
		return this.mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED) * this.speed;
	}

	private boolean allowsStraightSprint(BlockPos from) {
		return this.straightSprintChecks.computeIfAbsent(from.toImmutable(), start -> {
			if (this.goal == null || this.goal.getY() != start.getY()) { return false; }
			int dx = this.goal.getX() - start.getX();
			int dz = this.goal.getZ() - start.getZ();
			if (dx != 0 && dz != 0) { return false; }
			int count = Math.abs(dx) + Math.abs(dz);
			if (count < 2 || count > 20) { return false; }
			int stepX = Integer.signum(dx);
			int stepZ = Integer.signum(dz);
			BlockPos cursor = start;
			for (int n = 0; n < count; n++) {
				BlockPos next = cursor.add(stepX, 0, stepZ);
				if (!safeWalkEdge(cursor, next)) { return false; }
				cursor = next;
			}
			return true;
		});
	}

	/** Conservative diagonal corner guard and sampled actual full-body collision corridor. */
	private boolean safeWalkEdge(BlockPos from, BlockPos to) {
		StandPair pair = new StandPair(from.toImmutable(), to.toImmutable());
		Boolean previous = this.walkChecks.get(pair);
		if (previous != null) { return previous; }
		boolean safe = checkWalkEdge(pair.from(), pair.to());
		this.walkChecks.put(pair, safe);
		// A level-cardinal step has the same two supported stands, loaded sampled
		// cells and swept body corridor in either direction. An A* expansion often
		// checks the forward and reverse edge separately; never repeat that costly
		// collision query for the same one-tick world snapshot. Do not mirror a
		// diagonal, a vertical step, or a narrower body using six sampled boxes.
		int dx = to.getX() - from.getX();
		int dz = to.getZ() - from.getZ();
		double halfWidth = this.mob.getWidth() * 0.5D - 0.015D;
		if (from.getY() == to.getY() && Math.abs(dx) + Math.abs(dz) == 1
				&& 2.0D * halfWidth >= 0.2D) {
			double fromY = standY(from);
			if (Double.isFinite(fromY) && fromY == standY(to)) {
				this.walkChecks.put(new StandPair(pair.to(), pair.from()), safe);
			}
		}
		return safe;
	}

	private boolean safeSprintEdge(BlockPos from, BlockPos to) {
		int dx = to.getX() - from.getX();
		int dz = to.getZ() - from.getZ();
		if (to.getY() != from.getY() || Math.abs(dx) + Math.abs(dz) != 2
				|| dx != 0 && dz != 0) { return false; }
		BlockPos middle = from.add(Integer.signum(dx), 0, Integer.signum(dz));
		return safeWalkEdge(from, middle) && safeWalkEdge(middle, to);
	}

	private boolean checkWalkEdge(BlockPos from, BlockPos to) {
		double fromY = standY(from);
		double toY = standY(to);
		if (!Double.isFinite(fromY) || !Double.isFinite(toY)
				|| toY - fromY > Math.max(0.6D, this.mob.getStepHeight()) + 0.01D
				|| fromY - toY > 0.75D) { return false; }
		int dx = to.getX() - from.getX();
		int dz = to.getZ() - from.getZ();
		if (Math.abs(dx) > 1 || Math.abs(dz) > 1 || dx == 0 && dz == 0) { return false; }
		if (dx != 0 && dz != 0 && (!safeStand(from.add(dx, 0, 0))
				|| !safeStand(from.add(0, 0, dz)))) { return false; }
		// Six overlapping body boxes on a level cardinal step have exactly the
		// same union as one swept AABB: sample centers are 0.2 block apart,
		// while the Crossed body is wider than that. A single collision query
		// preserves the full corridor test without six expensive spliterators.
		// Diagonal and height-changing steps keep the sampled physical test,
		// because their swept AABBs would include extra corner/vertical space.
		double halfWidth = this.mob.getWidth() * 0.5D - 0.015D;
		boolean levelCardinal = fromY == toY && Math.abs(dx) + Math.abs(dz) == 1
				&& 2.0D * halfWidth >= 0.2D;
		if (levelCardinal) {
			for (int step = 0; step <= 5; step++) {
				double t = step / 5.0D;
				BlockPos position = BlockPos.ofFloored(
						from.getX() + 0.5D + dx * t, fromY + 0.02D,
						from.getZ() + 0.5D + dz * t);
				if (!loaded(position) || !loaded(position.up())) { return false; }
			}
			Box sweptBody = new Box(
					Math.min(from.getX(), to.getX()) + 0.5D - halfWidth,
					fromY + 0.02D,
					Math.min(from.getZ(), to.getZ()) + 0.5D - halfWidth,
					Math.max(from.getX(), to.getX()) + 0.5D + halfWidth,
					fromY + this.mob.getHeight() - 0.02D,
					Math.max(from.getZ(), to.getZ()) + 0.5D + halfWidth);
			this.collisionQueries++;
			return !this.world.getBlockCollisions(this.mob, sweptBody).iterator().hasNext();
		}
		for (int step = 0; step <= 5; step++) {
			double t = step / 5.0D;
			double x = from.getX() + 0.5D + dx * t;
			double z = from.getZ() + 0.5D + dz * t;
			double y = fromY + (toY - fromY) * t;
			BlockPos position = BlockPos.ofFloored(x, y + 0.02D, z);
			if (!loaded(position) || !loaded(position.up())) { return false; }
			// Keep every original loaded-cell check and all interior collision samples.
			// Equal-height diagonal endpoints have identical exact X/Y/Z and body
			// dimensions for the same immutable stand within this view.
			BlockPos endpoint = fromY == toY && dx != 0 && dz != 0
					? step == 0 ? from : step == 5 ? to : null : null;
			Boolean cached = endpoint == null ? null : this.diagonalEndpointClear.get(endpoint);
			if (cached != null) {
				if (!cached) { return false; }
				continue;
			}
			double width = this.mob.getWidth() * 0.5D - 0.015D;
			Box body = new Box(x - width, y + 0.02D, z - width,
					x + width, y + this.mob.getHeight() - 0.02D, z + width);
			this.collisionQueries++;
			boolean clear = !this.world.getBlockCollisions(this.mob, body).iterator().hasNext();
			if (endpoint != null) { this.diagonalEndpointClear.put(endpoint, clear); }
			if (!clear) { return false; }
		}
		return true;
	}

	private CrossedMotionModel.JumpPrediction jumpPrediction(BlockPos from, BlockPos landing) {
		StandPair key = new StandPair(from.toImmutable(), landing.toImmutable());
		Optional<CrossedMotionModel.JumpPrediction> previous = this.jumpChecks.get(key);
		if (previous != null) { return previous.orElse(null); }
		// A failed safe-stand check does not necessarily mean AIR. A full wall,
		// roof, or tall obstacle is also an unsafe stand. Earlier A* could treat
		// a four-high wooden wall as a gap, repeatedly propose an impossible
		// JUMP through it and starve certified mining/bridge escalation. The
		// physics model is still authoritative for clear gaps, but don't spend a
		// simulation budget on an intermediate cell obstructed at head height.
		if (!jumpIntermediateHeadroom(from, landing)) {
			this.jumpChecks.put(key, Optional.empty());
			return null;
		}
		if (this.physicsChecks++ >= MAX_PHYSICS_PROBES) {
			this.deferred = true;
			return null;
		}
		PlayerParkourTrail.Link link = new PlayerParkourTrail.Link(from, landing,
				this.now, this.now, from.getSquaredDistance(landing), landing.getY() - from.getY());
		Vec3d edge = PlayerParkourReplay.takeoffEdge(link);
		double sourceY = standY(from);
		if (!Double.isFinite(sourceY)) {
			this.jumpChecks.put(key, Optional.empty());
			return null;
		}
		CrossedMotionModel.JumpPrediction prediction = CrossedMotionModel.predictParkourJump(
				CrossedMotionModel.captureParkourJump(this.mob, this.world,
						from, landing, edge.x, sourceY, edge.z, this.speed));
		CrossedMotionModel.JumpPrediction valid = prediction.completes() ? prediction : null;
		this.jumpChecks.put(key, Optional.ofNullable(valid));
		return valid;
	}

	/**
	 * Cheap conservative filter before the bounded physical jump replay:
	 * intermediate head-height collision is a wall, not a valid gap. A one-
	 * block obstacle with clear space above remains eligible for normal jump
	 * physics; a roof or multi-block barrier cannot be bridged by a fake arc.
	 * All reads are loaded-only and live-world, then memoized by JumpKey.
	 */
	boolean jumpIntermediateHeadroom(BlockPos from, BlockPos landing) {
		if (from == null || landing == null) { return false; }
		List<BlockPos> intermediate = AutonomousParkourPlanner.runUpCells(from, landing);
		for (int i = 1; i < intermediate.size() - 1; i++) {
			BlockPos head = intermediate.get(i).up();
			if (!loaded(head)
					|| !this.world.getBlockState(head).getCollisionShape(this.world, head).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** Never trust a cached world-backed edge at the moment movement begins. */
	boolean stillValid(CrossedRoutePlanner.Edge edge) {
		if (edge == null || !safeStand(edge.from()) || !safeStand(edge.to())) { return false; }
		return switch (edge.action()) {
			case WALK -> safeWalkEdge(edge.from(), edge.to());
			case SPRINT -> safeSprintEdge(edge.from(), edge.to());
			case JUMP -> jumpPrediction(edge.from(), edge.to()) != null;
			case SPRINT_JUMP -> edge.takeoff() != null
					&& Math.max(Math.abs(edge.from().getX() - edge.takeoff().getX()),
							Math.abs(edge.from().getZ() - edge.takeoff().getZ())) >= 2
					&& safeWalkEdge(edge.from(), edge.from().add(
							Integer.signum(edge.takeoff().getX() - edge.from().getX()), 0,
							Integer.signum(edge.takeoff().getZ() - edge.from().getZ())))
					&& safeSprintEdge(edge.from(), edge.takeoff())
					&& safeStand(edge.takeoff()) && jumpPrediction(edge.takeoff(), edge.to()) != null;
			case CLIMB -> CrossedMovementKit.findClimb(this.world, this.mob, edge.from(), edge.to())
					.filter(plan -> plan.topStand().equals(edge.to())).isPresent();
			case TURN, TOP_OUT -> false;
		};
	}
}
