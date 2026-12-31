package dev.fastpacks.gui;

import dev.sapphire.desktop.LinuxOpener;
import dev.sapphire.text.T;
import dev.fastpacks.pack.ExtraPacks;
import dev.fastpacks.pack.FolderView;
import dev.fastpacks.pack.NestedPacks;
import java.io.File;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiResourcePackAvailable;
import net.minecraft.client.gui.GuiResourcePackSelected;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.ResourcePackListEntry;
import net.minecraft.client.resources.ResourcePackListEntryFound;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/**
 * The resource pack screen, with Minecraft's two lists on dark panels, a search box
 * under the available list, and ON/OFF switches under the selected list. Minecraft owns the lists, confirmation dialogs
 * and Done action. Folders show as rows that open them. A hovered pack's textures show on a card over the other list
 * (HoverPreviews).
 */
public final class VanillaPacks extends GuiScreenResourcePacks {
    /**
     * How a list widget is drawn: Minecraft's way, on a dark panel, or bare over the world (transparent
     * background).
     */
    public static final int PLAIN = 0, DARK = 1, CLEAR = 2;
    private static final int PANEL = 0x90000000;

    private final FastPacksConfig config;
    private List<String> pending;
    private GuiTextField search;
    private GuiResourcePackAvailable availableView;
    private GuiResourcePackSelected selectedView;
    private int availableCount;

    /**
     * The open folder below resourcepacks, which is empty at the top.
     *
     * <p>This is kept when the window is resized and dialogs close.
     */
    private String path = "";
    private final List<NimbusSwitch> switches = new ArrayList<>();
    private static boolean clipping;

    public VanillaPacks(GuiScreen parent) {
        super(parent);
        this.config = FastPacksConfig.load(Minecraft.getMinecraft().mcDataDir);
        if (ClearGlass.mode() >= 0) switches.add(new NimbusSwitch("Clear Glass", () -> ClearGlass.mode() > 0, ClearGlass::toggle));
        if (PackLists.HAS_FORMATS) switches.add(new NimbusSwitch("Show Incompatible Packs", () -> config.showIncompatible, () -> {
            config.showIncompatible = !config.showIncompatible;
            save();
            filter();
        }));
        switches.add(new NimbusSwitch("Transparent Background", () -> config.transparentBackground, () -> {
            config.transparentBackground = !config.transparentBackground;
            save();
        }));
        switches.add(new NimbusSwitch("Pack Previews", () -> config.previews, () -> {
            config.previews = !config.previews;
            save();
        }));
    }

    /**
     * Returns the pack screen if it is the open screen.
     */
    static VanillaPacks current() {
        GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        return screen instanceof VanillaPacks ? (VanillaPacks) screen : null;
    }

    boolean previews() { return config.previews; }

    private boolean clearOverWorld() { return mc.theWorld != null && config.transparentBackground; }

    /**
     * Returns how a list is drawn, which is Minecraft's way unless it is one of the two of this screen.
     */
    public static int listStyle(Object list) {
        VanillaPacks screen = current();
        if (screen == null || list == null || (list != screen.availableView && list != screen.selectedView)) return PLAIN;
        return screen.clearOverWorld() ? CLEAR : DARK;
    }

    /**
     * Cut off rows at the edges of a list.
     *
     * <p>Over the world, there are no strips of dirt to hide the ones that are scrolled out.
     */
    public static void clip(int left, int top, int right, int bottom) {
        Minecraft mc = Minecraft.getMinecraft();
        int scale = Gl.scale(mc);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(left * scale, mc.displayHeight - bottom * scale, Math.max(0, right - left) * scale, Math.max(0, bottom - top) * scale);
        clipping = true;
    }

    public static void unclip() {
        if (!clipping) return;
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        clipping = false;
    }

    public void setAvailableView(GuiResourcePackAvailable view) { availableView = view; }
    public void setSelectedView(GuiResourcePackSelected view) { selectedView = view; }
    public int selectedGap() { return PackLists.SELECTED_GAP; }

    /**
     * Returns Minecraft's selected list without the resources of mods ("Fabric"), which are added by the mod loader and
     * still apply.
     */
    public List<ResourcePackListEntry> visibleSelected(final List<ResourcePackListEntry> all) {
        return new AbstractList<ResourcePackListEntry>() {
            @Override public ResourcePackListEntry get(int index) {
                for (ResourcePackListEntry row : all) if (!hidden(row) && index-- == 0) return row;
                throw new IndexOutOfBoundsException();
            }
            @Override public int size() {
                int n = 0;
                for (ResourcePackListEntry row : all) if (!hidden(row)) n++;
                return n;
            }
        };
    }

    private static boolean hidden(ResourcePackListEntry row) {
        return row != null && row.getClass().getName().startsWith("net.ornithemc.osl.");
    }

