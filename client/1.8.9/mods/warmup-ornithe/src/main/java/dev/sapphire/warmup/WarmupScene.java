package dev.sapphire.warmup;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.effect.EntityLightningBolt;
import net.minecraft.entity.item.EntityFireworkRocket;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.entity.item.EntityPainting;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.entity.projectile.EntityPotion;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S38PacketPlayerListItem;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;

/**
 * The world of the warm-up run, built on the integrated server.
 *
 * <p>Has every entity type with its common variants, players in every armor material, every block, the block entities with
 * their own renderers, item frames, paintings, and pools of water and lava. Players are server-side EntityPlayerMP with
 * a packet sink instead of a connection, so the client receives them like in multiplayer.
 */
public final class WarmupScene {
    /**
     * The grass layer of the flat preset.
     */
    static final int FLOOR = 4;
    static final int POOL_Z = -6, WATER_X = -4, LAVA_X = 4;

    static volatile boolean fight;
    private static MinecraftServer server;
    private static int ticks, built;
    private static final List<EntityPlayerMP> fakes = new ArrayList<EntityPlayerMP>();
    private static final List<Entity> placed = new ArrayList<Entity>();
    private static final List<double[]> slots = new ArrayList<double[]>();
    private static final List<Entity> shortLived = new ArrayList<Entity>();
    private static final List<Integer> bornAt = new ArrayList<Integer>();

    private WarmupScene() {
    }

    /**
     * Invoked on the server thread at the start of every server tick.
     */
    public static void serverTick(MinecraftServer s) {
        if (!Warmup.ON) return;
        server = s;
        if (s.getConfigurationManager() == null || s.getConfigurationManager().getPlayerList().isEmpty()) return;
        ticks++;
        try {
            if (!Warmup.sceneBuilt && ++built > 20) {
                build(s.worldServerForDimension(0), viewer());
                Warmup.sceneBuilt = true;
            }
            Runnable task;
            while ((task = Warmup.serverTasks.poll()) != null) task.run();
            if (Warmup.sceneBuilt) tick(s.worldServerForDimension(0));
        } catch (Throwable error) {
            Warmup.log("server step failed: " + error);
            error.printStackTrace();
            Warmup.sceneBuilt = true;
        }
    }

    static EntityPlayerMP viewer() {
        for (Object o : server.getConfigurationManager().getPlayerList())
            if (!fakes.contains(o)) return (EntityPlayerMP) o;
        return null;
    }

    static void command(String text) {
        server.getCommandManager().executeCommand(server, text);
    }

    private static void build(WorldServer w, EntityPlayerMP viewer) {
        for (String rule : new String[] {"doMobSpawning false", "doDaylightCycle false", "doFireTick false", "mobGriefing false",
                "keepInventory true", "doMobLoot false", "doTileDrops false"})
            command("gamerule " + rule);
        command("difficulty 1");
        command("time set 6000");
        int count = 0;
        // a stone row for the block breaking stages, and pools of water and lava to stand in
        for (int x = -5; x < 5; x++) setBlock(w, x, FLOOR + 1, -3, Blocks.stone, 0, 2);
        pool(w, WATER_X, Blocks.water);
        pool(w, LAVA_X, Blocks.lava);
        blocks(w);
        blockEntities(w);
        hanging(w, viewer);
        count += mobs(w);
        players(w, viewer);
        groundItems(w);
        viewer.capabilities.allowFlying = true;
        viewer.capabilities.isFlying = false;
        viewer.sendPlayerAbilities();
        effects(viewer);
        placeViewer(0.5, 0.5);
        Warmup.log("scene built: " + w.loadedEntityList.size() + " entities (" + count + " mobs and objects), "
                + w.loadedTileEntityList.size() + " block entities");
    }

