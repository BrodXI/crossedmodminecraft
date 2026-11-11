package com.branrod.crossednomad.entity.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.util.math.BlockPos;

/**
 * Bounded pursuit planner for a short rolling parkour route. Each hop is an optional straight
 * run-up across the current crown top to an edge, then one physical jump. The search looks a few
 * hops ahead (beam-limited, with hard validation budgets) and returns the whole route so traversal
 * keeps its intent across landings. Execution remains in {@link PlayerParkourReplay}; this class
 * only decides where to run and which safe gaps are worth jumping.
 */
final class AutonomousParkourPlanner {
	private static final double MIN_HORIZONTAL_DISTANCE_SQUARED = 1.5D * 1.5D;
	private static final int HORIZONTAL_REACH = 4;
	private static final int MIN_VERTICAL_DELTA = -2;
	private static final int MAX_VERTICAL_DELTA = 1;
	/** How far across a crown top Named may run up to a takeoff edge within one hop. */
	private static final int RUN_UP_RADIUS = 3;
	/** Four-cell level/drop jumps need real approach room; the live acceptance uses two cells. */
	static final int MIN_EXTENDED_RUN_UP = 2;
	/** A route must bring Named at least this many real blocks closer; squared distance hid loops. */
	static final double MIN_ROUTE_PROGRESS = 1.0D;
	/** Every extra hop costs time, so a longer route must earn its extra jumps. */
	static final double HOP_COST = 0.5D;
	/** Cost of a full heading reversal between consecutive hops of one route. */
	private static final double REVERSAL_COST = 1.0D;
	/** Standing where the player demonstrably stood is evidence of their route. */
	private static final double DEMONSTRATED_STAND_BONUS = 0.5D;
	private static final int MAX_DEMONSTRATED_BONUS_HOPS = 2;
	private static final double SCORE_EPSILON = 1.0E-9D;

	/** Phase 4A: one additional physically certified continuation across irregular crown chains. */
	private static final int MAX_ROUTE_HOPS = 5;
	private static final int MAX_FIRST_HOP_CHECKS = 24;
	private static final int BEAM_WIDTH = 6;
	private static final int MAX_BEAM_ROUTES_PER_FIRST_HOP = 2;
	/** Keep one beam slot available for the best fallback while maximizing elevated route diversity. */
	private static final int MIN_ELEVATED_BEAM_FIRST_HOPS = BEAM_WIDTH - 1;
	private static final int MAX_DEEP_CHECKS_PER_NODE = 6;
	/** The old 8-first-hop frontier spent at most 8 * 6 checks looking for hop two. */
	private static final int MAX_FIRST_HOP_CONTINUATION_CHECKS = 8 * MAX_DEEP_CHECKS_PER_NODE;
	/** Hard cap on world-backed corridor validations for one plan (the sum of the layer budgets). */
	static final int MAX_JUMP_CHECKS = MAX_FIRST_HOP_CHECKS
			+ MAX_FIRST_HOP_CONTINUATION_CHECKS
			+ (MAX_ROUTE_HOPS - 2) * BEAM_WIDTH * MAX_DEEP_CHECKS_PER_NODE;
	/** Phase 4A: ordinary-first + sprint-fallback share one bounded CPU envelope. */
	static final int MAX_COMBINED_JUMP_CHECKS = MAX_JUMP_CHECKS + MAX_FIRST_HOP_CONTINUATION_CHECKS;
	/** Hard cap on distinct safe-stand probes for one plan; results are memoized within the plan. */
	static final int MAX_STAND_CHECKS = 2048;

	private AutonomousParkourPlanner() {
	}

	static Optional<PlayerParkourTrail.Link> plan(
			View view,
			BlockPos launch,
			BlockPos target,
			long now,
			Predicate<PlayerParkourTrail.Link> rejected) {
		return plan(view, launch, target, now, rejected, null);
	}

	static Optional<PlayerParkourTrail.Link> plan(
			View view,
			BlockPos launch,
			BlockPos target,
			long now,
			Predicate<PlayerParkourTrail.Link> rejected,
			Predicate<PlayerParkourTrail.Link> discouraged) {
		if (launch == null || target == null) {
			return Optional.empty();
		}
		return planRoute(view, Request.of(launch, target, now).withRejected(rejected).withDiscouraged(discouraged))
				.map(Route::first);
	}

	static Optional<Route> planRoute(View view, Request request) {
		return planRoute(view, request, new SharedProbeBudget(MAX_JUMP_CHECKS, MAX_STAND_CHECKS));
	}

	private static Optional<Route> planRoute(View view, Request request, SharedProbeBudget shared) {
		if (view == null || request == null || request.launch() == null || request.target() == null) {
			return Optional.empty();
		}
		Search search = new Search(view, request, shared);
		if (!search.safeStand(request.launch())) {
			return Optional.empty();
		}

		Node root = new Node(request.launch().toImmutable(), null, null, 0, 0, 0.0D, 0, 0.0D);
		List<Node> routes = new ArrayList<>();
		List<Node> layer = search.expand(root, MAX_FIRST_HOP_CHECKS);
		routes.addAll(layer);
		for (int depth = 2; depth <= MAX_ROUTE_HOPS && !layer.isEmpty(); depth++) {
			List<Node> next;
			if (depth == 2) {
				next = search.expandFirstHopFrontier(layer);
			} else {
				next = search.expandBeamFrontier(layer);
			}
			routes.addAll(next);
			layer = next;
		}

		return search.choose(routes);
	}

