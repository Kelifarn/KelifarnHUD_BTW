package net.fabricmc.example.mixin;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.example.AutoFishController;
import net.minecraft.src.GameSettings;
import net.minecraft.src.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;

/** Registers the Auto Fish key in the options (Controls screen, options.txt) before the options are loaded. */
@Mixin(GameSettings.class)
@Environment(EnvType.CLIENT)
public class GameSettingsMixin {
	@Shadow
	public KeyBinding[] keyBindings;

	@Inject(method = "loadOptions", at = @At("HEAD"))
	private void kelifarn$addAutoFishKey(CallbackInfo ci) {
		KeyBinding key = AutoFishController.TOGGLE_KEY;
		for (KeyBinding b : keyBindings) {
			if (b == key) {
				return;
			}
		}
		keyBindings = Arrays.copyOf(keyBindings, keyBindings.length + 1);
		keyBindings[keyBindings.length - 1] = key;
	}
}
