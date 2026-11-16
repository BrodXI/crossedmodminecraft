package com.branrod.crossednomad.entity;

import net.minecraft.util.math.Box;

/** Measured contact geometry, independent of the live entity and fake landings. */
final class CrossedGroundContactGeometry {
	private CrossedGroundContactGeometry() { }

	/** Full actor footprint immediately below the measured feet. */
	static Box slice(Box body) {
		return new Box(body.minX + 0.015D, body.minY - 0.13D, body.minZ + 0.015D,
				body.maxX - 0.015D, body.minY - 0.002D, body.maxZ - 0.015D);
	}
}
