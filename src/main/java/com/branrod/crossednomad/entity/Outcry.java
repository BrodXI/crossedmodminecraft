package com.branrod.crossednomad.entity;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.population.PopulationDirector;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;

/**
 * Whoever spots a survivor yells for their own people. Those in earshot look up one after another. Who then sees the survivor
 * too goes after them. The others know only where somebody was seen when the yell came: some go and look there, and some
 * cannot be bothered.
 *
 * <p>Nobody learns where the survivor went from there, and a survivor hears the yell as well.</p>
 */
public final class Outcry {
	/** As far as a yell carries. */
	static final double EARSHOT = 32.0D;
	/** For one voice, and for the whole of them about the same survivor. */
	private static final int YELL_AGAIN = 300, TOGETHER_AGAIN = 160;
	private static final int QUICKEST = 6, SLOWEST = 28, ASLEEP = 40;

	private final Crossed mob;
	private int yelledAt = -YELL_AGAIN;
	private PlayerEntity about;
	private BlockPos place;
	private int answerAt = -1;
	private BlockPos looking;

	Outcry(Crossed mob) { this.mob = mob; }

	/** They have just caught sight of that player. */
	void spotted(PlayerEntity player) {
		if (this.mob.isSneaking() || this.mob.isWithdrawing() || this.mob.getActiveRaidId() != null || this.mob.age - this.yelledAt < YELL_AGAIN
				|| !(this.mob.getWorld() instanceof ServerWorld world)) { return; }
		var mates = world.getEntitiesByClass(Crossed.class, this.mob.getBoundingBox().expand(EARSHOT),
				mate -> mate != this.mob && mate.isAlive() && mate.squaredDistanceTo(this.mob) <= EARSHOT * EARSHOT && together(this.mob, mate));
		boolean news = false;
		for (Crossed mate : mates) {
			if (mate.age - mate.getOutcry().yelledAt < TOGETHER_AGAIN) { return; }
			news |= mate.getOutcry().free();
		}
		if (!news) { return; }
		this.yelledAt = this.mob.age;
		this.mob.playSound(SoundEvents.ENTITY_VINDICATOR_CELEBRATE, 2.0F, 0.78F + Math.floorMod(this.mob.getUuid().hashCode(), 30) / 100.0F);
		BlockPos seen = player.getBlockPos();
		for (Crossed mate : mates) { mate.getOutcry().hear(player, seen); }
	}

	/** Of one crew, party or group. */
	public static boolean together(Crossed one, Crossed other) {
		return one.getCrewId() != null && one.getCrewId().equals(other.getCrewId())
				|| one.getHuntingPartyId() != null && one.getHuntingPartyId().equals(other.getHuntingPartyId())
				|| PopulationDirector.sameCompany(one, other);
	}

	/** Has nothing on their hands that matters more. */
	private boolean free() {
		return !(this.mob.getTarget() != null && !Crossed.isAnimalTarget(this.mob.getTarget())) && !this.mob.isWithdrawing() && this.mob.getActiveRaidId() == null && !this.mob.isOnFire();
	}

	private void hear(PlayerEntity player, BlockPos seen) {
		if (!free() || this.answerAt >= 0) { return; }
		this.about = player;
		this.place = seen;
		this.answerAt = this.mob.age + this.mob.getRandom().nextBetween(QUICKEST, SLOWEST) + (this.mob.getCampActivity() == CampActivity.SLEEP ? ASLEEP : 0);
	}

	/** Every tick on the server. */
	void tick() {
		if (this.looking != null && (this.mob.getTarget() != null || !this.mob.hasActiveLastKnownTargetSearch() || !this.looking.equals(this.mob.getLastKnownTargetPos()))) { this.looking = null; }
		if (this.answerAt < 0) { return; }
		this.mob.getLookControl().lookAt(this.place.getX() + 0.5D, this.place.getY() + 1.5D, this.place.getZ() + 0.5D);
		if (this.mob.age < this.answerAt) { return; }
		PlayerEntity player = this.about;
		this.answerAt = -1;
		this.about = null;
		if (!free()) { return; }
		if (sees(player)) {
			this.mob.setTarget(player);
		} else if (!this.mob.hasActiveLastKnownTargetSearch() && this.mob.getRandom().nextFloat() < curiosity(this.mob.getArchetype())) {
			this.looking = this.place;
			this.mob.startLastKnownTargetSearch(this.place);
		}
	}

	private boolean sees(PlayerEntity player) {
		return player.getWorld() == this.mob.getWorld() && !this.mob.hasGivenUpOn(player) && this.mob.canTrackLiveTarget(player) && this.mob.canTargetPlayerDuringRaidApproach(player)
				&& (player.isSneaking() ? this.mob.wouldNotice(player) : this.mob.squaredDistanceTo(player) <= EARSHOT * EARSHOT) && this.mob.getVisibilityCache().canSee(player);
	}

	private static float curiosity(CrossedArchetype tier) {
		return switch (tier) {
			case SCATTERED -> 0.5F;
			case PACK -> 0.7F;
			default -> 0.85F;
		};
	}

	/** On their way to where somebody was seen. Nobody calls them back into line meanwhile. */
	public boolean answering() { return this.looking != null; }
}
