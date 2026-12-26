package com.branrod.crossednomad.gametest.mixin;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.gametest.EquippedStairLedgerAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Crossed.class)
public abstract class EquippedStairLedgerMixin implements EquippedStairLedgerAccess {
    @Unique private int crossedNomad$equippedCommits;
    @Unique private int crossedNomad$equippedRecoveries;
    @Unique private int crossedNomad$equippedBeforeRecovery;

    @Override public int crossedNomad$equippedCommitted() { return crossedNomad$equippedCommits; }
    @Override public int crossedNomad$equippedRecovered() { return crossedNomad$equippedRecoveries; }

    @Inject(method = "commitConstructionMaterial", at = @At("RETURN"))
    private void crossedNomad$observeEquippedCommit(CallbackInfo ci) {
        Crossed actor = (Crossed)(Object)this;
        if (actor.getCommandTags().contains("crossed_nomad.equipped_stair_accounting")) {
            crossedNomad$equippedCommits++;
        }
    }

    @Inject(method = "tickBuildBlockRecovery", at = @At("HEAD"))
    private void crossedNomad$observeRecoveryBefore(CallbackInfo ci) {
        Crossed actor = (Crossed)(Object)this;
        if (actor.getCommandTags().contains("crossed_nomad.equipped_stair_accounting")) {
            crossedNomad$equippedBeforeRecovery = actor.getBuildBlocksAvailable();
        }
    }

    @Inject(method = "tickBuildBlockRecovery", at = @At("RETURN"))
    private void crossedNomad$observeRecoveryAfter(CallbackInfo ci) {
        Crossed actor = (Crossed)(Object)this;
        if (actor.getCommandTags().contains("crossed_nomad.equipped_stair_accounting")) {
            crossedNomad$equippedRecoveries += Math.max(0, actor.getBuildBlocksAvailable() - crossedNomad$equippedBeforeRecovery);
        }
    }
}
