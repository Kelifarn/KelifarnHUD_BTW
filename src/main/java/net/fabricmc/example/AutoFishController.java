package net.fabricmc.example;

import btw.crafting.recipe.types.customcrafting.FishingRodBaitingRecipe;
import btw.item.items.FishingRodItemBaited;
import net.fabricmc.example.mixin.EntityFishHookAccessor;
import net.minecraft.src.EntityClientPlayerMP;
import net.minecraft.src.EntityFishHook;
import net.minecraft.src.InventoryPlayer;
import net.minecraft.src.ItemFishingRod;
import net.minecraft.src.ItemStack;
import net.minecraft.src.KeyBinding;
import net.minecraft.src.Minecraft;
import org.lwjgl.input.Keyboard;

/**
 * Client-side auto fishing.
 *
 * Bite detection is the original 8cd6c74 mechanic: the client hook's motionY, after
 * {@code (int)(motionY * 100)}, is exactly 3, -3, 4 or -4. Then wait 5 ticks and reel,
 * wait 30 ticks after reeling, and 50 ticks after recasting.
 *
 * Everything runs on the client main thread, ticked from EntityClientPlayerMP.onUpdate
 * (see AutoFishClient).
 */
public class AutoFishController {
	/** Real, rebindable key (Options -> Controls). Registered into GameSettings.keyBindings by GameSettingsMixin. */
	public static final KeyBinding TOGGLE_KEY = new KeyBinding("Auto Fish", Keyboard.KEY_G);

	// Timing matches 8cd6c74 AutoFishClient exactly for bite / reel / recast.
	private static final int CAST_DELAY = 50;
	private static final int AFTER_REEL_DELAY = 30;
	private static final int BITE_REEL_DELAY = 5;
	private static final int AFTER_REBAIT_DELAY = 20;
	private static final int SWITCH_DELAY = 5;
	private static final int GROUND_STUCK_TICKS = 40;
	private static final int MAX_HOOK_TICKS = 60 * 20;
	private static final int MAX_STUCK_STRIKES = 3;

	private static EntityClientPlayerMP lastPlayer = null;
	private static EntityFishHook lastHook = null;
	private static boolean wasEnabled = false;
	private static int actionDelay = 0;
	private static boolean needToFish = false;
	private static int hookAge = 0;
	private static int groundTicks = 0;
	private static int stuckStrikes = 0;
	private static int fishSlot = -1;

	public static void setEnabled(boolean on, String reason) {
		boolean was = Holder.autoFishEnabled;
		Holder.autoFishEnabled = on;
		resetState();
		if (!on && was && reason != null) {
			chat("AutoFish OFF: " + reason);
		}
	}

	/** World unloaded / changed: forget everything and switch off silently. */
	public static void onWorldChange() {
		Holder.autoFishEnabled = false;
		resetState();
		lastPlayer = null;
	}

	/** Call once per client tick, only while no GUI is open. */
	public static void pollToggleKey() {
		boolean toggle = false;
		while (TOGGLE_KEY.isPressed()) {
			toggle = !toggle;
		}
		if (toggle) {
			setEnabled(!Holder.autoFishEnabled, null);
		}
	}

