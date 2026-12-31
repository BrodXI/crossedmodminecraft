package com.branrod.crossednomad.entity;

import java.util.UUID;

import com.branrod.crossednomad.camp.CampActivity;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * What one Crossed lets the others, and whoever watches, know about what it is doing: pointing out a survivor, the leader's
 * raised hand and his go, and fits of laughter. It only shows what has already been decided elsewhere. Nobody walks,
 * fights or notices anybody because of it.
 */
public final class BodyLanguage {
	private static final double MATES = 16.0D;
	/** One of them pointing is enough. */
	private static final int POINT_AGAIN = 200;
	private static final double POINT_FROM = 5.0D * 5.0D;
	private static final double SIGN_WITHIN = 14.0D * 14.0D;
	/** Orders come every {@link CrewCommand#ORDER_INTERVAL_TICKS}. */
	private static final int ORDER_KEPT = 3 * CrewCommand.ORDER_INTERVAL_TICKS / 2;

	static final int FIT_TICKS = 78;
	private static final int CHECK = 20;
	/** How rarely somebody laughs at nothing, in checks: every twelve minutes or so, but far oftener while they look for somebody. */
	private static final int IDLE_ODDS = 700, SEARCH_ODDS = 45;
	private static final int LAUGH_AGAIN = 900;
	private static final double HEARD = 24.0D;
	private static final double CATCHING = 8.0D;
	/** However many of them there are around a player. */
	private static final CrossedThreatAudioGate<PlayerEntity> HEARD_BY = new CrossedThreatAudioGate<>(600);

	private final Crossed mob;
	private int pointed = -POINT_AGAIN;
	private UUID seen;
	private int seenAt;
	private int held = -1000;
	private int laughAt = -1;
	private boolean caught;
	private int laughing = -1000;

	BodyLanguage(Crossed mob) { this.mob = mob; }

