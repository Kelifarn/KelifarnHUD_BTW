package net.fabricmc.example;

import net.minecraft.src.*;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.util.HashMap;
import java.util.Map;

public class GuiFullMap extends GuiScreen {
    private static final float MIN_SCALE = 0.125f;
    private static final float MAX_SCALE = 16.0f;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final Map<Long, DynamicTexture> regionTextures = new HashMap<Long, DynamicTexture>();
    private boolean texturesBuilt = false;
    private float mapScale = 1.0f;
    private double offsetX = 0;
    private double offsetZ = 0;
    private int draggingX = -1;
    private int draggingY = -1;

    public GuiFullMap() {
        if (mc.thePlayer != null) {
            offsetX = mc.thePlayer.posX;
            offsetZ = mc.thePlayer.posZ;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        ScaledResolution res = new ScaledResolution(mc.gameSettings, mc.displayWidth, mc.displayHeight);
        int width = res.getScaledWidth();
        int height = res.getScaledHeight();

        if (!texturesBuilt) {
            buildRegionTextures();
        }

        // Render explored surface map regions
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        Tessellator tessellator = Tessellator.instance;
        double regionSizeScreen = 256.0 * mapScale;

        for (Map.Entry<Long, DynamicTexture> entry : regionTextures.entrySet()) {
            long regionKey = entry.getKey();
            int regionX = (int) (regionKey >> 32);
            int regionZ = (int) (regionKey & 0xFFFFFFFFL);

            double screenX1 = width / 2.0 + (regionX * 256.0 - offsetX) * mapScale;
            double screenY1 = height / 2.0 + (regionZ * 256.0 - offsetZ) * mapScale;
            double screenX2 = screenX1 + regionSizeScreen;
            double screenY2 = screenY1 + regionSizeScreen;

            if (screenX2 > 0 && screenX1 < width && screenY2 > 0 && screenY1 < height) {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, entry.getValue().getGlTextureId());
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

                tessellator.startDrawingQuads();
                tessellator.addVertexWithUV(screenX1, screenY2, 0.0, 0.0, 1.0);
                tessellator.addVertexWithUV(screenX2, screenY2, 0.0, 1.0, 1.0);
                tessellator.addVertexWithUV(screenX2, screenY1, 0.0, 1.0, 0.0);
                tessellator.addVertexWithUV(screenX1, screenY1, 0.0, 0.0, 0.0);
                tessellator.draw();
            }
        }

        GL11.glDisable(GL11.GL_TEXTURE_2D);

        // Render bookmarks
        for (Bookmark b : Holder.bookmarks) {
            double screenX = width / 2.0 + (b.x - offsetX) * mapScale;
            double screenY = height / 2.0 + (b.z - offsetZ) * mapScale;

            if (screenX > 0 && screenX < width && screenY > 0 && screenY < height) {
                drawRectInner((int) screenX - 2, (int) screenY - 2, (int) screenX + 2, (int) screenY + 2, 0xFF000000);
                drawRectInner((int) screenX - 1, (int) screenY - 1, (int) screenX + 1, (int) screenY + 1, b.color);
            }
        }

        // Render player
        if (mc.thePlayer != null) {
            double pX = width / 2.0 + (mc.thePlayer.posX - offsetX) * mapScale;
            double pY = height / 2.0 + (mc.thePlayer.posZ - offsetZ) * mapScale;
            drawRectInner((int) pX - 2, (int) pY - 2, (int) pX + 2, (int) pY + 2, 0xFFFFFFFF);
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);

        // Render bookmark labels (with texture 2D enabled)
        for (Bookmark b : Holder.bookmarks) {
            double screenX = width / 2.0 + (b.x - offsetX) * mapScale;
            double screenY = height / 2.0 + (b.z - offsetZ) * mapScale;

            if (screenX > 0 && screenX < width && screenY > 0 && screenY < height) {
                mc.fontRenderer.drawStringWithShadow(b.name, (int) screenX + 5, (int) screenY - 4, 0xFFFFFF);
            }
        }

        super.drawScreen(mouseX, mouseY, partialTicks);

        // Instructions
        drawCenteredString(mc.fontRenderer, "Full Map - Click to Pan, Right Click to Mark, Click Dot to Edit", width / 2, 10, 0xFFFFFF);
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        // Keep scanning newly loaded chunks while the map is open (the minimap hook does not run behind a GUI)
        if (mc.thePlayer != null && mc.theWorld != null) {
            WorldMap.updateAroundPlayer(mc.theWorld, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        }
        if (texturesBuilt && !WorldMap.changedChunks.isEmpty()) {
            applyChangedChunks();
        }
    }

    private void applyChangedChunks() {
        java.util.Set<DynamicTexture> touched = new java.util.HashSet<DynamicTexture>();
        for (Long chunkKey : WorldMap.changedChunks) {
            int[] chunkPixels = Holder.exploredChunkColors.get(chunkKey);
            if (chunkPixels == null || chunkPixels.length < 256) {
                continue;
            }
            int chunkX = (int) (chunkKey >> 32);
            int chunkZ = (int) (chunkKey & 0xFFFFFFFFL);
            long regionKey = Holder.getChunkKeyFromChunk(chunkX >> 4, chunkZ >> 4);
            DynamicTexture tex = regionTextures.get(regionKey);
            if (tex == null) {
                tex = new DynamicTexture(256, 256);
                regionTextures.put(regionKey, tex);
            }
            int[] texData = tex.getTextureData();
            int baseX = (chunkX & 15) << 4;
            int baseZ = (chunkZ & 15) << 4;
            for (int lz = 0; lz < 16; lz++) {
                int rowOffset = (baseZ + lz) << 8;
                int srcOffset = lz << 4;
                for (int lx = 0; lx < 16; lx++) {
                    texData[rowOffset | (baseX + lx)] = chunkPixels[srcOffset | lx];
                }
            }
            touched.add(tex);
        }
        WorldMap.changedChunks.clear();
        for (DynamicTexture tex : touched) {
            tex.updateDynamicTexture();
        }
    }
    @Override
    protected void mouseClicked(int x, int y, int button) {
        ScaledResolution res = new ScaledResolution(mc.gameSettings, mc.displayWidth, mc.displayHeight);
        int worldX = (int) (offsetX + (x - res.getScaledWidth() / 2.0) / mapScale);
        int worldZ = (int) (offsetZ + (y - res.getScaledHeight() / 2.0) / mapScale);

        if (button == 0) { // Left click
            // Check if clicking near existing bookmark to edit it
            Bookmark clickedBookmark = null;
            for (Bookmark b : Holder.bookmarks) {
                double dx = b.x - worldX;
                double dz = b.z - worldZ;
                if (Math.abs(dx) < 10 / mapScale && Math.abs(dz) < 10 / mapScale) {
                    clickedBookmark = b;
                    break;
                }
            }

            if (clickedBookmark != null) {
                mc.displayGuiScreen(new GuiBookmarkEditor(this, clickedBookmark));
            } else {
                draggingX = x;
                draggingY = y;
            }
        } else if (button == 1) { // Right click
            // Check if clicking near existing bookmark to edit it
            Bookmark clickedBookmark = null;
            for (Bookmark b : Holder.bookmarks) {
                double dx = b.x - worldX;
                double dz = b.z - worldZ;
                if (Math.abs(dx) < 10 / mapScale && Math.abs(dz) < 10 / mapScale) {
                    clickedBookmark = b;
                    break;
                }
            }

            if (clickedBookmark != null) {
                mc.displayGuiScreen(new GuiBookmarkEditor(this, clickedBookmark));
            } else {
                mc.displayGuiScreen(new GuiBookmarkEditor(this, worldX, worldZ));
            }
        }
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        if (button == 0) {
            draggingX = -1;
            draggingY = -1;
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            if (wheel > 0)
                mapScale *= 1.1f;
            else
                mapScale /= 1.1f;
            if (mapScale < MIN_SCALE)
                mapScale = MIN_SCALE;
            if (mapScale > MAX_SCALE)
                mapScale = MAX_SCALE;
        }

        if (draggingX != -1) {
            int dx = Mouse.getEventX() * this.width / this.mc.displayWidth;
            int dy = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;

            offsetX -= (dx - draggingX) / mapScale;
            offsetZ -= (dy - draggingY) / mapScale;

            draggingX = dx;
            draggingY = dy;
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_M || key == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(null);
        }
    }

    @Override
    public void onGuiClosed() {
        clearRegionTextures();
        Holder.saveMapIfDirty();
        super.onGuiClosed();
    }

    private void buildRegionTextures() {
        clearRegionTextures();

        for (Long chunkKey : Holder.exploredChunks) {
            int chunkX = (int) (chunkKey >> 32);
            int chunkZ = (int) (chunkKey & 0xFFFFFFFFL);
            int regionX = chunkX >> 4;
            int regionZ = chunkZ >> 4;
            long regionKey = Holder.getChunkKeyFromChunk(regionX, regionZ);

            DynamicTexture tex = regionTextures.get(regionKey);
            if (tex == null) {
                tex = new DynamicTexture(256, 256);
                regionTextures.put(regionKey, tex);
            }

            int[] texData = tex.getTextureData();
            int baseX = (chunkX & 15) << 4;
            int baseZ = (chunkZ & 15) << 4;
            int[] chunkPixels = Holder.exploredChunkColors.get(chunkKey);

            if (chunkPixels != null && chunkPixels.length >= 256) {
                for (int lz = 0; lz < 16; lz++) {
                    int rowOffset = (baseZ + lz) << 8;
                    int srcOffset = lz << 4;
                    for (int lx = 0; lx < 16; lx++) {
                        texData[rowOffset | (baseX + lx)] = chunkPixels[srcOffset | lx];
                    }
                }
            } else {
                // Fallback for legacy explored chunks without stored surface colors
                for (int lz = 0; lz < 16; lz++) {
                    int rowOffset = (baseZ + lz) << 8;
                    for (int lx = 0; lx < 16; lx++) {
                        texData[rowOffset | (baseX + lx)] = 0xFF555555;
                    }
                }
            }
        }

        for (DynamicTexture tex : regionTextures.values()) {
            tex.updateDynamicTexture();
        }
        WorldMap.changedChunks.clear();
        texturesBuilt = true;
    }

    private void clearRegionTextures() {
        for (DynamicTexture tex : regionTextures.values()) {
            tex.unloadGLTexture();
        }
        regionTextures.clear();
        texturesBuilt = false;
    }

    private void drawRectInner(int x1, int y1, int x2, int y2, int color) {
        Tessellator tessellator = Tessellator.instance;
        float a = (float) (color >> 24 & 255) / 255.0F;
        float r = (float) (color >> 16 & 255) / 255.0F;
        float g = (float) (color >> 8 & 255) / 255.0F;
        float b = (float) (color & 255) / 255.0F;
        GL11.glColor4f(r, g, b, a);
        tessellator.startDrawingQuads();
        tessellator.addVertex(x1, y2, 0.0);
        tessellator.addVertex(x2, y2, 0.0);
        tessellator.addVertex(x2, y1, 0.0);
        tessellator.addVertex(x1, y1, 0.0);
        tessellator.draw();
    }
}
