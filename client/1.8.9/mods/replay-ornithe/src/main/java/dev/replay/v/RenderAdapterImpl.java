package dev.replay.v;

import dev.replay.adapter.RenderAdapter;
import dev.replay.adapter.SavedView;
import dev.replay.api.CameraPose;
import dev.replay.api.ViewOptions;
import dev.replay.engine.PictureTexture;
import dev.replay.mixin.render.MinecraftAccessor;
import dev.replay.play.PlayScene;
import dev.replay.render.Cursor;
import dev.replay.render.Foreign;
import dev.replay.render.Scene;
import dev.replay.render.TerrainLine;
import dev.sapphire.replay.ReplayState;
import java.lang.ref.WeakReference;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Draws the game's world and HUD into a texture instead of the window.
 */
public final class RenderAdapterImpl implements RenderAdapter {
  private static final class Parts {
    int width, height, guiScale, framebuffer, perspective;
    int viewportX, viewportY, viewportWidth, viewportHeight;
    Framebuffer main;
    GuiScreen screen;
    Entity camera;
    float partial, fov;
    boolean bobbing, blur, scene, manyChunks;
    float[] shaderClock;
    boolean[] lights;
    ViewOptions view;
    CameraPose pose;
  }

  private final Minecraft mc = Minecraft.getMinecraft();
  private final IntBuffer viewport = GLAllocation.createDirectIntBuffer(16);
  private final TerrainLine terrain = new TerrainLine();

  /**
   * The free camera.
   *
   * <p>Held weakly, as it would keep its world in memory after the replay.
   */
  private WeakReference<CameraEntity> camera = new WeakReference<>(null);
  private PictureTexture cursor;

  @Override
  public SavedView beginScene(Framebuffer target, int guiScale, ViewOptions view) {
    MinecraftAccessor game = (MinecraftAccessor) mc;
    GameSettings options = mc.gameSettings;
    Parts old = new Parts();
    old.width = mc.displayWidth;
    old.height = mc.displayHeight;
    old.main = mc.getFramebuffer();
    old.screen = mc.currentScreen;
    old.camera = mc.getRenderViewEntity();
    old.guiScale = options.guiScale;
    old.perspective = options.thirdPersonView;
    old.fov = options.fovSetting;
    old.bobbing = options.viewBobbing;
    old.manyChunks = mc.renderChunksMany;
    old.partial = game.replay$timer().renderPartialTicks;
    old.view = Scene.view;
    old.pose = Scene.pose;
    old.scene = ReplayState.scene;
    old.framebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    viewport.clear();
    GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
    old.viewportX = viewport.get(0);
    old.viewportY = viewport.get(1);
    old.viewportWidth = viewport.get(2);
    old.viewportHeight = viewport.get(3);
    SavedView saved = new SavedView();
    saved.parts = old;

    GlStateManager.matrixMode(GL11.GL_PROJECTION);
    GlStateManager.pushMatrix();
    GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    GlStateManager.pushMatrix();

    old.blur = Foreign.motionBlur(false);
    old.shaderClock = Foreign.lendShaderClock();
    if (view.lights != null) old.lights = Foreign.lendLights(view.lights);
    game.replay$setFramebuffer(target);
    mc.displayWidth = target.framebufferWidth;
    mc.displayHeight = target.framebufferHeight;
    options.guiScale = Math.max(1, guiScale);
    Scene.view = view;
    Scene.arrange(view);
    Scene.pose = null;
    if (ReplayState.active) {
      ReplayState.scene = true;
      mc.currentScreen = PlayScene.screen;
      options.viewBobbing = PlayScene.viewBob;
      if (view.fov == ViewOptions.Fov.RECORDED) options.fovSetting = PlayScene.fovSetting;
    } else {
      mc.currentScreen = null;
    }
    target.bindFramebuffer(true);
    return saved;
  }

  @Override
  public void renderWorld(float partial, CameraPose pose, boolean overlay) {
    MinecraftAccessor game = (MinecraftAccessor) mc;
    Entity camera = mc.getRenderViewEntity();
    int perspective = mc.gameSettings.thirdPersonView;
    float portal = mc.thePlayer.timeInPortal;
    float portalBefore = mc.thePlayer.prevTimeInPortal;
    game.replay$timer().renderPartialTicks = partial;
    try {
      if (pose != null) {
        CameraEntity stand = this.camera.get();
        if (stand == null || stand.worldObj != mc.theWorld) this.camera = new WeakReference<>(stand = new CameraEntity(mc.theWorld));
        stand.place(pose);
        Scene.pose = pose;
        game.replay$setViewEntity(stand);
        mc.gameSettings.thirdPersonView = 0;
        mc.thePlayer.timeInPortal = mc.thePlayer.prevTimeInPortal = 0;
        // from inside a block nothing would be visible
        if (mc.theWorld.getBlockState(new BlockPos(pose.x, pose.y, pose.z)).getBlock().isVisuallyOpaque())
          mc.renderChunksMany = false;
      }
      mc.getFramebuffer().bindFramebuffer(true);
      mc.entityRenderer.renderWorld(partial, System.nanoTime() + 1_000_000L);
      mc.getFramebuffer().bindFramebuffer(true);
    } finally {
      if (pose != null) {
        game.replay$setViewEntity(camera);
        mc.gameSettings.thirdPersonView = perspective;
        mc.thePlayer.timeInPortal = portal;
        mc.thePlayer.prevTimeInPortal = portalBefore;
      }
    }
    if (overlay) renderOverlay(partial);
  }

