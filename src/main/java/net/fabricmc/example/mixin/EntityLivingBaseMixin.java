package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.EntityLivingBase;
import net.minecraft.src.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityLivingBase.class)
public class EntityLivingBaseMixin {

    /**
     * Max Health Up: Increases the player's max health by 2 HP (1 heart) per upgrade level.
     * Only applies to the player, not to other entities.
     */
    @Inject(method = "getMaxHealth", at = @At("RETURN"), cancellable = true)
    private void onGetMaxHealth(CallbackInfoReturnable<Float> cir) {
        if ((Object) this instanceof EntityPlayer && Holder.upgradeMaxHealth > 0) {
            cir.setReturnValue(cir.getReturnValue() + Holder.upgradeMaxHealth * 2.0f);
        }
    }
}
