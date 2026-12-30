package com.branrod.crossednomad.client;

import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/**
 * How Crossed sit, sleep, quarrel and fool about in their camp. A pose is worked out from the clock, the posture and the
 * activity, and laid over whatever the body would do otherwise; every change is blended from the pose shown last, so
 * nobody ever snaps from one into the other. Each body has its own tempo and its own habits.
 */
final class CampPoser {
	/** Angles in radians, distances in model pixels. Arms: inward and outward count from the body, whichever side they are on. */
	private enum Value {
		/** How far the whole body sinks, and how far it is laid on its back. */
		DROP, LIE,
		/** The torso, bent and turned at the hips. */
		LEAN, TWIST, SWAY,
		NOD, SHAKE, TILT,
		/** Share of the ordinary turning of the head that is kept. */
		LOOK,
		MAIN, MAIN_IN, MAIN_OUT, MAIN_ELBOW,
		OFF, OFF_IN, OFF_OUT, OFF_ELBOW,
		RIGHT_LEG, LEFT_LEG, SPLAY, RIGHT_KNEE, LEFT_KNEE,
		/** Share of the legs and of the arms that belongs to this pose. */
		LEGS, ARMS;

		private static final int COUNT = values().length;
	}

	private static final class Shown {
		private final float[] from = new float[Value.COUNT];
		private final float[] now = new float[Value.COUNT];
		private float fromWeight;
		private float weight;
		private float begun;
		private float length = 1.0F;
		private float lastAge = Float.NaN;
		private CampActivity activity = CampActivity.NONE;
		private CampPosture posture = CampPosture.STAND;
	}

	private static final Map<Crossed, Shown> SHOWN = new WeakHashMap<>();
	private static final float HIP = 12.0F;
	/** The middle of the body above its feet, in blocks; it is laid down around that. */
	private static final float MIDDLE = 0.95F;
	private static final float BACK = 0.19F;

	private CampPoser() {
	}

	/** The pose for this moment, or null when there is nothing to add. Asked before the body is placed and before it is bent. */
	private static Shown show(Crossed body, float age) {
		// Hands and feet on a ladder are the ordinary climbing, see CrossedMotion.
		CampActivity activity = body.getCampActivity() == CampActivity.CLIMB ? CampActivity.NONE : body.getCampActivity();
		CampPosture posture = body.getCampPosture();
		Shown shown = SHOWN.get(body);
		if (shown == null) {
			if (activity == CampActivity.NONE) { return null; }
			shown = new Shown();
			SHOWN.put(body, shown);
		}
		if (age == shown.lastAge) { return shown.weight > 0.0F ? shown : null; }
		boolean fresh = !(age - shown.lastAge >= 0.0F && age - shown.lastAge < 40.0F);
		shown.lastAge = age;
		if (activity != shown.activity || posture != shown.posture) {
			System.arraycopy(shown.now, 0, shown.from, 0, Value.COUNT);
			shown.fromWeight = shown.weight;
			shown.begun = age;
			shown.length = activity == CampActivity.NONE ? body.isAttacking() || body.hurtTime > 0 ? 6.0F : 12.0F
					: posture == CampPosture.LIE ? 34.0F : posture == shown.posture ? 14.0F : 20.0F;
			shown.activity = activity;
			shown.posture = posture;
		}
		float gone = fresh ? 1.0F : MathHelper.clamp((age - shown.begun) / shown.length, 0.0F, 1.0F);
		if (fresh) { shown.begun = age - shown.length; }
		float ease = gone * gone * (3.0F - 2.0F * gone);
		if (activity == CampActivity.NONE) {
			shown.weight = shown.fromWeight * (1.0F - ease);
			if (gone >= 1.0F) { SHOWN.remove(body); }
			return shown.weight > 0.0F ? shown : null;
		}
		pose(shown.now, activity, posture, age, body.getId());
		if (shown.fromWeight > 0.0F && ease < 1.0F) {
			for (int i = 0; i < Value.COUNT; i++) { shown.now[i] = MathHelper.lerp(ease, shown.from[i], shown.now[i]); }
		}
		shown.weight = MathHelper.lerp(ease, shown.fromWeight, 1.0F);
		return shown;
	}

