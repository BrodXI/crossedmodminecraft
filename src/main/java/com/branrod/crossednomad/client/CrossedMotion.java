package com.branrod.crossednomad.client;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedSignal;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.RangedWeaponItem;
import net.minecraft.util.Arm;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How the Crossed move. Every frame the whole body is worked out from what the entity really does: ground covered, blows,
 * wounds, falls. Feet are placed first and the legs follow them, so a planted foot stays where it is. Purely visual.
 * <p>
 * Lengths are model pixels, angles radians, times ticks. Arms are given in the space of the torso and count inward and
 * outward from the body, so one pose serves either side.
 */
final class CrossedMotion {
	static final int HIP_X = 0, DROP = 1, PUSH = 2, LEAN = 3, TWIST = 4, SWAY = 5, NOD = 6, SHAKE = 7, TILT = 8, LOOK = 9;
	/** Four values each: raise, inward, outward, elbow. */
	static final int RIGHT_ARM = 10, LEFT_ARM = 14;
	/** Four values each: outward, up, ahead, and how far the heel is raised over the toes. */
	static final int RIGHT_FOOT = 18, LEFT_FOOT = 22;
	/** The whole body tipping over: how far to its right and to its back, and how far it is raised for that. */
	static final int TIP_X = 26, TIP_Z = 27, RAISE = 28;
	/** How far the jaw hangs open, and how far the shoulders are pulled up. */
	static final int JAW = 29, SHRUG = 30;
	/** The hips, turned on their own below the chest. */
	static final int HIP_LEAN = 31, HIP_TWIST = 32, HIP_SWAY = 33;
	/** Four values each: where the hand has hold of something, as a point of the model, and how firmly (0 is not at all). */
	static final int RIGHT_GRIP = 34, LEFT_GRIP = 38;
	/** How much the elbows hang below the grips instead of standing off to the sides. */
	static final int HANG = 42;
	static final int SIZE = 43;
	private static final float WAIST = 5.0F;
	/** As wide as a mouth goes. */
	private static final float SCREAM = 0.46F;

	private static final float HIP = 12.0F;
	private static final float TOE = -4.0F;
	private static final float HEEL = 2.0F;
	private static final float TAU = MathHelper.TAU;
	/** How high the ankle is above the sole, and the least it ever is from the hip. */
	private static final float ANKLE = 2.0F, FOLDED = 5.2F;
	/** The blow reaches its target this long after the damage arrives. */
	static final float CONTACT = 1.2F;
	static final float FOLLOW = 4.5F;
	static final float RECOVERED = 11.0F;
	static final float DEATH = 20.0F;
	/** What the game pulls everybody down with, in pixels a tick, and the farthest anybody leans into a bend. */
	private static final float GRAVITY = 1.28F, LEAN_IN = 0.40F;

	/** How far ahead of the middle of a boat its oars turn, and how fast a hand goes after one that jumped, in pixels and pixels a tick. */
	private static final float OAR_AHEAD = 3.0F, OAR_CATCH = 2.5F;

	private static final Map<Crossed, State> STATES = new WeakHashMap<>();

	private CrossedMotion() {
	}

	// ---------------------------------------------------------------- blows

	/** Lean, twist, sway, nod, right arm, left arm, drop, push, right foot ahead, left foot ahead: drawn back, landing, followed through. */
	private enum Blow {
		SLASH(new float[][] {
				{0.0F, 0.65F, -0.1F, 0.0F, -2.5F, -0.3F, 0.5F, -1.2F, -0.5F, 0.2F, 0.2F, -0.9F, 0.6F, -1.0F, -3.0F, 2.0F},
				{0.26F, -0.35F, 0.08F, 0.1F, -1.5F, 0.2F, 0.1F, -0.25F, 0.45F, 0.0F, 0.4F, -0.8F, 1.6F, 2.5F, -1.0F, 4.0F},
				{0.34F, -0.8F, 0.15F, 0.15F, -0.5F, 0.9F, 0.0F, -0.3F, 0.8F, 0.0F, 0.5F, -0.7F, 2.0F, 3.0F, 0.0F, 4.0F}}),
		CHOP(new float[][] {
				{-0.22F, 0.3F, 0.0F, -0.15F, -2.9F, 0.1F, 0.1F, -1.3F, -0.7F, 0.2F, 0.1F, -0.9F, 0.0F, -1.5F, -3.0F, 2.0F},
				{0.36F, -0.2F, 0.0F, 0.2F, -1.5F, 0.1F, 0.0F, -0.15F, 0.45F, 0.0F, 0.3F, -0.6F, 2.0F, 3.0F, -1.0F, 4.0F},
				{0.50F, -0.35F, 0.0F, 0.3F, -0.35F, 0.35F, 0.0F, -0.2F, 0.8F, 0.0F, 0.4F, -0.5F, 2.6F, 3.0F, 0.0F, 4.0F}}),
		THRUST(new float[][] {
				{0.1F, 0.75F, 0.0F, 0.0F, 0.8F, 0.0F, 0.15F, -1.7F, -1.0F, 0.3F, 0.0F, -0.5F, 1.5F, -1.5F, -3.0F, 2.0F},
				{0.28F, -0.45F, 0.0F, 0.0F, -1.55F, 0.05F, 0.0F, -0.05F, 0.6F, 0.0F, 0.4F, -1.0F, 1.8F, 4.0F, -2.0F, 5.0F},
				{0.30F, -0.55F, 0.05F, 0.05F, -1.35F, 0.2F, 0.0F, -0.3F, 0.7F, 0.0F, 0.45F, -0.9F, 2.0F, 3.6F, -2.0F, 5.0F}}),
		BACKHAND(new float[][] {
				{0.15F, -0.7F, 0.0F, 0.0F, -1.3F, 1.1F, 0.0F, -1.3F, 0.35F, 0.0F, 0.3F, -0.6F, 1.0F, -0.5F, 2.0F, -2.0F},
				{0.18F, 0.35F, 0.0F, 0.0F, -1.5F, -0.35F, 0.1F, -0.2F, 0.1F, 0.05F, 0.1F, -1.0F, 1.2F, 2.0F, 4.0F, -1.0F},
				{0.12F, 0.75F, 0.0F, 0.0F, -1.2F, -0.9F, 0.3F, -0.3F, 0.45F, 0.0F, 0.0F, -0.9F, 1.0F, 2.0F, 4.0F, 0.0F}}),
		SMASH(new float[][] {
				{-0.3F, 0.0F, 0.0F, -0.25F, -2.9F, 0.25F, 0.0F, -0.9F, -2.9F, 0.25F, 0.0F, -0.9F, 0.0F, -1.5F, -2.0F, 1.0F},
				{0.40F, 0.0F, 0.0F, 0.15F, -1.45F, 0.3F, 0.0F, -0.15F, -1.45F, 0.3F, 0.0F, -0.15F, 2.2F, 3.0F, 0.0F, 4.0F},
				{0.55F, 0.0F, 0.0F, 0.2F, -0.6F, 0.3F, 0.0F, -0.2F, -0.6F, 0.3F, 0.0F, -0.2F, 3.0F, 3.0F, 0.0F, 4.0F}}),
		LUNGE(new float[][] {
				{0.15F, 0.1F, 0.0F, -0.1F, 0.8F, 0.0F, 0.3F, -1.4F, 0.8F, 0.0F, 0.3F, -1.4F, 2.4F, -1.5F, -2.0F, 1.0F},
				{0.36F, 0.0F, 0.0F, -0.2F, -1.6F, 0.12F, 0.0F, -0.1F, 0.55F, 0.0F, 0.3F, -0.9F, 1.5F, 4.5F, -2.0F, 5.0F},
				{0.26F, 0.25F, 0.05F, -0.1F, -1.25F, 0.5F, 0.0F, -0.9F, 0.75F, 0.0F, 0.3F, -0.8F, 1.8F, 2.5F, -2.0F, 5.0F}}),
		UPPERCUT(new float[][] {
				{0.30F, 0.55F, -0.15F, -0.1F, 0.8F, 0.0F, 0.3F, -0.7F, -0.7F, 0.4F, 0.0F, -1.4F, 3.0F, 0.0F, -3.0F, 2.0F},
				{0.05F, -0.4F, 0.1F, -0.1F, -1.4F, 0.3F, 0.0F, -1.2F, 0.45F, 0.0F, 0.4F, -1.0F, 0.5F, 2.5F, -1.0F, 3.0F},
				{-0.15F, -0.6F, 0.1F, -0.25F, -2.5F, 0.4F, 0.0F, -0.8F, 0.65F, 0.0F, 0.5F, -0.9F, 0.0F, 2.5F, 0.0F, 3.0F}}),
		/** Work, not rage: at a door, a wall, a carving. */
		HACK(new float[][] {
				{0.05F, 0.3F, 0.0F, 0.0F, -2.3F, 0.0F, 0.15F, -1.1F, -0.2F, 0.0F, 0.15F, -0.7F, 0.4F, 0.0F, -2.0F, 1.5F},
				{0.18F, -0.2F, 0.0F, 0.05F, -1.35F, 0.15F, 0.0F, -0.2F, 0.35F, 0.0F, 0.15F, -0.7F, 0.9F, 1.0F, -2.0F, 1.5F},
				{0.20F, -0.25F, 0.0F, 0.08F, -1.05F, 0.25F, 0.0F, -0.35F, 0.45F, 0.0F, 0.15F, -0.7F, 0.9F, 1.0F, -2.0F, 1.5F}}),
		/** An arm heaved up out of the water and brought down on whoever swims ahead. */
		WATER_SMASH(new float[][] {
				{-0.20F, 0.75F, 0.0F, -1.05F, 0.55F, 0.0F, 1.9F, -1.3F, -0.5F, 0.0F, 2.4F, -0.3F, 0.0F, 0.0F, 0.0F, 0.0F},
				{0.10F, -0.25F, 0.0F, -0.95F, -0.35F, 0.0F, 2.95F, -0.1F, -0.6F, 0.0F, 0.9F, -0.9F, 0.0F, 0.0F, 0.0F, 0.0F},
				{0.20F, -0.55F, 0.0F, -0.90F, -1.1F, 0.0F, 2.2F, -0.4F, -0.2F, 0.0F, 0.4F, -0.6F, 0.0F, 0.0F, 0.0F, 0.0F}}),
		/** From the ribs straight ahead. */
		WATER_STAB(new float[][] {
				{0.05F, 0.70F, 0.0F, -1.00F, 0.3F, 0.0F, 0.5F, -2.1F, -0.2F, 0.0F, 2.8F, -0.1F, 0.0F, 0.0F, 0.0F, 0.0F},
				{-0.05F, -0.45F, 0.0F, -0.95F, -0.15F, 0.0F, 3.0F, 0.0F, -0.5F, 0.0F, 0.7F, -0.8F, 0.0F, 0.0F, 0.0F, 0.0F},
				{0.0F, -0.50F, 0.0F, -0.95F, -0.3F, 0.0F, 2.75F, -0.3F, -0.4F, 0.0F, 0.6F, -0.7F, 0.0F, 0.0F, 0.0F, 0.0F}}),
		/** Wide round from the side, across in front of the face. */
		WATER_HOOK(new float[][] {
				{0.0F, 0.50F, 0.12F, -0.95F, 0.15F, 0.0F, 1.5F, -0.5F, -0.3F, 0.0F, 2.3F, -0.5F, 0.0F, 0.0F, 0.0F, 0.0F},
				{0.05F, -0.35F, -0.05F, -0.95F, -0.35F, 0.0F, 2.7F, -0.35F, -0.5F, 0.0F, 1.2F, -0.8F, 0.0F, 0.0F, 0.0F, 0.0F},
				{0.10F, -0.75F, -0.12F, -0.90F, -0.6F, 0.0F, 3.5F, -0.6F, -0.3F, 0.0F, 0.7F, -0.7F, 0.0F, 0.0F, 0.0F, 0.0F}}),
		/** Both hands shoot out, close and drag the catch in. */
		WATER_GRAB(new float[][] {
				{0.20F, 0.10F, 0.0F, -1.10F, -0.5F, 0.0F, 1.1F, -1.9F, -0.5F, 0.0F, 1.1F, -1.9F, 0.0F, 0.0F, 0.0F, 0.0F},
				{-0.12F, 0.0F, 0.0F, -0.95F, -0.2F, 0.0F, 2.9F, -0.05F, -0.2F, 0.0F, 2.9F, -0.05F, 0.0F, 0.0F, 0.0F, 0.0F},
				{0.05F, 0.20F, 0.0F, -1.00F, -0.7F, 0.0F, 2.4F, -1.2F, -0.7F, 0.0F, 2.5F, -1.1F, 0.0F, 0.0F, 0.0F, 0.0F}});

		private final float[][] keys = new float[3][];

		Blow(float[][] keys) {
			for (int k = 0; k < 3; k++) {
				float[] in = keys[k];
				float[] out = new float[SIZE];
				System.arraycopy(in, 0, out, LEAN, 4);
				System.arraycopy(in, 4, out, RIGHT_ARM, 8);
				out[DROP] = in[12];
				out[PUSH] = in[13];
				out[RIGHT_FOOT + 2] = in[14];
				out[LEFT_FOOT + 2] = in[15];
				out[RIGHT_FOOT] = out[LEFT_FOOT] = 0.6F;
				// Lying in the water they look ahead along the body, as in the stroke.
				out[LOOK] = in[3] < -0.8F ? 0.35F : 1.0F;
				// Breath in, scream, teeth.
				out[JAW] = k == 0 ? 0.12F : k == 1 ? SCREAM : 0.22F;
				out[SHRUG] = k == 0 ? 0.9F : 0.0F;
				this.keys[k] = out;
			}
		}
	}

	private static final Blow[] ARMED = {Blow.SLASH, Blow.CHOP, Blow.BACKHAND, Blow.THRUST, Blow.SMASH, Blow.UPPERCUT};
	private static final Blow[] BARE = {Blow.SLASH, Blow.LUNGE, Blow.UPPERCUT, Blow.CHOP, Blow.SMASH, Blow.BACKHAND};

	/** For whoever lies in the water: the victim is ahead of the head, not in front of the chest. */
	private static final Blow[] ARMED_SWIMMING = {Blow.WATER_SMASH, Blow.WATER_STAB, Blow.WATER_HOOK};
	private static final Blow[] BARE_SWIMMING = {Blow.WATER_GRAB, Blow.WATER_SMASH, Blow.WATER_HOOK};

	/**
	 * One round of an arm in the water in equal steps: raise, out, elbow. It goes in ahead of the head at the first. Up at the
	 * side and not over the back, because there the elbow can stay high and the hand hang down to the water.
	 */
	private static final float[][] CRAWL = {
			{-0.10F, 2.80F, -0.30F}, {-0.05F, 3.00F, -0.05F}, {-0.15F, 2.95F, -0.10F}, {-0.50F, 2.60F, -0.70F},
			{-1.05F, 1.90F, -1.20F}, {-1.15F, 1.10F, -1.25F}, {-0.55F, 0.45F, -0.65F}, {0.20F, 0.15F, -0.15F},
			{0.50F, 0.60F, -1.10F}, {0.45F, 1.30F, -1.75F}, {0.35F, 2.00F, -1.60F}, {0.10F, 2.55F, -0.90F}};

	private static final Quaternionf STRAIGHT = new Quaternionf();

	/** Everything above the hips that has weight. */
	private static final int[] SPRUNG = {LEAN, TWIST, SWAY, NOD, SHAKE, TILT, RIGHT_ARM, RIGHT_ARM + 1, RIGHT_ARM + 2, RIGHT_ARM + 3,
			LEFT_ARM, LEFT_ARM + 1, LEFT_ARM + 2, LEFT_ARM + 3};

	// ---------------------------------------------------------------- one body

	/** How high the ground is at a point to the right and to the front of the body, seen from its feet. All in model pixels. */
	interface Soil {
		/** Too high to look over, and nothing within reach below. */
		float WALL = 99.0F, NOTHING = -99.0F;

		float at(float right, float front);
	}

	/** What an entity does this frame. Filled in from the game, or by a test. */
	static final class Input {
		/** Render age, the ground covered since the last frame to the body's front and right in blocks, and its height. */
		float age;
		double front, right, height;
		float turned;
		boolean attacking, windingUp, swinging, ground, water, climbing, riding, sneaking;
		int swingTicks;
		float swim;
		/** Degrees the game lays the body forward for swimming, walls already taken into account. */
		float tilt;
		/** Half the height of the standing body in blocks: a leaning one turns about that point. */
		float middle = 0.975F;
		/** Set when the bank ahead was looked for: how far the edge is from the middle of the body and above the feet, for each hand. NaN is none. */
		boolean felt;
		final float[] edgeFront = {Float.NaN, Float.NaN}, edgeUp = {Float.NaN, Float.NaN};
		/** Blocks from the middle of the body to the near side of whoever is right ahead of it; NaN is nobody. */
		float victim = Float.NaN;
		/** Whether there is still water a whole block below the feet, and how high it stands above them, in blocks. */
		boolean deep;
		float depth;
		float hurt;
		/** Where the last blow came from, seen from the body; length 0 when unknown. */
		float fromFront, fromRight;
		/** Where it met the body: from the soles (0) to the crown (1), and from its left side (-1) to its right (1). NaN when unknown. */
		float hitUp = Float.NaN, hitAside;
		/** What is left of its life, 1 for all of it. */
		float life = 1.0F;
		/** Something low to get over, looked for as they jump: its near and far edge ahead of the body and its top above the feet, in blocks. */
		float barFront = Float.NaN, barBack, barUp;
		/** The sign it gave last, and where that points, in radians to the right of the body and up. */
		int signal;
		float signalRight, signalUp;
		/** How far ahead of the middle of the body the window is, in blocks. */
		float glass = 0.8F;
		/** Ticks since death, or below 0. */
		float death = -1.0F;
		boolean armed, ranged, leftHanded;
		/** In a boat, at the oars or not. */
		boolean afloat;
		/** Set for whoever sits at the oars of a boat: the grip of each oar as seen from the feet (right, up, front, in model pixels), right hand first. */
		Vector3f[] oars;
		/** How far each grip is pushed to the front (1) or drawn to the chest (-1). */
		final float[] pushed = new float[2];
		/** The ground round about; null when nobody is near enough to see where the boots go, or it was not looked for. */
		Soil soil;
		/** Somebody else animates blows and gaits on top. */
		boolean brute;
		float size = 1.0F;
	}

	static final class State {
		final long seed;
		final float a, b, c, d, e, f;
		final float[] now = new float[SIZE];
		private final float[] layer = new float[SIZE];
		private final float[] other = new float[SIZE];
		private float lastAge = Float.NaN;
		private double lastX, lastY, lastZ;
		private float lastYaw;
		float speed;
		private float forward = 1.0F, sideways;
		private float turning;
		private float accelerating;
		/** Its feet are on the ground, and must stay above it. */
		boolean standing;
		private float rise;
		private float steadyRise;
		private float climbed;
		float phase;
		/** Free water ahead of or behind the middle of a swimmer, whichever is less, in blocks. */
		private float room = 9.0F;
		/** How far they lie in the water. */
		private float swim;
		/** Rounds of the arms in the water. */
		float stroke;
		/** Degrees the whole body leans forward. */
		float tilt;
		/** Model pixels the body is drawn behind its real place, so that the head of a level one is not inside whoever it strikes. */
		float back;
		/** On the way out of the water: how much of the pose that is, and whether the feet are over the edge already. */
		float out;
		private boolean leaving, ashore;
		private float stood, idle, hauled, pivot, trailing;
		/** How far below their feet the bank is, 0 or less: the game hops higher than it, and calls them landed before they are down. */
		private float beyond;
		/** How far below its real place the body is drawn while it presses itself up, 0 or less, and for how long the palms have borne it. */
		private float press, borne, last = 99.0F;
		/** With the edge this high above the boots the arms are straight and the shoulders right above it. */
		private static final float REACHED = 12.0F;
		/** How much the hands of a wader rest on the bank they stand before. */
		private float touch;
		/** The edge of the bank for each hand, seen from the feet. It stays where it is in the world. Model pixels, as all of these. */
		private final float[] edgeFront = {Float.NaN, Float.NaN}, edgeUp = {Float.NaN, Float.NaN};
		/** Where a hand has hold. */
		private final float[] gripRight = new float[2], gripFront = new float[2], gripUp = new float[2], grip = new float[2];
		private final boolean[] holds = new boolean[2];
		float moving, alert, air, tread, climb, ride, sneak, aim, sunk;
		/** In a boat weapons and shields are put away until there is somebody to use them on: the next bench is too near. */
		boolean stowed;
		/** Sits behind the one at the oars. */
		float behind;
		/** Sits at the oars, with each hand on its way after the grip. */
		float row;
		private final Vector3f[] oar = {new Vector3f(), new Vector3f()};
		private final float[] pushed = new float[2];
		/** Walks on the bottom of shallow water: how far below its real place it is drawn for that, and how much of the legs is under water. */
		boolean wading;
		float bottom, wet;
		/** Ticks since the game threw them up out of the water. */
		private float thrown;
		private float airTime;
		private float level = 9.0F;
		private boolean leading;
		private float fallSpeed;
		private float landed = 99.0F, landing;
		/** The planned steps bend the knees for a landing themselves. */
		private boolean caught;
		private float noticed = 99.0F;
		private boolean wasAttacking;
		private boolean wasSwinging;
		private int lastSwingTicks;
		private float wind;
		private float struck = 99.0F;
		private float struckFrom;
		private Blow blow;
		private boolean mirrored;
		private int blows;
		private float hit = 99.0F, hitFront, hitRight;
		private float lastHurt;
		private float aimed = 999.0F;
		private int fall = -1;
		private float fallFront, fallRight;
		private final float[] dying = new float[SIZE];
		/** What the upper body really does: it is pulled after the pose, comes late and swings past it. */
		final float[] flesh = new float[SPRUNG.length];
		private final float[] pull = new float[SPRUNG.length];
		/** Where the boots really are, to the right and to the front of the body in model pixels, and where a stepping one left the ground. */
		private final float[] footRight = new float[2], footFront = new float[2], leftRight = new float[2], leftFront = new float[2];
		/** Where a step is going. Settled more and more the nearer the boot is to the ground. */
		private final float[] goalRight = new float[2], goalFront = new float[2];
		/** How far a step has got, or -1 for a boot that stands. */
		private final float[] step = {-1.0F, -1.0F};
		private final float[] heel = new float[2];
		/** How high the ground is below each boot, seen from the feet of the entity, where a stepping one left it and where it is going. */
		final float[] footUp = new float[2];
		private final float[] leftUp = new float[2], goalUp = new float[2];
		/** How much of a step goes up (1 is a big one) or down (-1). */
		private final float[] steep = new float[2];
		/** The foothold a boot is meant for: it stays where it is in the world. Rough when it is not simply the level ground ahead. */
		private final float[] aimRight = new float[2], aimFront = new float[2], aimUp = new float[2];
		private final boolean[] rough = new boolean[2];
		private final int[] sought = {Integer.MIN_VALUE, Integer.MIN_VALUE};
		/** How far a boot is kept back from the edge of a step. */
		private final float[] held = new float[2];
		private Soil soil;
		/** The ground along the way they go, from a little behind them, and how far they have come since it was looked at. */
		private final float[] probe = new float[PROBES];
		private float probeWay;
		private int probed = Integer.MIN_VALUE;
		private boolean known;
		/** How far the body is drawn above its real place, so that it goes evenly over uneven ground. */
		float heave;
		/** The slope they are on, up or down. */
		float grade;
		/** The game lets them hop up or drop down a step; they take it with their legs. */
		boolean hopping;
		private boolean upward;
		private float hopped;
		/**
		 * Over edges the steps are planned one by one, see {@link #pace}. The boot that comes down next, where the last one was set
		 * down (along the way they go, and how high) and how long that step takes.
		 */
		boolean gait;
		private int lead;
		private float base, baseUp, brink = 99.0F, climbed16, before16, stepTime, stepAge;
		private boolean lands;
		/** Since the boots were set down anew, after nobody had seen the body for a while. */
		private float unseen = 99.0F;
		/** How high the hips are above the feet of the entity, and how fast they move up in the world. Kept in every gait, so that one can take over from another. */
		private float hips = HIP, hipSpeed;
		/** How fast each boot in the air moves along the way, seen from the body. */
		private final float[] swift = new float[2];
		/** The next edges along the way, and how high it is behind each. The first one is what they stand on. */
		private final float[] edgeAt = new float[EDGES], treadUp = new float[EDGES + 1];
		private int edges;
		private float weight;
		/** How much the leg that reaches down shows in the hips, on which side, and how near the ground is. */
		private float dip, dipSide = 1.0F, nearing;
		/** How far the hips may come down without the upper knee in the way. */
		private float bent = 9.0F;
		/** How hard the upper leg has to push, and which one it is: 1 right, -1 left. */
		private float work, workSide = 1.0F;
		private boolean striding;
		private float lastPhase;
		private final float[] home = {0.6F, 0.0F, 0.6F, 0.0F};
		private float ticks;
		private float give;
		/** How far the hips are shifted to be above the boots. */
		private float over;
		/** Its speed to the right and to the front in the frame of the body, and how far it leans into a bend to the right for it. */
		private float fastRight, fastFront;
		float corner;
		private float hitUp = 0.65F, hitAside, hitForce, life = 1.0F, lifeBefore = 1.0F;
		/** On the way over something low: how much of the pose that is, its edges and top as seen from the feet, and the hand on it. */
		float vault;
		private boolean vaulting;
		private float vaulted, barFront, barBack, barUp, barHigh, barGrip;
		private int vaultHand;
		private int signal;
		private CrossedSignal sign = CrossedSignal.NONE;
		private float signed = 999.0F, signRight, signUp;
		/** Where the arms were when one sign cut off another, and how much of that is left. */
		private final float[] kept = new float[8];
		private float cut;
		/** Face against a window, and how far away that is. */
		float peek;
		/** Has something to show the others, and no thought for its own fits meanwhile. */
		float meant;
		private float glass;
		/** The eyes are shut in this frame. */
		boolean blink;

		State(long seed) {
			this.seed = mixed(seed);
			this.a = share(1);
			this.b = share(2);
			this.c = share(3);
			this.d = share(4);
			this.e = share(5);
			this.f = share(6);
			this.phase = share(7);
			this.blows = (int) (share(8) * 5.0F);
		}

		/** The same number between 0 and 1 for the same body and question. */
		private float share(long question) { return (mixed(this.seed + question * 0x9E3779B97F4A7C15L) >>> 40) / (float) (1 << 24); }

		/** The longest piece of time that a step is worked out in, in ticks. */
		private static final float PIECE = 0.5F;
		/** After a longer gap than this nobody knows where the boots were: they are simply set down where the body is now. */
		private static final float MISSED = 6.0F;

		/**
		 * A game that stutters, or somebody who was out of sight for a moment, leaves whole steps between two pictures. They are gone
		 * through piece by piece, as if nothing had been missed: in one go the hips would be thrown far past where they belong.
		 */
		void advance(Input in) {
			// The boat covers the ground, not their legs.
			if (in.riding) { in.front = in.right = in.height = in.turned = 0.0F; }
			float ticks = in.age - this.lastAge;
			int pieces = in.soil != null && ticks > 1.01F && ticks <= MISSED ? MathHelper.ceil(ticks / PIECE) : 1;
			if (pieces == 1) {
				move(in);
				return;
			}
			float age = in.age, turned = in.turned;
			double front = in.front, right = in.right, height = in.height;
			Soil soil = in.soil;
			in.front /= pieces;
			in.right /= pieces;
			in.height /= pieces;
			in.turned /= pieces;
			float unit = 16.0F / in.size;
			for (int piece = 1; piece <= pieces; piece++) {
				float left = 1.0F - (float) piece / pieces;
				in.age = piece == pieces ? age : age - ticks * left;
				float aside = (float) right * left * unit, ahead = (float) front * left * unit, up = (float) height * left * unit;
				in.soil = (toRight, toFront) -> {
					float high = soil.at(toRight - aside, toFront - ahead);
					return high == Soil.WALL || high == Soil.NOTHING ? high : high + up;
				};
				move(in);
			}
			in.front = front;
			in.right = right;
			in.height = height;
			in.turned = turned;
			in.soil = soil;
		}

