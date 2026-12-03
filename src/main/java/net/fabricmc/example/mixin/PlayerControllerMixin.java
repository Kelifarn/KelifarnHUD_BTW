package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;


@Mixin(PlayerControllerMP.class)
public class PlayerControllerMixin {

    private Block kelifarnhud$pendingBrokenBlock;

    @Inject(method = "onPlayerDestroyBlock", at = @At("HEAD"))
    private void kelifarnhud$captureBrokenBlock(int x, int y, int z, int side, CallbackInfoReturnable<Boolean> cir) {
        // Capture the block before this method converts it or sets it to air.
        this.kelifarnhud$pendingBrokenBlock = null;
        World world = Minecraft.getMinecraft().theWorld;
        if (world == null) return;
        int id = world.getBlockId(x, y, z);
        if (id > 0 && id < Block.blocksList.length) {
            this.kelifarnhud$pendingBrokenBlock = Block.blocksList[id];
        }
    }

    @Inject(method = "onPlayerDestroyBlock", at = @At("RETURN"))
    private void kelifarnhud$awardMiningXP(int x, int y, int z, int side, CallbackInfoReturnable<Boolean> cir) {
        Block block = this.kelifarnhud$pendingBrokenBlock;
        this.kelifarnhud$pendingBrokenBlock = null;
        // Only award XP if the block was actually destroyed (early returns give false).
        if (Boolean.TRUE.equals(cir.getReturnValue()) && block != null) {
            Holder.onBlockBroken(block);
        }
    }
}
