package com.branrod.crossednomad.population;

import com.branrod.crossednomad.config.CrossedNomadConfig;

/** How a leader weighs one discovery. Pure arithmetic over what that leader knows. */
public record RaidJudgement(Decision decision, double confidence, double odds, double resolve) {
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
		// One glimpse is a rumour. A place seen again later, by whoever is telling, is a target.
		// What was only watched from hiding is worth coming back for, but hardly a plan.
		double trust = memory.weight() >= 2.0F ? 1.0D : memory.weight() >= 1.0F ? 0.8D : config.silentGlimpseTrust;
		double confidence = MemoryRules.confidence(memory, now) * trust;
		double risk = 3.5D + memory.failedAttacks() * 3.0D + Math.min(10.0D, danger * 0.5D);
		double odds = strength / risk;
		double resolve = (confidence + 0.20D * Math.min(2.0D, odds) + 0.45D * aggression - distance / 3000.0D)
				/ config.raidCaution;

		Decision decision;
		if (confidence < 0.15D || distance > config.maxRaidDistance || memory.failedAttacks() >= 2) {
			decision = Decision.ABANDON;
		} else if (members < config.minRaidMembers || odds < 1.0D) {
			decision = recruitAttempts < 3 ? Decision.RECRUIT : Decision.ABANDON;
		} else if (confidence < 0.60D && scoutAttempts < 2 && canSpareScout) {
			decision = Decision.SCOUT;
		} else {
			decision = resolve >= 1.20D ? Decision.ATTACK : Decision.POSTPONE;
		}
		return new RaidJudgement(decision, confidence, odds, resolve);
	}
}
