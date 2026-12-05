package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.Block;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ore Bonus Loot, applied only after Block.harvestBlock() has already produced the
 * normal (BTW) drops. Hooking Block.harvestBlock itself is safer than injecting into
 * ItemInWorldManager.survivalTryHarvestBlock: that method also runs BTW's convertBlock
 * path (e.g. hoeing grass for hemp seeds), and we must not touch its control flow.
 * Subclasses that override harvestBlock (tall grass, etc.) are unaffected by this mixin.
 */
@Mixin(Block.class)
public class BlockHarvestLootMixin {

    @Inject(method = "harvestBlock(Lnet/minecraft/src/World;Lnet/minecraft/src/EntityPlayer;IIII)V", at = @At("RETURN"))
    private void kelifarnhud$oreBonusAfterHarvest(World world, EntityPlayer player, int x, int y, int z, int meta, CallbackInfo ci) {
        if (world == null || world.isRemote) return;
        Block self = (Block) (Object) this;
        if (Holder.isOreBlock(self)) {
            Holder.tryDropOreBonus(world, x, y, z, self, meta);
        }
    }
}
