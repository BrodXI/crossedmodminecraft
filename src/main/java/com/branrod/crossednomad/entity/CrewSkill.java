package com.branrod.crossednomad.entity;

import net.minecraft.util.math.random.Random;

/**
 * One Named individual's grade in either strength or intelligence; each member carries both separately,
 * so a crew can hold a dull brute next to a sharp but fragile tracker.
 *
 * <p>{@link #UNRANKED} is the untouched Named baseline for loners, spawn eggs and older saves. Follower
 * grades only ever subtract from that baseline. {@link #LEADER} is the only grade that adds to it.</p>
 */
public enum CrewSkill {
	UNRANKED("Unranked", 1.0D, 1.0D, 20, 1.0D, 5, 10, 1.0D, 1.0D, true),
	RECRUIT("Recruit", 0.75D, 0.75D, 26, 0.95D, 3, 30, 0.60D, 1.35D, false),
	REGULAR("Regular", 0.875D, 0.87D, 23, 0.975D, 4, 20, 0.80D, 1.15D, true),
	VETERAN("Veteran", 1.0D, 1.0D, 20, 0.99D, 5, 10, 1.0D, 1.0D, true),
	LEADER("Leader", 1.0D, 1.15D, 16, 1.0D, 5, 4, 1.0D, 0.85D, true);

	private final String label;
	private final double healthFactor;
	private final double damageFactor;
	private final int attackIntervalTicks;
	private final double pursuitFactor;
	private final int parkourHops;
	private final int parkourReplanTicks;
	private final double searchFactor;
	private final double rangedFactor;
	private final boolean tactical;

	CrewSkill(String label, double healthFactor, double damageFactor, int attackIntervalTicks, double pursuitFactor,
			int parkourHops, int parkourReplanTicks, double searchFactor, double rangedFactor, boolean tactical) {
		this.label = label;
		this.healthFactor = healthFactor;
		this.damageFactor = damageFactor;
		this.attackIntervalTicks = attackIntervalTicks;
		this.pursuitFactor = pursuitFactor;
		this.parkourHops = parkourHops;
		this.parkourReplanTicks = parkourReplanTicks;
		this.searchFactor = searchFactor;
		this.rangedFactor = rangedFactor;
		this.tactical = tactical;
	}

	public String label() { return this.label; }

	/** Strength: share of the baseline health. The leader's extra health comes from the hunt-leader bonus. */
	public double healthFactor() { return this.healthFactor; }

	/** Strength: share of the baseline melee damage, held weapon included. */
	public double damageFactor() { return this.damageFactor; }

	/** Strength: ticks between melee swings. */
	public int attackIntervalTicks() { return this.attackIntervalTicks; }

	/** Intelligence: share of the ordinary pursuit input a member keeps up. Never above the baseline. */
	public double pursuitFactor() { return this.pursuitFactor; }

	/** Intelligence: how many jumps ahead this member can plan. */
	public int parkourHops() { return this.parkourHops; }

	/** Intelligence: how long a failed jump plan is accepted before looking again. */
	public int parkourReplanTicks() { return this.parkourReplanTicks; }

	/** Intelligence: how long a lost trail is worked. */
	public double searchFactor() { return this.searchFactor; }

	/** Intelligence: multiplier on ranged cooldown and spread; lower is better. */
	public double rangedFactor() { return this.rangedFactor; }

	/** Intelligence: whether this member can carry out surround, turn-taking and focus orders. */
	public boolean tactical() { return this.tactical; }

	public boolean isRanked() { return this != UNRANKED; }

	/** Rolls one follower grade. A role that lives off this trait gets a second roll and keeps the better. */
	static CrewSkill roll(Random random, boolean favoured) {
		CrewSkill first = rollOnce(random);
		if (!favoured) {
			return first;
		}
		CrewSkill second = rollOnce(random);
		return first.compareTo(second) >= 0 ? first : second;
	}

	private static CrewSkill rollOnce(Random random) {
		float roll = random.nextFloat();
		return roll < 0.30F ? RECRUIT : roll < 0.80F ? REGULAR : VETERAN;
	}

	static CrewSkill read(String value) {
		for (CrewSkill skill : values()) {
			if (skill.name().equals(value)) {
				return skill;
			}
		}
		return UNRANKED;
	}
}
