package com.branrod.crossednomad.entity.ai;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Leader-local, finite work list. Reads never extend a lease or its absolute lifetime. */
final class TraversalSectors {
	static final int LIMIT = 8;
	static final int LEASE_TICKS = 40;
	private final Map<Integer, Lease> leases = new HashMap<>();
	private int completed;
	private final long deadline;

	TraversalSectors(long deadline) { this.deadline = deadline; }

	boolean claim(int sector, UUID member, long now, Predicate<UUID> validMember) {
		cleanup(now, validMember);
		if (sector < 0 || sector >= LIMIT || now >= this.deadline
				|| (this.completed & 1 << sector) != 0 || this.leases.containsKey(sector)
				|| this.leases.values().stream().anyMatch(lease -> lease.member.equals(member))) { return false; }
		this.leases.put(sector, new Lease(member, Math.min(this.deadline, now + LEASE_TICKS)));
		return true;
	}

	boolean owns(int sector, UUID member, long now, Predicate<UUID> validMember) {
		cleanup(now, validMember);
		Lease lease = this.leases.get(sector);
		return lease != null && lease.member.equals(member);
	}

	void release(UUID member, boolean complete) {
		this.leases.entrySet().removeIf(entry -> {
			if (!entry.getValue().member.equals(member)) { return false; }
			if (complete) { this.completed |= 1 << entry.getKey(); }
			return true;
		});
	}

	boolean isCompleted(int sector) {
		return sector >= 0 && sector < LIMIT && (this.completed & 1 << sector) != 0;
	}

	void cleanup(long now, Predicate<UUID> validMember) {
		this.leases.values().removeIf(lease -> now >= lease.until || !validMember.test(lease.member));
	}

	int retained() { return this.leases.size(); }
	private record Lease(UUID member, long until) { }
}
