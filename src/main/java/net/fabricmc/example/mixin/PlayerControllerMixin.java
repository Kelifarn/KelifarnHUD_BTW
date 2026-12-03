package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Random;

@Mixin(PlayerControllerMP.class)
public class PlayerControllerMixin {

    @Inject(method = "onPlayerDestroyBlock", at = @At("HEAD"))
    private void onDestroyBlock(int x, int y, int z, int side, CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != null) {
            Holder.onBlockBroken();

            // Ore Bonus Loot: chance to drop extra items from ore blocks
            if (Holder.upgradeOreBonusLoot > 0) {
                int blockId = mc.theWorld.getBlockId(x, y, z);
                Block block = Block.blocksList[blockId];
                if (block != null && isOreBlock(block)) {
                    Random rand = new Random();
                    float chance = Holder.upgradeOreBonusLoot * 0.05f; // 5% per level
                    if (rand.nextFloat() < chance) {
                        // Drop the block's item again as bonus
                        int meta = mc.theWorld.getBlockMetadata(x, y, z);
                        int dropId = block.idDropped(meta, rand, 0);
                        if (dropId > 0) {
                            int dropMeta = block.damageDropped(meta);
                            EntityItem bonusItem = new EntityItem(mc.theWorld, x + 0.5, y + 0.5, z + 0.5,
                                    new ItemStack(dropId, 1, dropMeta));
                            mc.theWorld.spawnEntityInWorld(bonusItem);
                        }
                    }
                }
            }
        }
    }

    @Inject(method = "getBlockReachDistance", at = @At("RETURN"), cancellable = true)
    private void onGetBlockReachDistance(CallbackInfoReturnable<Float> cir) {
        if (Holder.upgradeAttackReach > 0) {
            cir.setReturnValue(cir.getReturnValue() + Holder.upgradeAttackReach * 0.5f);
        }
    }

    private static boolean isOreBlock(Block block) {
        // Check against known ore blocks
        return block == Block.oreCoal
                || block == Block.oreIron
                || block == Block.oreGold
                || block == Block.oreDiamond
                || block == Block.oreLapis
                || block == Block.oreRedstone
                || block == Block.oreRedstoneGlowing
                || block == Block.oreEmerald;
    }
}