	/** Sinks the body onto the log or the ground, or lays it down, before the model is drawn. */
	static void place(Crossed body, MatrixStack matrices, float age, float size) {
		Shown shown = body.isAlive() && !body.hasVehicle() ? show(body, age) : null;
		if (shown == null) { return; }
		float w = shown.weight;
		float lie = shown.now[Value.LIE.ordinal()] * w;
		matrices.translate(0.0F, -shown.now[Value.DROP.ordinal()] * w * size / 16.0F, 0.0F);
		if (lie > 0.001F) {
			float angle = lie * MathHelper.HALF_PI;
			float middle = MIDDLE * size;
			matrices.translate(0.0F, middle * MathHelper.cos(angle) + BACK * size * MathHelper.sin(angle) - middle, 0.0F);
			matrices.multiply(RotationAxis.POSITIVE_X.rotation(angle), 0.0F, middle, 0.0F);
		}
	}

	static boolean posing(Crossed body) {
		Shown shown = SHOWN.get(body);
		return shown != null && shown.weight > 0.0F;
	}

	/** Bends the model. */
	static void bend(Crossed body, CrossedEntityModel<?> model, float age, float moving, ModelPart[] elbows, ModelPart[] knees, ModelPart[] ankles) {
		Shown shown = body.isAlive() && !body.hasVehicle() ? show(body, age) : null;
		if (shown == null) { return; }
		float w = shown.weight;
		float[] v = shown.now;
		boolean rightHanded = body.getMainArm() == Arm.RIGHT;
		float lean = v[Value.LEAN.ordinal()];
		float twist = v[Value.TWIST.ordinal()];
		float sway = v[Value.SWAY.ordinal()];
		// The hips stay where they are, and the shoulders and the head go with the back.
		float neckY = HIP - HIP * MathHelper.cos(lean) * MathHelper.cos(sway);
		float neckZ = -HIP * MathHelper.sin(lean);
		float neckX = HIP * MathHelper.sin(sway);
		turn(model.body, lean, twist, sway, w);
		model.rig.straighten(w);
		move(model.body, neckX, neckY, neckZ, w);
		float look = v[Value.LOOK.ordinal()];
		turn(model.head, model.head.pitch * look + v[Value.NOD.ordinal()], model.head.yaw * look + v[Value.SHAKE.ordinal()], v[Value.TILT.ordinal()], w);
		move(model.head, neckX, neckY, neckZ, w);
		model.hat.copyTransform(model.head);
		// An arm that strikes keeps its swing.
		float arms = w * v[Value.ARMS.ordinal()] * (1.0F - 0.8F * (model.motion == null ? 0.0F : model.motion.blowWeight()));
		arm(model.rightArm, elbows[0], v, rightHanded ? Value.MAIN : Value.OFF, 1.0F, lean, twist, sway, neckX, neckY, neckZ, arms, w);
		arm(model.leftArm, elbows[1], v, rightHanded ? Value.OFF : Value.MAIN, -1.0F, lean, twist, sway, neckX, neckY, neckZ, arms, w);
		float legs = w * v[Value.LEGS.ordinal()] * (1.0F - MathHelper.clamp(moving * 4.0F, 0.0F, 1.0F));
		float splay = v[Value.SPLAY.ordinal()];
		turn(model.rightLeg, v[Value.RIGHT_LEG.ordinal()], splay, 0.04F, legs);
		turn(model.leftLeg, v[Value.LEFT_LEG.ordinal()], -splay, -0.04F, legs);
		move(model.rightLeg, model.rightLeg.pivotX, HIP, 0.0F, legs);
		move(model.leftLeg, model.leftLeg.pivotX, HIP, 0.0F, legs);
		knees[0].pitch = MathHelper.lerp(legs, knees[0].pitch, v[Value.RIGHT_KNEE.ordinal()]);
		knees[1].pitch = MathHelper.lerp(legs, knees[1].pitch, v[Value.LEFT_KNEE.ordinal()]);
		for (int i = 0; i < 2; i++) {
			// Soles to the ground as far as an ankle goes.
			float shin = v[(i == 0 ? Value.RIGHT_LEG : Value.LEFT_LEG).ordinal()] + v[(i == 0 ? Value.RIGHT_KNEE : Value.LEFT_KNEE).ordinal()];
			ankles[i].pitch = MathHelper.lerp(legs, ankles[i].pitch, MathHelper.clamp(-shin, -0.5F, 0.5F));
		}
	}

	private static void arm(ModelPart arm, ModelPart elbow, float[] v, Value first, float side, float lean, float twist, float sway,
			float neckX, float neckY, float neckZ, float weight, float w) {
		int at = first.ordinal();
		turn(arm, v[at], -side * v[at + 1], side * v[at + 2], weight);
		float across = -5.0F * side;
		move(arm, neckX + across * MathHelper.cos(twist) * MathHelper.cos(sway) - 2.0F * MathHelper.sin(sway),
				neckY + 2.0F * MathHelper.cos(lean) + across * MathHelper.sin(sway),
				neckZ + 2.0F * MathHelper.sin(lean) - across * MathHelper.sin(twist), w);
		elbow.pitch = MathHelper.lerp(weight, elbow.pitch, v[at + 3]);
	}

