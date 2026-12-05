package net.fabricmc.example.mixin;

import net.minecraft.src.EntityFishHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityFishHook.class)
public interface EntityFishHookAccessor {
	@Accessor("inGround")
	boolean isInGround();
}