		private void move(Input in) {
			float ticks = in.age - this.lastAge;
			this.lastAge = in.age;
			boolean fresh = !(ticks >= 0.0F && ticks <= 20.0F);
			if (fresh) { ticks = 0.0F; }
			this.ticks = ticks;
			float covered = (float) Math.hypot(in.front, in.right) * 16.0F / in.size;
			if (ticks > 0.0F) {
				float now = covered / ticks;
				// A teleport is not a stride.
				if (now > 24.0F) { now = this.speed; covered = 0.0F; }
				// Held up for a moment by the step they are taking.
				if ((this.hopping || this.gait) && now < this.speed) { now = MathHelper.lerp(0.8F, now, this.speed); }
				float ease = 1.0F - (float) Math.exp(-0.45F * ticks);
				float before = this.speed;
				this.speed += (now - this.speed) * ease;
				this.accelerating = (this.speed - before) / ticks;
				if (covered > 0.02F * ticks) {
					float length = (float) Math.hypot(in.front, in.right);
					this.forward += ((float) in.front / length - this.forward) * ease;
					this.sideways += ((float) in.right / length - this.sideways) * ease;
				}
				this.turning += (Math.abs(in.turned) / ticks - this.turning) * ease;
				corner(in, ticks, covered > 0.0F);
				float up = (float) in.height / ticks;
				this.level = Math.abs(up) < 0.004F ? this.level + ticks : 0.0F;
				boolean steady = !in.ground && !in.water && up > 0.09F && up < 0.26F && Math.abs(up - this.rise) < 0.035F;
				this.steadyRise = steady ? this.steadyRise + ticks : Math.max(0.0F, this.steadyRise - 0.6F * ticks);
				this.rise += (up - this.rise) * (1.0F - (float) Math.exp(-1.2F * ticks));
			}
			boolean dead = in.death >= 0.0F;
			leave(in, ticks, fresh);
			boolean ground = in.ground;
			double height = in.height;
			Soil soil = in.soil;
			wade(in, ticks, fresh, dead);
			boolean climbing = in.climbing || this.steadyRise > 3.0F && !this.leaving && !this.hopping && !this.gait;
			float drawn = this.heave;
			boolean lost = fresh || ticks > MISSED;
			terrain(in, ticks, lost, climbing || dead);
			// A body without a mind never reports the ground it stands on; whoever neither rises nor falls is not in the air.
			boolean aloft = !in.ground && this.level < 4.0F && !in.water && !in.riding && !climbing && in.swim <= 0.0F && !this.hopping && !this.gait;
			if (aloft) {
				if (this.air <= 0.0F) { this.leading = this.phase < 0.5F; }
				this.airTime += ticks;
				this.fallSpeed = Math.max(this.fallSpeed, -this.rise);
			} else {
				if (in.ground && this.airTime > 3.0F && this.fallSpeed > 0.15F) {
					this.landed = 0.0F;
					this.landing = MathHelper.clamp(this.fallSpeed / 0.7F, 0.25F, 1.3F);
					this.caught = false;
				}
				this.airTime = 0.0F;
				this.fallSpeed = 0.0F;
			}
			this.landed += ticks;
			vault(in, ticks, fresh || dead || in.water || in.riding || climbing);
			heed(in, ticks, fresh);
			this.climbed += (float) Math.abs(in.height) * 16.0F / in.size;
			this.moving = to(this.moving, this.speed > 0.12F ? ramp(this.speed, 0.1F, 0.6F) : 0.0F, 0.4F, ticks, fresh);
			this.alert = to(this.alert, in.attacking || in.windingUp ? 1.0F : 0.0F, in.attacking ? 0.35F : 0.1F, ticks, fresh);
			this.air = to(this.air, aloft && this.airTime > 1.5F ? 1.0F : 0.0F, 0.5F, ticks, fresh);
			this.sunk = to(this.sunk, in.deep ? 1.0F : 0.0F, 0.12F, ticks, fresh);
			this.tread = to(this.tread, in.water && !in.ground && !in.riding && !this.wading ? 1.0F : 0.0F, this.wading ? 0.4F : 0.2F, ticks, fresh);
			this.climb = to(this.climb, climbing && !in.ground ? 1.0F : 0.0F, 0.4F, ticks, fresh);
			this.ride = to(this.ride, in.riding ? 1.0F : 0.0F, 0.4F, ticks, fresh);
			oars(in, ticks, fresh);
			this.behind = to(this.behind, in.afloat && in.oars == null ? 1.0F : 0.0F, 0.35F, ticks, fresh);
			this.sneak = to(this.sneak, in.sneaking ? 1.0F : 0.0F, 0.3F, ticks, fresh);

			if (in.attacking && !this.wasAttacking && !fresh) { this.noticed = -3.0F * this.d; } else { this.noticed += ticks; }
			this.wasAttacking = in.attacking;
			this.swim = in.swim * (1.0F - this.out);
			// They come as close as on land, but lying they are a whole length longer to the front. The hands still reach.
			float over = Float.isNaN(in.victim) || dead ? 0.0F : MathHelper.clamp(HEAD - in.victim * 16.0F / in.size, 0.0F, Math.max(0.0F, 16.0F * this.room / in.size - HEAD));
			this.back = to(this.back, over * this.swim, 0.5F, ticks, fresh);
			strike(in, ticks, fresh);
			if (in.hurt > this.lastHurt && !fresh && !dead) {
				this.hit = 0.0F;
				float length = (float) Math.hypot(in.fromFront, in.fromRight);
				float angle = TAU * share(100 + (long) in.age);
				this.hitFront = length > 0.01F ? in.fromFront / length : MathHelper.cos(angle);
				this.hitRight = length > 0.01F ? in.fromRight / length : MathHelper.sin(angle);
				this.hitUp = Float.isNaN(in.hitUp) ? 0.65F : MathHelper.clamp(in.hitUp, 0.0F, 1.0F);
				this.hitAside = Float.isNaN(in.hitUp) ? 0.0F : MathHelper.clamp(in.hitAside, -1.0F, 1.0F);
				this.lifeBefore = this.life;
				this.hitForce = 0.0F;
			} else {
				this.hit += ticks;
			}
			// A third of all they have at once is as bad as it gets. The loss may be known a moment after the blow.
			if (this.hit < 2.5F) { this.hitForce = Math.max(this.hitForce, MathHelper.clamp((this.lifeBefore - in.life) / 0.33F, 0.0F, 1.0F)); }
			this.life = in.life;
			this.lastHurt = in.hurt;

			// Off the ground there is nothing to stand on. The clock of the strides runs on all the same.
			boolean off = in.riding || in.swim > 0.0F || this.air > 0.6F || this.climb > 0.6F || this.tread > 0.6F;
			if (!off && !this.striding && this.speed > 0.45F) {
				// Off with the foot that is in the air already, or else the one farther behind.
				boolean first = this.step[0] >= 0.0F || this.step[1] < 0.0F && behind(0) >= behind(1);
				this.phase = first ? stance() : MathHelper.fractionalPart(stance() + 0.5F);
			}
			this.striding = !off && this.speed > (this.striding ? 0.3F : 0.45F);
			this.lastPhase = this.phase;
			// Uphill the way is longer than it looks from above.
			float steps = this.soil == null ? 0.0F : 0.8F * Math.min(6.0F * ticks, Math.abs((float) in.height * 16.0F / in.size + this.heave - drawn));
			if (!this.gait) { this.phase = MathHelper.fractionalPart(this.phase + (covered + steps) / (reach() / stance())); }
			tread(in, off, covered, ticks, lost);
			if (in.swim > 0.0F) {
				// A chase through water covers about 2.9 px a tick: a round in 13 ticks, a good 2 blocks long. Hardly moving they still paddle.
				float pace = (float) Math.hypot(this.speed, 16.0F * this.rise / in.size);
				this.stroke = MathHelper.fractionalPart(this.stroke + ticks * (0.92F + 0.16F * this.d) * Math.min(0.09F, 0.024F + 0.0175F * pace));
			}

			pose(in);
			// The hips take part of whatever the back does, and take it at once; the chest comes after.
			this.now[HIP_LEAN] += 0.45F * this.now[LEAN];
			this.now[HIP_TWIST] += 0.35F * this.now[TWIST];
			this.now[HIP_SWAY] += 0.35F * this.now[SWAY];
			if (!dead) { follow(ticks, fresh); }
			if (!dead && (this.out > 0.0F || this.touch > 0.01F)) { holdOn(this.now); }
			if (!dead && this.vault > 0.0F) { holdBar(this.now); }
			if (!dead && this.peek > 0.0F) { holdGlass(this.now); }
			if (!dead && this.row > 0.0F) { holdOars(this.now); }
			this.stowed = in.afloat && !dead && blowWeight() + this.aim < 0.5F;
			this.blink = dead ? in.death > 13.0F && this.a > 0.35F : blinks(in.age) || this.hit < 3.5F;
			this.standing = !dead && (this.out <= 0.0F || this.ashore) && this.air < 0.5F && this.climb < 0.5F && this.tread < 0.5F && this.ride < 0.5F && in.swim <= 0.0F;
			if (dead) { die(in); } else { this.fall = -1; }
			in.ground = ground;
			in.height = height;
			in.soil = soil;
		}

		/** Deeper than this nobody wades: it would come up to the neck. And so far off the bottom the game lifts whoever bobs in there. */
		private static final float NECK = 25.0F, BOBS = 18.0F, THROWN = 34.0F;

		/**
		 * The game lets nobody stand in water: they bob up and down in it, however shallow it is. Whoever can reach the bottom is
		 * drawn walking on it. From here on the ground below the water is simply the ground, so they step down into it, stride
		 * through it and stand in it as they do on land. At a bank the game throws them out of the water, higher than the bank, and
		 * sets them down with no more than an elbow over its edge: until the middle of the body is over the bank they still go by the
		 * ground below them, and then take it with one step.
		 */
		private void wade(Input in, float ticks, boolean fresh, boolean dead) {
			float unit = 16.0F / in.size;
			float below = 0.0F;
			this.thrown = in.water ? 0.0F : this.thrown + ticks;
			boolean out = !in.water && this.wading && !fresh && (in.ground || this.thrown < 16.0F);
			boolean able = (in.water || out) && in.soil != null && !dead && !in.riding && !in.climbing && !in.brute && in.swim < 0.5F && !this.leaving;
			if (able) {
				float high = in.soil.at(0.0F, 0.0F);
				below = Math.max(0.0F, -high);
				able = high < STEP && (out ? below < (this.thrown < 16.0F ? THROWN : STEP) && (below > 3.0F || !in.ground) : below < BOBS && in.depth * unit + below < NECK);
			}
			this.wading = able;
			float before = this.bottom;
			if (!in.water && !able && before > 0.0F && !fresh && in.soil != null && !dead && !in.riding && !in.climbing) {
				// Out of the water they go on from where they are drawn, as over any other step.
				this.bottom = 0.0F;
				this.wet = to(this.wet, 0.0F, 0.35F, ticks, false);
				in.height += before / unit;
				return;
			}
			float want = able ? below : 0.0F;
			this.bottom = fresh ? want : MathHelper.clamp(want, before - (able ? 6.0F : 1.6F) * ticks, before + (out ? 6.0F : 3.0F) * ticks);
			this.wet = to(this.wet, in.water && able ? ramp(in.depth * unit + this.bottom, 3.0F, 13.0F) : 0.0F, 0.35F, ticks, fresh);
			if (!able) { return; }
			float drawn = this.bottom;
			Soil soil = in.soil;
			in.soil = (right, front) -> {
				float high = soil.at(right, front);
				return high == Soil.WALL || high == Soil.NOTHING ? high : high + drawn;
			};
			in.height -= (drawn - before) / unit;
			in.ground = below - drawn < 3.0F;
		}

		private void strike(Input in, float ticks, boolean fresh) {
			boolean begins = !fresh && in.swinging && (!this.wasSwinging || in.swingTicks < this.lastSwingTicks);
			this.wasSwinging = in.swinging;
			this.lastSwingTicks = in.swingTicks;
			this.struck += ticks;
			this.aimed += ticks;
			if (in.ranged) {
				this.blow = null;
				this.wind = 0.0F;
				if (begins) { this.aimed = 0.0F; }
				this.aim = to(this.aim, in.windingUp || this.aimed < 45.0F ? 1.0F : 0.0F, 0.3F, ticks, fresh);
				return;
			}
			this.aim = to(this.aim, 0.0F, 0.3F, ticks, fresh);
			if (in.brute && this.swim < 0.5F && !(this.blow != null && this.swim > 0.0F)) {
				// On land he has his own.
				this.blow = null;
				return;
			}
			boolean busy = this.blow != null && this.struck < RECOVERED;
			if (begins) {
				if (this.blow == null || this.struck < 99.0F && this.wind <= 0.0F) { choose(in); }
				this.struckFrom = this.wind;
				this.struck = 0.0F;
				this.wind = 0.0F;
			} else if (in.windingUp && (!busy || this.struck > FOLLOW + 1.5F)) {
				if (this.wind <= 0.0F) { choose(in); this.struck = 99.0F; }
				this.wind = Math.min(1.0F, this.wind + ticks / 5.0F);
			} else if (this.wind > 0.0F) {
				// Out of reach again.
				this.wind = Math.max(0.0F, this.wind - ticks / 7.0F);
			} else if (!busy) {
				this.blow = null;
			}
		}

		/** Never the same blow twice running, and bare hands take turns. */
		private void choose(Input in) {
			Blow last = this.blow;
			this.blows++;
			boolean swims = this.swim > 0.5F;
			if (!swims && !in.attacking && !in.windingUp) {
				this.blow = Blow.HACK;
				this.mirrored = in.leftHanded;
				return;
			}
			Blow[] all = swims ? in.armed ? ARMED_SWIMMING : BARE_SWIMMING : in.armed ? ARMED : BARE;
			int pick = (int) (share(200 + this.blows) * all.length) % all.length;
			this.blow = all[pick] == last ? all[(pick + 1) % all.length] : all[pick];
			this.mirrored = in.armed ? in.leftHanded : this.blows % 2 == 0;
		}

		float blowWeight() {
			if (this.blow == null) { return 0.0F; }
			if (this.struck >= 99.0F || this.wind > 0.0F) { return smooth(this.wind); }
			return this.struck < FOLLOW ? Math.max(smooth(this.struckFrom), ramp(this.struck, 0.0F, 0.7F))
					: 1.0F - smooth(ramp(this.struck, FOLLOW, RECOVERED));
		}

		/** Weight and slack: a spring on every joint above the hips. The feet stay exact. */
		private void follow(float ticks, boolean fresh) {
			// A blow is all muscle.
			boolean hard = this.blow != null && this.struck < FOLLOW && this.wind <= 0.0F;
			// Nor does anybody choose how fast a blow throws them.
			float thrown = 1.0F + 0.8F * (1.0F - ramp(this.hit, 1.5F, 4.0F));
			for (int i = 0; i < SPRUNG.length; i++) {
				int at = SPRUNG[i];
				float aim = this.now[at];
				// A spring never gets rid of a value that is no number by itself, and the part would stay invisible.
				if (fresh || !Float.isFinite(this.flesh[i] + this.pull[i])) {
					this.flesh[i] = aim;
					this.pull[i] = 0.0F;
					continue;
				}
				boolean head = at >= NOD && at <= TILT;
				boolean loose = at >= RIGHT_ARM && (at - RIGHT_ARM) % 4 != 0;
				float rate = hard && !head ? 6.0F : head ? 0.95F + 0.3F * this.d : loose ? 1.0F + 0.3F * this.c : 1.25F + 0.3F * this.e;
				float damping = hard && !head ? 0.8F : head ? 0.40F : loose ? 0.38F : 0.50F;
				if (!hard) { rate *= thrown; }
				// The water carries the arms of a swimmer; as slack as on land they would cut every stroke short.
				if (!hard && !head) { rate *= 1.0F + 2.0F * this.swim; damping = MathHelper.lerp(this.swim, damping, 0.8F); }
				// Solved exactly, so that a slow frame cannot blow it up.
				float swing = rate * (float) Math.sqrt(1.0F - damping * damping);
				float fade = (float) Math.exp(-damping * rate * ticks);
				float cos = MathHelper.cos(swing * ticks);
				float sin = MathHelper.sin(swing * ticks);
				float off = this.flesh[i] - aim;
				float drift = (this.pull[i] + damping * rate * off) / swing;
				float next = fade * (off * cos + drift * sin);
				this.pull[i] = fade * swing * (drift * cos - off * sin) - damping * rate * next;
				this.flesh[i] = aim + next;
				this.now[at] = this.flesh[i];
			}
		}

		private boolean blinks(float age) {
			float period = 46.0F + 50.0F * this.c;
			float at = age / period + this.f;
			int cell = MathHelper.floor(at);
			float go = (at - cell) * period - 30.0F * share(600 + cell);
			// Sometimes twice.
			return go >= 0.0F && go < 2.2F || share(700 + cell) < 0.3F && go > 5.0F && go < 7.0F;
		}

		/** 0 for a walk, 1 for a full run. */
		float running() { return ramp(this.speed, 2.3F, 3.5F); }

		/** Share of a stride each foot spends on the ground. In a run both are off it for a moment. */
		float stance() { return MathHelper.lerp(running(), MathHelper.lerp(ramp(this.speed, 0.4F, 1.8F), 0.62F, 0.50F), 0.29F); }

		/** How far a foot travels under the body while it stands. They walk at 1.7 to 2.3 px a tick and chase at 3.5 to 4.2. */
		float reach() {
			float personal = 0.93F + 0.14F * this.d;
			return personal * MathHelper.lerp(running(), 5.0F + 8.0F * ramp(this.speed, 0.0F, 1.8F), 13.5F);
		}

		// -------------------------------------------------------- the feet

		boolean planted(int foot) { return this.step[foot] < 0.0F; }

		private float behind(int foot) { return -this.footFront[foot] * this.forward - this.footRight[foot] * this.sideways; }

		/** Where a boot would stand if nothing moved. */
		private float homeRight(int foot) { return (foot == 0 ? 1.0F : -1.0F) * this.home[foot * 2]; }
		private float homeFront(int foot) { return this.home[foot * 2 + 1]; }

		/**
		 * A boot on the ground stays on its spot in the world, whatever the body above it does, until it is lifted for the next step.
		 * On the move the stride says when; otherwise a boot steps once it stands too far from where the pose wants it.
		 */
		private void tread(Input in, boolean off, float covered, float ticks, boolean fresh) {
			if (off) {
				// They come back below the body and are ready to land.
				covered = 0.0F;
				for (int foot = 0; foot < 2; foot++) {
					this.footRight[foot] += (homeRight(foot) - this.footRight[foot]) * (1.0F - (float) Math.exp(-0.5F * ticks));
					this.footFront[foot] += (homeFront(foot) - this.footFront[foot]) * (1.0F - (float) Math.exp(-0.5F * ticks));
					this.footUp[foot] *= (float) Math.exp(-0.5F * ticks);
				}
			}
			if (fresh) {
				for (int foot = 0; foot < 2; foot++) {
					this.footRight[foot] = homeRight(foot);
					this.footFront[foot] = homeFront(foot);
					this.step[foot] = -1.0F;
					this.heel[foot] = 0.0F;
					seek(in, foot, this.footRight[foot], this.footFront[foot]);
					if (this.rough[foot]) {
						this.footRight[foot] = this.aimRight[foot];
						this.footFront[foot] = this.aimFront[foot];
						this.footUp[foot] = this.aimUp[foot];
					}
				}
				return;
			}
			float right = covered > 0.0F ? (float) in.right * 16.0F / in.size : 0.0F;
			float front = covered > 0.0F ? (float) in.front * 16.0F / in.size : 0.0F;
			float cos = MathHelper.cos(in.turned * MathHelper.RADIANS_PER_DEGREE);
			float sin = MathHelper.sin(in.turned * MathHelper.RADIANS_PER_DEGREE);
			float gone = MathHelper.fractionalPart(this.phase - this.lastPhase);
			float stance = stance();
			float reach = reach();
			float run = running();
			if (!this.gait && !off && edgy(in)) { begin(); }
			for (int foot = 0; foot < 2; foot++) {
				// A leg in the air on the way over an edge goes along with the hips.
				boolean hangs = this.gait && !planted(foot);
				float r = this.footRight[foot] - (hangs ? 0.0F : right);
				float f = this.footFront[foot] - (hangs ? 0.0F : front);
				this.footRight[foot] = r * cos - f * sin;
				this.footFront[foot] = f * cos + r * sin;
				if (this.gait) { continue; }
				float phase = MathHelper.fractionalPart(this.phase + 0.5F * foot);
				float before = phase - gone;
				float toRight = homeRight(foot);
				float toFront = homeFront(foot);
				if (this.striding) {
					// Lands half a reach ahead; a run trails.
					float ahead = 0.5F * reach;
					toRight += ahead * this.sideways;
					toFront += ahead * this.forward - 2.0F * run * this.forward;
				}
				float far = (float) Math.hypot(this.footRight[foot] - toRight, this.footFront[foot] - toFront);
				if (this.soil != null && !off) {
					// Where they will be when this boot comes down.
					float left = this.striding ? (1.0F - Math.max(0.0F, this.step[foot])) * (1.0F - stance) * reach / stance : 0.0F;
					float landRight = toRight + left * this.sideways, landFront = toFront + left * this.forward;
					boolean settled = this.rough[foot] && this.step[foot] > 0.6F && Math.hypot(this.aimRight[foot] - landRight, this.aimFront[foot] - landFront) < 7.0F;
					// Standing where they want to nobody looks for anything.
					if (!settled && this.sought[foot] != MathHelper.floor(in.age) && (this.step[foot] >= 0.0F || this.striding || far > 1.2F)) { seek(in, foot, landRight, landFront); }
					if (this.rough[foot]) {
						toRight = this.aimRight[foot] - left * this.sideways;
						toFront = this.aimFront[foot] - left * this.forward;
						far = (float) Math.hypot(this.footRight[foot] - toRight, this.footFront[foot] - toFront);
					}
					if (this.step[foot] < 0.0F) { settle(in, foot, ticks); }
				} else {
					this.rough[foot] = false;
					this.aimUp[foot] = 0.0F;
				}
				if (this.step[foot] < 0.0F) {
					boolean lift = !off && (this.striding ? (run > 0.2F || this.step[1 - foot] < 0.0F || behind(foot) > 0.5F * reach + 3.5F) && (phase >= stance && behind(foot) > -0.2F * reach || behind(foot) > 0.5F * reach + 2.0F)
							: this.step[1 - foot] < 0.0F && far > 1.2F + 0.9F * this.alert) || !off && strained(foot);
					if (lift) {
						this.step[foot] = 0.0F;
						this.leftRight[foot] = this.footRight[foot];
						this.leftFront[foot] = this.footFront[foot];
						this.goalRight[foot] = toRight;
						this.goalFront[foot] = toFront;
						this.leftUp[foot] = this.footUp[foot];
						this.goalUp[foot] = this.aimUp[foot];
						this.steep[foot] = 0.0F;
						before = Math.max(before, stance);
					}
				}
				if (this.step[foot] >= 0.0F) {
					float was = Math.min(1.0F, this.step[foot]);
					float steep = MathHelper.clamp((this.goalUp[foot] - this.leftUp[foot]) / 9.0F, -1.0F, 1.0F);
					if (Math.abs(steep) > Math.abs(this.steep[foot])) { this.steep[foot] = steep; }
					float from = smooth(onward(was, this.steep[foot]));
					if (this.striding) {
						// In the air by the clock of the stride, or late and in a hurry to get down.
						this.step[foot] = phase >= stance ? this.step[foot] + Math.min((1.0F - this.step[foot]) * MathHelper.clamp(gone / Math.max(0.01F, 1.0F - before), 0.0F, 1.0F), 0.4F * ticks)
								: before < 0.0F && this.step[foot] > 0.85F ? 1.0F : this.step[foot] + 0.4F * ticks;
					} else {
						this.step[foot] += ticks / (5.5F - 1.5F * this.alert);
					}
					// Too high yet: the boot waits at the edge until the body has come up.
					if (this.rough[foot] && was <= 0.42F && this.aimUp[foot] - this.heave > 7.5F) { this.step[foot] = Math.min(this.step[foot], 0.42F); }
					float u = Math.min(1.0F, this.step[foot]);
					float along = smooth(onward(u, this.steep[foot]));
					// The rest of the way, from wherever it is: the body may stop, turn or speed up in the middle of a step.
					float share = from >= 1.0F ? 1.0F : (along - from) / (1.0F - from);
					float settle = this.rough[foot] ? 1.0F : 1.0F - (float) Math.exp(-2.0F * (1.0F - from) * ticks);
					this.goalRight[foot] += (toRight - this.goalRight[foot]) * settle;
					this.goalFront[foot] += (toFront - this.goalFront[foot]) * settle;
					this.leftRight[foot] += (this.goalRight[foot] - this.leftRight[foot]) * share;
					this.leftFront[foot] += (this.goalFront[foot] - this.leftFront[foot]) * share;
					float high = smooth(upward(was, this.steep[foot]));
					this.goalUp[foot] = this.aimUp[foot];
					this.leftUp[foot] += (this.goalUp[foot] - this.leftUp[foot]) * (high >= 1.0F ? 1.0F : (smooth(upward(u, this.steep[foot])) - high) / (1.0F - high));
					this.footUp[foot] = this.leftUp[foot];
					// It leaves with the speed of the ground, and comes back to it just before it lands.
					float slip = Math.min(8.0F, this.speed * 5.0F) * this.moving;
					// In a run the leg swings out behind before it comes forward.
					float swing = -slip * ((1.0F + 1.6F * run * Math.max(0.0F, this.forward)) * u * (1.0F - u) * (1.0F - u) - u * u * (1.0F - u));
					this.footRight[foot] = this.leftRight[foot] + swing * this.sideways;
					this.footFront[foot] = this.leftFront[foot] + swing * this.forward;
					if (u >= 1.0F) { this.step[foot] = -1.0F; }
				}
			}
			if (this.gait) { pace(in, ticks); }
		}

		// Over edges: steps that are planned

		/** From (p, v) to (q, w) in the time left, as evenly as that can be done: where that is after some of it. */
		private static float glide(float p, float v, float q, float w, float left, float ticks) {
			if (ticks >= left) { return q; }
			float u = ticks / left, r = 1.0F - u;
			return p * (1.0F + 2.0F * u) * r * r + v * left * u * r * r + q * u * u * (3.0F - 2.0F * u) - w * left * u * u * r;
		}

		/** And how fast it is going then. */
		private static float gliding(float p, float v, float q, float w, float left, float ticks) {
			if (ticks >= left) { return w; }
			float u = ticks / left;
			return 6.0F * u * (1.0F - u) * (q - p) / left + v * (1.0F - 4.0F * u + 3.0F * u * u) + w * (3.0F * u * u - 2.0F * u);
		}

		private float along(int foot) { return -behind(foot) / way(); }
		private float way() { return Math.max(0.2F, this.forward * this.forward + this.sideways * this.sideways); }

		/** Whether there is an edge near enough ahead to get ready for, or one they are just on. */
		private boolean edgy(Input in) {
			if (this.soil == null || !this.known || this.speed < 0.45F || this.forward < 0.7F) { return false; }
			float here = ground(0.0F);
			// A leap over a gap or off a ledge.
			if (!in.ground && this.rise > 0.12F && !(ground(6.0F) > here + 5.0F || ground(12.0F) > here + 5.0F || ground(18.0F) > here + 5.0F || here > -6.0F && ground(-6.0F) < here - 5.0F)) { return false; }
			if (here > STEP || here < (this.gait ? -40.0F : -STEP)) { return false; }
			for (float at = -6.0F; at <= 28.0F; at += 2.0F) {
				float step = ground(at) - ground(at - 2.0F);
				if (Math.abs(step) < 1.3F) { continue; }
				// Something low and narrow is vaulted if they come fast.
				return !(step > 0.0F && this.speed > 1.6F && in.ground && at > 0.0F && narrow(at + 2.0F));
			}
			return false;
		}

		private boolean narrow(float at) {
			float top = this.soil.at(at * this.sideways, at * this.forward);
			for (float deep = 6.0F; deep <= 33.0F; deep += 9.0F) { if (this.soil.at((at + deep) * this.sideways, (at + deep) * this.forward) < top - 7.0F) { return true; } }
			return false;
		}

