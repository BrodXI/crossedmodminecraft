package com.branrod.crossednomad.entity;

import java.util.function.Predicate;

import net.minecraft.util.math.Box;

/** Measured real collision beneath feet, not a speculative route landing. */
final class CrossedGroundContactGeometry {
	private CrossedGroundContactGeometry() { }

	/** The same physical support slice that the original GameTest checks.
	 * Partial real contact is still vanilla ground; zero collision is not. */
	static Box footSlice(Box body) {
		return new Box(body.minX + 0.015D, body.minY - 0.13D, body.minZ + 0.015D,
				body.maxX - 0.015D, body.minY - 0.002D, body.maxZ - 0.015D);
	}

	static boolean hasActualFootCollision(Box body, Predicate<Box> physicalCollision) {
		return physicalCollision.test(footSlice(body));
	}
}