	private static void turn(ModelPart part, float pitch, float yaw, float roll, float weight) {
		part.pitch = MathHelper.lerp(weight, part.pitch, pitch);
		part.yaw = MathHelper.lerp(weight, part.yaw, yaw);
		part.roll = MathHelper.lerp(weight, part.roll, roll);
	}

	private static void move(ModelPart part, float x, float y, float z, float weight) {
		part.setPivot(MathHelper.lerp(weight, part.pivotX, x), MathHelper.lerp(weight, part.pivotY, y), MathHelper.lerp(weight, part.pivotZ, z));
	}

	// ---------------------------------------------------------------- the poses

	private static float wave(float age, float period, float phase) { return MathHelper.sin(MathHelper.TAU * (age / period + phase)); }

	/** 0 most of the time, 1 for a while now and then; {@code share} of the time on average. */
	private static float now(float age, float period, float phase, float share) {
		float at = MathHelper.fractionalPart(age / period + phase);
		float ramp = Math.min(0.5F * share, 9.0F / period);
		return smooth(MathHelper.clamp(Math.min(at, share - at) / ramp, 0.0F, 1.0F));
	}

	private static float smooth(float t) { return t * t * (3.0F - 2.0F * t); }

	/** Quick out, slow back. */
	private static float jab(float age, float period, float phase) {
		float at = MathHelper.fractionalPart(age / period + phase);
		return at < 0.18F ? smooth(at / 0.18F) : at < 0.6F ? 1.0F - smooth((at - 0.18F) / 0.42F) : 0.0F;
	}

	/** Entirely worked out from its arguments, so that it can be looked at without a world. */
	static void pose(float[] v, CampActivity activity, CampPosture posture, float age, int id) {
		Arrays.fill(v, 0.0F);
		float a = MathHelper.fractionalPart(id * 0.618034F);
		float b = MathHelper.fractionalPart(id * 0.754878F);
		float c = MathHelper.fractionalPart(id * 0.569840F);
		float t = age * (0.88F + 0.24F * b);
		float breath = wave(t, 62.0F, a);
		set(v, Value.LOOK, 1.0F);
		set(v, Value.LEGS, 1.0F);
		set(v, Value.ARMS, 1.0F);
		set(v, Value.MAIN_ELBOW, -0.15F);
		set(v, Value.OFF_ELBOW, -0.15F);
		stand(v, posture, breath, a, b, c);
		act(v, activity, posture, t, breath, a, b, c);
	}

	private static void set(float[] v, Value value, float to) { v[value.ordinal()] = to; }
	private static void add(float[] v, Value value, float more) { v[value.ordinal()] += more; }

	private static void mix(float[] v, Value value, float to, float share) {
		v[value.ordinal()] = MathHelper.lerp(share, v[value.ordinal()], to);
	}

	private static void main(float[] v, float raise, float in, float out, float elbow, float share) { limb(v, Value.MAIN.ordinal(), raise, in, out, elbow, share); }
	private static void off(float[] v, float raise, float in, float out, float elbow, float share) { limb(v, Value.OFF.ordinal(), raise, in, out, elbow, share); }

	private static void limb(float[] v, int at, float raise, float in, float out, float elbow, float share) {
		v[at] = MathHelper.lerp(share, v[at], raise);
		v[at + 1] = MathHelper.lerp(share, v[at + 1], in);
		v[at + 2] = MathHelper.lerp(share, v[at + 2], out);
		v[at + 3] = MathHelper.lerp(share, v[at + 3], elbow);
	}

	private static void legs(float[] v, float drop, float right, float left, float splay, float rightKnee, float leftKnee) {
		set(v, Value.DROP, drop);
		set(v, Value.RIGHT_LEG, right);
		set(v, Value.LEFT_LEG, left);
		set(v, Value.SPLAY, splay);
		set(v, Value.RIGHT_KNEE, rightKnee);
		set(v, Value.LEFT_KNEE, leftKnee);
	}