	public static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
			if (source.getAttacker() instanceof Crossed killer) { killer.getBodyLanguage().killed(victim); }
		});
	}

	void show(CrossedSignal signal, Vec3d at) {
		Vec3d way = at.subtract(this.mob.getEyePos());
		float yaw = (float) (MathHelper.atan2(way.z, way.x) * MathHelper.DEGREES_PER_RADIAN) - 90.0F;
		float pitch = (float) (-MathHelper.atan2(way.y, way.horizontalLength()) * MathHelper.DEGREES_PER_RADIAN);
		this.mob.showSignal(signal, yaw, pitch);
	}

	void end(CrossedSignal signal) {
		if (CrossedSignal.of(this.mob.getSignal()) == signal) { this.mob.showSignal(CrossedSignal.NONE, 0.0F, 0.0F); }
	}

	/** Every tick with their own target in plain sight. Only the first moment of it is news. */
	void sees(PlayerEntity player) {
		boolean fresh = !player.getUuid().equals(this.seen) || this.mob.age - this.seenAt > POINT_AGAIN;
		this.seen = player.getUuid();
		this.seenAt = this.mob.age;
		if (fresh) {
			spotted(player);
			this.mob.getOutcry().spotted(player);
		}
	}

	/** Shows them to those nearby who are not after them yet. */
	private void spotted(PlayerEntity player) {
		if (this.mob.isSneaking() || this.mob.age - this.pointed < POINT_AGAIN || this.mob.squaredDistanceTo(player) < POINT_FROM) { return; }
		boolean news = false;
		for (Crossed mate : this.mob.getWorld().getEntitiesByClass(Crossed.class, this.mob.getBoundingBox().expand(MATES), mate -> mate != this.mob && mate.isAlive())) {
			if (mate.age - mate.getBodyLanguage().pointed < POINT_AGAIN) { return; }
			news |= mate.getTarget() != player;
		}
		if (news) { point(player); }
	}

	void point(LivingEntity at) {
		this.pointed = this.mob.age;
		show(CrossedSignal.POINT, at.getEyePos());
	}

	/** For a leader, with every order: whether the crew waits for its flankers. */
	void order(boolean hold, LivingEntity target) {
		boolean holding = this.mob.age - this.held <= ORDER_KEPT;
		if (hold && this.mob.squaredDistanceTo(target) <= SIGN_WITHIN) {
			if (!holding) { show(CrossedSignal.HOLD, target.getEyePos()); }
			this.held = this.mob.age;
		} else if (holding) {
			this.held = -1000;
			show(CrossedSignal.ADVANCE, target.getEyePos());
		}
	}

	void killed(LivingEntity victim) {
		if ((victim instanceof PlayerEntity || Crossed.isPriorityCivilian(victim)) && this.mob.getRandom().nextBoolean()) {
			this.laughAt = this.mob.age + this.mob.getRandom().nextBetween(12, 30);
		}
	}

	boolean isLaughing() { return this.mob.age - this.laughing < FIT_TICKS; }

	/** Every tick on the server. */
	void tick() {
		int go = this.mob.age - this.laughing;
		if (go < FIT_TICKS) {
			if (!free()) {
				this.laughing = -1000;
				end(CrossedSignal.LAUGH);
			} else if (go == 9 || go == 34) { // As it breaks out, and doubled over.
				float voice = 0.72F + Math.floorMod(this.mob.getUuid().hashCode(), 24) / 100.0F;
				this.mob.playSound(SoundEvents.ENTITY_WITCH_CELEBRATE, this.caught ? 0.5F : 0.8F, go == 9 ? voice : voice - 0.1F);
			}
			return;
		}
		if (this.laughAt >= 0) {
			if (this.mob.age < this.laughAt) { return; }
			this.laughAt = -1;
			if (free() && somebodyNear() != null) { laugh(); }
			this.caught = this.caught && isLaughing();
			return;
		}
		if (Math.floorMod(this.mob.age + this.mob.getId(), CHECK) != 0 || go < LAUGH_AGAIN || !(this.mob.getWorld() instanceof ServerWorld world)
				|| this.mob.getRandom().nextInt(this.mob.hasActiveLastKnownTargetSearch() ? SEARCH_ODDS : IDLE_ODDS) != 0 || !free()) { return; }
		PlayerEntity near = somebodyNear();
		if (near != null && HEARD_BY.admit(near, world.getServer().getOverworld().getTime())) { laugh(); }
	}

	private PlayerEntity somebodyNear() { return this.mob.getWorld().getClosestPlayer(this.mob, HEARD); }

	/** Nothing better to do and nobody to hide from. At home they have a camp to laugh in. */
	private boolean free() {
		LivingEntity target = this.mob.getTarget();
		return this.mob.isAlive() && (target == null || !target.isAlive()) && this.mob.hurtTime == 0 && !this.mob.isSneaking() && !this.mob.isMarching()
				&& !this.mob.isWithdrawing() && this.mob.getCampActivity() == CampActivity.NONE && !this.mob.getCampRole().resident()
				&& !this.mob.getWindowPeek().busy() && this.mob.isOnGround() && !this.mob.isTouchingWater() && !this.mob.isOnFire() && !this.mob.hasVehicle();
	}

	/** Some of those next to them cannot help it either, but it goes no further than that. */
	void laugh() {
		this.laughing = this.mob.age;
		show(CrossedSignal.LAUGH, this.mob.getEyePos().add(this.mob.getRotationVector()));
		if (this.caught) { return; }
		int left = 3;
		for (Crossed mate : this.mob.getWorld().getEntitiesByClass(Crossed.class, this.mob.getBoundingBox().expand(CATCHING), mate -> mate != this.mob)) {
			BodyLanguage other = mate.getBodyLanguage();
			if (left > 0 && other.laughAt < 0 && !other.isLaughing() && this.mob.getRandom().nextFloat() < 0.45F) {
				left--;
				other.laughAt = mate.age + this.mob.getRandom().nextBetween(14, 50);
				other.caught = true;
			}
		}
	}
}