		/** Takes over from the common stride in the middle of whatever the legs do. */
		private void begin() {
			boolean right = planted(0), left = planted(1);
			this.lead = right && left ? behind(0) >= behind(1) ? 0 : 1 : right ? 1 : left ? 0 : this.step[0] >= this.step[1] ? 0 : 1;
			int stand = 1 - this.lead;
			float reach = pacing();
			for (int foot = 0; foot < 2; foot++) {
				// Set down in mid-air, because nobody saw where they left the ground: the step starts from the ground below.
				float real = this.unseen < 10.0F && planted(foot) ? sole(this.footRight[foot], this.footFront[foot]) : this.footUp[foot];
				if (Math.abs(real - this.footUp[foot]) > 5.0F && Math.abs(real) < 40.0F) { this.footUp[foot] = real; }
			}
			if (right || left) {
				this.base = along(stand);
				this.baseUp = this.footUp[stand];
			} else {
				this.base = along(this.lead) - 0.6F * reach;
				this.baseUp = this.leftUp[stand];
			}
			for (int foot = 0; foot < 2; foot++) {
				if (planted(foot)) { continue; }
				int at = foot == 0 ? RIGHT_FOOT : LEFT_FOOT;
				// From here on this is where the sole itself is.
				this.footUp[foot] = this.now[at + 1] + this.heave;
				this.footFront[foot] = this.now[at + 2];
				this.swift[foot] = 0.0F;
			}
			this.gait = true;
			this.hopping = false;
			this.lands = false;
			this.before16 = 0.0F;
			this.stepAge = 0.0F;
			this.stepTime = 99.0F;
			this.sought[this.lead] = Integer.MIN_VALUE;
		}

		/** From one boot to the next on level ground. */
		private float pacing() { return 0.5F * Math.max(6.0F, reach()) / stance(); }

		/** Finds the edges ahead and the level pieces between them. */
		private void survey() {
			this.edges = 0;
			this.treadUp[0] = this.baseUp;
			float last = Math.max(-BEHIND, this.base - 3.0F);
			float height = this.baseUp;
			for (float at = last; at < PROBE * (PROBES - 1) - BEHIND - 1.0F && this.edges < EDGES; at += 1.0F) {
				float next = ground(at + 3.0F);
				if (Math.abs(next - height) < 2.5F || Math.abs(ground(at + 4.5F) - next) > 1.0F && Math.abs(next - height) < STEP - 6.0F && at + 4.5F < PROBE * (PROBES - 1) - BEHIND) { continue; }
				float near = at - 3.0F, far = at + 3.0F;
				for (int i = 0; i < 4; i++) {
					float middle = 0.5F * (near + far);
					if (Math.abs(this.soil.at(middle * this.sideways, middle * this.forward) - height) > 0.5F * Math.abs(next - height)) { far = middle; } else { near = middle; }
				}
				this.edgeAt[this.edges++] = far;
				this.treadUp[this.edges] = next;
				height = next;
				at = Math.max(at, far - 1.0F);
			}
		}

		/** Where the next boot goes: a full pace if the ground lets them, else whatever brings them to the edge, over it or down from it on the right foot. */
		private void plan() {
			survey();
			float run = running(), pace = pacing();
			float wish = this.base + pace;
			int best = 0;
			float at = wish;
			if (this.edges > 0) {
				float cost = 999.0F, crest = this.baseUp;
				for (int i = 0; i <= this.edges; i++) {
					float change = this.treadUp[i] - this.baseUp;
					crest = Math.max(crest, this.treadUp[i]);
					if (Math.abs(change) > STEP - 3.0F) { break; }
					boolean up = i < this.edges && this.treadUp[i + 1] > this.treadUp[i];
					float from = i == 0 ? -99.0F : this.edgeAt[i - 1] + (this.treadUp[i] > this.treadUp[i - 1] ? 2.2F : MathHelper.lerp(run, 4.0F, 5.5F));
					float to = i == this.edges ? 99.0F : this.edgeAt[i] - (up ? 4.6F : 4.4F);
					if (i > 0 && to < from) { from = to = 0.5F * (this.edgeAt[i - 1] + this.edgeAt[i]); }
					float want = wish;
					if (i == 0) {
						// Longer or shorter paces now, and no stumbling at the edge.
						float spot = this.edgeAt[0] - (Math.abs(this.treadUp[1] - this.treadUp[0]) < 10.0F ? up ? 6.0F : 4.8F : up ? 8.5F : 4.8F);
						float left = spot - this.base;
						if (left < 0.42F * pace) { continue; }
						float count = Math.max(1.0F, Math.round(left / pace + 0.2F));
						if (count < 3.0F) { want = this.base + Math.max(left / count, 0.5F * pace); }
					} else if (change < -5.0F) {
						// As far as the fall carries them.
						want = this.base + MathHelper.lerp(run, 11.0F, 9.5F) + this.speed * fall(-change) ;
					} else if (change > 5.0F) { want = Math.min(wish, from + 3.0F); }
					float there = MathHelper.clamp(want, Math.min(from, to), to);
					float price = Math.abs(there - want) + 0.35F * Math.abs(change)
							// Rather onto something in the way than over it.
							+ 2.0F * (crest - Math.max(this.baseUp, this.treadUp[i]));
					if (price < cost) {
						cost = price;
						best = i;
						at = there;
					}
				}
			}
			this.brink = best > 0 ? this.edgeAt[best - 1] : 99.0F;
			float aside = homeRight(this.lead);
			this.aimRight[this.lead] = at * this.sideways + aside * this.forward;
			this.aimFront[this.lead] = at * this.forward - aside * this.sideways;
			float up = sole(this.aimRight[this.lead], this.aimFront[this.lead]);
			this.aimUp[this.lead] = Math.abs(up - this.baseUp) < STEP ? up : this.treadUp[best];
			this.climbed16 = MathHelper.clamp((this.aimUp[this.lead] - this.baseUp) / 16.0F, -1.3F, 1.3F);
		}

		/** How long they fall from a bent knee to a long leg this far down. */
		private static float fall(float high) { return high < 6.0F ? 0.0F : 0.4F + 2.2F * (high - 6.0F) / 10.0F; }

		private float aim(int foot) { return (this.aimFront[foot] * this.forward + this.aimRight[foot] * this.sideways) / way(); }

		/** Between the values for a step down, a level one and a step up of a whole block. */
		private static float grade(float by, float down, float level, float up) { return MathHelper.lerp(Math.min(1.0F, Math.abs(by)), level, by < 0.0F ? down : up); }

		/** How far behind the body a boot is let go. */
		private float trail(float run) { return grade(this.climbed16, MathHelper.lerp(run, 5.5F, 5.5F), MathHelper.lerp(run, 6.3F, 8.4F), MathHelper.lerp(run, 4.6F, 5.4F)); }

		/**
		 * One step after another over whatever the ground does. The boot that stands stays on its spot. The hips go from one support to
		 * the next: down over a bending knee and up by a leg that gets longer, from where they are and as fast as they are, so that
		 * nothing ever jumps, whatever the game does with the body meanwhile. The other boot is where it has to be when they arrive.
		 */
		private void pace(Input in, float ticks) {
			float run = running();
			float speed = Math.max(0.9F, this.speed);
			int lead = this.lead, stand = 1 - lead;
			this.base -= ((float) in.front * this.forward + (float) in.right * this.sideways) / way() * 16.0F / in.size;
			this.brink -= ((float) in.front * this.forward + (float) in.right * this.sideways) / way() * 16.0F / in.size;
			this.stepAge += ticks;
			boolean leaps = !in.ground && this.rise > 0.12F && this.baseUp < -20.0F && this.climbed16 < 0.3F;
			if (this.speed < 0.2F || this.forward < 0.45F || !this.known || leaps || this.baseUp < -44.0F || this.baseUp > 44.0F
					// Whoever has had no ground for that long is not taking a step.
					|| this.stepAge > 14.0F && !planted(stand) && this.hips > Math.max(ground(0.0F), ground(12.0F)) + 18.0F) {
				abandon();
				return;
			}
			float left = this.stepTime;
			// Nobody changes their mind in the air.
			if (this.sought[lead] == Integer.MIN_VALUE || planted(stand) && this.sought[lead] != MathHelper.floor(in.age) && left > 1.2F) {
				this.sought[lead] = MathHelper.floor(in.age);
				plan();
			}
			// ---- when the boot comes down
			float by = this.climbed16;
			float ahead = grade(by, MathHelper.lerp(run, 3.0F, 3.5F), MathHelper.lerp(run, 6.0F, 4.7F), MathHelper.lerp(run, 4.0F, 3.2F));
			left = (aim(lead) - ahead) / speed;
			float longest = MathHelper.lerp(run, 9.0F, 7.0F);
			if (left > longest - this.stepAge && this.stepAge > 0.6F * longest) {
				// Held up on the way: it is set down beside the other one, if there is ground.
				if (planted(stand) && Math.abs(by) < 0.3F && aim(lead) > 4.0F) {
					float to = Math.max(this.base, 0.0F) + 1.5F;
					this.aimRight[lead] = to * this.sideways + homeRight(lead) * this.forward;
					this.aimFront[lead] = to * this.forward - homeRight(lead) * this.sideways;
					this.aimUp[lead] = this.baseUp;
					left = Math.max(1.5F, longest - this.stepAge);
				} else if (!planted(stand)) { left = Math.min(left, Math.max(0.5F, longest - this.stepAge)); }
			}
			// Nobody gets there before the hips can, and nobody waits in front of a block that the game has them on already.
			float land = this.aimUp[lead] + grade(by, 12.4F, MathHelper.lerp(run, 10.6F, 11.2F), 8.6F);
			float climb = Math.max(0.0F, land - Math.max(this.hips, this.baseUp + 13.6F)) / 4.6F;
			if (by > 0.3F) {
				float spring = Math.max(0.0F, land - this.hips) / 4.6F;
				left = this.aimUp[lead] < 2.0F && aim(lead) < 8.5F ? Math.min(left, spring) : left;
				left = Math.max(left, Math.max(spring, (aim(lead) - along(lead)) / (9.0F + speed)));
			} else { left = Math.max(left, Math.abs(land - this.hips) / 7.0F); }
			if (!planted(lead)) { left = Math.max(left, Math.max(Math.abs(this.footUp[lead] - this.aimUp[lead]) / 9.0F, (aim(lead) - along(lead)) / (12.0F + speed))); }
			this.stepTime = left;
			// ---- when the other one leaves the ground
			float trail = trail(run);
			for (int foot = 0; foot < 2; foot++) {
				if (!planted(foot)) { continue; }
				float at = along(foot);
				boolean late = foot == lead;
				boolean pushed = by > 0.3F && at < 1.0F && this.hips > this.baseUp + 11.6F && (left <= climb + 0.05F || at < -trail && left <= (land - this.hips) / 4.6F + 0.05F);
				boolean sinks = by < 0.0F && at < 0.0F && this.hips - this.footUp[foot] < 7.0F;
				boolean far = at < -trail && (by <= 0.3F || at < -8.0F) || Math.hypot(this.hips - this.footUp[foot], Math.min(0.0F, at - TOE)) > 15.0F;
				if (late || pushed || sinks || far) {
					this.step[foot] = 0.0F;
					this.swift[foot] = -speed;
				}
			}
			// ---- the hips
			float to, fast, time;
			float stood = this.base;
			float knee = MathHelper.lerp(Math.min(1.0F, Math.abs(this.before16)), MathHelper.lerp(run, 11.4F, 9.8F), this.before16 < 0.0F ? MathHelper.lerp(run, 9.4F, 8.4F) : MathHelper.lerp(run, 10.8F, 9.8F));
			float off = (stood + trail) / speed;
			if (by > 0.3F) { off = Math.min(off, left - climb); }
			if (planted(stand) && stood > 0.0F && !(by > 0.3F && off < 2.5F)) {
				// Over the boot that stands: the knee takes the weight, or stands up under it.
				to = this.baseUp + Math.min(knee, grade(by, MathHelper.lerp(run, 10.4F, 9.2F), 99.0F, MathHelper.lerp(run, 10.6F, 9.4F)));
				fast = by > 0.3F ? 0.6F : 0.0F;
				time = Math.min(stood / speed + 0.4F, MathHelper.lerp(run, 5.0F, 3.5F));
			} else if (planted(stand) && off < left) {
				// And off it: by a leg that gets as long as it can, or with a knee that gives.
				float flies = Math.max(0.8F, left - off);
				to = this.baseUp + grade(by, 8.4F, MathHelper.lerp(run, 11.0F, 11.6F), 14.0F);
				float rise = (land - to) / flies;
				// The sooner they have to be down there, the sooner the knee lets go.
				fast = by < 0.0F ? Math.min(Math.abs(by) * -1.6F, MathHelper.clamp(0.6F * rise, -4.5F, 0.0F)) : grade(by, 0.0F, 0.6F * run, Math.max(0.5F, rise + 0.4F * GRAVITY * flies));
				time = Math.max(off, 0.4F);
			} else {
				to = land;
				time = left;
				float thrown = (land - this.hips) / Math.max(0.4F, left) - 0.5F * GRAVITY * left;
				fast = grade(by, MathHelper.clamp(thrown, -7.0F, -2.0F), -0.9F * run, MathHelper.clamp(thrown, 0.8F, 4.0F));
			}
			// Braked or pushed evenly, without swinging past it.
			if (Math.abs(fast) < 0.7F && (to - this.hips) * this.hipSpeed > 0.0F) { time = Math.min(time, 2.2F * Math.abs(to - this.hips) / Math.max(0.1F, Math.abs(this.hipSpeed))); }
			time = Math.max(time, 0.35F);
			float hips = glide(this.hips, this.hipSpeed, to, fast, time, ticks);
			this.hipSpeed = gliding(this.hips, this.hipSpeed, to, fast, time, ticks);
			// No longer and no shorter than legs are.
			for (int foot = 0; foot < 2; foot++) {
				if (!planted(foot)) { continue; }
				float at = along(foot);
				float high = this.footUp[foot] + (float) Math.sqrt(Math.max(36.0F, 14.6F * 14.6F - (at > 0.0F ? at * at : Math.min(0.0F, at - TOE) * Math.min(0.0F, at - TOE))));
				if (hips > high) {
					hips += (high - hips) * Math.min(1.0F, 0.8F * ticks);
					this.hipSpeed += (Math.min(this.hipSpeed, 0.0F) - this.hipSpeed) * Math.min(1.0F, 0.8F * ticks);
				}
				hips = Math.max(hips, Math.min(this.footUp[foot] + 6.4F, this.hips + 4.0F * ticks));
			}
			// Not down from a ledge before the boot that leads is over it.
			if (by < -0.25F && !planted(lead) && along(lead) - HEEL < this.brink && hips < this.hips) { hips = Math.max(hips, Math.min(this.baseUp + 7.5F, this.hips)); }
			this.hips = hips;
			this.heave = hips - HIP;
			this.weight = to(this.weight, grade(by, -1.0F, 0.0F, 0.6F) + (this.before16 > 0.0F ? 1.4F * this.before16 * ramp(hips - this.baseUp, 11.0F, 8.0F) : 0.0F), 0.5F, ticks, false);
			// ---- the boots in the air
			for (int foot = 0; foot < 2; foot++) { if (!planted(foot)) { swing(foot, foot == lead || by < -0.25F ? left : left + pacing() / speed, ticks, run, speed); } }
			float phase = MathHelper.fractionalPart(0.5F * lead - this.phase);
			if (phase < 0.8F) { this.phase = MathHelper.fractionalPart(this.phase + phase * Math.min(1.0F, ticks / Math.max(left, 0.01F))); }
			if (left <= ticks + 0.02F) { touch(in, run); }
		}

		/** A boot in the air: from behind, below the body with a bent knee and out to where it is meant for, over the edge and not through it. */
		private void swing(int foot, float left, float ticks, float run, float speed) {
			boolean next = foot == this.lead;
			float was = this.step[foot];
			float share = Math.min(1.0F, ticks / Math.max(left, 0.01F));
			float now = Math.min(1.0F, was + (1.0F - was) * share);
			this.step[foot] = now;
			float by = next ? this.climbed16 : 0.0F;
			float goal = next ? aim(foot) - speed * left : this.climbed16 < -0.25F
					// The boot that comes after them has to be off the ledge before they sink below it.
					? MathHelper.clamp(this.brink - speed * left + HEEL + 0.8F, -4.0F, 4.0F) : this.climbed16 > 0.25F ? 1.5F : MathHelper.lerp(run, 5.0F, 4.0F);
			float at = along(foot);
			float slow = next ? -0.45F * speed : 0.0F;
			float go = glide(at, this.swift[foot], goal, slow, left, ticks);
			this.swift[foot] = MathHelper.clamp(gliding(at, this.swift[foot], goal, slow, left, ticks), -8.0F, 12.0F);
			go = Math.max(go, -MathHelper.lerp(run, 7.5F, 9.5F));
			// ---- how high
			float up = this.footUp[foot];
			float end = next ? this.aimUp[foot] : Math.max(this.baseUp, this.aimUp[this.lead]);
			float lift = MathHelper.lerp(run, 1.8F + this.speed, 6.8F);
			float want;
			if (!next) {
				// Trails, and is drawn up below the body.
				want = this.hips - HIP + MathHelper.lerp(smooth(ramp(now, 0.0F, 0.45F)), 1.5F, MathHelper.lerp(run, 3.4F, 6.4F));
			} else if (by > 0.25F) {
				// The knee first: the boot rises below the body, not behind it.
				want = MathHelper.lerp(smooth(Math.max(ramp(go, -5.0F, 0.0F), ramp(now, 0.25F, 0.55F))), Math.min(end, this.baseUp + 3.5F), end + 1.6F * MathHelper.sin(MathHelper.PI * ramp(now, 0.5F, 1.0F)));
			} else if (by < -0.25F) {
				float over = Math.max(this.baseUp + 1.2F, this.hips - 11.0F);
				float far = Math.max(end, this.hips - MathHelper.lerp(smooth(ramp(now, 0.5F, 1.0F)), 9.5F, 13.4F));
				want = go - HEEL < this.brink ? over : far;
			} else {
				float arc = MathHelper.sin(MathHelper.PI * (float) Math.pow(now, 0.9F));
				want = MathHelper.lerp(smooth(now), Math.min(this.baseUp, end), end) + lift * arc;
			}
			up += (want - up) * (1.0F - (float) Math.exp(-(next && by > 0.25F ? 2.0F : MathHelper.lerp(run, 0.7F, 1.0F)) * ticks));
			if (next) { up += (end - up) * (float) Math.pow(share, 1.0F) * smooth(ramp(now, 0.6F, 1.0F)); }
			// As high as the knee bends, and as low as the leg is long.
			float most = this.hips - Math.max(4.9F, HIP - folded(go - this.over, Math.max(0.0F, this.heel[foot]), HIP) - (by > 0.25F ? 1.4F : 0.0F));
			up = Math.min(up, most);
			up = Math.max(up, this.hips - (float) Math.sqrt(Math.max(30.0F, 14.4F * 14.4F - go * go)));
			// Over the edge, or not there yet.
			float below = Math.max(ground(go), Math.max(ground(go - TOE - 0.4F), ground(go - HEEL + 0.4F)));
			if (up < below + 0.2F) {
				up = Math.min(below + 0.2F, Math.max(up, most + 1.0F));
				float back = go;
				while (back > go - 9.0F && ground(back - TOE + 0.3F) > up + 0.6F && ground(back - TOE + 0.3F) > ground(back - HEEL) + 1.0F) { back -= 0.5F; }
				if (back < go) {
					go = back;
					this.swift[foot] = -this.speed;
				} else if (go < 3.0F) {
					// Drawn off the edge that they come from.
					while (go < Math.min(6.0F, at + 9.0F * ticks) && ground(go - HEEL) > up + 0.6F) { go += 0.25F; }
				}
			}
			// The probes blur the edge by a pixel or two, the plan knows it.
			if (next && by > 0.1F && up < end - 0.6F && go > this.brink + TOE - 0.2F) {
				go = Math.max(at - 4.0F * ticks, this.brink + TOE - 0.2F);
				this.swift[foot] = -this.speed;
			}
			this.footUp[foot] = up;
			float aside = (this.footRight[foot] * this.forward - this.footFront[foot] * this.sideways) / way();
			aside += (homeRight(foot) - aside) * (1.0F - (float) Math.exp(-0.5F * ticks));
			this.footFront[foot] = go * this.forward - aside * this.sideways;
			this.footRight[foot] = go * this.sideways + aside * this.forward;
		}

		/** The boot is down. It stands now, and the other one is next. */
		private void touch(Input in, float run) {
			int foot = this.lead;
			this.step[foot] = -1.0F;
			this.footRight[foot] = this.aimRight[foot];
			this.footFront[foot] = this.aimFront[foot];
			this.footUp[foot] = this.aimUp[foot];
			this.base = along(foot);
			this.baseUp = this.aimUp[foot];
			this.before16 = this.climbed16;
			this.phase = 0.5F * foot;
			this.lastPhase = this.phase;
			this.lead = 1 - foot;
			// Whatever it did behind them, its way to the front only begins.
			this.step[this.lead] = Math.min(this.step[this.lead], 0.3F);
			this.stepAge = 0.0F;
			this.stepTime = 99.0F;
			this.climbed16 = 0.0F;
			this.sought[this.lead] = Integer.MIN_VALUE;
			if (this.before16 < -0.4F) {
				this.landed = 0.0F;
				this.landing = -MathHelper.lerp(run, 0.45F, 0.65F) * this.before16;
				this.caught = true;
			}
			if (!edgy(in) && Math.abs(this.baseUp) < 1.0F && Math.abs(this.before16) < 0.1F) { settle(run); }
		}

		/** Back to the common stride, with the other boot on its way forward. */
		private void settle(float run) {
			int foot = this.lead, down = 1 - foot;
			this.gait = false;
			this.lands = true;
			float stance = stance();
			float u = MathHelper.clamp((0.5F - stance) / (1.0F - stance), 0.05F, 0.35F);
			this.step[foot] = u;
			this.leftRight[foot] = this.goalRight[foot] = this.footRight[foot];
			this.leftFront[foot] = this.goalFront[foot] = this.footFront[foot];
			this.footUp[foot] -= swung(u, run);
			this.leftUp[foot] = this.footUp[foot];
			this.goalUp[foot] = this.baseUp;
			this.steep[foot] = 0.0F;
			for (int i = 0; i < 2; i++) {
				this.rough[i] = i == down;
				this.aimRight[i] = this.footRight[i];
				this.aimFront[i] = this.footFront[i];
				this.aimUp[i] = this.baseUp;
				this.sought[i] = Integer.MIN_VALUE;
			}
		}

		/** Toes down behind, over them when it pushes; the heel first on the level, the whole foot on top of a block, the ball of the foot down from one. */
		private float roll(int foot, float run) {
			float at = along(foot), u = this.step[foot];
			if (u < 0.0F) {
				float from = foot == this.lead ? 0.0F : 1.0F;
				return (this.climbed16 < -0.25F ? 1.15F * smooth(ramp(-at, -0.5F, 5.0F)) : 0.85F * smooth(ramp(-at, 1.0F, 8.0F))) * from + (this.stepAge < 1.2F && foot != this.lead && this.before16 < -0.3F ? 0.25F : 0.0F);
			}
			boolean next = foot == this.lead;
			float end = next ? grade(this.climbed16, 0.45F, -0.30F * (1.0F - run), 0.05F) : 0.3F;
			return MathHelper.lerp(smooth(ramp(u, 0.1F, 0.8F)), MathHelper.lerp(run, 0.7F, 0.95F), end);
		}

		/** How high a stepping boot is lifted. */
		private float swung(float u, float run) {
			return MathHelper.sin(MathHelper.PI * (float) Math.pow(u, MathHelper.lerp(run, 0.95F, 0.85F)))
					* MathHelper.lerp(run, 1.5F + (0.9F + 0.7F * this.b) * Math.min(1.0F, 0.35F + this.speed), 7.4F);
		}

		/** How high a sole may be before the knee is bent as far as knees go. Closer to the hip the thigh would turn right round. */
		private static float folded(float front, float heel, float hip) {
			float edge = heel > 0.0F ? TOE : HEEL;
			float cos = MathHelper.cos(heel), sin = MathHelper.sin(heel);
			float along = -front + edge - (ANKLE * sin + edge * cos);
			return hip - (float) Math.sqrt(Math.max(0.0F, FOLDED * FOLDED - along * along)) - (ANKLE * cos - edge * sin);
		}

		/** Up a step the boot comes forward below the body and rises there, before the edge; down it reaches out first and sinks at the end. */
		private static float onward(float u, float steep) { return steep > 0.0F ? (float) Math.pow(u, 1.0F - 0.35F * steep) : Math.min(1.0F, u / (1.0F + 0.30F * steep)); }
		private static float upward(float u, float steep) { return steep > 0.0F ? Math.min(1.0F, u / (1.0F - 0.40F * steep)) : MathHelper.clamp((u + 0.35F * steep) / (1.0F + 0.35F * steep), 0.0F, 1.0F); }

		/** Hands the boots to the pose, and lets the hips down as far as the legs need. */
		private void plant(float[] v, float ticks) {
			float run = running();
			float stance = stance();
			float need = 0.0F;
			float most = 99.0F;
			float[] was = {this.footUp[0] - this.heave, this.footUp[1] - this.heave};
			boolean uneven = this.soil != null && (this.rough[0] || this.rough[1] || Math.abs(this.footUp[0] - this.heave) > 0.5F || Math.abs(this.footUp[1] - this.heave) > 0.5F);
			for (int foot = 0; foot < 2; foot++) {
				int at = foot == 0 ? RIGHT_FOOT : LEFT_FOOT;
				float u = this.step[foot];
				float roll = 0.0F;
				float up = 0.0F;
				float front = MathHelper.clamp(this.forward, 0.0F, 1.0F);
				if (this.gait) { roll = roll(foot, run); }
				else if (u >= 0.0F) {
					float arc = MathHelper.sin(MathHelper.PI * (float) Math.pow(u, MathHelper.lerp(run, 0.95F, 0.85F)));
					up = swung(u, run);
					roll = this.striding ? front * (MathHelper.lerp(smooth(ramp(u, 0.1F, 0.9F)), MathHelper.lerp(run, 0.6F, 0.8F), -0.34F * (1.0F - run)) + 0.55F * run * arc) : 0.35F * arc;
				} else if (this.striding) {
					// Down on the heel, over the whole foot, off the toes.
					float s = MathHelper.clamp(MathHelper.fractionalPart(this.phase + 0.5F * foot) / stance, 0.0F, 1.0F);
					roll = front * (-0.34F * (1.0F - run) * (1.0F - ramp(s, 0.0F, 0.22F)) + MathHelper.lerp(run, 0.6F, 0.8F) * smooth(ramp(s, 0.55F, 1.0F)));
				}
				this.heel[foot] += (roll - this.heel[foot]) * (1.0F - (float) Math.exp(-1.6F * ticks));
				// In a bend the hips are not above the boots.
				float far = (float) Math.hypot(this.footFront[foot], this.footRight[foot] - this.moving * HIP * MathHelper.sin(this.corner));
				// How high the hips are above the ground of this boot.
				float hip = HIP + this.heave - this.footUp[foot];
				float lower = hip - 0.2F - 1.2F * Math.max(0.0F, this.heel[foot]) - (float) Math.sqrt(Math.max(36.0F, HIP * HIP - far * far));
				if (this.gait) {
					v[at] = (foot == 0 ? 1.0F : -1.0F) * this.footRight[foot];
					v[at + 1] = this.footUp[foot] - this.heave;
					v[at + 2] = this.footFront[foot];
					v[at + 3] = this.heel[foot];
					this.held[foot] = 0.0F;
					continue;
				}
				if (u < 0.0F) { need = Math.max(need, uneven ? Math.min(5.0F, lower) : lower); }
				// On rough ground they come down to a foothold before the boot is there.
				else if (uneven) { need = Math.max(need, Math.min(5.0F, lower) * smooth(ramp(u, 0.45F, 1.0F))); }
				if (hip < HIP - 1.0F && (u < 0.0F || u > 0.7F)) { most = Math.min(most, Math.max(-3.0F, hip - 7.0F)); }
				v[at] = (foot == 0 ? 1.0F : -1.0F) * this.footRight[foot];
				up += this.footUp[foot] - this.heave;
				// Over whatever lies between, not through it.
				if (uneven && this.known && u >= 0.0F) {
					float way = this.footFront[foot] * this.forward + this.footRight[foot] * this.sideways;
					up = Math.max(up, Math.max(ground(way - 1.5F), ground(way + 3.5F)) - this.heave);
				}
				// No boot goes higher than the knee can follow.
				if (uneven && u >= 0.0F) { up = Math.min(up, Math.max(Math.min(8.5F, this.footUp[foot] - this.heave), HIP - Math.max(v[DROP], this.give) - 3.5F)); }
				if (u >= 0.0F) { up = Math.min(up, Math.max(0.6F + this.footUp[foot] - this.heave, folded(this.footFront[foot] - v[PUSH], this.heel[foot], HIP - Math.max(v[DROP], this.give)))); }
				v[at + 1] = up + (u < 0.0F ? v[at + 1] : 0.0F);
				// Behind the body it stays low: the knee lifts it in front, the heel does not swing up to the back.
				if (uneven && u >= 0.0F && this.steep[foot] > 0.0F) {
					float low = Math.min(this.footUp[0], this.footUp[1]) - this.heave + 3.5F;
					if (this.known) { low = Math.max(low, Math.max(ground(-behind(foot) - 2.5F), ground(-behind(foot) + 4.5F)) - this.heave); }
					v[at + 1] = Math.min(v[at + 1], MathHelper.lerp(smooth(ramp(-behind(foot), -5.0F, 0.0F)), Math.min(low, v[at + 1]), v[at + 1]));
					up = v[at + 1];
				}
				// Too low for the edge ahead it is kept back from it until it is over.
				float back = 0.0F;
				if (uneven && this.known && u >= 0.0F) {
					float way = this.footFront[foot] * this.forward + this.footRight[foot] * this.sideways;
					while (back < 10.0F && ground(way - back + 4.0F) - this.heave > up + 1.5F) { back += 1.0F; }
				}
				this.held[foot] += MathHelper.clamp(back - this.held[foot], -2.5F * ticks, 6.0F * ticks);
				v[at + 2] = this.footFront[foot] - this.held[foot];
				v[at + 3] = this.heel[foot];
			}
			if (this.gait) {
				this.give = 0.0F;
				this.bent = 9.0F;
				this.over = to(this.over, this.weight, 0.5F, ticks, false);
				v[PUSH] += this.over;
				v[DROP] = 0.0F;
				v[RAISE] += this.heave;
				return;
			}
			// The hips go where the boots are: with both of them ahead or behind nobody could stand.
			float ahead = Math.max(0.0F, Math.min(this.footFront[0], this.footFront[1])) + Math.min(0.0F, Math.max(this.footFront[0], this.footFront[1]));
			this.over = to(this.over, uneven ? MathHelper.clamp(0.9F * ahead, -3.0F, 4.0F) * (1.0F - 0.7F * run) : 0.0F, 0.5F, ticks, false);
			v[PUSH] += this.over;
			need = Math.max(need, this.give - 2.2F * ticks);
			this.give = uneven ? Math.min(need, Math.max(0.0F, this.give) + 2.6F * ticks) : need;
			this.bent = most > 9.0F ? Math.min(9.0F, this.bent + 1.5F * ticks) : MathHelper.clamp(most, this.bent - 2.5F * ticks, this.bent + 1.5F * ticks);
			v[DROP] = Math.min(Math.max(v[DROP], this.give), this.bent >= 9.0F ? 99.0F : this.bent);
			if (this.lands) {
				// Back in the common stride: its hips start from where the last planned step left them.
				this.lands = false;
				this.heave = this.hips - HIP + v[DROP];
				for (int at = RIGHT_FOOT; at <= LEFT_FOOT; at += 4) { v[at + 1] = this.footUp[at == RIGHT_FOOT ? 0 : 1] - this.heave + v[at + 1] - was[at == RIGHT_FOOT ? 0 : 1]; }
			}
			v[RAISE] += this.heave;
			float hips = HIP + this.heave - v[DROP];
			if (ticks > 0.01F) { this.hipSpeed += MathHelper.clamp((hips - this.hips) / ticks - this.hipSpeed, -4.0F, 4.0F); }
			this.hips = hips;
		}

