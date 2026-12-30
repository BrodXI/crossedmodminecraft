package com.branrod.crossednomad.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.DoubleUnaryOperator;

import org.junit.jupiter.api.Test;

import net.minecraft.client.model.ModelPart;

/** Hills, stairs and broken ground: the boots find it, and the body goes evenly over it. */
class CrossedTerrainMotionTest {
	private static final int[] HILL = {0, 0, 0, 1, 1, 1, 2, 2, 3, 4, 4, 4, 5, 6, 6, 6, 5, 5, 4, 3, 3, 2, 1, 1, 0, 0, 0, 0};
	private static final int FRAMES = 6;

	private final ModelPart root = CrossedPeople.ALL.getFirst().model().createModel();
	private final CrossedMotion.Rig rig = new CrossedMotion.Rig(this.root);

	/** What the game does with a body: it hops up every block, is held at the edge meanwhile, and drops off the other side. */
	private static final class Walk {
		final DoubleUnaryOperator land;
		final double speed;
		double x, y, up;
		boolean ground = true;
		double lastX, lastY;
		float age;

		Walk(DoubleUnaryOperator land, double speed) {
			this.land = land;
			this.speed = speed;
		}

		private double under(double x) { return Math.max(this.land.applyAsDouble(x - 0.3D), this.land.applyAsDouble(x + 0.3D)); }

		void tick() {
			this.lastX = this.x;
			this.lastY = this.y;
			if (this.ground && under(this.x + 1.5D * this.speed) > this.y + 0.6D) {
				this.up = 0.42D;
				this.ground = false;
			}
			double wanted = this.y + this.up;
			if (under(this.x + this.speed) <= Math.max(wanted, this.y) + (this.ground ? 0.6D : 1.0E-6D)) { this.x += this.speed; }
			double floor = under(this.x);
			if (wanted <= floor || this.ground && floor > this.y - 1.0E-6D) {
				this.y = floor;
				this.up = 0.0D;
				this.ground = true;
			} else {
				this.y = wanted;
				this.ground = false;
				this.up = (this.up - 0.08D) * 0.98D;
			}
		}

		/** One picture of the tick that has passed. */
		CrossedMotion.Input picture(int frame, boolean sees) {
			double now = (frame + 1.0D) / FRAMES;
			double px = this.lastX + (this.x - this.lastX) * now, py = this.lastY + (this.y - this.lastY) * now;
			CrossedMotion.Input in = new CrossedMotion.Input();
			in.age = this.age += 1.0F / FRAMES;
			in.front = (this.x - this.lastX) / FRAMES;
			in.height = (this.y - this.lastY) / FRAMES;
			in.ground = this.ground;
			in.attacking = this.speed > 0.2D;
			if (sees) { in.soil = (right, front) -> seen(px, py, front); }
			return in;
		}

		/** As far as the rays of the game go: from 1.42 blocks above the feet to 2.48 below. */
		float seen(double x, double y, float front) {
			double high = (this.land.applyAsDouble(x + front / 16.0D) - y) * 16.0D;
			return high > 22.7D ? CrossedMotion.Soil.WALL : high < -39.6D ? CrossedMotion.Soil.NOTHING : (float) high;
		}

		double x(int frame) { return this.lastX + (this.x - this.lastX) * (frame + 1.0D) / FRAMES; }
		double y(int frame) { return this.lastY + (this.y - this.lastY) * (frame + 1.0D) / FRAMES; }
	}

	private static double hill(double x) {
		int at = (int) Math.floor(x);
		return at < 0 ? 0.0D : HILL[Math.min(at, HILL.length - 1)];
	}

	/** Half a block at every half block, up and down again. */
	private static double stairs(double x) { return Math.max(0.0D, 0.5D * Math.min(Math.floor(2.0D * (x - 3.0D)) + 1.0D, 10.0D - Math.floor(2.0D * (x - 9.0D)))) * (x > 3.0D ? 1.0D : 0.0D); }

	private record Seen(double floating, double inside, double bounce) { }

