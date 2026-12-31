package com.branrod.crossednomad.boat;

/** What the one at the oars does this tick: the same four keys a player has. The boat turns that into movement itself, so nobody rows faster than a player. */
public record Strokes(boolean left, boolean right, boolean forward) {
	public static final Strokes REST = new Strokes(false, false, false);
	/** A boat in the water keeps nine tenths of its spin each tick, so it turns this much farther by itself. */
	private static final float COASTS = 9.0F;
	private static final float CLOSE_ENOUGH = 4.0F;
	private static final float TURN_FIRST = 65.0F;

	/** @param off how far the bow has to turn, clockwise, in degrees; @param spin how fast it turns already */
	public static Strokes toward(float off, float spin, boolean onward) {
		float left = off - spin * COASTS;
		return new Strokes(left < -CLOSE_ENOUGH, left > CLOSE_ENOUGH, onward && Math.abs(off) < TURN_FIRST);
	}
}
