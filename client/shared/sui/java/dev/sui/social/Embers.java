package dev.sui.social;

import dev.sapphire.replay.ReplayState;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * The badge of legacy players, with hot ashes rising off the Sapphire logo like embers over a fireplace.
 *
 * <p>The embers of each player are stored in label pixels around the center of the logo, where y grows downward, and
 * advance once per frame.
 */
public final class Embers {
  /**
   * Invoked once per ember with its center, half its size and its color from 0 to 1 for additive blending.
   */
  public interface Sink {
    void quad(float x, float y, float half, float r, float g, float b, float a);
  }

  /**
   * The colors of the logo, from light gold at the top to deep orange at the bottom.
   */
  public static final int TOP = 0xFFD860, BOTTOM = 0xE2650A;
  private static final int MAX = 40;
  private static final float RATE = 8.5F;
  private static final String PREVIEW = System.getProperty("sapphire.legacyPreview", "").trim();
  private static final Map<Integer, Fire> FIRES = new HashMap<Integer, Fire>();
  private static ResourceLocation glow;
  private static long lastPrune;

  private Embers() {}

  /**
   * Whether a player has the legacy badge.
   *
   * <p>-Dsapphire.legacyPreview shows it for the given names or "all".
   */
  public static boolean legacy(Entity owner, SapphireNet.Info info) {
    if (info != null && info.legacy) return true;
    if (PREVIEW.isEmpty() || owner == null) return false;
    if ("all".equalsIgnoreCase(PREVIEW)) return true;
    if (!(owner instanceof EntityPlayer)) return false;
    String name = ((EntityPlayer) owner).getGameProfile().getName();
    for (String entry : PREVIEW.split(",")) if (entry.trim().equalsIgnoreCase(name)) return true;
    return false;
  }

  /**
   * Returns a soft round sprite, which is white with a hot core.
   */
  public static ResourceLocation glow() {
    if (glow == null) {
      int size = 32;
      BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
      for (int y = 0; y < size; y++)
        for (int x = 0; x < size; x++) {
          float dx = (x + .5F) / size * 2 - 1, dy = (y + .5F) / size * 2 - 1;
          float d = (float) Math.sqrt(dx * dx + dy * dy);
          float core = (float) Math.exp(-d * d * 16), halo = (float) Math.exp(-d * d * 4.5F);
          float a = Math.max(0, Math.min(1, .72F * core + .38F * halo) * (1 - Math.max(0, d - .86F) / .14F));
          image.setRGB(x, y, Math.round(255 * Math.max(0, a)) << 24 | 0xFFFFFF);
        }
      glow = Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("sui_ember", new DynamicTexture(image));
      Minecraft.getMinecraft().getTextureManager().bindTexture(glow);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }
    return glow;
  }

  /**
   * Returns the current brightness of the logo's own glow, which changes slowly and unevenly.
   */
  public static float breath(Entity owner) {
    double t = ReplayState.nanos() / 1e9 + (owner.getEntityId() & 255) * .37;
    return (float) (.82 + .1 * Math.sin(t * 2.3) + .08 * Math.sin(t * 5.9 + 1.3));
  }

  /**
   * Advance the embers of a player and pass each to the sink, once per frame.
   *
   * @param halo Whether to draw their soft light, which is added, rather than the embers themselves. Those are drawn
   *     over what is behind them, so they stay orange on a bright sky.
   * @param size The width of the logo in label pixels.
   */
  public static void draw(Entity owner, float size, boolean halo, Sink sink) {
    long now = ReplayState.nanos();
    // the export of a replay starts its clock over
    if (now < lastPrune) FIRES.clear();
    if (now < lastPrune || now - lastPrune > 2_000_000_000L) {
      lastPrune = now;
      for (Iterator<Fire> it = FIRES.values().iterator(); it.hasNext(); ) if (now - it.next().last > 1_000_000_000L) it.remove();
    }
    Fire fire = FIRES.get(owner.getEntityId());
    if (fire == null) {
      fire = new Fire(owner.getEntityId());
      FIRES.put(owner.getEntityId(), fire);
      // start while already burning instead of empty
      for (int i = 0; i < 40; i++) fire.step(.05F, size);
      fire.last = now;
    }
    if (halo) {
      fire.step(Math.min(.1F, (now - fire.last) / 1e9F), size);
      fire.last = now;
    }
    fire.emit(sink, halo);
  }

