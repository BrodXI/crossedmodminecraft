package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Capabilities;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Cell;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainView;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.util.math.BlockPos;

/**
 * Deterministic headless replay of the live jungle-canopy PURSUIT run. The saved
 * geometry was captured after the run, so every cobblestone the Named Crew placed
 * after an event's tick is removed before that event is replayed.
 */
final class CrossedJungleReplayPlannerTest {
	private static final String RESOURCE = "crossed_jungle_replay_1940.txt";
	private static final int MIN_X = -100;
	private static final int MAX_X = -60;
	private static final int MIN_Z = 30;
	private static final int MAX_Z = 90;
	private static final int MIN_Y = 60;
	private static final int MAX_Y = 85;

	/** tick, x, y, z of each live cobblestone placement (19:38-19:40). */
	private static final int[][] PLACEMENTS = {
			{1176, -74, 68, 79}, {1183, -76, 68, 80}, {1205, -76, 69, 79}, {1207, -76, 69, 80},
			{1217, -76, 70, 79}, {1219, -76, 71, 80}, {1301, -76, 68, 73}, {1327, -77, 69, 73},
			{1494, -78, 65, 65}, {1505, -78, 66, 65}, {1515, -78, 67, 65}, {1517, -78, 68, 64},
			{1549, -78, 69, 63}, {2468, -86, 68, 49}, {2479, -86, 69, 49}, {2489, -86, 70, 49},
			{2491, -86, 71, 48}, {2523, -85, 72, 48}, {2537, -85, 73, 49}, {2657, -84, 74, 49},
			{2704, -84, 74, 48}, {2723, -84, 74, 47}, {2745, -84, 74, 46}, {3102, -90, 75, 26}
	};

	/**
	 * Live event 1 (tick 2314, Named Crew PURSUIT): the player stands on jungle leaves at
	 * (-87,76,49) with its body overhanging into (-87,77,50), so the exact objective's floor
	 * (-87,76,50) is a vine. The vines (-87,72..75,50) hang from it (all north-attached with
	 * air to their north), so CrossedWorldModificationPolicy.canPlace refuses to replace any
	 * of (-87,73..76,50). The exact cell is therefore structurally unoccupiable, every pass
	 * exhausted without a goal or an admissible staged continuation, and the live mob got
	 * no plan. The open column (-86,69..79,50) beside the player is a complete, legal
	 * nine-pillar climb to a body-adjacent stand.
	 */
	@Test
	void overhangingCanopyTargetGetsAdjacentClimbInsteadOfNoPlan() {
		// 19:39:18 live: the player overhangs a leaf edge, so its block position (-87,77,50) floats
		// above a hanging vine that policy cannot replace. The exact cell is unoccupiable; before the
		// fix every pass returned no plan and the Named Crew stood still, then wandered for ~6 s.
		BlockPos start = new BlockPos(-86, 68, 50);
		BlockPos objective = new BlockPos(-87, 77, 50);
		JungleView terrain = JungleView.at(2314, start, false);
		BlockPos feet = start;
		int committedBase = Integer.MIN_VALUE;
		int mutations = 0;
		// Execute exactly one mutation per replan, as CrossedTraversalGoal does.
		while (!(feet.getY() == objective.getY()
				&& Math.abs(feet.getX() - objective.getX()) + Math.abs(feet.getZ() - objective.getZ()) == 1)) {
			Optional<TerrainPlan> result = CrossedTerrainPlanner.findExactMutationPlan(
					terrain, feet, objective, namedCrew(false), Set.of(), committedBase);
			assertTrue(result.isPresent(), "FIRST WRONG TRANSITION: an overhanging canopy target left the Named Crew "
					+ "with no terrain plan from " + feet.toShortString() + " after " + mutations + " mutations");
			TerrainAction first = result.orElseThrow().actions().stream().filter(TerrainAction::modifiesWorld)
					.findFirst().orElseThrow(() -> new AssertionError("plan without mutation: " + describe(result)));
			assertTrue(first.type() == ActionType.PILLAR_UP || first.type() == ActionType.PLACE_STEP
					|| first.type() == ActionType.PLACE_BRIDGE, "construction only: " + describe(result));
			assertFalse(first.blockPos().getX() == -87 && first.blockPos().getZ() == 50,
					"the hanging vine column is not replaceable: " + describe(result));
			terrain.place(first.blockPos());
			// The next replan starts where the executed support leaves the actor.
			committedBase = first.type() == ActionType.PILLAR_UP
					? (committedBase == Integer.MIN_VALUE ? feet.getY() : committedBase) : Integer.MIN_VALUE;
			feet = first.standPos();
			assertTrue(++mutations <= objective.getY() - start.getY(),
					"the climb must not spend more supports than the height difference: " + describe(result));
		}
		assertEquals(objective.getY(), feet.getY(), "the climb ends at the target's feet level");
	}

