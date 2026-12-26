package com.branrod.crossednomad.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class BruteAnimatorTest {
	private final ModelPart root = BruteModel.createTexturedModelData().createModel();
	private final BruteAnimator animator = new BruteAnimator(this.root);
	private final BruteClips clips = this.animator.clips();

	/** Splitting the limbs must not move a single cube of the resting body. */
	@Test
	void restingBodyMatchesTheSourceModel() {
		List<Vector3f> centres = centres();
		assertEquals(125, centres.size());
		assertAllPresent(reference().getAsJsonArray("rest"), centres, "rest");
	}

	@Test
	void clipsPoseTheBodyExactlyAsInBlender() {
		int poses = 0;
		for (JsonElement element : reference().getAsJsonArray("poses")) {
			JsonObject expected = element.getAsJsonObject();
			String name = expected.get("clip").getAsString();
			BruteClips.Pose pose = new BruteClips.Pose(this.clips.bones.size());
			clip(name).sample(expected.get("frame").getAsFloat(), pose);
			this.animator.reset();
			this.animator.apply(pose, 1.0F, 1.0F, 0.0F, 0.0F);
			assertAllPresent(expected.getAsJsonArray("centres"), centres(), name + " frame " + expected.get("frame"));
			poses++;
		}
		assertEquals(20, poses);
	}

	@Test
	void resetClearsAPoseLeftByAnotherBrute() {
		BruteClips.Pose pose = new BruteClips.Pose(this.clips.bones.size());
		this.clips.sprint.sample(3.0F, pose);
		this.animator.apply(pose, 1.0F, 1.0F, 30.0F, 10.0F);
		this.animator.reset();
		assertAllPresent(reference().getAsJsonArray("rest"), centres(), "after reset");
	}

	@Test
	void loopsJoinWithoutAJump() {
		for (BruteClips.Clip clip : List.of(this.clips.idleCombat, this.clips.run, this.clips.sprint)) {
			BruteClips.Pose end = new BruteClips.Pose(this.clips.bones.size());
			BruteClips.Pose start = new BruteClips.Pose(this.clips.bones.size());
			clip.sample(clip.length() - 0.001F, end);
			clip.sample(clip.length(), start);
			for (int bone = 0; bone < start.rotations.length; bone++) {
				assertTrue(Math.abs(start.rotations[bone].dot(end.rotations[bone])) > 0.9999F, this.clips.bones.get(bone));
			}
		}
	}

	@Test
	void blowLandsJustAfterTheDamageAndHandsAlternate() {
		BruteAnimator.State state = new BruteAnimator.State();
		state.advance(this.clips, 0.0F, 0.0F, true, false, 0, true);
		assertNull(state.swing());
		state.advance(this.clips, 1.0F, 0.0F, true, true, 0, true);
		assertSame(this.clips.swingRight, state.swing());
		assertEquals(this.clips.swingRight.hit - BruteAnimator.FRAMES_BEFORE_HIT, state.swingFrame(), 0.001F);
		// A second swing before the follow-through does not restart the first.
		state.advance(this.clips, 2.0F, 0.0F, true, true, 1, true);
		state.advance(this.clips, 3.0F, 0.0F, true, true, 0, true);
		assertEquals(this.clips.swingRight.hit - 2.0F, state.swingFrame(), 0.001F);
		state.advance(this.clips, 5.0F, 0.0F, true, false, 0, true);
		assertTrue(state.swingFrame() >= this.clips.swingRight.hit);
		assertEquals(1.0F, state.swingWeight(), 0.001F);
		state.advance(this.clips, 20.0F, 0.0F, true, false, 0, true);
		assertNull(state.swing());
		state.advance(this.clips, 21.0F, 0.0F, true, true, 0, true);
		assertSame(this.clips.swingLeft, state.swing());
	}

	@Test
	void speedChoosesStanceRunAndSprint() {
		assertEquals(0.0F, settled(0.05F).runWeight(), 0.001F);
		assertEquals(1.0F, settled(0.20F).runWeight(), 0.001F);
		assertEquals(0.0F, settled(0.20F).sprintWeight(), 0.001F);
		assertEquals(1.0F, settled(0.32F).sprintWeight(), 0.001F);
		// His wander speed: a plain walk, not half a run cycle over it.
		assertEquals(0.0F, settled(0.132F).runWeight(), 0.001F);
		// His steady chase on flat ground, measured in a client: one clean gait, not half of each.
		assertEquals(1.0F, settled(0.261F).sprintWeight(), 0.001F);
	}

	/** Bow, water, ladder, saddle and death keep the vanilla pose. */
	@Test
	void disallowedStatesLeaveTheVanillaPoseAlone() {
		BruteAnimator.State state = new BruteAnimator.State();
		state.advance(this.clips, 0.0F, 0.3F, true, false, 0, false);
		state.advance(this.clips, 1.0F, 0.3F, true, true, 0, false);
		assertNull(state.swing());
		this.animator.reset();
		this.animator.pose(state, 0.0F, 0.0F);
		assertAllPresent(reference().getAsJsonArray("rest"), centres(), "disallowed");
	}

	@Test
	void swingsOnTheRunKeepTheLegsRunning() {
		BruteAnimator.State running = settled(0.20F);
		this.animator.reset();
		this.animator.pose(running, 0.0F, 0.0F);
		float leg = this.root.getChild("left_leg").pitch;
		float arm = this.root.getChild("right_arm").pitch;
		running.advance(this.clips, 40.0F, 0.20F, true, true, 0, true);
		assertNotNull(running.swing());
		this.animator.reset();
		this.animator.pose(running, 0.0F, 0.0F);
		assertEquals(leg, this.root.getChild("left_leg").pitch, 0.001F);
		assertTrue(Math.abs(arm - this.root.getChild("right_arm").pitch) > 0.05F);
	}

	private BruteAnimator.State settled(float speed) {
		BruteAnimator.State state = new BruteAnimator.State();
		for (int tick = 0; tick <= 40; tick++) {
			state.advance(this.clips, tick, speed, true, false, 0, true);
		}
		return state;
	}

	private BruteClips.Clip clip(String name) {
		return switch (name) {
			case "idle_combat" -> this.clips.idleCombat;
			case "run" -> this.clips.run;
			case "sprint" -> this.clips.sprint;
			case "swing_right" -> this.clips.swingRight;
			case "swing_left" -> this.clips.swingLeft;
			default -> throw new IllegalArgumentException(name);
		};
	}

	private static JsonObject reference() {
		return JsonParser.parseReader(new InputStreamReader(
				BruteAnimatorTest.class.getResourceAsStream("/brute_clip_reference.json"), StandardCharsets.UTF_8)).getAsJsonObject();
	}

	/** Cube centres in model pixels, through the same matrices the game draws with. */
	private List<Vector3f> centres() {
		List<Vector3f> centres = new ArrayList<>();
		this.root.forEachCuboid(new MatrixStack(), (entry, path, index, cuboid) -> centres.add(entry.getPositionMatrix()
				.transformPosition(new Vector3f(cuboid.minX + cuboid.maxX, cuboid.minY + cuboid.maxY, cuboid.minZ + cuboid.maxZ)
						.div(32.0F)).mul(16.0F)));
		return centres;
	}

	private static void assertAllPresent(JsonArray expected, List<Vector3f> centres, String label) {
		List<Vector3f> left = new ArrayList<>(centres);
		for (JsonElement element : expected) {
			JsonArray point = element.getAsJsonArray();
			Vector3f want = new Vector3f(point.get(0).getAsFloat(), point.get(1).getAsFloat(), point.get(2).getAsFloat());
			Vector3f nearest = left.stream().min((a, b) -> Float.compare(a.distanceSquared(want), b.distanceSquared(want))).orElseThrow();
			assertTrue(nearest.distance(want) < 0.03F, () -> label + ": no cube at " + want + ", nearest " + nearest);
			left.remove(nearest);
		}
	}

	/** Unseen for a second in the middle of a wind-up, and striking when he comes back into view. */
	@Test
	void aBlowAfterTimeUnseenDoesNotCrash() {
		BruteAnimator.State state = new BruteAnimator.State();
		BruteClips clips = this.animator.clips();
		for (float age = 0.0F; age < 5.0F; age += 0.5F) { state.advance(clips, age, 0.0F, true, false, 0, true, true); }
		state.advance(clips, 40.0F, 0.0F, true, true, 0, true, false);
		assertTrue(state.swingWeight() > 0.0F, "the blow is not shown");
	}
}
