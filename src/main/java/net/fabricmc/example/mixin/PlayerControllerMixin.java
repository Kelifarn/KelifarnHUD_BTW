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
                    float chance = Holder.upgradeOreBonusLoot * 0.1f; // 5% per level
                    int guaranteed = (int) chance;
                    int bonusCount = guaranteed + (rand.nextFloat() < (chance - guaranteed) ? 1 : 0);
                    if (bonusCount > 0) {
                        // Drop the block's item again as bonus
                        int meta = mc.theWorld.getBlockMetadata(x, y, z);
                        int dropId = block.idDropped(meta, rand, 0);
                        if (dropId > 0) {
                            int dropMeta = block.damageDropped(meta);
                            EntityItem bonusItem = new EntityItem(mc.theWorld, x + 0.5, y + 0.5, z + 0.5,
                                    new ItemStack(dropId, bonusCount, dropMeta));
                            mc.theWorld.spawnEntityInWorld(bonusItem);
                        }
                    }
                }
            }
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