		/**
		 * Sprint jumps extend reach without displacing a good ordinary route. The one exception is the
		 * existing canopy-continuity invariant: under a level/higher target, an ordinary descent cannot
		 * be authorized before checking whether sprint reach exposes a bounded elevated continuation or
		 * one direct landing on the target crown. An isolated high landing elsewhere is insufficient.
		 */
		static Optional<Route> planRouteOrdinaryFirst(View view, Request request) {
			SharedProbeBudget shared = new SharedProbeBudget(
					MAX_COMBINED_JUMP_CHECKS, MAX_STAND_CHECKS);
			Optional<Route> ordinary = planRoute(view, request, shared);
			if (request == null || ordinary.isEmpty()) {
				return request == null ? ordinary : planRoute(view, request.withSprintJumps(), shared);
			}
			int launchY = request.launch().getY();
			Route ordinaryRoute = ordinary.get();
			boolean ordinaryDescends = request.target().getY() >= launchY
					&& ordinaryRoute.hops().stream().anyMatch(link -> link.landing().getY() < launchY);
			if (!ordinaryDescends) {
				return ordinary;
			}
			Optional<Route> sprint = planRoute(view, request.withSprintJumps(), shared);
		return sprint.filter(route -> (route.hops().size() >= 2
					|| route.hops().size() == 1
							&& distance(route.first().landing(), request.target()) <= 1.5D)
				&& route.hops().stream().allMatch(link -> link.landing().getY() >= launchY))
					.or(() -> ordinary);
		}

	/** Revalidates one hop's jump from a concrete takeoff; nothing is assumed from planning time. */
	static Optional<PlayerParkourTrail.Link> hopFrom(View view, BlockPos source, BlockPos landing, long now) {
		return hopFrom(view, source, landing, now, false);
	}

	static Optional<PlayerParkourTrail.Link> hopFrom(
			View view, BlockPos source, BlockPos landing, long now, boolean extendedRunUp) {
		return hopFrom(view, source, landing, now, extendedRunUp, false);
	}

	static Optional<PlayerParkourTrail.Link> hopFrom(
			View view, BlockPos source, BlockPos landing, long now, boolean extendedRunUp, boolean sprintJumps) {
		if (view == null || source == null || landing == null) {
			return Optional.empty();
		}
		int dx = landing.getX() - source.getX();
		int dy = landing.getY() - source.getY();
		int dz = landing.getZ() - source.getZ();
		double horizontalDistanceSquared = dx * dx + dz * dz;
		if (horizontalDistanceSquared < MIN_HORIZONTAL_DISTANCE_SQUARED
				|| horizontalDistanceSquared
						> PlayerParkourReplay.maxHorizontalDistanceSquared(dy, extendedRunUp, sprintJumps)
				|| dy < MIN_VERTICAL_DELTA || dy > MAX_VERTICAL_DELTA
				|| !view.safeStand(source)
				|| !view.safeStand(landing)
				|| !startsAcrossGap(view::safeStand, source, landing)
				|| !view.jumpClear(source, landing)) {
			return Optional.empty();
		}
		return Optional.of(link(source, landing, now));
	}


	/** Real-block pursuit gain of reaching {@code end} from {@code from} in {@code hops} jumps. */
	static double routeProgress(BlockPos from, BlockPos end, BlockPos target, int hops) {
		return distance(from, target) - distance(end, target) - HOP_COST * Math.max(0, hops - 1);
	}

	/**
	 * A multi-hop candidate must agree with ParkourRouteCommitment.retain's elevation rule.
	 * A first-hop descent is a valid independently decided fallback, but a *later* descending
	 * hop under a level/higher target is guaranteed to trigger REPLAN before it can execute.
	 * Choosing that route on its unachievable endpoint is a source of A-B-C-A oscillation.
	 */
	static boolean retainedHopsAdmissible(List<PlayerParkourTrail.Link> hops, BlockPos target) {
		if (hops == null || target == null || hops.isEmpty()) {
			return false;
		}
		for (int i = 1; i < hops.size(); i++) {
			BlockPos previousLanding = hops.get(i - 1).landing();
			if (hops.get(i).landing().getY() < previousLanding.getY()
					&& target.getY() >= previousLanding.getY()) {
				return false;
			}
		}
		return true;
	}

	/** A run-up stays on one level and every stand cell actually entered by its center path is safe. */
	static boolean runUpClear(Predicate<BlockPos> safeStand, BlockPos from, BlockPos to) {
		if (from == null || to == null || from.getY() != to.getY() || chebyshev(from, to) > RUN_UP_RADIUS) {
			return false;
		}
		for (BlockPos cell : runUpCells(from, to)) {
			if (!safeStand.test(cell)) {
				return false;
			}
		}
		return true;
	}

	/** Exact 2-D voxel traversal from stand-center to stand-center; corner ties enter the diagonal cell. */
	static List<BlockPos> runUpCells(BlockPos from, BlockPos to) {
		if (from == null || to == null || from.getY() != to.getY()) {
			return List.of();
		}
		return runUpCells(from.getX() + 0.5D, from.getZ() + 0.5D,
				to.getX() + 0.5D, to.getZ() + 0.5D, from.getY());
	}

	static List<BlockPos> runUpCells(double fromX, double fromZ, double toX, double toZ, int y) {
		List<BlockPos> cells = new ArrayList<>();
		int x = (int) Math.floor(fromX);
		int z = (int) Math.floor(fromZ);
		int endX = (int) Math.floor(toX);
		int endZ = (int) Math.floor(toZ);
		int stepX = Integer.compare(endX, x);
		int stepZ = Integer.compare(endZ, z);
		double dx = toX - fromX;
		double dz = toZ - fromZ;
		double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : 1.0D / Math.abs(dx);
		double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 1.0D / Math.abs(dz);
		double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : ((stepX > 0 ? x + 1.0D : x) - fromX) / dx;
		double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : ((stepZ > 0 ? z + 1.0D : z) - fromZ) / dz;
		cells.add(new BlockPos(x, y, z));
		while (x != endX || z != endZ) {
			if (Math.abs(tMaxX - tMaxZ) < 1.0E-12D) {
				x += stepX;
				z += stepZ;
				tMaxX += tDeltaX;
				tMaxZ += tDeltaZ;
			} else if (tMaxX < tMaxZ) {
				x += stepX;
				tMaxX += tDeltaX;
			} else {
				z += stepZ;
				tMaxZ += tDeltaZ;
			}
			cells.add(new BlockPos(x, y, z));
		}
		return cells;
	}

