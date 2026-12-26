package com.branrod.crossednomad.camp;

/** How somebody holds themselves while busy in a camp. What their hands do comes from {@link CampActivity}. */
public enum CampPosture {
	STAND,
	/** On a log: the log carries them, their legs hang over its edge. */
	SEAT,
	/** On bare ground, legs out, leaning back. */
	GROUND,
	SQUAT,
	KNEEL,
	LIE;

	private static final CampPosture[] ALL = values();

	public static CampPosture read(int ordinal) { return ordinal >= 0 && ordinal < ALL.length ? ALL[ordinal] : STAND; }
}
