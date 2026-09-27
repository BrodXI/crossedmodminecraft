package com.branrod.crossednomad.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

final class CrossedNavigationHelperTest {
	@Test
	void skippedLandCellIsNotAcceptedAsASafeJump() {
		BlockPos start = new BlockPos(9, 64, 3);

		assertTrue(CrossedNavigationHelper.isSafeHorizontalNodeTransition(start, start));
		assertTrue(CrossedNavigationHelper.isSafeHorizontalNodeTransition(
				start,
				start.add(1, 0, 0)));
		assertTrue(CrossedNavigationHelper.isSafeHorizontalNodeTransition(
				start,
				start.add(1, 1, 1)));
		assertFalse(CrossedNavigationHelper.isSafeHorizontalNodeTransition(
				start,
				start.add(2, 0, 0)));
		assertFalse(CrossedNavigationHelper.isSafeHorizontalNodeTransition(
				start,
				start.add(0, 0, -2)));
	}

	@Test
	void rejectsAPathEndpointDirectlyUnderAnElevatedTarget() {
		assertFalse(CrossedNavigationHelper.isMeleeEndpoint(
				new BlockPos(4, 70, 4),
				new BlockPos(4, 74, 4)));
	}

	@Test
	void acceptsOnlyTheBoundedMeleeEndpointVolume() {
		BlockPos target = new BlockPos(4, 74, 4);

		assertTrue(CrossedNavigationHelper.isMeleeEndpoint(new BlockPos(5, 73, 4), target));
		assertTrue(CrossedNavigationHelper.isMeleeEndpoint(new BlockPos(3, 74, 3), target));
		assertFalse(CrossedNavigationHelper.isMeleeEndpoint(new BlockPos(3, 73, 3), target));
		assertFalse(CrossedNavigationHelper.isMeleeEndpoint(new BlockPos(6, 74, 4), target));
		assertFalse(CrossedNavigationHelper.isMeleeEndpoint(new BlockPos(4, 72, 4), target));
	}

	@Test
	void acceptsEqualRealHeightEndpointsOnPartialHeightSupports() {
		Box targetBounds = new Box(4.2D, 73.5D, 4.2D, 4.8D, 75.3D, 4.8D);

		assertTrue(CrossedNavigationHelper.isMeleeEndpoint(4.5D, 73.5D, 4.5D, 73.5D, targetBounds));
		assertTrue(CrossedNavigationHelper.isMeleeEndpoint(4.5D, 73.0625D, 4.5D, 73.0625D, targetBounds));
		assertTrue(CrossedNavigationHelper.isMeleeEndpoint(4.5D, 73.125D, 4.5D, 73.125D, targetBounds));
	}

	@Test
	void rejectsAWorldBackedEndpointBelowATrulyElevatedTarget() {
		Box targetBounds = new Box(4.2D, 75.0D, 4.2D, 4.8D, 76.8D, 4.8D);

		assertFalse(CrossedNavigationHelper.isMeleeEndpoint(4.5D, 73.5D, 4.5D, 75.0D, targetBounds));
	}

	@Test
	void usesTheTargetsActualHorizontalBounds() {
		Box targetBounds = new Box(5.8D, 73.5D, 4.2D, 6.4D, 75.3D, 4.8D);

		assertTrue(CrossedNavigationHelper.isMeleeEndpoint(4.5D, 73.5D, 4.5D, 73.5D, targetBounds));
		assertFalse(CrossedNavigationHelper.isMeleeEndpoint(4.0D, 73.5D, 4.5D, 73.5D, targetBounds));
	}

	@Test
	void rejectsACliffPathWhoseNextLandingExceedsTheSafeDrop() {
		assertFalse(CrossedNavigationHelper.hasSafeVerticalTransitions(
				List.of(new BlockPos(3, 120, 0), new BlockPos(4, 106, 0)),
				3));
	}

	@Test
	void acceptsAPathAtTheConfiguredDropBoundary() {
		assertTrue(CrossedNavigationHelper.hasSafeVerticalTransitions(
				List.of(
						new BlockPos(3, 120, 0),
						new BlockPos(4, 117, 0),
						new BlockPos(5, 118, 0)),
				3));
	}

	@Test
	void immediateSafetyWindowNeverScansTheWholeDistantPath() {
		assertTrue(CrossedNavigationHelper.safetyLookaheadEnd(4, 100) == 10);
		assertTrue(CrossedNavigationHelper.safetyLookaheadEnd(98, 100) == 100);
		assertTrue(CrossedNavigationHelper.safetyLookaheadEnd(-5, 3) == 3);
	}

	@Test
	void recognizesOnlySupportedSwimmingAndDoorNodeFamilies() {
		assertTrue(CrossedNavigationHelper.isSwimmableNodeType(PathNodeType.WATER));
		assertTrue(CrossedNavigationHelper.isSwimmableNodeType(PathNodeType.WATER_BORDER));
		assertFalse(CrossedNavigationHelper.isSwimmableNodeType(PathNodeType.LAVA));

		assertTrue(CrossedNavigationHelper.isPermittedDoorNodeType(PathNodeType.DOOR_OPEN));
		assertTrue(CrossedNavigationHelper.isPermittedDoorNodeType(PathNodeType.WALKABLE_DOOR));
		assertTrue(CrossedNavigationHelper.isPermittedDoorNodeType(PathNodeType.DOOR_WOOD_CLOSED));
		assertFalse(CrossedNavigationHelper.isPermittedDoorNodeType(PathNodeType.BLOCKED));
	}
}
