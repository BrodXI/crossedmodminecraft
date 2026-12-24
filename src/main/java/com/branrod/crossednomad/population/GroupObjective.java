package com.branrod.crossednomad.population;

/** What a group is currently trying to do. */
public enum GroupObjective {
	REST(false),
	ROAM(true),
	MIGRATE(true),
	OCCUPY(true),
	PATROL(true),
	/** Following up a sighting. An ordinary hunt, never an organized raid. */
	INVESTIGATE(true),
	/** A small detail sent to look at a place before the leader decides. */
	SCOUT(true),
	/** Carrying a discovery to a crew that could use it. */
	REPORT(true),
	RECRUIT(true),
	RAID(true),
	INVADE_VILLAGE(true),
	RETREAT(true),
	REGROUP(false),
	RELOCATE(true),
	/** Waiting out of sight near a base that has been, or is about to be, marked. */
	CAMP(true),
	/** A few of the camp on their way to mark the base. */
	MARK(true);

	private final boolean travels;

	GroupObjective(boolean travels) { this.travels = travels; }

	public boolean travels() { return this.travels; }

	/** Avoiding a fight matters more than finding one. */
	public boolean evasive() { return this == REPORT || this == RETREAT || this == MARK; }

	static GroupObjective read(int ordinal) {
		return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : REST;
	}
}
