package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.FoodStats;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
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

    /**
     * Max Hunger: After food is added, allow food level to exceed the vanilla cap of 20.
     * The vanilla addStats caps at 20. We re-apply extra food up to our new max.
     */
    @Inject(method = "addStats(IF)V", at = @At("RETURN"))
    private void onAddStats(int foodAmount, float saturation, CallbackInfo ci) {
        if (Holder.upgradeMaxHunger > 0) {
            int maxFood = 20 + Holder.upgradeMaxHunger * 2;
            // Vanilla capped foodLevel at 20; if we can go higher, add back what was lost
            if (this.foodLevel >= 20 && this.foodLevel < maxFood) {
                this.foodLevel = Math.min(this.foodLevel + foodAmount, maxFood);
            }
        }
    }
}