    @Override public void initGui() {
        // 1.7.10 creates both lists again when resizing. 1.8.9 may keep them when returning from a confirmation
        if (PackLists.selected(this) != null) pending = selection();
        super.initGui();
        if (pending != null && !pending.equals(selection())) restore();
        pending = null;

        Keyboard.enableRepeatEvents(true);
        GuiTextField previous = search;
        search = PackLists.searchField(fontRendererObj, width / 2 - 204, height - 70, 200, 18);
        if (previous != null) {
            search.setText(previous.getText());
            search.setFocused(previous.isFocused());
        }
        filter();
        int x = width / 2 + 9, y = height - PackLists.OPTIONS_TOP;
        for (NimbusSwitch s : switches) {
            s.place(x, y);
            y += NimbusSwitch.HEIGHT;
        }
    }

    /**
     * The folder hint sits where Minecraft puts it. Sarcio moves it left on 1.8.9.
     */
    @Override public void drawCenteredString(FontRenderer font, String text, int x, int y, int color) {
        if (y == height - 26 && color == 0x808080) x = width / 2 - 77;
        super.drawCenteredString(font, text, x, y, color);
    }

    @Override public void drawBackground(int tint) {
        if (clearOverWorld()) drawDefaultBackground();
        else super.drawBackground(tint);
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partial) {
        // an incompatible pack that was confirmed moves after Minecraft opens this screen again
        if (PackLists.available(this).size() != availableCount) filter();
        HoverPreviews.beginFrame(mouseX, mouseY);
        super.drawScreen(mouseX, mouseY, partial);
        unclip();
        // Minecraft's lists start 32 from the top, and end 51 above the height they were given
        HoverPreviews.drawCard(new int[] {width / 2 - 204, 32, width / 2 - 4, height - 71},
            new int[] {width / 2 + 4, 32, width / 2 + 204, height - PackLists.SELECTED_GAP - 51});
        if (availableView.getList().isEmpty() && search.getText().isEmpty()) {
            drawCenteredString(fontRendererObj, T.t("§7§oNo resource packs found"), width / 2 - 100, 60, 0xFFFFFF);
        }
        search.drawTextBox();
        if (search.getText().isEmpty() && !search.isFocused()) {
            drawString(fontRendererObj, T.t("§7§oSearch..."), width / 2 - 200, height - 65, 0xFFFFFF);
        }
        if (!clearOverWorld()) {
            int top = height - PackLists.SELECTED_GAP - 51;
            Gui.drawRect(width / 2 + 4, top, width / 2 + 204, height - 51, PANEL);
        }
        for (NimbusSwitch s : switches) s.draw(mouseX, mouseY);
        Gl.white();
    }

    /**
     * Update the rows of the open folder, which are a row to go back, its folders and its packs in Minecraft's order.
     *
     * <p>A search keeps the rows of this folder with a matching word, and always the row to go back.
     */
    private void filter() {
        if (availableView == null || search == null) return;
        List<ResourcePackListEntry> available = PackLists.available(this);
        availableCount = available.size();
        // folders come from the packs below them and from the open folder on disk, so that a new empty folder is shown
        // too
        Map<String, int[]> counts = new HashMap<>();
        Set<String> folders = new HashSet<>();
        for (ResourcePackListEntry row : available) {
            if (!(row instanceof ResourcePackListEntryFound) || !listed(row)) continue;
            for (String up = parentOf(name(row)); !up.isEmpty(); up = parentOf(up)) {
                folders.add(up);
                count(counts, up)[1]++;
            }
        }
        File root = mc.getResourcePackRepository().getDirResourcepacks();
        while (!path.isEmpty() && !folders.contains(path) && !directory(root, path).isDirectory()) path = parentOf(path);
        if (!ExtraPacks.isExtraPath(path)) {
            for (File child : NestedPacks.children(directory(root, path))) {
                if (NestedPacks.isFolder(child)) folders.add(path.isEmpty() ? child.getName() : path + "/" + child.getName());
            }
        }
        for (String f : folders) for (String up = parentOf(f); !up.isEmpty(); up = parentOf(up)) count(counts, up)[0]++;

        List<String> here = new ArrayList<>();
        for (String f : folders) if (parentOf(f).equals(path)) here.add(f);
        here.sort((a, b) -> NestedPacks.NAME_ORDER.compare(nameOf(a), nameOf(b)));

        @SuppressWarnings("unchecked")
        List<ResourcePackListEntry> visible = availableView.getList();
        visible.clear();
        String query = search.getText();
        if (!path.isEmpty()) {
            String up = parentOf(path);
            visible.add(PackLists.folderRow(this, FolderView.BACK_NAME, FolderView.backLabel(path), true, () -> open(up)));
        }
        for (String f : here) {
            if (!query.isEmpty() && !FolderView.matches(nameOf(f), query)) continue;
            int[] n = counts.get(f);
            String label = FolderView.countLabel(n == null ? 0 : n[0], n == null ? 0 : n[1]);
            visible.add(PackLists.folderRow(this, nameOf(f), label, false, () -> open(f)));
        }
        for (ResourcePackListEntry row : available) {
            if (row instanceof ResourcePackListEntryFound) {
                String pack = name(row);
                if (!parentOf(pack).equals(path) || !listed(row)) continue;
                if (!query.isEmpty() && !FolderView.matches(nameOf(pack), query)) continue;
            } else if (!path.isEmpty()) continue;
            visible.add(row);
        }
    }

