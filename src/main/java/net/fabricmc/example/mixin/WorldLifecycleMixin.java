package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.IntegratedServer;
import net.minecraft.src.Minecraft;
import net.minecraft.src.WorldClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;

@Mixin(Minecraft.class)
public abstract class WorldLifecycleMixin {

    @Shadow
    public File mcDataDir;

    @Shadow
    public net.minecraft.src.ServerData currentServerData;

    @Inject(method = "loadWorld(Lnet/minecraft/src/WorldClient;Ljava/lang/String;)V", at = @At("HEAD"))
    private void onWorldLoad(WorldClient world, String message, CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        net.fabricmc.example.AutoFishController.onWorldChange();
        if (world == null) {
            // Leaving the world / going to menu: save what is loaded and forget it,
            // so the next world always loads its own data (or starts clean).
            if (Holder.currentWorldDir != null) {
                Holder.save(Holder.currentWorldDir);
            }
            Holder.load(null);
        } else {
            File saveDir = getSaveDirectory(mc);
            // Same world again (e.g. dimension change): keep the in-memory data.
            if (saveDir != null && saveDir.equals(Holder.currentWorldDir)) {
                return;
            }
            if (Holder.currentWorldDir != null) {
                Holder.save(Holder.currentWorldDir);
            }
            Holder.load(saveDir);
        }
    }

    @Inject(method = "shutdown", at = @At("HEAD"))
    private void onShutdown(CallbackInfo ci) {
        if (Holder.currentWorldDir != null) {
            Holder.save(Holder.currentWorldDir);
        }
    }

    /**
     * Per-world data folder. NOTE: WorldClient.getSaveHandler().getWorldDirectoryName() always returns
     * "none" on the client (SaveHandlerMP), which made every world share saves/none/. For singleplayer
     * we take the real folder name from the integrated server instead.
     */
    private File getSaveDirectory(Minecraft mc) {
        IntegratedServer server = mc.getIntegratedServer();
        if (server != null) {
            String folderName = server.getFolderName();
            if (folderName != null && !folderName.isEmpty()) {
                return new File(new File(mcDataDir, "saves"), folderName);
            }
        } else if (currentServerData != null) {
            String serverName = currentServerData.serverIP.replace(":", "_");
            File multiDir = new File(mcDataDir, "saves_multiplayer");
            if (!multiDir.exists())
                multiDir.mkdirs();
            return new File(multiDir, serverName);
        }
        return null;
    }
}