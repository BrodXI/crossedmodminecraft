package com.branrod.crossednomad.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import net.minecraft.client.model.ModelPart;

/** The rules of docs/ANIMATION.md that can be measured: upright, and limbs that swing to the back as well as to the front. */
class CrossedGaitTest {
	private static final int BODIES = 40;
	private final ModelPart root = CrossedPeople.ALL.getFirst().model().createModel();
	private final CrossedMotion.Rig rig = new CrossedMotion.Rig(this.root);

	/** Over all bodies: degrees they lean, how far a hand gets before and behind its shoulder, the share of the time it is in front, and arms that never get behind. */
	private record Gait(double lean, double front, double back, double before, double never, double thighTurn) { }

	private Gait watch(float speed, boolean attacking) {
		double lean = 0.0D, front = 0.0D, back = 0.0D, before = 0.0D, never = 0.0D, turn = 0.0D;
		int frames = 0;
		for (long body = 0; body < BODIES; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body * 7919L + 3L);
			float[] most = {-99.0F, -99.0F}, least = {99.0F, 99.0F}, thigh = {Float.NaN, Float.NaN};
			for (int frame = 0; frame < 800; frame++) {
				CrossedMotion.Input in = new CrossedMotion.Input();
				in.age = frame * 0.25F;
				in.ground = true;
				in.front = speed * 0.25F;
				in.attacking = attacking;
				state.advance(in);
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
				if (frame < 200) { continue; }
				frames++;
				lean += Math.toDegrees(this.root.getChild("body").pitch);
				for (int i = 0; i < 2; i++) {
					String side = i == 0 ? "right" : "left";
					float ahead = ahead(this.root.getChild(side + "_arm"), side + "_forearm");
					most[i] = Math.max(most[i], ahead);
					least[i] = Math.min(least[i], ahead);
					if (ahead > 0.0F) { before += 0.5D; }
					float pitch = this.root.getChild(side + "_leg").pitch;
					if (!Float.isNaN(thigh[i])) { turn = Math.max(turn, Math.abs(pitch - thigh[i])); }
					thigh[i] = pitch;
				}
			}
			for (int i = 0; i < 2; i++) {
				front += most[i] / BODIES / 2.0D;
				back -= least[i] / BODIES / 2.0D;
				if (least[i] > -3.0F) { never += 0.5D / BODIES; }
			}
		}
		return new Gait(lean / frames, front, back, before / frames, never, turn);
	}

	/** How far the palm is before the shoulder. */
	private static float ahead(ModelPart arm, String forearm) {
		ModelPart lower = arm.getChild(forearm);
		Quaternionf turn = new Quaternionf().rotationZYX(arm.roll, arm.yaw, arm.pitch);
		Vector3f elbow = new Vector3f(lower.pivotX, lower.pivotY, lower.pivotZ).rotate(turn);
		return -elbow.add(new Vector3f(0.0F, 6.0F, 0.0F).rotate(turn.mul(new Quaternionf().rotationZYX(lower.roll, lower.yaw, lower.pitch)))).z;
	}

	@Test
	void nobodyRunsHunchedOver() {
		assertTrue(watch(0.0F, false).lean < 9.0D);
		assertTrue(watch(0.0F, true).lean < 14.0D);
		assertTrue(watch(0.11F, false).lean < 9.0D);
		assertTrue(watch(0.26F, true).lean < 18.0D);
	}

	@Test
	void armsSwingBehindTheBodyToo() {
		for (float speed : new float[] {0.11F, 0.18F, 0.26F}) {
			Gait gait = watch(speed, speed > 0.2F);
			assertTrue(gait.back > 0.8D * gait.front, gait + " at " + speed);
			assertTrue(gait.before < 0.65D, gait + " at " + speed);
			assertTrue(gait.never < 0.2D, gait + " at " + speed);
		}
		// Ready for a blow one hand is drawn back.
		Gait ready = watch(0.0F, true);
		assertTrue(ready.back > 3.0D && ready.before < 0.75D, ready.toString());
	}

	/** Whichever hand strikes, the other one swings the opposite way. Only a two-handed blow keeps both in front. */
	@Test
	void theOtherHandGoesBackInABlow() {
		int both = 0, frames = 0;
		for (long body = 0; body < 100; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body);
			for (int frame = 0; frame < 500; frame++) {
				CrossedMotion.Input in = new CrossedMotion.Input();
				int beat = frame / 4 % 22;
				in.age = frame * 0.25F;
				in.ground = true;
				in.attacking = true;
				in.armed = body % 2 == 0;
				in.swinging = frame > 40 && beat < 6;
				in.swingTicks = beat;
				in.windingUp = frame > 40 && beat >= 15;
				state.advance(in);
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
				if (frame < 60 || state.blowWeight() < 0.9F) { continue; }
				frames++;
				if (ahead(this.root.getChild("right_arm"), "right_forearm") > 1.0F && ahead(this.root.getChild("left_arm"), "left_forearm") > 1.0F) { both++; }
				assertTrue(Math.toDegrees(this.root.getChild("body").pitch) < 38.0D, "doubled up over a blow, body " + body);
			}
		}
		assertTrue(both < 0.25D * frames, "both hands in front " + both + " of " + frames);
	}

	/** The hips work with every step: they tip, turn and drop to one side against a chest that does its own swing. */
	@Test
	void hipsAreNeverStill() {
		int[] ways = {CrossedMotion.HIP_LEAN, CrossedMotion.HIP_TWIST, CrossedMotion.HIP_SWAY};
		double[] least = {6.0D, 15.0D, 12.0D};
		for (float speed : new float[] {0.11F, 0.18F, 0.26F}) {
			double[] swing = new double[ways.length];
			for (long body = 0; body < BODIES; body++) {
				CrossedMotion.State state = new CrossedMotion.State(body * 7919L + 3L);
				double[] low = {9.0D, 9.0D, 9.0D}, high = {-9.0D, -9.0D, -9.0D};
				for (int frame = 0; frame < 300; frame++) {
					CrossedMotion.Input in = new CrossedMotion.Input();
					in.age = frame * 0.25F;
					in.ground = true;
					in.front = speed * 0.25F;
					state.advance(in);
					for (int i = 0; frame >= 200 && i < ways.length; i++) {
						low[i] = Math.min(low[i], state.now[ways[i]]);
						high[i] = Math.max(high[i], state.now[ways[i]]);
					}
				}
				for (int i = 0; i < ways.length; i++) { swing[i] += Math.toDegrees(high[i] - low[i]) / BODIES; }
			}
			for (int i = 0; i < ways.length; i++) { assertTrue(swing[i] > least[i], "way " + i + " only " + swing[i] + " degrees at " + speed); }
		}
	}

	/** A knee cannot be folded so far that the thigh whirls round the hip. */
	@Test
	void thighsSwingAndNeverTurnRound() {
		for (float speed : new float[] {0.11F, 0.18F, 0.26F}) {
			Gait gait = watch(speed, false);
			assertTrue(gait.thighTurn < 0.6D, gait.thighTurn + " in a quarter of a tick at " + speed);
		}
	}
}
