package net.fabricmc.example;

import net.minecraft.src.*;

import java.util.Arrays;

public class WorldMap {
    private static final int CHUNK_RADIUS = 4;
    private static final int MAX_NEW_CHUNKS_PER_FRAME = 4;
    private static final int REFRESH_INTERVAL_FRAMES = 20;
    private static int frameCounter = 0;
    private static int refreshIndex = 0;

    /**
     * Updates the saved surface map around the player if the player is in a sky-lit dimension
     * and currently above ground (not inside a cave).
     */
    public static void updateAroundPlayer(World world, double playerX, double playerY, double playerZ) {
        if (world == null || world.provider == null || world.provider.hasNoSky) {
            return;
        }

        int px = MathHelper.floor_double(playerX);
        int py = MathHelper.floor_double(playerY);
        int pz = MathHelper.floor_double(playerZ);

        if (!isPlayerAboveGround(world, px, py, pz)) {
            return;
        }

        int playerChunkX = px >> 4;
        int playerChunkZ = pz >> 4;
        int scannedNew = 0;

        // Scan unrecorded chunks near the player, prioritizing closer rings first
        for (int r = 0; r <= CHUNK_RADIUS && scannedNew < MAX_NEW_CHUNKS_PER_FRAME; r++) {
            for (int dx = -r; dx <= r && scannedNew < MAX_NEW_CHUNKS_PER_FRAME; dx++) {
                for (int dz = -r; dz <= r && scannedNew < MAX_NEW_CHUNKS_PER_FRAME; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    if (dx * dx + dz * dz > CHUNK_RADIUS * CHUNK_RADIUS) {
                        continue;
                    }

                    int cx = playerChunkX + dx;
                    int cz = playerChunkZ + dz;
                    long key = Holder.getChunkKeyFromChunk(cx, cz);

                    if (!Holder.exploredChunkColors.containsKey(key)) {
                        int[] pixels = scanChunkSurface(world, cx, cz);
                        if (pixels != null) {
                            Holder.exploredChunks.add(key);
                            Holder.exploredChunkColors.put(key, pixels);
                            Holder.mapDirty = true;
                            scannedNew++;
                        }
                    }
                }
            }
        }

        // Periodically refresh one nearby chunk in the immediate 3x3 area so surface edits appear
        frameCounter++;
        if (scannedNew == 0 && frameCounter >= REFRESH_INTERVAL_FRAMES) {
            frameCounter = 0;
            int idx = refreshIndex % 9;
            refreshIndex++;
            int dx = (idx % 3) - 1;
            int dz = (idx / 3) - 1;
            int cx = playerChunkX + dx;
            int cz = playerChunkZ + dz;
            long key = Holder.getChunkKeyFromChunk(cx, cz);
            int[] pixels = scanChunkSurface(world, cx, cz);
            if (pixels != null) {
                int[] existing = Holder.exploredChunkColors.get(key);
                if (existing == null || !Arrays.equals(existing, pixels)) {
                    Holder.exploredChunks.add(key);
                    Holder.exploredChunkColors.put(key, pixels);
                    Holder.mapDirty = true;
                }
            }
        }
    }

    /**
     * Checks whether the player is above ground rather than inside a cave.
     */
    public static boolean isPlayerAboveGround(World world, int px, int py, int pz) {
        if (world.provider.hasNoSky) {
            return false;
        }
        int checkY = MathHelper.clamp_int(py + 1, 0, 255);
        if (world.canBlockSeeTheSky(px, checkY, pz)) {
            return true;
        }
        if (world.getSavedLightValue(EnumSkyBlock.Sky, px, checkY, pz) > 4) {
            return true;
        }
        int surfaceY = getSurfaceTopY(world, px, pz);
        return surfaceY >= 0 && (surfaceY - py) <= 8;
    }

