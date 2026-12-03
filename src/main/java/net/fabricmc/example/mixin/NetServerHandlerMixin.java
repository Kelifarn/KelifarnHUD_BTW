package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.NetServerHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(NetServerHandler.class)
public class NetServerHandlerMixin {

    @ModifyConstant(method = "handleUseEntity", constant = @Constant(doubleValue = 36.0D))
    private double modifyMaxUseEntityDistanceSq(double original) {
        if (Holder.upgradeAttackReach > 0) {
            double maxReach = 6.0D + Holder.upgradeAttackReach * 0.5D;
            return maxReach * maxReach;
        }
        return original;
    }
}
