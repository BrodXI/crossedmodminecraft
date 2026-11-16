package com.branrod.crossednomad.entity.ai;

/** The single V2 owner of measured stall and fresh-failure evidence, including combat pursuit. */
public final class TraversalEscalation {
	public enum Probe { USABLE, FAILED, UNKNOWN }
	private long firstFailure = -1L;
	private long obstructionSince = -1L;
	private boolean confirmed;

	public void reset() {
		this.firstFailure = -1L;
		this.obstructionSince = -1L;
		this.confirmed = false;
	}

	public void observeProgress(long now, boolean forwardObstructed, boolean meaningfulProgress) {
		if (meaningfulProgress) {
			reset();
		} else if (!forwardObstructed) {
			this.obstructionSince = -1L;
		} else if (this.obstructionSince < 0L) {
			this.obstructionSince = now;
		}
	}

	/** Only this method can confirm escalation. Time passing or an unperformed probe cannot. */
	public void recordFreshProbe(long now, Probe result) {
		this.confirmed = false;
		if (result == Probe.USABLE) {
			reset();
		} else if (result == Probe.FAILED) {
			if (this.firstFailure < 0L) {
				this.firstFailure = now;
			}
			this.confirmed = now - this.firstFailure >= 10L
					|| this.obstructionSince >= 0L && now - this.obstructionSince >= 32L;
		}
	}

	/**
	 * A fresh probe whose only usable route is the partial step onto the support that the last
	 * exact construction created. It proves nothing new about reaching the objective, so the
	 * earlier failure evidence is kept, but it still cannot confirm escalation by itself.
	 */
	public void recordConstructionContinuationProbe() {
		this.confirmed = false;
	}

	public boolean hasFreshFailureEvidence() {
		return this.firstFailure >= 0L;
	}

	public boolean isConfirmed() {
		return this.confirmed;
	}
}
