package com.branrod.crossednomad.camp;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.structure.block.CotBlock;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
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
	private static final double HOP = 1.35D;
	private static final int RISE_LIMIT = 80;
	private static final double SHUFFLE_STEP = 0.055D;
	private static final float TURN = 9.0F;

	/** Hand over hand, about as fast as a player who takes their time. */
	private static final double CLIMB_STEP = 0.1D;
	private static final double CLIMB_FAST = 0.15D;
	private static final double CLIMB_REACH = 1.3D;
	private static final int CLIMB_STALL = 40;

	/**
	 * A way up in the world.
	 *
	 * @param foot   the ground before the ladder
	 * @param rungs  its lowest block
	 * @param height how many blocks of ladder; one stands that much higher in the end
	 * @param off    the block on top one steps off to, behind the ladder
	 */
	public record Ascent(BlockPos foot, BlockPos rungs, int height, BlockPos off) {
		double top() { return this.rungs.getY() + this.height; }
	}

	private enum Climb { NONE, UP, OVER, ON_TOP, BACK, DOWN, AWAY }

	private final Crossed mob;
	/** The ladder they are on, or came up by. Whoever has one has to climb down again, whatever happens. */
	private Ascent ascent;
	private Climb climb = Climb.NONE;
	private double lastHeight;
	private int stalled;
	private boolean hurried;
	/** The bed that is theirs while they lie in it. */
	private BlockPos bed;
	private boolean foraging;
	private boolean wayfaring;
	private boolean resident;
	// A physical return order is renewed by the population director, never saved or transferred on folding.
	private long homewardUntil = -1L;
	private boolean homewardTravelAdmitted;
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

	/** On the road with a band that nobody leads: goes its own way beside the others and does not fall in behind anybody. */
	public boolean wayfaring() { return this.wayfaring; }

	public void setWayfaring(boolean wayfaring) { this.wayfaring = wayfaring; }

	/** True only on the handoff: the previous roam waypoint may belong to an entirely different job. */
	public boolean orderHome(int leaseTicks) {
		long now = this.mob.getWorld().getTime();
		boolean first = this.homewardUntil < now;
		if (first) { this.homewardTravelAdmitted = false; }
		this.homewardUntil = now + leaseTicks;
		return first;
	}

	public void cancelHomeward() {
		this.homewardUntil = -1L;
		this.homewardTravelAdmitted = false;
	}

	/** This lease supplied a real route rather than merely waiting for one. */
	public void admitHomewardTravel() { this.homewardTravelAdmitted = true; }

	/** Called only when the director observes its original pursuer physically enter its own yard.
	 * The old search has yielded to a real homeward route and must not start alarming the returned resident again. */
	public void completeHomeward() {
		if (this.homewardTravelAdmitted && prioritizesHomeward() && this.mob.getActiveRaidId() == null
				&& !this.mob.hasActiveHuntingPartyInvestigation() && this.mob.hasActiveLastKnownTargetSearch()) {
			this.mob.clearLastKnownTargetSearch();
		}
		cancelHomeward();
	}

	public boolean homewardOrdered() { return this.homewardUntil >= this.mob.getWorld().getTime(); }

	/** Fresh first-hand evidence gets a short search; ordinary ambient clues cannot redirect a returning resident. */
	public boolean prioritizesHomeward() {
		return homewardOrdered() && !this.foraging && this.mob.getTarget() == null
				&& !this.mob.hasRecentDirectPlayerSearchEvidence(120L);
	}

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

	/** Still getting to their feet, or down from somewhere. */
	public boolean rising() { return this.rising > 0 || this.climb == Climb.BACK || this.climb == Climb.DOWN || this.climb == Climb.AWAY; }

	/** On a ladder or up where it leads, and not to be sent anywhere else. */
	public boolean aloft() { return this.climb != Climb.NONE; }

	/** Has their hands full with a ladder, so nobody else decides where they go. */
	public boolean climbing() { return this.climb != Climb.NONE && this.climb != Climb.ON_TOP; }

	/** The lowest rung of the ladder they need, or null. */
	public BlockPos ladder() { return this.ascent == null ? null : this.ascent.rungs(); }

	/** Goes up there first. To be followed by {@link #begin}. */
	public void ascend(Ascent ascent) {
		this.ascent = ascent;
		boolean there = this.mob.getY() > ascent.top() - 0.5D;
		this.climb = there ? Climb.ON_TOP : Climb.UP;
		this.stalled = 0;
		this.hurried = false;
		this.lastHeight = this.mob.getY();
	}

	/** Lies down in this one. To be called after {@link #begin}. */
	public void take(BlockPos bed) {
		this.bed = bed.toImmutable();
		if (this.mob.getCampActivity() == CampActivity.SLEEP) { CotBlock.occupy(this.mob.getWorld(), this.bed, true); }
	}

	/** They are no longer in the world. Whatever they had is anybody's again. */
	public void vacate() {
		if (this.bed != null && this.mob.getCampActivity() == CampActivity.SLEEP) { CotBlock.occupy(this.mob.getWorld(), this.bed, false); }
		this.bed = null;
	}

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
		if (climbing()) {
			there = false;
			this.settling = 1;
		}
		this.mob.setCampPose(there ? activity : climbing() ? CampActivity.CLIMB : CampActivity.NONE, there ? posture : CampPosture.STAND);
		if (!there) { this.pending = activity; }
	}

	private boolean near(Vec3d there) {
		double dx = there.x - this.mob.getX();
		double dz = there.z - this.mob.getZ();
		return dx * dx + dz * dz < 0.12D * 0.12D && Math.abs(there.y - this.mob.getY()) < 0.3D;
	}

	/** Done with it: up, back onto open ground, and free to go. */
	public void finish() {
		if (aloft()) {
			stop();
			this.hurried = false;
			return;
		}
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
		vacate();
		this.place = null;
		this.exit = null;
		this.settling = 0;
		this.rising = 0;
		this.interest = null;
		this.glance = null;
		if (aloft() && this.climb != Climb.BACK && this.climb != Climb.DOWN && this.climb != Climb.AWAY) {
			// Whatever they were doing up there is over, but they are still up there.
			this.climb = this.climb == Climb.UP ? Climb.DOWN : Climb.BACK;
			this.stalled = 0;
			this.hurried = true;
			this.lastHeight = this.mob.getY();
		}
		CampActivity left = climbing() ? CampActivity.CLIMB : CampActivity.NONE;
		if (this.mob.getCampActivity() != left) { this.mob.setCampPose(left, CampPosture.STAND); }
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
		if (aloft() && !climb()) { return; }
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
		if (this.bed != null && CotBlock.head(this.mob.getWorld(), this.bed) == null) {
			// Somebody has pulled it out from under them.
			finish();
			return;
		}
		settle();
		look();
	}

	// ---------------------------------------------------------------- up and down

	/** One tick on the way up, up there, or on the way down. Returns whether there is anything left to decide this tick. */
	private boolean climb() {
		double top = this.ascent.top();
		Vec3d here = this.mob.getPos();
		if (this.climb == Climb.ON_TOP) {
			if (here.y < top - 0.9D) {
				// It has come down under them, or somebody has pushed them off.
				getOff();
				stop();
				return true;
			}
			// Somebody up here with them is dealt with up here.
			LivingEntity target = this.mob.getTarget();
			if (!alarmed() || target == null || target.getY() < top - 1.0D || target.squaredDistanceTo(this.mob) > 16.0D) { return true; }
			this.place = null;
			if (this.mob.getCampActivity() != CampActivity.NONE) { this.mob.setCampPose(CampActivity.NONE, CampPosture.STAND); }
			return false;
		}
		if (this.climb == Climb.UP && alarmed()) { stop(); }
		// A blow has to be able to throw them off.
		if (this.mob.hurtTime > 5) { return false; }
		Vec3d rungs = Vec3d.ofBottomCenter(this.ascent.rungs());
		double beside = Math.hypot(rungs.x - here.x, rungs.z - here.z);
		Vec3d wall = Vec3d.ofBottomCenter(this.ascent.off()).subtract(rungs);
		float yaw = (float) Math.toDegrees(MathHelper.atan2(-wall.x, wall.z));
		this.mob.setYaw(MathHelper.stepUnwrappedAngleTowards(this.mob.getYaw(), yaw, 2.0F * TURN));
		this.mob.setBodyYaw(this.mob.getYaw());
		this.mob.setHeadYaw(this.mob.getYaw());
		this.mob.fallDistance = Math.min(this.mob.fallDistance, 3.0F);
		switch (this.climb) {
			case UP -> {
				if (beside > CLIMB_REACH + 1.0D || !whole()) {
					getOff();
					stop();
					return false;
				}
				if (here.y > top + 0.02D) {
					this.climb = Climb.OVER;
				} else {
					// First up to it, then up on it.
					boolean on = beside < 0.35D;
					drift(rungs, on ? Math.min(CLIMB_STEP, top + 0.06D - here.y) : this.mob.isOnGround() ? 0.0D : -CLIMB_STEP);
				}
			}
			case OVER -> {
				Vec3d off = Vec3d.ofBottomCenter(this.ascent.off());
				if (Math.hypot(off.x - here.x, off.z - here.z) < 0.15D) {
					this.climb = Climb.ON_TOP;
					this.mob.setVelocity(Vec3d.ZERO);
					this.mob.setCampPose(CampActivity.NONE, CampPosture.STAND);
					return true;
				}
				drift(off, here.y < top + 0.02D ? 0.04D : 0.0D);
			}
			case BACK -> {
				if (here.y < top - 0.9D) { this.climb = Climb.DOWN; } else {
					// Along the platform to the opening, and then backwards onto the ladder.
					Vec3d off = Vec3d.ofBottomCenter(this.ascent.off());
					boolean leaving = Math.abs((here.x - off.x) * wall.x + (here.z - off.z) * wall.z) < 1.2D
							&& Math.abs((here.x - off.x) * wall.z - (here.z - off.z) * wall.x) < 0.12D && (here.x - off.x) * wall.x + (here.z - off.z) * wall.z < 0.12D;
					drift(leaving ? rungs : off, this.mob.isOnGround() || here.y > top + 0.01D ? this.mob.getVelocity().y : 0.0D);
					if (beside < 0.08D) { this.climb = Climb.DOWN; }
				}
			}
			case DOWN -> {
				if (this.mob.isOnGround() && here.y < top - 0.9D) {
					this.climb = Climb.AWAY;
					this.stalled = 0;
					this.mob.setCampPose(CampActivity.NONE, CampPosture.STAND);
					return false;
				}
				// Without a rung to hold on to they simply fall.
				if (held()) { drift(rungs, -(this.hurried ? CLIMB_FAST : CLIMB_STEP)); }
			}
			case AWAY -> {
				// Out from between the rungs, also in a hurry: no walk begins there.
				Vec3d foot = Vec3d.ofBottomCenter(this.ascent.foot());
				if (Math.hypot(foot.x - here.x, foot.z - here.z) < 0.2D || !this.mob.isOnGround() && this.stalled > 4) {
					getOff();
					return true;
				}
				drift(foot, this.mob.getVelocity().y);
			}
			default -> { }
		}
		boolean moving = Math.abs(here.y - this.lastHeight) > 0.02D;
		this.lastHeight = here.y;
		this.stalled = moving ? 0 : this.stalled + 1;
		if (this.stalled > CLIMB_STALL) {
			this.stalled = 0;
			if (this.climb == Climb.UP || this.climb == Climb.OVER) {
				// Somebody is in the way. Another time, then.
				boolean ground = this.mob.isOnGround();
				if (ground && here.y < top - 0.9D) { getOff(); }
				stop();
			} else if (this.climb == Climb.DOWN && here.y >= top - 0.9D) {
				// Pushed off the opening before they had a rung. Nobody is left up there.
				this.climb = Climb.BACK;
			} else if (this.climb == Climb.DOWN || this.climb == Climb.AWAY) {
				getOff();
			}
		}
		return false;
	}

	private void getOff() {
		this.climb = Climb.NONE;
		this.ascent = null;
		this.stalled = 0;
	}

	/** Moves like anybody on a ladder: a small step at a time, and whatever is in the way stops them. */
	private void drift(Vec3d to, double up) {
		double dx = to.x - this.mob.getX();
		double dz = to.z - this.mob.getZ();
		double left = Math.sqrt(dx * dx + dz * dz);
		double step = left < 1.0E-4D ? 0.0D : Math.min(SHUFFLE_STEP * 1.3D, left) / left;
		this.mob.getNavigation().stop();
		// In a fight the move control takes away whatever speed they have along the ground, and up here they cannot fight yet.
		if (step > 0.0D) { this.mob.move(MovementType.SELF, new Vec3d(dx * step, 0.0D, dz * step)); }
		this.mob.setVelocity(0.0D, up, 0.0D);
	}

	private boolean held() {
		return this.mob.getWorld().getBlockState(BlockPos.ofFloored(this.ascent.rungs().getX(), this.mob.getY(), this.ascent.rungs().getZ())).isIn(BlockTags.CLIMBABLE);
	}

	/** Every rung from here on is there, and room to get off. */
	private boolean whole() {
		var world = this.mob.getWorld();
		for (int up = Math.max(0, MathHelper.floor(this.mob.getY()) - this.ascent.rungs().getY()); up < this.ascent.height(); up++) {
			if (!world.getBlockState(this.ascent.rungs().up(up)).isIn(BlockTags.CLIMBABLE)) { return false; }
		}
		return true;
	}

	/** One small step. Collisions apply as to any other step. */
	private boolean shuffle(Vec3d to) {
		double dx = to.x - this.mob.getX();
		double dz = to.z - this.mob.getZ();
		double left = Math.sqrt(dx * dx + dz * dz);
		if (left > SHUFFLE + 0.4D || !this.mob.isOnGround()) { return false; }
		if (to.y - this.mob.getY() > 0.7D && left < HOP && left > 0.12D) {
			// Up onto a trunk that lies about. Too high for a step.
			this.mob.setVelocity(dx * 0.13D, 0.42D, dz * 0.13D);
			this.mob.velocityDirty = true;
			return true;
		}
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
				if (this.bed != null) {
					if (CotBlock.occupied(this.mob.getWorld(), this.bed)) {
						// Somebody was faster.
						this.bed = null;
						finish();
						return;
					}
					CotBlock.occupy(this.mob.getWorld(), this.bed, true);
				}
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
			boolean drifts = activity == CampActivity.SIT || activity == CampActivity.SLOUCH || activity == CampActivity.LISTEN || activity == CampActivity.WARM;
			this.glance = null;
			if (this.interest == null || drifts && this.mob.getRandom().nextInt(3) == 0) {
				double angle = Math.toRadians(this.yaw + (this.mob.getRandom().nextFloat() - 0.5F) * 120.0F);
				this.glance = this.mob.getEyePos().add(-Math.sin(angle) * 5.0D, this.mob.getRandom().nextDouble() * 1.6D - 1.0D, Math.cos(angle) * 5.0D);
			}
		}
		if (scans(activity) && this.interest != null) {
			// Slowly from one side to the other, and now and then back to where something moved.
			double angle = Math.toRadians(this.yaw + 55.0F * MathHelper.sin((this.mob.age + this.mob.getId() * 37) / 70.0F));
			this.glance = this.mob.getEyePos().add(-Math.sin(angle) * 12.0D, activity == CampActivity.LOOKOUT ? -2.5D : -0.3D, Math.cos(angle) * 12.0D);
		}
		Vec3d at = this.glance != null ? this.glance : this.interest;
		if (at != null) { this.mob.getLookControl().lookAt(at.x, at.y, at.z, 7.0F, 40.0F); }
	}

	private static boolean scans(CampActivity activity) { return activity == CampActivity.WATCH || activity == CampActivity.LOOKOUT; }

	/** So that whoever sat by the fire when the chunk was saved still sits there when it comes back. */
	public void writeNbt(NbtCompound nbt) {
		if (this.holdsProp) { nbt.putBoolean("CampProp", true); }
		if (this.ascent != null) {
			nbt.putLongArray("CampClimb", new long[] {this.ascent.foot().asLong(), this.ascent.rungs().asLong(), this.ascent.off().asLong(), this.ascent.height(), this.climb == Climb.ON_TOP ? 1L : 0L});
		}
		if (this.place == null || this.settling > 0 || this.mob.getCampActivity().moves()) { return; }
		NbtCompound role = new NbtCompound();
		role.putByte("Activity", (byte) this.mob.getCampActivity().ordinal());
		role.putByte("Posture", (byte) this.mob.getCampPosture().ordinal());
		role.putDouble("X", this.place.x);
		role.putDouble("Y", this.place.y);
		role.putDouble("Z", this.place.z);
		role.putFloat("Yaw", this.yaw);
		if (this.bed != null) { role.putLong("Bed", this.bed.asLong()); }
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
		long[] way = nbt.getLongArray("CampClimb");
		if (way.length == 5) {
			this.ascent = new Ascent(BlockPos.fromLong(way[0]), BlockPos.fromLong(way[1]), (int) way[3], BlockPos.fromLong(way[2]));
			// Whoever was on the ladder comes down again; whoever had got there is still there. On the platform they have to
			// walk to the ladder first.
			this.climb = Vec3d.ofBottomCenter(this.ascent.rungs()).squaredDistanceTo(this.mob.getX(), this.ascent.rungs().getY(), this.mob.getZ()) > 25.0D ? Climb.NONE
					: way[4] == 1L ? Climb.ON_TOP : this.mob.getY() >= this.ascent.top() - 0.9D ? Climb.BACK : Climb.DOWN;
			if (this.climb == Climb.NONE) { this.ascent = null; }
			this.lastHeight = this.mob.getY();
		}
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
		if (role.contains("Bed")) { this.bed = BlockPos.fromLong(role.getLong("Bed")); }
		// Only those who had settled are saved. A nudge just before that does not make them get up now.
		if (this.settling > 0 && at.isInRange(this.mob.getPos(), 0.6D)) {
			this.settling = 0;
			this.mob.setCampPose(this.pending, this.posture);
		}
	}
}
