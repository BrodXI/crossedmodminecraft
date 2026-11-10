package com.branrod.crossednomad.entity.ai;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.util.math.BlockPos;

/**
 * Phase 4C: short, bounded memory of distinct failed physical jumps.
 * Keeping only the last failure allows two bad jumps to alternate forever.
 * Terrain revisions are caller-proven: when a landing/corridor actually changes,
 * the previous failure can be reconsidered without waiting out the cooldown.
 */
final class CrossedParkourRecovery {
	static final int MAX_FAILURES = 6;
	static final long COOLDOWN_TICKS = 40L;
	private final LinkedHashMap<Jump, Failure> failures = new LinkedHashMap<>();

	private record Jump(BlockPos launch, BlockPos landing) { }
	private record Failure(long until, long terrainRevision) { }

	void note(BlockPos launch, BlockPos landing, long now, long terrainRevision) {
		if (launch == null || landing == null) { return; }
		prune(now);
		Jump key = new Jump(launch.toImmutable(), landing.toImmutable());
		this.failures.remove(key);
		this.failures.put(key, new Failure(now + COOLDOWN_TICKS, terrainRevision));
		while (this.failures.size() > MAX_FAILURES) {
			this.failures.remove(this.failures.keySet().iterator().next());
		}
	}

	boolean mayBeRejected(BlockPos launch, BlockPos landing, long now) {
		prune(now);
		return launch != null && landing != null
				&& this.failures.containsKey(new Jump(launch, landing));
	}

	boolean rejects(BlockPos launch, BlockPos landing, long now, long liveTerrainRevision) {
		if (!mayBeRejected(launch, landing, now)) { return false; }
		Jump key = new Jump(launch, landing);
		Failure failure = this.failures.get(key);
		if (failure != null && failure.terrainRevision() != liveTerrainRevision) {
			this.failures.remove(key);
			return false;
		}
		return failure != null;
	}

	int size(long now) {
		prune(now);
		return this.failures.size();
	}

	void clear() { this.failures.clear(); }

	private void prune(long now) {
		for (Iterator<Map.Entry<Jump, Failure>> it = this.failures.entrySet().iterator(); it.hasNext(); ) {
			if (now >= it.next().getValue().until()) { it.remove(); }
		}
	}
}