	private static PlayerParkourTrail.Link link(BlockPos source, BlockPos landing, long now) {
		int dx = landing.getX() - source.getX();
		int dz = landing.getZ() - source.getZ();
		return new PlayerParkourTrail.Link(
				source.toImmutable(), landing.toImmutable(), now, now,
				dx * dx + dz * dz, landing.getY() - source.getY());
	}

	private static boolean startsAcrossGap(Predicate<BlockPos> safeStand, BlockPos source, BlockPos landing) {
		BlockPos first = firstHorizontalStep(source, landing);
		if (first == null) {
			return false;
		}
		return !first.equals(landing) && !safeStand.test(first);
	}

	/**
	 * First stand cell entered by the centerline from one cell center to another. For a shallow
	 * diagonal the dominant axis crosses its cell boundary first; only a true 45-degree line enters
	 * the diagonal neighbour at the first boundary crossing.
	 */
	private static BlockPos firstHorizontalStep(BlockPos source, BlockPos landing) {
		int dx = landing.getX() - source.getX();
		int dz = landing.getZ() - source.getZ();
		if (dx == 0 && dz == 0) {
			return null;
		}
		int absX = Math.abs(dx);
		int absZ = Math.abs(dz);
		if (absX > absZ) {
			return source.add(Integer.signum(dx), 0, 0);
		}
		if (absZ > absX) {
			return source.add(0, 0, Integer.signum(dz));
		}
		return source.add(Integer.signum(dx), 0, Integer.signum(dz));
	}

	/**
	 * Reject a landing by its exact packed coordinate before allocating it. The first-step
	 * positions are immutable and scoped to one takeoff; only their coordinates are reused.
	 * The caller still asks the existing stand-state budget for every eligible hypothesis.
	 */
	static BlockPos firstGapStep(BlockPos source, LongOpenHashSet excluded, BlockPos[] firstSteps,
			int dx, int dy, int dz) {
		if (excluded.contains(BlockPos.asLong(source.getX() + dx, source.getY() + dy, source.getZ() + dz))) {
			return null;
		}
		int absX = Math.abs(dx);
		int absZ = Math.abs(dz);
		int stepX = absX >= absZ ? Integer.signum(dx) : 0;
		int stepZ = absZ >= absX ? Integer.signum(dz) : 0;
		if ((stepX == 0 && stepZ == 0) || (dx == stepX && dy == 0 && dz == stepZ)) {
			return null;
		}
		int index = (stepX + 1) * 3 + stepZ + 1;
		BlockPos first = firstSteps[index];
		if (first == null) {
			first = source.add(stepX, 0, stepZ);
			firstSteps[index] = first;
		}
		return first;
	}

