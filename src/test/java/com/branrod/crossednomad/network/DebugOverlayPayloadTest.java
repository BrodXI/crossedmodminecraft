package com.branrod.crossednomad.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class DebugOverlayPayloadTest {
	@Test
	void rejectsMalformedListCountsBeforeAllocationOrDecode() {
		assertEquals(0, DebugOverlayPayload.validateStringCount(0, 18));
		assertEquals(18, DebugOverlayPayload.validateStringCount(18, 18));
		assertThrows(IllegalArgumentException.class, () -> DebugOverlayPayload.validateStringCount(-1, 18));
		assertThrows(IllegalArgumentException.class, () -> DebugOverlayPayload.validateStringCount(19, 18));
	}
}
