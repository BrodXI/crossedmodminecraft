package com.branrod.crossednomad.pressure;

public final class HuntingPartyCooldowns {
	private final long areaRemainingTicks;
	private final long playerRemainingTicks;

	public HuntingPartyCooldowns(long areaRemainingTicks, long playerRemainingTicks) {
		this.areaRemainingTicks = Math.max(0L, areaRemainingTicks);
		this.playerRemainingTicks = Math.max(0L, playerRemainingTicks);
	}

	public long getAreaRemainingTicks() {
		return this.areaRemainingTicks;
	}

	public long getPlayerRemainingTicks() {
		return this.playerRemainingTicks;
	}

	public long getRemainingTicks() {
		return Math.max(this.areaRemainingTicks, this.playerRemainingTicks);
	}

	public boolean isActive() {
		return getRemainingTicks() > 0L;
	}

	public String getFormattedRemaining() {
		long ticks = getRemainingTicks();

		if (ticks <= 0L) {
			return "ready";
		}

		long seconds = (ticks + 19L) / 20L;
		long minutes = seconds / 60L;
		long remainingSeconds = seconds % 60L;
		return minutes + "m " + remainingSeconds + "s";
	}
}
