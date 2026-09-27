package com.branrod.crossednomad.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedWorldModificationPolicyTest {
	@Test
	void peacefulAlwaysDisablesMobWorldModification() {
		assertFalse(CrossedWorldModificationPolicy.isMobWorldModificationContextAllowed(
				false, true, true, true));
	}

	@Test
	void normalServerMutationStillRequiresMobGriefing() {
		assertTrue(CrossedWorldModificationPolicy.isMobWorldModificationContextAllowed(
				false, true, true, false));
		assertFalse(CrossedWorldModificationPolicy.isMobWorldModificationContextAllowed(
				false, true, false, false));
	}

	@Test
	void clientAndNonServerWorldsCannotMutate() {
		assertFalse(CrossedWorldModificationPolicy.isMobWorldModificationContextAllowed(
				true, true, true, false));
		assertFalse(CrossedWorldModificationPolicy.isMobWorldModificationContextAllowed(
				false, false, true, false));
	}

	@Test
	void adjacentBlockEntitiesAreAlwaysTreatedAsSensitiveAttachments() {
		assertTrue(CrossedWorldModificationPolicy.isSensitiveAttachmentNeighbor(
				true, false, true, false));
	}

	@Test
	void protectedPartialAttachmentsAreSensitiveButProtectedSolidBoundariesAreSafe() {
		assertTrue(CrossedWorldModificationPolicy.isSensitiveAttachmentNeighbor(
				false, false, false, true));
		assertFalse(CrossedWorldModificationPolicy.isSensitiveAttachmentNeighbor(
				false, false, true, true));
		assertFalse(CrossedWorldModificationPolicy.isSensitiveAttachmentNeighbor(
				false, true, false, true));
	}

	@Test
	void airAndPolicyApprovedReplaceableVegetationCanReceiveTerrainSupport() {
		assertTrue(CrossedWorldModificationPolicy.canReplaceExistingState(
				true, false, false, true, true, true));
		assertTrue(CrossedWorldModificationPolicy.canReplaceExistingState(
				false, true, false, true, true, true));
		assertTrue(CrossedWorldModificationPolicy.canReplaceExistingState(
				false, false, true, true, true, true));
	}

	@Test
	void fluidsBlockEntitiesProtectedVegetationAndSolidBlocksCannotBeOverwritten() {
		assertFalse(CrossedWorldModificationPolicy.canReplaceExistingState(
				false, true, false, false, true, true));
		assertFalse(CrossedWorldModificationPolicy.canReplaceExistingState(
				false, true, false, true, false, true));
		assertFalse(CrossedWorldModificationPolicy.canReplaceExistingState(
				false, true, false, true, true, false));
		assertFalse(CrossedWorldModificationPolicy.canReplaceExistingState(
				false, false, false, true, true, true));
		assertFalse(CrossedWorldModificationPolicy.canReplaceExistingState(
				false, false, true, true, true, false));
	}
}