    static void effects(EntityPlayerMP p) {
        p.addPotionEffect(new PotionEffect(Potion.resistance.id, 1000000, 4, true, false));
        p.addPotionEffect(new PotionEffect(Potion.fireResistance.id, 1000000, 0, true, false));
        p.addPotionEffect(new PotionEffect(Potion.waterBreathing.id, 1000000, 0, true, false));
        p.addPotionEffect(new PotionEffect(Potion.regeneration.id, 1000000, 0, true, false));
        p.addPotionEffect(new PotionEffect(Potion.moveSpeed.id, 1000000, 1));
    }

    static void placeViewer(double x, double z) {
        EntityPlayerMP viewer = viewer();
        if (viewer == null) return;
        boolean pool = Math.abs(z - (POOL_Z + 0.5)) < 0.1;
        double y = pool ? FLOOR - 1.5 : FLOOR + 1;
        viewer.playerNetServerHandler.setPlayerLocation(x, y, z, viewer.rotationYaw, viewer.rotationPitch);
    }

    static void setBlock(WorldServer w, int x, int y, int z, Block block, int meta, int flags) {
        w.setBlockState(new BlockPos(x, y, z), block.getStateFromMeta(meta), flags);
    }

    private static void pool(WorldServer w, int cx, Block liquid) {
        for (int x = cx - 1; x <= cx + 1; x++)
            for (int z = POOL_Z - 1; z <= POOL_Z + 1; z++)
                for (int y = FLOOR - 3; y <= FLOOR; y++) setBlock(w, x, y, z, y == FLOOR - 3 ? Blocks.stone : liquid, 0, 2);
    }

    /**
     * Places every block in its default state on a grid behind the scene.
     */
    private static void blocks(WorldServer w) {
        int index = 0;
        for (int id = 1; id < 4096; id++) {
            Block block = Block.getBlockById(id);
            if (block == null || block == Blocks.air || block == Blocks.flowing_water || block == Blocks.flowing_lava
                    || block == Blocks.water || block == Blocks.lava || block == Blocks.fire || block == Blocks.portal
                    || block == Blocks.piston_extension || block == Blocks.piston_head) continue;
            if (Block.getIdFromBlock(block) != id) continue;
            int x = -30 + (index % 30) * 2, z = -26 - (index / 30) * 2;
            index++;
            setBlock(w, x, FLOOR + 1, z, block, 0, 2);
        }
        // the portal, fire and liquids would spread or break on the grid, so they get their own frames
        for (int y = FLOOR + 1; y <= FLOOR + 5; y++)
            for (int x = 10; x <= 13; x++) setBlock(w, x, y, -18, Blocks.obsidian, 0, 2);
        for (int y = FLOOR + 2; y <= FLOOR + 4; y++)
            for (int x = 11; x <= 12; x++) setBlock(w, x, y, -18, Blocks.portal, 0, 2);
        setBlock(w, -12, FLOOR + 1, -18, Blocks.netherrack, 0, 2);
        setBlock(w, -12, FLOOR + 2, -18, Blocks.fire, 0, 2);
    }

