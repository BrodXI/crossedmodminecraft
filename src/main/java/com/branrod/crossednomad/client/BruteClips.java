package com.branrod.crossednomad.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The Brute's authored clips: joint rotations per frame, in model space (y down) and relative to the parent joint.
 * Baked by {@code research/models/crossed_brute/animation/export_game.py}.
 */
final class BruteClips {
	static final float FRAMES_PER_TICK = 1.5F;
	private static final String PATH = "/assets/crossed_nomad/brute_clips.json";

	final List<String> bones = new ArrayList<>();
	final int[] parents;
	final Vector3f[] joints;
	final Clip idleCombat;
	final Clip run;
	final Clip sprint;
	final Clip swingRight;
	final Clip swingLeft;

	private BruteClips(JsonObject json) {
		json.getAsJsonArray("bones").forEach(bone -> this.bones.add(bone.getAsString()));
		int count = this.bones.size();
		this.parents = new int[count];
		this.joints = new Vector3f[count];
		for (int bone = 0; bone < count; bone++) {
			this.parents[bone] = json.getAsJsonArray("parents").get(bone).getAsInt();
			float[] joint = floats(json.getAsJsonArray("joints").get(bone).getAsJsonArray());
			this.joints[bone] = new Vector3f(joint[0], joint[1], joint[2]);
		}
		JsonObject clips = json.getAsJsonObject("clips");
		this.idleCombat = new Clip(clips.getAsJsonObject("idle_combat"), count);
		this.run = new Clip(clips.getAsJsonObject("run"), count);
		this.sprint = new Clip(clips.getAsJsonObject("sprint"), count);
		this.swingRight = new Clip(clips.getAsJsonObject("swing_right"), count);
		this.swingLeft = new Clip(clips.getAsJsonObject("swing_left"), count);
	}

	static BruteClips load() {
		try (InputStream stream = BruteClips.class.getResourceAsStream(PATH)) {
			if (stream == null) {
				throw new IllegalStateException("Missing " + PATH);
			}
			return new BruteClips(JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject());
		} catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	private static float[] floats(JsonArray array) {
		float[] values = new float[array.size()];
		for (int i = 0; i < values.length; i++) {
			values[i] = array.get(i).getAsFloat();
		}
		return values;
	}

	static final class Clip {
		final boolean loop;
		final int frames;
		/** Impact frame, or -1. */
		final int hit;
		/** Blocks covered by one cycle at the authored size, or 0 for a clip that stays put. */
		final float stride;
		private final int bones;
		private final float[] rotations;
		private final float[] hips;

		private Clip(JsonObject json, int bones) {
			this.loop = json.get("loop").getAsBoolean();
			this.hit = json.get("hit").getAsInt();
			this.stride = json.get("stride").getAsFloat();
			this.rotations = floats(json.getAsJsonArray("rotations"));
			this.hips = floats(json.getAsJsonArray("hips"));
			this.bones = bones;
			this.frames = this.hips.length / 3;
		}

		/** Last frame of a one-shot, or the length of a loop. */
		float length() {
			return this.loop ? this.frames : this.frames - 1;
		}

		void sample(float frame, Pose pose) {
			float at = this.loop ? frame - this.frames * (float) Math.floor(frame / this.frames)
					: Math.max(0.0F, Math.min(frame, this.frames - 1));
			int from = Math.min((int) at, this.frames - 1);
			int to = this.loop ? (from + 1) % this.frames : Math.min(from + 1, this.frames - 1);
			float part = at - from;
			Quaternionf next = new Quaternionf();
			for (int bone = 0; bone < this.bones; bone++) {
				read(from, bone, pose.rotations[bone]).slerp(read(to, bone, next), part).normalize();
			}
			pose.hips.set(this.hips[from * 3], this.hips[from * 3 + 1], this.hips[from * 3 + 2])
					.lerp(new Vector3f(this.hips[to * 3], this.hips[to * 3 + 1], this.hips[to * 3 + 2]), part);
		}

		private Quaternionf read(int frame, int bone, Quaternionf into) {
			int at = (frame * this.bones + bone) * 4;
			return into.set(this.rotations[at], this.rotations[at + 1], this.rotations[at + 2], this.rotations[at + 3]);
		}
	}

	static final class Pose {
		final Quaternionf[] rotations;
		final Vector3f hips = new Vector3f();

		Pose(int bones) {
			this.rotations = new Quaternionf[bones];
			for (int bone = 0; bone < bones; bone++) {
				this.rotations[bone] = new Quaternionf();
			}
		}

		void mix(Pose other, float weight) {
			if (weight <= 0.0F) {
				return;
			}
			for (int bone = 0; bone < this.rotations.length; bone++) {
				this.rotations[bone].slerp(other.rotations[bone], weight);
			}
			this.hips.lerp(other.hips, weight);
		}
	}
}
