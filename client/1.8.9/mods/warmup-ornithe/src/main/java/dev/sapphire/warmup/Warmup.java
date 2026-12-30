package dev.sapphire.warmup;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMerchant;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.gui.GuiVideoSettings;
import net.minecraft.client.gui.inventory.GuiBeacon;
import net.minecraft.client.gui.inventory.GuiBrewingStand;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiCrafting;
import net.minecraft.client.gui.inventory.GuiDispenser;
import net.minecraft.client.gui.inventory.GuiEditSign;
import net.minecraft.client.gui.inventory.GuiFurnace;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.gui.GuiEnchantment;
import net.minecraft.client.gui.GuiHopper;
import net.minecraft.client.gui.GuiRepair;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.IMerchant;
import net.minecraft.entity.NpcMerchant;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.tileentity.TileEntityBeacon;
import net.minecraft.tileentity.TileEntityBrewingStand;
import net.minecraft.tileentity.TileEntityDispenser;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;

/**
 * The launcher's warm-up run (-Dsapphire.warmup=true, always windowless).
 *
 * <p>The game draws every state that players meet in a temporary world, so that the renderer compiles every pipeline and
 * the class list fills before play. Progress goes to stdout as "[warmup] step i/n label", then "[warmup] done" right
 * before a clean shutdown.
 */
public final class Warmup {
    public static final boolean ON = Boolean.getBoolean("sapphire.warmup");
    static final String WORLD = "sapphire-warmup";

    /**
     * The names of the phases, where the first is loading the world.
     */
    static final String[] PHASES = {"Loading a world", "Mobs, players and blocks", "Sky through the day", "Rain, snow and lightning",
            "Fighting", "Third person", "Particles", "Overlays", "Screens", "The Nether", "The End"};
    static final double[] SECONDS = {0, 9, 7, 6, 9, 5, 4, 7, 0, 5, 6};
    static final int STEPS = PHASES.length + 1;

    static final ConcurrentLinkedQueue<Runnable> serverTasks = new ConcurrentLinkedQueue<Runnable>();
    static volatile int phase = -1;
    static volatile boolean sceneBuilt;
    private static long phaseStart, startedAt;
    private static int clientTicks, screenIndex = -1;
    private static boolean launched, finished;
    private static List<ItemStack> held;
    private static List<GuiScreen> screens;

    private Warmup() {
    }

