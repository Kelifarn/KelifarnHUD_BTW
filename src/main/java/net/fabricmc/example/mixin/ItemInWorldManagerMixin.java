package net.fabricmc.example.mixin;

/**
 * UNUSED: ore bonus was moved to BlockHarvestLootMixin so ItemInWorldManager.survivalTryHarvestBlock
 * (including BTW convertBlock, e.g. hemp seeds from hoed grass) is no longer injected into.
 * This class is kept for reference and is not listed in modid.mixins.json.
 */

import net.fabricmc.example.Holder;
import net.minecraft.src.Block;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Server-side Ore Bonus Loot. PlayerControllerMP only sees the client world, so items
 * spawned there are visual-only and cannot be picked up on the integrated server.
 */
@Mixin(ItemInWorldManager.class)
public class ItemInWorldManagerMixin {

    @Shadow
    public World theWorld;

    private int kelifarnhud$pendingOreId;
    private int kelifarnhud$pendingOreMeta;

    @Inject(method = "survivalTryHarvestBlock(IIII)Z", at = @At("HEAD"))
    private void kelifarnhud$captureOre(int x, int y, int z, int side, CallbackInfoReturnable<Boolean> cir) {
        this.kelifarnhud$pendingOreId = 0;
        this.kelifarnhud$pendingOreMeta = 0;
        if (Holder.upgradeOreBonusLoot <= 0 || this.theWorld == null) return;
        int id = this.theWorld.getBlockId(x, y, z);
        Block block = (id > 0 && id < Block.blocksList.length) ? Block.blocksList[id] : null;
        if (block != null && Holder.isOreBlock(block)) {
            this.kelifarnhud$pendingOreId = id;
            this.kelifarnhud$pendingOreMeta = this.theWorld.getBlockMetadata(x, y, z);
        }
    }

    @Inject(method = "survivalTryHarvestBlock(IIII)Z",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/src/Block;harvestBlock(Lnet/minecraft/src/World;Lnet/minecraft/src/EntityPlayer;IIII)V",
                    shift = At.Shift.AFTER))
    private void kelifarnhud$dropOreBonus(int x, int y, int z, int side, CallbackInfoReturnable<Boolean> cir) {
        if (this.kelifarnhud$pendingOreId <= 0) return;
        Block block = Block.blocksList[this.kelifarnhud$pendingOreId];
        int meta = this.kelifarnhud$pendingOreMeta;
        this.kelifarnhud$pendingOreId = 0;
        Holder.tryDropOreBonus(this.theWorld, x, y, z, block, meta);
    }
}