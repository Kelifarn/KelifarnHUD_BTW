package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.DamageSource;
import net.minecraft.src.EntityLivingBase;
import net.minecraft.src.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Awards Fighting XP when a player kills any living entity (hostile mobs and animals).
 * Hooks the single call site of onDeath() inside EntityLivingBase.attackEntityFrom, so it runs exactly
 * once per death for every mob type and never needs a cast to a specific mob class.
 */
@Mixin(EntityLivingBase.class)
public class EntityLivingMixin {

    @Inject(method = "attackEntityFrom(Lnet/minecraft/src/DamageSource;F)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/src/EntityLivingBase;onDeath(Lnet/minecraft/src/DamageSource;)V"))
    private void kelifarnhud$onKilledByPlayer(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        EntityLivingBase self = (EntityLivingBase) (Object) this;
        if (self instanceof EntityPlayer) return;
        if (source != null && source.getEntity() instanceof EntityPlayer) {
            Holder.onMobDeath(self);
        }
    }
}