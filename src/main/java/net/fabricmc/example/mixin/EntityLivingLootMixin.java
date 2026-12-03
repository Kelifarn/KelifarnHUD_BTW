package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.DamageSource;
import net.minecraft.src.EnchantmentHelper;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityLivingBase;
import net.minecraft.src.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Extra common mob loot for the Fighting branch. Runs on the server inside
 * entityLivingOnDeath, after the mob's own dropFewItems() call, and invokes
 * that same method once more on a successful roll so each mob's drop table is used.
 * Equipment, rare drops, heads and BTW scrolls are left alone.
 */
@Mixin(EntityLivingBase.class)
public abstract class EntityLivingLootMixin {

    @Invoker("dropFewItems")
    protected abstract void kelifarnhud$invokeDropFewItems(boolean recentlyHit, int looting);

    @Invoker("getAmbientLootingModifier")
    protected abstract int kelifarnhud$getAmbientLootingModifier();

    @Inject(method = "entityLivingOnDeath(Lnet/minecraft/src/DamageSource;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/src/EntityLivingBase;dropFewItems(ZI)V",
                    shift = At.Shift.AFTER))
    private void kelifarnhud$extraMobLoot(DamageSource source, CallbackInfo ci) {
        EntityLivingBase self = (EntityLivingBase) (Object) this;
        if (self instanceof EntityPlayer) return;
        if (self.worldObj == null || self.worldObj.isRemote) return;
        if (Holder.upgradeMobLoot <= 0) return;
        if (source == null || !(source.getEntity() instanceof EntityPlayer)) return;
        if (self.worldObj.rand.nextFloat() >= Holder.getMobLootChance()) return;

        int looting = this.kelifarnhud$getAmbientLootingModifier();
        Entity killer = source.getEntity();
        if (killer instanceof EntityLivingBase) {
            int playerLooting = EnchantmentHelper.getLootingModifier((EntityLivingBase) killer);
            if (playerLooting > looting) {
                looting = playerLooting;
            }
        }
        // BTW always passes true here (unless the death was inWall, which never reaches this inject).
        this.kelifarnhud$invokeDropFewItems(true, looting);
    }
}