package com.branrod.crossednomad.population;

import java.util.UUID;
import java.util.random.RandomGenerator;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;

/** Rolls the size and make-up of new groups. */
public final class PopulationSeeder {
	public enum SizeClass {
		LONE(1, 1), SMALL(2, 4), PACK(5, 9), LARGE(10, 20), HORDE(21, 50), CREW(5, 9);

		final int min;
		final int max;

		SizeClass(int min, int max) {
			this.min = min;
			this.max = max;
		}

		/** Class a group of this size reads as when a player meets it. */
		public static SizeClass of(PopulationGroup group) {
			if (group.crew()) { return CREW; }
			int size = group.size();
			return size <= 1 ? LONE : size <= 4 ? SMALL : size <= 9 ? PACK : size <= 20 ? LARGE : HORDE;
		}
	}

	private PopulationSeeder() {
	}

	public static SizeClass rollSize(CrossedNomadConfig.Population config, RandomGenerator random) {
		double[] weights = weights(config);
		double total = 0.0D;
		for (double weight : weights) { total += weight; }
		double roll = random.nextDouble() * total;
		for (int i = 0; i < weights.length; i++) {
			roll -= weights[i];
			if (roll < 0.0D) { return SizeClass.values()[i]; }
		}
		return SizeClass.SMALL;
	}

	/** Expected number of Crossed in a newly placed group. */
	static double averageSize(CrossedNomadConfig.Population config) {
		double[] weights = weights(config);
		double total = 0.0D;
		double sum = 0.0D;
		for (int i = 0; i < weights.length; i++) {
			SizeClass size = SizeClass.values()[i];
			total += weights[i];
			sum += weights[i] * (size.min + size.max) / 2.0D;
		}
		return total <= 0.0D ? 1.0D : sum / total;
	}

	private static double[] weights(CrossedNomadConfig.Population config) {
		return new double[] {config.loneWeight, config.smallGroupWeight, config.packWeight, config.largePackWeight,
				config.hordeWeight, config.crewWeight};
	}

	static UUID uuid(RandomGenerator random) {
		long high = random.nextLong() & 0xFFFFFFFFFFFF0FFFL | 0x4000L;
		long low = random.nextLong() & 0x3FFFFFFFFFFFFFFFL | 0x8000000000000000L;
		return new UUID(high, low);
	}

	public static PopulationGroup create(SizeClass size, double x, double z, long now,
			CrossedNomadConfig.Population config, RandomGenerator random) {
		int count = size.min + random.nextInt(size.max - size.min + 1);
		return create(size, count, x, z, now, config, random);
	}

	static PopulationGroup create(SizeClass size, int count, double x, double z, long now,
			CrossedNomadConfig.Population config, RandomGenerator random) {
		PopulationGroup group = new PopulationGroup(uuid(random), x, z, now);
		double hunter = config.hunterChanceMultiplier;
		switch (size) {
			case LONE -> add(group, single(random, 0.08D * hunter, 0.24D), random);
			case SMALL -> {
				// Small bands keep to their own kind, as the old spawns did.
				CrossedArchetype tier = single(random, 0.05D * hunter, 0.38D);
				for (int i = 0; i < count; i++) { add(group, tier, random); }
			}
			case PACK -> fill(group, count, 0.14D * hunter, 1, 0.65D, random);
			case LARGE -> fill(group, count, 0.22D * hunter, 2, 0.45D, random);
			case HORDE -> fill(group, count, 0.30D * hunter, 2, 0.22D, random);
			case CREW -> {
				int named = Math.max(2, Math.round(count * 0.6F));
				for (int i = 0; i < count; i++) {
					add(group, i < named ? CrossedArchetype.NAMED_CREW : CrossedArchetype.HUNTER, random);
				}
				group.crew = true;
			}
		}
		group.leader();
		return group;
	}

	private static CrossedArchetype single(RandomGenerator random, double hunterChance, double packChance) {
		double roll = random.nextDouble();
		return roll < hunterChance ? CrossedArchetype.HUNTER
				: roll < hunterChance + packChance ? CrossedArchetype.PACK : CrossedArchetype.SCATTERED;
	}

	private static void fill(PopulationGroup group, int count, double hunterChance, int maxHunters, double packShare, RandomGenerator random) {
		int hunters = random.nextDouble() < hunterChance ? 1 + random.nextInt(maxHunters) : 0;
		for (int i = 0; i < count; i++) {
			add(group, i < hunters ? CrossedArchetype.HUNTER
					: random.nextDouble() < packShare ? CrossedArchetype.PACK : CrossedArchetype.SCATTERED, random);
		}
	}

	static PopulationMember add(PopulationGroup group, CrossedArchetype tier, RandomGenerator random) {
		PopulationMember member = new PopulationMember(uuid(random), tier);
		if (tier == CrossedArchetype.NAMED_CREW) {
			member.setIntelligence(group.members().isEmpty() ? 1.15F : 0.6F + random.nextFloat() * 0.4F);
		}
		group.assignSquad(member);
		group.members().add(member);
		return member;
	}
}
