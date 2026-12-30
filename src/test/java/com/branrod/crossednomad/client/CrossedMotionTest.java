package com.branrod.crossednomad.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;

class CrossedMotionTest {
	private final ModelPart root = CrossedPeople.ALL.getFirst().model().createModel();
	private final CrossedMotion.Rig rig = new CrossedMotion.Rig(this.root);

	/** Where a planted boot stands on the ground must not change while the body passes over it. */
	@Test
	void plantedFeetDoNotSlide() {
		for (float speed : new float[] {0.05F, 0.10F, 0.16F, 0.23F, 0.30F}) {
			for (long body = 0; body < 12; body++) {
				CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
				float age = walk(state, 0.0F, speed, 60.0F);
				float worst = 0.0F;
				float last = Float.NaN;
				for (int frame = 0; frame < 200; frame++) {
					float before = state.phase;
					CrossedMotion.Input in = ground(age += 0.25F);
					in.front = speed * 0.25F;
					state.advance(in);
					float ahead = state.now[CrossedMotion.RIGHT_FOOT + 2];
					boolean planted = state.phase < state.stance() && before < state.phase;
					if (planted && !Float.isNaN(last)) { worst = Math.max(worst, Math.abs(ahead - last + speed * 0.25F * 16.0F)); }
					last = planted ? ahead : Float.NaN;
				}
				assertTrue(worst < 0.12F, "speed " + speed + " slides " + worst + " px a frame");
			}
		}
	}

	@Test
	void bootsNeitherSinkNorHover() {
		for (float speed : new float[] {0.0F, 0.10F, 0.28F}) {
			CrossedMotion.State state = new CrossedMotion.State(99L);
			float age = 0.0F;
			for (int frame = 0; frame < 600; frame++) {
				CrossedMotion.Input in = ground(age += 0.25F);
				in.front = speed * 0.25F;
				state.advance(in);
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
				float low = Math.max(sole(this.root, "right"), sole(this.root, "left"));
				assertTrue(low < 24.5F, "sinks to " + low + " at speed " + speed);
				if (speed < 0.2F) { assertTrue(low > 23.2F, "hovers at " + low + " at speed " + speed); }
			}
		}
	}

	/** At the speeds they really have, the legs move like those of people: about a second for two walking steps, half of one at a run. */
	@Test
	void stridesFitTheGround() {
		for (float[] pace : new float[][] {{0.06F, 10.0F, 22.0F}, {0.11F, 11.0F, 20.0F}, {0.14F, 10.0F, 16.0F}, {0.225F, 8.0F, 15.0F}, {0.26F, 8.0F, 14.0F}}) {
			for (long body = 0; body < 20; body++) {
				CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
				walk(state, 0.0F, pace[0], 60.0F);
				float ticks = state.reach() / state.stance() / (pace[0] * 16.0F);
				assertTrue(ticks > pace[1] && ticks < pace[2], ticks + " ticks a stride at " + pace[0]);
			}
		}
	}