		// -------------------------------------------------------- the pose

		private void pose(Input in) {
			float t = in.age * (0.86F + 0.28F * this.b) + 900.0F * this.a;
			float[] v = this.now;
			idle(v, t);
			if (this.alert > 0.0F) { menace(this.layer, t); mix(v, this.layer, this.alert * (1.0F - 0.6F * this.aim)); }
			if (this.moving > 0.0F) { stride(this.layer, t, in); mix(v, this.layer, this.moving); }
			for (int foot = 0; foot < 2; foot++) {
				int at = foot == 0 ? RIGHT_FOOT : LEFT_FOOT;
				this.home[foot * 2] = v[at];
				this.home[foot * 2 + 1] = v[at + 2];
			}
			plant(v, this.ticks);
			slope(v);
			v[RAISE] -= this.bottom;
			if (this.wet > 0.0F) { wading(v, t); }
			if (this.sneak > 0.0F) {
				v[DROP] += 2.2F * this.sneak;
				v[LEAN] += 0.35F * this.sneak;
			}
			if (this.air > 0.0F) { aloft(this.layer, t); mix(v, this.layer, this.air); }
			if (this.climb > 0.0F) { climbing(this.layer); mix(v, this.layer, this.climb); }
			if (this.tread > 0.0F && in.swim < 1.0F) { treading(this.layer, t); mix(v, this.layer, this.tread * (1.0F - in.swim)); }
			if (in.swim > 0.0F) { swimming(this.layer); mix(v, this.layer, in.swim); }
			if (this.out > 0.0F) { clambering(v, t); }
			if (this.vault > 0.0F) { vaulting(v); }
			if (this.ride > 0.0F) { riding(v, this.ride); }
			if (this.row > 0.0F) { rowing(v, smooth(this.row)); }
			if (this.behind > 0.0F) { sternward(v, smooth(this.behind)); }
			if (this.landed < 9.0F) {
				float give = this.landing * (this.landed < 1.6F ? this.landed / 1.6F : 1.0F - smooth(ramp(this.landed, 1.6F, 9.0F)));
				if (!this.caught) { v[DROP] += 4.6F * give; }
				v[LEAN] += 0.42F * give;
				v[HIP_LEAN] -= 0.40F * give;
				v[NOD] -= 0.2F * give;
				for (int arm = RIGHT_ARM; arm <= LEFT_ARM; arm += 4) {
					v[arm] += 0.35F * give;
					v[arm + 2] += 0.45F * give;
				}
			}
			notice(v);
			signal(v, t);
			if (this.aim > 0.0F) { aiming(v, in.leftHanded); }
			blow(v);
			flinch(v);
		}

		private void idle(float[] v, float t) {
			clear(v);
			float breath = wave(t, 36.0F + 12.0F * this.c, this.a);
			// Never quite still: slow drifts that do not repeat together.
			float sway = 0.6F * wave(t, 71.0F, this.b) + 0.4F * wave(t, 43.0F, this.d);
			float rock = 0.6F * wave(t, 59.0F, this.e) + 0.4F * wave(t, 31.0F, this.f);
			// Onto one leg, after a while onto the other.
			float side = MathHelper.lerp(ramp(glance(t, 74.0F + 50.0F * this.d, 1, 9.0F), -0.25F, 0.25F), -1.0F, 1.0F);
			float slouch = this.a;
			v[HIP_X] = 1.3F * side + 0.45F * sway;
			v[DROP] = 0.55F + 0.6F * this.e - 0.12F * breath;
			v[PUSH] = 0.35F * rock;
			v[LEAN] = 0.02F + 0.10F * slouch + 0.030F * breath + 0.045F * rock;
			v[SWAY] = -0.085F * side + 0.05F * (this.c - 0.5F) + 0.045F * sway;
			v[TWIST] = 0.18F * (this.f - 0.5F) + 0.20F * glance(t, 88.0F, 9, 8.0F) + 0.04F * sway;
			v[SHRUG] = 0.25F + 0.32F * breath;
			// Quick glances, long stares.
			float dart = 30.0F + 34.0F * this.c;
			v[SHAKE] = 0.80F * glance(t, dart, 3, 2.2F);
			v[NOD] = 0.04F + 0.13F * slouch - 0.03F * breath + 0.24F * glance(t, dart, 4, 2.2F);
			v[TILT] = 0.30F * (this.b - 0.5F) + 0.22F * glance(t, 47.0F, 2, 3.0F);
			// Muttering through the teeth.
			float mutter = ramp(glance(t, 64.0F, 7, 4.0F), 0.1F, 0.4F);
			v[JAW] = 0.03F + 0.02F * breath + 0.11F * mutter * Math.abs(wave(t, 9.0F, 0.0F) * wave(t, 23.0F, 0.0F));
			float fidget = 0.09F * glance(t, 37.0F, 8, 5.0F);
			arm(v, RIGHT_ARM, 0.09F + 0.26F * (this.c - 0.5F) - 0.05F * rock + fidget, 0.0F, 0.10F + 0.12F * this.d + 0.03F * breath,
					-0.18F - 0.34F * this.e + 0.16F * glance(t, 53.0F, 10, 5.0F));
			arm(v, LEFT_ARM, 0.09F + 0.26F * (this.d - 0.5F) + 0.05F * rock - fidget, 0.0F, 0.10F + 0.12F * this.c + 0.03F * breath,
					-0.18F - 0.34F * this.f + 0.16F * glance(t, 61.0F, 11, 5.0F));
			shuffle(v, RIGHT_FOOT, t, 0.0F);
			shuffle(v, LEFT_FOOT, t, 0.5F);
			// A jolt runs through the whole body.
			float jerk = pulse(t, 78.0F + 60.0F * this.d, 5, 0.09F) * wave(t, 3.4F, 0.0F);
			v[TILT] += 0.38F * jerk;
			v[SHAKE] += 0.26F * jerk;
			v[TWIST] += 0.12F * jerk;
			v[SHRUG] += Math.abs(jerk);
			v[(this.f > 0.5F ? RIGHT_ARM : LEFT_ARM)] += 0.40F * jerk;
			v[(this.f > 0.5F ? RIGHT_ARM : LEFT_ARM) + 3] -= 0.55F * Math.abs(jerk);
			System.arraycopy(v, 0, this.other, 0, SIZE);
			gesture(v, t);
			mix(v, this.other, this.meant);
		}

		/** Now and then a foot would rather stand somewhere else, the two by turns. */
		private void shuffle(float[] v, int at, float t, float turn) {
			float period = 84.0F + 60.0F * this.a;
			long cell = 5000L + (long) (turn * 2000.0F) + MathHelper.floor(t / period + this.c + turn);
			foot(v, at, share(cell) * 1.7F + 0.3F, 0.0F, 4.6F * (share(cell + 300L) - 0.5F));
		}

		/** Hardly has one thing passed when the next comes over them. */
		private void gesture(float[] v, float t) {
			float period = 104.0F + 60.0F * this.f;
			float at = t / period + this.e;
			int cell = MathHelper.floor(at);
			float go = (at - cell) * period;
			float w = smooth(ramp(go, 0.0F, 6.0F)) * (1.0F - smooth(ramp(go, 48.0F, 58.0F)));
			if (w <= 0.0F) { return; }
			int side = share(400 + cell) > 0.5F ? RIGHT_ARM : LEFT_ARM;
			float hand = side == RIGHT_ARM ? 1.0F : -1.0F;
			switch ((int) (share(300 + cell) * 13.0F)) {
				case 0 -> { // Digs at the rash.
					limb(v, side, -2.15F + 0.20F * wave(t, 4.4F, 0.0F), 0.62F, 0.1F, -1.55F, w);
					v[TILT] += (-0.26F * hand + 0.07F * wave(t, 4.4F, 0.2F)) * w;
					v[NOD] += 0.18F * w;
					v[JAW] += 0.12F * w;
				}
				case 1 -> { // Bends down, sniffs, listens.
					v[LEAN] += 0.48F * w;
					v[DROP] += 1.8F * w;
					limb(v, side == RIGHT_ARM ? LEFT_ARM : RIGHT_ARM, 0.55F, 0.0F, 0.25F, -0.6F, 0.8F * w);
					v[NOD] += (-0.42F + 0.10F * wave(t, 5.0F, 0.0F)) * w;
					v[SHAKE] += 0.6F * wave(t, 34.0F, 0.0F) * w;
					limb(v, side, -0.9F, 0.0F, 0.35F, -0.5F, 0.8F * w);
				}
				case 2 -> laughing(v, side, t, 0.35F, w); // Chuckles at nothing.
				case 3 -> { // Beats its own head.
					float knock = Math.max(0.0F, wave(t, 9.0F, 0.0F));
					limb(v, side, -2.0F - 0.35F * knock, 0.55F - 0.35F * knock, 0.15F, -1.9F + 0.7F * knock, w);
					v[NOD] += (0.24F + 0.20F * knock) * w;
					v[TILT] += 0.15F * hand * knock * w;
					v[JAW] += 0.16F * w;
				}
				case 4 -> { // Rolls the shoulders loose.
					float roll = wave(t, 20.0F, 0.0F);
					v[TWIST] += 0.36F * roll * w;
					v[TILT] += 0.42F * wave(t, 20.0F, 0.25F) * w;
					v[SHRUG] += (0.5F + 0.9F * wave(t, 20.0F, 0.25F)) * w;
					limb(v, RIGHT_ARM, -0.4F * roll, 0.0F, 0.42F, -0.8F, w);
					limb(v, LEFT_ARM, 0.4F * roll, 0.0F, 0.42F, -0.8F, w);
				}
				case 5 -> { // Head to one side, quite still, grinning.
					v[TILT] += 0.58F * hand * w;
					v[SHAKE] *= 1.0F - w;
					v[LEAN] += 0.16F * w;
					v[JAW] *= 1.0F - w;
				}
				case 6 -> { // Throws back the head and howls.
					float shake = wave(t, 3.1F, 0.0F);
					v[LEAN] += -0.24F * w;
					v[NOD] += (-0.72F + 0.05F * shake) * w;
					v[SHAKE] *= 1.0F - w;
					v[JAW] += SCREAM * w;
					limb(v, RIGHT_ARM, 0.35F, 0.0F, 0.75F + 0.05F * shake, -0.7F, w);
					limb(v, LEFT_ARM, 0.35F, 0.0F, 0.75F - 0.05F * shake, -0.7F, w);
				}
				case 7 -> { // Snatches at something that is not there.
					float grab = Math.max(0.0F, wave(t, 13.0F, 0.0F));
					limb(v, side, -1.0F - 0.75F * grab, 0.2F * grab, 0.3F, -1.5F + 1.35F * grab, w);
					limb(v, side == RIGHT_ARM ? LEFT_ARM : RIGHT_ARM, 0.15F + 0.6F * grab, 0.0F, 0.2F, -0.7F, w);
					v[TWIST] += -0.42F * hand * grab * w;
					v[LEAN] += (0.10F + 0.20F * grab) * w;
					v[JAW] += 0.30F * grab * w;
				}
				case 8 -> { // Rocks to and fro with its arms about itself.
					float rock = wave(t, 17.0F, 0.0F);
					v[LEAN] += (0.16F + 0.20F * rock) * w;
					v[NOD] += (0.22F - 0.10F * rock) * w;
					limb(v, RIGHT_ARM, -0.75F, 0.75F, 0.0F, -1.35F, w);
					limb(v, LEFT_ARM, -0.65F, 0.75F, 0.0F, -1.45F, w);
				}
				case 9 -> { // Beats its chest.
					float beat = wave(t, 8.0F, 0.0F);
					v[LEAN] += -0.12F * w;
					v[NOD] += -0.25F * w;
					v[JAW] += 0.32F * w;
					limb(v, RIGHT_ARM, -0.85F, 0.65F, 0.45F * Math.max(0.0F, beat), -1.75F, w);
					limb(v, LEFT_ARM, -0.85F, 0.65F, 0.45F * Math.max(0.0F, -beat), -1.75F, w);
					v[TWIST] += 0.12F * beat * w;
				}
				case 10 -> { // Bites the air.
					float snap = Math.max(0.0F, wave(t, 9.0F, 0.0F));
					v[PUSH] += 1.2F * snap * w;
					v[LEAN] += (0.12F + 0.16F * snap) * w;
					v[NOD] += (-0.30F * (1.0F - snap)) * w;
					v[JAW] += (0.40F * (1.0F - snap)) * w;
				}
				case 11 -> { // Wipes its mouth with the back of its arm.
					float wipe = wave(t, 16.0F, 0.0F);
					limb(v, side, -1.62F, 0.62F + 0.22F * wipe, 0.35F, -1.75F, w);
					v[SHAKE] += -0.25F * wipe * w;
				}
				default -> { // Looks over the shoulder.
					v[TWIST] += 0.50F * hand * w;
					v[SHAKE] += 0.80F * hand * w;
					v[LEAN] += 0.12F * w;
				}
			}
		}

		/** Something to kill, and close by: low, wide, never still. */
		private void menace(float[] v, float t) {
			clear(v);
			float lead = MathHelper.clamp(3.0F * glance(t, 66.0F + 30.0F * this.a, 12, 6.0F), -1.0F, 1.0F);
			float pace = 15.0F + 6.0F * this.d;
			float weave = wave(t, pace, this.b);
			float pant = wave(t, 8.5F, this.e);
			v[HIP_X] = 1.7F * weave;
			v[DROP] = 1.4F + 0.7F * this.a + 0.75F * wave(t, 0.5F * pace, this.b);
			v[LEAN] = 0.12F + 0.10F * this.b + 0.04F * pant;
			v[TWIST] = 0.26F * lead + 0.16F * wave(t, 2.0F * pace, this.b);
			v[SWAY] = -0.12F * weave;
			v[NOD] = -0.06F - 0.04F * pant;
			v[TILT] = 0.3F * (this.b - 0.5F) + 0.14F * weave;
			v[SHRUG] = 0.7F + 0.45F * pant;
			v[JAW] = 0.13F + 0.07F * pant;
			// One arm to the front, the other drawn back for the blow.
			arm(v, RIGHT_ARM, 0.02F - 0.20F * this.e + 0.66F * lead + 0.08F * pant + 0.18F * wave(t, 19.0F, this.a), 0.06F, 0.26F + 0.20F * this.c + 0.12F * weave, -0.85F - 0.25F * this.a + 0.25F * lead + 0.2F * wave(t, 13.0F, this.d));
			arm(v, LEFT_ARM, 0.02F - 0.20F * this.f - 0.66F * lead - 0.08F * pant + 0.18F * wave(t, 23.0F, this.f), 0.06F, 0.26F + 0.20F * this.d - 0.12F * weave, -0.85F - 0.25F * this.c - 0.25F * lead + 0.2F * wave(t, 14.5F, this.e));
			// Hops from one foot to the other.
			foot(v, RIGHT_FOOT, 1.4F, 1.1F * Math.max(0.0F, -weave - 0.25F), -2.3F * lead);
			foot(v, LEFT_FOOT, 1.4F, 1.1F * Math.max(0.0F, weave - 0.25F), 2.3F * lead);
			System.arraycopy(v, 0, this.other, 0, SIZE);
			taunt(v, t);
			mix(v, this.other, this.meant);
		}

		/** Between two blows: feints, screams, slaps itself awake. */
		private void taunt(float[] v, float t) {
			float period = 46.0F + 34.0F * this.e;
			float at = t / period + this.d;
			int cell = MathHelper.floor(at);
			float go = (at - cell) * period;
			int hand = share(800 + cell) > 0.5F ? RIGHT_ARM : LEFT_ARM;
			int other = hand == RIGHT_ARM ? LEFT_ARM : RIGHT_ARM;
			switch ((int) (share(900 + cell) * 5.0F)) {
				case 0, 1 -> { // As if to jump at you, and back again.
					float dart = smooth(ramp(go, 0.0F, 3.0F)) * (1.0F - smooth(ramp(go, 5.0F, 13.0F)));
					v[PUSH] += 3.2F * dart;
					v[LEAN] += 0.30F * dart;
					v[NOD] -= 0.25F * dart;
					v[JAW] += 0.32F * dart;
					limb(v, hand, -1.75F, 0.1F, 0.25F, -0.35F, 0.9F * dart);
					limb(v, other, 0.75F, 0.0F, 0.30F, -0.9F, 0.9F * dart);
				}
				case 2 -> { // Arms wide, screaming.
					float w = smooth(ramp(go, 0.0F, 4.0F)) * (1.0F - smooth(ramp(go, 20.0F, 28.0F)));
					float shake = wave(t, 2.9F, 0.0F);
					v[LEAN] += (-0.12F + 0.02F * shake) * w;
					v[NOD] += (-0.30F + 0.05F * shake) * w;
					v[SHAKE] += 0.10F * wave(t, 6.0F, 0.0F) * w;
					v[JAW] += SCREAM * w;
					limb(v, RIGHT_ARM, 0.25F, 0.0F, 1.05F + 0.06F * shake, -0.8F, w);
					limb(v, LEFT_ARM, 0.25F, 0.0F, 1.05F - 0.06F * shake, -0.8F, w);
				}
				case 3 -> { // Beckons: come on.
					float w = smooth(ramp(go, 0.0F, 4.0F)) * (1.0F - smooth(ramp(go, 22.0F, 29.0F)));
					limb(v, hand, -1.25F, 0.05F, 0.25F, -0.95F + 0.65F * wave(t, 7.0F, 0.0F), w);
					limb(v, other, 0.45F, 0.0F, 0.25F, -0.6F, w);
					v[NOD] += (-0.10F + 0.10F * wave(t, 7.0F, 0.0F)) * w;
				}
				default -> { }
			}
		}

		private void stride(float[] v, float t, Input in) {
			clear(v);
			float run = running();
			float stance = stance();
			float limp = 0.30F * this.f * (1.0F - 0.75F * run);
			boolean bad = this.e > 0.5F;
			// Shoulders and arms are a pendulum: as long to the back as to the front, whatever share of the stride the boots stand.
			float beat = this.phase - 0.5F * stance + 0.25F;
			float right = MathHelper.cos(TAU * beat);
			float left = -right;
			foot(v, RIGHT_FOOT, MathHelper.lerp(run, 0.25F + 0.5F * this.e, -0.35F), 0.0F, 0.0F);
			foot(v, LEFT_FOOT, MathHelper.lerp(run, 0.25F + 0.5F * this.e, -0.35F), 0.0F, 0.0F);
			// Lowest over the standing leg in a run, and thrown up between two steps; in a walk the other way round.
			float twice = MathHelper.cos(2.0F * TAU * (this.phase - 0.5F * stance));
			// 1 over the right leg, -1 over the left.
			float over = MathHelper.cos(TAU * (this.phase - 0.5F * stance));
			v[DROP] = MathHelper.lerp(run, 0.85F + 0.5F * this.a - 0.8F * twice, 0.85F + 1.45F * twice) + limp * 2.6F * Math.max(0.0F, bad ? over : -over);
			float ahead = MathHelper.clamp(this.forward, -0.6F, 1.0F);
			v[LEAN] = MathHelper.lerp(run, 0.03F + 0.09F * this.a, 0.17F + 0.10F * this.b) * ahead
					+ MathHelper.clamp(this.accelerating * 0.35F, -0.16F, 0.24F) + MathHelper.lerp(run, 0.02F, 0.04F) * twice;
			float swing = 0.5F * (left - right);
			v[TWIST] = swing * MathHelper.lerp(run, -0.26F, -0.52F);
			v[SWAY] = -MathHelper.lerp(run, 0.07F, 0.05F) * over * (this.d > 0.5F ? 1.0F : 0.6F) + 0.1F * MathHelper.clamp(this.sideways, -1.0F, 1.0F);
			v[HIP_X] = -MathHelper.lerp(run, 1.35F, 0.6F) * over;
			// The hips go with the leg that swings forward and sink on its side.
			v[HIP_TWIST] = MathHelper.lerp(run, 0.36F, 0.52F) * swing;
			v[HIP_SWAY] = MathHelper.lerp(run, 0.17F, 0.15F) * over;
			// They tip forward as a leg pushes off behind and roll back in below the belly as its knee comes through.
			v[HIP_LEAN] = MathHelper.lerp(run, 0.09F, 0.17F) * MathHelper.cos(2.0F * TAU * (this.phase - 0.85F * stance)) * Math.max(0.0F, this.forward);
			v[PUSH] += MathHelper.lerp(run, 0.5F, 0.8F) * MathHelper.cos(2.0F * TAU * (this.phase - 0.95F * stance)) * Math.max(0.0F, this.forward);
			v[NOD] = MathHelper.lerp(run, 0.02F + 0.06F * this.a, -0.04F) - MathHelper.lerp(run, 0.04F, 0.07F) * twice;
			v[TILT] = 0.24F * (this.b - 0.5F) + MathHelper.lerp(run, 0.05F, 0.13F) * swing;
			v[SHRUG] = MathHelper.lerp(run, 0.2F, 0.8F) - 0.4F * twice;
			// Panting in step, and now and then a scream.
			v[JAW] = MathHelper.lerp(run, 0.03F, 0.15F + 0.06F * twice) + SCREAM * run * smooth(ramp(glance(t, 34.0F, 13, 4.0F), 0.25F, 0.6F));
			v[SHAKE] = 0.50F * (1.0F - run) * (1.0F - this.alert) * glance(t, 38.0F, 6, 3.0F) + 0.10F * run * swing;
			// The legs carry on while something runs through the rest.
			float jerk = pulse(t, 64.0F + 40.0F * this.c, 14, 0.10F) * wave(t, 3.6F, 0.0F);
			v[TILT] += 0.32F * jerk;
			v[TWIST] += 0.16F * jerk;
			v[LEAN] += 0.10F * Math.abs(jerk);
			// Opposite arm to opposite leg, and never both alike.
			float keenRight = 0.85F + 0.35F * this.c;
			float keenLeft = 0.85F + 0.35F * this.d;
			// The hand drags behind the elbow.
			float late = MathHelper.cos(TAU * (beat - 0.09F));
			walkArm(v, RIGHT_ARM, right, late, run, keenRight, this.e);
			walkArm(v, LEFT_ARM, left, -late, run, keenLeft, this.f);
			if (run > 0.0F) {
				float style = share(9);
				if (style < 0.12F) { // One hand already reaching for you, the other arm rowing for both.
					limb(v, this.c > 0.5F ? RIGHT_ARM : LEFT_ARM, -1.45F + 0.25F * swing, 0.1F, 0.12F, -0.40F + 0.2F * twice, 0.85F * run * this.alert);
				} else if (style < 0.26F) { // Arms trailing behind.
					limb(v, RIGHT_ARM, 0.70F + 0.35F * right, 0.0F, 0.26F, -0.30F + 0.15F * late, 0.8F * run);
					limb(v, LEFT_ARM, 0.70F + 0.35F * left, 0.0F, 0.26F, -0.30F - 0.15F * late, 0.8F * run);
				} else if (style < 0.50F) { // Clawing their way forward, from far in front to far behind.
					limb(v, RIGHT_ARM, -0.30F + 1.35F * right, 0.05F, 0.24F, -0.75F + 0.35F * late, 0.85F * run);
					limb(v, LEFT_ARM, -0.30F + 1.35F * left, 0.05F, 0.24F, -0.75F - 0.35F * late, 0.85F * run);
				} else if (style < 0.56F) { // One arm flung about overhead.
					limb(v, this.c > 0.5F ? RIGHT_ARM : LEFT_ARM, -2.45F + 0.35F * wave(t, 9.0F, 0.0F), 0.0F, 0.45F, -0.8F + 0.4F * wave(t, 9.0F, 0.3F), 0.85F * run);
				}
			}
			if (in.armed && run > 0.0F) {
				int hand = in.leftHanded ? LEFT_ARM : RIGHT_ARM;
				v[hand + 3] = MathHelper.lerp(0.5F * run, v[hand + 3], -1.0F);
			}
			bend(v);
		}

		/** What throws them outward in a bend, measured from the way they really take, against their weight: that is how far they lean in. */
		private void corner(Input in, float ticks, boolean moves) {
			float cos = MathHelper.cos(in.turned * MathHelper.RADIANS_PER_DEGREE);
			float sin = MathHelper.sin(in.turned * MathHelper.RADIANS_PER_DEGREE);
			// The speed so far, seen from the body as it has turned.
			float right = this.fastRight * cos - this.fastFront * sin;
			float front = this.fastFront * cos + this.fastRight * sin;
			float ease = 1.0F - (float) Math.exp(-0.5F * ticks);
			float unit = moves ? 16.0F / in.size / ticks : 0.0F;
			this.fastRight = right + ((float) in.right * unit - right) * ease;
			this.fastFront = front + ((float) in.front * unit - front) * ease;
			float fast = (float) Math.hypot(this.fastRight, this.fastFront);
			float pull = 0.0F;
			if (fast > 0.5F) {
				float gainRight = (this.fastRight - right) / ticks;
				float gainFront = (this.fastFront - front) / ticks;
				pull = (gainRight * this.fastFront - gainFront * this.fastRight) / fast * ramp(fast, 1.0F, 2.6F);
			}
			float want = MathHelper.clamp((float) Math.atan(pull / GRAVITY), -LEAN_IN, LEAN_IN);
			this.corner += (want - this.corner) * (1.0F - (float) Math.exp(-0.4F * ticks));
		}