  @Override
  public void renderOverlay(float partial) {
    ViewOptions view = Scene.view;
    GuiScreen screen = view.screens ? mc.currentScreen : null;
    GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
    if (view.hud && (!mc.gameSettings.hideGUI && !(ReplayState.active && PlayScene.view.hudHidden) || screen != null)) mc.ingameGUI.renderGameOverlay(partial);
    if (screen == null) return;
    ScaledResolution size = new ScaledResolution(mc);
    int width = size.getScaledWidth();
    int height = size.getScaledHeight();
    if (screen.width != width || screen.height != height) ScreenLayout.apply(screen, mc, width, height);
    mc.entityRenderer.setupOverlayRendering();
    GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
    float x = (float) (size.getScaledWidth_double() / 2) + PlayScene.view.cursorX;
    float y = (float) (size.getScaledHeight_double() / 2) + PlayScene.view.cursorY;
    screen.drawScreen(Math.round(x), Math.round(y), partial);
    if (view.cursor && PlayScene.view.cursor) drawCursor(x, y, size);
  }

  /**
   * Draws the cursor as large as in the recorded window, whatever the GUI scale is.
   */
  private void drawCursor(float x, float y, ScaledResolution size) {
    if (cursor == null) {
      cursor = new PictureTexture(Cursor.SIZE, Cursor.SIZE);
      cursor.set(Cursor.pixels());
    }
    float unit = Scene.hudScale() / size.getScaleFactor();
    GlStateManager.disableLighting();
    GlStateManager.disableDepth();
    GlStateManager.enableTexture2D();
    GlStateManager.enableBlend();
    GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    GlStateManager.color(1, 1, 1, 1);
    GlStateManager.bindTexture(cursor.id());
    GlStateManager.pushMatrix();
    GlStateManager.translate(x, y, 0);
    GlStateManager.scale(unit, unit, 1);
    Gui.drawModalRectWithCustomSizedTexture(0, 0, 0, 0, Cursor.SIZE, Cursor.SIZE, Cursor.SIZE, Cursor.SIZE);
    GlStateManager.popMatrix();
    GlStateManager.enableDepth();
  }

  @Override
  public void endScene(SavedView saved) {
    Parts old = (Parts) saved.parts;
    MinecraftAccessor game = (MinecraftAccessor) mc;
    GameSettings options = mc.gameSettings;
    Scene.view = old.view;
    Scene.pose = old.pose;
    ReplayState.scene = old.scene;
    game.replay$setFramebuffer(old.main);
    game.replay$setViewEntity(old.camera);
    game.replay$timer().renderPartialTicks = old.partial;
    mc.displayWidth = old.width;
    mc.displayHeight = old.height;
    mc.currentScreen = old.screen;
    mc.renderChunksMany = old.manyChunks;
    options.guiScale = old.guiScale;
    options.thirdPersonView = old.perspective;
    options.fovSetting = old.fov;
    options.viewBobbing = old.bobbing;
    Foreign.motionBlur(old.blur);
    Foreign.returnShaderClock(old.shaderClock);
    Foreign.returnLights(old.lights);

    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, old.framebuffer);
    GlStateManager.viewport(old.viewportX, old.viewportY, old.viewportWidth, old.viewportHeight);
    GlStateManager.matrixMode(GL11.GL_PROJECTION);
    GlStateManager.popMatrix();
    GlStateManager.matrixMode(GL11.GL_MODELVIEW);
    GlStateManager.popMatrix();
    RenderHelper.disableStandardItemLighting();
    GlStateManager.disableFog();
    GlStateManager.enableTexture2D();
    GlStateManager.enableAlpha();
    GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
    GlStateManager.enableBlend();
    GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    GlStateManager.shadeModel(GL11.GL_FLAT);
    GlStateManager.colorMask(true, true, true, true);
    GlStateManager.color(1, 1, 1, 1);
  }

  @Override
  public int terrainPending() {
    return terrain.pending(mc.theWorld == null ? null : mc.renderGlobal.getDebugInfoRenders());
  }

  @Override
  public void terrainDirty() {
    mc.renderGlobal.setDisplayListEntitiesDirty();
  }

  @Override
  public Framebuffer newTarget(int width, int height, boolean depth) {
    int bound = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    Framebuffer target = new Framebuffer(width, height, depth);
    target.setFramebufferColor(0, 0, 0, 1);
    target.setFramebufferFilter(GL11.GL_LINEAR);
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    return target;
  }

  @Override
  public int maxSize() {
    return Minecraft.getGLMaximumTextureSize();
  }
}