	public static void tick(Minecraft mc, EntityClientPlayerMP player) {
		if (player != lastPlayer) {
			resetState();
			lastPlayer = player;
		}
		if (player.isDead || player.getHealth() <= 0.0F) {
			resetState();
			return;
		}
		if (!Holder.autoFishEnabled) {
			if (wasEnabled) {
				resetState();
			}
			wasEnabled = false;
			return;
		}
		wasEnabled = true;
		if (mc.theWorld == null || mc.playerController == null) {
			return;
		}

		InventoryPlayer inv = player.inventory;
		ItemStack held = player.getCurrentEquippedItem();
		boolean heldIsRod = held != null && held.getItem() instanceof ItemFishingRod;
		int slot = inv.currentItem;
		EntityFishHook hook = player.fishEntity;

		if (hook != lastHook) {
			if (hook == null) {
				onHookGone();
			} else {
				hookAge = 0;
				groundTicks = 0;
				needToFish = false;
			}
			lastHook = hook;
		}

		if (hook != null) {
			hookAge++;
			if (((EntityFishHookAccessor) hook).isInGround()) {
				groundTicks++;
			} else {
				groundTicks = 0;
			}
		}

		// The player deliberately switched away from the rod: stop, don't fight them.
		if (!heldIsRod && fishSlot >= 0 && slot != fishSlot) {
			setEnabled(false, "switched away from the rod");
			return;
		}
		if (heldIsRod) {
			fishSlot = slot;
		}

		// Same as the original: while a delay is running, do nothing else (including bite detection).
		// Delays still tick with a GUI open; a pending reel fires when the delay expires, GUI or not.
		if (actionDelay > 0) {
			actionDelay--;
			if (actionDelay > 0) {
				return;
			}
		}

		if (hook != null) {
			if (!heldIsRod) {
				return; // the server removes the hook by itself
			}
			if (needToFish) {
				reel(mc, player, held);
				return;
			}
			int motionYInt = (int) (hook.motionY * 100);
			if (motionYInt == 3 || motionYInt == -3 || motionYInt == -4 || motionYInt == 4) {
				needToFish = true;
				actionDelay = BITE_REEL_DELAY;
				stuckStrikes = 0;
				return;
			}
			if (groundTicks >= GROUND_STUCK_TICKS) {
				if (++stuckStrikes >= MAX_STUCK_STRIKES) {
					setEnabled(false, "hook keeps getting stuck, aim at water");
					return;
				}
				reel(mc, player, held);
				return;
			}
			if (hookAge >= MAX_HOOK_TICKS) {
				reel(mc, player, held);
			}
			return;
		}

		// No hook: (re)equip / rebait / cast. Never do this with a GUI open, and never cast unbaited.
		if (mc.currentScreen != null) {
			return;
		}

		if (!heldIsRod) {
			int s = findRodSlot(inv);
			if (s < 0) {
				setEnabled(false, "no fishing rod (with bait) in the hotbar");
				return;
			}
			inv.currentItem = s;
			fishSlot = s;
			actionDelay = SWITCH_DELAY;
			return;
		}

		if (held.getItem() instanceof FishingRodItemBaited) {
			mc.playerController.sendUseItem(player, mc.theWorld, held);
			actionDelay = CAST_DELAY;
			return;
		}

		if (hasBait(inv)) {
			mc.playerController.sendUseItem(player, mc.theWorld, held);
			actionDelay = AFTER_REBAIT_DELAY;
			return;
		}
		int other = findBaitedRodSlot(inv);
		if (other >= 0) {
			inv.currentItem = other;
			fishSlot = other;
			actionDelay = SWITCH_DELAY;
			return;
		}
		// Paused until bait appears; HUD stays "AutoFish: ON".
	}

	private static void reel(Minecraft mc, EntityClientPlayerMP player, ItemStack held) {
		mc.playerController.sendUseItem(player, mc.theWorld, held);
		needToFish = false;
		actionDelay = AFTER_REEL_DELAY;
	}

	private static void onHookGone() {
		needToFish = false;
		hookAge = 0;
		groundTicks = 0;
		actionDelay = Math.max(actionDelay, AFTER_REEL_DELAY);
	}

	private static boolean isBait(ItemStack s) {
		return s != null && FishingRodBaitingRecipe.isFishingBait(s);
	}

	private static boolean hasBait(InventoryPlayer inv) {
		for (int i = 0; i < 9; i++) {
			if (isBait(inv.mainInventory[i])) return true;
		}
		return false;
	}

	private static int findBaitedRodSlot(InventoryPlayer inv) {
		for (int i = 0; i < 9; i++) {
			ItemStack s = inv.mainInventory[i];
			if (s != null && s.getItem() instanceof FishingRodItemBaited) return i;
		}
		return -1;
	}

	/** A baited rod, or else a plain rod when there is bait to put on it. */
	private static int findRodSlot(InventoryPlayer inv) {
		int baited = findBaitedRodSlot(inv);
		if (baited >= 0) return baited;
		if (hasBait(inv)) {
			for (int i = 0; i < 9; i++) {
				ItemStack s = inv.mainInventory[i];
				if (s != null && s.getItem() instanceof ItemFishingRod) return i;
			}
		}
		return -1;
	}

	private static void resetState() {
		actionDelay = 0;
		needToFish = false;
		hookAge = 0;
		groundTicks = 0;
		stuckStrikes = 0;
		fishSlot = -1;
		lastHook = null;
	}

	private static void chat(String msg) {
		Minecraft mc = Minecraft.getMinecraft();
		if (mc != null && mc.thePlayer != null) {
			mc.thePlayer.addChatMessage(msg);
		}
	}
}