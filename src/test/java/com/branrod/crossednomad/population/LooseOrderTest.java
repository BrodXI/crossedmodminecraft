package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import org.junit.jupiter.api.Test;

class LooseOrderTest {
	@Test
	void everybodyHasRoomAndNobodyIsFarFromTheLeader() {
		SplittableRandom random = new SplittableRandom(5L);
		for (int followers = 1; followers <= 24; followers++) {
			for (int round = 0; round < 20; round++) {
				List<double[]> places = new ArrayList<>(List.of(new double[] {0.0D, 0.0D}));
				for (int rank = 0; rank < followers; rank++) { places.add(LooseOrder.offset(rank, followers, PopulationSeeder.uuid(random))); }
				double behind = 0.0D;
				for (int i = 0; i < places.size(); i++) {
					for (int j = 0; j < i; j++) {
						double apart = Math.hypot(places.get(i)[0] - places.get(j)[0], places.get(i)[1] - places.get(j)[1]);
						assertTrue(apart > 1.8D, followers + " followers, " + i + " and " + j + " are " + apart + " apart");
					}
					behind += places.get(i)[0];
					assertTrue(Math.hypot(places.get(i)[0], places.get(i)[1]) < 4.0D + 5.5D * Math.sqrt(followers), "within sight of the leader");
				}
				assertTrue(behind < 0.0D, "the leader is in front of most of them");
			}
		}
	}
}
