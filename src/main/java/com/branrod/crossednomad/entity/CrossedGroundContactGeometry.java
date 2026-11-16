package com.branrod.crossednomad.entity;

import java.util.function.Predicate;

import net.minecraft.util.math.Box;

/** Measured, physical contact checks independent of a live entity. */
final class CrossedGroundContactGeometry {
	private CrossedGroundContactGeometry() { }

	/** Every footprint corner needs *real block collision* beneath its feet.
	 * One sliver of overlap at a cliff edge cannot count as a full landing. */
	static boolean hasFullFootprintSupport(Box body, Predicate<Box> realBlockCollision) {
		return realBlockCollision.test(corner(body, false, false))
				&& realBlockCollision.test(corner(body, true, false))
				&& realBlockCollision.test(corner(body, false, true))
				&& realBlockCollision.test(corner(body, true, true));
	}

	private static Box corner(Box body, boolean farX, boolean farZ) {
		double xInset = Math.min(0.07D, (body.maxX - body.minX) * 0.2D);
		double zInset = Math.min(0.07D, (body.maxZ - body.minZ) * 0.2D);
		double x = farX ? body.maxX - xInset : body.minX + xInset;
		double z = farZ ? body.maxZ - zInset : body.minZ + zInset;
		return new Box(x - 0.015D, body.minY - 0.13D, z - 0.015D,
				x + 0.015D, body.minY - 0.002D, z + 0.015D);
	}
}
