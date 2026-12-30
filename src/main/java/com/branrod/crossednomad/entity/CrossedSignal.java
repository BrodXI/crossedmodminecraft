package com.branrod.crossednomad.entity;

/**
 * Something a Crossed shows with its body, told to clients as one number. It never decides anything: whoever gives a sign
 * has already done, or is doing, what it stands for.
 *
 * <p>Ordinals go over the network. The count makes the same sign twice in a row two different numbers.</p>
 */
public enum CrossedSignal {
	NONE,
	/** There! At whoever has just been seen. */
	POINT,
	/** A raised hand: wait until the others are round the back. */
	HOLD,
	/** Go. */
	ADVANCE,
	/** A fit of laughter. */
	LAUGH,
	/** Face and hands against a window, until another sign follows. */
	PEEK;

	private static final CrossedSignal[] ALL = values();
	private static final int YAW = 3, PITCH = 11, COUNT = 17;

	/** @param yaw and pitch in degrees, as entities have them */
	public int pack(int previous, float yaw, float pitch) {
		int turn = Math.round(yaw * 256.0F / 360.0F) & 255;
		int tilt = Math.round(Math.clamp(pitch, -90.0F, 90.0F) * 31.0F / 90.0F) + 32;
		return ordinal() | turn << YAW | tilt << PITCH | ((previous >>> COUNT) + 1 & 255) << COUNT;
	}

	public static CrossedSignal of(int packed) { return (packed & 7) < ALL.length ? ALL[packed & 7] : NONE; }

	public static float yaw(int packed) { return (packed >>> YAW & 255) * 360.0F / 256.0F; }

	public static float pitch(int packed) { return packed == 0 ? 0.0F : ((packed >>> PITCH & 63) - 32) * 90.0F / 31.0F; }
}