	private static double distance(BlockPos first, BlockPos second) {
		double dx = first.getX() - second.getX();
		double dy = first.getY() - second.getY();
		double dz = first.getZ() - second.getZ();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private static int chebyshev(BlockPos first, BlockPos second) {
		return Math.max(Math.abs(first.getX() - second.getX()), Math.abs(first.getZ() - second.getZ()));
	}

	private static boolean near(BlockPos first, BlockPos second) {
		return Math.abs(first.getX() - second.getX()) <= 1
				&& Math.abs(first.getY() - second.getY()) <= 1
				&& Math.abs(first.getZ() - second.getZ()) <= 1;
	}

	/** Exclude a visited crown and every adjacent landing, including one block above or below. */
	static void addLandingNeighborhood(LongOpenHashSet excluded, BlockPos cell) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					excluded.add(BlockPos.asLong(cell.getX() + dx, cell.getY() + dy, cell.getZ() + dz));
				}
			}
		}
	}

	/** 0 when consecutive hops keep heading within 90 degrees, up to REVERSAL_COST for a full reversal. */
	private static double reversalCost(PlayerParkourTrail.Link previous, int dx, int dz) {
		if (previous == null) {
			return 0.0D;
		}
		double px = previous.landing().getX() - previous.launch().getX();
		double pz = previous.landing().getZ() - previous.launch().getZ();
		double dot = px * dx + pz * dz;
		if (dot >= 0.0D) {
			return 0.0D;
		}
		double lengths = Math.sqrt((px * px + pz * pz) * (dx * dx + dz * dz));
		return lengths < 1.0E-6D ? 0.0D : REVERSAL_COST * (-dot / lengths);
	}

	private static int compareBlocks(BlockPos first, BlockPos second) {
		int order = Integer.compare(first.getX(), second.getX());
		if (order == 0) {
			order = Integer.compare(first.getY(), second.getY());
		}
		return order != 0 ? order : Integer.compare(first.getZ(), second.getZ());
	}

	interface View {
		boolean safeStand(BlockPos feet);

		boolean jumpClear(BlockPos source, BlockPos landing);

		default boolean runUpClear(BlockPos from, BlockPos to, Predicate<BlockPos> cachedSafeStand) {
			return AutonomousParkourPlanner.runUpClear(cachedSafeStand, from, to);
		}

		/**
		 * Root-only live execution preflight. Pure planner views have no off-center actor pose, while
		 * the world view can reject a candidate whose nominal stand-center geometry cannot actually
		 * be entered from Named's current body position.
		 */
		default boolean firstHopExecutable(BlockPos stand, PlayerParkourTrail.Link planned) {
			return true;
		}
	}

	record Request(
			BlockPos launch,
			BlockPos target,
			long now,
			Predicate<PlayerParkourTrail.Link> rejected,
			Predicate<PlayerParkourTrail.Link> discouraged,
			Set<BlockPos> demonstratedStands,
			boolean sprintJumps) {
		Request {
			rejected = rejected == null ? ignored -> false : rejected;
			discouraged = discouraged == null ? ignored -> false : discouraged;
			demonstratedStands = demonstratedStands == null ? Set.of() : Set.copyOf(demonstratedStands);
		}

		static Request of(BlockPos launch, BlockPos target, long now) {
			return new Request(launch, target, now, null, null, null, false);
		}

		Request withRejected(Predicate<PlayerParkourTrail.Link> value) {
			return new Request(this.launch, this.target, this.now, value, this.discouraged, this.demonstratedStands,
					this.sprintJumps);
		}

		/** Soft preference: discouraged first hops are used only when no other eligible route exists. */
		Request withDiscouraged(Predicate<PlayerParkourTrail.Link> value) {
			return new Request(this.launch, this.target, this.now, this.rejected, value, this.demonstratedStands,
					this.sprintJumps);
		}

		Request withDemonstratedStands(Set<BlockPos> value) {
			return new Request(this.launch, this.target, this.now, this.rejected, this.discouraged, value,
					this.sprintJumps);
		}

		/** Also consider SPRINT-band hops, which only an extended run-up may take. */
		Request withSprintJumps() {
			return new Request(this.launch, this.target, this.now, this.rejected, this.discouraged,
					this.demonstratedStands, true);
		}
	}

	/** Each hop's launch is its takeoff edge; reaching it from the previous landing is a run-up.
	 * Probe counts cover the whole decision, including any ordinary-first sprint fallback. */
	record Route(
			List<PlayerParkourTrail.Link> hops,
			double value,
			BlockPos target,
			int standChecks,
			int jumpChecks) {
		Route {
			hops = List.copyOf(hops);
		}

		PlayerParkourTrail.Link first() {
			return this.hops.get(0);
		}
	}

	private static final class Node {
		private final BlockPos pos;
		private final Node parent;
		private final PlayerParkourTrail.Link hop;
		private final int depth;
		private final int runUp;
		private final double reversalPenalty;
		private final int demonstratedHops;
		private final double value;
		/** The crown-top cells walkable from this stand; set when the node is expanded. */
		private List<BlockPos> area = List.of();

		private Node(BlockPos pos, Node parent, PlayerParkourTrail.Link hop, int depth, int runUp,
				double reversalPenalty, int demonstratedHops, double value) {
			this.pos = pos;
			this.parent = parent;
			this.hop = hop;
			this.depth = depth;
			this.runUp = runUp;
			this.reversalPenalty = reversalPenalty;
			this.demonstratedHops = demonstratedHops;
			this.value = value;
		}

		private PlayerParkourTrail.Link firstHop() {
			Node node = this;
			while (node.parent != null && node.parent.hop != null) {
				node = node.parent;
			}
			return node.hop;
		}

		private boolean landingsAtOrAbove(int y) {
			for (Node node = this; node != null && node.hop != null; node = node.parent) {
				if (node.pos.getY() < y) {
					return false;
				}
			}
			return true;
		}

		private List<PlayerParkourTrail.Link> hops() {
			List<PlayerParkourTrail.Link> hops = new ArrayList<>(this.depth);
			for (Node node = this; node != null && node.hop != null; node = node.parent) {
				hops.add(0, node.hop);
			}
			return hops;
		}
	}

	private record Takeoff(BlockPos cell, int runUp) {
	}

	private record Candidate(BlockPos takeoff, BlockPos landing, int dx, int dz, int runUp, double rank) {
	}

	private record JumpKey(long source, long landing) {
		private JumpKey(BlockPos source, BlockPos landing) {
			this(source.asLong(), landing.asLong());
		}
	}

	private record FirstHopKey(long stand, long source, long landing) {
		private FirstHopKey(BlockPos stand, PlayerParkourTrail.Link hop) {
			this(stand.asLong(), hop.launch().asLong(), hop.landing().asLong());
		}
	}

	private record CandidateCursor(int groupIndex, int retryRound, Candidate candidate) {
	}

	private enum StandState {
		SAFE,
		UNSAFE,
		UNKNOWN
	}

	private static final class SharedProbeBudget {
		private final int jumpLimit;
		private final int standLimit;
		// Both search modes run synchronously against one immutable planning snapshot. Share
		// their physical evidence, not just their budgets; never retain it across ticks.
		private final Map<BlockPos, Boolean> stands = new HashMap<>();
		private final Map<JumpKey, Boolean> jumpCorridors = new HashMap<>();
		private final Map<FirstHopKey, Boolean> firstHopPreflights = new HashMap<>();
		private final Map<BlockPos, List<BlockPos>> walkableAreas = new HashMap<>();
		private final Map<BlockPos, List<Takeoff>> takeoffEdges = new HashMap<>();
		private int jumpChecks;
		private int standChecks;

		private SharedProbeBudget(int jumpLimit, int standLimit) {
			this.jumpLimit = jumpLimit;
			this.standLimit = standLimit;
		}
	}

	private static final class Search {
		private final View view;
		private final Request request;
		private final SharedProbeBudget shared;
		private int standChecks;
		private int jumpChecks;

		private Search(View view, Request request, SharedProbeBudget shared) {
			this.view = view;
			this.request = request;
			this.shared = shared;
		}

			private StandState standState(BlockPos feet) {
				Boolean cached = this.shared.stands.get(feet);
				if (cached != null) {
					return cached ? StandState.SAFE : StandState.UNSAFE;
				}
				if (this.standChecks >= MAX_STAND_CHECKS
						|| this.shared.standChecks >= this.shared.standLimit) {
					return StandState.UNKNOWN;
				}
				this.standChecks++;
				this.shared.standChecks++;
				boolean safe = this.view.safeStand(feet);
				this.shared.stands.put(feet.toImmutable(), safe);
				return safe ? StandState.SAFE : StandState.UNSAFE;
			}

			private boolean safeStand(BlockPos feet) {
				return standState(feet) == StandState.SAFE;
			}

		private boolean jumpClear(BlockPos source, BlockPos landing) {
			JumpKey key = new JumpKey(source, landing);
			Boolean cached = this.shared.jumpCorridors.get(key);
			if (cached != null) {
				return cached;
			}
			if (this.jumpChecks >= MAX_JUMP_CHECKS
					|| this.shared.jumpChecks >= this.shared.jumpLimit) {
				return false;
			}
			this.jumpChecks++;
			this.shared.jumpChecks++;
			boolean clear = this.view.jumpClear(source, landing);
			this.shared.jumpCorridors.put(key, clear);
			return clear;
		}

		private boolean firstHopExecutable(BlockPos stand, PlayerParkourTrail.Link hop) {
			FirstHopKey key = new FirstHopKey(stand, hop);
			Boolean cached = this.shared.firstHopPreflights.get(key);
			if (cached != null) {
				return cached;
			}
			boolean executable = this.view.firstHopExecutable(stand, hop);
			this.shared.firstHopPreflights.put(key, executable);
			return executable;
		}

		private final class Expansion {
			private final Node node;
			private final List<List<Candidate>> candidateGroups;
			private final PriorityQueue<CandidateCursor> candidates;
			/** Descending hypotheses under a level/higher target; empty when the chase is not elevated. */
			private final PriorityQueue<CandidateCursor> lowerCandidates;
			private final int[] nextCandidate;
			private int checks;
			private Boolean lastFromLower;

			private Expansion(
					Node node,
					List<List<Candidate>> candidateGroups,
					PriorityQueue<CandidateCursor> candidates,
					PriorityQueue<CandidateCursor> lowerCandidates,
					int[] nextCandidate) {
				this.node = node;
				this.candidateGroups = candidateGroups;
				this.candidates = candidates;
				this.lowerCandidates = lowerCandidates;
				this.nextCandidate = nextCandidate;
			}

			private boolean hasCandidate() {
				return !this.candidates.isEmpty() || !this.lowerCandidates.isEmpty();
			}

			private void offer(CandidateCursor cursor) {
				(Search.this.descendsUnderElevatedTarget(cursor.candidate()) ? this.lowerCandidates : this.candidates)
						.add(cursor);
			}

			/**
			 * Closer drops can outnumber the whole bounded check budget in a layered canopy. While the
			 * target is level or higher, non-descending and descending hypotheses therefore alternate
			 * for the same checks, so the elevated continuation rule in choose() can see both kinds.
			 */
			private CandidateCursor nextCursor() {
				PriorityQueue<CandidateCursor> queue;
				if (this.lowerCandidates.isEmpty()) {
					queue = this.candidates;
				} else if (this.candidates.isEmpty()) {
					queue = this.lowerCandidates;
				} else if (this.lastFromLower == null) {
					queue = this.candidates.comparator().compare(this.candidates.peek(), this.lowerCandidates.peek()) <= 0
							? this.candidates : this.lowerCandidates;
				} else {
					queue = this.lastFromLower ? this.candidates : this.lowerCandidates;
				}
				this.lastFromLower = queue == this.lowerCandidates;
				return queue.remove();
			}

			/** Performs exactly one physical corridor validation and returns its child on success. */
			private Node step() {
				CandidateCursor cursor = nextCursor();
				Candidate candidate = cursor.candidate();
				PlayerParkourTrail.Link hop = link(
						candidate.takeoff(), candidate.landing(), Search.this.request.now());
				this.checks++;
				if (this.node.depth == 0 && !Search.this.firstHopExecutable(this.node.pos, hop)
						|| !Search.this.jumpClear(candidate.takeoff(), candidate.landing())) {
					List<Candidate> group = this.candidateGroups.get(cursor.groupIndex());
					Candidate alternate = Search.this.nextAcceptedCandidate(
							group, this.nextCandidate, cursor.groupIndex());
					if (alternate != null) {
						// Retry rounds make the bounded physical-check budget fair across
						// landing hypotheses within this route node.
						offer(new CandidateCursor(cursor.groupIndex(), cursor.retryRound() + 1, alternate));
					}
					return null;
				}
				boolean demonstrated = Search.this.request.demonstratedStands().stream()
						.anyMatch(stand -> near(stand, candidate.landing()));
				int depth = this.node.depth + 1;
				int runUp = this.node.runUp + candidate.runUp();
				double reversalPenalty = this.node.reversalPenalty
						+ reversalCost(this.node.hop, candidate.dx(), candidate.dz());
				int demonstratedHops = this.node.demonstratedHops + (demonstrated ? 1 : 0);
				return new Node(candidate.landing(), this.node, hop, depth, runUp, reversalPenalty, demonstratedHops,
						Search.this.value(candidate.landing(), depth, reversalPenalty, demonstratedHops));
			}
		}

		/**
		 * Cheap geometry first (crown area, run-up edges, landing stands, gap crossing, loop
		 * rejection), then corridor validation only for the best-ranked few candidates.
		 */
		private List<Node> expand(Node node, int checkLimit) {
			Expansion expansion = prepareExpansion(node);
			List<Node> children = new ArrayList<>();
			while (expansion.checks < checkLimit && expansion.hasCandidate()) {
				Node child = expansion.step();
				if (child != null) {
					children.add(child);
				}
			}
			return children;
		}

		/**
		 * Hop two keeps the historical 48-check total, but spends it work-conservingly across every
		 * validated first-hop branch. One physical check is offered to each ranked branch per round,
		 * up to the historical six checks per branch. Branches with no remaining candidates consume
		 * nothing, so their unused share stays available to harder branches later in the round-robin.
		 */
		private List<Node> expandFirstHopFrontier(List<Node> firstHops) {
			List<Expansion> expansions = new ArrayList<>();
			for (Node node : firstHopFrontier(firstHops)) {
				expansions.add(prepareExpansion(node));
			}
			List<Node> children = new ArrayList<>();
			int totalChecks = 0;
			for (int round = 0; round < MAX_DEEP_CHECKS_PER_NODE
					&& totalChecks < MAX_FIRST_HOP_CONTINUATION_CHECKS; round++) {
				for (Expansion expansion : expansions) {
					if (totalChecks >= MAX_FIRST_HOP_CONTINUATION_CHECKS) {
						break;
					}
					if (!expansion.hasCandidate()) {
						continue;
					}
					Node child = expansion.step();
					totalChecks++;
					if (child != null) {
						children.add(child);
					}
				}
			}
			while (totalChecks < MAX_FIRST_HOP_CONTINUATION_CHECKS) {
				boolean attempted = false;
				for (Expansion expansion : expansions) {
					if (totalChecks >= MAX_FIRST_HOP_CONTINUATION_CHECKS) {
						break;
					}
					if (!expansion.hasCandidate()) {
						continue;
					}
					Node child = expansion.step();
					totalChecks++;
					attempted = true;
					if (child != null) {
						children.add(child);
					}
				}
				if (!attempted) {
					break;
				}
			}
			return children;
		}

		/**
		 * Deeper layers keep the historical {@code BEAM_WIDTH * MAX_DEEP_CHECKS_PER_NODE}
		 * validation budget. Every surviving beam node gets the old six-check fair share first;
		 * if some branches exhaust early, their unused checks are then reused round-robin by the
		 * remaining branches instead of disappearing.
		 */
		private List<Node> expandBeamFrontier(List<Node> nodes) {
			List<Expansion> expansions = new ArrayList<>();
			for (Node node : beam(nodes)) {
				expansions.add(prepareExpansion(node));
			}
			List<Node> children = new ArrayList<>();
			int totalBudget = BEAM_WIDTH * MAX_DEEP_CHECKS_PER_NODE;
			int totalChecks = 0;
			for (int round = 0; round < MAX_DEEP_CHECKS_PER_NODE && totalChecks < totalBudget; round++) {
				for (Expansion expansion : expansions) {
					if (totalChecks >= totalBudget) {
						break;
					}
					if (!expansion.hasCandidate()) {
						continue;
					}
					Node child = expansion.step();
					totalChecks++;
					if (child != null) {
						children.add(child);
					}
				}
			}
			while (totalChecks < totalBudget) {
				boolean attempted = false;
				for (Expansion expansion : expansions) {
					if (totalChecks >= totalBudget) {
						break;
					}
					if (!expansion.hasCandidate()) {
						continue;
					}
					Node child = expansion.step();
					totalChecks++;
					attempted = true;
					if (child != null) {
						children.add(child);
					}
				}
				if (!attempted) {
					break;
				}
			}
			return children;
		}

		private Expansion prepareExpansion(Node node) {
			BlockPos target = this.request.target();
			node.area = walkableArea(node.pos);
			// Every stand walkable from anywhere already on this route, including here. Landing
			// beside one of them means the jumps only reached somewhere Named could walk to.
			LongOpenHashSet excludedLandings = new LongOpenHashSet();
			for (Node visited = node; visited != null; visited = visited.parent) {
				for (BlockPos cell : visited.area) {
					addLandingNeighborhood(excludedLandings, cell);
				}
			}

			Map<BlockPos, List<Candidate>> candidatesPerLanding = new HashMap<>();
			for (Takeoff takeoff : takeoffs(node)) {
				BlockPos source = takeoff.cell();
				BlockPos[] firstSteps = new BlockPos[9];
				for (int dy = MIN_VERTICAL_DELTA; dy <= MAX_VERTICAL_DELTA; dy++) {
					for (int dx = -HORIZONTAL_REACH; dx <= HORIZONTAL_REACH; dx++) {
						for (int dz = -HORIZONTAL_REACH; dz <= HORIZONTAL_REACH; dz++) {
							double horizontalDistanceSquared = dx * dx + dz * dz;
								boolean extendedRunUp = takeoff.runUp() >= MIN_EXTENDED_RUN_UP;
								if (horizontalDistanceSquared < MIN_HORIZONTAL_DISTANCE_SQUARED
										|| horizontalDistanceSquared > PlayerParkourReplay.maxHorizontalDistanceSquared(
												dy, extendedRunUp, this.request.sprintJumps())) {
								continue;
							}
								// Reject ordinary supported movement before probing a distant landing.
								// A first-step stand check is cached across every hypothetical landing
								// in that heading; verifying all landing stands first was consuming
								// the world-probe budget on candidates that cannot cross any gap.
								// UNKNOWN must remain UNKNOWN, never evidence of a gap. The exact
								// landing still needs its independently certified safe stand and
								// physical jump corridor before a candidate can be published.
								BlockPos first = firstGapStep(source, excludedLandings, firstSteps, dx, dy, dz);
								if (first == null || standState(first) != StandState.UNSAFE) {
									continue;
								}
								BlockPos landing = source.add(dx, dy, dz);
								if (!safeStand(landing)) {
								continue;
							}
							Candidate candidate = new Candidate(source, landing.toImmutable(), dx, dz, takeoff.runUp(),
									distance(landing, target) + reversalCost(node.hop, dx, dz));
							candidatesPerLanding.computeIfAbsent(candidate.landing(), ignored -> new ArrayList<>())
									.add(candidate);
						}
					}
				}
			}

			List<List<Candidate>> candidateGroups = new ArrayList<>(candidatesPerLanding.values());
			Comparator<CandidateCursor> candidateOrder = (first, second) -> {
				int roundOrder = Integer.compare(first.retryRound(), second.retryRound());
				return roundOrder != 0 ? roundOrder : compareCandidates(first.candidate(), second.candidate());
			};
			Expansion expansion = new Expansion(node, candidateGroups,
					new PriorityQueue<>(candidateOrder), new PriorityQueue<>(candidateOrder), new int[candidateGroups.size()]);
			for (int groupIndex = 0; groupIndex < candidateGroups.size(); groupIndex++) {
				List<Candidate> group = candidateGroups.get(groupIndex);
				group.sort(Search::compareCandidates);
				Candidate candidate = nextAcceptedCandidate(group, expansion.nextCandidate, groupIndex);
				if (candidate != null) {
					expansion.offer(new CandidateCursor(groupIndex, 0, candidate));
				}
			}
			return expansion;
		}

		/** The same elevation test as the beam reserve and choose(): below launch height under a level/higher target. */
		private boolean descendsUnderElevatedTarget(Candidate candidate) {
			int launchY = this.request.launch().getY();
			return this.request.target().getY() >= launchY && candidate.landing().getY() < launchY;
		}

		private Candidate nextAcceptedCandidate(List<Candidate> group, int[] nextCandidate, int groupIndex) {
			while (nextCandidate[groupIndex] < group.size()) {
				Candidate candidate = group.get(nextCandidate[groupIndex]++);
				PlayerParkourTrail.Link hop = link(candidate.takeoff(), candidate.landing(), this.request.now());
				if (!this.request.rejected().test(hop)) {
					return candidate;
				}
			}
			return null;
		}

		/** Same-level crown-top stands connected to {@code start} within the run-up radius. */
		private List<BlockPos> walkableArea(BlockPos start) {
			List<BlockPos> cached = this.shared.walkableAreas.get(start);
			if (cached != null) {
				return cached;
			}
			List<BlockPos> area = new ArrayList<>();
			Set<BlockPos> seen = new HashSet<>();
			ArrayDeque<BlockPos> queue = new ArrayDeque<>();
			queue.add(start);
			seen.add(start);
			while (!queue.isEmpty()) {
				BlockPos cell = queue.removeFirst();
				area.add(cell);
				for (BlockPos next : List.of(cell.north(), cell.south(), cell.east(), cell.west())) {
					if (chebyshev(start, next) <= RUN_UP_RADIUS && seen.add(next) && safeStand(next)) {
						queue.addLast(next);
					}
				}
			}
			List<BlockPos> result = List.copyOf(area);
			this.shared.walkableAreas.put(start.toImmutable(), result);
			return result;
		}

		/** The stand itself plus the best few crown edges reachable by a straight supported run-up. */
		private List<Takeoff> takeoffs(Node node) {
			List<Takeoff> cached = this.shared.takeoffEdges.get(node.pos);
			if (cached != null) {
				return cached;
			}
			List<Takeoff> edges = new ArrayList<>();
			for (BlockPos cell : node.area) {
				if (!cell.equals(node.pos) && isEdge(cell) && this.view.runUpClear(node.pos, cell, this::safeStand)) {
					edges.add(new Takeoff(cell, chebyshev(node.pos, cell)));
				}
			}
			BlockPos target = this.request.target();
			edges.sort(Comparator.comparingDouble((Takeoff takeoff) -> distance(takeoff.cell(), target))
					.thenComparingInt(Takeoff::runUp)
					.thenComparing(Takeoff::cell, AutonomousParkourPlanner::compareBlocks));
			List<Takeoff> takeoffs = new ArrayList<>();
			takeoffs.add(new Takeoff(node.pos, 0));
			// Do not discard crown edges before seeing the landings they expose. The crown itself is
			// already bounded by RUN_UP_RADIUS, while expand() separately caps expensive jumpClear
			// validations. Preselecting only the target-nearest edges can erase the only useful
			// sideways takeoff on an irregular crown before physical candidate ranking even begins.
			takeoffs.addAll(edges);
			List<Takeoff> result = List.copyOf(takeoffs);
			this.shared.takeoffEdges.put(node.pos.toImmutable(), result);
			return result;
		}

		/** Only a stand with an unsupported neighbour can start a hop that crosses a gap. */
			private boolean isEdge(BlockPos cell) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						if ((dx != 0 || dz != 0)
								&& standState(cell.add(dx, 0, dz)) == StandState.UNSAFE) {
							return true;
						}
					}
				}
				return false;
			}

		/** Better candidate first: lower rank, shorter run-up, then coordinates. */
		private static int compareCandidates(Candidate first, Candidate second) {
			int order = Double.compare(first.rank(), second.rank());
			if (order == 0) {
				order = Integer.compare(first.runUp(), second.runUp());
			}
			if (order == 0) {
				order = compareBlocks(first.landing(), second.landing());
			}
			return order != 0 ? order : compareBlocks(first.takeoff(), second.takeoff());
		}

		private double pursuitValue(BlockPos end, int depth, double reversalPenalty) {
			return routeProgress(this.request.launch(), end, this.request.target(), depth) - reversalPenalty;
		}

		private double value(BlockPos end, int depth, double reversalPenalty, int demonstratedHops) {
			return pursuitValue(end, depth, reversalPenalty)
					+ DEMONSTRATED_STAND_BONUS * Math.min(MAX_DEMONSTRATED_BONUS_HOPS, demonstratedHops);
		}

		private List<Node> firstHopFrontier(List<Node> firstHops) {
			List<Node> ranked = new ArrayList<>(firstHops);
			ranked.sort(Comparator.comparing((Node node) -> this.request.discouraged().test(node.hop))
					.thenComparing(Search::compareRoutes));
			return ranked;
		}

		/** Keeps the best few partial routes while preserving diversity across first hops. */
			private List<Node> beam(List<Node> layer) {
				List<Node> ranked = new ArrayList<>(layer);
				ranked.sort(Search::compareRoutes);
				List<Node> kept = new ArrayList<>(BEAM_WIDTH);
				Map<PlayerParkourTrail.Link, Integer> perFirstHop = new HashMap<>();
				for (Node node : ranked) {
				if (kept.size() >= BEAM_WIDTH) {
					break;
				}
				int used = perFirstHop.merge(node.firstHop(), 1, Integer::sum);
					if (used <= MAX_BEAM_ROUTES_PER_FIRST_HOP) {
						kept.add(node);
					}
				}
				// The per-first-hop quota protects route diversity, but it must not waste beam slots.
				// When fewer distinct first hops exist, fill the remaining capacity with the best
				// siblings instead of pruning a deeper continuation solely because it ranked third.
				for (Node node : ranked) {
					if (kept.size() >= BEAM_WIDTH) {
						break;
					}
					if (!kept.contains(node)) {
						kept.add(node);
					}
				}
				// A lower route can have much better immediate distance gain while an elevated prefix
				// needs one more sideways hop before it pays off. Preserve distinct elevated first-hop
				// hypotheses up to the beam's fallback reserve when chasing a level/higher target. Ranking
				// cannot tell which sub-threshold prefix owns the continuation until the next bounded layer.
				int launchY = this.request.launch().getY();
				if (this.request.target().getY() >= launchY) {
					Set<PlayerParkourTrail.Link> elevatedFirstHops = new HashSet<>();
					Map<PlayerParkourTrail.Link, Integer> elevatedCounts = new HashMap<>();
					kept.stream().filter(node -> node.landingsAtOrAbove(launchY)).forEach(node -> {
						elevatedFirstHops.add(node.firstHop());
						elevatedCounts.merge(node.firstHop(), 1, Integer::sum);
					});
					for (Node elevated : ranked) {
						if (elevatedFirstHops.size() >= MIN_ELEVATED_BEAM_FIRST_HOPS) {
							break;
						}
						if (!elevated.landingsAtOrAbove(launchY) || elevatedFirstHops.contains(elevated.firstHop())
								|| kept.contains(elevated)) {
							continue;
						}
						if (kept.size() < BEAM_WIDTH) {
							kept.add(elevated);
							elevatedFirstHops.add(elevated.firstHop());
							elevatedCounts.merge(elevated.firstHop(), 1, Integer::sum);
							continue;
						}
						int replacement = -1;
						// Prefer removing the worst redundant elevated sibling so the fallback slot survives.
						for (int i = kept.size() - 1; i >= 0; i--) {
							Node current = kept.get(i);
							if (current.landingsAtOrAbove(launchY)
									&& elevatedCounts.getOrDefault(current.firstHop(), 0) > 1) {
								replacement = i;
								break;
							}
						}
						if (replacement < 0) {
							for (int i = kept.size() - 1; i >= 0; i--) {
								if (!kept.get(i).landingsAtOrAbove(launchY)) {
									replacement = i;
									break;
								}
							}
						}
						if (replacement >= 0) {
							Node removed = kept.set(replacement, elevated);
							if (removed.landingsAtOrAbove(launchY)) {
								elevatedCounts.computeIfPresent(removed.firstHop(), (ignored, count) -> count > 1 ? count - 1 : null);
							}
							elevatedFirstHops.add(elevated.firstHop());
							elevatedCounts.merge(elevated.firstHop(), 1, Integer::sum);
						}
					}
				}
				return kept;
			}

		private Optional<Route> choose(List<Node> routes) {
			List<Node> eligible = routes.stream()
					// Demonstrated player evidence may rank otherwise viable routes, but it cannot
					// manufacture the minimum real pursuit gain required to jump at all.
					.filter(node -> pursuitValue(node.pos, node.depth, node.reversalPenalty)
							+ SCORE_EPSILON >= MIN_ROUTE_PROGRESS)
					// Do not value a future hop the executor will categorically reject under
					// a level/higher target. Replan from a real landed stand instead.
					.filter(node -> retainedHopsAdmissible(node.hops(), this.request.target()))
					.toList();
			// An elevated chase descends only when no bounded elevated continuation exists. The
			// check spans every eligible route so a soft first-hop preference cannot hide the only
			// elevated continuation and accidentally authorize a drop.
			int launchY = this.request.launch().getY();
			List<Node> pool = eligible;
				if (this.request.target().getY() >= launchY
						&& pool.stream().anyMatch(node -> node.depth >= 2 && node.landingsAtOrAbove(launchY))) {
					pool = pool.stream().filter(node -> node.landingsAtOrAbove(launchY)).toList();
				}
			List<Node> preferred = pool.stream()
					.filter(node -> !this.request.discouraged().test(node.firstHop()))
					.toList();
			if (!preferred.isEmpty()) {
				pool = preferred;
			}

			return pool.stream().min(Search::compareRoutes).map(node -> new Route(
					node.hops(), node.value, this.request.target(), this.shared.standChecks, this.shared.jumpChecks));
		}

		/** Total order: higher value, fewer hops, shorter run-ups, then coordinates from the first hop on. */
		private static int compareRoutes(Node first, Node second) {
			if (Math.abs(first.value - second.value) > SCORE_EPSILON) {
				return first.value > second.value ? -1 : 1;
			}
			if (first.depth != second.depth) {
				return Integer.compare(first.depth, second.depth);
			}
			if (first.runUp != second.runUp) {
				return Integer.compare(first.runUp, second.runUp);
			}
			List<PlayerParkourTrail.Link> firstHops = first.hops();
			List<PlayerParkourTrail.Link> secondHops = second.hops();
			for (int i = 0; i < firstHops.size(); i++) {
				int order = compareBlocks(firstHops.get(i).landing(), secondHops.get(i).landing());
				if (order == 0) {
					order = compareBlocks(firstHops.get(i).launch(), secondHops.get(i).launch());
				}
				if (order != 0) {
					return order;
				}
			}
			return 0;
		}
	}
}