		/** The whole body tips over its boots, which stay where they are: hips in, outer leg long, inner arm low, the eyes level and already round the bend. */
		private void bend(float[] v) {
			float in = this.corner;
			float much = Math.abs(in);
			if (much < 0.004F) { return; }
			v[HIP_X] -= HIP * MathHelper.sin(in);
			v[DROP] += HIP * (1.0F - MathHelper.cos(in));
			// A third of the way the back bends goes to the hips anyway.
			v[SWAY] -= in;
			v[HIP_SWAY] -= 0.65F * in;
			v[TWIST] += 0.35F * in;
			v[SHAKE] += 0.55F * in;
			int inner = in > 0.0F ? RIGHT_ARM : LEFT_ARM;
			int outer = in > 0.0F ? LEFT_ARM : RIGHT_ARM;
			v[inner + 2] += 0.55F * much;
			v[inner + 3] *= 1.0F - 0.9F * much;
			v[outer + 2] += 1.5F * much;
			v[outer] -= 0.5F * much;
			v[in > 0.0F ? LEFT_FOOT : RIGHT_FOOT] += 3.0F * much;
		}

		/** Swings from the shoulder, farther to the back than to the front; the elbow opens behind the body and closes before it. */
		private static void walkArm(float[] v, int at, float back, float late, float run, float keen, float habit) {
			arm(v, at, MathHelper.lerp(run, 0.58F * keen * back + 0.04F, 1.08F * keen * back + 0.22F), MathHelper.lerp(run, 0.0F, 0.10F),
					MathHelper.lerp(run, 0.07F + 0.08F * habit, 0.10F + 0.08F * habit),
					MathHelper.lerp(run, -0.24F - 0.22F * habit + 0.20F * late, -1.10F - 0.20F * habit + 0.52F * late));
		}

		private void aloft(float[] v, float t) {
			clear(v);
			float up = ramp(this.rise, -0.12F, 0.22F);
			float far = ramp(this.airTime, 8.0F, 18.0F);
			boolean lead = this.leading;
			int first = lead ? RIGHT_FOOT : LEFT_FOOT;
			int second = lead ? LEFT_FOOT : RIGHT_FOOT;
			float kick = wave(t, 11.0F, 0.0F) * far;
			v[LEAN] = MathHelper.lerp(up, 0.08F, 0.20F) - 0.15F * far;
			v[TWIST] = (lead ? -0.2F : 0.2F) * up + 0.12F * kick;
			v[NOD] = MathHelper.lerp(up, 0.28F, -0.22F);
			v[JAW] = 0.26F;
			v[SHRUG] = 1.0F;
			foot(v, first, 0.4F, MathHelper.lerp(up, 2.2F, 5.4F) + 1.4F * kick, MathHelper.lerp(up, 2.6F, 4.6F));
			foot(v, second, 0.6F, MathHelper.lerp(up, 1.2F, 1.4F) - 1.4F * Math.min(0.0F, kick), MathHelper.lerp(up, -1.8F, -6.4F));
			v[first + 3] = 0.35F;
			v[second + 3] = 0.8F;
			float flail = 0.5F * far;
			arm(v, RIGHT_ARM, MathHelper.lerp(up, lead ? 0.55F : -0.85F, lead ? 0.95F : -1.5F) + flail * wave(t, 7.0F, 0.0F), 0.0F, MathHelper.lerp(up, 0.95F, 0.3F) + 0.5F * far, -0.7F);
			arm(v, LEFT_ARM, MathHelper.lerp(up, lead ? -0.85F : 0.55F, lead ? -1.5F : 0.95F) + flail * wave(t, 7.6F, 0.4F), 0.0F, MathHelper.lerp(up, 0.95F, 0.3F) + 0.5F * far, -0.7F);
			// Everybody comes down in their own way.
			float down = 1.0F - up;
			float style = share(31);
			if (style < 0.20F) { // Pouncing, claws first.
				v[LEAN] += 0.28F * down;
				v[NOD] -= 0.35F * down;
				limb(v, RIGHT_ARM, -2.1F + 0.3F * this.c, 0.1F, 0.25F, -0.75F, 0.9F * down);
				limb(v, LEFT_ARM, -2.1F + 0.3F * this.d, 0.1F, 0.25F, -0.75F, 0.9F * down);
			} else if (style < 0.65F) { // One arm up for balance, the other low.
				limb(v, lead ? RIGHT_ARM : LEFT_ARM, -0.3F, 0.0F, 1.55F, -0.5F, 0.9F * down);
				limb(v, lead ? LEFT_ARM : RIGHT_ARM, 0.55F, 0.0F, 0.45F, -0.9F, 0.9F * down);
				v[SWAY] += (lead ? 0.16F : -0.16F) * down;
			}
		}

		/** Hand over hand, measured by the height gained. */
		private void climbing(float[] v) {
			clear(v);
			float pull = sin(this.climbed / 20.0F);
			v[LEAN] = 0.08F;
			v[TWIST] = 0.16F * pull;
			v[SWAY] = 0.09F * pull;
			v[HIP_X] = -0.5F * pull;
			v[DROP] = -0.2F;
			v[NOD] = -0.32F;
			arm(v, RIGHT_ARM, -2.05F - 0.62F * pull, 0.12F, 0.1F, -0.75F + 0.6F * pull);
			arm(v, LEFT_ARM, -2.05F + 0.62F * pull, 0.12F, 0.1F, -0.75F - 0.6F * pull);
			foot(v, RIGHT_FOOT, 0.7F, 3.1F - 2.7F * pull, 2.2F);
			foot(v, LEFT_FOOT, 0.7F, 3.1F + 2.7F * pull, 2.2F);
		}

		/** The legs push against the water, so the chest goes ahead and turns farther; the arms swing as on land, only out to the side and over the water. */
		private void wading(float[] v, float t) {
			float w = this.wet;
			v[LEAN] += 0.09F * w * this.moving * Math.max(0.0F, this.forward);
			v[TWIST] *= 1.0F + 0.45F * w;
			v[SWAY] *= 1.0F + 0.35F * w;
			v[SHRUG] += 0.45F * w;
			for (int arm = RIGHT_ARM; arm <= LEFT_ARM; arm += 4) {
				float way = arm == RIGHT_ARM ? 1.0F : -1.0F;
				v[arm] *= 1.0F - 0.25F * w;
				v[arm + 1] *= 1.0F - w;
				v[arm + 2] += w * (0.50F + 0.12F * way * wave(t, 31.0F, this.c));
				v[arm + 3] -= 0.40F * w;
			}
		}

		/** Upright in deep water: legs circling, hands sweeping beside the body. */
		private void treading(float[] v, float t) {
			clear(v);
			float round = t / 19.0F;
			v[LEAN] = 0.16F;
			v[NOD] = -0.3F;
			v[SWAY] = 0.05F * sin(round);
			v[DROP] = 0.5F * sin(2.0F * round);
			// Whoever floats is held up so high that they would seem to run on the water: only drawn lower, chest deep.
			v[RAISE] = -14.0F * this.sunk;
			foot(v, RIGHT_FOOT, 1.3F + 0.9F * sin(round), 2.6F + 1.6F * sin(round), 2.8F * sin(round + 0.25F) - 0.6F);
			foot(v, LEFT_FOOT, 1.3F - 0.9F * sin(round), 2.6F - 1.6F * sin(round), -2.8F * sin(round + 0.25F) - 0.6F);
			v[RIGHT_FOOT + 3] = v[LEFT_FOOT + 3] = 0.6F;
			// The hands sweep to and fro beside the body, one ahead while the other is behind.
			arm(v, RIGHT_ARM, -0.12F + 0.62F * sin(round), 0.0F, 0.80F + 0.18F * sin(round + 0.25F), -0.65F + 0.25F * sin(round + 0.15F));
			arm(v, LEFT_ARM, -0.12F - 0.62F * sin(round), 0.0F, 0.80F - 0.18F * sin(round + 0.25F), -0.65F - 0.25F * sin(round + 0.15F));
		}

		/** A brutal crawl. The body is already laid level, so what is behind the back is above the water. */
		private void swimming(float[] v) {
			clear(v);
			// The shoulder of the arm that comes over is rolled up out of the water, the other one pressed down.
			float roll = -sin(this.stroke + 0.04F);
			v[TWIST] = 0.50F * roll;
			v[HIP_TWIST] = 0.10F * roll;
			v[LEAN] = -0.06F;
			v[NOD] = -0.95F;
			// The eyes stay on the prey, whatever the shoulders do.
			v[SHAKE] = -0.42F * roll;
			v[LOOK] = 0.35F;
			v[JAW] = 0.16F;
			v[RAISE] = 0.5F * sin(2.0F * this.stroke);
			crawl(v, RIGHT_ARM, this.stroke);
			crawl(v, LEFT_ARM, this.stroke + 0.5F);
			// Two beats of the legs to every arm, from the hips and with loose knees.
			kick(v, RIGHT_FOOT, 2.0F * this.stroke);
			kick(v, LEFT_FOOT, 2.0F * this.stroke + 0.5F);
		}

		/** One arm: it reaches and glides, pulls below the body with a bent elbow, and comes back low over the water, elbow first. */
		private void crawl(float[] v, int at, float stroke) {
			float key = MathHelper.fractionalPart(stroke) * CRAWL.length;
			int k = Math.min((int) key, CRAWL.length - 1);
			float u = key - k;
			float[] a = CRAWL[(k + CRAWL.length - 1) % CRAWL.length], b = CRAWL[k], c = CRAWL[(k + 1) % CRAWL.length], d = CRAWL[(k + 2) % CRAWL.length];
			arm(v, at, through(a[0], b[0], c[0], d[0], u), 0.0F, through(a[1], b[1], c[1], d[1], u), Math.min(0.0F, through(a[2], b[2], c[2], d[2], u)));
		}

		private void kick(float[] v, int at, float beat) {
			float swing = sin(beat);
			// The toes point away, so the boot reaches farther than a flat one.
			foot(v, at, 0.15F, -2.3F + 1.2F * Math.max(0.0F, sin(beat + 0.2F)), -4.8F + 3.4F * swing);
			v[at + 3] = 1.1F;
		}

		// -------------------------------------------------------- out of the water

		/** From the middle of a level body to the crown of its head. */
		private static final float HEAD = 17.5F;
		/** From the shoulder to the palm of a stretched arm. */
		private static final float ARM = 10.2F;
		/** The rear foot comes after the front one this long after landing. */
		private static final float TRAIL = 6.0F;

		/**
		 * Follows the way out of the water. Nothing here is a clip: the hands go to the real edge as soon as they reach it and stay on
		 * that spot, the body leans as far as the bank leaves room and rises as the entity rises, so height, distance, angle and speed
		 * shape every climb.
		 */
		private void leave(Input in, float ticks, boolean fresh) {
			float unit = 16.0F / in.size;
			this.pivot = in.middle * unit;
			float cos = MathHelper.cos(in.turned * MathHelper.RADIANS_PER_DEGREE);
			float sin = MathHelper.sin(in.turned * MathHelper.RADIANS_PER_DEGREE);
			float up = (float) in.height * unit;
			for (int i = 0; i < 2; i++) {
				this.edgeFront[i] -= (float) in.front * unit;
				this.edgeUp[i] -= up;
				float right = this.gripRight[i] - (float) in.right * unit;
				float front = this.gripFront[i] - (float) in.front * unit;
				this.gripRight[i] = right * cos - front * sin;
				this.gripFront[i] = front * cos + right * sin;
				this.gripUp[i] -= up;
				// The pose needs its edge until the last of it has faded, also when they have dropped back into the water by then.
				if (in.felt && (!Float.isNaN(in.edgeFront[i]) || !this.leaving && this.out <= 0.0F)) {
					this.edgeFront[i] = in.edgeFront[i] * unit;
					this.edgeUp[i] = in.edgeUp[i] * unit;
				}
			}
			if (this.ashore && in.water && !in.ground && !this.leaving) { this.ashore = false; }
			float front = nearer(this.edgeFront);
			float height = higher(this.edgeUp);
			float over = Float.isNaN(height) ? 0.0F : MathHelper.clamp(height, -13.0F, 0.0F);
			this.beyond = !this.leaving && this.out <= 0.0F ? 0.0F : this.ashore ? Math.max(this.beyond, over) : over;
			float drawn = press(height, ticks, fresh);
			this.last = this.leaving && !Float.isNaN(drawn) ? drawn : 99.0F;
			boolean able = in.death < 0.0F && !in.riding && !in.climbing && !fresh;
			boolean near = front < 26.0F && front > -4.0F && height < 40.0F;
			float toward = ticks > 0.0F ? (float) in.front * unit / ticks : 0.0F;
			this.idle = toward > 0.25F || this.rise > 0.02F ? 0.0F : this.idle + ticks;
			// Whoever stands on the bottom takes a bank as low as this with a step, as on land.
			boolean step = this.wading && height + this.bottom < STEP;
			if (!this.leaving && able && !step && !this.ashore && in.water && !in.ground && near && height > 5.0F && this.idle <= 0.0F) {
				this.leaving = true;
				this.stood = 0.0F;
				this.hauled = height;
				this.trailing = 1.0F;
			}
			if (this.leaving && !this.ashore) {
				if (in.ground && height < 3.0F) { land(front); }
				// Swum off along the bank, fallen back, or it only hangs there.
				else if (!able || !near && !(front <= -4.0F && height < 8.0F) || this.idle > 14.0F || front < -30.0F || in.ground && height > 5.0F) { this.leaving = false; }
			}
			if (this.ashore && this.leaving) {
				// The faster they come and the lower the bank, the sooner they are on their feet.
				float time = 5.0F + 2.0F * this.a + 0.08F * Math.min(24.0F, this.hauled) - 0.7F * Math.min(4.0F, this.speed);
				this.stood = Math.min(1.0F, this.stood + ticks / time);
				this.trailing = Math.max(0.0F, this.trailing - ticks / TRAIL);
				if (!able || this.stood >= 1.0F || in.water && !in.ground) { this.leaving = false; }
			}
			if (this.ashore) {
				// The game lets a body down slowly that has stopped swimming; this one gets up by itself.
				if (in.swim <= 0.0F && !this.leaving && this.out <= 0.0F) { this.ashore = false; }
				in.swim = 0.0F;
				in.tilt = 0.0F;
			}
			float want = !this.leaving ? 0.0F : this.ashore ? 1.0F - smooth(this.stood) : smooth(ramp(front, 26.0F, 13.0F));
			float most = (0.18F + 0.05F * this.speed) * ticks;
			this.out = fresh ? 0.0F : MathHelper.clamp(want, this.out - most, this.out + most);

			// As far forward as the edge lets the chest: hardly at all right below a high bank, and over it once that is under the ribs.
			float limit = 90.0F;
			float low = -SINK * low(drawn);
			if (this.leaving && !this.ashore) {
				float above = drawn - low - this.pivot;
				if (above > 0.0F) { limit = (float) Math.toDegrees(Math.atan2(Math.max(0.0F, front - 3.4F), above)); }
			}
			// They push themselves up and stand up over the boot on the bank; nobody crawls onto it.
			float lean = MathHelper.lerp(this.out, in.tilt, Math.min(limit, this.ashore || Float.isNaN(drawn) ? 14.0F : MathHelper.lerp(smooth(ramp(drawn, 8.0F, 1.0F)), 36.0F, 14.0F)));
			if (this.out > 0.0F) { lean = Math.min(MathHelper.clamp(lean, this.tilt - 14.0F * ticks, this.tilt + 9.0F * ticks), Math.max(limit, this.tilt - 14.0F * ticks)); }
			this.tilt = lean;
			hands(in, ticks, fresh, front, height, drawn);
		}

		/** As fast as this they rise over the boot on the bank, and so long they bear on their hands before. */
		private static final float RISES = 2.6F, BEARS = 3.0F;

		/**
		 * The game shoots them up over the edge within three ticks, and no palm would lie on it for longer than one. So the body is
		 * drawn below its real place there: it stays on straight arms for a moment and then comes up over the boot, at its own pace.
		 * Returns how high the edge is above the boots of the drawn body.
		 */
		private float press(float height, float ticks, boolean fresh) {
			if (fresh || Float.isNaN(height) || !this.leaving) {
				this.press = fresh ? 0.0F : Math.min(0.0F, this.press + RISES * ticks);
				this.borne = 0.0F;
				return height - this.press;
			}
			// The edge comes down to the boots by itself as far as the arms reach.
			float before = this.last;
			// In a hurry they are up sooner.
			float rises = RISES + 0.6F * Math.min(4.0F, this.speed) + (this.ashore ? 1.0F : 0.0F);
			if (before <= REACHED && (this.holds[0] || this.holds[1])) { this.borne += ticks; }
			float least = this.borne < BEARS - 0.8F * Math.min(3.0F, this.speed) && !this.ashore ? Math.min(before, REACHED) : Math.min(before, REACHED) - rises * ticks;
			float drawn = Math.max(Math.max(height, 0.0F), least);
			this.press = Math.max(-13.0F, height - drawn);
			return height - this.press;
		}

		/** Both edges count, whichever the body meets first. */
		private static float nearer(float[] edge) { return Float.isNaN(edge[0]) ? edge[1] : Float.isNaN(edge[1]) ? edge[0] : Math.min(edge[0], edge[1]); }
		private static float higher(float[] edge) { return Float.isNaN(edge[0]) ? edge[1] : Float.isNaN(edge[1]) ? edge[0] : Math.max(edge[0], edge[1]); }

		/** So far the knees give once the edge is below the hips. */
		private static final float SINK = 1.5F;
		/** How far they are up: 1 with the edge at their boots. */
		private static float low(float height) { return smooth(ramp(height, 14.0F, 2.0F)); }

		private int leading() { return this.e > 0.5F ? 0 : 1; }

		/** The boot that is on the bank already keeps standing there, and the other one comes after. */
		private void land(float front) {
			this.ashore = true;
			int first = leading();
			for (int foot = 0; foot < 2; foot++) {
				this.footRight[foot] = homeRight(foot);
				boolean on = foot == first;
				this.footFront[foot] = on ? MathHelper.clamp(front + 3.5F, -6.0F, 9.0F) : -7.0F;
				this.step[foot] = on ? -1.0F : 0.0F;
				this.heel[foot] = 0.0F;
				this.leftRight[foot] = this.footRight[foot];
				this.leftFront[foot] = this.footFront[foot];
				this.goalRight[foot] = homeRight(foot);
				this.goalFront[foot] = homeFront(foot);
			}
		}

		private void hands(Input in, float ticks, boolean fresh, float front, float height, float drawn) {
			float tilt = this.tilt * MathHelper.RADIANS_PER_DEGREE;
			// Where the shoulders were in the last frame: over the hips, the waist and the turned chest.
			Quaternionf torso = new Quaternionf().rotationZYX(this.now[SWAY], this.now[TWIST], this.now[LEAN]);
			Vector3f neck = new Vector3f(0.0F, -WAIST, 0.0F).rotate(new Quaternionf().rotationZYX(this.now[HIP_SWAY], this.now[HIP_TWIST], this.now[HIP_LEAN]))
					.add(new Vector3f(0.0F, WAIST - HIP, 0.0F).rotate(torso)).add(this.now[HIP_X], HIP + this.now[DROP], -this.now[PUSH]);
			// Above the hips an edge is something to push on, below them only something to bend down for.
			boolean wades = this.wading && front < 13.0F && front > -3.0F && drawn < STEP + 1.0F && height + this.bottom > 6.0F && height + this.bottom < STEP;
			this.touch = to(this.touch, wades ? 1.0F : 0.0F, 0.5F, ticks, fresh);
			boolean busy = this.leaving && !this.ashore && drawn > 6.0F || wades;
			for (int turn = 0; turn < 2; turn++) {
				int i = turn == 0 ? leading() : 1 - leading();
				float side = i == 0 ? 1.0F : -1.0F;
				if (fresh) { this.grip[i] = 0.0F; this.holds[i] = false; continue; }
				Vector3f shoulder = new Vector3f(-5.0F * side, 2.0F, 0.0F).rotate(torso).add(neck);
				float high = 2.0F * HIP - shoulder.y - this.pivot;
				float shoulderRight = -shoulder.x;
				float shoulderFront = high * MathHelper.sin(tilt) - shoulder.z * MathHelper.cos(tilt);
				float shoulderUp = this.pivot + high * MathHelper.cos(tilt) + shoulder.z * MathHelper.sin(tilt) + this.now[RAISE];
				float away = (float) Math.sqrt(MathHelper.square(this.gripFront[i] - shoulderFront) + MathHelper.square(this.gripUp[i] - shoulderUp)
						+ MathHelper.square(this.gripRight[i] - shoulderRight));
				if (this.holds[i]) {
					// Lets go before it would be dragged along, or be right below the shoulder without room for the elbow.
					if (!busy || away < 4.0F && this.grip[i] > 0.5F || this.gripFront[i] < shoulderFront - 5.0F || away > (this.grip[i] >= 1.0F ? ARM : 16.0F)) { this.holds[i] = false; }
				} else if (busy && this.grip[i] <= 0.15F) {
					boolean over = this.leaving && drawn < 12.0F;
					float edge = Float.isNaN(this.edgeFront[i]) ? front : this.edgeFront[i];
					float top = Float.isNaN(this.edgeUp[i]) ? height : this.edgeUp[i];
					// First the edge; once the chest is over it the hands go on, one after the other, on top of the bank.
					float to = edge + 1.5F + 2.0F * share(40 + i);
					if (over) { to = Math.max(to, shoulderFront + 3.0F + 2.0F * share(42 + i) + 2.5F * this.speed); }
					float far = (float) Math.hypot(to - shoulderFront, top - shoulderUp);
					boolean first = turn == 0 || this.holds[1 - i] && this.grip[1 - i] > 0.5F;
					if (far < (over || wades ? ARM - 0.6F : 14.0F) && far > 4.8F && first) {
						this.holds[i] = true;
						this.gripRight[i] = side * (5.6F + 2.0F * share(44 + i));
						this.gripFront[i] = to;
						this.gripUp[i] = top + 0.6F;
					}
				}
				float most = (this.holds[i] ? 0.42F + 0.06F * this.speed : 0.30F) * ticks;
				// Stretched out for it is not yet there.
				this.grip[i] = this.holds[i] ? Math.min(away < ARM - 0.4F ? 1.0F : 0.95F, this.grip[i] + most) : Math.max(0.0F, this.grip[i] - most);
			}
		}

		/** Everything but the hands: the chest over the hands on the edge, then one boot on top with the knee high, the other leg pushing out of the water. */
		private void clambering(float[] v, float t) {
			float[] p = this.layer;
			clear(p);
			float height = higher(this.edgeUp);
			float edge = height - this.press;
			float low = this.ashore ? 1.0F : low(edge);
			float lean = this.tilt * MathHelper.RADIANS_PER_DEGREE;
			float pull = smooth(this.grip[0]) - smooth(this.grip[1]);
			float effort = 1.0F - low;
			p[RAISE] = -SINK * low + this.press;
			p[LEAN] = 0.10F;
			p[TWIST] = -0.24F * pull;
			p[SWAY] = 0.10F * pull;
			p[HIP_TWIST] = 0.16F * pull;
			// They look where they are going, not at the ground.
			p[NOD] = Math.max(-1.15F, -0.75F * (lean + p[LEAN]) - 0.1F);
			p[TILT] = 0.12F * pull + 0.05F * effort * wave(t, 5.0F, 0.0F);
			p[LOOK] = 0.35F * effort;
			p[SHRUG] = 0.4F + 0.9F * effort;
			p[JAW] = 0.12F + 0.16F * effort;
			int first = leading();
			// Off the edge the arms swing against the legs: the one beside the lifted knee goes back.
			arm(p, RIGHT_ARM, MathHelper.lerp(low, -2.1F, first == 0 ? 0.75F : -0.65F), 0.0F, 0.35F, -0.8F + 0.2F * low);
			arm(p, LEFT_ARM, MathHelper.lerp(low, -2.1F, first == 0 ? -0.65F : 0.75F), 0.0F, 0.35F, -0.8F + 0.2F * low);
			int lead = first == 0 ? RIGHT_FOOT : LEFT_FOOT;
			int rear = first == 0 ? LEFT_FOOT : RIGHT_FOOT;
			float kick = wave(t, 9.0F, 0.0F) * effort;
			float w = this.out;
			float[] kept = {v[lead], v[lead + 1], v[lead + 2], v[lead + 3], v[rear], v[rear + 1], v[rear + 2], v[rear + 3]};
			foot(p, lead, 0.6F, 1.0F, -2.5F + 2.0F * kick);
			foot(p, rear, 0.6F, 0.6F, -3.0F - 2.0F * kick);
			p[lead + 3] = p[rear + 3] = 0.9F;
			mix(v, p, w);
			if (this.ashore) {
				// Boots that stand on the ground stay there however far the body leans, so here the pose has no say.
				ground(v, lead, kept[0], kept[1] + this.beyond, kept[2], kept[3], 1.0F);
				ground(v, rear, kept[4], kept[5] + this.beyond, kept[6], kept[7], 1.0F - smooth(this.trailing) * w);
			} else {
				// The knee comes up as the edge comes down to it.
				float knee = smooth(ramp(edge, 13.0F, 7.0F));
				float arc = MathHelper.sin(MathHelper.PI * knee);
				ground(v, lead, 0.9F, height + 3.0F * arc, nearer(this.edgeFront) + 3.5F, 0.35F * (1.0F - knee), knee * w);
			}
		}

		/** Puts a boot where it belongs in the world: up from the feet of the entity and ahead of it. */
		private void ground(float[] v, int at, float out, float up, float ahead, float heel, float w) {
			float lean = this.tilt * MathHelper.RADIANS_PER_DEGREE;
			float roll = MathHelper.clamp(heel - lean, -1.0F, 1.2F);
			// The point the leg turns about is the toe or the heel, so that one has to be in the right place.
			float front = ahead - TOE;
			float high = up;
			if (roll <= 0.0F) {
				front -= (HEEL - TOE) * MathHelper.cos(heel);
				high += (HEEL - TOE) * MathHelper.sin(heel);
			}
			v[at] = MathHelper.lerp(w, v[at], out);
			v[at + 1] = MathHelper.lerp(w, v[at + 1], upright(front, high, v[RAISE]));
			v[at + 2] = MathHelper.lerp(w, v[at + 2], forward(front, high, v[RAISE]) + (roll > 0.0F ? TOE : HEEL));
			v[at + 3] = MathHelper.lerp(w, v[at + 3], roll);
		}

		/** From the world into the leaning body: how high above its soles. */
		private float upright(float front, float up, float raise) {
			float lean = this.tilt * MathHelper.RADIANS_PER_DEGREE;
			return this.pivot + (up - raise - this.pivot) * MathHelper.cos(lean) + front * MathHelper.sin(lean);
		}

		/** From the world into the leaning body: how far before it. */
		private float forward(float front, float up, float raise) {
			float lean = this.tilt * MathHelper.RADIANS_PER_DEGREE;
			return front * MathHelper.cos(lean) - (up - raise - this.pivot) * MathHelper.sin(lean);
		}

		private void holdOn(float[] v) {
			float free = 1.0F - blowWeight();
			for (int i = 0; i < 2; i++) {
				int at = i == 0 ? RIGHT_GRIP : LEFT_GRIP;
				float w = smooth(this.grip[i]);
				// Down onto the spot from well above, or the hand would come through the corner of the block.
				float up = this.gripUp[i] + (this.holds[i] ? 8.0F : 2.5F) * (1.0F - w);
				v[at] = -this.gripRight[i];
				v[at + 1] = 2.0F * HIP - upright(this.gripFront[i], up, v[RAISE]);
				v[at + 2] = -forward(this.gripFront[i], up, v[RAISE]);
				v[at + 3] = w * free * Math.max(this.touch, ramp(this.out, 0.0F, 0.4F));
			}
		}

		// -------------------------------------------------------- uneven ground

		private static final int PROBES = 17, EDGES = 5;
		/** The ground is looked at every so far along the way, the first time this far behind the middle. */
		private static final float PROBE = 3.0F, BEHIND = 9.0F;
		/** Higher than this nobody steps or hops, and what is farther down is no step but a fall. */
		private static final float STEP = 21.5F;
		/** Where a boot tries to stand, along the way they go. */
		private static final float[] TRIES = {0.0F, 2.0F, -2.0F, 4.0F, -4.0F, 6.0F, -6.0F};