    /**
     * Scans the topmost surface blocks of a 16x16 chunk and returns 256 ARGB colors.
     */
    public static int[] scanChunkSurface(World world, int chunkX, int chunkZ) {
        Chunk chunk = world.getChunkFromChunkCoords(chunkX, chunkZ);
        if (chunk == null || chunk.isEmpty() || !chunk.isChunkLoaded) {
            return null;
        }

        Chunk northChunk = world.getChunkFromChunkCoords(chunkX, chunkZ - 1);
        boolean hasNorthChunk = northChunk != null && !northChunk.isEmpty() && northChunk.isChunkLoaded;

        int[] heights = new int[256];
        int[] blockIds = new int[256];
        int[] pixels = new int[256];

        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                int idx = (lz << 4) | lx;
                int topY = getSurfaceTopY(chunk, lx, lz);
                heights[idx] = topY;
                blockIds[idx] = (topY >= 0) ? chunk.getBlockID(lx, topY, lz) : 0;
            }
        }

        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                int idx = (lz << 4) | lx;
                int blockId = blockIds[idx];
                if (blockId == 0) {
                    pixels[idx] = 0xFF202020;
                    continue;
                }

                int blockY = heights[idx];
                float shadeFactor;

                if (blockId == 8 || blockId == 9) {
                    int depth = getWaterDepth(chunk, lx, blockY, lz);
                    shadeFactor = 1.08f - Math.min(depth * 0.045f, 0.35f);
                } else {
                    int northY;
                    if (lz > 0) {
                        northY = heights[((lz - 1) << 4) | lx];
                    } else if (hasNorthChunk) {
                        northY = getSurfaceTopY(northChunk, lx, 15);
                    } else {
                        northY = blockY;
                    }

                    if (northY < 0) {
                        shadeFactor = 1.0f;
                    } else if (blockY > northY) {
                        shadeFactor = 1.12f;
                    } else if (blockY < northY) {
                        shadeFactor = 0.85f;
                    } else {
                        shadeFactor = 1.0f;
                    }
                }

                int baseColor = getBaseBlockColor(blockId);
                pixels[idx] = applyShade(baseColor, shadeFactor);
            }
        }

        return pixels;
    }

    private static int getSurfaceTopY(World world, int worldX, int worldZ) {
        Chunk chunk = world.getChunkFromBlockCoords(worldX, worldZ);
        if (chunk == null || chunk.isEmpty() || !chunk.isChunkLoaded) {
            return -1;
        }
        return getSurfaceTopY(chunk, worldX & 15, worldZ & 15);
    }

    private static int getSurfaceTopY(Chunk chunk, int lx, int lz) {
        int startY = Math.min(chunk.getTopFilledSegment() + 15, 255);
        for (int y = startY; y >= 0; y--) {
            if (chunk.getBlockID(lx, y, lz) != 0) {
                return y;
            }
        }
        return -1;
    }

    private static int getWaterDepth(Chunk chunk, int lx, int surfaceY, int lz) {
        int depth = 0;
        for (int y = surfaceY - 1; y >= 0 && depth < 8; y--) {
            int id = chunk.getBlockID(lx, y, lz);
            if (id != 8 && id != 9) {
                break;
            }
            depth++;
        }
        return depth;
    }

    /**
     * Maps block IDs to representative RGB colors matching the minimap palette.
     */
    public static int getBaseBlockColor(int blockId) {
        switch (blockId) {
            case 0:
                return 0x000000;
            case 1:
                return 0x808080; // Stone
            case 2:
                return 0x7CBD6B; // Grass
            case 3:
                return 0x8B7355; // Dirt
            case 4:
                return 0x737373; // Cobblestone
            case 5:
                return 0x9C7F4E; // Wood planks
            case 7:
                return 0x4A4A4A; // Bedrock
            case 8:
            case 9:
                return 0x2E5FCC; // Water
            case 10:
            case 11:
                return 0xFF6600; // Lava
            case 12:
                return 0xE0D8A8; // Sand
            case 13:
                return 0x8E8E86; // Gravel
            case 17:
                return 0x6E5230; // Wood
            case 18:
                return 0x6BA34C; // Leaves
            case 24:
                return 0xDED29C; // Sandstone
            case 31:
                return 0x5E8F3C; // Tall grass
            case 37:
            case 38:
                return 0x8FBE3C; // Flowers
            case 48:
                return 0x4B6B4B; // Mossy cobblestone
            case 60:
                return 0x5C4633; // Farmland
            case 78:
            case 80:
                return 0xF0F0F0; // Snow
            case 79:
                return 0xA5C6E8; // Ice
            case 82:
                return 0xA6A6A6; // Clay
            case 110:
                return 0x5E3A29; // Mycelium
            default:
                if (blockId > 0 && blockId < Block.blocksList.length && Block.blocksList[blockId] != null) {
                    Block block = Block.blocksList[blockId];
                    if (block.blockMaterial != null && block.blockMaterial.materialMapColor != null
                            && block.blockMaterial.materialMapColor.colorValue != 0) {
                        return block.blockMaterial.materialMapColor.colorValue;
                    }
                }
                return 0x888888;
        }
    }

    public static int applyShade(int baseColor, float shadeFactor) {
        int r = Math.min(255, Math.max(0, (int) (((baseColor >> 16) & 0xFF) * shadeFactor)));
        int g = Math.min(255, Math.max(0, (int) (((baseColor >> 8) & 0xFF) * shadeFactor)));
        int b = Math.min(255, Math.max(0, (int) ((baseColor & 0xFF) * shadeFactor)));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
