package com.branrod.crossednomad.entity.ai;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** FIFO admission with per-waiter retry windows and hard per-tick capacity. */
final class TraversalProbeBudget {
	private final int capacity;
	private final Map<Integer, Waiter> waiting = new LinkedHashMap<>();
	private final Map<Integer, Long> admitted = new LinkedHashMap<>();
	private final Set<Integer> reservedActors = new HashSet<>();
	private long tick = Long.MIN_VALUE;
	private int used;
	private int reserved;

	TraversalProbeBudget(int capacity) { this.capacity = capacity; }

	boolean acquire(int actor, long now, int cost) { return acquire(actor, now, cost, false); }

	boolean acquire(int actor, long now, int cost, boolean invalidated) {
		return acquire(actor, now, cost, invalidated, now + 1L);
	}

	boolean acquire(int actor, long now, int cost, boolean invalidated, long retryAt) {
		if (cost < 1 || cost > this.capacity) { throw new IllegalArgumentException("probe cost"); }
		beginTick(now);
		if (this.admitted.containsKey(actor) && !invalidated) { return false; }

		long nextRetryAt = Math.max(now + 1L, retryAt);
		Waiter waiter = this.waiting.get(actor);
		if (waiter != null && waiter.readyAt() > now) {
			return false;
		}

		if (waiter != null) {
			if (!this.reservedActors.contains(actor)) {
				this.waiting.put(actor, new Waiter(nextRetryAt, cost));
				return false;
			}

			int actorReservation = waiter.cost();
			int available = this.capacity - (this.reserved - actorReservation);
			if (this.used + cost > available) {
				releaseReservation(actor, actorReservation);
				this.waiting.put(actor, new Waiter(nextRetryAt, cost));
				return false;
			}

			releaseReservation(actor, actorReservation);
			this.waiting.remove(actor);
		} else if (this.used + cost > this.capacity - this.reserved) {
			this.waiting.put(actor, new Waiter(nextRetryAt, cost));
			return false;
		}

		this.admitted.put(actor, now);
		this.used += cost;
		return true;
	}

	private void beginTick(long now) {
		if (this.tick == now) {
			return;
		}

		this.tick = now;
		this.used = 0;
		this.reserved = 0;
		this.admitted.clear();
		this.reservedActors.clear();
		this.waiting.entrySet().removeIf(entry -> entry.getValue().readyAt() < now);

		for (Map.Entry<Integer, Waiter> entry : this.waiting.entrySet()) {
			Waiter waiter = entry.getValue();
			if (waiter.readyAt() != now) {
				continue;
			}
			if (this.reserved + waiter.cost() > this.capacity) {
				break;
			}
			this.reserved += waiter.cost();
			this.reservedActors.add(entry.getKey());
		}
	}

	private void releaseReservation(int actor, int cost) {
		if (this.reservedActors.remove(actor)) {
			this.reserved -= cost;
		}
	}

	private record Waiter(long readyAt, int cost) { }
}
