package com.branrod.crossednomad.gametest.mixin;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opt-in passive runtime travel receipt, test source only. */
@Mixin(LivingEntity.class)
public abstract class FinalElbowTravelAuditMixin {
    @Inject(method="travel(Lnet/minecraft/util/math/Vec3d;)V",at=@At("HEAD"))
    private void crossedNomad$elbowTravelHead(Vec3d input, CallbackInfo ci) {
        crossedNomad$elbowTravel("HEAD",input);
    }
    @Inject(method="travel(Lnet/minecraft/util/math/Vec3d;)V",at=@At("RETURN"))
    private void crossedNomad$elbowTravelReturn(Vec3d input, CallbackInfo ci) {
        crossedNomad$elbowTravel("RETURN",input);
    }
    @org.spongepowered.asm.mixin.Unique
    private void crossedNomad$elbowTravel(String phase,Vec3d input) {
        if(!((Object)this instanceof NamedCrewCrossedEntity mob)
                || !mob.getCommandTags().contains("crossed_nomad.final_elbow_audit"))return;
        BlockPos floor=BlockPos.ofFloored(mob.getX(),mob.getY()-.5000001D,mob.getZ());
        var block=mob.getWorld().getBlockState(floor).getBlock();
        CrossedNomad.LOGGER.info("ELBOW_TRAVEL phase={} world={} actor={} input={} pos={} velocity={} ground={} horizontalCollision={} verticalCollision={} attr={} speed={} slipperiness={} multiplier={} sprint={} fluid={} vehicle={} effects={} yaw={}",
                phase,mob.getWorld().getTime(),mob.getUuid(),input,mob.getPos(),mob.getVelocity(),
                mob.isOnGround(),mob.horizontalCollision,mob.verticalCollision,
                mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED),mob.getMovementSpeed(),
                block.getSlipperiness(),block.getVelocityMultiplier(),mob.isSprinting(),mob.isInFluid(),
                mob.hasVehicle(),mob.getStatusEffects(),mob.getYaw());
    }
}
