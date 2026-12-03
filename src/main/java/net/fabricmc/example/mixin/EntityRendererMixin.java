package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(EntityRenderer.class)
public class EntityRendererMixin {

    @Shadow
    private Minecraft mc;

    @Shadow
    private Entity pointedEntity;

    /**
     * Extends entity attack/interaction reach without extending block reach.
     */
    @Inject(method = "getMouseOver", at = @At("RETURN"))
    private void onGetMouseOver(float partialTicks, CallbackInfo ci) {
        if (Holder.upgradeAttackReach <= 0 || mc.renderViewEntity == null || mc.theWorld == null) {
            return;
        }

        double baseReach = mc.playerController.extendedReach() ? 6.0D : 3.0D;
        double entityReach = baseReach + Holder.upgradeAttackReach * 0.5D;

        Vec3 eyePos = mc.renderViewEntity.getPosition(partialTicks);
        Vec3 look = mc.renderViewEntity.getLook(partialTicks);
        Vec3 rayEnd = eyePos.addVector(look.xCoord * entityReach, look.yCoord * entityReach, look.zCoord * entityReach);

        MovingObjectPosition blockTrace = mc.renderViewEntity.mouseOverCustomRayTrace(entityReach, partialTicks);
        double maxDist = entityReach;
        if (blockTrace != null) {
            maxDist = blockTrace.hitVec.distanceTo(eyePos);
        }

        AxisAlignedBB searchBox = mc.renderViewEntity.boundingBox
                .addCoord(look.xCoord * entityReach, look.yCoord * entityReach, look.zCoord * entityReach)
                .expand(1.0D, 1.0D, 1.0D);

        @SuppressWarnings("unchecked")
        List<Entity> entities = mc.theWorld.getEntitiesWithinAABBExcludingEntity(mc.renderViewEntity, searchBox);

        Entity closestEntity = null;
        double closestDist = maxDist;

        for (Entity entity : entities) {
            if (!entity.canBeCollidedWith()) {
                continue;
            }

            float border = entity.getCollisionBorderSize();
            AxisAlignedBB box = entity.boundingBox.expand(border, border, border);
            MovingObjectPosition intercept = box.calculateIntercept(eyePos, rayEnd);

            if (box.isVecInside(eyePos)) {
                if (0.0D < closestDist || closestDist == 0.0D) {
                    closestEntity = entity;
                    closestDist = 0.0D;
                }
            } else if (intercept != null) {
                double dist = eyePos.distanceTo(intercept.hitVec);
                if (dist < closestDist || closestDist == 0.0D) {
                    if (entity == mc.renderViewEntity.ridingEntity) {
                        if (closestDist == 0.0D) {
                            closestEntity = entity;
                        }
                    } else {
                        closestEntity = entity;
                        closestDist = dist;
                    }
                }
            }
        }

        if (closestEntity != null && (closestDist < maxDist || blockTrace == null)) {
            this.pointedEntity = closestEntity;
            mc.objectMouseOver = new MovingObjectPosition(closestEntity);
            if (closestEntity instanceof EntityLivingBase) {
                mc.pointedEntityLiving = (EntityLivingBase) closestEntity;
            }
        }
    }
}