		/**
		 * The game moves a body over a hill in hops: up at once, held at the edge, over it and down again. Here the ground itself
		 * decides. The body goes along the slope that the steps make, as far from its real place as that takes, and the boots look for
		 * footholds of their own. Nothing is a clip: height, distance and speed shape every step.
		 */
		private void terrain(Input in, float ticks, boolean fresh, boolean unable) {
			boolean able = in.soil != null && !unable && (!in.water || this.wading) && !in.riding && in.swim <= 0.0F && this.out <= 0.0F && !this.vaulting && this.vault <= 0.0F && !in.brute;
			this.soil = able ? in.soil : null;
			float unit = 16.0F / in.size;
			float up = able && this.air <= 0.6F ? (float) in.height * unit : 0.0F;
			float fade = able ? 1.0F : (float) Math.exp(-0.5F * ticks);
			float cos = MathHelper.cos(in.turned * MathHelper.RADIANS_PER_DEGREE);
			float sin = MathHelper.sin(in.turned * MathHelper.RADIANS_PER_DEGREE);
			for (int foot = 0; foot < 2; foot++) {
				this.footUp[foot] = fresh ? 0.0F : MathHelper.clamp(this.footUp[foot] - up, -24.0F, 24.0F) * fade;
				this.leftUp[foot] = fresh ? 0.0F : MathHelper.clamp(this.leftUp[foot] - up, -24.0F, 24.0F) * fade;
				this.goalUp[foot] = fresh ? 0.0F : MathHelper.clamp(this.goalUp[foot] - up, -24.0F, 24.0F) * fade;
				this.aimUp[foot] -= up;
				float right = this.aimRight[foot] - (float) in.right * unit;
				float front = this.aimFront[foot] - (float) in.front * unit;
				this.aimRight[foot] = right * cos - front * sin;
				this.aimFront[foot] = front * cos + right * sin;
			}
			this.heave = fresh ? 0.0F : (this.heave - up) * fade;
			this.hips = fresh ? HIP : this.hips - up;
			this.baseUp -= up;
			if (!able || fresh) {
				this.hopping = this.known = false;
				this.probed = Integer.MIN_VALUE;
			} else {
				this.probeWay += ((float) in.front * this.forward + (float) in.right * this.sideways) * unit;
				for (int i = 0; i < PROBES; i++) { this.probe[i] -= (float) in.height * unit; }
				if (this.probed != MathHelper.floor(in.age)) {
					this.probed = MathHelper.floor(in.age);
					// Whoever stands about has their boots to feel the ground with.
					this.known = (this.speed > 0.15F || !in.ground) && look();
				}
				if (this.gait) { this.hopping = false; } else { hop(in, ticks); }
			}
			this.unseen = fresh ? 0.0F : this.unseen + ticks;
			if (fresh) {
				this.gait = this.lands = false;
				this.hipSpeed = 0.0F;
			} else if (!able && this.gait) { abandon(); }
			float want = 0.0F;
			float slope = 0.0F;
			if (this.known && (in.ground || this.hopping)) {
				float ahead = this.hopping && this.upward ? 4.0F : 0.0F;
				// Once they are up they stand up: the drop behind them pulls nobody down.
				for (float at = -6.0F; at < 9.0F; at += 3.5F) {
					float high = at < 0.0F ? Math.max(ground(at + ahead), ground(ahead)) : ground(at + ahead);
					// Nobody sinks down before a block they are about to step off.
					want += 0.2F * (high < -8.5F && in.ground ? 0.0F : high);
				}
				// Before they are really on their way up they only begin to rise.
				want = MathHelper.clamp(want, -9.0F, this.hopping ? 5.0F : 3.0F) * (this.hopping ? 1.0F : this.moving);
				// The body has to come up for a boot that waits to be set down on the step, or already stands there.
				for (int foot = 0; this.hopping && foot < 2; foot++) {
					float high = planted(foot) ? this.footUp[foot] - 1.5F : this.rough[foot] && this.step[foot] > 0.3F ? this.aimUp[foot] - 7.0F : -99.0F;
					want = Math.max(want, Math.min(0.0F, high));
				}
				slope = MathHelper.clamp((ground(14.0F) - ground(-6.0F)) / 20.0F, -1.0F, 1.0F);
			}
			if (!this.gait) { this.heave = fresh ? 0.0F : MathHelper.clamp(this.heave + (want - this.heave) * (1.0F - (float) Math.exp(-(able ? 0.6F : 1.0F) * ticks)), -16.0F, 14.0F); }
			this.grade = to(this.grade, slope, 0.22F, ticks, fresh);
			float effort = 0.0F;
			if (this.soil != null && !this.gait) {
				int upper = this.footUp[0] >= this.footUp[1] ? 0 : 1;
				effort = ramp(this.footUp[upper] - this.heave, 3.0F, 12.0F) * Math.max(this.moving, this.hopping ? 1.0F : 0.0F);
				if (effort > 0.0F) { this.workSide += ((upper == 0 ? 1.0F : -1.0F) - this.workSide) * (1.0F - (float) Math.exp(-0.7F * ticks)); }
			}
			if (this.gait) {
				// The knee that goes up, and then pushes.
				float high = Math.max(this.before16, 0.0F) * ramp(this.hips - this.baseUp, 11.5F, 8.0F), next = Math.max(this.climbed16, 0.0F) * smooth(ramp(this.step[this.lead], 0.15F, 0.6F));
				effort = Math.max(high, next);
				if (effort > 0.0F) { this.workSide += (((next >= high ? this.lead : 1 - this.lead) == 0 ? 1.0F : -1.0F) - this.workSide) * (1.0F - (float) Math.exp(-0.7F * ticks)); }
			}
			this.work = to(this.work, effort, 0.55F, ticks, fresh);
			float down = this.gait ? Math.max(0.0F, -this.climbed16) * smooth(ramp(this.step[this.lead], 0.2F, 0.6F)) : 0.0F;
			if (down > 0.0F) { this.dipSide += ((this.lead == 0 ? 1.0F : -1.0F) - this.dipSide) * (1.0F - (float) Math.exp(-0.7F * ticks)); }
			this.nearing = to(this.nearing, down > 0.0F ? smooth(ramp(this.step[this.lead], 0.4F, 0.95F)) : 0.0F, 0.8F, ticks, fresh);
			this.dip = to(this.dip, down, 0.45F, ticks, fresh);
		}

		/** Looks along the way from the middle outward. Behind a gap or a wall nothing counts any more. False when there is no ground below at all. */
		private boolean look() {
			this.probeWay = 0.0F;
			int middle = (int) (BEHIND / PROBE);
			float length = Math.max(0.2F, (float) Math.hypot(this.forward, this.sideways));
			float front = this.forward / length, right = this.sideways / length;
			this.probe[middle] = this.soil.at(0.0F, 0.0F);
			if (this.probe[middle] > STEP || this.probe[middle] < (this.gait ? -40.0F : -STEP)) { return false; }
			for (int way = -1; way <= 1; way += 2) {
				boolean end = false;
				for (int i = middle + way; i >= 0 && i < PROBES; i += way) {
					float last = this.probe[i - way];
					float at = PROBE * i - BEHIND;
					float high = end ? last : this.soil.at(at * right, at * front);
					end |= Math.abs(high - last) > STEP;
					this.probe[i] = end ? last : high;
				}
			}
			return true;
		}

		/** The ground this far ahead on the way they go. */
		private float ground(float ahead) {
			float at = MathHelper.clamp((ahead + this.probeWay + BEHIND) / PROBE, 0.0F, PROBES - 1.001F);
			int i = (int) at;
			return MathHelper.lerp(at - i, this.probe[i], this.probe[i + 1]);
		}

		/** Whether this leaving of the ground is a step up or down, and not a jump or a fall. */
		private void hop(Input in, float ticks) {
			if (this.hopping) {
				// One step after the other, without the game ever setting them down, as long as a boot finds ground.
				this.hopped = planted(0) || planted(1) ? Math.min(this.hopped + ticks, 8.0F) : this.hopped + ticks;
				boolean arrived = in.ground && this.hopped > 1.0F && ground(0.0F) > -1.5F;
				// So it was a jump off the edge after all.
				boolean leaps = !this.upward && this.rise > 0.12F;
				if (arrived || leaps || !this.known || this.hopped > 16.0F) { this.hopping = false; }
			} else if (this.known && (!in.ground || ground(0.0F) < -3.0F) && this.airTime < 2.5F && this.air < 0.6F) {
				float here = ground(0.0F);
				float high = here, low = here;
				for (float at = 0.0F; at <= 18.0F; at += 3.0F) {
					high = Math.max(high, ground(at));
					if (ground(at) > -STEP) { low = Math.min(low, ground(at)); }
				}
				if (high - here > 5.0F || this.rise < 0.05F && (low < -3.0F && low > -STEP)) {
					this.hopping = true;
					this.upward = high - here > 5.0F;
					this.hopped = 0.0F;
				}
			}
		}

		/** Nothing came of it: the boots go back to where the ground is. */
		private void abandon() {
			this.gait = false;
			this.lands = true;
			for (int foot = 0; foot < 2; foot++) {
				if (planted(foot)) { continue; }
				this.step[foot] = 0.5F;
				this.footUp[foot] -= swung(0.5F, running());
				this.leftUp[foot] = this.goalUp[foot] = this.footUp[foot];
				this.leftRight[foot] = this.goalRight[foot] = this.footRight[foot];
				this.leftFront[foot] = this.goalFront[foot] = this.footFront[foot];
				this.aimRight[foot] = this.footRight[foot];
				this.aimFront[foot] = this.footFront[foot];
				this.rough[foot] = false;
				this.sought[foot] = Integer.MIN_VALUE;
			}
		}

		/** Finds the foothold nearest to where the boot would go: the whole sole on it if possible, and within reach of the leg. */
		private void seek(Input in, int foot, float right, float front) {
			this.sought[foot] = MathHelper.floor(in.age);
			this.rough[foot] = false;
			this.aimUp[foot] = 0.0F;
			this.aimRight[foot] = right;
			this.aimFront[foot] = front;
			if (this.soil == null) { return; }
			float length = Math.max(0.2F, (float) Math.hypot(this.forward, this.sideways));
			float wayFront = this.striding ? this.forward / length : 1.0F, wayRight = this.striding ? this.sideways / length : 0.0F;
			float low = this.hopping ? -STEP : this.striding ? -8.0F : -6.0F;
			float high = this.hopping ? STEP : 8.5F;
			float best = 90.0F;
			for (float go : TRIES) {
				float r = right + go * wayRight, f = front + go * wayFront;
				float middle = this.soil.at(r, f), toe = this.soil.at(r, f - TOE - 0.5F), heel = this.soil.at(r, f - HEEL + 0.3F);
				float up = Math.max(middle, Math.max(toe, heel));
				// Beside a wall there is no room for the boot.
				if (up > high || up < low) { continue; }
				int hollow = (middle < up - 2.5F ? 1 : 0) + (toe < up - 2.5F ? 1 : 0) + (heel < up - 2.5F ? 1 : 0);
				float cost = Math.abs(go) + 3.5F * hollow;
				if (cost < best) {
					best = cost;
					this.aimRight[foot] = r;
					this.aimFront[foot] = f;
					this.aimUp[foot] = up;
					this.rough[foot] = go != 0.0F || Math.abs(up) > 0.5F;
				}
				if (go == 0.0F && hollow == 0) { return; }
			}
		}

		/** The highest ground below a boot there. */
		private float sole(float right, float front) {
			return Math.max(this.soil.at(right, front), Math.max(this.soil.at(right, front - TOE - 0.5F), this.soil.at(right, front - HEEL + 0.3F)));
		}

		/** Now and then a boot that stands feels whether its ground is still there. */
		private void settle(Input in, int foot, float ticks) {
			if ((MathHelper.floor(in.age) + 2 * foot) % 4 == 0 && MathHelper.floor(in.age) != MathHelper.floor(in.age - ticks)) {
				float up = sole(this.footRight[foot], this.footFront[foot]);
				if (Math.abs(up - this.footUp[foot]) < 9.0F) { this.footUp[foot] = up; }
				else if (!this.striding && this.step[foot] < 0.0F) { seek(in, foot, homeRight(foot), homeFront(foot)); }
			}
		}

		/** The body has gone where this leg cannot follow any more. */
		private boolean strained(int foot) {
			if (this.soil == null) { return false; }
			float hip = HIP + this.heave - this.footUp[foot] - Math.max(0.0F, this.give);
			return hip > HIP + 1.0F && (behind(foot) > 1.0F || hip > HIP + 8.0F) && Math.hypot(hip, Math.hypot(this.footRight[foot] - homeRight(foot), this.footFront[foot])) > HIP + 2.6F;
		}

		/** Uphill into the slope and over the leg that lifts them, the farther the higher the step; downhill back, low and with the arms out. */
		private void slope(float[] v) {
			float go = Math.max(this.moving, this.hopping ? 1.0F : 0.0F);
			float up = Math.max(0.0F, this.grade) * go, down = Math.max(0.0F, -this.grade) * go;
			float work = this.work, dip = this.dip;
			if (up + down + work + dip < 0.01F) { return; }
			float run = running();
			float side = this.workSide;
			v[LEAN] += 0.10F * up + 0.10F * work - (0.08F + 0.06F * run) * down;
			v[NOD] += -0.06F * up - 0.08F * work + 0.20F * down;
			v[HIP_X] -= 1.5F * side * work;
			// The hip goes up and forward with the knee and rolls in below the belly; down it sinks and reaches with the leg.
			v[HIP_SWAY] += 0.22F * side * work - 0.24F * this.dipSide * dip;
			v[HIP_TWIST] -= 0.30F * side * work + 0.34F * this.dipSide * dip;
			v[HIP_LEAN] += MathHelper.lerp(this.nearing, 0.24F, -0.06F) * dip - 0.30F * work;
			v[LEAN] += MathHelper.lerp(this.nearing, 0.08F, -0.06F) * dip;
			v[HIP_X] += 1.3F * this.dipSide * dip;
			v[TWIST] += 0.22F * side * work;
			v[SWAY] += 0.08F * side * work;
			v[SHRUG] += 0.6F * work + 0.4F * down;
			v[JAW] += 0.14F * work;
			v[DROP] += 0.9F * down;
			int near = side > 0.0F ? RIGHT_ARM : LEFT_ARM;
			int far = near == RIGHT_ARM ? LEFT_ARM : RIGHT_ARM;
			float much = work * Math.abs(side);
			// The other arm is thrown up with the knee.
			v[far] -= (0.45F + 0.35F * run) * much;
			v[near] += (0.30F + 0.20F * run) * much;
			// The arms float up as they fall.
			float aloft = dip * this.nearing * (0.45F + 0.35F * run);
			v[RIGHT_ARM + 2] += aloft * (0.8F + 0.4F * this.c);
			v[LEFT_ARM + 2] += aloft * (0.8F + 0.4F * this.d);
			v[RIGHT_ARM + 3] += 0.35F * aloft;
			v[LEFT_ARM + 3] += 0.35F * aloft;
			float wide = down * (0.35F + 0.35F * this.c);
			v[RIGHT_ARM + 2] += wide;
			v[LEFT_ARM + 2] += down * (0.35F + 0.35F * this.d);
			v[RIGHT_ARM] += 0.25F * down;
			v[LEFT_ARM] += 0.25F * down;
		}

		// -------------------------------------------------------- over something low

		/** Follows a jump over a wall or a rail that they really make. The edges stay where they are in the world; when it is over is up to them. */
		private void vault(Input in, float ticks, boolean unable) {
			float unit = 16.0F / in.size;
			this.barFront -= (float) in.front * unit;
			this.barBack -= (float) in.front * unit;
			this.barUp -= (float) in.height * unit;
			if (this.vaulting) {
				this.vaulted += ticks;
				if (unable || this.barBack < -7.0F || in.ground && this.vaulted > 2.0F || this.vaulted > 18.0F) { this.vaulting = false; }
			} else if (!unable && !Float.isNaN(in.barFront) && !in.ground && this.speed > 1.6F && this.vault <= 0.0F) {
				this.vaulting = true;
				this.vaulted = 0.0F;
				this.barFront = in.barFront * unit;
				this.barBack = in.barBack * unit;
				this.barUp = in.barUp * unit;
				this.barHigh = this.barUp;
				// The free hand if the other one holds something.
				this.vaultHand = in.armed || in.ranged ? in.leftHanded ? 0 : 1 : this.c > 0.5F ? 0 : 1;
			}
			float want = this.vaulting ? smooth(ramp(this.barFront, 19.0F, 7.0F)) * smooth(ramp(this.barBack, -6.0F, 1.0F)) : 0.0F;
			float most = 0.34F * ticks;
			this.vault = unable ? Math.max(0.0F, this.vault - most) : MathHelper.clamp(want, this.vault - most, this.vault + most);
			if (this.vault <= 0.0F) { this.barGrip = 0.0F; }
		}

		/** One hand on top, the body low over it and both legs swung round on the other side. */
		private void vaulting(float[] v) {
			float[] p = this.other;
			System.arraycopy(v, 0, p, 0, SIZE);
			float side = this.vaultHand == 0 ? 1.0F : -1.0F;
			int hold = this.vaultHand == 0 ? RIGHT_ARM : LEFT_ARM;
			int free = this.vaultHand == 0 ? LEFT_ARM : RIGHT_ARM;
			int near = this.vaultHand == 0 ? RIGHT_FOOT : LEFT_FOOT;
			int far = this.vaultHand == 0 ? LEFT_FOOT : RIGHT_FOOT;
			// As low as the arm needs it, but never into the ground.
			float above = this.barHigh - this.barUp;
			p[RAISE] = -MathHelper.clamp(12.5F - this.barHigh + above, 0.0F, Math.min(11.0F, Math.max(0.0F, above)));
			p[LEAN] = 0.42F;
			p[SWAY] = -0.42F * side;
			p[HIP_SWAY] = -0.45F * side;
			p[TWIST] = 0.25F * side;
			p[HIP_TWIST] = -0.25F * side;
			p[NOD] = -0.45F;
			p[TILT] = 0.0F;
			p[JAW] = 0.22F;
			p[SHRUG] = 0.6F;
			p[HIP_X] = 1.5F * side;
			p[DROP] = 0.0F;
			// The soles stay over the top of it, however low the body goes.
			float up = MathHelper.clamp(this.barUp - p[RAISE] + 1.5F, 4.0F, 10.5F);
			foot(p, far, 8.0F, up, 1.0F);
			foot(p, near, -4.0F, up - 0.8F, 3.0F);
			p[far + 3] = p[near + 3] = 0.5F;
			limb(p, hold, -0.9F, 0.0F, 0.3F, -0.3F, 1.0F);
			limb(p, free, 0.75F, 0.0F, 0.85F, -0.7F, 1.0F);
			for (int i = 0; i < RIGHT_GRIP; i++) { v[i] = MathHelper.lerp(this.vault, v[i], p[i]); }
		}

		/** The palm goes onto the top and stays on its spot until the body has left it behind. */
		private void holdBar(float[] v) {
			boolean right = this.vaultHand == 0;
			float side = right ? 1.0F : -1.0F;
			int grip = right ? RIGHT_GRIP : LEFT_GRIP;
			float front = this.barFront + Math.min(3.0F, 0.5F * (this.barBack - this.barFront));
			boolean holds = this.vaulting && front > -4.5F && front < 11.0F;
			this.barGrip = MathHelper.clamp(this.barGrip + (holds ? 0.45F : -0.35F) * this.ticks, 0.0F, 1.0F);
			v[grip] = -6.5F * side;
			v[grip + 1] = 2.0F * HIP - (this.barUp + 0.4F - v[RAISE]);
			v[grip + 2] = -front;
			v[grip + 3] = smooth(this.barGrip) * Math.min(1.0F, 1.6F * this.vault) * (1.0F - blowWeight());
		}

		private void riding(float[] v, float w) {
			foot(this.other, RIGHT_FOOT, 2.2F, 5.4F, 7.4F);
			foot(this.other, LEFT_FOOT, 2.2F, 5.4F, 7.4F);
			for (int i = RIGHT_FOOT; i < TIP_X; i++) { v[i] = MathHelper.lerp(w, v[i], this.other[i]); }
			v[DROP] = MathHelper.lerp(w, v[DROP], 0.0F);
			v[HIP_X] = MathHelper.lerp(w, v[HIP_X], 0.0F);
			limb(v, RIGHT_ARM, -0.6F, 0.2F, 0.05F, -0.6F, 0.7F * w);
			limb(v, LEFT_ARM, -0.6F, 0.2F, 0.05F, -0.6F, 0.7F * w);
		}

		/** An oar that stops or starts jumps to its place. The hand gets there quickly, but on a way of its own. */
		private void oars(Input in, float ticks, boolean fresh) {
			boolean first = fresh || this.row <= 0.0F;
			this.row = to(this.row, in.oars != null ? 1.0F : 0.0F, 0.35F, ticks, fresh);
			if (in.oars == null) { return; }
			for (int i = 0; i < 2; i++) {
				float far = this.oar[i].distance(in.oars[i]);
				// Farther than any stroke: a moment ago body and boat were not drawn together yet.
				this.oar[i].lerp(in.oars[i], first || far < 0.01F || far > 8.0F ? 1.0F : Math.min(1.0F, OAR_CATCH * ticks / far));
				this.pushed[i] = to(this.pushed[i], in.pushed[i], 1.2F, ticks, first);
			}
		}

		/** The oars of the game are pushed: the back comes forward with the grips while the blades are in the water, and goes back with them after. */
		private void rowing(float[] v, float w) {
			float push = 0.5F * (this.pushed[0] + this.pushed[1]);
			v[LEAN] = MathHelper.lerp(w, v[LEAN], 0.06F + 0.20F * push);
			v[TWIST] = MathHelper.lerp(w, v[TWIST], 0.16F * (this.pushed[1] - this.pushed[0]));
			v[SWAY] = MathHelper.lerp(w, v[SWAY], 0.0F);
			// Back on the bench, or the grips would end in the ribs, but not into the lap of the one behind.
			v[PUSH] = MathHelper.lerp(w, v[PUSH], -1.0F + 0.5F * push);
			v[RAISE] = MathHelper.lerp(w, v[RAISE], 3.0F);
			v[NOD] += 0.05F * push * w;
			v[SHRUG] = MathHelper.lerp(w, v[SHRUG], 0.1F + 0.2F * push);
		}

		/** Leaning back on the stern, knees drawn up and hands on them: the back and the elbows of the rower come close with every stroke. */
		private void sternward(float[] v, float w) {
			v[PUSH] = MathHelper.lerp(w, v[PUSH], -2.0F);
			v[LEAN] = MathHelper.lerp(w, v[LEAN], 0.3F * v[LEAN] - 0.20F);
			v[RIGHT_FOOT + 2] = MathHelper.lerp(w, v[RIGHT_FOOT + 2], 1.5F);
			v[LEFT_FOOT + 2] = MathHelper.lerp(w, v[LEFT_FOOT + 2], 1.5F);
			limb(v, RIGHT_ARM, -0.15F, 0.0F, 0.12F, -0.8F, 0.9F * w);
			limb(v, LEFT_ARM, -0.15F, 0.0F, 0.12F, -0.8F, 0.9F * w);
		}

		private void holdOars(float[] v) {
			float w = smooth(this.row) * (1.0F - blowWeight()) * (1.0F - this.aim);
			for (int i = 0; i < 2; i++) {
				int at = i == 0 ? RIGHT_GRIP : LEFT_GRIP;
				v[at] = -this.oar[i].x;
				v[at + 1] = 2.0F * HIP - (this.oar[i].y - v[RAISE]);
				v[at + 2] = -this.oar[i].z;
				v[at + 3] = w;
			}
			v[HANG] = w;
		}

		/** The jolt of having found somebody: up, back, then everything forward. */
		private void notice(float[] v) {
			if (this.noticed > 16.0F) { return; }
			float snap = ramp(this.noticed, 0.0F, 1.8F) * (1.0F - smooth(ramp(this.noticed, 3.5F, 7.0F)));
			float coil = smooth(ramp(this.noticed, 4.0F, 7.0F)) * (1.0F - smooth(ramp(this.noticed, 8.5F, 15.0F)));
			float still = 1.0F - 0.6F * this.moving;
			v[LEAN] += (-0.42F * snap + 0.18F * coil) * still;
			v[DROP] += -0.5F * snap * still + 2.2F * coil * still;
			v[NOD] += -0.22F * snap - 0.12F * coil;
			v[TILT] += (this.b > 0.5F ? 0.42F : -0.42F) * snap;
			v[SHRUG] += 1.4F * snap;
			v[JAW] += SCREAM * Math.max(0.4F * snap, smooth(ramp(this.noticed, 4.0F, 7.0F)) * (1.0F - smooth(ramp(this.noticed, 11.0F, 16.0F))));
			v[SHAKE] *= 1.0F - snap;
			float kind = share(21);
			int hand = this.e > 0.5F ? RIGHT_ARM : LEFT_ARM;
			if (kind < 0.25F) { // Ducks, claws up.
				v[DROP] += 1.6F * snap * still;
				v[LEAN] += 0.60F * snap * still;
				limb(v, RIGHT_ARM, -1.0F, 0.0F, 0.45F, -1.5F, snap);
				limb(v, LEFT_ARM, -1.0F, 0.0F, 0.45F, -1.5F, snap);
				return;
			}
			float wide = 0.45F + 0.35F * this.c;
			for (int arm = RIGHT_ARM; arm <= LEFT_ARM; arm += 4) {
				v[arm] += (0.45F * snap + 0.45F * coil) * still;
				v[arm + 2] += wide * snap * still;
				v[arm + 3] += -0.5F * snap * still;
			}
		}

		// -------------------------------------------------------- signs

		private void heed(Input in, float ticks, boolean fresh) {
			this.signed += ticks;
			this.cut = fresh ? 0.0F : Math.max(0.0F, this.cut - 0.25F * ticks);
			if (in.signal != this.signal || fresh) {
				if (!fresh && this.signed < LAST) {
					System.arraycopy(this.now, RIGHT_ARM, this.kept, 0, this.kept.length);
					this.cut = 1.0F;
				}
				this.signal = in.signal;
				this.sign = CrossedSignal.of(in.signal);
				// Whoever comes into view was not seen giving it.
				this.signed = fresh ? 999.0F : 0.0F;
			}
			float lasts = switch (this.sign) { case POINT -> 30.0F; case HOLD -> 50.0F; case ADVANCE -> 22.0F; case LAUGH -> LAST - 6.0F; default -> 0.0F; };
			this.meant = to(this.meant, this.signed < lasts ? 1.0F : 0.0F, 0.35F, ticks, fresh);
			this.signRight = in.signalRight;
			this.signUp = in.signalUp;
			this.peek = to(this.peek, this.sign == CrossedSignal.PEEK && !in.water && !in.riding && in.death < 0.0F ? 1.0F - 0.9F * this.moving : 0.0F, 0.22F, ticks, fresh);
			this.glass += (in.glass * 16.0F / in.size - this.glass) * (fresh || this.peek <= 0.0F ? 1.0F : 1.0F - (float) Math.exp(-0.4F * ticks));
		}

		/** Busy with their whole body, standing: nobody else's clip should run over it. */
		boolean showing() { return this.vault > 0.0F || this.moving < 0.5F && (this.peek > 0.0F || this.sign != CrossedSignal.NONE && this.sign != CrossedSignal.PEEK && this.signed < LAST); }

		/** No sign takes longer. */
		private static final float LAST = 78.0F;

		private void signal(float[] v, float t) {
			gives(v, t);
			for (int i = 0; this.cut > 0.0F && i < this.kept.length; i++) { v[RIGHT_ARM + i] = MathHelper.lerp(smooth(this.cut), v[RIGHT_ARM + i], this.kept[i]); }
		}

