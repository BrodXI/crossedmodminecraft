package com.branrod.crossednomad.pressure;

public enum HeatLevel {
	COLD("Cold", 0.0D),
	NOTICED("Noticed", 50.0D),
	WATCHED("Watched", 150.0D),
	HUNTED("Hunted", 300.0D),
	MARKED("Marked", 600.0D);

	private final String label;
	private final double minimumHeat;

	HeatLevel(String label, double minimumHeat) {
		this.label = label;
		this.minimumHeat = minimumHeat;
	}

	public String getLabel() {
		return this.label;
	}

	public double getMinimumHeat() {
		return this.minimumHeat;
	}

	public static HeatLevel fromHeat(double heat) {
		if (heat >= threshold(MARKED)) {
			return MARKED;
		}

		if (heat >= threshold(HUNTED)) {
			return HUNTED;
		}

		if (heat >= threshold(WATCHED)) {
			return WATCHED;
		}

		if (heat >= threshold(NOTICED)) {
			return NOTICED;
		}

		return COLD;
	}

	private static double threshold(HeatLevel level) {
		return level.minimumHeat * (PressureSettings.getMaxHeat() / ChunkHeatData.MAX_HEAT);
	}
}
