package com.branrod.crossednomad.entity.ai;

import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class CrossedExhaustedFrontierWatchTest {
	private static final UUID PLAYER = UUID.randomUUID();
	private static final BlockPos END = new BlockPos(33,77,-16);
	private static final Vec3d ACTOR = new Vec3d(33.15,77,-16.63);
	@Test void w9SparseRepeatedLowerFrontier() {
		var watch = new CrossedExhaustedFrontierWatch();
		var old = new CrossedElevatedPartialStallWatch();
		long[] ticks = {487,567,607,767};
		// Last W9 sample is too far apart for the bounded witness: use a fresh
		// intermediate admitted observation, not elapsed time as evidence.
		long[] observed = {487,567,607,687};
		for(int i=0;i<4;i++) {
			Vec3d player = new Vec3d(82-i*8,84,0);
			assertFalse(old.rejectLowerPartial(PLAYER,ACTOR,player,END,3,77,ticks[i]));
			assertEquals(i==3,watch.observe(PLAYER,ACTOR,player,END,3,77,observed[i]));
		}
		assertTrue(watch.consumeNewExhaustion());
		assertFalse(watch.consumeNewExhaustion());
		var escalation = new TraversalEscalation();
		escalation.reset();
		escalation.recordFreshProbe(687,TraversalEscalation.Probe.FAILED);
		assertFalse(escalation.isConfirmed());
		escalation.recordFreshProbe(697,TraversalEscalation.Probe.FAILED);
		assertTrue(escalation.isConfirmed());
	}
	@Test void productiveAndRisingRoutesNeverQualify() {
		var watch = new CrossedExhaustedFrontierWatch();
		for(int i=0;i<8;i++) {
			assertFalse(watch.observe(PLAYER,ACTOR.add(i*4,0,0),new Vec3d(100,84,0),
				END.add(i*4,0,0),3,77,i*40));
			assertFalse(watch.observe(PLAYER,ACTOR,new Vec3d(100,84,0),END,3,80,i*40));
			assertFalse(watch.observe(PLAYER,ACTOR,new Vec3d(100,84,0),END,20,77,i*40));
		}
	}

	@Test void recordedW9ProbeTimesRequireContinuousPhysicalEvidence() {
		var watch = new CrossedExhaustedFrontierWatch();
		var withoutContinuity = new CrossedExhaustedFrontierWatch();
		long[] ticks = {487,567,607,767};
		Vec3d[] actors = {
			new Vec3d(31.9289,77,-15.3),
			new Vec3d(33.15736,77,-16.6333),
			new Vec3d(33.24569,77,-16.7643),
			new Vec3d(32.70616,77,-18.2598)
		};
		Vec3d[] players = {
			new Vec3d(82,84,0),new Vec3d(92,84,0),
			new Vec3d(81,84,0),new Vec3d(55,84,0)
		};
		int[] lengths = {3,2,2,4};
		// Only these four probes are recorded W9 observations. Interpolated
		// physical ticks below model continuity; they are NOT recorded history.
		for(int i=0;i<ticks.length;i++) {
			if(i>0) {
				for(long t=ticks[i-1]+1;t<=ticks[i];t++) {
					double f=(double)(t-ticks[i-1])/(ticks[i]-ticks[i-1]);
					watch.observePhysicalTick(PLAYER,actors[i-1].lerp(actors[i],f),
						players[i-1].lerp(players[i],f),true,t);
				}
			}
			assertEquals(i==3,watch.observe(PLAYER,actors[i],players[i],END,lengths[i],77,ticks[i]));
			assertFalse(withoutContinuity.observe(PLAYER,actors[i],players[i],END,lengths[i],77,ticks[i]));
		}
		assertTrue(watch.consumeNewExhaustion());
	}
	@Test void noElapsedTimeOnlyAndIdentityChange() {
		var watch = new CrossedExhaustedFrontierWatch();
		var player = new Vec3d(82,84,0);
		assertFalse(watch.observe(PLAYER,ACTOR,player,END,3,77,0));
		assertFalse(watch.observe(PLAYER,ACTOR,player,END,3,77,100));
		assertFalse(watch.observe(PLAYER,ACTOR,player,END,3,77,100));
		assertFalse(watch.observe(PLAYER,ACTOR,player,END,3,77,300));
		assertFalse(watch.observe(UUID.randomUUID(),ACTOR,player,END,3,77,340));
	}

	@Test void certifiedLongSuffixNeedsContinuousNearTerminalPhysicalEvidence() {
		var continuous = new CrossedExhaustedFrontierWatch();
		var sparse = new CrossedExhaustedFrontierWatch();
		var player = new Vec3d(82,84,0);
		for (long tick = 0; tick <= 90; tick++) {
			continuous.observePhysicalTick(PLAYER,ACTOR,player,true,tick);
			if (tick % 30 != 0) continue;
			assertEquals(tick == 90, continuous.observeCertifiedSuffix(
					PLAYER,ACTOR,player,END,20,77,tick));
			assertFalse(sparse.observeCertifiedSuffix(PLAYER,ACTOR,player,END,20,77,tick));
		}
		assertTrue(continuous.consumeNewExhaustion());
		continuous.observePhysicalTick(PLAYER,ACTOR,player,true,92);
		assertFalse(continuous.suppressesHorizontalProgress(PLAYER,ACTOR,player,true,92));
	}

	@Test void certifiedLengthDoesNotOverrideActualRiseOrTerminalDistance() {
		var watch = new CrossedExhaustedFrontierWatch();
		var player = new Vec3d(82,84,0);
		for (long tick = 0; tick <= 100; tick++) {
			watch.observePhysicalTick(PLAYER,ACTOR,player,true,tick);
			assertFalse(watch.observeCertifiedSuffix(PLAYER,ACTOR,player,END.add(8,0,0),20,77,tick));
			assertFalse(watch.observeCertifiedSuffix(PLAYER,ACTOR,player,END,20,80,tick));
		}
	}
	@Test void terraceM0RepeatedSameLevelTerminalNeedsRealPhysicalStagnation() {
		var watch = new CrossedExhaustedFrontierWatch();
		var sparse = new CrossedExhaustedFrontierWatch();
		long[] ticks = {560, 590, 620, 650};
		Vec3d[] actors = {
			new Vec3d(31.9305,77,-16.5862),
			new Vec3d(33.0920,77,-16.5281),
			new Vec3d(33.3183,77,-16.1994),
			new Vec3d(33.1053,77,-16.6065)
		};
		Vec3d[] players = {
			new Vec3d(105,77,0),new Vec3d(113,77,0),
			new Vec3d(122,77,0),new Vec3d(119,77,0)
		};
		for (int i=0; i<ticks.length; i++) {
			if (i>0) {
				for(long t=ticks[i-1]+1; t<=ticks[i]; t++) {
					double f=(double)(t-ticks[i-1])/(ticks[i]-ticks[i-1]);
					watch.observePhysicalTick(PLAYER,actors[i-1].lerp(actors[i],f),
							players[i-1].lerp(players[i],f),true,t);
				}
			}
			assertEquals(i==3,watch.observeCertifiedSuffix(
					PLAYER,actors[i],players[i],END,2,77,ticks[i]),
					"real repeated same-level original M0 terminal must eventually stop masking failure");
			assertFalse(sparse.observeCertifiedSuffix(PLAYER,actors[i],players[i],END,2,77,ticks[i]),
					"missing continuous physical ticks cannot certify stale terminal");
		}
		assertTrue(watch.consumeNewExhaustion());
	}
	@Test void sameLevelProductiveAndRisingPathsCannotExhaust() {
		var watch = new CrossedExhaustedFrontierWatch();
		for (long t=0; t<=120; t++) {
			var actor = new Vec3d(33.1+t*.08,77,-16.6);
			var end = new BlockPos(34+(int)(t*.08),77,-16);
			watch.observePhysicalTick(PLAYER,actor,new Vec3d(120,77,0),true,t);
			if (t%30==0) assertFalse(watch.observeCertifiedSuffix(
					PLAYER,actor,new Vec3d(120,77,0),end,2,77,t));
		}
		assertFalse(watch.observeCertifiedSuffix(PLAYER,ACTOR,
				new Vec3d(120,77,0),END,2,79,150),
				"an actual rising suffix must retain natural navigation priority");
	}
}
