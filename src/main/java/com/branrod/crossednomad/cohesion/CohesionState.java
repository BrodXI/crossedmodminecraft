package com.branrod.crossednomad.cohesion;

public enum CohesionState {
	ORGANIZED,
	STRAINED,
	CHAOTIC,
	BROKEN;

	public static CohesionState fromValue(int value) {
		if (value >= 75) {
			return ORGANIZED;
		}

		if (value >= 50) {
			return STRAINED;
		}

		if (value >= 25) {
			return CHAOTIC;
		}

		return BROKEN;
	}

	public boolean isStrainedOrWorse() {
		return this != ORGANIZED;
	}

	public boolean isChaoticOrWorse() {
		return this == CHAOTIC || this == BROKEN;
	}

	public boolean isBroken() {
		return this == BROKEN;
	}
}
