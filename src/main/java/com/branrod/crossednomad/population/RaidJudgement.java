package com.branrod.crossednomad.population;

import com.branrod.crossednomad.config.CrossedNomadConfig;

/** How a leader weighs one discovery. Pure arithmetic over what that leader knows. */
public record RaidJudgement(Decision decision, double confidence, double odds, double resolve) {
	/** Heat that keeps them at a base where they already failed twice. */
	private static final double GRUDGE = 0.2D;

	public enum Decision { ATTACK, SCOUT, RECRUIT, POSTPONE, ABANDON }

	/**
	 * @param strength what the group can field now
	 * @param distance blocks to the target
	 * @param danger summed weight of deaths this leader knows about near the target
	 * @param aggression the leader's own temperament, 0..1
	 */
	public static RaidJudgement judge(PopulationMemory memory, long now, double strength, int members, double distance,
			double danger, double aggression, int scoutAttempts, int recruitAttempts, boolean canSpareScout,
			CrossedNomadConfig.Raids config) {
		return judge(memory, now, strength, members, distance, danger, aggression, scoutAttempts, recruitAttempts, canSpareScout,
				config, new CrossedNomadConfig.Heat(), 0.0D, false);
	}

	/**
	 * @param heat what they hold against the owner of this base, 0..1. The dead frighten a calm leader and drive an angry one
	 * @param takenOver whether enough raids failed here that it has become a matter for the strongest
	 */
	public static RaidJudgement judge(PopulationMemory memory, long now, double strength, int members, double distance,
			double danger, double aggression, int scoutAttempts, int recruitAttempts, boolean canSpareScout,
			CrossedNomadConfig.Raids config, CrossedNomadConfig.Heat anger, double heat, boolean takenOver) {
		return judge(memory, now, strength, members, distance, danger, aggression, scoutAttempts, recruitAttempts, canSpareScout,
				config, anger, heat, takenOver, 0.0D);
	}

	/** @param hunger what an empty store adds to their resolve. It changes nothing about what they know or whether they are able */
	public static RaidJudgement judge(PopulationMemory memory, long now, double strength, int members, double distance,
			double danger, double aggression, int scoutAttempts, int recruitAttempts, boolean canSpareScout,
			CrossedNomadConfig.Raids config, CrossedNomadConfig.Heat anger, double heat, boolean takenOver, double hunger) {
		// One glimpse is a rumour. A place seen again later, by whoever is telling, is a target.
		// What was only watched from hiding is worth coming back for, but hardly a plan.
		double trust = memory.weight() >= 2.0F ? 1.0D : memory.weight() >= 1.0F ? 0.8D : config.silentGlimpseTrust;
		if (takenOver) {
			// Raiders fought there, so nobody doubts the place, and a grudge moves even a calm leader.
			trust = 1.0D;
			aggression = Math.max(aggression, heat);
		}
		double confidence = MemoryRules.confidence(memory, now) * trust;
		double risk = 3.5D + (memory.failedAttacks() * 3.0D + Math.min(10.0D, danger * 0.5D)) * (1.0D - heat);
		double odds = strength / risk;
		double resolve = (confidence + 0.20D * Math.min(2.0D, odds) + 0.45D * aggression + anger.resolveBonus * heat + hunger - distance / 3000.0D)
				/ config.raidCaution;

		Decision decision;
		if (confidence < 0.15D || distance > config.maxRaidDistance || memory.failedAttacks() >= 2 && !(takenOver && heat >= GRUDGE)) {
			decision = Decision.ABANDON;
		} else if (members < config.minRaidMembers || odds < 1.0D) {
			decision = recruitAttempts < 3 ? Decision.RECRUIT : Decision.ABANDON;
		} else if (members < config.minRaidMembers + Math.round(heat * anger.extraRaiders) && recruitAttempts < 2) {
			decision = Decision.RECRUIT;
		} else if (confidence < 0.60D && scoutAttempts < 2 && canSpareScout) {
			decision = Decision.SCOUT;
		} else {
			decision = resolve >= 1.20D ? Decision.ATTACK : Decision.POSTPONE;
		}
		return new RaidJudgement(decision, confidence, odds, resolve);
	}
}
