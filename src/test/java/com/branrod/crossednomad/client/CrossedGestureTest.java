package com.branrod.crossednomad.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.CrossedSignal;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;

/** Hits, bends, low walls, signs, laughter and windows. */
class CrossedGestureTest {
	private final ModelPart root = CrossedPeople.ALL.getFirst().model().createModel();
	private final CrossedMotion.Rig rig = new CrossedMotion.Rig(this.root);

	/** Into the bend, never out of it, and upright again on the straight. */
	@Test
	void runnersLeanIntoABend() {
		for (long body = 0; body < 40; body++) {
			for (int side = -1; side <= 1; side++) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				float sway = 0.0F, hips = 0.0F;
				for (int frame = 0; frame < 400; frame++) {
					CrossedMotion.Input in = ground(frame * 0.25F);
					in.front = 0.25F * 0.25F;
					in.turned = frame > 200 ? side * 2.0F : 0.0F;
					state.advance(in);
					if (frame > 260) {
						sway += state.now[CrossedMotion.SWAY] / 139.0F;
						hips += state.now[CrossedMotion.HIP_X] / 139.0F;
					}
				}
				// Model x is negative on the right, and a positive roll tips the head to the left.
				if (side == 0) { assertTrue(Math.abs(sway) < 0.12F, "crooked on the straight: " + sway); }
				else {
					assertTrue(-side * sway > 0.15F, "side " + side + " leans " + sway + ", body " + body);
					assertTrue(-side * hips > 1.0F, "side " + side + " hips " + hips + ", body " + body);
				}
			}
		}
	}

	/** Away from wherever the blow came from, and not the same whether it met the head, the belly or a leg. */
	@Test
	void aBlowThrowsThemTheWayItWent() {
		for (long body = 0; body < 40; body++) {
			float[] front = hit(body, 1.0F, 0.0F, 0.68F);
			float[] back = hit(body, -1.0F, 0.0F, 0.68F);
			float[] right = hit(body, 0.0F, 1.0F, 0.68F);
			float[] left = hit(body, 0.0F, -1.0F, 0.68F);
			assertTrue(front[CrossedMotion.LEAN] < -0.15F && back[CrossedMotion.LEAN] > 0.15F, front[CrossedMotion.LEAN] + " " + back[CrossedMotion.LEAN]);
			assertTrue(right[CrossedMotion.SWAY] > 0.1F && left[CrossedMotion.SWAY] < -0.1F, right[CrossedMotion.SWAY] + " " + left[CrossedMotion.SWAY]);
			float[] head = hit(body, 1.0F, 0.0F, 0.92F);
			float[] belly = hit(body, 1.0F, 0.0F, 0.46F);
			float[] leg = hit(body, 1.0F, 0.0F, 0.15F);
			assertTrue(head[CrossedMotion.NOD] < front[CrossedMotion.NOD] - 0.2F, "the head flies back");
			assertTrue(belly[CrossedMotion.LEAN] > front[CrossedMotion.LEAN] + 0.4F, "a belly folds up");
			assertTrue(leg[CrossedMotion.DROP] > front[CrossedMotion.DROP] + 0.5F, "a leg gives way: " + leg[CrossedMotion.DROP] + " " + front[CrossedMotion.DROP]);
			// The one that has the arrow in it.
			assertTrue(hit(body, 1.0F, 0.0F, 0.68F, 1.0F)[CrossedMotion.TWIST] > hit(body, 1.0F, 0.0F, 0.68F, -1.0F)[CrossedMotion.TWIST] + 0.5F, "the shoulder that was hit goes back");
		}
	}

	/** What the body does two and a half ticks after the blow, compared with nobody touching it. */
	private static float[] hit(long body, float front, float right, float up) { return hit(body, front, right, up, 0.0F); }

	private static float[] hit(long body, float front, float right, float up, float aside) {
		CrossedMotion.State struck = new CrossedMotion.State(body), left = new CrossedMotion.State(body);
		for (int frame = 0; frame <= 170; frame++) {
			for (CrossedMotion.State state : new CrossedMotion.State[] {struck, left}) {
				CrossedMotion.Input in = ground(frame * 0.25F);
				in.attacking = true;
				if (state == struck && frame >= 160) {
					in.hurt = 10 - (frame - 160) / 4;
					in.fromFront = front;
					in.fromRight = right;
					in.hitUp = up;
					in.hitAside = aside;
					in.life = 0.8F;
				}
				state.advance(in);
			}
		}
		float[] change = struck.now.clone();
		for (int i = 0; i < change.length; i++) { change[i] -= left.now[i]; }
		return change;
	}

	/** One hand on top of the wall stays where it was put, and neither boot goes through the wall. */
	@Test
	void handsHoldTheWallAndBootsClearIt() {
		for (long body = 0; body < 40; body++) {
			for (float thick : new float[] {0.4F, 1.0F}) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				double z = 0.0D, y = 0.0D, up = 0.0D;
				double near = 20.0D;
				boolean told = false;
				int held = 0;
				Vector3f first = null;
				for (int frame = 0; frame < 480 && z < near + thick + 1.0D; frame++) {
					CrossedMotion.Input in = ground(frame * 0.25F);
					double was = y;
					if (y == 0.0D && up == 0.0D && !told && near - z < 1.3D) { up = 0.42D; }
					if (up != 0.0D || y > 0.0D) {
						y = Math.max(0.0D, y + up * 0.25D);
						up = (up - 0.08D * 0.25D);
						if (y == 0.0D) { up = 0.0D; }
					}
					z += 0.0625D;
					in.front = 0.0625D;
					in.height = y - was;
					in.ground = y == 0.0D;
					in.attacking = true;
					if (!in.ground && !told) {
						told = true;
						in.barFront = (float) (near - z);
						in.barBack = (float) (near + thick - z);
						in.barUp = (float) (1.0D - y);
					}
					state.advance(in);
					this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
					for (int side = 0; side < 2; side++) {
						if (state.now[(side == 0 ? CrossedMotion.RIGHT_GRIP : CrossedMotion.LEFT_GRIP) + 3] > 0.98F) {
							Vector3f hand = hand(side == 0 ? "right" : "left");
							Vector3f at = new Vector3f(hand.x, (float) (y * 16.0D) + state.now[CrossedMotion.RAISE] + 24.0F - hand.y, (float) (z * 16.0D) - hand.z);
							assertTrue(Math.abs(at.y - 16.0F) < 2.5F, "the hand is " + (at.y - 16.0F) + " px off the top, body " + body + " thick " + thick + " frame " + frame + " z " + (z - near) + " y " + y);
							if (first == null) { first = at; }
							assertTrue(Math.abs(at.z - first.z) < 3.0F, "the hand slides " + (at.z - first.z));
							held++;
						}
						Vector3f boot = boot(side == 0 ? "right" : "left");
						double ahead = z * 16.0D - boot.z;
						if (told && ahead > near * 16.0D + 2.0D && ahead < (near + thick) * 16.0D - 2.0D) {
							double high = y * 16.0D + state.now[CrossedMotion.RAISE] + 24.0D - boot.y;
							assertTrue(high > 13.5D, "a boot is " + (16.0D - high) + " px inside the wall, body " + body + " thick " + thick);
						}
					}
				}
				assertTrue(held > 3, "nobody touched the wall: " + held);
			}
		}
	}

	/** Brow and palms at the pane, whatever kind of window it is, and never through it. */
	@Test
	void nobodyLooksThroughTheGlassWithTheirFaceInIt() {
		for (long body = 0; body < 40; body++) {
			for (float glass : new float[] {0.35F, 0.5F, 0.8F, 0.95F}) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				for (int frame = 0; frame < 480; frame++) {
					CrossedMotion.Input in = ground(frame * 0.25F);
					in.signal = CrossedSignal.PEEK.pack(0, 0.0F, 0.0F);
					if (frame == 0) { in.signal = 0; }
					in.glass = glass;
					state.advance(in);
					this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
					if (frame < 60) { continue; }
					float face = -face();
					assertTrue(face < glass * 16.0F + 0.8F, "face " + (face - glass * 16.0F) + " px behind glass " + glass + ", body " + body);
					assertTrue(face > glass * 16.0F - 5.0F, "face " + (glass * 16.0F - face) + " px before glass " + glass + ", body " + body);
					for (String side : new String[] {"right", "left"}) {
						float hand = -hand(side).z;
						assertTrue(hand < glass * 16.0F + 0.8F && hand > glass * 16.0F - 5.0F, side + " hand " + hand + " at glass " + glass * 16.0F);
					}
				}
			}
		}
	}

	/** The arm really goes toward what they mean. */
	@Test
	void theyPointWhereTheyMean() {
		for (long body = 0; body < 40; body++) {
			for (float to = -1.5F; to <= 1.5F; to += 0.5F) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				for (int frame = 0; frame < 200; frame++) {
					CrossedMotion.Input in = ground(frame * 0.25F);
					in.signal = frame < 120 ? 0 : CrossedSignal.POINT.pack(0, 0.0F, 0.0F);
					in.signalRight = to;
					state.advance(in);
				}
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
				String side = to > 0.0F ? "right" : "left";
				Vector3f arm = hand(side).sub(shoulder(side));
				double way = Math.atan2(-arm.x, -arm.z);
				assertEquals(to, way, 0.4D, "points " + way + " instead of " + to + ", body " + body);
				assertTrue(Math.abs(arm.y) < 5.0F, "points " + arm.y + " px too low or high");
			}
		}
	}

	/** Seen in the real game: a howl at the sky, one of the things they do for themselves, came over them in the middle of pointing. */
	@Test
	void nothingElseComesOverThemWhileTheyPoint() {
		for (long body = 0; body < 40; body++) {
			for (int start = 200; start < 3200; start += 150) {
				CrossedMotion.State state = new CrossedMotion.State(body);
				for (int frame = 0; frame < start + 108; frame++) {
					CrossedMotion.Input in = ground(frame * 0.25F);
					in.signal = frame < start ? 0 : CrossedSignal.POINT.pack(0, 0.0F, 0.0F);
					state.advance(in);
					if (frame > start + 32) { assertTrue(state.now[CrossedMotion.NOD] > -0.45F, "looks at the sky, " + state.now[CrossedMotion.NOD] + ", body " + body + " at " + (frame - start)); }
				}
			}
		}
	}

	/** Every sign after every other, interrupted wherever it is, on the spot and at a run, with blows in between. */
	@Test
	void signsNeverSnap() {
		CrossedSignal[] signs = CrossedSignal.values();
		for (long body = 0; body < 40; body++) {
			CrossedMotion.State state = new CrossedMotion.State(body);
			float[] last = null;
			int signal = 0;
			for (int frame = 0; frame < 4000; frame++) {
				CrossedMotion.Input in = ground(frame * 0.25F);
				if (frame % 130 == 0) { signal = signs[(int) ((frame / 130 * 5 + body) % signs.length)].pack(signal, 0.0F, 0.0F); }
				in.signal = signal;
				in.signalRight = (float) Math.sin(frame / 700);
				in.signalUp = 0.2F;
				in.glass = 0.7F;
				in.front = frame / 500 % 2 == 1 ? 0.06F : 0.0F;
				in.turned = frame / 250 % 4 == 3 ? 1.5F : 0.0F;
				in.hurt = frame % 700 > 640 && frame % 700 < 680 ? 10 - (frame % 700 - 640) / 4 : 0;
				in.fromFront = 0.8F;
				in.fromRight = 0.6F;
				in.hitUp = frame % 5 * 0.2F + 0.1F;
				state.advance(in);
				for (int i = 0; i < CrossedMotion.SIZE; i++) {
					assertTrue(Float.isFinite(state.now[i]));
					// Where a hand would hold on means nothing before it does.
					int grip = i >= CrossedMotion.LEFT_GRIP ? CrossedMotion.LEFT_GRIP : CrossedMotion.RIGHT_GRIP;
					if (last != null && (i < CrossedMotion.RIGHT_GRIP || i == grip + 3 || last[grip + 3] > 0.02F)) { assertTrue(Math.abs(state.now[i] - last[i]) < (i < CrossedMotion.LEAN || i >= CrossedMotion.RIGHT_FOOT ? 3.2F : 1.1F),
							"value " + i + " jumps from " + last[i] + " to " + state.now[i] + " at frame " + frame + ", " + CrossedSignal.of(signal)); }
				}
				last = state.now.clone();
				this.rig.apply(state.now, 0.0F, 0.0F, state.standing);
			}
		}
	}

	/** A sign given before anybody saw them is over. */
	@Test
	void nobodyRepeatsAnOldSignWhenTheyComeIntoView() {
		CrossedMotion.State seen = new CrossedMotion.State(3L), none = new CrossedMotion.State(3L);
		for (int frame = 0; frame < 80; frame++) {
			CrossedMotion.Input in = ground(500.0F + frame * 0.25F);
			none.advance(in);
			in = ground(500.0F + frame * 0.25F);
			in.signal = CrossedSignal.LAUGH.pack(0, 0.0F, 0.0F);
			seen.advance(in);
			for (int i = 0; i < CrossedMotion.SIZE; i++) { assertEquals(none.now[i], seen.now[i], 1.0E-4F); }
		}
	}

	@Test
	void aSignSurvivesTheNetwork() {
		int packed = 0;
		for (int round = 0; round < 600; round++) {
			CrossedSignal sign = CrossedSignal.values()[round % CrossedSignal.values().length];
			float yaw = round * 13.7F - 2000.0F, pitch = round % 181 - 90.0F;
			int next = sign.pack(packed, yaw, pitch);
			assertTrue(next != packed, "the same sign again must be news");
			packed = next;
			assertEquals(sign, CrossedSignal.of(packed));
			assertEquals(0.0D, Math.IEEEremainder(yaw - CrossedSignal.yaw(packed), 360.0D), 0.8D);
			assertEquals(pitch, CrossedSignal.pitch(packed), 1.6F);
		}
	}

	private static CrossedMotion.Input ground(float age) {
		CrossedMotion.Input in = new CrossedMotion.Input();
		in.age = age;
		in.ground = true;
		return in;
	}

	private Vector3f shoulder(String side) {
		ModelPart arm = this.root.getChild(side + "_arm");
		return new Vector3f(arm.pivotX, arm.pivotY, arm.pivotZ);
	}

	private Vector3f hand(String side) {
		MatrixStack matrices = new MatrixStack();
		this.root.getChild(side + "_arm").rotate(matrices);
		this.root.getChild(side + "_arm").getChild(side + "_forearm").rotate(matrices);
		return at(matrices, 0.0F, 6.0F, 0.0F);
	}

	/** The middle of the sole. */
	private Vector3f boot(String side) {
		MatrixStack matrices = new MatrixStack();
		ModelPart leg = this.root.getChild(side + "_leg");
		leg.rotate(matrices);
		leg.getChild(side + "_shin").rotate(matrices);
		leg.getChild(side + "_shin").getChild(side + "_foot").rotate(matrices);
		return at(matrices, 0.0F, 2.0F, -1.0F);
	}

	/** How far to the front the face comes; negative is ahead. */
	private float face() {
		float most = 0.0F;
		for (float x : new float[] {-4.0F, 4.0F}) {
			for (float y : new float[] {-7.0F, -1.0F}) {
				MatrixStack matrices = new MatrixStack();
				this.root.getChild("head").rotate(matrices);
				most = Math.min(most, at(matrices, x, y, -4.0F).z);
			}
		}
		return most;
	}

	private static Vector3f at(MatrixStack matrices, float x, float y, float z) {
		return matrices.peek().getPositionMatrix().transformPosition(new Vector3f(x, y, z).div(16.0F)).mul(16.0F);
	}
}
