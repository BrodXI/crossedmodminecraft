package com.branrod.crossednomad.camp;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * The part one Crossed plays in the life of its camp. It holds a pose, a place and a direction, and nothing else: the
 * walking there is ordinary roaming by the traversal goal. Whatever is worth a Crossed's attention ends it at once.
 */
public final class CampRole {
	private Vec3d escape;
	private int escaping;

	/** The last shuffle from the end of the path onto the seat itself. */
	public static final double SHUFFLE = 3.2D;
	private static final int SETTLE_LIMIT = 120;
	private static final int RISE_LIMIT = 80;
	private static final double SHUFFLE_STEP = 0.055D;
	private static final float TURN = 9.0F;

	private final Crossed mob;
	private boolean foraging;
	private boolean resident;
	private Vec3d place;
	private float yaw;
	/** What they look at now and then. */
	private Vec3d interest;
	private Vec3d glance;
	private int glanceTicks;
	/** World time at which they would get up again. */
	private long until;
	private CampActivity pending = CampActivity.NONE;
	/** What they mean to do once they are really there. */
	private CampPosture posture = CampPosture.STAND;
	/** Firm ground next to the place, to get up onto. */
	private Vec3d exit;
	private int settling;
	private int rising;
	private boolean holdsProp;
	private int calmAt;
	private boolean disturbed;

	public CampRole(Crossed mob) { this.mob = mob; }

	/** Belongs to a camp and is at home there, so keeping close to the leader does not matter. */
	/** Out for the camp with a few others. Told anew with every round, so never saved. */
	public boolean foraging() { return this.foraging; }

	public void setForaging(boolean foraging) { this.foraging = foraging; }

	public boolean resident() { return this.resident; }

	public void setResident(boolean resident) {
		this.resident = resident;
		if (!resident) { stop(); }
	}

	public CampActivity activity() { return this.settling > 0 ? this.pending : this.mob.getCampActivity(); }
	public Vec3d place() { return this.place; }
	public float yaw() { return this.yaw; }
	public Vec3d interest() { return this.interest; }
	public long until() { return this.until; }

	/** Cannot get into place. */
	public boolean failed() { return this.place != null && this.settling > SETTLE_LIMIT; }

	/** Still getting to their feet. */
	public boolean rising() { return this.rising > 0; }

	/** Sitting, lying or standing where they meant to. */
	public boolean settled() { return this.place != null && this.settling == 0; }

	/** Takes up an activity here. They only sit or lie down once they have shuffled into place. */
	public void begin(CampActivity activity, CampPosture posture, Vec3d place, float yaw, Vec3d interest, Vec3d exit, long until) {
		this.posture = posture;
		this.exit = exit;
		this.rising = 0;
		boolean there = place == null || activity.moves() || near(place);
		this.settling = there ? 0 : 1;
		this.place = place;
		this.yaw = yaw;
		this.interest = interest;
		this.until = until;
		this.glance = null;
		this.glanceTicks = 0;
		this.mob.setCampPose(there ? activity : CampActivity.NONE, there ? posture : CampPosture.STAND);
		if (!there) { this.pending = activity; }
	}

	private boolean near(Vec3d there) {
		double dx = there.x - this.mob.getX();
		double dz = there.z - this.mob.getZ();
		return dx * dx + dz * dz < 0.12D * 0.12D && Math.abs(there.y - this.mob.getY()) < 0.3D;
	}

	/** Done with it: up, back onto open ground, and free to go. */
	public void finish() {
		Vec3d to = this.exit;
		boolean low = this.mob.getCampPosture() != CampPosture.STAND;
		stop();
		if (low || to != null && !near(to) && to.isInRange(this.mob.getPos(), SHUFFLE + 0.4D)) {
			this.exit = to;
			this.rising = RISE_LIMIT;
		}
	}

	/** Out of a corner, or out of the fire, onto open ground. Unlike anything else here it goes on while they are upset. */
	public void stepOut(Vec3d to) {
		stop();
		this.escape = to;
		this.escaping = 90;
	}