    private static void tile(WorldServer w, int x, int y, int z, Block block, int meta, NBTTagCompound extra) {
        setBlock(w, x, y, z, block, meta, 2);
        if (extra == null) return;
        TileEntity tile = w.getTileEntity(new BlockPos(x, y, z));
        if (tile == null) return;
        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);
        for (Object key : extra.getKeySet()) tag.setTag((String) key, extra.getTag((String) key));
        tile.readFromNBT(tag);
        tile.markDirty();
        w.markBlockForUpdate(new BlockPos(x, y, z));
    }

    /**
     * Places chests (single, double, trapped, ender), signs, skulls, a beacon, an enchanting table, an end portal, a
     * spawner and pots.
     */
    private static void blockEntities(WorldServer w) {
        int y = FLOOR + 1, z = 18;
        tile(w, -8, y, z, Blocks.chest, 2, null);
        tile(w, -7, y, z, Blocks.chest, 2, null);
        tile(w, -5, y, z, Blocks.trapped_chest, 2, null);
        tile(w, -3, y, z, Blocks.ender_chest, 2, null);
        NBTTagCompound text = new NBTTagCompound();
        text.setString("Text1", "§lSapphire");
        text.setString("Text2", "warm-up");
        text.setString("Text3", "§csign");
        text.setString("Text4", "éüß中");
        tile(w, -1, y, z, Blocks.standing_sign, 8, text);
        setBlock(w, 1, y, z + 1, Blocks.stone, 0, 2);
        tile(w, 1, y, z, Blocks.wall_sign, 2, text);
        for (int type = 0; type < 5; type++) {
            NBTTagCompound skull = new NBTTagCompound();
            skull.setByte("SkullType", (byte) type);
            skull.setByte("Rot", (byte) (type * 3));
            tile(w, 3 + type, y, z, Blocks.skull, 1, skull);
        }
        tile(w, 9, y, z, Blocks.enchanting_table, 0, null);
        tile(w, 11, y, z, Blocks.mob_spawner, 0, null);
        NBTTagCompound pot = new NBTTagCompound();
        pot.setInteger("Item", Block.getIdFromBlock(Blocks.red_flower));
        pot.setInteger("Data", 0);
        tile(w, 13, y, z, Blocks.flower_pot, 0, pot);
        tile(w, 15, y, z, Blocks.brewing_stand, 0, null);
        tile(w, 17, y, z, Blocks.anvil, 0, null);
        NBTTagCompound banner = new NBTTagCompound();
        banner.setInteger("Base", 4);
        NBTTagList patterns = new NBTTagList();
        for (String pattern : new String[] {"bri", "cre", "gra"}) {
            NBTTagCompound layer = new NBTTagCompound();
            layer.setString("Pattern", pattern);
            layer.setInteger("Color", 14);
            patterns.appendTag(layer);
        }
        banner.setTag("Patterns", patterns);
        tile(w, -10, y, z, Blocks.standing_banner, 8, banner);
        tile(w, -10, y, z - 4, Blocks.standing_banner, 0, null);
        // the end portal's own renderer, open to the sky
        for (int x = -14; x <= -12; x++) tile(w, x, FLOOR, z, Blocks.end_portal, 0, null);
        // a beacon on a full first level, whose beam reaches the sky
        for (int x = 19; x <= 21; x++)
            for (int dz = -1; dz <= 1; dz++) setBlock(w, x, y, z + dz, Blocks.iron_block, 0, 2);
        tile(w, 20, y + 1, z, Blocks.beacon, 0, null);
    }

    /**
     * Builds a wall with item frames (an item, a block, a map) and paintings.
     */
    private static void hanging(WorldServer w, EntityPlayerMP viewer) {
        int wall = 22;
        for (int z = -8; z <= 8; z++)
            for (int y = FLOOR + 1; y <= FLOOR + 6; y++) setBlock(w, wall, y, z, Blocks.stonebrick, 0, 2);
        ItemStack map = Items.map.onItemRightClick(new ItemStack(Items.map), w, viewer);
        viewer.inventory.mainInventory[8] = map;
        ItemStack[] shown = {map.copy(), enchantedSword(), new ItemStack(Blocks.glass), new ItemStack(Items.compass), new ItemStack(Blocks.chest)};
        for (int i = 0; i < shown.length; i++) {
            EntityItemFrame frame = new EntityItemFrame(w, new BlockPos(wall, FLOOR + 2, -6 + i * 2), EnumFacing.WEST);
            frame.setDisplayedItem(shown[i]);
            w.spawnEntityInWorld(frame);
        }
        for (int i = 0; i < 3; i++) w.spawnEntityInWorld(new EntityPainting(w, new BlockPos(wall, FLOOR + 4 + (i % 2), -6 + i * 5), EnumFacing.WEST));
    }

    static ItemStack enchantedSword() {
        ItemStack sword = new ItemStack(Items.diamond_sword);
        sword.addEnchantment(Enchantment.sharpness, 5);
        sword.addEnchantment(Enchantment.fireAspect, 2);
        return sword;
    }

    /**
     * Spawns every entity type the game registers on a ring, and the variants with their own models or layers.
     */
    @SuppressWarnings("unchecked")
    private static int mobs(WorldServer w) {
        List<Entity> made = new ArrayList<Entity>();
        for (int id = 1; id < 256; id++) {
            String name = EntityList.getStringFromID(id);
            if (name == null) continue;
            if (name.equals("Item") || name.equals("Painting") || name.equals("ItemFrame") || name.equals("LeashKnot")
                    || name.equals("FallingSand") || name.equals("Mob") || name.equals("Monster")) continue;
            Entity e = EntityList.createEntityByName(name, w);
            if (e != null) made.add(e);
        }
        String[][] variants = {{"Creeper", "powered", "1"}, {"Skeleton", "SkeletonType", "1"}, {"Zombie", "IsBaby", "1"},
                {"Zombie", "IsVillager", "1"}, {"Slime", "Size", "3"}, {"LavaSlime", "Size", "3"}, {"EntityHorse", "Type", "1"},
                {"EntityHorse", "Type", "2"}, {"EntityHorse", "Type", "3"}, {"EntityHorse", "Type", "4"}, {"EntityHorse", "Saddle", "1"},
                {"Sheep", "Color", "11"}, {"Sheep", "Sheared", "1"}, {"Wolf", "Angry", "1"}, {"Wolf", "Owner", "Player"},
                {"Ozelot", "CatType", "2"}, {"Villager", "Profession", "1"}, {"Villager", "Profession", "2"}, {"Villager", "Profession", "3"},
                {"Villager", "Profession", "4"}, {"Pig", "Saddle", "1"}, {"Enderman", "carried", "2"}, {"Cow", "Age", "-24000"},
                {"Chicken", "Age", "-24000"}, {"PigZombie", "IsBaby", "1"}, {"Bat", "BatFlags", "1"}, {"Guardian", "Elder", "1"},
                {"Rabbit", "RabbitType", "99"}, {"Rabbit", "RabbitType", "3"}, {"ArmorStand", "ShowArms", "1"}};
        for (String[] v : variants) {
            Entity e = EntityList.createEntityByName(v[0], w);
            if (e == null) continue;
            NBTTagCompound tag = new NBTTagCompound();
            e.writeToNBT(tag);
            if (v[1].equals("Owner")) tag.setString(v[1], v[2]);
            else tag.setInteger(v[1], Integer.parseInt(v[2]));
            if (v[1].equals("Type") || v[1].equals("SkeletonType") || v[1].equals("IsBaby") || v[1].equals("IsVillager") || v[1].equals("powered")
                    || v[1].equals("Saddle") || v[1].equals("Elder") || v[1].equals("ShowArms") || v[1].equals("Sheared") || v[1].equals("Angry") || v[1].equals("BatFlags") || v[1].equals("Color"))
                tag.setByte(v[1], Byte.parseByte(v[2]));
            if (v[1].equals("carried")) tag.setShort(v[1], Short.parseShort(v[2]));
            e.readFromNBT(tag);
            made.add(e);
        }
        int index = 0;
        for (Entity e : made) {
            boolean big = e instanceof net.minecraft.entity.boss.EntityDragon || e instanceof net.minecraft.entity.monster.EntityGiantZombie
                    || e instanceof net.minecraft.entity.monster.EntityGhast;
            double angle = index * 2.39996;
            double radius = big ? 24 + (index % 2) * 4 : 9 + (index % 3) * 2.5;
            double x = 0.5 + Math.cos(angle) * radius, z = 0.5 + Math.sin(angle) * radius;
            double y = FLOOR + 1 + (big ? 3 : 0);
            e.setLocationAndAngles(x, y, z, (float) (angle * 57.29578 + 90), 0f);
            if (e instanceof EntityLiving) {
                EntityLiving living = (EntityLiving) e;
                if (!(e instanceof net.minecraft.entity.passive.EntityHorse) && !(e instanceof net.minecraft.entity.passive.EntitySheep))
                    living.onInitialSpawn(w.getDifficultyForLocation(new BlockPos(e)), null);
                living.enablePersistence();
                if (index % 4 == 0) {
                    living.setCustomNameTag("§e" + EntityList.getEntityString(e));
                    living.setAlwaysRenderNameTag(true);
                }
                if (index % 7 == 3) living.addPotionEffect(new PotionEffect(Potion.invisibility.id, 1000000, 0));
            }
            if (e instanceof EntityTNTPrimed) ((EntityTNTPrimed) e).fuse = 1000000;
            w.spawnEntityInWorld(e);
            placed.add(e);
            slots.add(new double[] {x, y, z, angle * 57.29578 + 90});
            index++;
        }
        return made.size();
    }

    /**
     * Spawns ten players with each armor material, the usual items in hand, a tab list and teams.
     */
    private static void players(WorldServer w, EntityPlayerMP viewer) {
        Item[][] sets = {
                {Items.leather_boots, Items.leather_leggings, Items.leather_chestplate, Items.leather_helmet},
                {Items.chainmail_boots, Items.chainmail_leggings, Items.chainmail_chestplate, Items.chainmail_helmet},
                {Items.iron_boots, Items.iron_leggings, Items.iron_chestplate, Items.iron_helmet},
                {Items.golden_boots, Items.golden_leggings, Items.golden_chestplate, Items.golden_helmet},
                {Items.diamond_boots, Items.diamond_leggings, Items.diamond_chestplate, Items.diamond_helmet}};
        ItemStack[] hands = {enchantedSword(), new ItemStack(Items.bow), new ItemStack(Items.fishing_rod), new ItemStack(Items.potionitem, 1, 16421),
                new ItemStack(Blocks.stone), Warmup.enchanted(new ItemStack(Items.diamond_pickaxe)), new ItemStack(Items.golden_apple),
                new ItemStack(Blocks.torch), new ItemStack(Items.skull, 1, 4), new ItemStack(Blocks.chest)};
        for (int i = 0; i < 10; i++) {
            String name = i == 0 ? "Opponent" : "Player" + i;
            GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("sapphirewarmup:" + name).getBytes()), name);
            EntityPlayerMP p = new EntityPlayerMP(server, w, profile, new ItemInWorldManager(w));
            new NetHandlerPlayServer(server, new NetworkManager(net.minecraft.network.EnumPacketDirection.SERVERBOUND), p) {
                @Override public void sendPacket(Packet packet) {}
            };
            boolean enchanted = i >= 5;
            for (int slot = 0; slot < 4; slot++) {
                ItemStack piece = new ItemStack(sets[i % 5][slot]);
                if (enchanted) piece.addEnchantment(Enchantment.protection, 4);
                if (i % 5 == 0 && i == 5) {
                    NBTTagCompound display = new NBTTagCompound();
                    display.setInteger("color", 0x3366CC);
                    NBTTagCompound tag = piece.hasTagCompound() ? piece.getTagCompound() : new NBTTagCompound();
                    tag.setTag("display", display);
                    piece.setTagCompound(tag);
                }
                p.inventory.armorInventory[slot] = piece;
            }
            p.inventory.mainInventory[p.inventory.currentItem] = hands[i].copy();
            p.addPotionEffect(new PotionEffect(Potion.fireResistance.id, 1000000, 0));
            if (i == 7) p.setSneaking(true);
            double angle = Math.PI / 2 + (i - 4.5) * 0.35;
            double x = i == 0 ? 0.5 : 0.5 + Math.cos(angle) * 6, z = i == 0 ? 3.0 : 0.5 + Math.sin(angle) * 6;
            p.setLocationAndAngles(x, FLOOR + 1, z, 180f, 0f);
            viewer.playerNetServerHandler.sendPacket(new S38PacketPlayerListItem(S38PacketPlayerListItem.Action.ADD_PLAYER, p));
            w.spawnEntityInWorld(p);
            fakes.add(p);
        }

        // the opponent holds a sword, so player 2 casts the fishing line
        EntityPlayerMP angler = fakes.get(2);
        w.spawnEntityInWorld(new EntityFishHook(w, angler));
    }

    static void scoreboard() {
        for (String c : new String[] {"scoreboard objectives add warmup dummy §b§lSapphire", "scoreboard objectives setdisplay sidebar warmup",
                "scoreboard objectives add hp health", "scoreboard objectives setdisplay belowName hp", "scoreboard objectives setdisplay list hp",
                "scoreboard teams add red", "scoreboard teams option red color red", "scoreboard teams add blue",
                "scoreboard teams option blue color aqua", "scoreboard teams join red Opponent Player1 Player2",
                "scoreboard teams join blue Player3 Player4"})
            command(c);
        String[] lines = {"Kills", "Deaths", "§aOnline", "§eStreak", "§csapphireclient.com"};
        for (int i = 0; i < lines.length; i++) command("scoreboard players set " + lines[i].replace(' ', '_') + " warmup " + (i * 7));
    }

    private static void groundItems(WorldServer w) {
        ItemStack[] stacks = {enchantedSword(), new ItemStack(Blocks.stone, 64), new ItemStack(Items.diamond, 3), new ItemStack(Blocks.glass),
                new ItemStack(Items.ender_pearl, 16), new ItemStack(Blocks.chest), new ItemStack(Items.potionitem, 1, 16421),
                new ItemStack(Blocks.tallgrass, 1, 1), new ItemStack(Items.golden_apple, 1, 1), new ItemStack(Items.skull, 1, 1)};
        for (int i = 0; i < stacks.length; i++) {
            double a = i * Math.PI * 2 / stacks.length;
            EntityItem item = new EntityItem(w, 0.5 + Math.cos(a) * 3, FLOOR + 1.1, 0.5 + Math.sin(a) * 3, stacks[i]);
            item.motionX = item.motionY = item.motionZ = 0;
            item.setInfinitePickupDelay();
            w.spawnEntityInWorld(item);
        }
    }

    static void lightning() {
        WorldServer w = server.worldServerForDimension(0);
        double a = ticks * 0.7;
        w.addWeatherEffect(new EntityLightningBolt(w, 0.5 + Math.cos(a) * 10, FLOOR + 1, 0.5 + Math.sin(a) * 10));
    }

    static void travel(int dimension) {
        EntityPlayerMP viewer = viewer();
        if (viewer == null) return;
        if (dimension == -1) {
            // the teleporter places the player by the offset into the portal it was entered through, which is the
            // scene's own
            viewer.timeUntilPortal = 0;
            viewer.setPortal(new BlockPos(11, FLOOR + 2, -18));
        }
        viewer.timeUntilPortal = 1000000;
        server.getConfigurationManager().transferPlayerToDimension(viewer, dimension);
        effects(viewer);
    }

    private static void tick(WorldServer w) {
        EntityPlayerMP viewer = viewer();
        if (viewer != null) {
            viewer.setHealth(viewer.getMaxHealth());
            viewer.getFoodStats().addStats(20, 1f);
            viewer.timeUntilPortal = 1000000;
        }
        for (int i = 0; i < placed.size(); i++) {
            Entity e = placed.get(i);
            double[] s = slots.get(i);
            if (e.isDead) continue;
            e.setLocationAndAngles(s[0], s[1], s[2], (float) s[3], 0f);
            e.motionX = e.motionY = e.motionZ = 0;
            e.fallDistance = 0;
            if (e instanceof EntityTNTPrimed) ((EntityTNTPrimed) e).fuse = 1000000;
            if (e instanceof EntityLivingBase) {
                EntityLivingBase living = (EntityLivingBase) e;
                living.setHealth(living.getMaxHealth());
                living.rotationYawHead = (float) s[3];
                // hurt tint and fire on some of them, in turns
                if ((ticks + i * 7) % 60 == 0) living.attackEntityFrom(DamageSource.generic, 0.01f);
                if ((ticks + i * 11) % 200 == 0 && i % 3 == 0) living.setFire(3);
            }
        }
        for (int i = 0; i < fakes.size(); i++) {
            EntityPlayerMP p = fakes.get(i);
            p.onUpdateEntity();
            p.motionX = p.motionY = p.motionZ = 0;
            p.fallDistance = 0;
            p.setHealth(20f);
            if ((ticks + i * 5) % 15 == 0) p.swingItem();
            if ((ticks + i * 13) % 80 == 0) p.attackEntityFrom(DamageSource.generic, 0.5f);
            if (i == 4 && ticks % 200 < 100) p.setFire(2);
        }
        if (fight && viewer != null && w == viewer.worldObj) fightTick(w, viewer, ticks);
        while (!shortLived.isEmpty() && ticks - bornAt.get(0) >= 80) {
            shortLived.remove(0).setDead();
            bornAt.remove(0);
        }
    }

    /**
     * Runs a fight with the opponent two blocks ahead: hits both ways, crits, fire, splash potions, arrows, XP and
     * fireworks.
     */
    private static void fightTick(WorldServer w, EntityPlayerMP viewer, int t) {
        EntityPlayerMP p = fakes.get(0);
        double z = viewer.posZ + 2.4 + 0.4 * Math.sin(t * 0.07), x = viewer.posX + 0.5 * Math.sin(t * 0.05);
        p.setPositionAndRotation(x, viewer.posY, z, 180f, 4f);
        p.rotationYawHead = 180f;
        if (t % 10 == 0) {
            p.swingItem();
            w.setEntityState(viewer, (byte) 2);
            if ((t / 10) % 2 == 0) p.onCriticalHit(viewer);
            else p.onEnchantmentCritical(viewer);
            if ((t / 10) % 4 == 0) viewer.setFire(2);
        }
        if (t % 10 == 5) {
            p.attackEntityFrom(DamageSource.causePlayerDamage(viewer), 1f);
            if ((t / 10) % 2 == 0) viewer.onCriticalHit(p);
            else viewer.onEnchantmentCritical(p);
            p.setFire(2);
        }
        if (t % 30 == 15) {
            EntityPotion potion = new EntityPotion(w, p.posX, p.posY + 3.5, p.posZ, new ItemStack(Items.potionitem, 1, t % 60 == 15 ? 16421 : 16388));
            potion.motionX = potion.motionZ = 0;
            potion.motionY = -0.2;
            spawnShort(w, potion, t);
        }
        if (t % 20 == 0) spawnShort(w, new EntityArrow(w, fakes.get(1), viewer, 1.6f, 0f), t);
        if (t % 25 == 0) spawnShort(w, new EntityXPOrb(w, viewer.posX + 1, viewer.posY + 0.5, viewer.posZ + 1, 7), t);
        if (t % 40 == 0) {
            ItemStack rocket = new ItemStack(Items.fireworks);
            NBTTagCompound explosion = new NBTTagCompound();
            explosion.setByte("Type", (byte) ((t / 40) % 5));
            explosion.setByte("Flicker", (byte) 1);
            explosion.setByte("Trail", (byte) 1);
            explosion.setIntArray("Colors", new int[] {0xFF3333, 0x33CCFF});
            explosion.setIntArray("FadeColors", new int[] {0xFFFFFF});
            NBTTagList explosions = new NBTTagList();
            explosions.appendTag(explosion);
            NBTTagCompound fireworks = new NBTTagCompound();
            fireworks.setTag("Explosions", explosions);
            fireworks.setByte("Flight", (byte) 0);
            NBTTagCompound tag = new NBTTagCompound();
            tag.setTag("Fireworks", fireworks);
            rocket.setTagCompound(tag);
            spawnShort(w, new EntityFireworkRocket(w, viewer.posX + 3, viewer.posY, viewer.posZ + 6, rocket), t);
        }
        if (t % 100 == 1 && viewer.fishEntity == null) w.spawnEntityInWorld(new EntityFishHook(w, viewer));
    }

    private static void spawnShort(WorldServer w, Entity e, int t) {
        w.spawnEntityInWorld(e);
        shortLived.add(e);
        bornAt.add(t);
    }
}
