package net.fabricmc.example.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.example.AutoFishController;
import net.fabricmc.example.GuiAbilitiesTree;
import net.fabricmc.example.GuiBookmarkEditor;
import net.fabricmc.example.GuiFullMap;
import net.fabricmc.example.Holder;
import net.minecraft.src.EntityClientPlayerMP;
import net.minecraft.src.Minecraft;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client player tick: hotkeys (map / bookmark / abilities), survival XP tracking and the auto-fish tick.
 * The auto-fish logic itself lives in {@link AutoFishController}.
 */
@Mixin(EntityClientPlayerMP.class)
@Environment(EnvType.CLIENT)
public class AutoFishClient {
	private static boolean mapKeyPressed = false;
	private static boolean bookmarkKeyPressed = false;
	private static boolean abilitiesKeyPressed = false;

	@Inject(method = "onUpdate", at = @At("HEAD"))
	private void autoFishTick(CallbackInfo ci) {
		Minecraft mc = Minecraft.getMinecraft();
		EntityClientPlayerMP player = (EntityClientPlayerMP) (Object) this;
		if (mc.thePlayer != player) {
			return;
		}

		if (mc.currentScreen == null) {
			// Toggle auto-fish (rebindable "Auto Fish" key, default G)
			AutoFishController.pollToggleKey();

			// Open map on M press (edge detection)
			if (Keyboard.isKeyDown(Keyboard.KEY_M) && !mapKeyPressed) {
				mc.displayGuiScreen(new GuiFullMap());
			}
			mapKeyPressed = Keyboard.isKeyDown(Keyboard.KEY_M);

			// Open bookmark editor on B press (edge detection)
			if (Keyboard.isKeyDown(Keyboard.KEY_B) && !bookmarkKeyPressed) {
				int posX = (int) Math.floor(player.posX);
				int posZ = (int) Math.floor(player.posZ);
				mc.displayGuiScreen(new GuiBookmarkEditor(null, posX, posZ));
			}
			bookmarkKeyPressed = Keyboard.isKeyDown(Keyboard.KEY_B);

			// Open abilities tree on K press (edge detection)
			if (Keyboard.isKeyDown(Keyboard.KEY_K) && !abilitiesKeyPressed) {
				mc.displayGuiScreen(new GuiAbilitiesTree());
			}
			abilitiesKeyPressed = Keyboard.isKeyDown(Keyboard.KEY_K);

			// Track healing
			int currentHealth = (int) player.getHealth();
			if (Holder.lastHealth != -1 && currentHealth > Holder.lastHealth) {
				int diff = currentHealth - Holder.lastHealth;
				Holder.addSurvivalXP(diff * 15);
			}
			Holder.lastHealth = currentHealth;

			// Track eating (hunger restore)
			int currentFood = player.getFoodStats().getFoodLevel();
			if (Holder.lastFood != -1 && currentFood > Holder.lastFood) {
				int diff = currentFood - Holder.lastFood;
				Holder.addSurvivalXP(diff * 10);
			}
			Holder.lastFood = currentFood;
		}

		// Auto-fish keeps ticking with a GUI open (delays, pending reel); it only acts when safe.
		AutoFishController.tick(mc, player);
	}
}