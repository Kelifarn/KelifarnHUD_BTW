package net.fabricmc.example.mixin;

import net.fabricmc.example.Holder;
import net.minecraft.src.*;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiIngame.class)
public class KelifarnHUD {
	public Minecraft mc = Minecraft.getMinecraft();
	private boolean inHealthSection = false;
	private int hudWidth = 0;
	private int hudHeight = 0;

	@Inject(method = "func_110327_a(II)V", at = @At("HEAD"))
	private void onPreRenderStatus(int width, int height, CallbackInfo ci) {
		this.hudWidth = width;
		this.hudHeight = height;
		this.inHealthSection = false;
	}

	@Redirect(method = "func_110327_a(II)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/src/Profiler;endStartSection(Ljava/lang/String;)V"))
	private void onSectionSwitch(Profiler profiler, String name) {
		if ("health".equals(name)) {
			this.inHealthSection = true;
		} else if (this.inHealthSection) {
			this.inHealthSection = false;
			drawNumericHealth();
		}
		profiler.endStartSection(name);
	}

	@Redirect(method = "func_110327_a(II)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/src/GuiIngame;drawTexturedModalRect(IIIIII)V"))
	private void onDrawStatusIcon(GuiIngame instance, int x, int y, int u, int v, int w, int h) {
		if (!this.inHealthSection) {
			instance.drawTexturedModalRect(x, y, u, v, w, h);
		}
	}

	@Inject(method = "func_110327_a(II)V", at = @At("RETURN"))
	private void onPostRenderStatus(int width, int height, CallbackInfo ci) {
		if (this.inHealthSection) {
			this.inHealthSection = false;
			drawNumericHealth();
		}
	}

	private void drawNumericHealth() {
		if (mc.thePlayer == null) {
			return;
		}
		int leftX = this.hudWidth / 2 - 91;
		int topY = this.hudHeight - 39;

		GuiIngame self = (GuiIngame) (Object) this;
		int vHeart = (mc.theWorld != null && mc.theWorld.getWorldInfo().isHardcoreModeEnabled()) ? 45 : 0;
		int uFill = 52;
		if (mc.thePlayer.isPotionActive(Potion.poison)) {
			uFill += 36;
		} else if (mc.thePlayer.isPotionActive(Potion.wither)) {
			uFill += 72;
		}
		self.drawTexturedModalRect(leftX, topY, 16, vHeart, 9, 9);
		self.drawTexturedModalRect(leftX, topY, uFill, vHeart, 9, 9);

		float health = mc.thePlayer.getHealth();
		float maxHealth = mc.thePlayer.getMaxHealth();
		int hp = MathHelper.ceiling_float_int(health);
		int maxHp = MathHelper.ceiling_float_int(maxHealth);
		int absorption = MathHelper.ceiling_float_int(mc.thePlayer.getAbsorptionAmount());

		String text = hp + "/" + maxHp;
		if (absorption > 0) {
			text += " (+" + absorption + ")";
		}

		float ratio = maxHealth > 0 ? health / maxHealth : 1.0f;
		int color = 0xFFFFFF;
		if (mc.thePlayer.hurtResistantTime > 10 || ratio <= 0.25f) {
			color = 0xFF5555;
		} else if (ratio <= 0.5f) {
			color = 0xFFFF55;
		}

		mc.fontRenderer.drawStringWithShadow(text, leftX + 12, topY + 1, color);

		mc.getTextureManager().bindTexture(Gui.icons);
		GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
	}

	/** Replaces BTW's shank icons with a coloured shank + number (in shanks, e.g. 7.5/10). */
	@Inject(method = "drawFoodOverlay(II)V", at = @At("HEAD"), cancellable = true)
	private void kelifarnhud$drawNumericFood(int a, int b, CallbackInfo ci) {
		ci.cancel();
		if (mc.thePlayer == null || this.hudWidth == 0) {
			return;
		}
		int food = mc.thePlayer.getFoodStats().getFoodLevel();
		int maxFood = Holder.getMaxFood();
		boolean regenerating = food > 24 && mc.thePlayer.shouldHeal();
		int color = 0xFFFF55; // yellow
		if (regenerating) {
			color = 0x55FF55; // green
		} else if (food <= 24) {
			color = 0xFF5555; // red (too hungry to regenerate)
		}

		String text = Holder.formatShanks(food) + "/" + Holder.formatShanks(maxFood);
		int gain = Holder.getPredictedFoodGain(mc.thePlayer, mc.thePlayer.getCurrentEquippedItem());
		String gainText = gain > 0 ? "+" + Holder.formatShanks(gain) : null;
		boolean showGain = gainText != null && (Minecraft.getSystemTime() / 400L) % 2L == 0;

		int textW = mc.fontRenderer.getStringWidth(text);
		int gainW = (gainText != null) ? 3 + mc.fontRenderer.getStringWidth(gainText) : 0;
		int right = this.hudWidth / 2 + 91;
		int iconX = right - (9 + 2 + textW + gainW);
		int topY = this.hudHeight - 39;
		int textY = topY + 1;

		GuiIngame self = (GuiIngame) (Object) this;
		mc.getTextureManager().bindTexture(Gui.icons);
		GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
		int uFill = 52;
		if (mc.thePlayer.isPotionActive(Potion.hunger)) {
			uFill += 36;
		}
		self.drawTexturedModalRect(iconX, topY, 16, 27, 9, 9);
		self.drawTexturedModalRect(iconX, topY, uFill, 27, 9, 9);

		int textX = iconX + 11;
		mc.fontRenderer.drawStringWithShadow(text, textX, textY, color);
		if (showGain) {
			mc.fontRenderer.drawStringWithShadow(gainText, textX + textW + 3, textY, 0x5555FF);
		}

		mc.getTextureManager().bindTexture(Gui.icons);
		GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
	}

	@Inject(at = @At("RETURN"), method = "renderGameOverlay(FZII)V")
	private void renderAttributes(CallbackInfo info) {
		ScaledResolution var5 = new ScaledResolution(this.mc.gameSettings, this.mc.displayWidth, this.mc.displayHeight);
		int var7 = var5.getScaledHeight();
		if (mc.currentScreen != null) return;  // Skip if menu open
		var curItem = mc.thePlayer.getCurrentEquippedItem();
		if (curItem != null) {
			if (curItem.getItem().isDamageable()) {
				String text = curItem.getMaxDamage() - curItem.getItemDamage() + "/" + curItem.getMaxDamage();
				mc.fontRenderer.drawStringWithShadow(text, 20, var7-20, 0xFFFFFF);
			}
		}
		mc.fontRenderer.drawStringWithShadow(this.mc.thePlayer.getPlayerCoordinates().posX + "|"+ this.mc.thePlayer.getPlayerCoordinates().posY +"|" + this.mc.thePlayer.getPlayerCoordinates().posZ, 20, var7-10, 0xFFFFFF);
		mc.fontRenderer.drawStringWithShadow(getWorldTimeString(this.mc.theWorld.getWorldTime()), 20, 0, 0xFFFFFF);


		// AutoFish status (top-right)
		String afStatus = "AutoFish: " + (Holder.autoFishEnabled ? "ON" : "OFF");
		int afColor = Holder.autoFishEnabled ? 0xFF00FF00 : 0xFFFF0000;  // Green/Red
		int afX = 20;
		int afY = 10;  // Stack below time
		mc.fontRenderer.drawStringWithShadow(afStatus, afX, afY, afColor);
	}
	private static String getWorldTimeString(long worldTime) {
		long totalDays = worldTime / 24000L;
		long dayTime = worldTime % 24000L;
		String dayType = "Day";
		// Hours: 0-23 (full MC day cycle)
		int hours = (int) ((dayTime * 24L) / 24000L);
		if(hours >= 12){
			hours = hours -12;
			dayType = "Night";
		}
		// Minutes: 0-59
		int minutes = (int) (((dayTime * 24L % 24000L) * 60L) / 24000L);
		var moonState = totalDays % 8;
		var moonStateString= "";
		if(moonState == 0){
			moonStateString = "⬤";
		} else if(moonState == 4){
			moonStateString = "◯";
		}
		return dayType + String.format(" %02d:%02d %s", hours, minutes,moonStateString);
	}
}