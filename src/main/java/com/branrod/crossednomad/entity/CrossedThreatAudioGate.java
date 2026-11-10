package com.branrod.crossednomad.entity;

import java.util.Map;
import java.util.WeakHashMap;

/** Server-thread shared cadence for nearby Crossed vocalizations. */
final class CrossedThreatAudioGate<K> {
	private final Map<K, Long> lastHeardAt = new WeakHashMap<>();
	private final int minimumIntervalTicks;

	CrossedThreatAudioGate(int minimumIntervalTicks) {
		this.minimumIntervalTicks = Math.max(1, minimumIntervalTicks);
	}

	boolean admit(K player, long now) {
		if (player == null) {
			return false;
		}
		Long last = this.lastHeardAt.get(player);
		if (last != null && now >= last && now - last < this.minimumIntervalTicks) {
			return false;
		}
		this.lastHeardAt.put(player, now);
		return true;
	}
}