    /**
     * "Show Incompatible Packs" off hides packs made for another game version.
     */
    private boolean listed(ResourcePackListEntry row) {
        return config.showIncompatible || PackLists.format(row) == 1;
    }

    private void open(String folder) {
        path = folder;
        filter();
        availableView.scrollBy(-availableView.getAmountScrolled());
    }

    private static File directory(File root, String folder) {
        if (!ExtraPacks.isExtraPath(folder)) return folder.isEmpty() ? root : new File(root, folder);
        File extra = ExtraPacks.root(root);
        if (extra == null) return root;
        return folder.equals(ExtraPacks.FOLDER) ? extra : new File(extra, folder.substring(ExtraPacks.FOLDER.length() + 1));
    }

    private static int[] count(Map<String, int[]> counts, String folder) {
        int[] c = counts.get(folder);
        if (c == null) counts.put(folder, c = new int[2]);
        return c;
    }

    private static String parentOf(String p) { int i = p.lastIndexOf('/'); return i < 0 ? "" : p.substring(0, i); }
    private static String nameOf(String p) { return p.substring(p.lastIndexOf('/') + 1); }

    /**
     * Open the folder on screen in the file browser of the system.
     */
    private void openInExplorer() {
        File target = directory(mc.getResourcePackRepository().getDirResourcepacks(), path);
        Thread opener = new Thread(() -> {
            try { if (!LinuxOpener.open(target.getAbsolutePath())) java.awt.Desktop.getDesktop().open(target); }
            catch (Throwable error) {
                try { new ProcessBuilder("explorer.exe", target.getAbsolutePath()).start(); }
                catch (Throwable ignored) { dev.fastpacks.FastPacks.reportOnce("open folder", error); }
            }
        }, "FastPacks-OpenFolder");
        opener.setDaemon(true);
        opener.start();
    }

    @Override protected void keyTyped(char character, int key) {
        HoverPreviews.dismiss();
        // Escape closes first, then the box takes the key and the list follows it.
        super.keyTyped(character, key);
        if (search == null || mc.currentScreen != this) return;
        String before = search.getText();
        search.textboxKeyTyped(character, key);
        if (!before.equals(search.getText())) filter();
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        HoverPreviews.dismiss();
        super.mouseClicked(x, y, button);
        if (mc.currentScreen != this) return;
        search.mouseClicked(x, y, button);
        for (NimbusSwitch s : new ArrayList<>(switches)) {
            if (s.click(x, y, button) && mc.currentScreen != this) return;
        }
    }

    @Override public void updateScreen() {
        super.updateScreen();
        if (search != null) search.updateCursorCounter();
        HoverPreviews.tick();
    }

    @Override public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        HoverPreviews.clear();
        super.onGuiClosed();
    }

    private void save() { config.save(mc.mcDataDir); }

    private List<String> selection() {
        List<String> paths = new ArrayList<>();
        for (ResourcePackListEntry row : PackLists.selected(this))
            if (row instanceof ResourcePackListEntryFound) paths.add(name(row));
        return paths;
    }

    private static String name(ResourcePackListEntry row) {
        return ((ResourcePackListEntryFound) row).m_87276799().getResourcePackName();
    }

    private void restore() {
        List<ResourcePackListEntry> selected = PackLists.selected(this);
        List<ResourcePackListEntry> available = PackLists.available(this);
        // keep Minecraft's permanent default entry at the bottom
        for (ResourcePackListEntry row : new ArrayList<>(selected)) {
            if (row instanceof ResourcePackListEntryFound && selected.remove(row)) available.add(row);
        }
        int insert = 0;
        for (String path : pending) {
            for (int i = 0; i < available.size(); i++) {
                ResourcePackListEntry row = available.get(i);
                if (row instanceof ResourcePackListEntryFound && path.equals(name(row))) {
                    selected.add(insert++, available.remove(i));
                    break;
                }
            }
        }
        PackLists.changed(this);
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == 2 && !path.isEmpty()) {
            openInExplorer();
            return;
        }
        super.actionPerformed(button);
    }
}