	private static void stand(float[] v, CampPosture posture, float breath, float a, float b, float c) {
		add(v, Value.LEAN, 0.012F * breath);
		switch (posture) {
			case STAND -> {
				legs(v, 0.0F, -0.06F - 0.1F * a, 0.06F + 0.08F * b, 0.1F, 0.08F, 0.1F);
				add(v, Value.LEAN, 0.05F + 0.1F * c);
				main(v, 0.05F - 0.03F * breath, 0.0F, 0.08F, -0.2F, 1.0F);
				off(v, -0.03F + 0.03F * breath, 0.0F, 0.08F, -0.2F, 1.0F);
				set(v, Value.NOD, 0.08F);
			}
			case SEAT -> {
				legs(v, 9.0F, -1.45F, -1.5F, 0.32F, 1.25F, 1.35F);
				add(v, Value.LEAN, 0.2F + 0.2F * c);
				main(v, -0.72F, 0.12F, 0.05F, -0.35F, 1.0F);
				off(v, -0.78F, 0.12F, 0.05F, -0.35F, 1.0F);
				set(v, Value.NOD, 0.1F);
			}
			case GROUND -> {
				legs(v, 9.2F, -1.75F, -1.5F, 0.35F, 0.75F, 0.3F);
				boolean propped = b > 0.5F;
				add(v, Value.LEAN, propped ? -0.24F : 0.24F + 0.12F * c);
				if (propped) {
					main(v, 0.62F, 0.0F, 0.2F, -0.1F, 1.0F);
					off(v, a > 0.5F ? 0.62F : -0.7F, 0.1F, 0.18F, -0.1F, 1.0F);
				} else {
					main(v, -0.86F, 0.3F, 0.0F, -0.3F, 1.0F);
					off(v, -0.9F, 0.3F, 0.0F, -0.3F, 1.0F);
				}
				set(v, Value.NOD, propped ? 0.2F : 0.06F);
			}
			case SQUAT -> {
				legs(v, 7.4F, -1.8F, -1.7F, 0.4F, 2.0F, 1.95F);
				add(v, Value.LEAN, 0.5F + 0.1F * c);
				main(v, -0.95F, 0.1F, 0.1F, -0.4F, 1.0F);
				off(v, -1.0F, 0.1F, 0.1F, -0.4F, 1.0F);
				set(v, Value.NOD, -0.08F);
			}
			case KNEEL -> {
				legs(v, 4.0F, -0.1F, 0.0F, 0.12F, 1.6F, 1.55F);
				add(v, Value.LEAN, 0.24F);
				main(v, -0.5F, 0.05F, 0.08F, -0.4F, 1.0F);
				off(v, -0.55F, 0.05F, 0.08F, -0.4F, 1.0F);
				set(v, Value.NOD, 0.15F);
			}
			case LIE -> {
				legs(v, 0.0F, -0.04F - 0.12F * a, 0.03F, 0.14F, 0.3F * a, 0.05F);
				set(v, Value.LEAN, 0.0F);
				set(v, Value.LIE, 1.0F);
				set(v, Value.LOOK, 0.0F);
				main(v, -0.45F - 0.05F * breath, 0.75F, 0.0F, -0.9F, 1.0F);
				off(v, 0.05F, 0.0F, 0.35F + 0.5F * b, -0.2F, 1.0F);
				set(v, Value.NOD, -0.12F);
				set(v, Value.SHAKE, 0.5F * (c - 0.5F));
			}
		}
	}