		private void gives(float[] v, float t) {
			if (this.peek > 0.0F) { peeking(v, t); }
			float go = this.signed;
			if (go > LAST) { return; }
			float still = 1.0F - this.moving;
			boolean right = this.signRight > 0.0F;
			int hand = this.sign == CrossedSignal.POINT ? right ? RIGHT_ARM : LEFT_ARM : this.e > 0.5F ? RIGHT_ARM : LEFT_ARM;
			switch (this.sign) {
				case POINT -> { // There! And a look round whether the others have seen it.
					float w = smooth(ramp(go, 0.0F, 3.5F)) * (1.0F - smooth(ramp(go, 27.0F, 35.0F)));
					float far = MathHelper.clamp(this.signRight, -2.2F, 2.2F);
					v[TWIST] = MathHelper.lerp(w, v[TWIST], 0.35F * MathHelper.clamp(far, -1.3F, 1.3F));
					v[LEAN] += 0.10F * w * still;
					// Jabs at it twice.
					float jab = Math.max(0.0F, sin((go - 4.0F) / 7.0F)) * (go > 4.0F && go < 18.0F ? 1.0F : 0.0F);
					point(v, hand, far - v[TWIST], this.signUp, -0.38F * jab, w);
					v[PUSH] += 1.2F * jab * still;
					float look = smooth(ramp(go, 11.0F, 14.0F)) * (1.0F - smooth(ramp(go, 20.0F, 24.0F)));
					v[LOOK] = MathHelper.lerp(look, v[LOOK], 0.0F);
					v[SHAKE] = MathHelper.lerp(look, v[SHAKE], far > 0.0F ? -0.95F : 0.95F);
					v[JAW] += SCREAM * Math.max(smooth(ramp(go, 1.0F, 3.0F)) * (1.0F - smooth(ramp(go, 8.0F, 11.0F))), 0.8F * look);
				}
				case HOLD -> { // Low, one hand up, not a move.
					float w = smooth(ramp(go, 0.0F, 4.0F)) * (1.0F - smooth(ramp(go, 48.0F, 56.0F)));
					limb(v, hand, -3.0F, 0.0F, 0.42F, -0.12F, w);
					v[DROP] += 2.4F * w * still;
					v[LEAN] += 0.16F * w * still;
					v[HIP_X] *= 1.0F - w * still;
					v[TILT] *= 1.0F - w;
					v[JAW] *= 1.0F - w;
				}
				case ADVANCE -> { // Up, and twice down toward them.
					float w = smooth(ramp(go, 0.0F, 3.0F)) * (1.0F - smooth(ramp(go, 20.0F, 27.0F)));
					float chop = 0.5F - 0.5F * MathHelper.cos(TAU * MathHelper.clamp((go - 3.0F) / 8.0F, 0.0F, 2.0F));
					float far = MathHelper.clamp(this.signRight, -1.2F, 1.2F);
					v[TWIST] += (0.3F * far + (hand == RIGHT_ARM ? 0.25F : -0.25F) * (1.0F - 2.0F * chop)) * w;
					point(v, hand, far - v[TWIST], 1.25F * (1.0F - chop), -0.9F * (1.0F - chop), w);
					v[LEAN] += 0.22F * chop * w * still;
					v[PUSH] += 1.8F * chop * w * still;
					v[JAW] += SCREAM * chop * w;
				}
				case LAUGH -> fit(v, t, go, still);
				default -> { }
			}
		}

		/** A stretched arm at something, seen from the chest: to the right and up. */
		private static void point(float[] v, int hand, float right, float up, float elbow, float w) {
			limb(v, hand, -MathHelper.HALF_PI - up - 0.8F * v[LEAN], hand == RIGHT_ARM ? -right : right, 0.0F, elbow - 0.05F, w);
		}

		/** Shaken by it. Low it stays in the shoulders, high it throws back the head. */
		private void laughing(float[] v, int side, float t, float high, float w) {
			// Out in bursts, and a gasp in between.
			float burst = smooth(ramp(wave(t, 21.0F, this.b), -0.75F, -0.2F));
			float heave = wave(t, 3.7F + 0.8F * this.c, 0.0F) * burst;
			v[LEAN] += (-0.24F * high + 0.06F * heave) * w;
			v[NOD] += (0.22F - 0.88F * high + 0.09F * heave) * w;
			v[SHRUG] += (0.5F + 0.8F * heave) * w;
			v[JAW] += (0.10F + 0.24F * high + (0.05F + 0.10F * high) * heave) * w;
			v[TILT] += 0.10F * wave(t, 13.0F, this.d) * w;
			limb(v, side, -0.75F, 0.7F, 0.0F, -1.3F + 0.08F * heave, w);
		}

		/** It comes up from below, breaks out, bends them double, and stops from one moment to the next. */
		private void fit(float[] v, float t, float go, float still) {
			int side = this.f > 0.5F ? RIGHT_ARM : LEFT_ARM;
			int other = side == RIGHT_ARM ? LEFT_ARM : RIGHT_ARM;
			float w = smooth(ramp(go, 0.0F, 5.0F)) * (1.0F - ramp(go, 57.0F, 58.5F));
			float high = smooth(ramp(go, 9.0F, 14.0F)) * (1.0F - smooth(ramp(go, 31.0F, 37.0F)));
			float low = smooth(ramp(go, 32.0F, 39.0F)) * (1.0F - ramp(go, 57.0F, 60.0F)) * still;
			laughing(v, side, t, high, w);
			v[SHAKE] *= 1.0F - 0.7F * w;
			v[LOOK] = MathHelper.lerp(0.7F * Math.max(high, low) * w, v[LOOK], 0.0F);
			// Reels a step while it has them.
			v[PUSH] -= 1.6F * high * w * still;
			v[SWAY] += 0.10F * wave(t, 26.0F, this.a) * high * w * still;
			if (this.a > 0.5F) { limb(v, other, -1.5F, -0.1F, 0.0F, -0.1F + 0.1F * wave(t, 7.0F, 0.0F), high * w); }
			else { limb(v, other, 0.3F, 0.0F, 0.7F, -0.6F, high * w); }
			v[LEAN] += 0.78F * low;
			v[DROP] += 1.8F * low;
			v[NOD] -= 0.30F * low;
			// Leaning on its own knee.
			limb(v, other, -0.72F, 0.12F, 0.0F, -0.35F, low);
			// And then nothing. Upright, head on one side, staring.
			float dead = ramp(go, 57.0F, 59.0F) * (1.0F - smooth(ramp(go, 72.0F, LAST)));
			if (dead > 0.0F) {
				for (int i : new int[] {LEAN, TWIST, SWAY, SHAKE, JAW, SHRUG, HIP_X, PUSH}) { v[i] *= 1.0F - 0.9F * dead * still; }
				v[TILT] = MathHelper.lerp(dead, v[TILT], this.b > 0.5F ? 0.55F : -0.55F);
				v[NOD] = MathHelper.lerp(dead, v[NOD], 0.05F);
				limb(v, RIGHT_ARM, -0.02F, 0.0F, 0.06F, -0.12F, dead * still);
				limb(v, LEFT_ARM, -0.02F, 0.0F, 0.06F, -0.12F, dead * still);
			}
		}

		/** As close as the glass lets them: brow nearly on it, a hand on either side against the light, the eyes going from one corner of the room to the other. */
		private void peeking(float[] v, float t) {
			float w = smooth(this.peek);
			float along = glance(t, 26.0F, 15, 7.0F);
			float hips = MathHelper.clamp(this.glass - 7.0F, -4.0F, 2.0F);
			float lean = (float) Math.asin(MathHelper.clamp((this.glass - 5.2F - hips) / 13.5F, -0.12F, 0.60F));
			v[PUSH] = MathHelper.lerp(w, v[PUSH], hips);
			v[LEAN] = MathHelper.lerp(w, v[LEAN], lean);
			v[DROP] = MathHelper.lerp(w, v[DROP], 0.9F + 0.5F * Math.abs(along));
			v[HIP_X] = MathHelper.lerp(w, v[HIP_X], -1.8F * along);
			v[SWAY] = MathHelper.lerp(w, v[SWAY], -0.10F * along);
			v[TWIST] = MathHelper.lerp(w, v[TWIST], 0.0F);
			v[NOD] = MathHelper.lerp(w, v[NOD], 0.06F);
			// Turned any farther the face would be in the glass.
			v[SHAKE] = MathHelper.lerp(w, v[SHAKE], 0.42F * glance(t, 17.0F, 16, 5.0F));
			v[LOOK] = MathHelper.lerp(w, v[LOOK], 0.25F);
			v[TILT] = MathHelper.lerp(w, v[TILT], 0.24F * along);
			v[JAW] = MathHelper.lerp(w, v[JAW], 0.05F + 0.04F * wave(t, 31.0F, this.a));
			v[SHRUG] = MathHelper.lerp(w, v[SHRUG], 0.9F);
			limb(v, RIGHT_ARM, -1.9F, 0.1F, 0.0F, -1.1F, w);
			limb(v, LEFT_ARM, -1.9F, 0.1F, 0.0F, -1.1F, w);
		}

		/** Palms on the pane beside the face. Now and then a finger taps on it. */
		private void holdGlass(float[] v) {
			float w = smooth(this.peek) * (1.0F - blowWeight());
			float tap = Math.max(0.0F, wave(this.lastAge, 6.0F, 0.0F)) * smooth(ramp(glance(this.lastAge, 41.0F, 17, 3.0F), 0.3F, 0.5F));
			for (int i = 0; i < 2; i++) {
				int at = i == 0 ? RIGHT_GRIP : LEFT_GRIP;
				float side = i == 0 ? 1.0F : -1.0F;
				boolean taps = (i == 0) == this.d > 0.5F;
				v[at] = -side * (6.2F + 0.8F * share(50 + i)) + 0.6F * v[HIP_X];
				v[at + 1] = -3.5F - 1.5F * share(52 + i) + v[DROP];
				v[at + 2] = -(this.glass - 0.9F - (taps ? 1.6F * tap : 0.0F));
				v[at + 3] = w;
			}
		}

		private void aiming(float[] v, boolean left) {
			float w = this.aim;
			float kick = this.aimed < 6.0F ? 1.0F - smooth(this.aimed / 6.0F) : 0.0F;
			int main = left ? LEFT_ARM : RIGHT_ARM;
			int off = left ? RIGHT_ARM : LEFT_ARM;
			v[TWIST] = MathHelper.lerp(w, v[TWIST], left ? -0.35F : 0.35F);
			v[LEAN] = MathHelper.lerp(w, v[LEAN], 0.1F - 0.1F * kick);
			v[SWAY] = MathHelper.lerp(w, v[SWAY], 0.0F);
			// The arms belong to the torso, so they give back what it is turned.
			limb(v, main, -1.5F - 0.2F * kick, 0.35F, 0.0F, -0.08F, w);
			limb(v, off, -1.42F, 0.62F, 0.0F, -0.55F - 0.3F * kick, w);
		}

		private void blow(float[] v) {
			float w = blowWeight();
			if (w <= 0.0F) { return; }
			float[][] keys = this.blow.keys;
			float[] from = keys[0];
			float[] to = keys[1];
			float go = 0.0F;
			if (this.wind <= 0.0F && this.struck < 99.0F) {
				if (this.struck < CONTACT) {
					go = this.struck / CONTACT;
				} else {
					from = keys[1];
					to = keys[2];
					float u = ramp(this.struck, CONTACT, FOLLOW);
					go = 1.0F - (1.0F - u) * (1.0F - u);
				}
			}
			for (int i = 0; i < SIZE; i++) { this.other[i] = MathHelper.lerp(go, from[i], to[i]); }
			if (this.mirrored) { mirror(this.other); }
			this.other[SHAKE] = v[SHAKE] * 0.2F;
			this.other[TILT] = v[TILT];
			// The feet step into the blow only when they are not running; in the air, water or a saddle never.
			float ground = (1.0F - this.moving) * (1.0F - this.air) * (1.0F - this.tread) * (1.0F - this.climb) * (1.0F - this.ride) * (1.0F - this.swim);
			float lean = MathHelper.lerp(0.45F * this.moving, this.other[LEAN], v[LEAN]);
			this.other[LEAN] = lean;
			this.other[RAISE] = v[RAISE];
			for (int foot = RIGHT_FOOT; foot <= LEFT_FOOT; foot += 4) {
				this.other[foot + 1] += this.footUp[foot == RIGHT_FOOT ? 0 : 1] - this.heave;
				this.other[foot + 1] += 4.0F * w * (1.0F - w) * 1.6F * Math.min(1.0F, 0.3F * Math.abs(this.other[foot + 2] - v[foot + 2]));
			}
			for (int i = 0; i < SIZE; i++) {
				boolean below = i <= PUSH || i >= RIGHT_FOOT && i <= RAISE;
				v[i] = MathHelper.lerp(below ? w * ground : w, v[i], this.other[i]);
			}
		}

		/**
		 * Goes the way the blow went, and gives where it landed: the head is knocked away, the chest is thrown back or turned by
		 * the shoulder that was hit, a belly folds up, a leg buckles. The more of their life it cost, the farther and longer.
		 */
		private void flinch(float[] v) {
			float force = this.hitForce;
			float at = this.hit / (1.0F + 0.55F * force);
			if (at > 13.0F) { return; }
			float jolt = at < 1.4F ? at / 1.4F : 1.0F - smooth(ramp(at, 1.4F, 6.5F));
			// Overshoots on the way back.
			float back = at > 5.0F ? MathHelper.sin(MathHelper.PI * ramp(at, 5.0F, 13.0F)) : 0.0F;
			float much = 0.80F + 0.65F * force;
			float push = (jolt - 0.22F * back) * much;
			jolt *= much;
			float front = this.hitFront;
			float right = this.hitRight;
			float still = 1.0F - 0.5F * this.moving * (1.0F - 0.6F * force);
			float head = ramp(this.hitUp, 0.74F, 0.84F);
			float leg = 1.0F - ramp(this.hitUp, 0.28F, 0.42F);
			float belly = ramp(this.hitUp, 0.28F, 0.42F) * (1.0F - ramp(this.hitUp, 0.50F, 0.62F)) * Math.max(0.0F, front);
			float chest = 1.0F - Math.max(head, Math.max(leg, belly));
			v[LEAN] += (-0.56F * front * (chest + 0.45F * head) + 0.62F * belly + 0.22F * leg) * push * still;
			v[SWAY] += (0.36F * (1.0F - leg) - 0.30F * leg) * right * push;
			// Whichever shoulder it meets goes with it.
			float aside = this.hitAside * (1.0F - leg);
			v[TWIST] += (0.70F * front * aside + 0.30F * right + (this.a > 0.5F ? 0.20F : -0.20F) * (1.0F - Math.abs(aside))) * push;
			// A head that is not hit itself is left behind by the body; one that is flies off first.
			v[NOD] += (0.55F * front * chest - 0.85F * front * head + 0.35F * belly + 0.15F * leg) * push;
			v[TILT] += (-0.40F * (1.0F - head) + 0.55F * head) * right * push;
			v[SHAKE] += (-0.75F * right + 0.45F * front * this.hitAside) * head * push;
			// Knocked back they already stand low; nobody ends up sitting on the ground.
			v[DROP] = Math.max(v[DROP], Math.min(6.0F + leg, v[DROP] + (1.9F + 1.4F * belly + 2.6F * leg) * jolt * still));
			v[JAW] += 0.38F * jolt;
			v[SHRUG] += 1.2F * jolt * (1.0F - 0.5F * leg);
			v[PUSH] += -2.0F * front * (1.0F + 0.5F * belly) * push * still;
			v[HIP_X] += 1.6F * right * push * still;
			float side = Math.abs(right) > 0.35F ? right : this.hitAside != 0.0F ? this.hitAside : right;
			int near = side > 0.0F ? RIGHT_ARM : LEFT_ARM;
			int far = near == RIGHT_ARM ? LEFT_ARM : RIGHT_ARM;
			float w = Math.min(1.0F, jolt);
			float behind = Math.max(0.0F, -front);
			if (behind > 0.5F) { // Arched over it, arms thrown back.
				limb(v, near, 0.55F, 0.0F, 0.75F, -0.9F, 0.75F * w * (1.0F - leg));
			} else if (head > 0.5F) { // Grabs its face.
				limb(v, near, -2.15F, 0.55F, 0.0F, -1.75F, 0.8F * w);
			} else if (leg > 0.5F) { // Down to the knee.
				limb(v, near, -0.45F, 0.1F, 0.0F, -0.25F, 0.8F * w);
			} else {
				limb(v, near, -0.7F, 0.65F, 0.0F, belly > 0.4F ? -1.25F : -1.6F, 0.7F * w);
			}
			if (belly > 0.4F) {
				limb(v, far, -0.6F, 0.7F, 0.0F, -1.3F, 0.8F * w);
			} else {
				v[far] += (-0.35F + 0.8F * behind) * push;
				v[far + 2] += 0.75F * jolt;
			}
			// A foot is thrown back to catch the weight, and a hard blow takes the other one along as well.
			int catching = right > 0.0F ? LEFT_FOOT : RIGHT_FOOT;
			float step = smooth(ramp(at, 0.6F, 3.0F)) * (1.0F - smooth(ramp(at, 7.0F, 12.0F))) * (1.0F - this.moving);
			v[catching + 2] += -(3.4F + 2.6F * force) * front * step;
			v[catching] += (1.4F + 1.4F * force) * Math.abs(right) * step;
			v[(catching == LEFT_FOOT ? RIGHT_FOOT : LEFT_FOOT) + 2] += -2.6F * force * front * smooth(ramp(at, 3.0F, 5.5F)) * (1.0F - smooth(ramp(at, 8.0F, 12.0F))) * (1.0F - this.moving);
		}

		// -------------------------------------------------------- death

		private void die(Input in) {
			if (this.fall < 0) {
				System.arraycopy(this.now, 0, this.dying, 0, SIZE);
				float pace = this.speed * Math.max(0.0F, this.forward);
				float roll = share(500);
				if (this.hit < 25.0F && this.hitFront > 0.4F && pace < 2.4F) { this.fall = roll < 0.6F ? 1 : 3; }
				else if (pace > 1.6F || this.hit < 25.0F && this.hitFront < -0.4F) { this.fall = roll < 0.7F ? 0 : 2; }
				else { this.fall = (int) (roll * 4.0F) % 4; }
				this.fallRight = this.hit < 25.0F && Math.abs(this.hitRight) > 0.3F ? -Math.signum(this.hitRight) : this.c > 0.5F ? 1.0F : -1.0F;
				this.fallFront = pace;
			}
			float t = Math.min(in.death, DEATH);
			float[] v = this.now;
			float[] p = this.layer;
			clear(p);
			p[LOOK] = 0.0F;
			p[JAW] = 0.36F - 0.18F * ramp(t, 8.0F, 16.0F);
			float side = this.fallRight;
			int near = side > 0.0F ? RIGHT_ARM : LEFT_ARM;
			int far = side > 0.0F ? LEFT_ARM : RIGHT_ARM;
			float go;
			float angle;
			switch (this.fall) {
				case 0 -> { // Pitches onto its face, arms too late.
					go = topple(t, 1.0F, 13.0F);
					angle = go * MathHelper.HALF_PI;
					tip(p, 0.35F * side * angle * (1.0F - 0.6F * go), -angle);
					float knees = MathHelper.sin(MathHelper.PI * ramp(t, 0.0F, 12.0F));
					p[DROP] = 2.6F * knees;
					p[LEAN] = 0.35F * knees;
					p[NOD] = MathHelper.lerp(go, 0.25F, -0.3F);
					p[SHAKE] = 0.7F * side * go;
					arm(p, near, MathHelper.lerp(go, -1.1F, -2.6F), 0.0F, 0.4F, -0.9F + 0.5F * go);
					arm(p, far, MathHelper.lerp(go, -1.2F, 0.05F), 0.0F, 0.35F, -0.3F);
					foot(p, RIGHT_FOOT, 0.7F, 1.6F * knees, -1.5F - 1.2F * knees);
					foot(p, LEFT_FOOT, 1.0F, 0.0F, -0.4F);
				}
				case 1 -> { // Thrown on its back.
					go = topple(t, 0.0F, 12.0F);
					angle = go * MathHelper.HALF_PI;
					tip(p, 0.0F, angle);
					float fold = 1.0F - go;
					p[LEAN] = -0.35F * MathHelper.sin(MathHelper.PI * ramp(t, 0.0F, 10.0F));
					p[NOD] = -0.55F * fold + 0.12F;
					p[TILT] = 0.35F * side * go;
					p[TWIST] = 0.2F * side * fold;
					arm(p, near, MathHelper.lerp(go, -1.9F, -0.15F), 0.0F, MathHelper.lerp(go, 0.7F, 1.35F), -0.5F);
					arm(p, far, MathHelper.lerp(go, -1.4F, -0.2F), 0.0F, MathHelper.lerp(go, 0.9F, 0.6F), -0.7F);
					foot(p, RIGHT_FOOT, 1.4F, 0.3F + 2.2F * go, 1.4F + 1.8F * go);
					foot(p, LEFT_FOOT, 0.8F, 0.2F, 0.4F);
				}
				case 2 -> { // To its knees, then over.
					float kneel = smooth(ramp(t, 0.0F, 7.0F));
					go = topple(t, 7.0F, 17.0F);
					angle = go * MathHelper.HALF_PI;
					tip(p, side * angle * 0.25F, -angle);
					// Flat again at the end: the legs stretch out behind.
					float bent = kneel * (1.0F - 0.75F * go);
					p[DROP] = 6.0F * bent;
					p[LEAN] = 0.35F * kneel * (1.0F - go);
					p[NOD] = 0.5F * kneel * (1.0F - 1.4F * go);
					p[SHAKE] = -0.6F * side * go;
					p[SWAY] = 0.12F * side * kneel * (1.0F - go);
					float heels = 1.2F * bent;
					arm(p, RIGHT_ARM, MathHelper.lerp(go, 0.05F, -0.6F), 0.0F, 0.15F + 0.5F * go, -0.2F);
					arm(p, LEFT_ARM, MathHelper.lerp(go, 0.1F, -2.2F), 0.0F, 0.15F + 0.4F * go, -0.25F);
					foot(p, RIGHT_FOOT, 0.7F, 0.0F, -6.0F * bent);
					foot(p, LEFT_FOOT, 0.9F, 0.0F, -6.0F * bent);
					p[RIGHT_FOOT + 3] = p[LEFT_FOOT + 3] = heels;
				}
				default -> { // Spins off its feet and lands on its side.
					go = topple(t, 1.0F, 14.0F);
					angle = go * MathHelper.HALF_PI;
					tip(p, side * angle, 0.3F * angle * (1.0F - go));
					p[TWIST] = 0.75F * side * MathHelper.sin(MathHelper.PI * ramp(t, 0.0F, 15.0F)) + 0.2F * side * go;
					p[SWAY] = -0.14F * side * go;
					p[DROP] = 2.0F * MathHelper.sin(MathHelper.PI * ramp(t, 0.0F, 13.0F));
					p[NOD] = 0.3F * go;
					p[TILT] = -0.5F * side * (1.0F - go) - 0.3F * side * go;
					arm(p, near, MathHelper.lerp(go, -0.8F, -1.9F), 0.0F, 0.2F, -0.5F);
					arm(p, far, MathHelper.lerp(go, -1.6F, -0.9F), 0.5F * go, 0.4F * (1.0F - go), -0.7F);
					foot(p, side > 0.0F ? RIGHT_FOOT : LEFT_FOOT, 0.3F, 0.5F, 1.6F * go);
					foot(p, side > 0.0F ? LEFT_FOOT : RIGHT_FOOT, 0.3F, 2.2F * go, 3.4F * go);
				}
			}
			// The run carries on for a moment.
			float carry = Math.min(4.0F, this.fallFront) * (1.0F - smooth(ramp(t, 0.0F, 9.0F)));
			System.arraycopy(this.dying, 0, v, 0, SIZE);
			mix(v, p, smooth(ramp(t, 0.0F, 4.5F)));
			for (int grip = RIGHT_GRIP; grip <= LEFT_GRIP; grip += 4) { System.arraycopy(this.dying, grip, v, grip, 3); }
			v[TIP_X] = p[TIP_X];
			v[TIP_Z] = p[TIP_Z];
			v[RAISE] = p[RAISE];
			v[LEAN] += 0.06F * carry;
			// Dead weight gives once more when it hits the ground.
			float thud = ramp(t, 13.0F, 14.5F) * (1.0F - ramp(t, 15.0F, 19.0F));
			v[NOD] += 0.12F * thud;
			v[near] -= 0.1F * thud;
			v[far] -= 0.14F * thud;
		}

		/** Slow at first, then all at once, and one small bounce. */
		private static float topple(float t, float from, float to) {
			float u = ramp(t, from, to);
			float bounce = 0.05F * MathHelper.sin(MathHelper.PI * ramp(t, to, to + 3.0F));
			return u * u * (0.55F + 0.45F * u) - bounce;
		}

		private static void tip(float[] v, float right, float back) {
			v[TIP_X] = right;
			v[TIP_Z] = back;
			// The body is thicker than the line it turns about, and wider still on its side.
			v[RAISE] = 2.0F * Math.abs(MathHelper.sin(back)) + 5.5F * Math.abs(MathHelper.sin(right));
			if (Math.abs(right) > 0.01F && Math.abs(back) > 0.01F) { v[RAISE] = Math.max(2.0F * Math.abs(MathHelper.sin(back)), 5.5F * Math.abs(MathHelper.sin(right))); }
		}

		private float glance(float t, float period, int question, float quick) {
			float at = t / period + share(20 + question);
			int cell = MathHelper.floor(at);
			float now = 2.0F * share(1000L * question + cell) - 1.0F;
			float last = 2.0F * share(1000L * question + cell - 1) - 1.0F;
			return MathHelper.lerp(smooth(ramp((at - cell) * period, 0.0F, quick)), last, now);
		}

		private float pulse(float t, float period, int question, float share) {
			float at = MathHelper.fractionalPart(t / period + share(20 + question));
			return at < share ? MathHelper.sin(MathHelper.PI * at / share) : 0.0F;
		}
	}

	// ---------------------------------------------------------------- small tools

	private static long mixed(long bits) {
		bits = (bits ^ bits >>> 33) * 0xff51afd7ed558ccdL;
		bits = (bits ^ bits >>> 33) * 0xc4ceb9fe1a85ec53L;
		return bits ^ bits >>> 33;
	}

	private static float sin(float turns) { return MathHelper.sin(TAU * turns); }
	private static float wave(float t, float period, float phase) { return MathHelper.sin(TAU * (t / period + phase)); }
	private static float ramp(float value, float from, float to) { return MathHelper.clamp((value - from) / (to - from), 0.0F, 1.0F); }
	private static float smooth(float t) { return t * t * (3.0F - 2.0F * t); }

	private static float to(float value, float target, float rate, float ticks, boolean fresh) {
		if (fresh) { return target; }
		float next = value + (target - value) * (1.0F - (float) Math.exp(-rate * ticks));
		return Math.abs(target - next) < 0.004F ? target : next;
	}

	private static void clear(float[] v) {
		java.util.Arrays.fill(v, 0.0F);
		v[LOOK] = 1.0F;
	}

	private static void mix(float[] v, float[] other, float w) {
		for (int i = 0; i < SIZE; i++) { v[i] = MathHelper.lerp(w, v[i], other[i]); }
	}

	/** From b to c without a corner, on the way from a to d. */
	private static float through(float a, float b, float c, float d, float u) {
		return b + 0.5F * u * (c - a + u * (2.0F * a - 5.0F * b + 4.0F * c - d + u * (3.0F * (b - c) + d - a)));
	}

	private static void arm(float[] v, int at, float raise, float in, float out, float elbow) {
		v[at] = raise;
		v[at + 1] = in;
		v[at + 2] = out;
		v[at + 3] = elbow;
	}

	private static void limb(float[] v, int at, float raise, float in, float out, float elbow, float w) {
		v[at] = MathHelper.lerp(w, v[at], raise);
		v[at + 1] = MathHelper.lerp(w, v[at + 1], in);
		v[at + 2] = MathHelper.lerp(w, v[at + 2], out);
		v[at + 3] = MathHelper.lerp(w, v[at + 3], elbow);
	}

	private static void foot(float[] v, int at, float out, float up, float ahead) {
		v[at] = out;
		v[at + 1] = up;
		v[at + 2] = ahead;
		v[at + 3] = 0.0F;
	}

	private static void mirror(float[] v) {
		for (int i = 0; i < 4; i++) {
			swap(v, RIGHT_ARM + i, LEFT_ARM + i);
			swap(v, RIGHT_FOOT + i, LEFT_FOOT + i);
		}
		for (int i : new int[] {HIP_X, TWIST, SWAY, SHAKE, TILT}) { v[i] = -v[i]; }
	}

	private static void swap(float[] v, int one, int two) {
		float kept = v[one];
		v[one] = v[two];
		v[two] = kept;
	}

	// ---------------------------------------------------------------- the game side

