package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedPursuitSafetyPolicyTest {
	@Test
	void sourceSupportLossReconcilesActualFootCollisionEvenWithResidualPathMotion() {
		var body = new net.minecraft.util.math.Box(0.65D, 12.0D, 0.25D,
				1.25D, 13.8D, 0.85D);
		var partialSupport = new net.minecraft.util.math.Box(0.0D, 11.0D, 0.0D,
				1.0D, 12.0D, 1.0D);
		var fullSupport = new net.minecraft.util.math.Box(0.0D, 11.0D, 0.0D,
				2.0D, 12.0D, 1.0D);
		var slice = CrossedGroundContactGeometry.footSlice(body);
		assertTrue(slice.maxY < body.minY && slice.minY < body.minY,
				"only measured below-foot contact counts");
		assertTrue(CrossedGroundContactGeometry.hasActualFootCollision(body,
				probe -> probe.intersects(partialSupport)),
				"a real edge contact still permits vanilla-grounded motion");
		assertTrue(CrossedGroundContactGeometry.hasActualFootCollision(body,
				probe -> probe.intersects(fullSupport)),
				"fully supported movement remains unchanged");
		assertFalse(CrossedGroundContactGeometry.hasActualFootCollision(body,
				probe -> false), "vanished paid support must not leave a fake grounded floor");
	}

	@Test
	void onlyNamedAirborneReplaySuppressesCrowdPush() {
		assertFalse(CrossedPursuitSafetyPolicy.shouldSuppressNamedAirborneParkourPush(true, false, false),
				"grounded pursuers must keep ordinary collision separation");
		assertTrue(CrossedPursuitSafetyPolicy.shouldSuppressNamedAirborneParkourPush(true, true, false),
				"first Named midair replay must retain its physically validated arc");
		assertTrue(CrossedPursuitSafetyPolicy.shouldSuppressNamedAirborneParkourPush(true, false, true),
				"another Named midair replay must also remain undisturbed");
		assertFalse(CrossedPursuitSafetyPolicy.shouldSuppressNamedAirborneParkourPush(false, true, true),
				"Hunter/Pack/Scattered pair behavior must not silently change");
	}

	@Test
	void hiddenRunnerDetectionRespectsSneakingRangeAndMovement() {
		assertTrue(CrossedPursuitSafetyPolicy.canHearHiddenNamedRunner(false, true, 35.0D * 35.0D, 48.0D));
		assertFalse(CrossedPursuitSafetyPolicy.canHearHiddenNamedRunner(true, true, 10.0D, 48.0D),
				"sneaking must suppress sound-based admission");
		assertFalse(CrossedPursuitSafetyPolicy.canHearHiddenNamedRunner(false, false, 10.0D, 48.0D),
				"stationary hidden players still require a certified natural route");
		assertFalse(CrossedPursuitSafetyPolicy.canHearHiddenNamedRunner(false, true, 41.0D * 41.0D, 48.0D),
				"hearing must not become all-range wall vision");
		assertFalse(CrossedPursuitSafetyPolicy.canHearHiddenNamedRunner(false, true, 20.0D * 20.0D, 18.0D),
				"hunting travel restrictions must remain in force");
		assertFalse(CrossedPursuitSafetyPolicy.canHearHiddenNamedRunner(false, true, Double.NaN, 48.0D));
	}

	@Test
	void nearbyCanopyRustlingIsNotUniversalWallVision() {
		assertTrue(CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
				false, true, 6.0D, 17.5D * 17.5D, 48.0D),
				"a standing player in genuine nearby foliage should be locally noticeable");
		assertFalse(CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
				true, true, 6.0D, 10.0D * 10.0D, 48.0D), "sneaking avoids the leaf cue");
		assertFalse(CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
				false, false, 6.0D, 5.0D * 5.0D, 48.0D), "solid roofs are not leaves");
		assertFalse(CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
				false, true, 1.0D, 5.0D * 5.0D, 48.0D), "level or lower players are not canopy clues");
		assertFalse(CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
				false, true, 13.0D, 15.0D * 15.0D, 48.0D), "far above a tower is not a tree cue");
		assertFalse(CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
				false, true, 6.0D, 20.1D * 20.1D, 48.0D), "cues must be strictly range bounded");
		assertFalse(CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
				false, true, 6.0D, 19.0D * 19.0D, 18.0D),
				"hunting notice cap must still apply");
		assertFalse(CrossedPursuitSafetyPolicy.canNoticeHiddenCanopyPlayer(
				false, true, 6.0D, Double.NaN, 48.0D), "unbounded geometry is never admitted");
	}
}
