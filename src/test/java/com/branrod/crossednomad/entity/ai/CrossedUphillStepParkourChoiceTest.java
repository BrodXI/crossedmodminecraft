package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.util.math.BlockPos;

final class CrossedUphillStepParkourChoiceTest {
	private static final BlockPos SOURCE = new BlockPos(-301, 66, -300);
	private static final BlockPos SUPPORT = SOURCE.east();
	private static final BlockPos STAND = SUPPORT.up();
	private static final BlockPos ACTOR = new BlockPos(-300, 66, -303);
	private static final BlockPos CROWN_PLAYER = new BlockPos(-300, 72, -297);

	private static TerrainAction action(ActionType type, BlockPos source, BlockPos support, BlockPos stand) {
		return new TerrainAction(type, support, source, stand, BreakTier.NONE);
	}

	private static PlayerParkourTrail.Link hop(BlockPos from, BlockPos to) {
		return new PlayerParkourTrail.Link(from, to, 100L, 102L, 9.0D, to.getY() - from.getY());
	}

	private static AutonomousParkourPlanner.Route route(PlayerParkourTrail.Link... hops) {
		return new AutonomousParkourPlanner.Route(List.of(hops), 1.0D, CROWN_PLAYER, 0, 0);
	}

	@Test
	void certifiedUphillStepOutranksCapturedOneHopDownhillParkour() {
		// Real 2026-11-07 dark-forest t423: the downhill autonomous hop canceled a
		// verified PLACE_STEP whose stand was one block higher toward a Y72 player.
		TerrainAction step = action(ActionType.PLACE_STEP, SOURCE, SUPPORT, STAND);
		AutonomousParkourPlanner.Route downward = route(hop(
				new BlockPos(-300, 66, -304), new BlockPos(-300, 65, -301)));
		assertTrue(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, downward));
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				null, ACTOR, CROWN_PLAYER, downward),
				"without already certified construction, an ordinary downhill route remains eligible");
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				action(ActionType.PLACE_BRIDGE, SOURCE, SUPPORT, STAND), ACTOR, CROWN_PLAYER, downward),
				"a bridge is not a competing upward step");
	}

	@Test
	void demonstratedDescentCannotBypassUphillStepInImmediateOrDeferredPass() {
		TerrainAction step = action(ActionType.PLACE_STEP, SOURCE, SUPPORT, STAND);
		PlayerParkourTrail.Link downhill = hop(
				new BlockPos(-300, 66, -304), new BlockPos(-300, 65, -301));
		// Deferred pass: the player remains high and the witnessed hop is downhill.
		assertTrue(CrossedTraversalGoal.demonstratedLinkDescendsUnderElevatedTarget(
				downhill, CROWN_PLAYER));
		assertTrue(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, downhill));
		// Immediate pass: a predicted lower target skips the deferred queue, but
		// the live target still protects the certified higher step from this hop.
		assertFalse(CrossedTraversalGoal.demonstratedLinkDescendsUnderElevatedTarget(
				downhill, new BlockPos(-300, 65, -297)));
		assertTrue(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, downhill));
		// An invalidated/missing step leaves even a downhill fallback eligible.
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				null, ACTOR, CROWN_PLAYER, downhill));
	}

	@Test
	void realAscendingOrLevelParkourAndMultiHopRecoveryRemainEligible() {
		TerrainAction step = action(ActionType.PLACE_STEP, SOURCE, SUPPORT, STAND);
		BlockPos from = new BlockPos(-300, 66, -304);
		BlockPos low = new BlockPos(-300, 65, -301);
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, route(hop(from, from.east()))));
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, route(hop(from, from.east().up()))));
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, hop(from, from.east())),
				"demonstrated level movement must never be suppressed by the uphill step");
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, hop(from, from.east().up())),
				"demonstrated ascent must remain eligible to displace a slower constructed step");
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, route(
					hop(from, low), hop(low, low.east().up()), hop(low.east().up(), STAND))),
				"a certified route dropping first but reaching the step's height later may still win");
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, CROWN_PLAYER, route(hop(from, low), hop(low, low.east()))),
				"even a low multi-hop detour can lead to an eventual safe stair beyond the bounded search");
	}

	@Test
	void onlyARealHigherCardinalStepUnderElevatedPlayerGetsPriority() {
		TerrainAction step = action(ActionType.PLACE_STEP, SOURCE, SUPPORT, STAND);
		AutonomousParkourPlanner.Route downward = route(hop(
				new BlockPos(-300, 66, -304), new BlockPos(-300, 65, -301)));
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, STAND, CROWN_PLAYER, downward),
				"an actor already at the higher stand cannot retain a pending ascent");
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
				step, ACTOR, new BlockPos(-300, 68, -297), downward),
				"a player only one block above the stand does not need protected vertical recovery");
		assertFalse(CrossedTraversalGoal.pendingUphillStepOutranksParkourDescent(
					action(ActionType.PLACE_STEP, SOURCE, SOURCE.south(2), SOURCE.south(2).up()),
					ACTOR, CROWN_PLAYER, downward),
				"non-cardinal geometry must never confer priority over parkour");
	}
}