	public boolean steppingOut() { return this.escape != null; }

	/** Holds something in the free hand for as long as the activity lasts. Never replaces anything they own. */
	public void hold(ItemStack prop) {
		if (this.mob.getEquippedStack(EquipmentSlot.OFFHAND).isEmpty()) {
			this.mob.equipStack(EquipmentSlot.OFFHAND, prop);
			this.mob.setEquipmentDropChance(EquipmentSlot.OFFHAND, 0.0F);
			this.holdsProp = true;
		}
	}

	public void stop() {
		if (this.holdsProp) {
			this.holdsProp = false;
			this.mob.equipStack(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			this.mob.setEquipmentDropChance(EquipmentSlot.OFFHAND, MobEntity.DEFAULT_DROP_CHANCE);
		}
		this.place = null;
		this.exit = null;
		this.settling = 0;
		this.rising = 0;
		this.interest = null;
		this.glance = null;
		if (this.mob.getCampActivity() != CampActivity.NONE) { this.mob.setCampPose(CampActivity.NONE, CampPosture.STAND); }
	}

	/** Something is wrong. They are up at once, and it takes them a while to settle down again. */
	public void disturb(int ticks) {
		stop();
		this.disturbed = true;
		this.calmAt = this.mob.age + ticks;
	}

	/** Has, or has only just had, something more important to do. */
	public boolean disturbed() {
		if (this.disturbed && this.mob.age >= this.calmAt && !alarmed()) { this.disturbed = false; }
		return this.disturbed;
	}

	/** Is dealing with something right now. */
	public boolean alarmed() {
		return this.mob.getTarget() != null || this.mob.hurtTime > 0 || this.mob.isOnFire() || this.mob.hasActiveLastKnownTargetSearch()
				|| this.mob.getActiveRaidId() != null;
	}

	/** Every tick on the server, after the goals and before the look and move controls. */
	public void tick() {
		if (!this.resident && this.mob.getCampActivity() == CampActivity.NONE) { return; }
		if (this.escape != null && (--this.escaping <= 0 || this.mob.getTarget() != null || near(this.escape) || !shuffle(this.escape))) { this.escape = null; }
		if (alarmed()) {
			// Nobody drops everything for a sheep for long, but everybody does for a survivor.
			disturb(160 + this.mob.getRandom().nextInt(360));
			return;
		}
		if (this.escape != null) { return; }
		if (this.rising > 0) {
			this.rising--;
			// First up, then away from the log.
			if (this.rising < RISE_LIMIT - 12 && (this.exit == null || near(this.exit) || !shuffle(this.exit))) { this.rising = 0; }
			// Once is enough, even if somebody else stands there.
			if (this.rising == 0) { this.exit = null; }
			return;
		}
		if (this.place == null || this.mob.getCampActivity().moves()) { return; }
		settle();
		look();
	}

	/** One small step. Collisions apply as to any other step. */
	private boolean shuffle(Vec3d to) {
		double dx = to.x - this.mob.getX();
		double dz = to.z - this.mob.getZ();
		double left = Math.sqrt(dx * dx + dz * dz);
		if (left > SHUFFLE + 0.4D || !this.mob.isOnGround()) { return false; }
		if (left > 0.03D) {
			double step = Math.min(SHUFFLE_STEP, left);
			Vec3d next = this.mob.getPos().add(dx / left * 0.3D, 0.0D, dz / left * 0.3D);
			if (CampPieceBlock.Fire.burnsAt(this.mob.getWorld(), next) && !CampPieceBlock.Fire.burnsAt(this.mob.getWorld(), this.mob.getPos())) { return false; }
			this.mob.move(MovementType.SELF, new Vec3d(dx / left * step, 0.0D, dz / left * step));
		}
		return true;
	}

	private void settle() {
		shuffle(this.place);
		if (this.settling > 0) {
			this.settling++;
			if (near(this.place)) {
				this.settling = 0;
				this.mob.setCampPose(this.pending, this.posture);
			}
		} else if (!this.mob.getPos().isInRange(this.place, this.posture == CampPosture.STAND ? 0.6D : 0.35D)) {
			// Somebody pushed them off their place.
			this.settling = 1;
			this.pending = this.mob.getCampActivity();
			this.mob.setCampPose(CampActivity.NONE, CampPosture.STAND);
		}
		float turned = MathHelper.stepUnwrappedAngleTowards(this.mob.getYaw(), this.yaw, TURN);
		this.mob.setYaw(turned);
		this.mob.setBodyYaw(turned);
	}

	private void look() {
		CampActivity activity = this.mob.getCampActivity();
		if (activity == CampActivity.SLEEP || this.settling > 0) { return; }
		if (--this.glanceTicks <= 0) {
			this.glanceTicks = 30 + this.mob.getRandom().nextInt(110);
			boolean drifts = activity == CampActivity.SIT || activity == CampActivity.SLOUCH || activity == CampActivity.LISTEN;
			this.glance = null;
			if (this.interest == null || drifts && this.mob.getRandom().nextInt(3) == 0) {
				double angle = Math.toRadians(this.yaw + (this.mob.getRandom().nextFloat() - 0.5F) * 120.0F);
				this.glance = this.mob.getEyePos().add(-Math.sin(angle) * 5.0D, this.mob.getRandom().nextDouble() * 1.6D - 1.0D, Math.cos(angle) * 5.0D);
			}
		}
		Vec3d at = this.glance != null ? this.glance : this.interest;
		if (at != null) { this.mob.getLookControl().lookAt(at.x, at.y, at.z, 7.0F, 40.0F); }
	}

	/** So that whoever sat by the fire when the chunk was saved still sits there when it comes back. */
	public void writeNbt(NbtCompound nbt) {
		if (this.holdsProp) { nbt.putBoolean("CampProp", true); }
		if (this.place == null || this.settling > 0 || this.mob.getCampActivity().moves()) { return; }
		NbtCompound role = new NbtCompound();
		role.putByte("Activity", (byte) this.mob.getCampActivity().ordinal());
		role.putByte("Posture", (byte) this.mob.getCampPosture().ordinal());
		role.putDouble("X", this.place.x);
		role.putDouble("Y", this.place.y);
		role.putDouble("Z", this.place.z);
		role.putFloat("Yaw", this.yaw);
		if (this.exit != null) {
			role.putDouble("ExitX", this.exit.x);
			role.putDouble("ExitY", this.exit.y);
			role.putDouble("ExitZ", this.exit.z);
		}
		role.putLong("Until", this.until);
		if (this.interest != null) {
			role.putDouble("LookX", this.interest.x);
			role.putDouble("LookY", this.interest.y);
			role.putDouble("LookZ", this.interest.z);
		}
		nbt.put("CampRole", role);
	}

	public void readNbt(NbtCompound nbt) {
		this.holdsProp = nbt.getBoolean("CampProp");
		if (!nbt.contains("CampRole")) {
			stop();
			return;
		}
		NbtCompound role = nbt.getCompound("CampRole");
		Vec3d at = new Vec3d(role.getDouble("X"), role.getDouble("Y"), role.getDouble("Z"));
		if (at.squaredDistanceTo(this.mob.getPos()) > 4.0D) {
			// Brought back somewhere else than where they sat.
			stop();
			return;
		}
		this.resident = true;
		begin(CampActivity.read(role.getByte("Activity")), CampPosture.read(role.getByte("Posture")), at, role.getFloat("Yaw"),
				role.contains("LookX") ? new Vec3d(role.getDouble("LookX"), role.getDouble("LookY"), role.getDouble("LookZ")) : null,
				role.contains("ExitX") ? new Vec3d(role.getDouble("ExitX"), role.getDouble("ExitY"), role.getDouble("ExitZ")) : null, role.getLong("Until"));
		// Only those who had settled are saved. A nudge just before that does not make them get up now.
		if (this.settling > 0 && at.isInRange(this.mob.getPos(), 0.6D)) {
			this.settling = 0;
			this.mob.setCampPose(this.pending, this.posture);
		}
	}
}
