package com.branrod.crossednomad.entity.ai;

import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Pure swimming arithmetic, after vanilla's Drowned: free three-dimensional motion with inertia instead of
 * the buoyancy, gravity and drag an ordinary mob gets. Nothing here knows about the world.
 */
public final class CrossedSwimMotion {
	/**
	 * A sprinting player covers about 0.281 blocks a tick on land and 0.196 swimming. Crossed keep that same
	 * ratio to their own running pace, so water neither saves the player nor turns pursuers into dolphins.
	 */
	static final double SWIM_TO_RUN = 0.70D;
	/** Feet below the waterline while riding the surface: body level with it, eyes and mouth clear. */
	static final double SURFACE_DEPTH = 1.25D;
	/** A level swimmer's body is drawn around the middle of the standing box, as it is for Drowned. */
	static final double BODY_MIDDLE = 0.975D;
	static final double CONTACT_GAP = 0.9D;
	private static final double ACCELERATION = 0.028D;
	/** Speed carried in from the shore bleeds off gently instead of stopping dead in the shallows. */
	private static final double GLIDE = 0.010D;
	private static final double MIN_DEPTH_SHARE = 0.4D;
	private static final double VERTICAL_GAIN = 0.3D;
	private static final double HORIZONTAL_GAIN = 0.5D;

	private CrossedSwimMotion() { }

	/** Velocity that heads for an offset: full pace far away, settling without overshoot close to it. */
	static Vec3d toward(Vec3d offset, double pace) {
		double level = offset.horizontalLength();
		// Dives and climbs follow the straight line; a small depth error is still corrected briskly.
		double steepest = pace * Math.max(MIN_DEPTH_SHARE, Math.abs(offset.y) / Math.max(1.0E-4D, offset.length()));
		double vertical = MathHelper.clamp(offset.y * VERTICAL_GAIN, -steepest, steepest);
		if (level < 1.0E-4D) { return new Vec3d(0.0D, vertical, 0.0D); }
		double forward = Math.min(Math.sqrt(Math.max(0.0D, pace * pace - vertical * vertical)), level * HORIZONTAL_GAIN);
		return new Vec3d(offset.x / level * forward, vertical, offset.z / level * forward);
	}

	/** Beside the quarry: match their motion and keep arm's length instead of climbing onto them. */
	static Vec3d hold(Vec3d offset, Vec3d quarryVelocity, double pace) {
		double level = Math.max(1.0E-4D, offset.horizontalLength());
		double close = MathHelper.clamp((level - CONTACT_GAP) * 0.25D, -0.05D, 0.05D);
		Vec3d wanted = new Vec3d(quarryVelocity.x + offset.x / level * close,
				quarryVelocity.y + MathHelper.clamp(offset.y * VERTICAL_GAIN, -pace, pace),
				quarryVelocity.z + offset.z / level * close);
		return wanted.length() > pace ? wanted.normalize().multiply(pace) : wanted;
	}

	/** One tick of bounded acceleration, so starts, turns and dives always take visible time. */
	public static Vec3d accelerate(Vec3d velocity, Vec3d wanted) {
		Vec3d change = wanted.subtract(velocity);
		double length = change.length();
		boolean gliding = velocity.lengthSquared() > wanted.lengthSquared() && velocity.dotProduct(wanted) > 0.0D
				&& velocity.normalize().dotProduct(wanted.normalize()) > 0.8D;
		double limit = gliding ? GLIDE : ACCELERATION;
		return length <= limit ? wanted : velocity.add(change.multiply(limit / length));
	}

	/** Upward speed that carries a body leaving the water just over a bank this far above its feet; vanilla always gives 0.3. */
	public static double leaveWater(double rise) {
		return Math.min(0.3D, -0.04D + Math.sqrt(0.0016D + 0.16D * (Math.max(0.0D, rise) + 0.15D)));
	}

	/** Where to swim so a moving quarry is met rather than followed. */
	static Vec3d intercept(Vec3d from, Vec3d quarry, Vec3d quarryVelocity, double pace) {
		double ticks = Math.min(20.0D, from.distanceTo(quarry) / Math.max(0.05D, pace));
		return quarry.add(quarryVelocity.multiply(ticks));
	}
}
