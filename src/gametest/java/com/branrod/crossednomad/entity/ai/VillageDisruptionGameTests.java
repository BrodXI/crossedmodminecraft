package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

public final class VillageDisruptionGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "village_disruption_unbreakable_light")
	public void chargedUnbreakableLightCannotUseWeakVillageBypass(TestContext context) {
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}

		BlockPos relative = new BlockPos(4, 2, 4);
		context.setBlockState(relative,
				Blocks.RESPAWN_ANCHOR.getDefaultState().with(RespawnAnchorBlock.CHARGES, 4));
		var mob = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 2, 4));
		mob.setAiDisabled(true);
		BlockPos absolute = context.getAbsolutePos(relative);
		var state = context.getWorld().getBlockState(absolute);

		context.assertTrue(CrossedVillageDisruptionService.isWeakVillageTarget(state),
				"charged respawn anchor must exercise the generic luminance village-light path");
		context.assertEquals(
				CrossedVillageDisruptionService.getVillageBreakTier(mob, context.getWorld(), absolute, state),
				BreakTier.NONE,
				"hardness-50 charged light must remain unbreakable instead of being downgraded to WEAK");
		mob.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "village_disruption_actor_tier_cap")
	public void luminousStrongVillageTargetCannotBypassActorTierCap(TestContext context) {
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}

		BlockPos relative = new BlockPos(4, 2, 4);
		context.setBlockState(relative, Blocks.BLAST_FURNACE.getDefaultState().with(Properties.LIT, true));
		var mob = context.spawnEntity(ModEntities.HUNTER_CROSSED, new BlockPos(3, 2, 4));
		mob.setAiDisabled(true);
		BlockPos absolute = context.getAbsolutePos(relative);
		var state = context.getWorld().getBlockState(absolute);

		context.assertTrue(CrossedVillageDisruptionService.isWeakVillageTarget(state),
				"lit blast furnace must exercise the generic luminance village-light path");
		context.assertEquals(BreakTier.STRONG,
				com.branrod.crossednomad.util.CrossedBlockBreakHelper.classify(context.getWorld(), absolute, state),
				"fixture must use a STRONG luminous target");
		context.assertEquals(BreakTier.NONE,
				CrossedVillageDisruptionService.getVillageBreakTier(mob, context.getWorld(), absolute, state),
				"a MEDIUM-cap Hunter must not downgrade a STRONG luminous target to WEAK");
		mob.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "v2_village_disruption_completion_cooldown", tickLimit = 360)
	public void successfulV2DisruptionWaitsNinetyTicksBeforeAcquiringSecondTarget(TestContext context) {
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}

		BlockPos first = new BlockPos(3, 2, 3);
		BlockPos second = new BlockPos(2, 2, 5);
		context.setBlockState(first, Blocks.TORCH);
		context.setBlockState(second, Blocks.TORCH);
		NamedCrewCrossedEntity mob = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 3));
		mob.setOnGround(true);
		GameTestEntityAccess.clearTargetGoals(mob);
		mob.setHuntingPartyInvestigationTarget(mob.getBlockPos(), 1200L);
		mob.markHuntingPartyInvestigationReached();
		CrossedTraversalGoal traversal = mob.getTraversalGoal();
		double disruptionStandX = mob.getX();
		double disruptionStandY = mob.getY();
		double disruptionStandZ = mob.getZ();
		long[] firstCompletionTick = {-1L};
		boolean[] sawSecondAfterCooldown = {false};

		context.runAtEveryTick(() -> {
			long tick = context.getTick();
			if (firstCompletionTick[0] < 0L && context.getBlockState(first).isAir()) {
				firstCompletionTick[0] = tick;
			}
			if (firstCompletionTick[0] >= 0L) {
				// Legacy and V2 both release MOVE during the post-success cooldown, so ordinary
				// wandering is allowed. Keep this cadence fixture at the same local disruption
				// stand so the second target remains eligible while the provider stays live.
				mob.getNavigation().stop();
				mob.setVelocity(0.0D, 0.0D, 0.0D);
				mob.setPosition(disruptionStandX, disruptionStandY, disruptionStandZ);
			}

			TraversalObjective objective = traversal.getObjective();
			boolean secondAcquired = objective != null
					&& objective.kind() == TraversalObjective.Kind.VILLAGE_DISRUPTION
					&& context.getAbsolutePos(second).equals(objective.advisoryActionPos());
			if (firstCompletionTick[0] >= 0L && tick < firstCompletionTick[0] + 90L && secondAcquired) {
				mob.discard();
				context.throwGameTestException("V2 acquired a second village-disruption target before completion+90 ticks");
				return;
			}
				if (firstCompletionTick[0] >= 0L && tick >= firstCompletionTick[0] + 90L && secondAcquired) {
					sawSecondAfterCooldown[0] = true;
					mob.discard();
					context.complete();
				} else if (tick == 340L) {
					long completed = firstCompletionTick[0];
					mob.discard();
					context.throwGameTestException("second disruption was not reacquired after the legacy completion cooldown; firstCompletion="
							+ completed + " sawSecond=" + sawSecondAfterCooldown[0]);
				}
		});
	}
}