	/** How often a standing boot hangs in the air or any boot is in the ground, and how far the hips go down on the way up. */
	private Seen watch(DoubleUnaryOperator land, double speed, long body, boolean sees) {
		CrossedMotion.State state = new CrossedMotion.State(body);
		Walk walk = new Walk(land, speed);
		int boots = 0, floating = 0, inside = 0;
		double most = -99.0D, bounce = 0.0D;
		for (int tick = 0; tick < 300 && walk.x < 27.0D; tick++) {
			walk.tick();
			for (int frame = 0; frame < FRAMES; frame++) {
				state.advance(walk.picture(frame, sees));
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
				for (float value : state.now) { assertTrue(Float.isFinite(value), "body " + body); }
				for (int foot = 0; foot < 2; foot++) {
					int at = foot == 0 ? CrossedMotion.RIGHT_FOOT : CrossedMotion.LEFT_FOOT;
					double sole = walk.y(frame) * 16.0D + state.now[CrossedMotion.RAISE] + state.now[at + 1];
					double ground = -99.0D;
					for (double part : new double[] {-1.5D, 1.0D, 3.5D}) { ground = Math.max(ground, 16.0D * land.applyAsDouble(walk.x(frame) + (state.now[at + 2] + part) / 16.0D)); }
					boots++;
					if (state.planted(foot) && sole > ground + 2.5D) { floating++; }
					if (sole < ground - 2.0D) { inside++; }
				}
				if (walk.x < 11.0D) {
					double hips = walk.y(frame) * 16.0D + state.now[CrossedMotion.RAISE] - state.now[CrossedMotion.DROP];
					most = Math.max(most, hips);
					bounce = Math.max(bounce, most - hips);
				}
			}
		}
		assertTrue(walk.x >= 27.0D, "never got there");
		return new Seen((double) floating / boots, (double) inside / boots, bounce);
	}

	@Test
	void bootsStandOnTheHillAndNotAboveOrInIt() {
		for (double speed : new double[] {0.11D, 0.24D}) {
			double floating = 0.0D, inside = 0.0D, blindFloating = 0.0D, blindInside = 0.0D;
			for (long body = 0; body < 40; body++) {
				Seen seen = watch(CrossedTerrainMotionTest::hill, speed, body, true);
				Seen blind = watch(CrossedTerrainMotionTest::hill, speed, body, false);
				floating += seen.floating / 40.0D;
				inside += seen.inside / 40.0D;
				blindFloating += blind.floating / 40.0D;
				blindInside += blind.inside / 40.0D;
				assertTrue(seen.bounce < 8.0D, "bobs " + seen.bounce + " px going up at " + speed + ", body " + body);
			}
			assertTrue(floating < 0.01D, "standing in the air " + floating + " at " + speed);
			assertTrue(inside < 0.02D, "in the ground " + inside + " at " + speed);
			// The measure itself: whoever does not look at the ground fails it.
			assertTrue(blindFloating > 0.05D && blindInside > inside, blindFloating + " " + blindInside);
		}
	}

	@Test
	void stairsAreClimbedStepByStep() {
		for (long body = 0; body < 40; body++) {
			Seen seen = watch(CrossedTerrainMotionTest::stairs, 0.11D, body, true);
			assertTrue(seen.floating < 0.03D, "standing in the air " + seen.floating + ", body " + body);
			assertTrue(seen.inside < 0.05D, "in the ground " + seen.inside + ", body " + body);
		}
	}

