package com.branrod.crossednomad.gametest.mixin;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Actual Entity.move argument and post-collision state, without modifying either. */
@Mixin(Entity.class)
public abstract class FinalElbowMoveAuditMixin {
    @Inject(method="move(Lnet/minecraft/entity/MovementType;Lnet/minecraft/util/math/Vec3d;)V",at=@At("HEAD"))
    private void crossedNomad$elbowMoveHead(MovementType type,Vec3d input,CallbackInfo ci) {
        crossedNomad$elbowMove("HEAD",type,input);
    }
    @Inject(method="move(Lnet/minecraft/entity/MovementType;Lnet/minecraft/util/math/Vec3d;)V",at=@At("RETURN"))
    private void crossedNomad$elbowMoveReturn(MovementType type,Vec3d input,CallbackInfo ci) {
        crossedNomad$elbowMove("RETURN",type,input);
    }
    @org.spongepowered.asm.mixin.Unique
    private void crossedNomad$elbowMove(String phase,MovementType type,Vec3d input) {
        if(!((Object)this instanceof NamedCrewCrossedEntity mob)
                || !mob.getCommandTags().contains("crossed_nomad.final_elbow_audit"))return;
        CrossedNomad.LOGGER.info("ELBOW_MOVE phase={} world={} actor={} type={} input={} pos={} velocity={} ground={} horizontalCollision={} verticalCollision={}",
                phase,mob.getWorld().getTime(),mob.getUuid(),type,input,mob.getPos(),mob.getVelocity(),
                mob.isOnGround(),mob.horizontalCollision,mob.verticalCollision);
    }
}
