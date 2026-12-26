package com.branrod.crossednomad.entity;

/**
 * Pure state transition for renewable terrain-construction blocks.
 *
 * <p>Once a recovery is due, an airborne or swimming sample leaves it due.
 * This avoids turning a one-tick wall jump into another full recovery interval;
 * the next stable, dry ground tick can complete the recovery.</p>
 */
final class BuildBlockRecoveryState {
	private BuildBlockRecoveryState() {
	}

	/**
	 * An exhausted builder must wait a full interval after its last successful
	 * placement. A delayed use of a recovered block must not compress the next
	 * placement interval. Nonempty budgets keep their normal refill schedule.
	 */
	static long afterCommittedPlacement(int remaining, long scheduled, long now, int recoveryTicks) {
		return remaining == 0
				? Math.max(scheduled, TerrainBreakChainState.boundedFuture(now, Math.max(1, recoveryTicks)))
				: scheduled;
	}

	static State update(
			State previous,
			long now,
			int maximumBlocks,
			int recoveryTicks,
			boolean stableDryGround) {
		int maximum = Math.max(0, maximumBlocks);
		int available = Math.max(0, Math.min(maximum, previous.availableBlocks()));
		if (maximum <= 0 || available >= maximum) {
			return new State(available, -1L);
		}

		long nextRecoveryTick = previous.nextRecoveryTick();
		if (nextRecoveryTick < 0L) {
			return new State(
					available,
					TerrainBreakChainState.boundedFuture(now, Math.max(1, recoveryTicks)));
		}
		if (now < nextRecoveryTick || !stableDryGround) {
			return new State(available, nextRecoveryTick);
		}

		int recovered = available + 1;
		return new State(
				recovered,
				recovered >= maximum
						? -1L
						: TerrainBreakChainState.boundedFuture(now, Math.max(1, recoveryTicks)));
	}

	record State(int availableBlocks, long nextRecoveryTick) {
	}
}