	/** Boots stay on their spot while the body starts, turns, goes sideways and stops. */
	@Test
	void bootsHoldTheirSpotWhateverTheBodyDoes() {
		for (long body = 0; body < 40; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body);
			walk(state, 0.0F, 0.0F, 20.0F);
			float age = 20.0F;
			double x = 0.0D, z = 0.0D, yaw = 0.0D;
			double[] last = null;
			for (int frame = 0; frame < 1200; frame++) {
				CrossedMotion.Input in = ground(age += 0.25F);
				int part = frame / 100;
				float speed = new float[] {0.12F, 0.0F, 0.05F, 0.23F}[part % 4] * 0.25F;
				double way = part % 3 * 0.8D;
				in.front = speed * Math.cos(way);
				in.right = speed * Math.sin(way);
				in.turned = part % 5 == 2 ? 1.5F : 0.0F;
				double[] moved = {in.right, in.front};
				x += 16.0D * (moved[0] * Math.cos(yaw) + moved[1] * Math.sin(yaw));
				z += 16.0D * (moved[1] * Math.cos(yaw) - moved[0] * Math.sin(yaw));
				yaw += Math.toRadians(in.turned);
				state.advance(in);
				double[] now = new double[6];
				for (int foot = 0; foot < 2; foot++) {
					int at = foot == 0 ? CrossedMotion.RIGHT_FOOT : CrossedMotion.LEFT_FOOT;
					double right = (foot == 0 ? 1.0D : -1.0D) * state.now[at];
					double front = state.now[at + 2];
					now[foot * 3] = x + right * Math.cos(yaw) + front * Math.sin(yaw);
					now[foot * 3 + 1] = z + front * Math.cos(yaw) - right * Math.sin(yaw);
					now[foot * 3 + 2] = state.planted(foot) ? 1.0D : 0.0D;
					assertTrue(Math.hypot(right, front) < 14.0D, "a leg is torn off: " + right + " " + front + " in part " + part);
					if (last != null && last[foot * 3 + 2] > 0.0D && now[foot * 3 + 2] > 0.0D) {
						double slid = Math.hypot(now[foot * 3] - last[foot * 3], now[foot * 3 + 1] - last[foot * 3 + 1]);
						assertTrue(slid < 0.12D, "slides " + slid + " px in part " + part + " frame " + frame);
					}
				}
				last = now;
			}
		}
	}

	/** A crawl: every hand comes forward over the water with a bent elbow and goes back below it. Whole circles with a straight arm looked like a helicopter. */
	@Test
	void swimmersReachOverTheWaterAndPullBelowIt() {
		for (long body = 0; body < 40; body++) {
			int chase = rounds(body, 0.18F);
			int slow = rounds(body, 0.04F);
			assertTrue(chase >= 6 && chase <= 9, chase + " rounds in 100 ticks of a chase, body " + body);
			assertTrue(slow >= 2 && slow < chase, slow + " rounds in 100 ticks when slow, body " + body);
		}
	}

	/** On land a blow goes to the front. For whoever lies in the water that is the ground below; the victim is ahead of the head. */
	@Test
	void blowsInTheWaterReachPastTheHead() {
		for (long body = 0; body < 40; body++) {
			for (int kind = 0; kind < 4; kind++) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				float age = 0.0F;
				for (int tick = 0; tick < 40; tick++) {
					CrossedMotion.Input in = swimmer(age += 1.0F, 0.18F);
					in.attacking = true;
					in.armed = kind % 2 == 0;
					in.brute = kind > 1;
					in.windingUp = tick > 33;
					state.advance(in);
				}
				for (int tick = 0; tick < 2; tick++) {
					CrossedMotion.Input in = swimmer(age += tick == 0 ? 0.01F : CrossedMotion.CONTACT, 0.0F);
					in.attacking = in.swinging = true;
					in.armed = kind % 2 == 0;
					in.brute = kind > 1;
					in.swingTicks = tick;
					state.advance(in);
				}
				assertTrue(state.blowWeight() > 0.9F, "no blow, body " + body);
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
				float reach = Math.min(hand(this.root, "right").y, hand(this.root, "left").y);
				assertTrue(reach < -6.0F, "hand only at " + reach + ", body " + body + " kind " + kind);
			}
		}
	}

	private static CrossedMotion.Input swimmer(float age, float speed) {
		CrossedMotion.Input in = ground(age);
		in.ground = false;
		in.water = true;
		in.swim = 1.0F;
		in.front = speed;
		return in;
	}

	/** Flat out, head and hands reached into a wall they swam up to; later, a small change of depth flipped them upside down there. */
	@Test
	void swimmersStandUpAgainstAWall() {
		for (float size : new float[] {0.94F, 1.1F, 1.3F}) {
			for (float tilt = 0.0F; tilt <= 168.0F; tilt += 3.0F) {
				for (float room = 0.3F; room <= 2.6F * size; room += 0.02F) {
					float lies = CrossedMotion.lying(tilt, room, size);
					float out = 1.3F * size * (float) Math.sin(Math.toRadians(lies));
					assertTrue(out <= room + 0.001F, "reaches " + out + " with " + room + " free");
					// As fast as they swim and as fast as they turn up or down, in one tick.
					float closer = CrossedMotion.lying(tilt, room - 0.18F * size, size);
					assertTrue(room < 0.5F || Math.abs(closer - lies) < 20.0F, "turns " + (closer - lies) + " in a tick, " + room + " free");
					assertTrue(Math.abs(CrossedMotion.lying(tilt + 8.0F, room, size) - lies) <= 8.01F, "flips at " + tilt);
				}
				assertTrue(tilt == CrossedMotion.lying(tilt, 2.6F * size, size), "in the open nothing changes");
			}
		}
	}

	private int rounds(long body, float speed) {
		CrossedMotion.State state = new CrossedMotion.State(body);
		float age = walk(state, 0.0F, speed, 20.0F);
		Vector3f last = null;
		boolean ahead = false;
		int rounds = 0;
		double over = 0.0D, below = 0.0D;
		for (int frame = 0; frame < 560; frame++) {
			CrossedMotion.Input in = swimmer(age += 0.25F, speed * 0.25F);
			in.swim = Math.min(1.0F, frame / 28.0F);
			state.advance(in);
			this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
			if (frame < 160) { continue; }
			// He lies level: what is behind the back is up, and the head is in front.
			Vector3f hand = hand(this.root, "right");
			ModelPart arm = this.root.getChild("right_arm");
			if (last != null) {
				assertTrue(hand.distance(last) < 6.0F, "the hand jumps " + hand.distance(last) + " px in a quarter of a tick");
				float forward = last.y - hand.y;
				if (forward > 0.0F) { over = Math.max(over, hand.z); } else { below = Math.min(below, hand.z); }
				float stretched = hand.distance(new Vector3f(arm.pivotX, arm.pivotY, arm.pivotZ));
				assertTrue(hand.z < 5.0F || stretched < 9.5F, "a straight arm over the back, " + stretched + " px, body " + body);
			}
			if (hand.y < -5.0F && !ahead) { ahead = true; rounds++; }
			if (hand.y > 6.0F) { ahead = false; }
			last = hand;
		}
		assertTrue(over > 0.5D, "comes forward below the water, at most " + over + ", body " + body);
		assertTrue(below < -7.0D, "pulls only " + below + " deep, body " + body);
		return rounds;
	}

	@Test
	void everyStateStaysFiniteAndNothingSnaps() {
		for (long body = 0; body < 40; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body);
			float[] last = null;
			float age = 0.0F;
			for (int frame = 0; frame < 1600; frame++) {
				CrossedMotion.Input in = ground(age += 0.25F);
				int part = frame / 160;
				in.front = part % 3 == 1 ? 0.06F : 0.0F;
				in.attacking = part >= 2;
				in.windingUp = part == 4 && frame % 80 > 55;
				in.swinging = part == 4 && frame % 80 < 24;
				in.swingTicks = frame % 80 / 4;
				in.hurt = part == 5 ? Math.max(0, 10 - frame % 60 / 4) : 0;
				in.fromFront = 1.0F;
				in.ground = part != 6;
				in.height = part == 6 ? -0.1F : 0.0F;
				in.water = part == 7;
				in.swim = part == 8 ? Math.min(1.0F, (frame - 1280) / 28.0F) : part == 9 ? Math.max(0.0F, 1.0F - (frame - 1440) / 28.0F) : 0.0F;
				in.riding = part == 9;
				in.armed = body % 2 == 0;
				state.advance(in);
				for (int i = 0; i < CrossedMotion.SIZE; i++) {
					assertTrue(Float.isFinite(state.now[i]));
					// A quarter of a tick. Blows are meant to be fast, so the limit is wide.
					if (last != null) { assertTrue(Math.abs(state.now[i] - last[i]) < (i < CrossedMotion.LEAN || i >= CrossedMotion.RIGHT_FOOT ? 3.2F : 1.1F),
							"value " + i + " jumps from " + last[i] + " to " + state.now[i] + " in part " + part + " frame " + frame); }
				}
				last = state.now.clone();
				this.rig.apply(state.now, 20.0F, 5.0F, state.standing);
				assertTrue(Float.isFinite(this.root.getChild("right_arm").pitch) && Float.isFinite(this.root.getChild("left_leg").pitch));
			}
		}
	}

	/** The hand is out in front within two ticks of the damage, whether or not the blow was seen coming. */
	@Test
	void blowsReachOutWhenTheDamageLands() {
		for (long body = 0; body < 30; body++) {
			for (boolean seen : new boolean[] {true, false}) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				float age = 0.0F;
				for (int tick = 0; tick < 20; tick++) {
					CrossedMotion.Input in = ground(age += 1.0F);
					in.attacking = true;
					in.windingUp = seen && tick > 13;
					state.advance(in);
				}
				for (int tick = 0; tick < 2; tick++) {
					CrossedMotion.Input in = ground(age += tick == 0 ? 0.01F : CrossedMotion.CONTACT);
					in.attacking = in.swinging = true;
					in.swingTicks = tick;
					state.advance(in);
				}
				this.rig.apply(state.now, 0.0F, 0.0F, true);
				float reach = Math.min(hand(this.root, "right").z, hand(this.root, "left").z);
				assertTrue(reach < -9.0F, "hand only " + reach + " px ahead, body " + body);
			}
		}
	}

	@Test
	void aCrowdDoesNotMoveAsOne() {
		Set<String> poses = new HashSet<>();
		for (long body = 0; body < 100; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body);
			walk(state, 0.0F, 0.12F, 40.0F);
			StringBuilder pose = new StringBuilder();
			// About three degrees, or a twentieth of a stride.
			for (float value : new float[] {state.phase, state.now[CrossedMotion.LEAN], state.now[CrossedMotion.TILT],
					state.now[CrossedMotion.RIGHT_ARM], state.now[CrossedMotion.LEFT_ARM]}) { pose.append(Math.round(value * 20.0F)).append(' '); }
			poses.add(pose.toString());
		}
		assertTrue(poses.size() > 90, "only " + poses.size() + " different poses");
	}

	@Test
	void theDeadEndUpFlatOnTheGround() {
		for (long body = 0; body < 60; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body);
			walk(state, 0.0F, body % 2 == 0 ? 0.25F : 0.0F, 30.0F);
			for (int tick = 0; tick <= 20; tick++) {
				CrossedMotion.Input in = ground(31.0F + tick);
				in.death = tick;
				state.advance(in);
			}
			double tipped = Math.hypot(state.now[CrossedMotion.TIP_X], state.now[CrossedMotion.TIP_Z]);
			assertEquals(Math.PI / 2.0D, tipped, 0.12D);
		}
	}

	/** Five hundred bodies must cost far less than a frame. */
	@Test
	void aHordeIsCheap() {
		CrossedMotion.State[] horde = new CrossedMotion.State[500];
		for (int i = 0; i < horde.length; i++) { horde[i] = new CrossedMotion.State(i); }
		long best = Long.MAX_VALUE;
		for (int frame = 1; frame < 200; frame++) {
			long begun = System.nanoTime();
			for (CrossedMotion.State state : horde) {
				CrossedMotion.Input in = ground(frame * 0.5F);
				in.front = 0.1F;
				in.attacking = true;
				state.advance(in);
				this.rig.apply(state.now, 0.0F, 0.0F, true);
			}
			best = Math.min(best, System.nanoTime() - begun);
		}
		System.out.println("500 bodies: " + best / 1000L + " microseconds a frame");
		assertTrue(best < 8_000_000L, best + " ns");
	}

	private static float walk(CrossedMotion.State state, float age, float speed, float ticks) {
		for (float end = age + ticks; age < end; age += 0.25F) {
			CrossedMotion.Input in = ground(age);
			in.front = speed * 0.25F;
			state.advance(in);
		}
		return age - 0.25F;
	}

	private static CrossedMotion.Input ground(float age) {
		CrossedMotion.Input in = new CrossedMotion.Input();
		in.age = age;
		in.ground = true;
		return in;
	}

	private static float sole(ModelPart root, String side) {
		MatrixStack matrices = new MatrixStack();
		root.getChild(side + "_leg").rotate(matrices);
		root.getChild(side + "_leg").getChild(side + "_shin").rotate(matrices);
		root.getChild(side + "_leg").getChild(side + "_shin").getChild(side + "_foot").rotate(matrices);
		float low = 0.0F;
		for (float z : new float[] {-4.0F, 2.0F}) {
			low = Math.max(low, matrices.peek().getPositionMatrix().transformPosition(new Vector3f(0.0F, 2.0F, z).div(16.0F)).y * 16.0F);
		}
		return low;
	}

	private static Vector3f hand(ModelPart root, String side) {
		MatrixStack matrices = new MatrixStack();
		root.getChild(side + "_arm").rotate(matrices);
		root.getChild(side + "_arm").getChild(side + "_forearm").rotate(matrices);
		return matrices.peek().getPositionMatrix().transformPosition(new Vector3f(0.0F, 6.0F, 0.0F).div(16.0F)).mul(16.0F);
	}
}
