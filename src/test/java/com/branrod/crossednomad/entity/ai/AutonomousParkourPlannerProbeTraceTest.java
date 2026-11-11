package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

/** Source-arm comparison: the exact same test is also run against the pinned control planner. */
final class AutonomousParkourPlannerProbeTraceTest {
	@Test
	void mixedCrownAndBoundsPreserveOrderedPhysicalProbeTrace() throws Exception {
		for (BlockPos origin : List.of(new BlockPos(0, 10, 0), new BlockPos(-300, -60, 451),
				new BlockPos(29_999_980, 315, -29_999_980))) {
			Set<BlockPos> safe = new HashSet<>();
			for (int x = -3; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) safe.add(origin.add(x, 0, z));
			}
			for (BlockPos offset : List.of(new BlockPos(6, 0, 2), new BlockPos(9, 0, 2),
					new BlockPos(5, -2, 0), new BlockPos(5, 0, -1), new BlockPos(7, 1, -2),
					new BlockPos(10, 1, -2), new BlockPos(12, 0, 0))) {
				safe.add(origin.add(offset));
			}
			TraceView view = new TraceView(safe, true);
			var route = AutonomousParkourPlanner.planRouteOrdinaryFirst(view,
					AutonomousParkourPlanner.Request.of(origin, origin.add(12, 0, 2), 4242L));
			assertTrue(view.stands > 0 && view.jumps > 0 && view.runUps > 0 && view.preflights > 0,
					"the comparison must exercise physical stands, corridors, run-ups and first-hop preflights");
			view.trace.append("route=").append(route).append('\n');
			System.out.println("PARKOUR_TRACE mixed " + origin + " " + view.digest());
		}
	}

	@Test
	void exhaustedBudgetPreservesUnknownAndOrderedPhysicalProbeTrace() throws Exception {
		BlockPos launch = new BlockPos(0, 10, 0);
		Set<BlockPos> safe = new HashSet<>();
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) safe.add(new BlockPos(x, 10, z));
		}
		List<BlockPos> anchors = List.of(new BlockPos(-6, 11, 0), new BlockPos(6, 11, 0),
				new BlockPos(0, 8, 6), new BlockPos(2, 8, 6), new BlockPos(-4, 8, 6), new BlockPos(4, 8, 6),
				new BlockPos(-6, 11, -2), new BlockPos(6, 11, -2), new BlockPos(-6, 8, 4), new BlockPos(6, 8, 4),
				new BlockPos(-6, 11, -4), new BlockPos(6, 11, -4), new BlockPos(-6, 8, 2), new BlockPos(6, 8, 2),
				new BlockPos(0, 11, -6), new BlockPos(-4, 11, -6), new BlockPos(4, 11, -6), new BlockPos(-6, 8, -2));
		for (BlockPos anchor : anchors) {
			safe.add(anchor);
			for (int distance = 1; distance <= 3; distance++) {
				if (Math.abs(anchor.getX()) == 6) {
					safe.add(anchor.add(Integer.signum(anchor.getX()) * distance, 0, 0));
				} else if (Math.abs(anchor.getZ()) == 6) {
					safe.add(anchor.add(0, 0, Integer.signum(anchor.getZ()) * distance));
				}
			}
		}
		BlockPos source = new BlockPos(-6, 8, -2);
		BlockPos falseLanding = new BlockPos(-8, 9, -2);
		safe.add(new BlockPos(-7, 8, -2));
		safe.add(falseLanding);
		TraceView view = new TraceView(safe, false);
		var route = AutonomousParkourPlanner.planRoute(view,
				AutonomousParkourPlanner.Request.of(launch, new BlockPos(0, 60, 20), 2500L));
		assertEquals(AutonomousParkourPlanner.MAX_STAND_CHECKS, view.stands);
		assertTrue(!view.checkedJumps.contains(source + " -> " + falseLanding), "UNKNOWN is not a certified gap");
		view.trace.append("route=").append(route).append('\n');
		System.out.println("PARKOUR_TRACE exhausted " + view.digest());
	}

	private static final class TraceView implements AutonomousParkourPlanner.View {
		private final Set<BlockPos> safe;
		private final boolean dynamicPreflight;
		private final StringBuilder trace = new StringBuilder();
		private final Set<String> checkedJumps = new HashSet<>();
		private int stands, jumps, runUps, preflights;

		private TraceView(Set<BlockPos> safe, boolean dynamicPreflight) {
			this.safe = safe;
			this.dynamicPreflight = dynamicPreflight;
		}

		@Override public boolean safeStand(BlockPos feet) {
			stands++;
			boolean result = safe.contains(feet);
			trace.append("stand ").append(feet).append(' ').append(result).append('\n');
			return result;
		}

		@Override public boolean jumpClear(BlockPos source, BlockPos landing) {
			jumps++;
			checkedJumps.add(source + " -> " + landing);
			boolean result = !dynamicPreflight || jumps % 5 != 0;
			trace.append("jump ").append(source).append(' ').append(landing).append(' ').append(result).append('\n');
			return result;
		}

		@Override public boolean runUpClear(BlockPos from, BlockPos to, Predicate<BlockPos> cachedSafeStand) {
			runUps++;
			trace.append("runup ").append(from).append(' ').append(to).append('\n');
			return AutonomousParkourPlanner.View.super.runUpClear(from, to, cachedSafeStand);
		}

		@Override public boolean firstHopExecutable(BlockPos stand, PlayerParkourTrail.Link planned) {
			preflights++;
			boolean result = !dynamicPreflight || preflights % 7 != 0;
			trace.append("preflight ").append(stand).append(' ').append(planned).append(' ').append(result).append('\n');
			return result;
		}

		private String digest() throws Exception {
			return "stands=" + stands + " jumps=" + jumps + " runUps=" + runUps + " preflights=" + preflights
					+ " sha256=" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
							.digest(trace.toString().getBytes(StandardCharsets.UTF_8)));
		}
	}
}
