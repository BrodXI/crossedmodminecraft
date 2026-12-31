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

	/** Rowed as the game turns the oars, 16 ticks a stroke: the hands stay on the grips, and nothing of them moves faster than the oars. */
	@Test
	void handsStayOnTheOars() {
		for (boolean raft : new boolean[] {false, true}) {
			for (long body = 0; body < 20; body++) {
				CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
				float age = walk(state, 0.0F, 0.2F, 30.0F);
				float[] phase = new float[2];
				int turns = 0;
				float lastLean = 0.0F, lastWay = 0.0F, least = 9.0F, most = -9.0F;
				for (int frame = 0; frame < 1600; frame++) {
					// Both, both at rest, only the right one as in a turn, both again. An oar at rest jumps back to its first place.
					int part = frame / 400;
					CrossedMotion.Input in = ground(age += 0.25F);
					in.riding = true;
					in.front = 0.1F;
					in.oars = new Vector3f[2];
					for (int hand = 0; hand < 2; hand++) {
						phase[hand] = part == 1 || part == 2 && hand == 1 ? 0.0F : phase[hand] + (float) Math.PI / 32.0F;
						in.oars[hand] = CrossedMotion.grip(phase[hand], hand, raft).add(0.0F, 6.6F, -3.2F);
						in.pushed[hand] = (in.oars[hand].z + 0.2F) / 2.8F;
						// Getting in, the game draws them far from their boat for a moment.
						if (frame < 4) { in.oars[hand].add(300.0F, 0.0F, 0.0F); }
					}
					state.advance(in);
					this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
					if (frame % 400 < 60) { continue; }
					for (int hand = 0; hand < 2; hand++) {
						Vector3f palm = hand(this.root, hand == 0 ? "right" : "left");
						Vector3f at = new Vector3f(-palm.x, state.now[CrossedMotion.RAISE] + 24.0F - palm.y, -palm.z);
						assertTrue(at.distance(in.oars[hand]) < 0.6F, "a hand is " + at.distance(in.oars[hand]) + " px off its oar, body " + body + " frame " + frame);
					}
					float lean = state.now[CrossedMotion.LEAN];
					if (part == 0) {
						if (lastWay * (lean - lastLean) < 0.0F) { turns++; }
						least = Math.min(least, lean);
						most = Math.max(most, lean);
					}
					lastWay = lean - lastLean;
					lastLean = lean;
				}
				// 85 ticks are 5.3 strokes, each once forward and once back.
				assertTrue(turns >= 10 && turns <= 12, "the back goes to and fro " + turns + " times");
				assertTrue(most - least > 0.2F, "the back takes no part: " + (most - least));
			}
		}
	}

	/** The game puts the two benches 12.8 px apart. Whatever the rower does, the one behind keeps clear of their back and head. */
	@Test
	void theOneBehindKeepsClearOfTheRower() {
		for (long body = 0; body < 20; body++) {
			CrossedMotion.State rower = new CrossedMotion.State(body), behind = new CrossedMotion.State(body + 100L);
			for (int frame = 0; frame < 1200; frame++) {
				CrossedMotion.Input in = ground(frame * 0.25F);
				in.riding = in.afloat = true;
				in.oars = new Vector3f[2];
				for (int hand = 0; hand < 2; hand++) {
					in.oars[hand] = CrossedMotion.grip(frame * (float) Math.PI / 32.0F, hand, false).add(0.0F, 6.6F, -3.2F);
					in.pushed[hand] = (in.oars[hand].z + 0.2F) / 2.8F;
				}
				rower.advance(in);
				this.rig.apply(rower.now, 0.0F, 0.0F, rower.standing);
				float back = 3.2F - Math.max(at(this.root.getChild("body"), 0.0F, 0.0F, 2.0F).z, at(this.root.getChild("body"), 0.0F, 12.0F, 2.0F).z);
				float nape = 3.2F - at(this.root.getChild("head"), 0.0F, -4.0F, 4.0F).z;
				in = ground(frame * 0.25F);
				in.riding = in.afloat = true;
				behind.advance(in);
				this.rig.apply(behind.now, 0.0F, 0.0F, behind.standing);
				float face = -9.6F - at(this.root.getChild("head"), 0.0F, -4.0F, -4.0F).z;
				assertTrue(nape - face > 3.0F, "heads " + (nape - face) + " px apart, body " + body + " frame " + frame);
				for (String side : new String[] {"right", "left"}) {
					float hand = -9.6F - hand(this.root, side).z, toes = -9.6F - boot(this.root, side).z + 4.0F;
					assertTrue(back - hand > 1.0F, "a hand " + (back - hand) + " px from the back in front, body " + body + " frame " + frame);
					assertTrue(back - toes > 0.0F, "a boot " + (back - toes) + " px from the back in front, body " + body + " frame " + frame);
				}
			}
		}
	}

	private static Vector3f at(ModelPart part, float x, float y, float z) {
		MatrixStack matrices = new MatrixStack();
		part.rotate(matrices);
		return matrices.peek().getPositionMatrix().transformPosition(new Vector3f(x, y, z).div(16.0F)).mul(16.0F);
	}

	/** The boat covers the ground, not they: at full speed they sit as they do in one that lies still. Once they ran sitting down. */
	@Test
	void nobodyRunsInABoat() {
		for (long body = 0; body < 20; body++) {
			CrossedMotion.State fast = new CrossedMotion.State(body), still = new CrossedMotion.State(body);
			for (int frame = 0; frame < 400; frame++) {
				for (CrossedMotion.State state : new CrossedMotion.State[] {fast, still}) {
					CrossedMotion.Input in = ground(frame * 0.25F);
					in.riding = true;
					in.front = state == fast ? 0.1F : 0.0F;
					in.turned = state == fast ? 1.0F : 0.0F;
					state.advance(in);
				}
				for (int i = 0; i < CrossedMotion.SIZE; i++) { assertEquals(still.now[i], fast.now[i], 1.0E-4F, "value " + i + " frame " + frame); }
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

	/** In the real game a swimmer's head was inside whoever it struck: it comes as close as on land, but lies there at full length. */
	@Test
	void swimmersStrikeWithoutTheirHeadInsideTheVictim() {
		for (long body = 0; body < 40; body++) {
			for (float size : new float[] {1.0F, 1.2F}) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				float age = 0.0F, victim = 0.6F * 16.0F / size;
				for (int tick = 0; tick < 42; tick++) {
					CrossedMotion.Input in = swimmer(age += tick < 40 ? 1.0F : tick == 40 ? 0.01F : CrossedMotion.CONTACT, 0.0F);
					in.attacking = true;
					in.size = size;
					in.brute = size > 1.0F;
					in.tilt = 78.0F;
					in.victim = 0.6F;
					in.windingUp = tick > 33 && tick < 40;
					in.swinging = tick >= 40;
					in.swingTicks = Math.max(0, tick - 40);
					state.advance(in);
				}
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
				MatrixStack matrices = new MatrixStack();
				this.root.getChild("head").rotate(matrices);
				float face = world(matrices.peek().getPositionMatrix().transformPosition(new Vector3f(0.0F, -4.0F, -4.0F).div(16.0F)).mul(16.0F), state, 16.0F / size, 0.0D, 0.0D, size).z;
				assertTrue(face < victim + 2.0F, "the face is " + (face - victim) + " px inside the victim, body " + body + ", size " + size);
				float hand = Math.max(world(hand(this.root, "right"), state, 16.0F / size, 0.0D, 0.0D, size).z, world(hand(this.root, "left"), state, 16.0F / size, 0.0D, 0.0D, size).z);
				assertTrue(hand > victim - 1.5F, "the blow ends " + (victim - hand) + " px short, body " + body + ", size " + size);
			}
		}
	}

	/** Every bank is climbed as it is: the hands lie on its edge and stay there, nothing reaches through its wall, and nothing snaps. */
	@Test
	void theyClimbOutWhereverTheBankIs() {
		for (long body = 0; body < 12; body++) {
			for (float top : new float[] {0.11F, 0.5F, 1.0F}) {
				for (float speed : new float[] {0.06F, 0.12F, 0.18F}) {
					for (float slope : new float[] {-0.6F, 0.0F, 0.6F}) {
						for (float size : new float[] {1.0F, 1.2F}) { climbOut(body, top, speed, slope, size); }
					}
				}
			}
		}
	}

	/** Water stands at 0 and the edge of the bank at 0 ahead. A rough copy of how the game moves a swimmer there, four frames to a tick. */
	private void climbOut(long body, float top, float speed, float slope, float size) {
		String what = "body " + body + ", bank " + top + ", speed " + speed + ", slope " + slope + ", size " + size;
		CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
		double x = -4.0D, y = -1.25D, rise = 0.0D, wall = -0.3D - 0.3D * Math.abs(slope);
		boolean ground = false;
		float age = 0.0F, lean = 1.0F, unit = 16.0F / size;
		Vector3f[] last = null;
		float[] held = new float[2];
		Vector3f[] spot = new Vector3f[2];
		boolean[] took = new boolean[2];
		float lowest = 0.0F, bent = 0.0F, deepest = 99.0F, hangs = 0.0F;
		int after = 0;
		for (int tick = 0; tick < 200 && after < 30; tick++) {
			double toX = x, toY = y;
			if (ground) {
				toX += 0.15D;
				after++;
			} else if (y < top && x + speed > wall) {
				toX = wall;
				rise = top - y > 1.05D ? Math.min(0.14D, rise + 0.03D) : com.branrod.crossednomad.entity.ai.CrossedSwimMotion.leaveWater(top - y);
				toY += rise;
			} else {
				toX += speed;
				if (y >= top) { rise = (rise - 0.08D) * 0.98D; toY += rise; if (toY <= top) { toY = top; ground = true; } }
			}
			boolean water = toY < -0.05D;
			float leaned = Math.clamp(lean + (toY < -0.95D ? 0.09F : -0.09F), 0.0F, 1.0F);
			for (int part = 1; part <= 4; part++) {
				float u = part / 4.0F;
				double nowX = x + (toX - x) * u, nowY = y + (toY - y) * u;
				CrossedMotion.Input in = new CrossedMotion.Input();
				in.age = age += 0.25F;
				in.size = size;
				in.front = (toX - x) / 4.0D;
				in.height = (toY - y) / 4.0D;
				in.ground = ground;
				in.water = water;
				in.attacking = true;
				in.swim = lean + (leaned - lean) * u;
				float room = nowY + 0.975D < top ? (float) Math.min(2.6D, -nowX) : 2.6F;
				float lies = CrossedMotion.lying(78.0F, room, size);
				in.tilt = in.swim * lies;
				in.swim *= Math.min(1.0F, lies / 78.0F);
				if (part == 1 && water && !ground) {
					in.felt = true;
					for (int hand = 0; hand < 2; hand++) {
						float edge = (float) -nowX + (hand == 0 ? 0.3F : -0.3F) * size * slope;
						if (edge > 0.0F && edge < 1.7F * size) { in.edgeFront[hand] = edge; in.edgeUp[hand] = (float) (top - nowY); }
					}
				}
				state.advance(in);
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
				if (y > top && state.out > 0.0F) {
					float right = world(boot(this.root, "right"), state, unit, nowX, nowY, size).y, left = world(boot(this.root, "left"), state, unit, nowX, nowY, size).y;
					hangs = Math.max(hangs, Math.min(right, left) - top * unit);
				}
				if (y > top - 0.6F && state.out > 0.0F) {
					bent = Math.max(bent, state.tilt + (state.now[CrossedMotion.HIP_LEAN] + state.now[CrossedMotion.LEAN]) * 57.3F);
					if (after > 3) { deepest = Math.min(deepest, 12.0F - state.now[CrossedMotion.DROP] + state.now[CrossedMotion.RAISE]); }
				}
				if (state.out <= 0.0F && last == null) { continue; }
				Vector3f[] now = new Vector3f[5];
				for (int i = 0; i < 2; i++) {
					String side = i == 0 ? "right" : "left";
					now[i] = world(hand(this.root, side), state, unit, nowX, nowY, size);
					now[i + 2] = world(boot(this.root, side), state, unit, nowX, nowY, size);
					float grip = state.now[(i == 0 ? CrossedMotion.RIGHT_GRIP : CrossedMotion.LEFT_GRIP) + 3];
					if (grip >= 1.0F && held[i] >= 1.0F) {
						assertTrue(now[i].distance(spot[i]) < 1.0F, "a hand that holds on slides " + now[i].distance(spot[i]) + " px, " + what);
					} else {
						spot[i] = now[i];
					}
					if (grip > 0.94F) {
						if (!took[i]) {
							took[i] = true;
							float over = now[i].y - top * unit;
							assertTrue(over > -0.8F && over < 2.5F, "the first hold is " + over + " px over the bank, " + what);
							float past = now[i].z - now[i].x * slope;
							assertTrue(past > -1.0F && past < 9.0F, "the first hold is " + past + " px past the edge, " + what);
						}
					}
					held[i] = grip;
				}
				ModelPart torso = this.root.getChild("body");
				MatrixStack matrices = new MatrixStack();
				torso.rotate(matrices);
				now[4] = world(matrices.peek().getPositionMatrix().transformPosition(new Vector3f(0.0F, 0.0F, -2.0F).div(16.0F)).mul(16.0F), state, unit, nowX, nowY, size);
				for (int i = 0; i < 5; i++) {
					// The front of the chest and the boots stay out of the bank.
					if (i > 1 && slope == 0.0F && now[i].y < top * unit - 1.5F) { lowest = Math.max(lowest, now[i].z); }
					if (last != null) { assertTrue(now[i].distance(last[i]) < 6.0F, "point " + i + " jumps " + now[i].distance(last[i]) + " px in a quarter of a tick, " + what); }
				}
				last = now;
			}
			x = toX;
			y = toY;
			lean = leaned;
		}
		assertTrue(after == 30, "never got out, " + what);
		assertTrue(took[0] && took[1], "climbs without both hands, " + what);
		// The user: "they shouldnt be fully crouched down".
		assertTrue(bent < 45.0F, "bends down by " + bent + " degrees on the way up, " + what);
		assertTrue(hangs < 6.0F, "both boots " + hangs + " px above the bank, " + what);
		assertTrue(deepest > 7.0F, "crouches on the bank with the hips " + deepest + " px up, " + what);
		assertTrue(lowest < 2.0F, "reaches " + lowest + " px into the bank, " + what);
		assertTrue(state.out <= 0.0F && state.tilt == 0.0F, "never stands up again, " + what);
	}

	/**
	 * Over a narrow bank and straight into the water behind it, with no other edge in sight: the pose of the climb was still
	 * fading out and had lost its edge. The springs above the hips kept that for good, and only the legs were left.
	 */
	@Test
	void whoeverDropsBackIntoTheWaterKeepsTheUpperBody() {
		for (long body = 0; body < 12; body++) {
			for (int dry = 1; dry <= 16; dry++) {
				CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
				float age = 0.0F;
				double front = 1.6D, up = 1.2D;
				boolean climbed = false;
				for (int frame = 0; frame < 4 * (30 + dry + 30); frame++) {
					int tick = frame / 4;
					CrossedMotion.Input in = swimmer(age += 0.25F, 0.12F * 0.25F);
					in.tilt = 78.0F;
					front -= in.front;
					if (tick < 30) {
						in.height = Math.min(up, 0.02D);
						up -= in.height;
						in.swim = Math.max(0.0F, 1.0F - frame / 80.0F);
						if (frame % 4 == 0) {
							in.felt = true;
							in.edgeFront[0] = in.edgeFront[1] = (float) Math.max(0.3D, front);
							in.edgeUp[0] = in.edgeUp[1] = (float) up;
						}
					} else if (tick < 30 + dry) {
						in.swim = 0.0F;
						in.ground = true;
						in.water = false;
					} else {
						in.swim = 0.0F;
						in.height = -0.02D;
						in.felt = frame % 4 == 0;
					}
					state.advance(in);
					climbed |= state.out > 0.9F;
					whole(state, "body " + body + ", " + dry + " ticks on the bank, tick " + tick);
				}
				assertTrue(climbed, "never took hold of the bank, body " + body);
			}
		}
	}

	/** Whatever took the upper body away, it is back with the next picture, also for whoever has long been walking on dry land. */
	@Test
	void aLostUpperBodyComesBackOnLand() {
		CrossedMotion.State state = new CrossedMotion.State(7919L);
		float age = 0.0F;
		for (int tick = 0; tick < 60; tick++) {
			CrossedMotion.Input in = ground(++age);
			in.front = 0.1D;
			if (tick == 30) { java.util.Arrays.fill(state.flesh, Float.NaN); }
			state.advance(in);
			whole(state, "tick " + tick);
		}
	}

	/** From the beach through water one block deep and out again. The game bobs the body up and down in there; they walk on the bottom all the same. */
	@Test
	void shallowWaterIsWadedThroughOnTheBottom() {
		int hanging = 0, standing = 0, ahead = 0, behind = 0;
		double headMoves = 0.0D, bodyMoves = 0.0D;
		for (long body = 0; body < 24; body++) {
			for (float speed : new float[] {0.08F, 0.13F}) {
				CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
				String what = "body " + body + ", speed " + speed;
				float age = 0.0F;
				double x = -4.0D, y = 0.0D, lastHead = Double.NaN, lastY = 0.0D;
				Vector3f[] last = null;
				for (int tick = 0; tick < 400 && x < 14.0D; tick++) {
					double toX = x + speed, deep = toX > 0.0D && toX < 10.0D ? -1.0D : 0.0D, toY;
					if (deep < 0.0D && toX < 9.7D) { toY = Math.max(-1.0D, y > -0.55D ? y - 0.12D : -0.8D + 0.2D * Math.sin(tick * 0.6D)); }
					else if (deep < 0.0D) { toY = Math.min(0.05D, y + 0.14D); toX = toY < 0.0D ? 9.69D : toX; }
					else { toY = 0.0D; }
					for (int part = 1; part <= 4; part++) {
						double nowX = x + (toX - x) * part / 4.0D, nowY = y + (toY - y) * part / 4.0D;
						CrossedMotion.Input in = ground(age += 0.25F);
						in.front = (toX - x) / 4.0D;
						in.height = (toY - y) / 4.0D;
						in.water = nowX > -0.3D && nowX < 10.3D && nowY < -0.12D;
						in.ground = !in.water && nowY > -0.001D;
						in.depth = in.water ? (float) (-0.11D - nowY) : 0.0F;
						in.soil = (right, front) -> { double at = nowX + front / 16.0D; return (float) (((at > 0.0D && at < 10.0D ? -1.0D : 0.0D) - nowY) * 16.0D); };
						if (part == 1 && in.water && 10.0D - nowX < 1.7D) {
							in.felt = true;
							in.edgeFront[0] = in.edgeFront[1] = (float) (10.0D - nowX);
							in.edgeUp[0] = in.edgeUp[1] = (float) -nowY;
						}
						state.advance(in);
						whole(state, what + ", x " + nowX);
						// Nothing snaps on the way in, through and out.
						Vector3f[] points = {world(hand(this.root, "right"), state, 16.0F, nowX, nowY, 1.0F), world(hand(this.root, "left"), state, 16.0F, nowX, nowY, 1.0F),
								world(boot(this.root, "right"), state, 16.0F, nowX, nowY, 1.0F), world(boot(this.root, "left"), state, 16.0F, nowX, nowY, 1.0F),
								world(new Vector3f(this.root.getChild("head").pivotX, this.root.getChild("head").pivotY, this.root.getChild("head").pivotZ), state, 16.0F, nowX, nowY, 1.0F)};
						for (int i = 0; last != null && i < points.length; i++) {
							// Before a block a boot is lifted as fast as this on dry land too.
							assertTrue(points[i].distance(last[i]) < 7.0F, "point " + i + " jumps " + points[i].distance(last[i]) + " px in a quarter of a tick, " + what + ", x " + nowX + ", tick " + tick);
						}
						last = points;
						if (nowX > 2.5D && nowX < 8.0D) {
							double head = 24.0D - this.root.getChild("head").pivotY + state.now[CrossedMotion.RAISE] + nowY * 16.0D;
							if (!Double.isNaN(lastHead)) { headMoves += Math.abs(head - lastHead); bodyMoves += Math.abs(nowY - lastY) * 16.0D; }
							lastHead = head;
							lastY = nowY;
							for (int foot = 0; foot < 2; foot++) {
								Vector3f boot = world(boot(this.root, foot == 0 ? "right" : "left"), state, 16.0F, nowX, nowY, 1.0F);
								if (!state.planted(foot)) { continue; }
								standing++;
								// The ankle is two pixels above the sole, more with the heel up.
								if (boot.y > -16.0F + 6.0F || boot.y < -16.0F + 0.5F) { hanging++; }
							}
							for (String side : new String[] {"right", "left"}) {
								float reach = this.root.getChild(side + "_arm").pivotZ - hand(this.root, side).z;
								if (reach > 1.0F) { ahead++; } else if (reach < -1.0F) { behind++; }
							}
						}
					}
					x = toX;
					y = toY;
				}
				assertTrue(x >= 14.0D, "never got through, " + what);
			}
		}
		String all = hanging + " of " + standing + " boots off the bottom, hands " + ahead + " ahead and " + behind + " behind, head moves " + headMoves + " with a body that moves " + bodyMoves;
		System.out.println(all);
		assertTrue(standing > 1000 && hanging < 0.02D * standing, all);
		assertTrue(behind > 0.5D * ahead, all);
		assertTrue(headMoves < 0.8D * bodyMoves, all);
	}

	/** Recorded in the game: where a slow walker was, tick by tick, on the way out of water one block deep. The bank begins at 27, its top is at 11. */
	private static final String OUT_OF_THE_SHALLOWS = "25.86,10.47,w 25.86,10.44,w 25.86,10.46,w 25.86,10.51,w 25.86,10.54,w 25.86,10.56,w 25.86,10.57,w 25.86,10.58,w 25.86,10.58,w 25.86,10.57,w 25.86,10.56,w 25.86,10.55,w "
			+ "25.86,10.54,w 25.87,10.52,w 25.88,10.50,w 25.89,10.48,w 25.91,10.50,w 25.92,10.55,w 25.94,10.59,w 25.96,10.61,w 25.98,10.62,w 26.00,10.63,w 26.02,10.63,w 26.04,10.62,w "
			+ "26.06,10.61,w 26.08,10.60,w 26.10,10.59,w 26.12,10.57,w 26.14,10.55,w 26.16,10.53,w 26.18,10.51,w 26.20,10.49,w 26.22,10.47,w 26.24,10.45,w 26.26,10.46,w 26.29,10.51,w "
			+ "26.31,10.54,w 26.33,10.57,w 26.35,10.58,w 26.37,10.58,w 26.39,10.58,w 26.41,10.58,w 26.43,10.57,w 26.46,10.56,w 26.48,10.54,w 26.50,10.53,w 26.52,10.51,w 26.54,10.49,w "
			+ "26.56,10.51,w 26.58,10.56,w 26.61,10.59,w 26.63,10.62,w 26.65,10.63,w 26.67,10.64,w 26.69,10.64,w 26.70,10.63,w 26.70,10.93,w 26.70,11.23,a 26.71,11.45,a 26.72,11.58,a "
			+ "26.74,11.63,a 26.75,11.60,a 26.76,11.50,a 26.78,11.32,a 26.79,11.06,a 26.80,11.00,g 26.80,11.00,g 26.81,11.00,g 26.81,11.00,g 26.81,11.00,g 26.81,11.00,g 26.85,11.00,g "
			+ "26.93,11.00,g 27.01,11.00,g 27.11,11.00,g 27.20,11.00,g 27.30,11.00,g 27.40,11.00,g 27.50,11.00,g 27.61,11.00,g 27.71,11.00,g 27.81,11.00,g 27.91,11.00,g 28.01,11.00,g "
			+ "28.12,11.00,g 28.22,11.00,g 28.32,11.00,g 28.42,11.00,g 28.52,11.00,g 28.63,11.00,g 28.73,11.00,g 28.83,11.00,g 28.93,11.00,g 29.03,11.00,g 29.14,11.00,g 29.24,11.00,g ";

	/** The game throws them out of the water, ten pixels higher than the bank. They step up onto it all the same, and never hang above it. */
	@Test
	void nobodyHopsOutOfShallowWater() {
		String[] way = OUT_OF_THE_SHALLOWS.trim().split(" ");
		for (long body = 0; body < 40; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
			float age = 0.0F;
			double x = Double.NaN, y = 0.0D;
			Vector3f[] last = null;
			// A client hears that they stand on the ground before it has drawn them down there.
			int early = (int) (body % 4);
			for (int tick = 0; tick < way.length; tick++) {
				String[] at = way[tick].split(",");
				double toX = Double.parseDouble(at[0]), toY = Double.parseDouble(at[1]);
				if (Double.isNaN(x)) { x = toX; y = toY; }
				for (int part = 1; part <= 4; part++) {
					double nowX = x + (toX - x) * part / 4.0D, nowY = y + (toY - y) * part / 4.0D;
					CrossedMotion.Input in = ground(age += 0.25F);
					in.front = (toX - x) / 4.0D;
					in.height = (toY - y) / 4.0D;
					in.water = at[2].equals("w");
					in.ground = way[Math.min(tick + early, way.length - 1)].endsWith("g");
					in.depth = in.water ? (float) Math.max(0.0D, 10.89D - nowY) : 0.0F;
					in.soil = (right, front) -> (float) (((nowX + front / 16.0D < 27.0D ? 10.0D : 11.0D) - nowY) * 16.0D);
					state.advance(in);
					String when = "body " + body + ", ground flag " + early + " ticks early, at " + nowX + " " + nowY;
					whole(state, when);
					Vector3f[] boots = {world(boot(this.root, "right"), state, 16.0F, nowX, nowY, 1.0F), world(boot(this.root, "left"), state, 16.0F, nowX, nowY, 1.0F)};
					float lower = Math.min(boots[0].y, boots[1].y) - 11.0F * 16.0F;
					// The ankle is two pixels above the sole, more with the heel up.
					assertTrue(lower < 6.0F, "both boots " + lower + " px above the bank, " + when);
					// While they wait at the bank they stand on the bottom, not in the air beside its top.
					assertTrue(nowX > 26.82D || lower < -8.0F, "stands " + lower + " px from the top of the bank, " + when);
					// The same walk over dry land has 7.3 in the moment they set off up the block.
					for (int i = 0; last != null && i < 2; i++) { assertTrue(boots[i].distance(last[i]) < 9.5F, "boot " + i + " jumps " + boots[i].distance(last[i]) + " px, " + when); }
					last = boots;
				}
				x = toX;
				y = toY;
			}
		}
	}

	/** Recorded in the game: out of deep water onto a bank level with it. The bank begins at 20, its top is at 11. */
	private static final String OUT_OF_THE_DEEP = "18.01,9.64,s 18.17,9.64,s 18.33,9.64,s 18.49,9.64,s 18.64,9.67,s 18.79,9.72,s 18.92,9.80,s 19.06,9.89,s 19.20,9.95,s 19.35,10.01,w 19.50,10.08,w 19.64,10.16,w "
			+ "19.70,10.24,w 19.70,10.52,w 19.70,10.77,w 19.70,10.96,w 19.72,11.10,a 19.76,11.16,a 19.82,11.13,a 19.89,11.03,a 19.97,11.00,g 20.15,11.00,g 20.36,11.00,g 20.57,11.00,g "
			+ "20.79,11.00,g 21.01,11.00,g 21.24,11.00,g ";

	/** The boot that is on the bank stays there while they stand up over it, whenever the client hears that they are on the ground. */
	@Test
	void theBootOnTheBankCarriesThem() {
		String[] way = OUT_OF_THE_DEEP.trim().split(" ");
		for (long body = 0; body < 40; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
			float age = 0.0F, swim = 1.0F;
			double x = 18.17D, y = 9.64D;
			int early = (int) (body % 4);
			boolean on = false;
			for (int tick = 0; tick < way.length; tick++) {
				String[] at = way[tick].split(",");
				double toX = Double.parseDouble(at[0]), toY = Double.parseDouble(at[1]);
				float toSwim = Math.clamp(swim + (at[2].equals("s") ? 0.09F : -0.09F), 0.0F, 1.0F);
				for (int part = 1; part <= 4; part++) {
					double nowX = x + (toX - x) * part / 4.0D, nowY = y + (toY - y) * part / 4.0D;
					CrossedMotion.Input in = ground(age += 0.25F);
					in.front = (toX - x) / 4.0D;
					in.height = (toY - y) / 4.0D;
					in.swim = swim + (toSwim - swim) * part / 4.0F;
					in.tilt = 78.0F * in.swim * (float) Math.clamp((20.0D - nowX) / 1.5D, 0.0D, 1.0D);
					in.water = at[2].equals("s") || at[2].equals("w");
					in.ground = way[Math.min(tick + early, way.length - 1)].endsWith("g");
					in.depth = in.water ? (float) Math.max(0.0D, 10.89D - nowY) : 0.0F;
					in.soil = (right, front) -> { double there = nowX + front / 16.0D; return (float) (((there < 20.0D || there > 21.0D ? 8.0D : 11.0D) - nowY) * 16.0D); };
					if (part == 1 && in.water && !in.ground && nowX < 20.0D && nowX > 18.3D) {
						in.felt = true;
						in.edgeFront[0] = in.edgeFront[1] = (float) (20.0D - nowX);
						in.edgeUp[0] = in.edgeUp[1] = (float) (11.0D - nowY);
					}
					state.advance(in);
					String when = "body " + body + ", ground flag " + early + " ticks early, tick " + tick + ", at " + nowX + " " + nowY;
					whole(state, when);
					if (nowX > 20.9D) { continue; }
					Vector3f right = world(boot(this.root, "right"), state, 16.0F, nowX, nowY, 1.0F), left = world(boot(this.root, "left"), state, 16.0F, nowX, nowY, 1.0F);
					float lower = Math.min(right.y, left.y) - 11.0F * 16.0F;
					on |= Math.min(Math.abs(right.y - 178.0F), Math.abs(left.y - 178.0F)) < 1.5F && nowY > 10.5D;
					assertTrue(lower < 5.5F, "both boots " + lower + " px above the bank, " + when);
				}
				x = toX;
				y = toY;
				swim = toSwim;
			}
			assertTrue(on, "no boot was ever set down on the bank, body " + body);
		}
	}

	/** Recorded in the game, every other tick: out of deep water onto a bank one block above it. The bank begins at 18, its top is at 12. */
	private static final String OUT_OF_THE_DEEP_AND_UP = "17.70,9.64,s 17.700,9.640,s 17.70,9.64,s 17.700,9.655,w 17.70,9.67,w 17.615,9.750,w 17.53,9.83,w 17.515,9.930,w 17.50,10.03,w 17.495,10.165,w "
			+ "17.49,10.30,w 17.490,10.430,w 17.49,10.56,w 17.490,10.670,w 17.49,10.78,w 17.490,10.860,w 17.49,10.94,w 17.490,11.020,a 17.49,11.10,a 17.490,11.180,a "
			+ "17.49,11.26,a 17.490,11.340,a 17.49,11.42,a 17.490,11.500,a 17.49,11.58,a 17.490,11.660,a 17.49,11.74,a 17.490,11.820,a 17.49,11.90,a 17.490,11.980,a "
			+ "17.49,12.06,a 17.495,12.085,a 17.50,12.11,a 17.515,12.135,a 17.53,12.16,a 17.555,12.185,a 17.58,12.21,a 17.615,12.235,a 17.65,12.26,a 17.690,12.270,a "
			+ "17.73,12.28,a 17.775,12.280,a 17.82,12.28,a 17.870,12.280,a 17.92,12.28,a 17.975,12.280,a 18.03,12.28,a 18.085,12.280,a 18.14,12.28,a 18.200,12.280,a "
			+ "18.26,12.28,a 18.320,12.215,a 18.38,12.15,a 18.440,12.075,g 18.50,12.00,g 18.560,12.000,g 18.62,12.00,g ";

	/** The user: "atleast make his hands have contact with the blocks". */
	@Test
	void thePalmsRestOnTheBlockWhileTheyPushUp() {
		push(OUT_OF_THE_DEEP, 20.0D, 11.0D, 5.0F);
		push(OUT_OF_THE_DEEP_AND_UP, 18.0D, 12.0D, 12.0F);
	}

	/** For so many ticks on end both palms have to lie on the block. */
	private void push(String recorded, double bank, double top, float wanted) {
		String[] way = recorded.trim().split(" ");
		for (long body = 0; body < 40; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
			float age = 0.0F, swim = 1.0F, rest = 0.0F, longest = 0.0F, inside = 0.0F;
			double x = Double.parseDouble(way[0].split(",")[0]), y = Double.parseDouble(way[0].split(",")[1]);
			for (int tick = 0; tick < way.length; tick++) {
				String[] at = way[tick].split(",");
				double toX = Double.parseDouble(at[0]), toY = Double.parseDouble(at[1]);
				float toSwim = Math.clamp(swim + (at[2].equals("s") ? 0.09F : -0.09F), 0.0F, 1.0F);
				for (int part = 1; part <= 4; part++) {
					double nowX = x + (toX - x) * part / 4.0D, nowY = y + (toY - y) * part / 4.0D;
					CrossedMotion.Input in = ground(age += 0.25F);
					in.front = (toX - x) / 4.0D;
					in.height = (toY - y) / 4.0D;
					in.swim = swim + (toSwim - swim) * part / 4.0F;
					in.tilt = 78.0F * in.swim * (float) Math.clamp((bank - nowX) / 1.5D, 0.0D, 1.0D);
					in.water = at[2].equals("s") || at[2].equals("w");
					in.ground = at[2].equals("g");
					in.depth = in.water ? (float) Math.max(0.0D, 10.89D - nowY) : 0.0F;
					in.soil = (right, front) -> (float) (((nowX + front / 16.0D < bank ? 8.0D : top) - nowY) * 16.0D);
					if (part == 1 && in.water && nowX < bank && bank - nowX < 1.7D) {
						in.felt = true;
						in.edgeFront[0] = in.edgeFront[1] = (float) (bank - nowX);
						in.edgeUp[0] = in.edgeUp[1] = (float) (top - nowY);
					}
					state.advance(in);
					whole(state, "body " + body + ", tick " + tick);
					this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
					Vector3f right = world(hand(this.root, "right"), state, 16.0F, nowX, nowY, 1.0F), left = world(hand(this.root, "left"), state, 16.0F, nowX, nowY, 1.0F);
					boolean both = true;
					for (Vector3f palm : new Vector3f[] {right, left}) {
						double over = palm.y - top * 16.0D, past = palm.z - bank * 16.0D;
						both &= over > -1.0D && over < 2.0D && past > -1.0D;
						if (state.out > 0.9F && past > 1.0D && over < -1.0D) { inside += 0.25F; }
					}
					rest = both ? rest + 0.25F : 0.0F;
					longest = Math.max(longest, rest);
				}
				x = toX;
				y = toY;
				swim = toSwim;
			}
			assertTrue(longest >= wanted, "both palms lie on the block for only " + longest + " ticks, body " + body + ", top " + top);
			// On its way up a hand may brush the corner, no more.
			assertTrue(inside <= 1.0F, "a hand is inside the block for " + inside + " ticks, body " + body + ", top " + top);
		}
	}

	/** Every order in which water, ground and edges can come and go, also with pictures missing. */
	@Test
	void noWayInOrOutOfTheWaterLosesAnybody() {
		for (long body = 0; body < 400; body++) {
			java.util.Random random = new java.util.Random(body);
			CrossedMotion.State state = new CrossedMotion.State(body * 7919L);
			float age = 0.0F, swim = 0.0F, speed = 0.0F, rise = 0.0F, front = 1.5F, up = 1.0F;
			boolean water = false, ground = true, edge = false;
			for (int tick = 0; tick < 400; tick++) {
				if (random.nextInt(5) == 0) { water = random.nextInt(4) > 0; }
				if (random.nextInt(5) == 0) { ground = random.nextInt(3) == 0; }
				if (random.nextInt(8) == 0) { edge = random.nextBoolean(); front = 0.3F + 1.4F * random.nextFloat(); up = -0.2F + 2.0F * random.nextFloat(); }
				if (random.nextInt(8) == 0) { speed = 0.3F * random.nextFloat() - 0.05F; rise = ground ? 0.0F : 0.4F * random.nextFloat() - 0.2F; }
				swim = Math.clamp(swim + (water && !ground ? 0.09F : -0.09F), 0.0F, 1.0F);
				float ticks = random.nextInt(30) == 0 ? 1.0F + 7.0F * random.nextFloat() : 1.0F;
				CrossedMotion.Input in = ground(age += ticks);
				in.front = speed * ticks;
				in.height = rise * ticks;
				in.turned = random.nextInt(6) == 0 ? 60.0F * random.nextFloat() - 30.0F : 0.0F;
				in.water = water;
				in.ground = ground;
				in.swim = swim;
				in.tilt = 78.0F * swim;
				in.attacking = body % 2 == 0;
				if (water && !ground) {
					in.felt = true;
					for (int hand = 0; hand < 2; hand++) {
						if (edge && random.nextInt(6) > 0) { in.edgeFront[hand] = front; in.edgeUp[hand] = up; }
					}
				}
				state.advance(in);
				whole(state, "body " + body + ", tick " + tick);
			}
		}
	}

	/** One number that is none, and the part it belongs to is not drawn at all. */
	private void whole(CrossedMotion.State state, String when) {
		for (int i = 0; i < CrossedMotion.SIZE; i++) { assertTrue(Float.isFinite(state.now[i]), "value " + i + " is lost, " + when); }
		assertTrue(Float.isFinite(state.tilt) && Float.isFinite(state.out) && Float.isFinite(state.back), "the body is lost, " + when);
		this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
		for (String name : new String[] {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"}) {
			ModelPart part = this.root.getChild(name);
			assertTrue(Float.isFinite(part.pitch + part.yaw + part.roll + part.pivotX + part.pivotY + part.pivotZ), name + " vanishes, " + when);
		}
	}

	/** From the model to the world: to the right, up and ahead, in pixels of this body. */
	private static Vector3f world(Vector3f at, CrossedMotion.State state, float unit, double x, double y, float size) {
		float lean = (float) Math.toRadians(state.tilt), middle = 0.975F * unit;
		float up = 24.0F - at.y - middle, front = -at.z;
		return new Vector3f(-at.x, (float) (up * Math.cos(lean) - front * Math.sin(lean)) + middle + state.now[CrossedMotion.RAISE] + (float) y * unit,
				(float) (up * Math.sin(lean) + front * Math.cos(lean)) + (float) x * unit - state.back);
	}

	private static Vector3f boot(ModelPart root, String side) {
		MatrixStack matrices = new MatrixStack();
		ModelPart leg = root.getChild(side + "_leg");
		leg.rotate(matrices);
		leg.getChild(side + "_shin").rotate(matrices);
		leg.getChild(side + "_shin").getChild(side + "_foot").rotate(matrices);
		return matrices.peek().getPositionMatrix().transformPosition(new Vector3f()).mul(16.0F);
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
