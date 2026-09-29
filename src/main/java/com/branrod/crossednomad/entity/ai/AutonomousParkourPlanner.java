package com.branrod.crossednomad.entity.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
	private static final double MAX_HORIZONTAL_DISTANCE_SQUARED = 3.5D * 3.5D;
	private static final int HORIZONTAL_REACH = 3;
	private static final int MIN_VERTICAL_DELTA = -2;
	private static final int MAX_VERTICAL_DELTA = 1;
	/** How far across a crown top Named may run up to a takeoff edge within one hop. */
	private static final int RUN_UP_RADIUS = 3;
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

	private static final int MAX_ROUTE_HOPS = 4;
	private static final int MAX_TAKEOFFS_PER_NODE = 8;
	private static final int MAX_FIRST_HOP_CHECKS = 24;
	private static final int MAX_EXPANDED_FIRST_HOPS = 8;
	private static final int BEAM_WIDTH = 6;
	private static final int MAX_BEAM_ROUTES_PER_FIRST_HOP = 2;
	private static final int MAX_DEEP_CHECKS_PER_NODE = 6;
	/** Hard cap on world-backed corridor validations for one plan (the sum of the layer budgets). */
	static final int MAX_JUMP_CHECKS = MAX_FIRST_HOP_CHECKS
			+ (MAX_EXPANDED_FIRST_HOPS + (MAX_ROUTE_HOPS - 2) * BEAM_WIDTH) * MAX_DEEP_CHECKS_PER_NODE;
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
		if (view == null || request == null || request.launch() == null || request.target() == null) {
			return Optional.empty();
		}
		Search search = new Search(view, request);
		if (!search.safeStand(request.launch())) {
			return Optional.empty();
		}

		Node root = new Node(request.launch().toImmutable(), null, null, 0, 0, 0.0D, 0, 0.0D);
		List<Node> routes = new ArrayList<>();
		List<Node> layer = search.expand(root, MAX_FIRST_HOP_CHECKS);
		routes.addAll(layer);
		for (int depth = 2; depth <= MAX_ROUTE_HOPS && !layer.isEmpty(); depth++) {
			List<Node> frontier = depth == 2
					? search.firstHopFrontier(layer)
					: search.beam(layer);
			List<Node> next = new ArrayList<>();
			for (Node node : frontier) {
				next.addAll(search.expand(node, MAX_DEEP_CHECKS_PER_NODE));
			}
			routes.addAll(next);
			layer = next;
		}

		return search.choose(routes);
	}

	/** Revalidates one hop's jump from a concrete takeoff; nothing is assumed from planning time. */
	static Optional<PlayerParkourTrail.Link> hopFrom(View view, BlockPos source, BlockPos landing, long now) {
		if (view == null || source == null || landing == null) {
			return Optional.empty();
		}
		int dx = landing.getX() - source.getX();
		int dy = landing.getY() - source.getY();
		int dz = landing.getZ() - source.getZ();
		double horizontalDistanceSquared = dx * dx + dz * dz;
		if (horizontalDistanceSquared < MIN_HORIZONTAL_DISTANCE_SQUARED
				|| horizontalDistanceSquared > MAX_HORIZONTAL_DISTANCE_SQUARED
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
	 * A run-up stays on one level and every cell of the rectangle spanned by its ends is a safe
	 * stand, so walking straight from one to the other never passes over a hole or an edge.
	 */
	static boolean runUpClear(Predicate<BlockPos> safeStand, BlockPos from, BlockPos to) {
		if (from == null || to == null || from.getY() != to.getY() || chebyshev(from, to) > RUN_UP_RADIUS) {
			return false;
		}
		int minX = Math.min(from.getX(), to.getX());
		int maxX = Math.max(from.getX(), to.getX());
		int minZ = Math.min(from.getZ(), to.getZ());
		int maxZ = Math.max(from.getZ(), to.getZ());
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				if (!safeStand.test(new BlockPos(x, from.getY(), z))) {
					return false;
				}
			}
		}
		return true;
	}

	private static PlayerParkourTrail.Link link(BlockPos source, BlockPos landing, long now) {
		int dx = landing.getX() - source.getX();
		int dz = landing.getZ() - source.getZ();
		return new PlayerParkourTrail.Link(
				source.toImmutable(), landing.toImmutable(), now, now,
				dx * dx + dz * dz, landing.getY() - source.getY());
	}

	private static boolean startsAcrossGap(Predicate<BlockPos> safeStand, BlockPos source, BlockPos landing) {
		int stepX = Integer.signum(landing.getX() - source.getX());
		int stepZ = Integer.signum(landing.getZ() - source.getZ());
		if (stepX == 0 && stepZ == 0) {
			return false;
		}
		BlockPos first = source.add(stepX, 0, stepZ);
		return !first.equals(landing) && !safeStand.test(first);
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
	}

	record Request(
			BlockPos launch,
			BlockPos target,
			long now,
			Predicate<PlayerParkourTrail.Link> rejected,
			Predicate<PlayerParkourTrail.Link> discouraged,
			Set<BlockPos> demonstratedStands) {
		Request {
			rejected = rejected == null ? ignored -> false : rejected;
			discouraged = discouraged == null ? ignored -> false : discouraged;
			demonstratedStands = demonstratedStands == null ? Set.of() : Set.copyOf(demonstratedStands);
		}

		static Request of(BlockPos launch, BlockPos target, long now) {
			return new Request(launch, target, now, null, null, null);
		}

		Request withRejected(Predicate<PlayerParkourTrail.Link> value) {
			return new Request(this.launch, this.target, this.now, value, this.discouraged, this.demonstratedStands);
		}

		/** Soft preference: discouraged first hops are used only when no other eligible route exists. */
		Request withDiscouraged(Predicate<PlayerParkourTrail.Link> value) {
			return new Request(this.launch, this.target, this.now, this.rejected, value, this.demonstratedStands);
		}

		Request withDemonstratedStands(Set<BlockPos> value) {
			return new Request(this.launch, this.target, this.now, this.rejected, this.discouraged, value);
		}
	}

	/** Each hop's launch is its takeoff edge; reaching it from the previous landing is a run-up. */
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

	private static final class Search {
		private final View view;
		private final Request request;
		private final Map<BlockPos, Boolean> stands = new HashMap<>();
		private int standChecks;
		private int jumpChecks;

		private Search(View view, Request request) {
			this.view = view;
			this.request = request;
		}

		private boolean safeStand(BlockPos feet) {
			Boolean cached = this.stands.get(feet);
			if (cached != null) {
				return cached;
			}
			if (this.standChecks >= MAX_STAND_CHECKS) {
				return false;
			}
			this.standChecks++;
			boolean safe = this.view.safeStand(feet);
			this.stands.put(feet.toImmutable(), safe);
			return safe;
		}

		private boolean jumpClear(BlockPos source, BlockPos landing) {
			if (this.jumpChecks >= MAX_JUMP_CHECKS) {
				return false;
			}
			this.jumpChecks++;
			return this.view.jumpClear(source, landing);
		}

		/**
		 * Cheap geometry first (crown area, run-up edges, landing stands, gap crossing, loop
		 * rejection), then corridor validation only for the best-ranked few candidates.
		 */
		private List<Node> expand(Node node, int checkLimit) {
			BlockPos target = this.request.target();
			node.area = walkableArea(node.pos);
			// Every stand walkable from anywhere already on this route, including here. Landing
			// beside one of them means the jumps only reached somewhere Named could walk to.
			LongOpenHashSet occupied = new LongOpenHashSet();
			for (Node visited = node; visited != null; visited = visited.parent) {
				for (BlockPos cell : visited.area) {
					occupied.add(cell.asLong());
				}
			}

			Map<BlockPos, Candidate> bestPerLanding = new HashMap<>();
			for (Takeoff takeoff : takeoffs(node)) {
				BlockPos source = takeoff.cell();
				for (int dy = MIN_VERTICAL_DELTA; dy <= MAX_VERTICAL_DELTA; dy++) {
					for (int dx = -HORIZONTAL_REACH; dx <= HORIZONTAL_REACH; dx++) {
						for (int dz = -HORIZONTAL_REACH; dz <= HORIZONTAL_REACH; dz++) {
							double horizontalDistanceSquared = dx * dx + dz * dz;
							if (horizontalDistanceSquared < MIN_HORIZONTAL_DISTANCE_SQUARED
									|| horizontalDistanceSquared > MAX_HORIZONTAL_DISTANCE_SQUARED) {
								continue;
							}
							BlockPos landing = source.add(dx, dy, dz);
							if (nearAny(landing, occupied)
									|| !safeStand(landing)
									|| !startsAcrossGap(this::safeStand, source, landing)) {
								continue;
							}
							Candidate candidate = new Candidate(source, landing.toImmutable(), dx, dz, takeoff.runUp(),
									distance(landing, target) + reversalCost(node.hop, dx, dz));
							bestPerLanding.merge(candidate.landing(), candidate,
									(current, other) -> compareCandidates(other, current) < 0 ? other : current);
						}
					}
				}
			}
			List<Candidate> candidates = new ArrayList<>(bestPerLanding.values());
			candidates.sort(Search::compareCandidates);

			List<Node> children = new ArrayList<>();
			int checked = 0;
			for (Candidate candidate : candidates) {
				if (checked >= checkLimit) {
					break;
				}
				PlayerParkourTrail.Link hop = link(candidate.takeoff(), candidate.landing(), this.request.now());
				if (this.request.rejected().test(hop)) {
					continue;
				}
				checked++;
				if (!jumpClear(candidate.takeoff(), candidate.landing())) {
					continue;
				}
				boolean demonstrated = this.request.demonstratedStands().stream()
						.anyMatch(stand -> near(stand, candidate.landing()));
				int depth = node.depth + 1;
				int runUp = node.runUp + candidate.runUp();
				double reversalPenalty = node.reversalPenalty + reversalCost(node.hop, candidate.dx(), candidate.dz());
				int demonstratedHops = node.demonstratedHops + (demonstrated ? 1 : 0);
				children.add(new Node(candidate.landing(), node, hop, depth, runUp, reversalPenalty, demonstratedHops,
						value(candidate.landing(), depth, reversalPenalty, demonstratedHops)));
			}
			return children;
		}

		/** Same-level crown-top stands connected to {@code start} within the run-up radius. */
		private List<BlockPos> walkableArea(BlockPos start) {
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
			return area;
		}

		/** The stand itself plus the best few crown edges reachable by a straight supported run-up. */
		private List<Takeoff> takeoffs(Node node) {
			List<Takeoff> edges = new ArrayList<>();
			for (BlockPos cell : node.area) {
				if (!cell.equals(node.pos) && isEdge(cell) && runUpClear(this::safeStand, node.pos, cell)) {
					edges.add(new Takeoff(cell, chebyshev(node.pos, cell)));
				}
			}
			BlockPos target = this.request.target();
			edges.sort(Comparator.comparingDouble((Takeoff takeoff) -> distance(takeoff.cell(), target))
					.thenComparingInt(Takeoff::runUp)
					.thenComparing(Takeoff::cell, AutonomousParkourPlanner::compareBlocks));
			List<Takeoff> takeoffs = new ArrayList<>();
			takeoffs.add(new Takeoff(node.pos, 0));
			takeoffs.addAll(edges.size() < MAX_TAKEOFFS_PER_NODE ? edges : edges.subList(0, MAX_TAKEOFFS_PER_NODE - 1));
			return takeoffs;
		}

		/** Only a stand with an unsupported neighbour can start a hop that crosses a gap. */
		private boolean isEdge(BlockPos cell) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if ((dx != 0 || dz != 0) && !safeStand(cell.add(dx, 0, dz))) {
						return true;
					}
				}
			}
			return false;
		}

		private static boolean nearAny(BlockPos landing, LongOpenHashSet cells) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						if (cells.contains(BlockPos.asLong(landing.getX() + dx, landing.getY() + dy, landing.getZ() + dz))) {
							return true;
						}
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

		private double value(BlockPos end, int depth, double reversalPenalty, int demonstratedHops) {
			return routeProgress(this.request.launch(), end, this.request.target(), depth)
					- reversalPenalty
					+ DEMONSTRATED_STAND_BONUS * Math.min(MAX_DEMONSTRATED_BONUS_HOPS, demonstratedHops);
		}

		private List<Node> firstHopFrontier(List<Node> firstHops) {
			List<Node> ranked = new ArrayList<>(firstHops);
			ranked.sort(Comparator.comparing((Node node) -> this.request.discouraged().test(node.hop))
					.thenComparing(Search::compareRoutes));
			return ranked.size() <= MAX_EXPANDED_FIRST_HOPS ? ranked : ranked.subList(0, MAX_EXPANDED_FIRST_HOPS);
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
			return kept;
		}

		private Optional<Route> choose(List<Node> routes) {
			List<Node> eligible = routes.stream()
					.filter(node -> node.value + SCORE_EPSILON >= MIN_ROUTE_PROGRESS)
					.toList();
			List<Node> pool = eligible.stream()
					.filter(node -> !this.request.discouraged().test(node.firstHop()))
					.toList();
			if (pool.isEmpty()) {
				pool = eligible;
			}

			// An elevated chase descends only when no bounded elevated continuation exists. The
			// check spans the whole pool so the choice never depends on candidate order.
			int launchY = this.request.launch().getY();
			if (this.request.target().getY() >= launchY
					&& pool.stream().anyMatch(node -> node.depth >= 2 && node.landingsAtOrAbove(launchY))) {
				pool = pool.stream().filter(node -> node.firstHop().verticalDelta() >= 0).toList();
			}

			return pool.stream().min(Search::compareRoutes).map(node -> new Route(
					node.hops(), node.value, this.request.target(), this.standChecks, this.jumpChecks));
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
