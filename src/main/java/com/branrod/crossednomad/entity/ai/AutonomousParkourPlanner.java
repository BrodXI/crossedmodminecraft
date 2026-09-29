package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import net.minecraft.util.math.BlockPos;

/**
 * Small bounded planner for one self-selected parkour jump. Execution remains in
 * {@link PlayerParkourReplay}; this class only decides which safe gap is worth jumping.
 */
final class AutonomousParkourPlanner {
	private static final double MIN_HORIZONTAL_DISTANCE_SQUARED = 1.5D * 1.5D;
	private static final double MAX_HORIZONTAL_DISTANCE_SQUARED = 3.5D * 3.5D;
	private static final int MIN_VERTICAL_DELTA = -2;
	private static final int MAX_VERTICAL_DELTA = 1;
	private static final double MIN_ROUTE_PROGRESS_SQUARED = 1.0D;
	private static final int MAX_FIRST_HOP_CANDIDATES = 24;
	private static final int MAX_SECOND_HOP_CANDIDATES = 16;

	private AutonomousParkourPlanner() {
	}

	static Optional<PlayerParkourTrail.Link> plan(
			View view,
			BlockPos launch,
			BlockPos target,
			long now,
			Predicate<PlayerParkourTrail.Link> rejected) {
		return planInternal(view, launch, target, now, rejected);
	}

	static Optional<PlayerParkourTrail.Link> plan(
			View view,
			BlockPos launch,
			BlockPos target,
			long now,
			Predicate<PlayerParkourTrail.Link> rejected,
			Predicate<PlayerParkourTrail.Link> discouraged) {
		Predicate<PlayerParkourTrail.Link> rejection = rejected == null ? ignored -> false : rejected;
		Predicate<PlayerParkourTrail.Link> preference = discouraged == null ? ignored -> false : discouraged;
		Optional<PlayerParkourTrail.Link> preferred = planInternal(
				view, launch, target, now, link -> rejection.test(link) || preference.test(link));
		return preferred.isPresent() ? preferred : planInternal(view, launch, target, now, rejection);
	}

	private static Optional<PlayerParkourTrail.Link> planInternal(
			View view,
			BlockPos launch,
			BlockPos target,
			long now,
			Predicate<PlayerParkourTrail.Link> rejected) {
		if (view == null || launch == null || target == null || !view.safeStand(launch)) {
			return Optional.empty();
		}

		Predicate<PlayerParkourTrail.Link> rejection = rejected == null ? ignored -> false : rejected;
		double startDistance = squaredDistance(launch, target);
		boolean preserveElevation = target.getY() >= launch.getY();
		List<PlayerParkourTrail.Link> firstHops = candidates(view, launch, now, rejection, MAX_FIRST_HOP_CANDIDATES);
		// One total order for all routes. Descent eligibility depends on whether ANY elevated
		// continuation exists, never on which route was the running best when a drop was scored.
		RouteChoice best = null;
		RouteChoice bestWithoutDescent = null;
		boolean elevatedContinuationExists = false;

		for (PlayerParkourTrail.Link first : firstHops) {
			boolean descends = first.verticalDelta() < 0;
			double firstDistance = squaredDistance(first.landing(), target);
			if (firstDistance + MIN_ROUTE_PROGRESS_SQUARED <= startDistance) {
				RouteChoice route = new RouteChoice(first, firstDistance, 1);
				best = closer(best, route);
				if (!descends) {
					bestWithoutDescent = closer(bestWithoutDescent, route);
				}
			}

			for (PlayerParkourTrail.Link second : candidates(
					view, first.landing(), now, rejection, MAX_SECOND_HOP_CANDIDATES)) {
				if (second.landing().equals(launch)) {
					continue;
				}
				double finalDistance = squaredDistance(second.landing(), target);
				if (finalDistance + MIN_ROUTE_PROGRESS_SQUARED <= startDistance) {
					RouteChoice route = new RouteChoice(first, finalDistance, 2);
					best = closer(best, route);
					if (!descends) {
						bestWithoutDescent = closer(bestWithoutDescent, route);
					}
					elevatedContinuationExists |= first.landing().getY() >= launch.getY()
							&& second.landing().getY() >= launch.getY();
				}
			}
		}

		// An elevated chase descends only when no bounded elevated continuation exists.
		RouteChoice chosen = preserveElevation && elevatedContinuationExists ? bestWithoutDescent : best;
		return chosen == null ? Optional.empty() : Optional.of(chosen.first());
	}

	private static List<PlayerParkourTrail.Link> candidates(
			View view,
			BlockPos source,
			long now,
			Predicate<PlayerParkourTrail.Link> rejected,
			int limit) {
		List<PlayerParkourTrail.Link> result = new ArrayList<>();
		for (int dy = MIN_VERTICAL_DELTA; dy <= MAX_VERTICAL_DELTA; dy++) {
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					double horizontalDistanceSquared = dx * dx + dz * dz;
					if (horizontalDistanceSquared < MIN_HORIZONTAL_DISTANCE_SQUARED
							|| horizontalDistanceSquared > MAX_HORIZONTAL_DISTANCE_SQUARED) {
						continue;
					}

					BlockPos landing = source.add(dx, dy, dz);
					if (!view.safeStand(landing)
							|| !startsAcrossGap(view, source, landing)
							|| !view.jumpClear(source, landing)) {
						continue;
					}

					PlayerParkourTrail.Link link = new PlayerParkourTrail.Link(
							source.toImmutable(), landing.toImmutable(), now, now,
							horizontalDistanceSquared, dy);
					if (!rejected.test(link)) {
						result.add(link);
					}
				}
			}
		}

		result.sort(Comparator
				.comparingDouble(PlayerParkourTrail.Link::horizontalDistanceSquared)
				.thenComparingInt(link -> Math.abs(link.verticalDelta()))
				.thenComparingInt(link -> link.landing().getX())
				.thenComparingInt(link -> link.landing().getY())
				.thenComparingInt(link -> link.landing().getZ()));
		return result.size() <= limit ? result : List.copyOf(result.subList(0, limit));
	}

	private static boolean startsAcrossGap(View view, BlockPos source, BlockPos landing) {
		int stepX = Integer.signum(landing.getX() - source.getX());
		int stepZ = Integer.signum(landing.getZ() - source.getZ());
		if (stepX == 0 && stepZ == 0) {
			return false;
		}
		BlockPos first = source.add(stepX, 0, stepZ);
		return !first.equals(landing) && !view.safeStand(first);
	}

	private static RouteChoice closer(RouteChoice current, RouteChoice candidate) {
		if (current == null) {
			return candidate;
		}
		int distance = Double.compare(candidate.finalDistanceSquared(), current.finalDistanceSquared());
		if (distance < 0) {
			return candidate;
		}
		if (distance > 0) {
			return current;
		}
		if (candidate.hops() < current.hops()) {
			return candidate;
		}
		return current;
	}

	private static double squaredDistance(BlockPos first, BlockPos second) {
		double dx = first.getX() - second.getX();
		double dy = first.getY() - second.getY();
		double dz = first.getZ() - second.getZ();
		return dx * dx + dy * dy + dz * dz;
	}

	interface View {
		boolean safeStand(BlockPos feet);

		boolean jumpClear(BlockPos source, BlockPos landing);
	}

	private record RouteChoice(
			PlayerParkourTrail.Link first,
			double finalDistanceSquared,
			int hops) {
	}
}
