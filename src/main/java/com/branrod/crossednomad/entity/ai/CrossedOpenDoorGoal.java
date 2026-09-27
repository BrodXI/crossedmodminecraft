package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.goal.DoorInteractGoal;

public class CrossedOpenDoorGoal extends DoorInteractGoal {
	private final AbstractCrossedEntity crossed;
	private int ticksLeft;

	public CrossedOpenDoorGoal(AbstractCrossedEntity mob) {
		super(mob);
		this.crossed = mob;
	}

	@Override
	public boolean canStart() {
		if (!super.canStart() || this.isDoorOpen()) {
			return false;
		}

		BlockState state = this.crossed.getWorld().getBlockState(this.doorPos);
		return CrossedWorldModificationPolicy.canOpen(this.crossed.getWorld(), this.doorPos, state, this.crossed)
				&& CrossedBlockBreakHelper.canCrossedOpen(state, this.crossed.getArchetype(), this.crossed.isHuntLeader());
	}

	@Override
	public boolean shouldContinue() {
		return this.ticksLeft > 0 && super.shouldContinue();
	}

	@Override
	public void start() {
		BlockState state = this.crossed.getWorld().getBlockState(this.doorPos);

		if (!CrossedWorldModificationPolicy.canOpen(this.crossed.getWorld(), this.doorPos, state, this.crossed)
				|| !CrossedBlockBreakHelper.canCrossedOpen(state, this.crossed.getArchetype(), this.crossed.isHuntLeader())) {
			this.ticksLeft = 0;
			return;
		}

		super.start();
		this.ticksLeft = 20;
		this.setDoorOpen(true);
	}

	@Override
	public void tick() {
		this.ticksLeft--;
		super.tick();
	}

	@Override
	public void stop() {
		this.ticksLeft = 0;
	}
}