	/**
	 * Once the actor already stands body-adjacent to an unoccupiable exact target, the
	 * relaxed goal is satisfied; the planner must not buy another adjacent stand with more
	 * blocks (for example bridging under (-87,77,51)).
	 */
	@Test
	void standingBesideOverhangingTargetDoesNotBuildFurther() {
		BlockPos start = new BlockPos(-86, 77, 50);
		BlockPos objective = new BlockPos(-87, 77, 50);
		JungleView terrain = JungleView.at(2314, start, false);
		for (int y = 68; y <= 76; y++) {
			terrain.place(new BlockPos(-86, y, 50));
		}

		Optional<TerrainPlan> result = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, objective, namedCrew(false), Set.of(), Integer.MIN_VALUE);

		assertTrue(result.isEmpty(), "an actor already beside the target must not plan more construction: "
				+ describe(result));
	}

	/**
	 * Replay fidelity against the live TerrainPlannerDebug lines. Each single pass is invoked
	 * with the live (unrelaxed) capabilities and the production outer-budget slicing; "used"
	 * is search expansions plus verification steps charged to that slice.
	 */
	@Test
	void replayReproducesLivePassOutcomes() throws Exception {
		// 19:39:18 P lines: 768/768 + verified 768; 17 + verified 35; 768 + verified 716; all no-fallback.
		for (boolean breaking : new boolean[] {false, true}) {
			List<PassResult> event1 = replayPasses(JungleView.at(2314, new BlockPos(-86, 68, 50), breaking),
					new BlockPos(-86, 68, 50), new BlockPos(-87, 77, 50), namedCrew(breaking));
			assertPass(event1.get(0), 1536);
			assertPass(event1.get(1), 52);
			assertPass(event1.get(2), 1484);
		}
		// 19:38:23: 768/768 + verified 768; 17 + verified 54; then PILLAR_UP b(-78,65,65).
		List<PassResult> event2 = replayPasses(JungleView.at(1455, new BlockPos(-77, 66, 67), false),
				new BlockPos(-77, 66, 67), new BlockPos(-78, 77, 65), namedCrew(false));
		assertPass(event2.get(0), 1536);
		assertPass(event2.get(1), 71);
		assertEquals(new BlockPos(-78, 65, 65), firstMutation(event2.get(2)).blockPos());
		assertEquals(ActionType.PILLAR_UP, firstMutation(event2.get(2)).type());
		// 19:38:08: the first live mutation was PLACE_BRIDGE (-74,68,79), away from the target column.
		List<PassResult> event3 = replayPasses(JungleView.at(1175, new BlockPos(-75, 69, 79), false),
				new BlockPos(-75, 69, 79), new BlockPos(-76, 74, 79), namedCrew(false));
		assertEquals(ActionType.PLACE_BRIDGE, firstMutation(event3.get(0)).type());
		assertEquals(new BlockPos(-74, 68, 79), firstMutation(event3.get(0)).blockPos());
		// 19:39:25: the objective moved directly above; the live first mutation was PILLAR_UP (-86,68,49).
		List<PassResult> event1b = replayPasses(JungleView.at(2456, new BlockPos(-86, 68, 49), false),
				new BlockPos(-86, 68, 49), new BlockPos(-86, 78, 49), namedCrew(false));
		assertEquals(ActionType.PILLAR_UP, firstMutation(event1b.get(0)).type());
		assertEquals(new BlockPos(-86, 68, 49), firstMutation(event1b.get(0)).blockPos());
	}

	private static void assertPass(PassResult pass, int used) {
		assertEquals(used, pass.used, "live work charged to pass " + pass.name);
		assertTrue(pass.plan.isEmpty(), "live pass " + pass.name + " returned no plan: " + describe(pass.plan));
	}

	private static TerrainAction firstMutation(PassResult pass) {
		return pass.plan.orElseThrow(() -> new AssertionError("pass " + pass.name + " had no plan"))
				.actions().stream().filter(TerrainAction::modifiesWorld).findFirst()
				.orElseThrow(() -> new AssertionError("pass " + pass.name + " had no mutation"));
	}

	private static String describe(Optional<TerrainPlan> plan) {
		if (plan.isEmpty()) {
			return "EMPTY";
		}
		TerrainPlan value = plan.orElseThrow();
		StringBuilder text = new StringBuilder();
		text.append("reachesGoal=").append(value.reachesGoal())
				.append(" expanded=").append(value.expandedNodes())
				.append(" placements=").append(value.placements())
				.append(" breaks=").append(value.breaks())
				.append(" cost=").append(String.format("%.2f", value.cost()))
				.append(" end=").append(value.endpoint().toShortString())
				.append(" actions=[");
		for (TerrainAction action : value.actions()) {
			text.append(action.type()).append('@').append(action.blockPos().toShortString()).append("; ");
		}
		return text.append(']').toString();
	}

	private record PassResult(String name, int slice, int used, Optional<TerrainPlan> plan) {
	}

	/** Mirrors CrossedTerrainPlanner.findPlan(TerrainView, ..., naturalFirst=false) pass slicing. */
	@SuppressWarnings("unchecked")
	private static List<PassResult> replayPasses(
			JungleView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities caps) throws Exception {
		Class<?> budgetType = Class.forName(CrossedTerrainPlanner.class.getName() + "$PlannerWorkBudget");
		Constructor<?> root = budgetType.getDeclaredConstructor(int.class);
		root.setAccessible(true);
		Method slice = budgetType.getDeclaredMethod("slice", int.class);
		slice.setAccessible(true);
		Method remaining = budgetType.getDeclaredMethod("remaining");
		remaining.setAccessible(true);
		Field used = budgetType.getDeclaredField("used");
		used.setAccessible(true);
		Method single = CrossedTerrainPlanner.class.getDeclaredMethod("findPlanSinglePass",
				TerrainView.class, BlockPos.class, BlockPos.class, Capabilities.class, Set.class,
				budgetType, boolean.class, boolean[].class, int.class);
		single.setAccessible(true);

		int singlePass = caps.maxExpandedNodes() + Math.min(4096, Math.max(64, caps.maxExpandedNodes()));
		Object outer = root.newInstance(singlePass * 2);
		List<PassResult> results = new ArrayList<>();

		int fullSlice = Math.min(singlePass, (int) remaining.invoke(outer));
		Object fullBudget = slice.invoke(outer, fullSlice);
		Optional<TerrainPlan> fullPlan = (Optional<TerrainPlan>) single.invoke(null, terrain, start, objective,
				caps, Set.of(), fullBudget, true, new boolean[1], Integer.MIN_VALUE);
		results.add(new PassResult("full", fullSlice, (int) used.get(fullBudget), fullPlan));

		Capabilities direct = new Capabilities(false, false, true, caps.canBreak(), caps.maxBreakTier(),
				caps.canOpen(), caps.maxPlacements(), caps.maxBreaks(), caps.maxSafeDrop(), 0,
				caps.verticalRange(), caps.maxExpandedNodes(), caps.maxActions(), caps.goalRangeSquared(),
				caps.goalVerticalRange());
		int directSlice = Math.min((int) remaining.invoke(outer), Math.max(32, Math.max(1, caps.verticalRange()) * 8));
		Object directBudget = slice.invoke(outer, directSlice);
		Optional<TerrainPlan> directPlan = (Optional<TerrainPlan>) single.invoke(null, terrain, start, objective,
				direct, Set.of(), directBudget, true, null, Integer.MIN_VALUE);
		results.add(new PassResult("directVertical", directSlice, (int) used.get(directBudget), directPlan));

		Capabilities vertical = new Capabilities(false, false, true, caps.canBreak(), caps.maxBreakTier(),
				caps.canOpen(), caps.maxPlacements(), caps.maxBreaks(), caps.maxSafeDrop(), caps.horizontalRadius(),
				caps.verticalRange(), caps.maxExpandedNodes(), caps.maxActions(), caps.goalRangeSquared(),
				caps.goalVerticalRange());
		int verticalSlice = Math.min(singlePass, (int) remaining.invoke(outer));
		Object verticalBudget = slice.invoke(outer, verticalSlice);
		Optional<TerrainPlan> verticalPlan = (Optional<TerrainPlan>) single.invoke(null, terrain, start, objective,
				vertical, Set.of(), verticalBudget, true, null, Integer.MIN_VALUE);
		results.add(new PassResult("verticalOnly", verticalSlice, (int) used.get(verticalBudget), verticalPlan));
		return results;
	}

	/** CrossedTerrainPlanner.findPlan(AbstractCrossedEntity...) with default config and a Named Crew actor. */
	private static Capabilities namedCrew(boolean breaking) {
		return new Capabilities(true, true, true, breaking, BreakTier.STRONG, false,
				64, 64, 3, 20, 16, 768, 64, 0.25D, 1);
	}


	/**
	 * Mirrors WorldTerrainView.classify for the block types present in the saved jungle:
	 * collision-free replaceables (air, vine, short grass, fern) are passable and buildable;
	 * full cubes (leaves, logs, soil, stone) are solid support; cocoa and bamboo collide
	 * without being a usable floor. Breaking tiers follow CrossedBlockBreakHelper fallbacks
	 * inside the local breach radius (4) around the actor.
	 */
	private static final class JungleView implements TerrainView {
		private static final Map<Long, String> VINE_FACES = new HashMap<>();
		private static final Map<Long, Character> SAVED = load();
		private final Map<Long, Character> blocks;
		private final BlockPos actor;
		private final boolean breaking;

		private JungleView(Map<Long, Character> blocks, BlockPos actor, boolean breaking) {
			this.blocks = blocks;
			this.actor = actor;
			this.breaking = breaking;
		}


		static JungleView at(int tick, BlockPos actor, boolean breaking) {
			Map<Long, Character> blocks = new HashMap<>(SAVED);
			for (int[] placement : PLACEMENTS) {
				if (placement[0] > tick && inside(new BlockPos(placement[1], placement[2], placement[3]))) {
					long key = BlockPos.asLong(placement[1], placement[2], placement[3]);
					Character previous = blocks.remove(key);
					if (previous == null || previous != 'C') {
						throw new AssertionError("saved geometry lacks the live cobblestone at "
								+ placement[1] + "," + placement[2] + "," + placement[3]);
					}
				}
			}
			return new JungleView(blocks, actor, breaking);
		}

		private static Map<Long, Character> load() {
			Map<Long, Character> map = new HashMap<>();
			try (InputStream stream = CrossedJungleReplayPlannerTest.class.getResourceAsStream(RESOURCE)) {
				if (stream == null) {
					throw new AssertionError("missing " + RESOURCE);
				}
				BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
				String line;
				while ((line = reader.readLine()) != null) {
					if (line.isBlank() || line.startsWith("#")) {
						continue;
					}
					String[] parts = line.trim().split(" ");
					if (parts[0].equals("V")) {
						VINE_FACES.put(BlockPos.asLong(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
								Integer.parseInt(parts[3])), parts.length > 4 ? parts[4] : "");
						continue;
					}
					int x = Integer.parseInt(parts[0]);
					int z = Integer.parseInt(parts[1]);
					String column = parts[2];
					for (int i = 0; i < column.length(); i++) {
						char c = column.charAt(i);
						if (c != '.') {
							map.put(BlockPos.asLong(x, MIN_Y + i, z), c);
						}
					}
				}
			} catch (IOException exception) {
				throw new AssertionError(exception);
			}
			return map;
		}

		void place(BlockPos pos) {
			this.blocks.put(pos.asLong(), 'C');
		}

		private char block(BlockPos pos) {
			if (pos.getY() < MIN_Y) {
				return 'S';
			}
			if (pos.getY() > MAX_Y) {
				return '.';
			}
			return this.blocks.getOrDefault(pos.asLong(), '.');
		}

		private static boolean inside(BlockPos pos) {
			return pos.getX() >= MIN_X && pos.getX() <= MAX_X && pos.getZ() >= MIN_Z && pos.getZ() <= MAX_Z;
		}

		private static boolean replaceable(char c) {
			return c == '.' || c == 'v' || c == ',' || c == 'f';
		}

		private static boolean collides(char c) {
			return !replaceable(c);
		}

		private static boolean fullCube(char c) {
			return collides(c) && c != 'c' && c != 'B';
		}

		private static BreakTier tier(char c) {
			return switch (c) {
				case 'L', 'l', 'D', 'G', 'g', 'c', 'B' -> BreakTier.WEAK;
				case 'J', 'O', 'S', 'C', 'a', 'd', 'r', 'o' -> BreakTier.MEDIUM;
				default -> BreakTier.NONE;
			};
		}

		/**
		 * CrossedWorldModificationPolicy.canPlace replaces a non-air block only when
		 * canBreak approves it, and canBreak rejects a mutation that would pop a neighbour
		 * (hasNoSensitiveAttachmentNeighbor). Per VineBlock#shouldHaveSide a vine keeps a side
		 * face only while the block in that direction supports it or the vine above carries the
		 * same face, so a vine whose faces all point at non-cubes survives only through the vine
		 * above it and makes that upper vine irreplaceable.
		 */
		private boolean replaceableHere(BlockPos pos) {
			char c = block(pos);
			if (!replaceable(c)) {
				return false;
			}
			if (c == '.') {
				return true;
			}
			BlockPos below = pos.down();
			if (block(below) != 'v') {
				return true;
			}
			String faces = VINE_FACES.getOrDefault(below.asLong(), "");
			for (int i = 0; i < faces.length(); i++) {
				BlockPos support = switch (faces.charAt(i)) {
					case 'N' -> below.north();
					case 'E' -> below.east();
					case 'S' -> below.south();
					case 'W' -> below.west();
					default -> null;
				};
				if (support != null && fullCube(block(support))) {
					return true;
				}
			}
			return false;
		}

		private boolean actorBody(BlockPos pos) {
			return pos.equals(this.actor) || pos.equals(this.actor.up());
		}

		@Override
		public Cell cell(BlockPos pos) {
			if (!inside(pos)) {
				return new Cell(false, false, false, false, false, true, BreakTier.NONE);
			}
			char c = block(pos);
			boolean passable = replaceable(c) || c == 'c';
			boolean solid = fullCube(c);
			boolean buildable = replaceableHere(pos) && !actorBody(pos);
			BreakTier breakTier = BreakTier.NONE;
			if (this.breaking && collides(c)
					&& Math.abs(pos.getX() - this.actor.getX()) <= 4
					&& Math.abs(pos.getY() - this.actor.getY()) <= 4
					&& Math.abs(pos.getZ() - this.actor.getZ()) <= 4) {
				breakTier = tier(c);
			}
			return new Cell(true, passable, solid, buildable, false, false, breakTier);
		}

		@Override
		public boolean occupied(BlockPos feetPos) {
			return false;
		}

		@Override
		public boolean pillarBuildable(BlockPos blockPos) {
			return inside(blockPos) && replaceableHere(blockPos);
		}

		private boolean virtualCollides(BlockPos pos, Set<Long> placed, Set<Long> broken) {
			long key = pos.asLong();
			if (placed != null && placed.contains(key)) {
				return true;
			}
			if (broken != null && broken.contains(key)) {
				return false;
			}
			return collides(block(pos));
		}

		private boolean virtualFloor(BlockPos feet, Set<Long> placed, Set<Long> broken) {
			long key = feet.down().asLong();
			if (placed != null && placed.contains(key)) {
				return true;
			}
			if (broken != null && broken.contains(key)) {
				return false;
			}
			return fullCube(block(feet.down()));
		}

		@Override
		public boolean bodyClear(BlockPos feetPos) {
			return bodyClear(feetPos, Set.of(), Set.of(), Set.of());
		}

		@Override
		public boolean bodyClear(BlockPos feetPos, Set<Long> placed, Set<Long> broken, Set<Long> opened) {
			return inside(feetPos)
					&& virtualFloor(feetPos, placed, broken)
					&& !virtualCollides(feetPos, placed, broken)
					&& !virtualCollides(feetPos.up(), placed, broken);
		}

		@Override
		public boolean landTransitionClear(
				BlockPos source,
				BlockPos destination,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			if (source == null || destination == null
					|| Math.abs(source.getX() - destination.getX()) + Math.abs(source.getZ() - destination.getZ()) != 1
					|| !virtualFloor(source, placed, broken) || !virtualFloor(destination, placed, broken)) {
				return false;
			}
			int low = Math.min(source.getY(), destination.getY());
			int high = Math.max(source.getY(), destination.getY()) + 1;
			for (int y = low; y <= high; y++) {
				if (y >= source.getY() && virtualCollides(source.withY(y), placed, broken)) {
					return false;
				}
				if (y >= destination.getY() && virtualCollides(destination.withY(y), placed, broken)) {
					return false;
				}
			}
			return true;
		}

		@Override
		public boolean dropBodyClear(
				BlockPos source,
				BlockPos landing,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened,
				int maximumSafeDrop) {
			if (source == null || landing == null || maximumSafeDrop <= 0 || landing.getY() >= source.getY()
					|| source.getY() - landing.getY() > maximumSafeDrop
					|| Math.abs(source.getX() - landing.getX()) + Math.abs(source.getZ() - landing.getZ()) != 1
					|| !virtualFloor(source, placed, broken) || !virtualFloor(landing, placed, broken)) {
				return false;
			}
			for (int y = landing.getY(); y <= source.getY() + 1; y++) {
				BlockPos pos = landing.withY(y);
				long key = pos.asLong();
				if (broken != null && broken.contains(key)) {
					continue;
				}
				// Vines are climbable, and climbable blocks alter an uncontrolled fall.
				if (virtualCollides(pos, placed, broken) || block(pos) == 'v') {
					return false;
				}
			}
			return true;
		}
	}
}
