package net.fabricmc.example;

import net.minecraft.src.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public class Holder {
    public static boolean autoFishEnabled = false;
    public static Random rand = null;

    // Map & Bookmark data
    public static Set<Long> exploredChunks = new HashSet<Long>();
    public static Map<Long, int[]> exploredChunkColors = new HashMap<Long, int[]>();
    public static boolean mapDirty = false;
    public static List<Bookmark> bookmarks = new ArrayList<Bookmark>();
    public static File currentWorldDir = null;

    // Ability Statistics
    public static int miningXP = 0;
    public static int miningLevel = 0;
    public static int miningPoints = 0;

    public static int fightingXP = 0;
    public static int fightingLevel = 0;
    public static int fightingPoints = 0;

    public static int survivalXP = 0;
    public static int survivalLevel = 0;
    public static int survivalPoints = 0;

    // Active Upgrade Perks
    public static int upgradeMiningSpeed = 0;       // Max 3 (Fast Miner)
    public static int upgradeOreBonusLoot = 0;      // Max 5 (Ore Bonus Loot)

    public static int upgradeAttackReach = 0;       // Max 3 (Attack Reach)
    public static int upgradeAttackDamage = 0;      // Max 5 (Attack Damage)
    public static int upgradeMobLoot = 0;           // Extra common mob drops

    public static int upgradeRegenSpeed = 0;        // Max 5 (Regeneration Speed)
    public static int upgradeMaxHealth = 0;         // Max 5 (Max Health Up)
    public static int upgradeFoodEfficiency = 0;    // Max 10 (Food Efficiency)

    public static int upgradeMaxFood = 0;           // Max Hunger (bigger food bar capacity)

    // ===== Single source of truth for all skill limits (change here -> changes logic AND UI) =====
    public static final int MAX_MINING_SPEED = 40;
    public static final int MAX_ORE_BONUS = 30;
    public static final int MAX_ATTACK_REACH = 3;
    public static final int MAX_ATTACK_DAMAGE = 10;
    public static final int MAX_MOB_LOOT = 10;
    public static final float MOB_LOOT_CHANCE_MIN = 0.05f; // level 1
    public static final float MOB_LOOT_CHANCE_MAX = 0.50f; // max level
    public static final int MAX_REGEN_SPEED = 20;
    public static final int MAX_HEALTH_UPGRADE = 40;
    public static final int MAX_FOOD_EFFICIENCY = 10;
    public static final int MAX_FOOD_CAPACITY = 10;
    // Branch level caps = total points the branch can ever give (derived from the limits above).
    // After a branch reaches its cap it stops gaining XP, levels and points.
    public static final int MAX_MINING_LEVEL = MAX_MINING_SPEED + MAX_ORE_BONUS;
    public static final int MAX_FIGHTING_LEVEL = MAX_ATTACK_REACH + MAX_ATTACK_DAMAGE + MAX_MOB_LOOT;
    public static final int MAX_SURVIVAL_LEVEL = MAX_REGEN_SPEED + MAX_HEALTH_UPGRADE + MAX_FOOD_EFFICIENCY + MAX_FOOD_CAPACITY;

    // Hunger: BTW food bar is 0..60 (10 shanks x 6). Each Max Hunger level adds FOOD_PER_LEVEL.
    public static final int BASE_MAX_FOOD = 60;
    public static final int FOOD_PER_LEVEL = 6;

    // Mining XP per broken block (block id is captured before the block is destroyed)
    public static final int XP_MINE_ORE = 20;
    public static final int XP_MINE_BLOCK = 5;

    // Combat XP per kill
    public static final int XP_KILL_HOSTILE = 10;
    public static final int XP_KILL_PASSIVE = 20;

    // Helper states
    public static int lastHealth = -1;
    public static int lastFood = -1;
    public static float originalGamma = -1.0f;
    public static long adrenalineTimer = 0;
    public static Map<Integer, Long> lastAttackedMobs = new HashMap<Integer, Long>();

    public static long getChunkKey(int x, int z) {
        return getChunkKeyFromChunk(x >> 4, z >> 4);
    }

    public static long getChunkKeyFromChunk(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    public static void saveBookmarks() {
        if (currentWorldDir != null) {
            save(currentWorldDir);
        }
    }

    public static void resetSkills() {
        miningPoints += upgradeMiningSpeed + upgradeOreBonusLoot;
        fightingPoints += upgradeAttackReach + upgradeAttackDamage + upgradeMobLoot;
        survivalPoints += upgradeRegenSpeed + upgradeMaxHealth + upgradeFoodEfficiency + upgradeMaxFood;

        upgradeMiningSpeed = 0;
        upgradeOreBonusLoot = 0;
        upgradeAttackReach = 0;
        upgradeAttackDamage = 0;
        upgradeMobLoot = 0;
        upgradeRegenSpeed = 0;
        upgradeMaxHealth = 0;
        upgradeFoodEfficiency = 0;
        upgradeMaxFood = 0;

        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            float maxHp = mc.thePlayer.getMaxHealth();
            if (mc.thePlayer.getHealth() > maxHp) {
                mc.thePlayer.setHealth(maxHp);
            }
        }
        saveAbilities();
    }

    public static int getRequiredXP(int level) {
        return 100 * (level/5 + 1);
    }

    public static int getMaxFood() {
        return BASE_MAX_FOOD + upgradeMaxFood * FOOD_PER_LEVEL;
    }

    /** Extra-loot chance for the current skill level (0 if untrained). Interpolates 5% at level 1 to 50% at MAX_MOB_LOOT. */
    public static float getMobLootChance() {
        return getMobLootChanceForLevel(upgradeMobLoot);
    }

    public static float getMobLootChanceForLevel(int level) {
        if (level <= 0) return 0.0f;
        if (MAX_MOB_LOOT <= 1 || level >= MAX_MOB_LOOT) return MOB_LOOT_CHANCE_MAX;
        return MOB_LOOT_CHANCE_MIN + (MOB_LOOT_CHANCE_MAX - MOB_LOOT_CHANCE_MIN) * (level - 1) / (float) (MAX_MOB_LOOT - 1);
    }

    /** Converts BTW food units (0..60+) to shanks (units / 6). */
    public static float unitsToShanks(int units) {
        return units / (float) FOOD_PER_LEVEL;
    }

    /** Whole shanks as "10", fractional as "7.5" (always a dot, never a comma). */
    public static String formatShanks(int units) {
        float shanks = unitsToShanks(units);
        if (shanks == (float) ((int) shanks)) {
            return Integer.toString((int) shanks);
        }
        return String.format(java.util.Locale.US, "%.1f", shanks);
    }

    /**
     * Food Efficiency bonus, same formula as FoodStatsMixin.onAddStats:
     * +10% per level, rounded, never less than the base amount.
     */
    public static int getBoostedFoodAmount(int foodAmount) {
        if (foodAmount <= 0) return 0;
        if (upgradeFoodEfficiency <= 0) return foodAmount;
        float multiplier = 1.0f + upgradeFoodEfficiency * 0.10f;
        return Math.max(foodAmount, Math.round(foodAmount * multiplier));
    }

    /**
     * How many food units eating this stack would actually add right now
     * (ItemFood.getHungerRestored, Food Efficiency, capped by remaining hunger).
     * 0 if the item is not food or the player is already full.
     */
    public static int getPredictedFoodGain(EntityPlayer player, ItemStack stack) {
        if (player == null || stack == null) return 0;
        Item item = stack.getItem();
        if (!(item instanceof ItemFood)) return 0;
        int boosted = getBoostedFoodAmount(((ItemFood) item).getHungerRestored());
        int room = getMaxFood() - player.getFoodStats().getFoodLevel();
        if (boosted <= 0 || room <= 0) return 0;
        return Math.min(boosted, room);
    }

    private static void notifyLevelUp(String msg) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(msg);
        }
    }

    public static synchronized void addMiningXP(int amount) {
        if (amount <= 0 || miningLevel >= MAX_MINING_LEVEL) return;
        miningXP += amount;
        while (miningLevel < MAX_MINING_LEVEL && miningXP >= getRequiredXP(miningLevel)) {
            miningXP -= getRequiredXP(miningLevel);
            miningLevel++;
            miningPoints++;
            notifyLevelUp("\u00a7a[Abilities] Mining Level Up! Level " + miningLevel + " (\u00a7e+1 Point\u00a7a)");
        }
        if (miningLevel >= MAX_MINING_LEVEL) miningXP = 0;
        saveAbilities();
    }

    public static synchronized void addFightingXP(int amount) {
        if (amount <= 0 || fightingLevel >= MAX_FIGHTING_LEVEL) return;
        fightingXP += amount;
        while (fightingLevel < MAX_FIGHTING_LEVEL && fightingXP >= getRequiredXP(fightingLevel)) {
            fightingXP -= getRequiredXP(fightingLevel);
            fightingLevel++;
            fightingPoints++;
            notifyLevelUp("\u00a7c[Abilities] Fighting Level Up! Level " + fightingLevel + " (\u00a7e+1 Point\u00a7c)");
        }
        if (fightingLevel >= MAX_FIGHTING_LEVEL) fightingXP = 0;
        saveAbilities();
    }

    public static synchronized void addSurvivalXP(int amount) {
        if (amount <= 0 || survivalLevel >= MAX_SURVIVAL_LEVEL) return;
        survivalXP += amount;
        while (survivalLevel < MAX_SURVIVAL_LEVEL && survivalXP >= getRequiredXP(survivalLevel)) {
            survivalXP -= getRequiredXP(survivalLevel);
            survivalLevel++;
            survivalPoints++;
            notifyLevelUp("\u00a7b[Abilities] Survival Level Up! Level " + survivalLevel + " (\u00a7e+1 Point\u00a7b)");
        }
        if (survivalLevel >= MAX_SURVIVAL_LEVEL) survivalXP = 0;
        saveAbilities();
    }

    public static void onBlockBroken(Block block) {
        addMiningXP(isOreBlock(block) ? XP_MINE_ORE : XP_MINE_BLOCK);
    }

    /**
     * True for mineable ore veins: vanilla/BTW ore blocks (including nether quartz and redstone).
     * BTW replaces the Block.ore* instances with OreBlock / OreBlockStaged subclasses of BlockOre.
     * Redstone ore does not extend BlockOre, so it is matched separately.
     * Loose ore-chunk blocks and ore storage (iron/gold blocks) are not counted as ore.
     */
    public static boolean isOreBlock(Block block) {
        if (block == null) return false;
        if (block instanceof BlockOre || block instanceof BlockRedstoneOre) return true;
        return block == Block.oreCoal
                || block == Block.oreIron
                || block == Block.oreGold
                || block == Block.oreDiamond
                || block == Block.oreLapis
                || block == Block.oreRedstone
                || block == Block.oreRedstoneGlowing
                || block == Block.oreEmerald
                || block == Block.oreNetherQuartz;
    }

    /**
     * Spawns bonus ore drops on the given (server) world, matching vanilla dropBlockAsItem_do
     * offsets and a 10-tick pickup delay so the items can actually be picked up.
     */
    public static void tryDropOreBonus(World world, int x, int y, int z, Block block, int meta) {
        if (world == null || world.isRemote || upgradeOreBonusLoot <= 0 || block == null) return;
        if (!isOreBlock(block)) return;
        if (world.getGameRules() != null && !world.getGameRules().getGameRuleBooleanValue("doTileDrops")) return;

        Random rand = world.rand;
        float chance = upgradeOreBonusLoot * 0.1f;
        int guaranteed = (int) chance;
        int bonusCount = guaranteed + (rand.nextFloat() < (chance - guaranteed) ? 1 : 0);
        if (bonusCount <= 0) return;

        int dropId = block.idDropped(meta, rand, 0);
        if (dropId <= 0) return;
        int dropMeta = block.damageDropped(meta);

        float spread = 0.7f;
        double dx = (double) (rand.nextFloat() * spread) + (double) (1.0f - spread) * 0.5d;
        double dy = (double) (rand.nextFloat() * spread) + (double) (1.0f - spread) * 0.5d;
        double dz = (double) (rand.nextFloat() * spread) + (double) (1.0f - spread) * 0.5d;
        EntityItem bonusItem = new EntityItem(world, x + dx, y + dy, z + dz, new ItemStack(dropId, bonusCount, dropMeta));
        bonusItem.delayBeforeCanPickup = 10;
        world.spawnEntityInWorld(bonusItem);
    }

    /** Called when a player kills a living entity. Never casts: uses instanceof only. */
    public static void onMobDeath(EntityLivingBase victim) {
        if (victim == null || victim instanceof EntityPlayer) return;
        addFightingXP(victim instanceof IMob ? XP_KILL_HOSTILE : XP_KILL_PASSIVE);
    }

    /** Writes only abilities.dat (cheap; used on every XP / upgrade change). */
    public static void saveAbilities() {
        if (currentWorldDir == null) return;
        File hudDir = new File(currentWorldDir, "kelifarn_hud");
        if (!hudDir.exists()) hudDir.mkdirs();
        writeAbilities(hudDir);
    }
    public static void save(File worldDir) {
        if (worldDir == null)
            return;
        currentWorldDir = worldDir;
        File hudDir = new File(worldDir, "kelifarn_hud");
        if (!hudDir.exists())
            hudDir.mkdirs();

        // Save chunks
        try {
            PrintWriter writer = new PrintWriter(new FileWriter(new File(hudDir, "chunks.dat")));
            for (Long key : exploredChunks) {
                writer.println(key);
            }
            writer.close();
        } catch (IOException e) {
            e.printStackTrace();
        }

        saveMapTiles(hudDir);

        // Save bookmarks
        try {
            PrintWriter writer = new PrintWriter(new FileWriter(new File(hudDir, "bookmarks.dat")));
            for (Bookmark b : bookmarks) {
                writer.println(b.toString());
            }
            writer.close();
        } catch (IOException e) {
            e.printStackTrace();
        }

        writeAbilities(hudDir);
    }

    private static synchronized void writeAbilities(File hudDir) {
        try {
            PrintWriter writer = new PrintWriter(new FileWriter(new File(hudDir, "abilities.dat")));
            writer.println("miningXP:" + miningXP);
            writer.println("miningLevel:" + miningLevel);
            writer.println("miningPoints:" + miningPoints);
            writer.println("fightingXP:" + fightingXP);
            writer.println("fightingLevel:" + fightingLevel);
            writer.println("fightingPoints:" + fightingPoints);
            writer.println("survivalXP:" + survivalXP);
            writer.println("survivalLevel:" + survivalLevel);
            writer.println("survivalPoints:" + survivalPoints);

            writer.println("upgradeMiningSpeed:" + upgradeMiningSpeed);
            writer.println("upgradeOreBonusLoot:" + upgradeOreBonusLoot);
            writer.println("upgradeAttackReach:" + upgradeAttackReach);
            writer.println("upgradeAttackDamage:" + upgradeAttackDamage);
            writer.println("upgradeMobLoot:" + upgradeMobLoot);
            writer.println("upgradeRegenSpeed:" + upgradeRegenSpeed);
            writer.println("upgradeMaxHealth:" + upgradeMaxHealth);
            writer.println("upgradeFoodEfficiency:" + upgradeFoodEfficiency);
            writer.println("upgradeMaxFood:" + upgradeMaxFood);
            writer.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static void saveMapIfDirty() {
        if (mapDirty && currentWorldDir != null) {
            File hudDir = new File(currentWorldDir, "kelifarn_hud");
            if (!hudDir.exists()) {
                hudDir.mkdirs();
            }
            saveMapTiles(hudDir);
        }
    }

    private static void saveMapTiles(File hudDir) {
        File mapFile = new File(hudDir, "map_tiles.dat");
        try {
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(mapFile))));
            out.writeInt(1); // format version
            out.writeInt(exploredChunkColors.size());
            for (Map.Entry<Long, int[]> entry : exploredChunkColors.entrySet()) {
                out.writeLong(entry.getKey());
                int[] pixels = entry.getValue();
                for (int i = 0; i < 256; i++) {
                    out.writeInt(i < pixels.length ? pixels[i] : 0);
                }
            }
            out.close();
            mapDirty = false;
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static void load(File worldDir) {
        exploredChunks.clear();
        exploredChunkColors.clear();
        mapDirty = false;
        bookmarks.clear();
        miningXP = 0;
        miningLevel = 0;
        miningPoints = 0;
        fightingXP = 0;
        fightingLevel = 0;
        fightingPoints = 0;
        survivalXP = 0;
        survivalLevel = 0;
        survivalPoints = 0;
        upgradeMiningSpeed = 0;
        upgradeOreBonusLoot = 0;
        upgradeAttackReach = 0;
        upgradeAttackDamage = 0;
        upgradeMobLoot = 0;
        upgradeRegenSpeed = 0;
        upgradeMaxHealth = 0;
        upgradeFoodEfficiency = 0;
        upgradeMaxFood = 0;
        currentWorldDir = null;
        lastHealth = -1;
        lastFood = -1;
        originalGamma = -1.0f;
        adrenalineTimer = 0;
        lastAttackedMobs.clear();

        if (worldDir == null)
            return;
        currentWorldDir = worldDir;
        File hudDir = new File(worldDir, "kelifarn_hud");
        if (!hudDir.exists())
            return;

        // Load chunks
        File chunkFile = new File(hudDir, "chunks.dat");
        if (chunkFile.exists()) {
            try {
                BufferedReader reader = new BufferedReader(new FileReader(chunkFile));
                String line;
                while ((line = reader.readLine()) != null) {
                    try {
                        exploredChunks.add(Long.parseLong(line.trim()));
                    } catch (NumberFormatException e) {
                    }
                }
                reader.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        // Load colored surface map tiles
        File mapFile = new File(hudDir, "map_tiles.dat");
        if (mapFile.exists()) {
            try {
                DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(mapFile))));
                int version = in.readInt();
                if (version == 1) {
                    int count = in.readInt();
                    for (int c = 0; c < count; c++) {
                        long key = in.readLong();
                        int[] pixels = new int[256];
                        for (int i = 0; i < 256; i++) {
                            pixels[i] = in.readInt();
                        }
                        exploredChunkColors.put(key, pixels);
                        exploredChunks.add(key);
                    }
                }
                in.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        // Load bookmarks
        File bookmarkFile = new File(hudDir, "bookmarks.dat");
        if (bookmarkFile.exists()) {
            try {
                BufferedReader reader = new BufferedReader(new FileReader(bookmarkFile));
                String line;
                while ((line = reader.readLine()) != null) {
                    Bookmark b = Bookmark.fromString(line);
                    if (b != null)
                        bookmarks.add(b);
                }
                reader.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        // Load abilities
        File abilityFile = new File(hudDir, "abilities.dat");
        if (abilityFile.exists()) {
            try {
                BufferedReader reader = new BufferedReader(new FileReader(abilityFile));
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] parts = line.split(":");
                    if (parts.length < 2) continue;
                    String key = parts[0].trim();
                    try {
                        int val = Integer.parseInt(parts[1].trim());
                        if (key.equals("miningXP")) miningXP = val;
                        else if (key.equals("miningLevel")) miningLevel = val;
                        else if (key.equals("miningPoints")) miningPoints = val;
                        else if (key.equals("fightingXP")) fightingXP = val;
                        else if (key.equals("fightingLevel")) fightingLevel = val;
                        else if (key.equals("fightingPoints")) fightingPoints = val;
                        else if (key.equals("survivalXP")) survivalXP = val;
                        else if (key.equals("survivalLevel")) survivalLevel = val;
                        else if (key.equals("survivalPoints")) survivalPoints = val;
                        else if (key.equals("upgradeMiningSpeed")) upgradeMiningSpeed = val;
                        else if (key.equals("upgradeOreBonusLoot")) upgradeOreBonusLoot = val;
                        else if (key.equals("upgradeAttackReach")) upgradeAttackReach = val;
                        else if (key.equals("upgradeAttackDamage")) upgradeAttackDamage = val;
                        else if (key.equals("upgradeMobLoot")) upgradeMobLoot = val;
                        else if (key.equals("upgradeRegenSpeed")) upgradeRegenSpeed = val;
                        else if (key.equals("upgradeMaxHealth")) upgradeMaxHealth = val;
                        else if (key.equals("upgradeFoodEfficiency")) upgradeFoodEfficiency = val;
                        else if (key.equals("upgradeMaxFood")) upgradeMaxFood = val;
                    } catch (NumberFormatException e) {
                    }
                }
                reader.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }
}