    static void start() {
        startedAt = System.nanoTime();
        step(0, "Starting");
        Thread watchdog = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(300_000L);
                } catch (InterruptedException e) {
                    return;
                }
                if (!finished) {
                    System.out.println("[warmup] failed timed out in phase " + phase);
                    System.out.flush();
                    Runtime.getRuntime().halt(3);
                }
            }
        }, "Sapphire warm-up watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    static void step(int index, String label) {
        System.out.println("[warmup] step " + index + "/" + STEPS + " " + label);
        System.out.flush();
    }

    static void log(String text) {
        System.out.println("[warmup] " + text);
    }

    static double phaseSeconds() {
        return (System.nanoTime() - phaseStart) / 1e9;
    }

    /**
     * Invoked on the client thread every client tick.
     */
    public static void clientTick() {
        if (!ON || finished) return;
        Minecraft mc = Minecraft.getMinecraft();
        clientTicks++;
        try {
            if (!launched && mc.theWorld == null && mc.currentScreen != null && clientTicks > 20) {
                launched = true;
                phase = 0;
                phaseStart = System.nanoTime();
                step(1, PHASES[0]);
                mc.getSaveLoader().flushCache();
                mc.getSaveLoader().deleteWorldDirectory(WORLD);
                WorldSettings settings = new WorldSettings(20261204L, WorldSettings.getGameTypeById(0), false, false, WorldType.FLAT);
                settings.enableCommands();
                settings.setWorldName("3;minecraft:bedrock,3*minecraft:stone,minecraft:grass;1;");
                mc.launchIntegratedServer(WORLD, WORLD, settings);
                return;
            }
            if (phase < 0) return;
            if (mc.theWorld == null || mc.thePlayer == null || !sceneBuilt) {
                if (phase > 0 && phase != 9 && phase != 10 && phaseSeconds() > 10) fail("the world closed in phase " + PHASES[phase]);
                else if (phaseSeconds() > 120) fail("the world did not load");
                return;
            }
            if (phase == 0) next(mc);
            run(mc);
        } catch (Throwable error) {
            log("phase " + phase + " failed: " + error);
            error.printStackTrace();
            try {
                next(mc);
            } catch (Throwable again) {
                fail(String.valueOf(again));
            }
        }
    }

    private static void fail(String reason) {
        finished = true;
        System.out.println("[warmup] failed " + reason);
        System.out.flush();
        Minecraft.getMinecraft().shutdown();
    }

    private static void next(Minecraft mc) {
        cleanUp(mc);
        phase++;
        phaseStart = System.nanoTime();
        if (phase >= PHASES.length) {
            finish(mc);
            return;
        }
        step(phase + 1, PHASES[phase]);
        enter(mc);
    }

    private static void finish(Minecraft mc) {
        finished = true;
        mc.displayGuiScreen(null);
        int classes = ClassRecorder.record(mc.mcDataDir);
        log("recorded " + classes + " classes in " + ClassRecorder.listFile(mc.mcDataDir));
        log(String.format(java.util.Locale.ROOT, "scene finished in %.1f s", (System.nanoTime() - startedAt) / 1e9));
        // the pipeline cache is written as the renderer shuts down, and the launcher needs exit code 0 after this line
        System.out.println("[warmup] done");
        System.out.flush();
        mc.shutdown();
    }

    private static void enter(final Minecraft mc) {
        EntityPlayerSP player = mc.thePlayer;
        switch (phase) {
            case 1:
                server(new Runnable() { public void run() { WarmupScene.command("time set 6000"); } });
                break;
            case 3:
                snowBiomes(mc);
                server(new Runnable() { public void run() { WarmupScene.command("weather thunder 1000"); } });
                break;
            case 4:
                held = heldItems();
                server(new Runnable() { public void run() { WarmupScene.fight = true; WarmupScene.command("weather clear 1000"); } });
                break;
            case 5:
                armourUp(player);
                break;
            case 7:
                server(new Runnable() { public void run() { WarmupScene.fight = false; } });
                break;
            case 8:
                screens = screens(mc);
                screenIndex = -1;
                server(new Runnable() { public void run() { WarmupScene.scoreboard(); } });
                break;
            case 9:
                server(new Runnable() { public void run() { WarmupScene.travel(-1); } });
                break;
            case 10:
                server(new Runnable() { public void run() { WarmupScene.travel(1); } });
                break;
            default:
                break;
        }
    }

    private static void cleanUp(Minecraft mc) {
        if (mc.thePlayer == null) return;
        mc.gameSettings.thirdPersonView = 0;
        mc.thePlayer.clearItemInUse();
        if (phase == 7) {
            mc.thePlayer.timeInPortal = mc.thePlayer.prevTimeInPortal = 0f;
            mc.thePlayer.inventory.armorInventory[3] = null;
            for (int i = 0; i < 10; i++) mc.renderGlobal.sendBlockBreakProgress(-7 - i, new net.minecraft.util.BlockPos(i - 5, WarmupScene.FLOOR + 1, -3), -1);
            server(new Runnable() { public void run() { WarmupScene.placeViewer(0.5, 0.5); } });
        }
        if (phase == 8) {
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindPlayerList.getKeyCode(), false);
            mc.playerController.setGameType(WorldSettings.getGameTypeById(0));
            mc.displayGuiScreen(null);
        }
    }

    private static void run(Minecraft mc) {
        EntityPlayerSP player = mc.thePlayer;
        double t = phaseSeconds();
        switch (phase) {
            case 2: {
                // dusk, night with stars and moon, sunrise and day, 1.2 s each
                final int[] times = {11800, 12800, 14000, 18000, 22800, 23500, 1000};
                final int index = Math.min(times.length - 1, (int) (t / 1.0));
                if (clientTicks % 10 == 0) server(new Runnable() { public void run() { WarmupScene.command("time set " + times[index]); } });
                break;
            }
            case 3:
                if (clientTicks % 30 == 0) server(new Runnable() { public void run() { WarmupScene.lightning(); } });
                break;
            case 4:
            case 5: {
                // every held item for a quarter of a second, with its use animation (bow pull, eating, blocking)
                int index = (int) (t * 4) % held.size();
                ItemStack stack = held.get(index);
                if (player.inventory.mainInventory[0] != stack) {
                    player.clearItemInUse();
                    player.inventory.currentItem = 0;
                    player.inventory.mainInventory[0] = stack;
                    if (stack != null && stack.getMaxItemUseDuration() > 0 && index % 2 == 0) player.setItemInUse(stack, stack.getMaxItemUseDuration());
                }
                if (clientTicks % 6 == 0) player.swingItem();
                if (phase == 5) mc.gameSettings.thirdPersonView = t < SECONDS[5] / 2 ? 1 : 2;
                if (phase == 4 && t > SECONDS[4] - 1.5) {
                    // the map in hand, whose data the server keeps in the last hotbar slot
                    player.inventory.currentItem = 8;
                }
                break;
            }
            case 6:
                Particles.spawnAll(mc, clientTicks);
                break;
            case 7: {
                // block breaking stages, then underwater, in lava, in a portal and with a pumpkin on the head
                for (int i = 0; i < 10; i++) mc.renderGlobal.sendBlockBreakProgress(-7 - i, new net.minecraft.util.BlockPos(i - 5, WarmupScene.FLOOR + 1, -3), i);
                if (t < 1.5) break;
                if (t < 3) {
                    if (clientTicks % 20 == 0) server(new Runnable() { public void run() { WarmupScene.placeViewer(WarmupScene.WATER_X + 0.5, WarmupScene.POOL_Z + 0.5); } });
                } else if (t < 4.5) {
                    if (clientTicks % 20 == 0) server(new Runnable() { public void run() { WarmupScene.placeViewer(WarmupScene.LAVA_X + 0.5, WarmupScene.POOL_Z + 0.5); } });
                } else {
                    if (clientTicks % 20 == 0) server(new Runnable() { public void run() { WarmupScene.placeViewer(0.5, 0.5); } });
                    player.timeInPortal = player.prevTimeInPortal = 0.9f;
                    player.inventory.armorInventory[3] = t > 6 ? new ItemStack(Blocks.pumpkin) : null;
                }
                break;
            }
            case 8:
                if (screenIndex < 0 || clientTicks % 8 == 0) {
                    screenIndex++;
                    if (screenIndex >= screens.size()) {
                        next(mc);
                        return;
                    }
                    GuiScreen screen = screens.get(screenIndex);
                    boolean creative = screen instanceof GuiContainerCreative;
                    mc.playerController.setGameType(creative ? WorldSettings.getGameTypeById(1) : WorldSettings.getGameTypeById(0));
                    mc.displayGuiScreen(screen);
                    // the tab list over the in-game screen while the chat is up
                    KeyBinding.setKeyBindState(mc.gameSettings.keyBindPlayerList.getKeyCode(), screen instanceof GuiChat);
                }
                return;
            default:
                break;
        }
        if (mc.currentScreen != null && phase != 8) mc.displayGuiScreen(null);
        if (SECONDS[phase] > 0 && t > SECONDS[phase]) next(mc);
    }

    /**
     * Turns the camera so that every side of the scene is drawn.
     *
     * <p>Invoked on the client thread at the start of every frame.
     */
    public static void frame() {
        if (!ON || phase < 1 || finished || phase == 8) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;
        double t = phaseSeconds();
        float yaw, pitch;
        if (phase == 4) {
            // the opponent stays in front, and the camera sways a little
            yaw = (float) (20 * Math.sin(t * 1.3));
            pitch = (float) (8 + 6 * Math.sin(t * 0.9));
        } else if (phase == 2) {
            yaw = (float) (t * 50);
            pitch = (float) (-50 + 25 * Math.sin(t));
        } else {
            double turn = SECONDS[phase] > 0 ? SECONDS[phase] : 5;
            yaw = (float) (t / turn * 720.0 % 360.0);
            pitch = (float) (20 * Math.sin(t * 2.1) + (phase == 1 ? 10 : 0));
        }
        mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = yaw;
        mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = pitch;
        mc.thePlayer.rotationYawHead = mc.thePlayer.prevRotationYawHead = yaw;
    }

    static void server(Runnable task) {
        serverTasks.add(task);
    }

    /**
     * Makes snow fall on the client's columns west of the scene (ice plains), and rain elsewhere.
     */
    private static void snowBiomes(Minecraft mc) {
        int cx = ((int) Math.floor(mc.thePlayer.posX)) >> 4, cz = ((int) Math.floor(mc.thePlayer.posZ)) >> 4;
        for (int x = cx - 8; x < cx; x++)
            for (int z = cz - 8; z <= cz + 8; z++) {
                Chunk chunk = mc.theWorld.getChunkFromChunkCoords(x, z);
                byte[] biomes = chunk.getBiomeArray();
                java.util.Arrays.fill(biomes, (byte) 12);
            }
    }

    private static void armourUp(EntityPlayerSP player) {
        Item[] set = {Items.diamond_boots, Items.diamond_leggings, Items.diamond_chestplate, Items.diamond_helmet};
        for (int slot = 0; slot < 4; slot++) player.inventory.armorInventory[slot] = enchanted(new ItemStack(set[slot]));
    }

    static ItemStack enchanted(ItemStack stack) {
        stack.addEnchantment(Enchantment.unbreaking, 3);
        return stack;
    }

    static List<ItemStack> heldItems() {
        List<ItemStack> list = new ArrayList<ItemStack>();
        ItemStack sword = new ItemStack(Items.diamond_sword);
        sword.addEnchantment(Enchantment.sharpness, 5);
        list.add(sword);
        list.add(new ItemStack(Items.iron_sword));
        list.add(new ItemStack(Items.bow));
        list.add(enchanted(new ItemStack(Items.bow)));
        list.add(new ItemStack(Items.fishing_rod));
        list.add(new ItemStack(Items.potionitem, 1, 8197));
        list.add(new ItemStack(Items.potionitem, 1, 16421));
        list.add(new ItemStack(Items.golden_apple));
        list.add(new ItemStack(Items.golden_apple, 1, 1));
        list.add(new ItemStack(Items.cooked_beef));
        list.add(new ItemStack(Items.ender_pearl));
        list.add(new ItemStack(Items.snowball));
        list.add(new ItemStack(Items.compass));
        list.add(new ItemStack(Items.clock));
        list.add(new ItemStack(Items.flint_and_steel));
        list.add(new ItemStack(Items.water_bucket));
        list.add(new ItemStack(Items.lava_bucket));
        list.add(enchanted(new ItemStack(Items.diamond_pickaxe)));
        list.add(new ItemStack(Items.iron_axe));
        list.add(new ItemStack(Items.golden_shovel));
        list.add(new ItemStack(Items.stone_hoe));
        list.add(new ItemStack(Items.shears));
        list.add(new ItemStack(Items.carrot_on_a_stick));
        list.add(new ItemStack(Items.enchanted_book));
        list.add(new ItemStack(Items.skull, 1, 3));
        list.add(new ItemStack(Items.skull, 1, 1));
        list.add(new ItemStack(Items.sign));
        list.add(new ItemStack(Items.bed));
        list.add(new ItemStack(Items.cake));
        list.add(new ItemStack(Items.leather_chestplate));
        list.add(new ItemStack(Blocks.stone));
        list.add(new ItemStack(Blocks.grass));
        list.add(new ItemStack(Blocks.glass));
        list.add(new ItemStack(Blocks.stained_glass, 1, 14));
        list.add(new ItemStack(Blocks.glass_pane));
        list.add(new ItemStack(Blocks.torch));
        list.add(new ItemStack(Blocks.chest));
        list.add(new ItemStack(Blocks.ender_chest));
        list.add(new ItemStack(Blocks.leaves));
        list.add(new ItemStack(Blocks.tallgrass, 1, 1));
        list.add(new ItemStack(Blocks.web));
        list.add(new ItemStack(Blocks.ice));
        list.add(new ItemStack(Blocks.tnt));
        list.add(new ItemStack(Blocks.slime_block));
        list.add(new ItemStack(Items.banner, 1, 1));
        list.add(new ItemStack(Items.armor_stand));
        list.add(new ItemStack(Blocks.barrier));
        list.add(null);
        return list;
    }

    private static List<GuiScreen> screens(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        List<GuiScreen> list = new ArrayList<GuiScreen>();
        // glyphs from every Unicode page of the font, so that each page's texture is drawn once
        StringBuilder text = new StringBuilder();
        for (int page = 1; page < 256; page++) {
            if (page >= 0xD8 && page <= 0xF8) continue;
            text.append((char) (page * 256 + 0x41));
            if (text.length() >= 48) {
                mc.ingameGUI.getChatGUI().printChatMessage(new ChatComponentText(text.toString()));
                text.setLength(0);
            }
        }
        if (text.length() > 0) mc.ingameGUI.getChatGUI().printChatMessage(new ChatComponentText(text.toString()));
        mc.ingameGUI.getChatGUI().printChatMessage(new ChatComponentText("§6[§e#1§6] §fSapphire§7: §a§lgg §r§b§oready §k### §r§m§nlines"));
        list.add(new GuiChat("/warmup"));
        list.add(new GuiInventory(p));
        list.add(new GuiContainerCreative(p));
        list.add(new GuiChest(p.inventory, new InventoryBasic("Chest", false, 54)));
        list.add(new GuiCrafting(p.inventory, mc.theWorld, new net.minecraft.util.BlockPos(0, WarmupScene.FLOOR, 0)));
        list.add(new GuiFurnace(p.inventory, new TileEntityFurnace()));
        list.add(new GuiEnchantment(p.inventory, mc.theWorld, new net.minecraft.tileentity.TileEntityEnchantmentTable()));
        list.add(new GuiRepair(p.inventory, mc.theWorld));
        list.add(new GuiBrewingStand(p.inventory, new TileEntityBrewingStand()));
        list.add(new GuiBeacon(p.inventory, new TileEntityBeacon()));
        list.add(new GuiDispenser(p.inventory, new TileEntityDispenser()));
        list.add(new GuiHopper(p.inventory, new InventoryBasic("Hopper", false, 5)));
        IMerchant merchant = new NpcMerchant(p, new ChatComponentText("Villager"));
        list.add(new GuiMerchant(p.inventory, merchant, mc.theWorld));
        ItemStack book = new ItemStack(Items.written_book);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("title", "Warm-up");
        tag.setString("author", "Sapphire");
        NBTTagList pages = new NBTTagList();
        pages.appendTag(new NBTTagString("Sapphire builds its graphics cache.\n\n§lBold §oitalic"));
        tag.setTag("pages", pages);
        book.setTagCompound(tag);
        list.add(new GuiScreenBook(p, book, false));
        // the scene's own sign, as the editor needs one that is in the world
        Object sign = mc.theWorld.getTileEntity(new net.minecraft.util.BlockPos(-1, WarmupScene.FLOOR + 1, 18));
        if (sign instanceof TileEntitySign) list.add(new GuiEditSign((TileEntitySign) sign));
        list.add(new GuiIngameMenu());
        list.add(new GuiOptions(null, mc.gameSettings));
        list.add(new GuiVideoSettings(null, mc.gameSettings));
        list.add(new GuiControls(null, mc.gameSettings));
        GuiScreen menu = modScreen("dev.sui.gui.ModuleMenu");
        if (menu != null) {
            list.add(menu);
            list.add(modScreen("dev.sui.gui.ModuleMenu"));
        }
        list.add(new GuiChat(""));
        return list;
    }

    private static GuiScreen modScreen(String name) {
        try {
            return (GuiScreen) Class.forName(name).getConstructor().newInstance();
        } catch (Throwable error) {
            log("no " + name + ": " + error);
            return null;
        }
    }
}
