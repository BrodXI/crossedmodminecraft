package com.branrod.crossednomad.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;

import net.minecraft.client.model.ModelPart;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Plays the Brute's clips over {@link CrossedMotion}. Upper body and legs are weighted apart, so he can swing while he runs
 * and keep his ordinary walk below a combat stance. Purely visual: damage still lands on the tick the swing begins.
 */
final class BruteAnimator {
	/** Swings are entered this many frames before impact, because the damage has already been dealt. */
	static final float FRAMES_BEFORE_HIT = 5.0F;
	private static final float WIND_UP_FRAMES = 7.0F;
	private static final float SWING_IN = 3.0F;
	private static final float SWING_OUT = 8.0F;
	/** A new blow may cut a swing short once its follow-through has read. */
	private static final float COMMITTED_AFTER_HIT = 6.0F;

	private final BruteClips clips = BruteClips.load();
	private final List<Joint> joints = new ArrayList<>();
	private final Map<NamedCrewCrossedEntity, State> states = new WeakHashMap<>();
	private final BruteClips.Pose pose;
	private final BruteClips.Pose layer;
	private final Quaternionf[] world;
	private final Vector3f[] at;
	private final int hips;
	private final int spine;
	private final int head;
	private final int armRight, armLeft;
	private final ModelPart jaw;
	private final Quaternionf extra = new Quaternionf();
	private float[] live;

	BruteAnimator(ModelPart root) {
		int count = this.clips.bones.size();
		this.pose = new BruteClips.Pose(count);
		this.layer = new BruteClips.Pose(count);
		this.world = new Quaternionf[count];
		this.at = new Vector3f[count];
		for (int bone = 0; bone < count; bone++) {
			this.world[bone] = new Quaternionf();
			this.at[bone] = new Vector3f();
		}
		this.hips = this.clips.bones.indexOf("hips");
		this.spine = this.clips.bones.indexOf("spine");
		this.head = this.clips.bones.indexOf("head");
		this.armRight = this.clips.bones.indexOf("arm.R");
		this.armLeft = this.clips.bones.indexOf("arm.L");
		this.jaw = root.getChild("head").getChild("jaw");

		Joint skull = add(root, null, "head", "head");
		add(skull.part, skull, "jaw", "jaw");
		Joint body = add(root, null, "body", "chest");
		add(body.part, body, "waist", "hips");
		add(body.part, body, "belly", "spine");
		add(body.part, body, "gut", "gut");
		add(body.part, body, "pack", "pack");
		for (String side : new String[] {"right", "left"}) {
			String end = side.equals("right") ? ".R" : ".L";
			add(body.part, body, side + "_vest", "vest" + end);
			Joint arm = add(root, null, side + "_arm", "arm" + end);
			Joint forearm = add(arm.part, arm, side + "_forearm", "forearm" + end);
			add(forearm.part, forearm, side + "_hand", "hand" + end);
			Joint leg = add(root, null, side + "_leg", "thigh" + end);
			Joint shin = add(leg.part, leg, side + "_shin", "shin" + end);
			add(shin.part, shin, side + "_foot", "foot" + end);
		}
	}

	private Joint add(ModelPart owner, Joint parent, String name, String bone) {
		ModelPart part = owner.getChild(name);
		Vector3f pivot = new Vector3f(part.getDefaultTransform().pivotX, part.getDefaultTransform().pivotY,
				part.getDefaultTransform().pivotZ);
		if (parent != null) {
			pivot.add(parent.pivot);
		}
		Joint joint = new Joint(part, parent, this.clips.bones.indexOf(bone), pivot, isLeg(bone));
		this.joints.add(joint);
		return joint;
	}

	private static boolean isLeg(String bone) {
		return bone.startsWith("thigh") || bone.startsWith("shin") || bone.startsWith("foot");
	}

	void reset() {
		for (Joint joint : this.joints) {
			joint.part.resetTransform();
		}
	}

