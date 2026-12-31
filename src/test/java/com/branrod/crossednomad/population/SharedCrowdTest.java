package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.branrod.crossednomad.config.CrossedNomadConfig;

import org.junit.jupiter.api.Test;

/** Six players far apart used to get 60, 60, 30, 0, 0 and 0 Crossed around them on a server that carries 150. */
class SharedCrowdTest {
	private static int share(int players, double between) {
		List<PopulationWorld.Survivor> survivors = IntStream.range(0, players).mapToObj(i -> new PopulationWorld.Survivor(UUID.randomUUID(), i * between, 64.0D, 0.0D)).toList();
		return PopulationDirector.share(survivors, new CrossedNomadConfig().population);
	}

	@Test
	void playersFarApartDivideWhatTheServerCarries() {
		assertEquals(60, share(1, 0.0D));
		assertEquals(60, share(2, 2000.0D));
		assertEquals(50, share(3, 2000.0D));
		assertEquals(25, share(6, 2000.0D));
	}

	@Test
	void playersTogetherHaveTheSamePeopleAroundThem() { assertEquals(60, share(8, 10.0D)); }
}
