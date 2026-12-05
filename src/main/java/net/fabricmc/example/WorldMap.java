package net.fabricmc.example;

import net.minecraft.src.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class WorldMap {
    /** Upper bound for the scan radius in chunks (client render distance "Far" = 400 blocks = 25 chunks, +1 margin). */
    private static final int MAX_CHUNK_RADIUS = 26;
    private static final int MIN_CHUNK_RADIUS = 2;
    /** Newly loaded chunks scanned per call (one call per rendered frame). */
    private static final int MAX_NEW_CHUNKS_PER_FRAME = 3;
    /** How often (frames) the loaded-chunk area is re-swept for chunks not yet on the map. */
    private static final int SWEEP_INTERVAL_FRAMES = 10;
    /** Frames between refreshes of already known chunks (surface edits, late-populated terrain). */
    private static final int REFRESH_INTERVAL_FRAMES = 10;
    /** Frames after the first scan of a chunk after which it is scanned again (terrain decoration/structures arrive later). */
    private static final int[] RECHECK_DELAYS = {100, 400};

    /** Chunks whose pixels changed since the full map last consumed this set. */
    public static final Set<Long> changedChunks = new LinkedHashSet<Long>();

    private static World lastWorld = null;
    private static long frame = 0;
    private static long lastSweepFrame = -1000;
    private static int lastSweepChunkX = Integer.MIN_VALUE;
    private static int lastSweepChunkZ = Integer.MIN_VALUE;
    private static int lastSweepRadius = -1;
    private static int refreshCounter = 0;
    private static int refreshIndex = 0;
    private static int nearRefreshIndex = 0;
    private static boolean nearTurn = true;
    private static final List<int[]> pending = new ArrayList<int[]>();   // {dist2, cx, cz}, nearest first
    private static int pendingPos = 0;
    private static final List<int[]> loadedNearby = new ArrayList<int[]>(); // all loaded chunks within radius, nearest first
    private static final List<long[]> rechecks = new ArrayList<long[]>();  // {dueFrame, key, attempt}

    /**
     * Number of chunks (radius) around the player that can be visible with the current client render distance.
     * Chunks the server did not send are skipped anyway (they are not loaded on the client).
     */
    public static int getScanRadiusChunks() {
        int rd = 1;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.gameSettings != null) {
            rd = MathHelper.clamp_int(mc.gameSettings.renderDistance, 0, 3);
        }
        int blocks = Math.min(64 << (3 - rd), 400);
        return MathHelper.clamp_int(blocks / 16 + 1, MIN_CHUNK_RADIUS, MAX_CHUNK_RADIUS);
    }

    private static void resetState() {
        pending.clear();
        pendingPos = 0;
        loadedNearby.clear();
        rechecks.clear();
        changedChunks.clear();
        lastSweepFrame = -1000;
        lastSweepChunkX = Integer.MIN_VALUE;
        lastSweepChunkZ = Integer.MIN_VALUE;
        lastSweepRadius = -1;
        refreshIndex = 0;
        nearRefreshIndex = 0;
        refreshCounter = 0;
    }

    private static boolean isChunkLoaded(World world, int cx, int cz) {
        IChunkProvider provider = world.getChunkProvider();
        return provider != null && provider.chunkExists(cx, cz);
    }

    /**
     * Collects every chunk the client currently has loaded within the render-distance radius:
     * the not-yet-mapped ones go to the pending queue, all of them go to the refresh list (nearest first).
     */
    private static void sweep(World world, int playerChunkX, int playerChunkZ, int radius) {
        pending.clear();
        pendingPos = 0;
        loadedNearby.clear();
        int r2 = radius * radius;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 > r2) {
                    continue;
                }
                int cx = playerChunkX + dx;
                int cz = playerChunkZ + dz;
                if (!isChunkLoaded(world, cx, cz)) {
                    continue;
                }
                int[] entry = new int[] { d2, cx, cz };
                loadedNearby.add(entry);
                if (!Holder.exploredChunkColors.containsKey(Holder.getChunkKeyFromChunk(cx, cz))) {
                    pending.add(entry);
                }
            }
        }
        Comparator<int[]> byDistance = new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return a[0] < b[0] ? -1 : (a[0] > b[0] ? 1 : 0);
            }
        };
        Collections.sort(pending, byDistance);
        Collections.sort(loadedNearby, byDistance);
        lastSweepFrame = frame;
        lastSweepChunkX = playerChunkX;
        lastSweepChunkZ = playerChunkZ;
        lastSweepRadius = radius;
        if (refreshIndex >= loadedNearby.size()) {
            refreshIndex = 0;
        }
    }

    /** Scans a chunk and stores it if it is new or changed. Returns true if the stored map changed. */
    private static boolean scanAndStore(World world, int cx, int cz) {
        int[] pixels = scanChunkSurface(world, cx, cz);
        if (pixels == null) {
            return false;
        }
        long key = Holder.getChunkKeyFromChunk(cx, cz);
        int[] existing = Holder.exploredChunkColors.get(key);
        if (existing != null && Arrays.equals(existing, pixels)) {
            return false;
        }
        Holder.exploredChunks.add(key);
        Holder.exploredChunkColors.put(key, pixels);
        Holder.mapDirty = true;
        changedChunks.add(key);
        return true;
    }

    /**
     * Updates the saved surface map around the player if the player is in a sky-lit dimension
     * and currently above ground (not inside a cave).
     * The scanned area is derived from the client render distance and covers every chunk the client has loaded;
     * work is spread over frames (nearest chunks first) and known chunks are re-scanned over time.
     */
    public static void updateAroundPlayer(World world, double playerX, double playerY, double playerZ) {
        if (world == null || world.provider == null || world.provider.hasNoSky) {
            return;
        }
        if (world != lastWorld) {
            lastWorld = world;
            resetState();
        }

        int px = MathHelper.floor_double(playerX);
        int py = MathHelper.floor_double(playerY);
        int pz = MathHelper.floor_double(playerZ);

        if (!isPlayerAboveGround(world, px, py, pz)) {
            return;
        }

        frame++;
        int playerChunkX = px >> 4;
        int playerChunkZ = pz >> 4;
        int radius = getScanRadiusChunks();

        if (frame - lastSweepFrame >= SWEEP_INTERVAL_FRAMES || playerChunkX != lastSweepChunkX
                || playerChunkZ != lastSweepChunkZ || radius != lastSweepRadius) {
            sweep(world, playerChunkX, playerChunkZ, radius);
        }

        // 1) Scan chunks that are loaded on the client but not on the map yet, nearest first
        int scannedNew = 0;
        while (pendingPos < pending.size() && scannedNew < MAX_NEW_CHUNKS_PER_FRAME) {
            int[] entry = pending.get(pendingPos++);
            long key = Holder.getChunkKeyFromChunk(entry[1], entry[2]);
            if (Holder.exploredChunkColors.containsKey(key)) {
                continue;
            }
            if (scanAndStore(world, entry[1], entry[2])) {
                scannedNew++;
                // Terrain decoration / structures can arrive after the first chunk packet: look again later
                rechecks.add(new long[] { frame + RECHECK_DELAYS[0], key, 0 });
            }
        }
        if (scannedNew > 0) {
            return;
        }

        // 2) Re-scan chunks that were first scanned a while ago (one per frame)
        for (int i = 0; i < rechecks.size(); i++) {
            long[] rc = rechecks.get(i);
            if (rc[0] > frame) {
                continue;
            }
            rechecks.remove(i);
            int cx = (int) (rc[1] >> 32);
            int cz = (int) (rc[1] & 0xFFFFFFFFL);
            if (isChunkLoaded(world, cx, cz)) {
                scanAndStore(world, cx, cz);
            }
            int attempt = (int) rc[2] + 1;
            if (attempt < RECHECK_DELAYS.length) {
                rechecks.add(new long[] { frame + RECHECK_DELAYS[attempt], rc[1], attempt });
            }
            return;
        }

        // 3) Slowly refresh known chunks: the 3x3 around the player and then the whole loaded area, so edits show up
        refreshCounter++;
        if (refreshCounter < REFRESH_INTERVAL_FRAMES) {
            return;
        }
        refreshCounter = 0;
        if (nearTurn || loadedNearby.isEmpty()) {
            int idx = nearRefreshIndex % 9;
            nearRefreshIndex++;
            int cx = playerChunkX + (idx % 3) - 1;
            int cz = playerChunkZ + (idx / 3) - 1;
            if (isChunkLoaded(world, cx, cz)) {
                scanAndStore(world, cx, cz);
            }
        } else {
            if (refreshIndex >= loadedNearby.size()) {
                refreshIndex = 0;
            }
            int[] entry = loadedNearby.get(refreshIndex++);
            if (isChunkLoaded(world, entry[1], entry[2])) {
                scanAndStore(world, entry[1], entry[2]);
            }
        }
        nearTurn = !nearTurn;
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