	/** @param live what {@link CrossedMotion} makes of this body in the same frame, or null */
	void animate(NamedCrewCrossedEntity entity, float[] live, float age, float headYaw, float headPitch, boolean allowed) {
		State state = this.states.computeIfAbsent(entity, ignored -> new State());
		float moved = (float) Math.hypot(entity.getX() - entity.prevX, entity.getZ() - entity.prevZ);
		state.advance(this.clips, age, moved, entity.isAttacking(),
				entity.handSwinging && entity.preferredHand == Hand.MAIN_HAND, entity.handSwingTicks,
				allowed && entity.isAlive() && !entity.hasVehicle() && !entity.isClimbing(), entity.isWindingUp());
		this.live = live;
		pose(state, headYaw, headPitch);
		this.live = null;
		// The clips keep his mouth shut.
		if (live != null) { this.jaw.pitch = Math.max(this.jaw.pitch, MathHelper.clamp(live[CrossedMotion.JAW], 0.0F, 0.5F)); }
	}

	/** The clips hold a stance; the restlessness of the others goes on top of it, less of it the more a blow or a run fills the body. */
	private void enliven(float weight) {
		float[] v = this.live;
		if (v == null || weight <= 0.001F) { return; }
		add(this.spine, 0.9F * weight * (v[CrossedMotion.LEAN] - 0.38F), 0.9F * weight * v[CrossedMotion.TWIST], weight * v[CrossedMotion.SWAY]);
		add(this.head, weight * (v[CrossedMotion.NOD] + 0.08F), weight * v[CrossedMotion.SHAKE], weight * v[CrossedMotion.TILT]);
		add(this.armRight, 0.7F * weight * (v[CrossedMotion.RIGHT_ARM] + 0.8F), 0.0F, 0.6F * weight * (v[CrossedMotion.RIGHT_ARM + 2] - 0.4F));
		add(this.armLeft, 0.9F * weight * (v[CrossedMotion.LEFT_ARM] + 0.8F), 0.0F, -0.8F * weight * (v[CrossedMotion.LEFT_ARM + 2] - 0.4F));
	}

	private void add(int bone, float pitch, float yaw, float roll) {
		this.pose.rotations[bone].premul(this.extra.rotationZYX(roll, yaw, pitch));
	}

	void pose(State state, float headYaw, float headPitch) {
		float run = state.runWeight();
		float walk = state.walkWeight();
		float swing = state.swingWeight();
		float stance = run + (1.0F - run) * state.stance;
		float upper = state.allowed * Math.max(stance, swing);
		float lower = state.allowed * Math.max(run + (1.0F - run) * state.stance * (1.0F - walk), swing * (1.0F - walk));
		if (upper <= 0.001F) {
			return;
		}
		this.clips.idleCombat.sample(state.idleFrame, this.pose);
		if (run > 0.0F) {
			// Both cycles start on the left foot, so one phase keeps them in step.
			this.clips.run.sample(state.phase * this.clips.run.frames, this.layer);
			this.pose.mix(this.layer, run);
			float sprint = state.sprintWeight();
			if (sprint > 0.0F) {
				this.clips.sprint.sample(state.phase * this.clips.sprint.frames, this.layer);
				this.pose.mix(this.layer, run * sprint);
			}
		}
		if (swing > 0.0F) {
			state.swing.sample(state.swingFrame, this.layer);
			addSwing(swing, swing * (1.0F - walk));
		}
		enliven((1.0F - swing) * (1.0F - 0.65F * run));
		apply(this.pose, upper, lower, headYaw, headPitch);
	}

	/** The legs and hips keep running; the torso still turns as far as it does in the authored swing. */
	private void addSwing(float upper, float lower) {
		Quaternionf torso = new Quaternionf(this.pose.rotations[this.hips]).mul(this.pose.rotations[this.spine])
				.slerp(new Quaternionf(this.layer.rotations[this.hips]).mul(this.layer.rotations[this.spine]), upper);
		for (int bone = 0; bone < this.world.length; bone++) {
			boolean below = bone == this.hips || isLeg(this.clips.bones.get(bone));
			this.pose.rotations[bone].slerp(this.layer.rotations[bone], below ? lower : upper);
		}
		this.pose.hips.lerp(this.layer.hips, lower);
		new Quaternionf(this.pose.rotations[this.hips]).conjugate().mul(torso, this.pose.rotations[this.spine]);
	}

