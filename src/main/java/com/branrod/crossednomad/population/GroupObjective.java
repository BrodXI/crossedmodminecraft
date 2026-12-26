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
	MARK(true),
	/** One of them on the way to look at a base again and leave a sign of it. Never leads to a raid. */
	STALK(true),
	/** Found where a survivor lives and watching from a distance, without a sound, before slipping away with the news. */
	SPY(false),
	/** Out from the camp to see what the land has to offer. */
	SCAVENGE(true),
	/** Back to the camp with whatever they found. */
	HAUL(true);

	private final boolean travels;

	GroupObjective(boolean travels) { this.travels = travels; }

	public boolean travels() { return this.travels; }

	/** Avoiding a fight matters more than finding one. */
	public boolean evasive() { return this == REPORT || this == RETREAT || this == MARK || this == STALK || this == SPY; }

	/** On the way to a base to leave marks there. */
	public boolean visits() { return this == MARK || this == STALK; }

	/** Nothing going on that could not wait a night. */
	boolean idle() { return this == REST || this == ROAM || this == PATROL || this == OCCUPY || this == REGROUP; }

	static GroupObjective read(int ordinal) {
		return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : REST;
	}
}
