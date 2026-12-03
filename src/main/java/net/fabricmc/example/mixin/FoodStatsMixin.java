package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.FoodStats;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import net.minecraft.src.NBTTagCompound;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FoodStats.class)
public class FoodStatsMixin {

    @Shadow
    private int foodLevel;

    @Shadow
    private float foodSaturationLevel;

    @Shadow
    private int foodTimer;

    /**
     * Regen Speed: Speeds up the natural health regeneration timer.
     * Vanilla ticks 80 before healing; we advance extra ticks per upgrade level.
     */
    @Inject(method = "onUpdate", at = @At("HEAD"))
    private void onFoodUpdate(EntityPlayer player, CallbackInfo ci) {
        // Regen Speed boost: if the food timer is counting and player needs healing,
        // advance the timer by extra ticks (15% faster per level)
        if (Holder.upgradeRegenSpeed > 0 && player.getHealth() > 0 && player.getHealth() < player.getMaxHealth()
                && this.foodLevel >= 18) {
            // Add extra ticks to speed up regen
            // At level 1: ~0.15 extra ticks/tick → heals in ~70 ticks instead of 80
            // At level 5: ~0.75 extra ticks/tick → heals in ~46 ticks instead of 80
            this.foodTimer += (int)(Holder.upgradeRegenSpeed * 0.15f);
        }
    }

    /** Max Hunger: raises the food cap (BTW value 60) in needFood() and addStats(int,float). */
    @ModifyConstant(method = {"needFood()Z", "addStats(IF)V"}, constant = @Constant(intValue = 60))
    private int kelifarnhud$maxFood(int original) {
        return Holder.getMaxFood();
    }

    /** readNBT clamps food to 60 - restore a saved value above 60 (up to the absolute possible cap). */
    @Inject(method = "readNBT", at = @At("RETURN"))
    private void kelifarnhud$afterReadNBT(NBTTagCompound nbt, CallbackInfo ci) {
        if (nbt.hasKey("foodLevel") && nbt.hasKey("fcFoodLevelAdjusted")) {
            int saved = nbt.getInteger("foodLevel");
            int hardMax = Holder.BASE_MAX_FOOD + Holder.MAX_FOOD_CAPACITY * Holder.FOOD_PER_LEVEL;
            if (saved > Holder.BASE_MAX_FOOD && saved <= hardMax) {
                this.foodLevel = saved;
            }
        }
    }

    /** If skills were reset the food level may exceed the (new) cap: trim it. */
    @Inject(method = "onUpdate", at = @At("HEAD"))
    private void kelifarnhud$trimFood(EntityPlayer player, CallbackInfo ci) {
        if (Holder.currentWorldDir != null && this.foodLevel > Holder.getMaxFood()) {
            this.foodLevel = Holder.getMaxFood();
        }
    }

    private boolean applyingFoodBonus = false;

    /**
     * Food Efficiency: Increases food & saturation gained when eating by 10% per level (up to 100% at lvl 10).
     */
    @Inject(method = "addStats(IF)V", at = @At("HEAD"), cancellable = true)
    private void onAddStats(int foodAmount, float saturation, CallbackInfo ci) {
        if (!applyingFoodBonus && Holder.upgradeFoodEfficiency > 0 && foodAmount > 0) {
            float multiplier = 1.0f + Holder.upgradeFoodEfficiency * 0.10f;
            int boostedFood = Holder.getBoostedFoodAmount(foodAmount);
            float boostedSaturation = saturation * multiplier;
            applyingFoodBonus = true;
            try {
                ((FoodStats) (Object) this).addStats(boostedFood, boostedSaturation);
            } finally {
                applyingFoodBonus = false;
            }
            ci.cancel();
        }
    }
}