	void apply(BruteClips.Pose source, float upper, float lower, float headYaw, float headPitch) {
		for (int bone = 0; bone < this.world.length; bone++) {
			int parent = this.clips.parents[bone];
			if (parent < 0) {
				this.world[bone].set(source.rotations[bone]);
				this.at[bone].set(this.clips.joints[bone]).add(source.hips);
			} else {
				this.world[parent].mul(source.rotations[bone], this.world[bone]);
				this.at[bone].set(this.clips.joints[bone]).sub(this.clips.joints[parent])
						.rotate(this.world[parent]).add(this.at[parent]);
			}
			if (bone == this.head) {
				this.world[bone].premul(new Quaternionf().rotationZYX(0.0F, headYaw * MathHelper.RADIANS_PER_DEGREE,
						headPitch * MathHelper.RADIANS_PER_DEGREE));
			}
		}
		for (Joint joint : this.joints) {
			joint.place(this.world[joint.bone], this.at[joint.bone], this.clips.joints[joint.bone], joint.leg ? lower : upper);
		}
	}

	BruteClips clips() {
		return this.clips;
	}

	private static final class Joint {
		private final ModelPart part;
		private final Joint parent;
		private final int bone;
		/** Rest pivot in model space. */
		private final Vector3f pivot;
		private final boolean leg;
		private final Quaternionf turn = new Quaternionf();
		private final Vector3f place = new Vector3f();

		private Joint(ModelPart part, Joint parent, int bone, Vector3f pivot, boolean leg) {
			this.part = part;
			this.parent = parent;
			this.bone = bone;
			this.pivot = pivot;
			this.leg = leg;
		}

		private void place(Quaternionf world, Vector3f at, Vector3f rest, float weight) {
			this.turn.set(world);
			this.place.set(this.pivot).sub(rest).rotate(world).add(at);
			Quaternionf turned = new Quaternionf(world);
			Vector3f moved = new Vector3f(this.place);
			if (this.parent != null) {
				Quaternionf back = new Quaternionf(this.parent.turn).conjugate();
				back.mul(world, turned);
				moved.sub(this.parent.place).rotate(back);
			}
			CrossedMotion.turn(this.part, new Quaternionf().rotationZYX(this.part.roll, this.part.yaw, this.part.pitch)
					.slerp(turned, weight).normalize());
			this.part.setPivot(MathHelper.lerp(weight, this.part.pivotX, moved.x),
					MathHelper.lerp(weight, this.part.pivotY, moved.y), MathHelper.lerp(weight, this.part.pivotZ, moved.z));
		}
	}

	/** What one Brute is doing. Advanced by render time, so it runs smoothly between ticks. */
	static final class State {
		private float lastAge = Float.NaN;
		/** Smoothed ground speed, blocks per tick. */
		private float speed;
		private float phase;
		private float idleFrame;
		private float stance;
		private float allowed;
		private boolean wasSwinging;
		private int lastSwingTicks;
		private boolean backhand;
		private BruteClips.Clip swing;
		private float swingFrame;
		/** Drawn back and waiting for the blow. */
		private boolean held;
		private float drawn;

		void advance(BruteClips clips, float age, float moved, boolean attacking, boolean swinging, int swingTicks, boolean allow) {
			advance(clips, age, moved, attacking, swinging, swingTicks, allow, false);
		}

