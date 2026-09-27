package com.branrod.crossednomad.pressure;

public enum DisturbanceLevel {
	QUIET("Quiet", 0.0D),
	STIRRED("Stirred", 50.0D),
	LOUD("Loud", 150.0D),
	CHAOTIC("Chaotic", 300.0D),
	FRENZIED("Frenzied", 600.0D);

	private final String label;
	private final double minimumDisturbance;

	DisturbanceLevel(String label, double minimumDisturbance) {
		this.label = label;
		this.minimumDisturbance = minimumDisturbance;
	}

	public String getLabel() {
		return this.label;
	}

	public double getMinimumDisturbance() {
		return this.minimumDisturbance;
	}

	public static DisturbanceLevel fromDisturbance(double disturbance) {
		if (disturbance >= threshold(FRENZIED)) {
			return FRENZIED;
		}

		if (disturbance >= threshold(CHAOTIC)) {
			return CHAOTIC;
		}

		if (disturbance >= threshold(LOUD)) {
			return LOUD;
		}

		if (disturbance >= threshold(STIRRED)) {
			return STIRRED;
		}

		return QUIET;
	}

	private static double threshold(DisturbanceLevel level) {
		return level.minimumDisturbance * (PressureSettings.getMaxDisturbance() / ChunkDisturbanceData.MAX_DISTURBANCE);
	}
}