	private static void act(float[] v, CampActivity activity, CampPosture posture, float t, float breath, float a, float b, float c) {
		boolean low = posture != CampPosture.STAND;
		switch (activity) {
			case NONE, CLIMB -> { }
			case SIT, TEND_FIRE -> {
				float warm = activity == CampActivity.SIT ? now(t, 310.0F, a, 0.4F) : 0.0F;
				float rub = 0.14F * wave(t, 9.0F, b);
				main(v, -1.2F + rub, 0.42F, 0.0F, -0.35F, warm);
				off(v, -1.2F - rub, 0.42F, 0.0F, -0.35F, warm);
				if (activity == CampActivity.TEND_FIRE) {
					float poke = wave(t, 26.0F, a);
					off(v, -1.0F + 0.16F * poke, 0.12F + 0.25F * wave(t, 61.0F, b), 0.0F, -0.2F, 1.0F);
					add(v, Value.LEAN, 0.06F * poke);
					set(v, Value.NOD, 0.2F);
				}
				// Muttering to nobody.
				add(v, Value.SHAKE, 0.22F * now(t, 270.0F, b, 0.2F) * wave(t, 17.0F, 0.0F));
				add(v, Value.SWAY, 0.03F * wave(t, 130.0F, c));
			}
			case EAT -> {
				float bite = now(t, 74.0F, a, 0.45F);
				off(v, -1.72F, 0.62F, -0.05F, -0.9F, 0.25F + 0.75F * bite);
				main(v, -1.35F, 0.55F, 0.0F, -0.8F, 0.6F * bite);
				float tear = jab(t, 74.0F, a - 0.3F);
				set(v, Value.NOD, 0.28F * bite - 0.35F * tear + 0.05F * wave(t, 7.0F, 0.0F));
				add(v, Value.SHAKE, 0.28F * tear * wave(t, 6.0F, 0.0F));
				add(v, Value.LEAN, 0.1F * bite);
			}
			case SHARPEN -> {
				float stroke = wave(t, 23.0F, a);
				float check = now(t, 380.0F, b, 0.16F);
				main(v, -0.92F, 0.52F, 0.0F, -0.55F, 1.0F);
				off(v, -0.98F + 0.2F * stroke, 0.5F + 0.24F * stroke, 0.0F, -0.45F, 1.0F);
				// Holds the edge up to the light.
				main(v, -1.65F, 0.35F, 0.0F, -0.4F, check);
				add(v, Value.LEAN, 0.1F + 0.025F * stroke);
				set(v, Value.NOD, MathHelper.lerp(check, 0.36F, 0.0F));
				set(v, Value.TILT, 0.1F * stroke * (1.0F - check));
			}
			case BUILD -> {
				// Holds it in place with one hand and hammers it home with the other; now and then a look at the whole of it.
				float blow = jab(t, 17.0F, a);
				float check = now(t, 260.0F, b, 0.14F);
				off(v, -1.45F, 0.25F, 0.0F, -0.35F, 1.0F);
				main(v, -2.1F + 1.05F * blow, 0.12F, 0.05F, -0.9F + 0.7F * blow, 1.0F);
				main(v, -0.35F, 0.0F, 0.1F, -0.3F, check);
				off(v, -0.5F, 0.0F, 0.1F, -0.4F, check);
				add(v, Value.LEAN, (0.08F + 0.12F * blow) * (1.0F - check));
				add(v, Value.TWIST, 0.14F * blow * (1.0F - check));
				set(v, Value.NOD, MathHelper.lerp(check, 0.12F + 0.08F * blow, -0.2F));
				set(v, Value.TILT, 0.2F * check);
			}
			case DIG -> {
				// Both hands on the handle, down into it and up with a load.
				float heave = smooth(0.5F + 0.5F * wave(t, 32.0F, a));
				// The blade points away from the forearm, so the hand that leads it stays low and behind.
				main(v, MathHelper.lerp(heave, 0.15F, -0.6F), 0.2F, 0.0F, -0.05F, 1.0F);
				off(v, MathHelper.lerp(heave, -0.55F, -1.15F), 0.5F, 0.0F, -0.3F, 1.0F);
				add(v, Value.LEAN, MathHelper.lerp(heave, 0.55F, 0.15F));
				add(v, Value.TWIST, 0.4F * heave);
				set(v, Value.NOD, MathHelper.lerp(heave, 0.3F, 0.1F));
				set(v, Value.RIGHT_LEG, -0.3F);
				set(v, Value.RIGHT_KNEE, 0.35F);
				set(v, Value.LEFT_LEG, 0.28F);
			}
			case RUMMAGE, STASH, FETCH -> {
				float dig = wave(t, 19.0F, a);
				main(v, -1.15F + 0.28F * dig, 0.16F, 0.0F, -0.25F, 1.0F);
				off(v, -1.15F - 0.28F * dig, 0.16F, 0.0F, -0.25F, 1.0F);
				add(v, Value.LEAN, low ? 0.26F : 0.5F);
				add(v, Value.TWIST, 0.12F * dig);
				set(v, Value.NOD, 0.3F);
				float find = activity == CampActivity.RUMMAGE ? now(t, 190.0F, b, 0.28F) : 0.0F;
				look(v, find, t);
			}
			case SORT -> {
				float pick = wave(t, 34.0F, a);
				main(v, -0.95F + 0.3F * Math.max(0.0F, pick), 0.2F + 0.2F * pick, 0.0F, -0.3F, 1.0F);
				off(v, -0.95F + 0.3F * Math.max(0.0F, -pick), 0.2F - 0.2F * pick, 0.0F, -0.3F, 1.0F);
				add(v, Value.LEAN, low ? 0.16F : 0.45F);
				set(v, Value.NOD, 0.34F);
				look(v, now(t, 230.0F, b, 0.3F), t);
			}
			case SLEEP -> {
				if (posture == CampPosture.LIE) {
					add(v, Value.OFF_OUT, 0.03F * breath);
					break;
				}
				set(v, Value.LOOK, 0.0F);
				set(v, Value.LEAN, 0.3F + 0.03F * breath);
				set(v, Value.NOD, 0.62F + 0.05F * breath);
				main(v, -0.7F, 0.4F, 0.0F, -0.5F, 1.0F);
				off(v, -0.7F, 0.4F, 0.0F, -0.5F, 1.0F);
			}
			case SLOUCH -> {
				float scratch = now(t, 420.0F, a, 0.15F);
				if (!low) {
					// All the weight on one leg.
					float side = b > 0.5F ? 1.0F : -1.0F;
					add(v, Value.SWAY, side * 0.07F + 0.02F * wave(t, 170.0F, c));
					set(v, Value.TILT, -side * 0.12F);
					set(v, Value.LEAN, c > 0.5F ? -0.07F : 0.16F);
					if (a > 0.45F) { off(v, -0.62F, 0.62F, 0.05F, -0.9F, 1.0F); }
				}
				off(v, -2.35F + 0.12F * wave(t, 6.0F, 0.0F), 0.45F, 0.1F, -1.0F, scratch);
				add(v, Value.TILT, 0.3F * scratch);
				float yawn = now(t, 700.0F, c, 0.06F);
				add(v, Value.NOD, -0.4F * yawn);
				add(v, Value.SHAKE, 0.3F * wave(t, 260.0F, b));
			}
			case STARE -> {
				set(v, Value.LEAN, low ? 0.5F : 0.02F);
				set(v, Value.TILT, (a > 0.5F ? 0.34F : -0.34F));
				set(v, Value.NOD, 0.12F);
				if (!low) {
					main(v, 0.0F, 0.0F, 0.02F, 0.0F, 1.0F);
					off(v, 0.0F, 0.0F, 0.02F, 0.0F, 1.0F);
				}
				float twitch = now(t, 97.0F, b, 0.07F) * wave(t, 3.1F, 0.0F);
				add(v, Value.TILT, 0.13F * twitch);
				add(v, Value.OFF, 0.12F * twitch);
			}
			case PACE -> {
				float rage = now(t, 210.0F, a, 0.35F);
				set(v, Value.ARMS, 0.25F + 0.75F * rage);
				if (b > 0.5F) {
					main(v, -2.55F, 0.42F, 0.05F, -0.7F, rage);
					off(v, -2.55F, 0.42F, 0.05F, -0.7F, rage);
				} else {
					off(v, -1.2F + 0.5F * wave(t, 11.0F, 0.0F), 0.1F, 0.1F, -0.4F, rage);
				}
				add(v, Value.LEAN, 0.1F);
				set(v, Value.NOD, 0.2F);
				add(v, Value.SHAKE, 0.35F * rage * wave(t, 13.0F, c));
			}
			case WANDER -> {
				set(v, Value.ARMS, 0.15F);
				add(v, Value.SHAKE, 0.4F * wave(t, 190.0F, a));
				add(v, Value.SWAY, 0.035F * wave(t, 41.0F, b));
			}
			case ARGUE -> {
				// One has the word, the other one cannot wait for it.
				float word = now(t, 96.0F, a, 0.55F);
				float stab = jab(t, 13.0F, b);
				main(v, -1.12F - 0.42F * stab, 0.1F, 0.0F, -0.5F + 0.4F * stab, word);
				off(v, -0.55F, -0.45F, 0.35F, -0.6F, word * (c > 0.5F ? 1.0F : 0.3F));
				main(v, -0.4F, -0.4F, 0.3F, -0.7F, (1.0F - word) * 0.7F);
				off(v, -0.4F, -0.4F, 0.3F, -0.7F, (1.0F - word) * 0.7F);
				add(v, Value.LEAN, 0.05F + 0.16F * word + 0.05F * stab * word);
				set(v, Value.NOD, -0.1F + 0.2F * stab * word);
				add(v, Value.SHAKE, (1.0F - word) * 0.3F * wave(t, 12.0F, 0.0F));
				add(v, Value.TWIST, 0.12F * wave(t, 37.0F, b));
			}
			case BRAWL -> {
				float one = jab(t, 21.0F, a);
				float two = jab(t, 21.0F, a + 0.5F);
				main(v, -1.0F - 0.55F * one, 0.35F - 0.3F * one, 0.05F, -1.3F + 1.2F * one, 1.0F);
				off(v, -1.05F - 0.5F * two, 0.35F - 0.3F * two, 0.05F, -1.3F + 1.2F * two, 1.0F);
				add(v, Value.LEAN, 0.14F + 0.08F * (one + two));
				add(v, Value.TWIST, 0.32F * (two - one));
				add(v, Value.SWAY, 0.09F * wave(t, 25.0F, b));
				set(v, Value.RIGHT_LEG, 0.32F);
				set(v, Value.LEFT_LEG, -0.34F);
				set(v, Value.NOD, 0.18F);
			}
			case LAUGH -> {
				float fit = 0.5F + 0.5F * wave(t, 78.0F, a);
				float shake = wave(t, 5.2F, 0.0F);
				add(v, Value.LEAN, MathHelper.lerp(fit, -0.2F, low ? 0.1F : 0.42F) + 0.025F * shake);
				set(v, Value.NOD, MathHelper.lerp(fit, -0.52F, 0.05F) + 0.05F * shake);
				off(v, -0.7F, 0.75F, 0.0F, -0.9F, 1.0F);
				main(v, -1.42F + 0.05F * shake, -0.05F, 0.0F, 0.0F, 1.0F - fit);
				main(v, -0.75F, 0.1F, 0.05F, -0.3F, fit);
			}
			case WORSHIP -> {
				float bow = smooth(0.5F + 0.5F * wave(t, 104.0F, a));
				set(v, Value.LEAN, MathHelper.lerp(bow, -0.08F, 0.95F));
				main(v, MathHelper.lerp(bow, -2.75F, -1.75F), -0.1F, 0.18F, -0.1F, 1.0F);
				off(v, MathHelper.lerp(bow, -2.75F, -1.75F), -0.1F, 0.18F, -0.1F, 1.0F);
				set(v, Value.NOD, MathHelper.lerp(bow, -0.5F, 0.6F));
				set(v, Value.LOOK, 0.2F);
				add(v, Value.SWAY, 0.05F * wave(t, 33.0F, b));
			}
			case CARVE -> {
				float cut = wave(t, 11.0F, a);
				off(v, -1.5F + 0.13F * cut, 0.3F + 0.1F * cut, 0.0F, -0.4F, 1.0F);
				main(v, -1.3F, -0.18F, 0.0F, -0.35F, b > 0.5F ? 1.0F : 0.0F);
				add(v, Value.LEAN, 0.14F);
				set(v, Value.TILT, 0.16F + 0.04F * cut);
				set(v, Value.NOD, 0.05F);
			}
			case KICK -> {
				float kick = jab(t, 41.0F, a);
				float draw = now(t, 41.0F, a + 0.16F, 0.16F);
				set(v, Value.RIGHT_LEG, 0.5F * draw - 1.05F * kick);
				set(v, Value.RIGHT_KNEE, 0.8F * draw);
				set(v, Value.LEFT_LEG, 0.06F);
				add(v, Value.LEAN, -0.2F * kick + 0.12F * draw);
				main(v, 0.5F * kick - 0.1F, 0.0F, 0.12F + 0.3F * kick, -0.3F, 1.0F);
				off(v, -0.7F * kick, 0.0F, 0.12F + 0.4F * kick, -0.3F, 1.0F);
				set(v, Value.NOD, 0.28F);
			}
			case TORMENT -> {
				float stab = jab(t, 33.0F, a);
				off(v, -1.08F - 0.36F * stab, 0.16F, 0.0F, -0.8F + 0.7F * stab, 1.0F);
				add(v, Value.LEAN, 0.05F + 0.16F * stab);
				float giggle = now(t, 150.0F, b, 0.3F);
				set(v, Value.TILT, 0.28F * (c > 0.5F ? 1.0F : -1.0F));
				set(v, Value.NOD, 0.06F * giggle * wave(t, 5.0F, 0.0F) - 0.12F);
			}
			case DANCE -> {
				float step = wave(t, 17.0F, a);
				float half = wave(t, 34.0F, a);
				set(v, Value.RIGHT_LEG, -0.62F * Math.max(0.0F, half));
				set(v, Value.LEFT_LEG, -0.62F * Math.max(0.0F, -half));
				set(v, Value.RIGHT_KNEE, 0.9F * Math.max(0.0F, half));
				set(v, Value.LEFT_KNEE, 0.9F * Math.max(0.0F, -half));
				set(v, Value.DROP, 0.45F + 0.45F * step);
				main(v, -2.5F + 0.4F * step, -0.15F, 0.25F, -0.5F, 1.0F);
				off(v, -2.1F - 0.6F * half, -0.15F, 0.35F, -0.5F, 1.0F);
				add(v, Value.LEAN, 0.12F + 0.12F * step);
				set(v, Value.SWAY, 0.12F * half);
				set(v, Value.TWIST, 0.2F * wave(t, 68.0F, b));
				set(v, Value.TILT, 0.3F * half);
				set(v, Value.NOD, -0.2F + 0.18F * step);
			}
			case PLAN -> {
				float point = now(t, 130.0F, a, 0.5F);
				main(v, -1.45F + 0.14F * wave(t, 47.0F, b), 0.12F + 0.3F * wave(t, 71.0F, c), 0.0F, -0.1F, point);
				off(v, -1.55F, 0.62F, 0.0F, -1.1F, (1.0F - point) * 0.9F);
				add(v, Value.LEAN, 0.1F * point);
				set(v, Value.NOD, 0.08F + 0.08F * (1.0F - point));
				set(v, Value.SHAKE, 0.55F * now(t, 130.0F, a + 0.3F, 0.2F));
			}
			case WARM -> {
				// Hands out over it, rubbed together now and then, and from one foot to the other.
				float rub = now(t, 210.0F, a, 0.3F) * wave(t, 8.0F, 0.0F);
				float shift = wave(t, 150.0F, b);
				main(v, -1.18F + 0.14F * rub, 0.3F + 0.2F * now(t, 210.0F, a, 0.3F), 0.0F, -0.4F, 1.0F);
				off(v, -1.12F - 0.14F * rub, 0.3F + 0.2F * now(t, 210.0F, a, 0.3F), 0.0F, -0.4F, 1.0F);
				add(v, Value.LEAN, 0.1F);
				add(v, Value.SWAY, 0.05F * shift);
				set(v, Value.NOD, 0.22F);
				float turned = now(t, 520.0F, c, 0.14F);
				mix(v, Value.NOD, -0.05F, turned);
				add(v, Value.SHAKE, 0.5F * turned * (c > 0.5F ? 1.0F : -1.0F));
			}
			case MARK -> {
				// One finger, drawn down the board; then a step back with the head to one side.
				float stroke = MathHelper.fractionalPart(t / 46.0F + a);
				float down = smooth(MathHelper.clamp(stroke / 0.55F, 0.0F, 1.0F));
				float back = now(t, 138.0F, a + 0.3F, 0.22F);
				off(v, MathHelper.lerp(down, -1.95F, -1.15F), 0.12F + 0.05F * wave(t, 9.0F, 0.0F), 0.0F, -0.25F, 1.0F);
				off(v, -0.4F, 0.1F, 0.1F, -0.7F, back);
				main(v, -0.5F, 0.3F, 0.05F, -0.6F, 1.0F);
				add(v, Value.LEAN, 0.14F * (1.0F - back) - 0.05F * back);
				set(v, Value.NOD, MathHelper.lerp(back, MathHelper.lerp(down, -0.12F, 0.18F), 0.0F));
				set(v, Value.TILT, 0.24F * back);
			}
			case WATCH, LOOKOUT -> {
				// A hand over the eyes, and the other one on whatever is there to lean on.
				float shade = now(t, 340.0F, a, 0.34F);
				if (activity == CampActivity.LOOKOUT) {
					main(v, -0.95F, 0.1F, 0.12F, -0.35F, 1.0F);
					add(v, Value.LEAN, 0.16F);
				}
				off(v, -2.25F, 0.55F, 0.05F, -1.25F, shade);
				add(v, Value.SWAY, 0.03F * wave(t, 210.0F, b));
				set(v, Value.NOD, 0.02F);
			}
			case PATROL -> {
				set(v, Value.ARMS, 0.1F);
				add(v, Value.SHAKE, 0.55F * wave(t, 120.0F, a));
			}
			case LISTEN -> {
				if (!low) {
					main(v, -0.88F, 0.78F, 0.0F, -0.6F, a > 0.35F ? 1.0F : 0.0F);
					off(v, -0.98F, 0.78F, 0.0F, -0.6F, a > 0.35F ? 1.0F : 0.0F);
				}
				float nod = now(t, 160.0F, b, 0.2F);
				add(v, Value.NOD, 0.14F * nod * wave(t, 13.0F, 0.0F));
				add(v, Value.SWAY, 0.035F * wave(t, 120.0F, c));
			}
		}
	}

	/** Holds up what they have found and has a good look at it. */
	private static void look(float[] v, float share, float t) {
		off(v, -1.5F + 0.05F * wave(t, 31.0F, 0.0F), 0.4F, 0.0F, -0.6F, share);
		mix(v, Value.NOD, 0.05F, share);
		mix(v, Value.SHAKE, 0.12F * wave(t, 43.0F, 0.0F), share);
		mix(v, Value.TILT, 0.2F, share);
		add(v, Value.LEAN, -0.16F * share);
	}
}
