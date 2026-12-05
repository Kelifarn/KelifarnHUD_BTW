package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.Block;
import net.minecraft.src.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityPlayer.class)
public class EntityPlayerMixin {
    @Inject(method = "getCurrentPlayerStrVsBlock", at = @At("RETURN"), cancellable = true)
    private void onGetStrVsBlock(Block block, int i, int j, int k, CallbackInfoReturnable<Float> cir) {
        float base = cir.getReturnValue();
        if (Holder.upgradeMiningSpeed > 0) {
            cir.setReturnValue(base * (1.0f + Holder.upgradeMiningSpeed * 0.1f));
        }
    }

    /**
     * Adds bonus damage onto the same attackEntityFrom call as the weapon hit.
     * A second attackEntityFrom at HEAD was swallowed by hurt-resistant frames:
     * total damage became max(bonus, weapon) instead of weapon + bonus.
     */
    @ModifyArg(method = "attackTargetEntityWithCurrentItem",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/src/Entity;attackEntityFrom(Lnet/minecraft/src/DamageSource;F)Z"),
            index = 1)
    private float kelifarnhud$addBonusAttackDamage(float damage) {
        if (Holder.upgradeAttackDamage > 0 && damage > 0.0f) {
            return damage + (float) Holder.upgradeAttackDamage;
        }
        return damage;
    }
}