  private static final class Fire {
    final float[] x = new float[MAX], y = new float[MAX], vx = new float[MAX], vy = new float[MAX], age = new float[MAX],
        life = new float[MAX], size = new float[MAX], sway = new float[MAX], phase = new float[MAX], flicker = new float[MAX];
    final boolean[] spark = new boolean[MAX];
    final Random random;
    int count;
    float debt;
    long last;

    Fire(int seed) {
      random = new Random(seed * 31L + 7);
    }

    void step(float dt, float mark) {
      if (dt <= 0) return;
      for (int i = 0; i < count; ) {
        age[i] += dt;
        if (age[i] >= life[i]) {
          remove(i);
          continue;
        }
        // rising heat pushes ashes up faster, while the air sways them and slows their sideways drift
        vy[i] -= (spark[i] ? 4F : 2.6F) * dt;
        vx[i] += (float) Math.sin(age[i] * sway[i] + phase[i]) * 7F * dt;
        vx[i] *= 1 - Math.min(1, 1.1F * dt);
        x[i] += vx[i] * dt;
        y[i] += vy[i] * dt;
        i++;
      }
      debt += dt * RATE;
      while (debt >= 1) {
        debt--;
        if (count < MAX) add(mark);
      }
    }

    void add(float mark) {
      int i = count++;
      boolean hot = random.nextFloat() < .12F;
      spark[i] = hot;
      x[i] = (random.nextFloat() - .5F) * mark * .62F;
      y[i] = (random.nextFloat() - .65F) * mark * .45F;
      vx[i] = (random.nextFloat() - .5F) * 4F;
      vy[i] = hot ? -(11 + random.nextFloat() * 7) : -(4 + random.nextFloat() * 6);
      age[i] = 0;
      life[i] = hot ? .55F + random.nextFloat() * .35F : 1.2F + random.nextFloat() * 1.3F;
      size[i] = hot ? .32F + random.nextFloat() * .12F : .38F + random.nextFloat() * .5F;
      sway[i] = 1.6F + random.nextFloat() * 2.6F;
      phase[i] = random.nextFloat() * 6.283F;
      flicker[i] = 9 + random.nextFloat() * 16;
    }

    void remove(int i) {
      int last = --count;
      x[i] = x[last];
      y[i] = y[last];
      vx[i] = vx[last];
      vy[i] = vy[last];
      age[i] = age[last];
      life[i] = life[last];
      size[i] = size[last];
      sway[i] = sway[last];
      phase[i] = phase[last];
      flicker[i] = flicker[last];
      spark[i] = spark[last];
    }

    void emit(Sink sink, boolean halo) {
      for (int i = 0; i < count; i++) {
        float t = age[i] / life[i];
        // the color runs from near white through gold and orange to a dull red as the ash cools
        float heat = (float) Math.pow(1 - t, .85) * (spark[i] ? 1 : .92F);
        float r, g, b;
        if (heat > .66F) {
          float k = (heat - .66F) / .34F;
          r = 1;
          g = .74F + .2F * k;
          b = .2F + .38F * k;
        } else if (heat > .33F) {
          float k = (heat - .33F) / .33F;
          r = 1;
          g = .42F + .32F * k;
          b = .05F + .15F * k;
        } else {
          float k = heat / .33F;
          r = .5F + .5F * k;
          g = .12F + .3F * k;
          b = .03F + .02F * k;
        }
        float in = Math.min(1, age[i] / .12F);
        float shimmer = .72F + .28F * (float) Math.sin(age[i] * flicker[i] + phase[i]);
        float a = in * (float) Math.pow(1 - t, 1.1) * shimmer;
        if (halo) sink.quad(x[i], y[i], size[i] * 3.2F, r, g * .7F, b * .4F, a * .38F);
        else sink.quad(x[i], y[i], size[i] * 1.7F, r, g, b, Math.min(1, a * 1.35F));
      }
    }
  }
}