	/** One leg pushes and stays behind, long, while the other boot goes up and is set down on top: nobody gets there with both legs tucked up. */
	@Test
	void aBlockIsTakenWithAPushAndAKnee() {
		for (double speed : new double[] {0.11D, 0.24D}) {
			int strides = 0;
			for (long body = 0; body < 60; body++) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				Walk walk = new Walk(x -> x < 6.0D ? 0.0D : 1.0D, speed);
				walk.x = 0.01D * body;
				boolean onTop = false;
				for (int tick = 0; tick < 90 && !onTop; tick++) {
					walk.tick();
					for (int frame = 0; frame < FRAMES && !onTop; frame++) {
						state.advance(walk.picture(frame, true));
						double feet = walk.y(frame) * 16.0D + state.now[CrossedMotion.RAISE], hips = feet + 12.0D - state.now[CrossedMotion.DROP];
						for (int foot = 0; foot < 2 && !onTop; foot++) {
							int at = foot == 0 ? CrossedMotion.RIGHT_FOOT : CrossedMotion.LEFT_FOOT, other = CrossedMotion.RIGHT_FOOT + CrossedMotion.LEFT_FOOT - at;
							if (!state.planted(foot) || Math.abs(feet + state.now[at + 1] - 16.0D) > 1.0D) { continue; }
							onTop = true;
							double behind = state.now[at + 2] - state.now[other + 2], length = Math.hypot(hips - feet - state.now[other + 1], state.now[other + 2]);
							if (state.now[at + 2] > 0.0F && behind > 7.0D && length > 9.0D) { strides++; }
						}
					}
				}
				assertTrue(onTop, "never set a boot on top, body " + body + " at " + speed);
			}
			assertTrue(strides >= 57, "got up in one long stride only " + strides + " of 60 times at " + speed);
		}
	}

	/** Off a block one leg reaches down in front and the other trails: nobody sits down at the edge or lands on two boots side by side. */
	@Test
	void aBlockIsLeftWithOneLongStepDown() {
		for (double speed : new double[] {0.11D, 0.24D}) {
			int strides = 0;
			for (long body = 0; body < 60; body++) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				Walk walk = new Walk(x -> x < 6.0D ? 1.0D : 0.0D, speed);
				walk.x = 0.01D * body;
				walk.y = 1.0D;
				boolean landed = false;
				double lowest = 99.0D;
				for (int tick = 0; tick < 90 && !landed; tick++) {
					walk.tick();
					for (int frame = 0; frame < FRAMES && !landed; frame++) {
						state.advance(walk.picture(frame, true));
						double feet = walk.y(frame) * 16.0D + state.now[CrossedMotion.RAISE], hips = feet + 12.0D - state.now[CrossedMotion.DROP];
						if (tick > 8 && walk.x(frame) < 6.0D) { lowest = Math.min(lowest, hips - 16.0D); }
						for (int foot = 0; foot < 2 && !landed; foot++) {
							int at = foot == 0 ? CrossedMotion.RIGHT_FOOT : CrossedMotion.LEFT_FOOT, other = CrossedMotion.RIGHT_FOOT + CrossedMotion.LEFT_FOOT - at;
							if (!state.planted(foot) || Math.abs(feet + state.now[at + 1]) > 1.0D) { continue; }
							landed = true;
							if (state.now[at + 2] > 1.0F && state.now[at + 2] - state.now[other + 2] > 7.0D) { strides++; }
						}
					}
				}
				assertTrue(landed, "never got down, body " + body + " at " + speed);
				assertTrue(lowest > 7.5D, "sits down before the edge, hips " + lowest + " px above it, body " + body + " at " + speed);
			}
			assertTrue(strides >= 57, "got down in one long step only " + strides + " of 60 times at " + speed);
		}
	}

	/** Over a whole hill: the longest time without a boot on the ground, how far a boot slides while it stands, and how fast the hips ever go up or down. */
	private static double[] stepsOver(double speed, long body) {
		CrossedMotion.State state = new CrossedMotion.State(body);
		Walk walk = new Walk(CrossedTerrainMotionTest::hill, speed);
		double air = 0.0D, longest = 0.0D, slide = 0.0D, fastest = 0.0D, last = Double.NaN;
		double[] stood = {Double.NaN, Double.NaN};
		for (int tick = 0; tick < 300 && walk.x < 27.0D; tick++) {
			walk.tick();
			for (int frame = 0; frame < FRAMES; frame++) {
				state.advance(walk.picture(frame, true));
				double feet = walk.y(frame) * 16.0D + state.now[CrossedMotion.RAISE], hips = feet + 12.0D - state.now[CrossedMotion.DROP];
				boolean stands = false;
				for (int foot = 0; foot < 2; foot++) {
					int at = foot == 0 ? CrossedMotion.RIGHT_FOOT : CrossedMotion.LEFT_FOOT;
					double x = walk.x(frame) * 16.0D + state.now[at + 2];
					double ground = 16.0D * Math.max(walk.land.applyAsDouble((x - 1.5D) / 16.0D), walk.land.applyAsDouble((x + 3.5D) / 16.0D));
					stands |= feet + state.now[at + 1] < ground + 1.5D;
					if (!state.planted(foot)) { stood[foot] = Double.NaN; continue; }
					if (Double.isNaN(stood[foot])) { stood[foot] = x; }
					if (tick > 10) { slide = Math.max(slide, Math.abs(x - stood[foot])); }
				}
				air = stands ? 0.0D : air + 1.0D / FRAMES;
				if (tick > 10) {
					longest = Math.max(longest, air);
					fastest = Math.max(fastest, Math.abs(hips - last) * FRAMES);
				}
				last = hips;
			}
		}
		return new double[] {longest, slide, fastest};
	}

	/** The game drops a body off a ledge late and in one go, and throws it up a block at once. The legs neither wait for that nor follow it. */
	@Test
	void nobodyFloatsSlidesOrJerksOverAHill() {
		for (double speed : new double[] {0.11D, 0.24D}) {
			for (long body = 0; body < 40; body++) {
				double[] seen = stepsOver(speed, body);
				String who = ", body " + body + " at " + speed;
				assertTrue(seen[0] < 5.0D, "off the ground for " + seen[0] + " ticks" + who);
				assertTrue(seen[1] < 0.5D, "a standing boot slides " + seen[1] + " px" + who);
				assertTrue(seen[2] < 10.0D, "hips move " + seen[2] + " px in a tick" + who);
			}
		}
	}

	/** A game that stutters, or a body that nobody looked at for a while: the body is still drawn with its feet near the ground. */
	@Test
	void missingPicturesLiftNobodyOffTheGround() {
		for (int gap : new int[] {FRAMES, 2 * FRAMES, 3 * FRAMES + 1, 5 * FRAMES, 11 * FRAMES}) {
			for (long body = 0; body < 40; body++) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				Walk walk = new Walk(CrossedTerrainMotionTest::hill, 0.24D);
				double front = 0.0D, height = 0.0D;
				int picture = 0;
				for (int tick = 0; tick < 200 && walk.x < 27.0D; tick++) {
					walk.tick();
					for (int frame = 0; frame < FRAMES; frame++) {
						CrossedMotion.Input in = walk.picture(frame, true);
						front += in.front;
						height += in.height;
						if ((picture++ + body) % gap != 0) { continue; }
						in.front = front;
						in.height = height;
						front = height = 0.0D;
						state.advance(in);
						double x = walk.x(frame), y = walk.y(frame) * 16.0D, hips = y + 12.0D + state.now[CrossedMotion.RAISE] - state.now[CrossedMotion.DROP];
						double ground = 16.0D * Math.max(walk.land.applyAsDouble(x), Math.max(walk.land.applyAsDouble(x - 0.6D), walk.land.applyAsDouble(x + 0.6D)));
						assertTrue(hips < Math.max(ground, y) + 19.0D, "hips " + (hips - ground) + " px above the ground at x " + x + ", body " + body + ", a picture every " + gap + " frames");
					}
				}
			}
		}
	}

	/** The knee that carries them gives before the edge, whatever foot they come with. */
	@Test
	void theKneeGivesBeforeALedge() {
		for (double speed : new double[] {0.11D, 0.24D}) {
			for (long body = 0; body < 40; body++) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				Walk walk = new Walk(x -> x < 6.0D ? 1.0D : 0.0D, speed);
				walk.x = 0.01D * body;
				walk.y = 1.0D;
				double low = 99.0D;
				for (int tick = 0; tick < 90 && walk.x < 5.95D; tick++) {
					walk.tick();
					for (int frame = 0; frame < FRAMES; frame++) {
						state.advance(walk.picture(frame, true));
						if (walk.x(frame) > 5.7D && walk.x(frame) < 5.95D) { low = Math.min(low, 12.0D + state.now[CrossedMotion.RAISE] - state.now[CrossedMotion.DROP]); }
					}
				}
				assertTrue(low > 7.5D && low < 9.7D, "hips " + low + " px above the ledge, body " + body + " at " + speed);
			}
		}
	}

	/** On level ground nothing at all may change. */
	@Test
	void levelGroundLooksAsBefore() {
		for (long body = 0; body < 20; body++) {
			for (double speed : new double[] {0.0D, 0.11D, 0.24D}) {
				CrossedMotion.State one = new CrossedMotion.State(body), other = new CrossedMotion.State(body);
				Walk walk = new Walk(x -> 0.0D, speed), same = new Walk(x -> 0.0D, speed);
				for (int tick = 0; tick < 120; tick++) {
					walk.tick();
					same.tick();
					for (int frame = 0; frame < FRAMES; frame++) {
						one.advance(walk.picture(frame, true));
						other.advance(same.picture(frame, false));
						for (int i = 0; i < CrossedMotion.SIZE; i++) { assertEquals(other.now[i], one.now[i], 1.0E-4F, "value " + i + ", body " + body + " speed " + speed); }
					}
				}
			}
		}
	}

	/** A leap over a gap and a long fall stay a leap and a fall. */
	@Test
	void jumpsAndFallsAreNoSteps() {
		for (long body = 0; body < 20; body++) {
			for (boolean leaps : new boolean[] {true, false}) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				Walk walk = new Walk(x -> x < 5.0D ? 0.0D : x < 7.0D && leaps ? -6.0D : leaps ? 0.0D : -6.0D, 0.24D);
				float air = 0.0F;
				boolean went = false;
				for (int tick = 0; tick < 45; tick++) {
					if (leaps && !went && walk.x > 4.7D) {
						went = true;
						walk.up = 0.42D;
						walk.ground = false;
					}
					walk.tick();
					for (int frame = 0; frame < FRAMES; frame++) {
						state.advance(walk.picture(frame, true));
						if (state.air > 0.9F) { assertEquals(0.0F, state.heave, 2.0F, "drawn beside its place in the air"); }
						air = Math.max(air, state.air);
					}
				}
				assertTrue(air > 0.9F, "leaps " + leaps + " looked like a step, body " + body);
				assertEquals(0.0F, state.heave, 0.6F);
			}
		}
	}

	/** A wall that they vault is not climbed like a step. */
	@Test
	void vaultsStayVaults() {
		for (long body = 0; body < 20; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body);
			Walk walk = new Walk(x -> x >= 8.0D && x < 8.4D ? 1.0D : 0.0D, 0.25D);
			boolean told = false;
			float vault = 0.0F;
			for (int tick = 0; tick < 60; tick++) {
				if (!told && walk.x > 6.7D) {
					walk.up = 0.42D;
					walk.ground = false;
				}
				walk.tick();
				for (int frame = 0; frame < FRAMES; frame++) {
					CrossedMotion.Input in = walk.picture(frame, true);
					if (!told && !walk.ground) {
						told = true;
						in.barFront = (float) (8.0D - walk.x(frame));
						in.barBack = (float) (8.4D - walk.x(frame));
						in.barUp = (float) (1.0D - walk.y(frame));
					}
					state.advance(in);
					vault = Math.max(vault, state.vault);
					if (state.vault > 0.3F) { assertFalse(state.hopping); }
				}
			}
			assertTrue(vault > 0.8F, "vaulted only " + vault + ", body " + body);
		}
	}

	/** Half on a slab they stand with one knee bent, and both boots on something. */
	@Test
	void bothBootsStandOnUnevenGround() {
		for (long body = 0; body < 40; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body);
			for (int frame = 0; frame < 400; frame++) {
				CrossedMotion.Input in = new CrossedMotion.Input();
				in.age = frame * 0.25F;
				in.ground = true;
				// The slab is on its right.
				in.soil = (right, front) -> right > 0.0F ? 0.0F : -5.0F;
				state.advance(in);
			}
			for (int foot = 0; foot < 2; foot++) {
				if (state.planted(foot)) { assertEquals(foot == 0 ? 0.0F : -5.0F, state.footUp[foot], 0.1F, "body " + body + " boot " + foot); }
			}
		}
	}
}