		/** Winding up draws the club back and holds it there; the blow then falls from where the arms already are. */
		void advance(BruteClips clips, float age, float moved, boolean attacking, boolean swinging, int swingTicks, boolean allow, boolean windingUp) {
			float ticks = age - this.lastAge;
			this.lastAge = age;
			if (!(ticks >= 0.0F && ticks <= 20.0F)) {
				// First sight, or back after a long time unseen.
				ticks = 0.0F;
				this.speed = moved;
				this.stance = attacking ? 1.0F : 0.0F;
				this.allowed = allow ? 1.0F : 0.0F;
				this.swing = null;
			}
			float ease = 1.0F - (float) Math.exp(-0.4F * ticks);
			this.speed += (moved - this.speed) * ease;
			this.stance += ((attacking ? 1.0F : 0.0F) - this.stance) * ease;
			this.allowed += ((allow ? 1.0F : 0.0F) - this.allowed) * ease;
			this.idleFrame = (this.idleFrame + ticks * BruteClips.FRAMES_PER_TICK) % clips.idleCombat.frames;
			float stride = MathHelper.lerp(sprintWeight(), clips.run.stride, clips.sprint.stride) * BruteRenderer.SIZE;
			this.phase = (this.phase + this.speed * ticks / stride) % 1.0F;

			if (this.swing != null) {
				float before = this.swing.hit - FRAMES_BEFORE_HIT;
				this.swingFrame += ticks * BruteClips.FRAMES_PER_TICK;
				if (this.held) {
					this.swingFrame = Math.min(this.swingFrame, before);
					this.drawn = MathHelper.clamp(this.drawn + (windingUp ? 0.25F : -0.2F) * ticks, 0.0F, 1.0F);
					if (this.drawn <= 0.0F && !windingUp) { this.swingFrame = this.swing.length(); }
				}
				if (this.swingFrame >= this.swing.length()) {
					this.swing = null;
				}
			}
			// The swing may just have run out, or been forgotten while he was unseen.
			if (this.swing == null) { this.held = false; }
			boolean begins = swinging && (!this.wasSwinging || swingTicks < this.lastSwingTicks);
			this.wasSwinging = swinging;
			this.lastSwingTicks = swingTicks;
			if (begins && this.held) {
				this.held = false;
				if (allow) { this.swingFrame = this.swing.hit - FRAMES_BEFORE_HIT; }
			} else if (windingUp && allow && !this.held
					&& (this.swing == null || this.swingFrame > this.swing.hit + COMMITTED_AFTER_HIT)) {
				this.swing = this.backhand ? clips.swingLeft : clips.swingRight;
				this.backhand = !this.backhand;
				this.held = true;
				this.drawn = 0.0F;
				this.swingFrame = Math.max(0.0F, this.swing.hit - FRAMES_BEFORE_HIT - WIND_UP_FRAMES);
			} else if (begins && allow && (this.swing == null || this.swingFrame > this.swing.hit + COMMITTED_AFTER_HIT)) {
				this.swing = this.backhand ? clips.swingLeft : clips.swingRight;
				this.backhand = !this.backhand;
				this.swingFrame = this.swing.hit - FRAMES_BEFORE_HIT;
				this.drawn = 0.0F;
			}
		}

		/** 0 below a walk, 1 from a jog up. */
		float runWeight() {
			return ramp(this.speed, 0.14F, 0.18F);
		}

		float sprintWeight() {
			return ramp(this.speed, 0.20F, 0.25F);
		}

		float walkWeight() {
			return ramp(this.speed, 0.015F, 0.05F);
		}

		float swingWeight() {
			if (this.swing == null) {
				return 0.0F;
			}
			if (this.held) { return this.drawn; }
			float in = this.drawn + (this.swingFrame - this.swing.hit + FRAMES_BEFORE_HIT + 1.0F) / SWING_IN;
			return MathHelper.clamp(Math.min(in, (this.swing.length() - this.swingFrame) / SWING_OUT), 0.0F, 1.0F);
		}

		BruteClips.Clip swing() {
			return this.swing;
		}

		float swingFrame() {
			return this.swingFrame;
		}

		private static float ramp(float value, float from, float to) {
			return MathHelper.clamp((value - from) / (to - from), 0.0F, 1.0F);
		}
	}
}