	/** Called once before a body is placed and drawn; looking again in the same frame changes nothing. */
	static State advance(Crossed body, float age, float tickDelta, float bodyYaw, float size) {
		State state = STATES.get(body);
		if (state == null) {
			UUID id = body.getUuid();
			state = new State(id.getMostSignificantBits() ^ id.getLeastSignificantBits());
			STATES.put(body, state);
		}
		if (age == state.lastAge) { return state; }
		Input in = new Input();
		in.age = age;
		double x = MathHelper.lerp(tickDelta, body.lastRenderX, body.getX());
		double y = MathHelper.lerp(tickDelta, body.lastRenderY, body.getY());
		double z = MathHelper.lerp(tickDelta, body.lastRenderZ, body.getZ());
		float yaw = bodyYaw * MathHelper.RADIANS_PER_DEGREE;
		float sin = MathHelper.sin(yaw);
		float cos = MathHelper.cos(yaw);
		double dx = x - state.lastX;
		double dz = z - state.lastZ;
		in.front = -sin * dx + cos * dz;
		in.right = -cos * dx - sin * dz;
		in.height = y - state.lastY;
		in.turned = MathHelper.wrapDegrees(bodyYaw - state.lastYaw);
		state.lastX = x;
		state.lastY = y;
		state.lastZ = z;
		state.lastYaw = bodyYaw;
		in.attacking = body.isAttacking();
		in.windingUp = body.isWindingUp();
		in.swinging = body.handSwinging;
		in.swingTicks = body.handSwingTicks;
		in.ground = body.isOnGround();
		in.water = body.isTouchingWater();
		in.deep = in.water && body.getWorld().getFluidState(body.getBlockPos().down()).isIn(net.minecraft.registry.tag.FluidTags.WATER);
		in.depth = in.water ? (float) body.getFluidHeight(net.minecraft.registry.tag.FluidTags.WATER) : 0.0F;
		in.climbing = body.isClimbing();
		in.riding = body.hasVehicle();
		in.sneaking = body.isInSneakingPose();
		in.size = size;
		in.afloat = body.getVehicle() instanceof BoatEntity;
		if (body.getVehicle() instanceof BoatEntity boat && boat.getFirstPassenger() == body) { oars(boat, in, new Vec3d(x, y, z), bodyYaw, tickDelta); }
		in.swim = body.getLeaningPitch(tickDelta);
		if (in.swim > 0.0F) {
			float free = room(body, x, y + body.getHeight() * 0.5D, z, -sin, cos, 2.0F * REACH * size);
			float ticks = age - state.lastAge;
			// It closes as fast as they swim and opens slowly, so that turning past a corner does not throw them down.
			state.room = ticks >= 0.0F && ticks < 20.0F ? MathHelper.clamp(free, state.room - 0.3F * ticks, state.room + 0.12F * ticks) : free;
			float tilt = CrossedEntityRenderer.SWIM_LEAN + body.getPitch(tickDelta);
			// Stood up against a wall there is no room for a crawl either.
			in.tilt = in.swim * lying(tilt, state.room, size);
			if (tilt > 1.0F) { in.swim *= Math.min(1.0F, lying(tilt, state.room, size) / Math.min(tilt, CrossedEntityRenderer.SWIM_LEAN)); }
		} else {
			state.room = 9.0F;
		}
		in.middle = body.getHeight() * 0.5F;
		// Once as they leave the ground, and not on every hop of whoever stands about.
		if (!in.ground && !in.water && !in.climbing && !in.riding && body.isAlive() && in.height > 0.0D && state.airTime < 3.0F && !state.vaulting
				&& state.speed > 1.6F && MathHelper.floor(age) != MathHelper.floor(state.lastAge)) { bar(body, in, new Vec3d(x, y, z), -sin, cos, size); }
		if (in.swim > 0.0F) {
			for (Entity other : body.getWorld().getOtherEntities(body, body.getBoundingBox().expand(1.2D, 0.3D, 1.2D), CrossedMotion::prey)) {
				double ox = MathHelper.lerp(tickDelta, other.lastRenderX, other.getX()) - x;
				double oz = MathHelper.lerp(tickDelta, other.lastRenderZ, other.getZ()) - z;
				float half = other.getWidth() * 0.5F;
				float ahead = (float) (-sin * ox + cos * oz) - half;
				if (ahead > -half && Math.abs(cos * ox + sin * oz) < half + 0.35D * size && !(ahead >= in.victim)) { in.victim = ahead; }
			}
		}
		if (in.water && !in.ground && !in.riding && body.isAlive() && MathHelper.floor(age) != MathHelper.floor(state.lastAge)) {
			in.felt = true;
			for (int hand = 0; hand < 2; hand++) {
				double aside = (hand == 0 ? 0.3D : -0.3D) * size;
				feel(body, in, hand, new Vec3d(x - cos * aside, y, z - sin * aside), -sin, cos, size);
			}
		}
		in.hurt = body.hurtTime;
		if (in.hurt > state.lastHurt) {
			DamageSource source = body.getRecentDamageSource();
			Vec3d from = source == null ? null : source.getPosition();
			if (from != null) {
				double sx = from.x - x;
				double sz = from.z - z;
				in.fromFront = (float) (-sin * sx + cos * sz);
				in.fromRight = (float) (-cos * sx - sin * sz);
			}
			Vec3d met = met(body, source);
			if (met != null) {
				in.hitUp = (float) ((met.y - body.getY()) / body.getHeight());
				in.hitAside = (float) ((-cos * (met.x - body.getX()) - sin * (met.z - body.getZ())) / (0.5D * body.getWidth()));
			}
		}
		in.life = body.getHealth() / Math.max(1.0F, body.getMaxHealth());
		in.signal = body.getSignal();
		if (in.signal != 0) {
			in.signalRight = MathHelper.wrapDegrees(CrossedSignal.yaw(in.signal) - bodyYaw) * MathHelper.RADIANS_PER_DEGREE;
			in.signalUp = -CrossedSignal.pitch(in.signal) * MathHelper.RADIANS_PER_DEGREE;
			if (CrossedSignal.of(in.signal) == CrossedSignal.PEEK) {
				Vec3d eye = new Vec3d(x, body.getY() + 1.6D * size, z);
				BlockHitResult pane = look(body, eye, eye.add(-sin * 1.3D, 0.0D, cos * 1.3D));
				if (pane.getType() != HitResult.Type.MISS) { in.glass = (float) pane.getPos().distanceTo(eye); }
			}
		}
		in.death = body.isDead() || body.deathTime > 0 ? Math.max(0.0F, body.deathTime + (body.deathTime > 0 ? tickDelta : 0.0F) - 1.0F) : -1.0F;
		in.ranged = body.getMainHandStack().getItem() instanceof RangedWeaponItem;
		in.armed = !body.getMainHandStack().isEmpty() && !in.ranged;
		in.leftHanded = body.getMainArm() == Arm.LEFT;
		if (inSight(x, y, z)) { in.soil = (right, front) -> soil(body, x, y, z, sin, cos, size, right, front); }
		in.brute = body instanceof com.branrod.crossednomad.entity.NamedCrewCrossedEntity named && named.isBrute();
		state.advance(in);
		return state;
	}

	/**
	 * Where the game draws the grip of an oar, from the middle of the boat: right, up, front, in pixels.
	 * The same turns as in BoatEntityModel and RaftEntityModel.
	 */
	static Vector3f grip(float phase, int hand, boolean raft) {
		float pitch = MathHelper.lerp((MathHelper.sin(-phase) + 1.0F) / 2.0F, -MathHelper.PI / 3.0F, -MathHelper.PI / 12.0F);
		float yaw = MathHelper.lerp((MathHelper.sin(-phase + 1.0F) + 1.0F) / 2.0F, -MathHelper.PI / 4.0F, MathHelper.PI / 4.0F);
		Vector3f at = new Quaternionf().rotationZYX(MathHelper.PI / 16.0F, hand == 0 ? MathHelper.PI - yaw : yaw, pitch).transform(new Vector3f(0.0F, 1.0F, -4.0F));
		return new Vector3f(-at.z + (hand == 0 ? 9.0F : -9.0F), 6.0F - (at.y - (raft ? 4.0F : 5.0F)), at.x + OAR_AHEAD);
	}

	private static void oars(BoatEntity boat, Input in, Vec3d feet, float bodyYaw, float tickDelta) {
		float yaw = bodyYaw * MathHelper.RADIANS_PER_DEGREE;
		double x = MathHelper.lerp(tickDelta, boat.lastRenderX, boat.getX()) - feet.x;
		double y = MathHelper.lerp(tickDelta, boat.lastRenderY, boat.getY()) - feet.y;
		double z = MathHelper.lerp(tickDelta, boat.lastRenderZ, boat.getZ()) - feet.z;
		Vector3f middle = new Vector3f((float) (-MathHelper.cos(yaw) * x - MathHelper.sin(yaw) * z), (float) y, (float) (-MathHelper.sin(yaw) * x + MathHelper.cos(yaw) * z)).mul(16.0F);
		float off = (MathHelper.lerpAngleDegrees(tickDelta, boat.prevYaw, boat.getYaw()) - bodyYaw) * MathHelper.RADIANS_PER_DEGREE;
		in.oars = new Vector3f[2];
		for (int hand = 0; hand < 2; hand++) {
			Vector3f grip = grip(boat.interpolatePaddlePhase(1 - hand, tickDelta), hand, boat.getVariant() == BoatEntity.Type.BAMBOO);
			in.pushed[hand] = MathHelper.clamp((grip.z - OAR_AHEAD) / 2.8F, -1.0F, 1.0F);
			in.oars[hand] = grip.rotateY(off).add(middle).div(in.size);
		}
	}

	/** Farther away nobody can tell where a boot is put. */
	private static final double SIGHT = 48.0D;

	private static boolean inSight(double x, double y, double z) {
		return net.minecraft.client.MinecraftClient.getInstance().gameRenderer.getCamera().getPos().squaredDistanceTo(x, y, z) < SIGHT * SIGHT;
	}

	private static float soil(Crossed body, double x, double y, double z, float sin, float cos, float size, float right, float front) {
		double unit = size / 16.0D;
		Vec3d above = new Vec3d(x + (-cos * right - sin * front) * unit, y + 1.42D * size, z + (-sin * right + cos * front) * unit);
		// Two blocks down, for whoever runs down a stair and needs to know how deep the next tread is.
		BlockHitResult hit = look(body, above, above.add(0.0D, -3.90D * size, 0.0D));
		return hit.getType() == HitResult.Type.MISS ? Soil.NOTHING : hit.isInsideBlock() ? Soil.WALL : (float) ((hit.getPos().y - y) / unit);
	}

	private static boolean prey(Entity other) { return other instanceof LivingEntity && other.isAlive() && !(other instanceof Crossed) && !other.isSpectator(); }

	/** From the middle of a level swimmer to the hands of the arms that reach out ahead. */
	private static final float REACH = 1.3F;

	/** The nearest wall ahead and behind at the height of the body, up to the given distance. */
	private static float room(Crossed body, double x, double y, double z, float front, float side, float reach) {
		float free = reach;
		for (int way = -1; way <= 1; way += 2) {
			for (int up = 0; up < 2; up++) {
				Vec3d from = new Vec3d(x, y + 0.35D * up, z);
				Vec3d to = from.add(front * way * reach, 0.0D, side * way * reach);
				BlockHitResult hit = body.getWorld().raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, body));
				if (hit.getType() != HitResult.Type.MISS) { free = Math.min(free, (float) hit.getPos().distanceTo(from)); }
			}
		}
		return free;
	}

	/** Looks for the edge of dry ground ahead of one hand: the nearest wall, then the top of it. */
	private static void feel(Crossed body, Input in, int hand, Vec3d feet, float front, float side, float size) {
		double near = Double.NaN;
		for (double up = 0.4D; up < 2.2D; up += 0.45D) {
			Vec3d from = feet.add(0.0D, up, 0.0D);
			BlockHitResult hit = look(body, from, from.add(front * 1.7D * size, 0.0D, side * 1.7D * size));
			if (hit.getType() != HitResult.Type.MISS && !(hit.getPos().distanceTo(from) >= near)) { near = hit.getPos().distanceTo(from); }
		}
		if (Double.isNaN(near)) { return; }
		Vec3d above = feet.add(front * (near + 0.06D), 2.6D, side * (near + 0.06D));
		BlockHitResult top = look(body, above, above.add(0.0D, -2.4D, 0.0D));
		if (top.getType() == HitResult.Type.MISS || top.isInsideBlock()
				|| body.getWorld().getFluidState(BlockPos.ofFloored(top.getPos().add(0.0D, 0.05D, 0.0D))).isIn(net.minecraft.registry.tag.FluidTags.WATER)) { return; }
		in.edgeFront[hand] = (float) near;
		in.edgeUp[hand] = (float) (top.getPos().y - feet.y);
	}

	/** Something narrow enough to vault: its near edge, its top, and how soon the ground is low again behind it. */
	private static void bar(Crossed body, Input in, Vec3d feet, float front, float side, float size) {
		double near = Double.NaN;
		for (double up = 0.3D; up < 1.5D; up += 0.35D) {
			Vec3d from = feet.add(0.0D, up, 0.0D);
			BlockHitResult hit = look(body, from, from.add(front * 1.9D * size, 0.0D, side * 1.9D * size));
			if (hit.getType() != HitResult.Type.MISS && !(hit.getPos().distanceTo(from) >= near)) { near = hit.getPos().distanceTo(from); }
		}
		if (Double.isNaN(near)) { return; }
		double top = top(body, feet, front, side, near + 0.06D);
		// Knee-high is a hop, and nobody jumps higher than this.
		if (!(top > 0.45D && top < 1.6D)) { return; }
		for (double deep = 0.25D; deep <= 2.05D; deep += 0.2D) {
			double behind = top(body, feet, front, side, near + deep);
			if (behind > top + 0.1D) { return; }
			if (behind < top - 0.6D) {
				in.barFront = (float) near;
				in.barBack = (float) (near + deep - 0.1D);
				in.barUp = (float) top;
				return;
			}
		}
	}

	/** The height of the ground above the feet at that distance ahead, or far below them. */
	private static double top(Crossed body, Vec3d feet, float front, float side, double ahead) {
		Vec3d above = feet.add(front * ahead, 2.1D, side * ahead);
		BlockHitResult hit = look(body, above, above.add(0.0D, -3.6D, 0.0D));
		return hit.getType() == HitResult.Type.MISS ? -9.0D : hit.isInsideBlock() ? 9.0D : hit.getPos().y - feet.y;
	}

	/** Where a blow met the body: an arrow where it flew in, anybody else where they were looking. Null when there is no telling. */
	private static Vec3d met(Crossed body, DamageSource source) {
		if (source == null || source.getSource() == null) { return null; }
		Entity by = source.getSource();
		Vec3d from;
		Vec3d way;
		if (by instanceof LivingEntity) {
			from = by.getEyePos();
			way = by.getRotationVec(1.0F);
		} else if (by instanceof ProjectileEntity && by.getVelocity().lengthSquared() > 1.0E-4D) {
			way = by.getVelocity().normalize();
			from = by.getPos().subtract(way.multiply(3.0D));
		} else {
			return null;
		}
		return body.getBoundingBox().expand(0.3D).raycast(from, from.add(way.multiply(9.0D))).orElse(null);
	}

	private static BlockHitResult look(Crossed body, Vec3d from, Vec3d to) {
		return body.getWorld().raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, body));
	}

	/**
	 * Degrees a swimmer may tilt from upright without reaching into a wall. Beside one they always stand up and never
	 * on their heads, and the limit gives way gradually, so that the body cannot flip from one tick to the next.
	 */
	static float lying(float tilt, float room, float size) {
		float share = Math.max(0.0F, room / (REACH * size));
		// The exact limit, then its tangent up to level, then on to straight down.
		float most = share < 0.7F ? (float) Math.toDegrees(Math.asin(share)) : share < 1.27F ? 44.4F + 80.0F * (share - 0.7F) : 90.0F + 130.0F * (share - 1.27F);
		return Math.min(tilt, most);
	}

	/** Tips the whole body over. Expects matrices that stand on the ground and face the way the body does. */
	static void place(State state, MatrixStack matrices, float size) {
		float right = state.now[TIP_X];
		float back = state.now[TIP_Z];
		float angle = (float) Math.hypot(right, back);
		matrices.translate(0.0F, state.now[RAISE] * size / 16.0F, state.back * size / 16.0F);
		if (angle < 0.001F) { return; }
		matrices.multiply(new Quaternionf().rotationAxis(angle, back / angle, 0.0F, -right / angle));
	}

	/** The joints of a body with elbows and knees. Middles, which close the gap in a bent limb, may be missing. */
	static final class Rig {
		final ModelPart head, body;
		/** Missing on armor. */
		private final ModelPart jaw, lids;
		/** The hips and the piece between them and the chest; the Brute has his own. */
		final ModelPart pelvis, belly;
		private final Quaternionf hips = new Quaternionf();
		private final float[] rootX = new float[2], rootY = new float[2], rootZ = new float[2];
		final ModelPart[] arms, elbows, legs, knees, ankles, elbowMiddles, kneeMiddles;
		private final float thigh, shin, ankle;
		private final Quaternionf torso = new Quaternionf();
		private final Quaternionf turn = new Quaternionf();
		private final Vector3f at = new Vector3f();
		private final Vector3f reach = new Vector3f(), goal = new Vector3f(), hinge = new Vector3f(), out = new Vector3f(), upper = new Vector3f(), pole = new Vector3f();
		private final Matrix3f frame = new Matrix3f();
		/** From the elbow to the palm. */
		private final float forearm;

		Rig(ModelPart root) {
			this.head = root.getChild("head");
			this.body = root.getChild("body");
			this.jaw = this.head.hasChild("jaw") ? this.head.getChild("jaw") : null;
			this.lids = this.head.hasChild("lids") ? this.head.getChild("lids") : null;
			this.pelvis = this.body.hasChild("pelvis") ? this.body.getChild("pelvis") : null;
			this.belly = this.pelvis == null ? null : this.body.getChild("belly");
			this.arms = new ModelPart[] {root.getChild("right_arm"), root.getChild("left_arm")};
			this.legs = new ModelPart[] {root.getChild("right_leg"), root.getChild("left_leg")};
			this.elbows = pair(this.arms, "forearm");
			this.knees = pair(this.legs, "shin");
			this.ankles = pair(this.knees, "foot");
			this.forearm = this.elbows[0].hasChild("right_hand") ? this.elbows[0].getChild("right_hand").pivotY + 3.0F : 6.0F;
			this.thigh = this.knees[0].pivotY;
			this.shin = this.ankles[0].pivotY;
			this.ankle = HIP - this.thigh - this.shin;
			this.elbowMiddles = pair(this.arms, "elbow");
			this.kneeMiddles = pair(this.legs, "knee");
		}

		private static ModelPart[] pair(ModelPart[] limbs, String name) {
			return limbs[0].hasChild("right_" + name) ? new ModelPart[] {limbs[0].getChild("right_" + name), limbs[1].getChild("left_" + name)} : null;
		}

		void apply(float[] v, float headYaw, float headPitch, boolean ground) {
			float hipX = v[HIP_X];
			float hipY = HIP + v[DROP];
			float hipZ = -v[PUSH];
			this.torso.rotationZYX(v[SWAY], v[TWIST], v[LEAN]);
			this.hips.set(this.torso);
			if (this.pelvis != null) {
				this.hips.rotationZYX(v[HIP_SWAY], v[HIP_TWIST], v[HIP_LEAN]);
				turn(this.pelvis, this.turn.set(this.torso).conjugate().mul(this.hips));
				turn(this.belly, this.turn.set(this.torso).conjugate().mul(this.hips).slerp(STRAIGHT, 0.5F));
			}
			this.at.set(0.0F, -WAIST, 0.0F).rotate(this.hips);
			float neckX = hipX + this.at.x;
			float neckY = hipY + this.at.y;
			float neckZ = hipZ + this.at.z;
			this.at.set(0.0F, WAIST - HIP, 0.0F).rotate(this.torso);
			neckX += this.at.x;
			neckY += this.at.y;
			neckZ += this.at.z;
			this.body.setAngles(v[LEAN], v[TWIST], v[SWAY]);
			this.body.setPivot(neckX, neckY, neckZ);
			float look = v[LOOK];
			float jaw = MathHelper.clamp(v[JAW], 0.0F, SCREAM);
			this.head.setAngles(MathHelper.clamp(headPitch * look * MathHelper.RADIANS_PER_DEGREE + v[NOD] - 0.45F * jaw, -1.35F, 1.25F),
					MathHelper.clamp(MathHelper.wrapDegrees(headYaw) * look * MathHelper.RADIANS_PER_DEGREE + v[SHAKE], -1.6F, 1.6F), v[TILT]);
			// The skull goes up and forward as the jaw drops, or the mouth would open into the collar.
			this.at.set(0.0F, -3.2F * jaw, -2.6F * jaw).rotate(this.torso);
			this.head.setPivot(neckX + this.at.x, neckY + this.at.y, neckZ + this.at.z);
			if (this.jaw != null) { this.jaw.pitch = jaw; }
			for (int i = 0; i < 2; i++) {
				float side = i == 0 ? 1.0F : -1.0F;
				int arm = i == 0 ? RIGHT_ARM : LEFT_ARM;
				ModelPart part = this.arms[i];
				this.turn.set(this.torso).mul(new Quaternionf().rotationZYX(side * v[arm + 2], -side * v[arm + 1], v[arm]));
				turn(part, this.turn);
				// The shoulder goes along with an arm that reaches out or swings back, or up past the head from the side.
				float reach = MathHelper.sin(MathHelper.clamp(-v[arm], -1.2F, 1.5F));
				float lift = 0.5F * Math.max(0.0F, -v[arm] - 1.2F) + Math.max(0.0F, -MathHelper.cos(v[arm + 2]));
				this.at.set(part.getDefaultTransform().pivotX, part.getDefaultTransform().pivotY - MathHelper.clamp(v[SHRUG] + lift, -0.6F, 1.7F),
						part.getDefaultTransform().pivotZ - 0.9F * reach).rotate(this.torso);
				part.setPivot(neckX + this.at.x, neckY + this.at.y, neckZ + this.at.z);
				this.elbows[i].setAngles(v[arm + 3], 0.0F, 0.0F);
				int grip = i == 0 ? RIGHT_GRIP : LEFT_GRIP;
				if (v[grip + 3] > 0.0F) { grab(i, side, v, grip); }
				// The thighs hang from the hips and go wherever those turn.
				this.at.set(this.legs[i].getDefaultTransform().pivotX, 0.0F, 0.0F);
				if (this.pelvis != null) { this.at.rotate(this.hips); }
				leg(i, side, v, hipX + this.at.x, hipY + this.at.y, hipZ + this.at.z, ground);
			}
			bendMiddles();
		}

		/** Brings a hand to a point: the arm turns there and the elbow, which points outward and back, takes up the rest. */
		private void grab(int i, float side, float[] v, int grip) {
			ModelPart part = this.arms[i];
			ModelPart elbow = this.elbows[i];
			float upper = elbow.getDefaultTransform().pivotY;
			float aside = elbow.getDefaultTransform().pivotX;
			// The hand is led from where the pose has it to the point, and the elbow likewise: two turns far apart have no single way between them.
			float w = v[grip + 3];
			this.goal.set(aside, upper + this.forearm * MathHelper.cos(elbow.pitch), this.forearm * MathHelper.sin(elbow.pitch)).rotate(this.turn)
					.lerp(this.reach.set(v[grip] - part.pivotX, v[grip + 1] - part.pivotY, v[grip + 2] - part.pivotZ), w);
			this.pole.set(0.0F, 0.0F, 1.0F).rotate(this.turn).lerp(this.reach.set(-0.85F * side, -0.2F, 0.35F).lerp(this.out.set(-0.45F * side, 0.7F, 0.55F), v[HANG]), w);
			this.hinge.set(1.0F, 0.0F, 0.0F).rotate(this.turn);
			float bend = 0.0F;
			// The elbow sits a little beside the line of the arm, which the first round cannot know.
			for (int round = 0; round < 3; round++) {
				this.reach.set(this.goal).fma(-aside, this.hinge);
				float length = MathHelper.clamp(this.reach.length(), Math.abs(upper - this.forearm) + 0.4F, upper + this.forearm - 0.02F);
				this.reach.normalize();
				bend = (float) Math.acos(MathHelper.clamp((length * length - upper * upper - this.forearm * this.forearm) / (2.0F * upper * this.forearm), -1.0F, 1.0F));
				float open = (float) Math.atan2(this.forearm * MathHelper.sin(bend), upper + this.forearm * MathHelper.cos(bend));
				this.out.set(this.pole).fma(-this.pole.dot(this.reach), this.reach).normalize();
				this.upper.set(this.reach).mul(MathHelper.cos(open)).fma(MathHelper.sin(open), this.out);
				this.out.mul(MathHelper.cos(open)).fma(-MathHelper.sin(open), this.reach);
				this.upper.cross(this.out, this.hinge);
			}
			turn(part, this.turn.setFromNormalized(this.frame.set(this.hinge, this.upper, this.out)));
			elbow.setAngles(-bend, 0.0F, 0.0F);
		}

		private void leg(int i, float side, float[] v, float hipX, float hipY, float hipZ, boolean ground) {
			int foot = i == 0 ? RIGHT_FOOT : LEFT_FOOT;
			ModelPart part = this.legs[i];
			float x = part.getDefaultTransform().pivotX;
			part.setPivot(hipX, hipY, hipZ);
			float dx = x - side * v[foot] - hipX;
			float roll = v[foot + 3];
			float longest = this.thigh + this.shin - 0.01F;
			float dy = 0.0F;
			float dz = 0.0F;
			for (int round = 0; ; round++) {
				float cos = MathHelper.cos(roll);
				float sin = MathHelper.sin(roll);
				// The foot rolls over its toes or over its heel, and that is the point which stays put.
				float edge = roll > 0.0F ? TOE : HEEL;
				dy = HIP + HIP - v[foot + 1] - (this.ankle * cos - edge * sin) - hipY;
				dz = -v[foot + 2] + edge - (this.ankle * sin + edge * cos) - hipZ;
				if (!ground || round == 5 || dy * dy + dz * dz + dx * dx <= longest * longest) { break; }
				// Too far for a flat foot: the heel comes up behind, the toes in front.
				roll += dz > 0.0F ? 0.14F : -0.07F;
			}
			float length = MathHelper.clamp((float) Math.sqrt(dx * dx + dy * dy + dz * dz), 2.5F, longest);
			float bend = (length * length - this.thigh * this.thigh - this.shin * this.shin) / (2.0F * this.thigh * this.shin);
			float knee = (float) Math.acos(MathHelper.clamp(bend, -1.0F, 1.0F));
			float pitch = (float) Math.atan2(dz, dy)
					- (float) Math.atan2(this.shin * MathHelper.sin(knee), this.thigh + this.shin * MathHelper.cos(knee));
			part.setAngles(pitch, 0.0F, -(float) Math.atan2(dx, Math.max(4.0F, Math.sqrt(dy * dy + dz * dz))));
			this.knees[i].setAngles(knee, 0.0F, 0.0F);
			this.ankles[i].setAngles(MathHelper.clamp(roll - pitch - knee, -1.1F, 1.35F), 0.0F, 0.0F);
		}

		/** Takes the bend out of the back again, for poses that know only one piece. */
		void straighten(float weight) {
			if (this.pelvis == null) { return; }
			for (ModelPart part : new ModelPart[] {this.pelvis, this.belly}) {
				part.setAngles(part.pitch * (1.0F - weight), part.yaw * (1.0F - weight), part.roll * (1.0F - weight));
			}
		}

		void blink(boolean shut) {
			if (this.lids != null) { this.lids.visible = shut; }
		}

		void bendMiddles() {
			for (int i = 0; i < 2; i++) {
				if (this.elbowMiddles != null) { this.elbowMiddles[i].setAngles(0.5F * this.elbows[i].pitch, 0.5F * this.elbows[i].yaw, 0.5F * this.elbows[i].roll); }
				if (this.kneeMiddles != null) { this.kneeMiddles[i].setAngles(0.5F * this.knees[i].pitch, 0.0F, 0.0F); }
			}
		}
	}

	/** Model parts turn by roll, yaw, then pitch. JOML 1.10.5's getEulerAnglesZYX is wrong once two axes combine. */
	static void turn(ModelPart part, Quaternionf q) {
		part.setAngles((float) Math.atan2(2.0F * (q.w * q.x + q.y * q.z), 1.0F - 2.0F * (q.x * q.x + q.y * q.y)),
				(float) Math.asin(MathHelper.clamp(2.0F * (q.w * q.y - q.x * q.z), -1.0F, 1.0F)),
				(float) Math.atan2(2.0F * (q.w * q.z + q.x * q.y), 1.0F - 2.0F * (q.y * q.y + q.z * q.z)));
	}
}
