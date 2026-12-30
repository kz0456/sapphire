package dev.sui.feature.duelinfo;

import dev.sapphire.replay.ReplayState;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityPotion;
import net.minecraft.item.Item;
import net.minecraft.item.ItemAppleGold;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemPickaxe;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemSpade;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemTool;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.world.World;

/**
 * Counts what happens in a one-on-one fight, using only what the game shows every player.
 *
 * <p>This includes hits that landed both ways (the hurt animation), critical hits (the critical sparkles), hits taken
 * while blocking, healing potions that broke (the splash every nearby player sees), and the health lead.
 *
 * <p>The opponent's health is never read. It is worked out the way an experienced player keeps count: 20 at the start,
 * less the damage of each hit you landed (your weapon, Strength, the crit, their block, their armour and Protection)
 * and of their own pearls and falls, plus what each potion that broke near them healed (by how far from them it broke),
 * golden apples and natural regeneration (from their hunger, worked out like yours). While they are out of sight their
 * potions cannot be seen, so from then on pots and health are marked uncertain.
 *
 * <p>On Minemen a fight is the match its chat announces. Elsewhere it starts with the first hit between you and another
 * player. A match ends with its end message (a death only ends a round), or when you queue again or change world. A
 * fight outside a match ends when one of you dies, you change world, nobody hits for 30 seconds, or for 10 with the
 * opponent out of sight. The numbers are cleared immediately.
 */
public final class DuelTracker {
  public static final DuelTracker INSTANCE = new DuelTracker();

  /**
   * The maximum number of ticks from your attack to the server's hurt animation for it. Half a second covers the ping.
   */
  private static final int HIT_WINDOW = 10;

  /**
   * The number of ticks in which a swing, a crit or a teleport counts as recent.
   */
  private static final int RECENT = 4;

  /**
   * The number of ticks after a hard landing in which your hurt is caused by the fall. The server's hurt arrives a ping
   * later.
   */
  private static final int LANDING_WINDOW = 10;

  /**
   * The number of ticks a hurt on the opponent waits for their teleport or landing, as the server sends those after it.
   */
  private static final int SETTLE = 4;

  /**
   * The number of ticks a hurt on you waits for your health to follow, as the server sends it a tick or so later.
   */
  private static final int OWN_SETTLE = 3;

  /**
   * The number of ticks without a hit that end a fight outside a match.
   */
  private static final int IDLE_TICKS = 20 * 30;

  /**
   * The number of ticks without a hit that end a fight outside a match when the opponent was out of sight all along.
   * They left or were sent away.
   *
   * <p>A match ends with its end message. Only a minute without hits, with the opponent out of sight for half of it, ends
   * one whose message was missed.
   */
  private static final int GONE_TICKS = 20 * 10;

  /**
   * The limits for detecting that you left a fight.
   *
   * <p>This is when you moved further than any pearl goes (a server's hub is often in the same world) and either the
   * opponent is out of sight a moment later, or no hit and no new round came for a while (they were sent to the hub as
   * well).
   */
  private static final int LEFT_DISTANCE = 100, LEFT_UNSEEN = 20, LEFT_QUIET = 20 * 15;

  /**
   * The number of ticks after a fight before a hit can start another, as the last hits of a match arrive after its end.
   */
  private static final int AFTER_END = 20 * 3;

  /**
   * The number of ticks a thrown potion is remembered after it was last seen.
   */
  private static final int POTION_MEMORY = 40;

  /**
   * The number of positions kept for a thrown potion. Enough for its whole flight at someone's feet.
   */
  private static final int PATH = 12;

  /**
   * The number of ticks of the opponent's height kept to measure a fall.
   */
  private static final int HEIGHTS = 40;

  /**
   * The melee reach in blocks, with room for where the server has each player.
   */
  private static final double MELEE = 6;

  /**
   * The counts of one side.
   */
  public static final class Side {
    public int hits, crits, blocked, pots;

    void clear() { hits = crits = blocked = pots = 0; }
  }

  public final Side you = new Side(), them = new Side();

  /**
   * The healing potions of the kit (what you hold plus what you threw), and what you hold now.
   */
  private int kitPots, ownPots;
  private boolean active, uncertain, fromChat;
  private int generation;
  private String opponentName = "";
  private WeakReference<EntityPlayer> opponent = new WeakReference<>(null);
  private World world;
  private int ticks, lastHitTick, oppSeenTick, leftAt = -1, endedAt = -AFTER_END;

  /**
   * The estimated health of the opponent.
   */
  private float health = 20, absorption;
  private int regenTicks, regenAmplifier;
  private final FoodModel food = new FoodModel();
  private double oppX, oppY, oppZ;
  private boolean oppGround = true, haveOpp;
  private int oppTeleportTick = -100, eatingSince = -1, oppStill;
  private ItemStack eatingItem, oppWeapon;
  private final double[] heights = new double[HEIGHTS];
  private int heightCount;
  private float healedByPots, healedNaturally, healedByApples, damageTaken;

  /**
   * The last hurt on the opponent which is not decided yet.
   */
  private int pendingHurt = -1, pendingAttackAge;
  private boolean pendingYours, pendingInRange, pendingBlocking, pendingBurning;
  private ItemStack pendingWeapon;

  /**
   * Your own state.
   */
  private double ownX, ownY, ownZ;
  private boolean haveOwn, ownBlockingBefore;
  private float ownFallBefore, ownHealthBefore, ownTotalBefore;
  private int ownTeleportTick = -100, ownLandingTick = -100;
  private final double[] ownPath = new double[3 * 8];

  /**
   * The last hit on you, kept until your health shows what it did.
   */
  private int pendingOwnAt = -1, pendingOwnSharpness;
  private float pendingOwnDrop, pendingOwnAttribute = -1;
  private boolean pendingOwnBlocking;

  /**
   * The number of hits on you whose damage was measured, and whether any did damage. Boxing and Sumo do none.
   */
  private int ownHitsMeasured;
  private boolean ownDamageSeen;

  /**
   * Events from the network and input, which are read on the next tick.
   */
  private final Map<Integer, Integer> hurtAt = new HashMap<>(), swingAt = new HashMap<>(), attackAt = new HashMap<>();

  /**
   * The item you held for your last attack on each player.
   */
  private final Map<Integer, ItemStack> attackHeld = new HashMap<>();

  /**
   * The critical hits, as entity id and tick.
   *
   * <p>A hit and its sparkles can arrive a tick apart, so they are matched later.
   */
  private final List<int[]> crits = new ArrayList<>();
  private final List<int[]> splashes = new ArrayList<>();
  private final Map<Integer, Thrown> thrown = new HashMap<>();
  private final List<OwnHeal> ownHeals = new ArrayList<>();

  /**
   * A potion in the air, with who threw it and where it was each tick.
   */
  private static final class Thrown {
    final WeakReference<EntityPlayer> by;
    final double[] path = new double[3 * PATH];
    int count, seenAt;

    Thrown(EntityPlayer by) { this.by = new WeakReference<>(by); }

    void add(double x, double y, double z) {
      int i = count++ % PATH * 3;
      path[i] = x;
      path[i + 1] = y;
      path[i + 2] = z;
    }

    /**
     * Returns the index of its newest position inside a block (where it was the tick it broke), or -1.
     */
    int inside(int bx, int by, int bz) {
      for (int k = 0, n = Math.min(count, PATH); k < n; k++) {
        int i = (count - 1 - k) % PATH * 3;
        if (floor(path[i]) == bx && floor(path[i + 1]) == by && floor(path[i + 2]) == bz) return i;
      }
      return -1;
    }

    int newest() { return (count - 1) % PATH * 3; }
  }

  /**
   * One of your own potions, to compare the calculated heal with the one you got. Only used for diagnostics.
   */
  private static final class OwnHeal {
    final int at;
    final float before;
    final String predicted;

    OwnHeal(int at, float before, String predicted) {
      this.at = at;
      this.before = before;
      this.predicted = predicted;
    }
  }

  private DuelTracker() {}

  public boolean active() { return active; }

  /**
   * Returns a number which changes whenever a fight starts or ends.
   */
  public int generation() { return generation; }

  /**
   * Whether the opponent went out of sight in this fight, in which case potions they threw were not seen.
   */
  public boolean uncertain() { return uncertain; }

  public String opponentName() { return opponentName; }

  /**
   * Whether the kit has healing potions. Both sides start with the count you started with.
   */
  public boolean hasPots() { return kitPots > 0; }

  /**
   * Returns the healing potions left in your inventory.
   */
  public int yourPotsLeft() { return ownPots; }

  /**
   * Returns the healing potions the opponent has left, which is the kit's count less the ones they threw.
   */
  public int theirPotsLeft() { return Math.max(0, kitPots - them.pots); }

  /**
   * Whether hits do damage in this mode. This is false (as in Boxing and Sumo) if the hits on you so far left your
   * health as it was.
   */
  public boolean healthCounts() { return ownDamageSeen || ownHitsMeasured < 2; }

  /**
   * Returns your health minus the opponent's estimated health in hearts, including absorption.
   */
  public float lead() {
    EntityPlayer self = Minecraft.getMinecraft().thePlayer;
    float own = self == null ? 0 : self.getHealth() + self.getAbsorptionAmount();
    return (own - (health + absorption)) / 2f;
  }

  /**
   * Invoked when you attacked an entity. This includes every attack the game sends, regardless of what started it.
   */
  public void attacked(Entity target) {
    if (!(target instanceof EntityPlayer)) return;
    attackAt.put(target.getEntityId(), ticks);
    EntityPlayer self = Minecraft.getMinecraft().thePlayer;
    ItemStack held = self == null ? null : self.getHeldItem();
    attackHeld.put(target.getEntityId(), held == null ? null : held.copy());
  }

  /**
   * Invoked when the server says an entity took damage (its hurt animation).
   */
  public void hurt(Entity entity) {
    if (entity != null) hurtAt.put(entity.getEntityId(), ticks);
  }

  /**
   * Invoked when critical sparkles appear on an entity, which means a critical hit on it.
   */
  public void crit(Entity entity) {
    if (entity == null) return;
    crits.add(new int[] {entity.getEntityId(), ticks});
    // the last hit of a match. its sparkles come after the match's end message, when the counts are already cleared, so
    // this is diagnostics only.
    if (DuelLog.ON && !active && ticks - endedAt <= 20)
      DuelLog.line("late crit on " + (entity == Minecraft.getMinecraft().thePlayer ? "you" : entity.getEntityId()));
  }

  /**
   * Invoked when an entity swings its arm.
   */
  public void swing(Entity entity) {
    if (entity != null) swingAt.put(entity.getEntityId(), ticks);
  }

  /**
   * Invoked when a potion broke in a block.
   *
   * @param data The potion value.
   */
  public void splash(int x, int y, int z, int data) {
    splashes.add(new int[] {x, y, z, data});
    if (DuelLog.ON && active) DuelLog.line("effect potion " + x + " " + y + " " + z + " data=" + data);
  }

  /**
   * Invoked when an entity died.
   */
  public void died(Entity entity) {
    Minecraft mc = Minecraft.getMinecraft();
    if (!active || entity == null) return;
    if (entity == opponent.get() || entity == mc.thePlayer) {
      if (fromChat) {
        // a match says itself when it ends. rounds go on after a death, and a stray death notice must not wipe the
        // count.
        DuelLog.line("death " + (entity == mc.thePlayer ? "you" : opponentName) + " (the match goes on until it ends)");
        return;
      }
      flush();
      DuelLog.line("death " + (entity == mc.thePlayer ? "you" : opponentName) + " " + summary());
      end();
    }
  }

  /**
   * Invoked for every chat line the game prints. Minemen's match messages start and end fights (and mark ranked
   * matches).
   */
  public static void chatLine(String text) {
    if (text == null || ReplayState.active) return;
    if (DuelLog.ON) DuelLog.line("chat " + text);
    if (!openServer()) {
      if (DuelInfoModule.on) MatchState.otherLine(text, INSTANCE);
      return;
    }
    MatchState.line(text, DuelInfoModule.on ? INSTANCE : null);
  }

  void matchStarted(String name) {
    // still counting a match that never said it ended, and you did not queue again. this is its next round, as modes
    // played in rounds start each with "Match started!". another opponent means another match.
    if (active && fromChat && (name == null || name.equalsIgnoreCase(opponentName))) {
      DuelLog.line("next round " + summary());
      leftAt = -1;
      return;
    }
    start(name);
    fromChat = true;
  }

  void roundEnded() {
    if (active && fromChat) DuelLog.line("round ended " + summary());
  }

  void matchEnded() {
    if (!active) return;
    flush();
    DuelLog.line("match ended " + summary());
    end();
  }

  /**
   * Invoked when a player gave up. This ends your match when it is you or your opponent.
   */
  void forfeited(String name) {
    EntityPlayer self = Minecraft.getMinecraft().thePlayer;
    if (name.equalsIgnoreCase(opponentName) || self != null && name.equalsIgnoreCase(name(self))) matchEnded();
  }

  /**
   * Invoked when you queued again or a new match was found. Whatever was counted belongs to the fight before.
   */
  void nextMatch() {
    if (!active) return;
    DuelLog.line("next match " + summary());
    end();
  }

  private static boolean openServer() {
    Minecraft mc = Minecraft.getMinecraft();
    ServerData server = mc == null ? null : mc.getCurrentServerData();
    return server != null && openHost(server.serverIP);
  }

  /**
   * Whether this is the address of a server Duel info works on.
   */
  public static boolean openHost(String address) { return dev.sui.social.ServerTable.tagged(address, "d"); }

  public void tick() {
    Minecraft mc = Minecraft.getMinecraft();
    ticks++;
    EntityPlayer self = mc.thePlayer;
    if (mc.theWorld != world) {
      if (active) {
        DuelLog.line("world changed " + summary());
        end();
      }
      world = mc.theWorld;
      thrown.clear();
      clearEvents();
      haveOwn = haveOpp = false;
      heightCount = 0;
    }
    if (self == null || world == null) return;
    EntityPlayer opp = resolveOpponent(self);
    if (opp != null) oppSeenTick = ticks;

    // read teleports (an ender pearl), landings and the opponent's height before the hurts
    double moved = haveOwn ? distanceSq(self.posX - ownX, self.posY - ownY, self.posZ - ownZ) : 0;
    if (moved > 16) ownTeleportTick = ticks;
    if (active && moved > LEFT_DISTANCE * LEFT_DISTANCE) leftAt = ticks;
    if (ownFallBefore > 3 && self.fallDistance < ownFallBefore) ownLandingTick = ticks;
    if (opp != null) {
      double x = sx(opp), y = sy(opp), z = sz(opp);
      if (haveOpp && distanceSq(x - oppX, y - oppY, z - oppZ) > 16) {
        oppTeleportTick = ticks;
        heightCount = 0;
      }
      heights[heightCount++ % HEIGHTS] = y;
      if (weapon(opp.getHeldItem())) oppWeapon = opp.getHeldItem();
    }

    float ownTotal = self.getHealth() + self.getAbsorptionAmount();
    ownHurt(self, opp);
    // what your health lost since the hit on you. only losses count, so a potion in between does not hide it.
    if (pendingOwnAt >= 0 && haveOwn) pendingOwnDrop += Math.max(0, ownTotalBefore - ownTotal);
    settleOwn(self, false);
    opp = opponentHurt(self, opp);
    hurtAt.clear();
    settle(self, opp, false);
    lateCrits(self, opp);
    prune(swingAt, RECENT);
    prune(attackAt, HIT_WINDOW + SETTLE + 2);
    attackHeld.keySet().retainAll(attackAt.keySet());

    potions(self, opp);
    ownHealCheck(self);
    regenerate(self, opp);
    if (active) {
      // the kit's count is what you hold plus what you threw. a potion in flight has left your inventory but not broken
      // yet, so the highest sum so far is used.
      ownPots = healingPots(self);
      kitPots = Math.max(kitPots, ownPots + you.pots);
    }

    ownX = self.posX;
    ownY = self.posY;
    ownZ = self.posZ;
    System.arraycopy(ownPath, 0, ownPath, 3, ownPath.length - 3);
    ownPath[0] = self.posX;
    ownPath[1] = self.posY;
    ownPath[2] = self.posZ;
    haveOwn = true;
    ownFallBefore = self.fallDistance;
    ownBlockingBefore = self.isBlocking();
    ownHealthBefore = self.getHealth();
    ownTotalBefore = ownTotal;
    if (active && !fromChat && self.getHealth() <= 0) {
      DuelLog.line("you died " + summary());
      end();
    }
    int quiet = ticks - lastHitTick, unseen = ticks - oppSeenTick;
    if (active && !fromChat && (quiet > IDLE_TICKS || quiet > GONE_TICKS && unseen > GONE_TICKS)) {
      DuelLog.line("idle " + summary());
      end();
    }
    if (active && fromChat && quiet > 2 * IDLE_TICKS && unseen > IDLE_TICKS) {
      // the match's end message never came, and the opponent is long gone
      DuelLog.line("match quiet, opponent gone " + summary());
      end();
    }
    if (active && leftAt >= 0) {
      if (lastHitTick > leftAt) {
        leftAt = -1;
      } else if (ticks - leftAt > LEFT_UNSEEN && unseen > LEFT_UNSEEN / 2 || ticks - leftAt > LEFT_QUIET) {
        DuelLog.line("you left " + summary());
        end();
      }
    }
    if (DuelLog.ON && active && ticks % 20 == 0)
      DuelLog.line("second you=" + DuelLog.f(self.getHealth()) + "+" + DuelLog.f(self.getAbsorptionAmount()) + " food="
          + self.getFoodStats().getFoodLevel() + "/" + DuelLog.f(self.getFoodStats().getSaturationLevel()) + " them-est="
          + DuelLog.f(health) + "+" + DuelLog.f(absorption) + " them-food=" + food.food + "/" + DuelLog.f(food.saturation)
          + " seen=" + (opp != null) + (opp == null ? "" : " dist=" + DuelLog.f(Math.sqrt(meleeDistanceSq(self, opp)))) + " "
          + summary());
  }

  /**
   * Counts hurts and potions that arrived but were not counted yet. Called when the match is ending.
   */
  private void flush() {
    Minecraft mc = Minecraft.getMinecraft();
    EntityPlayer self = mc.thePlayer, opp = opponent.get();
    if (self == null || world == null) return;
    ownHurt(self, opp);
    settleOwn(self, true);
    opp = opponentHurt(self, opp);
    settle(self, opp, true);
    potions(self, opp);
  }

  private void clearEvents() {
    hurtAt.clear();
    crits.clear();
    swingAt.clear();
    attackAt.clear();
    attackHeld.clear();
    splashes.clear();
    ownHeals.clear();
    pendingHurt = -1;
    pendingOwnAt = -1;
  }

  /**
   * Returns the opponent's entity.
   *
   * <p>This is either the one remembered, or found by name if they are back in sight or were named by the match.
   */
  private EntityPlayer resolveOpponent(EntityPlayer self) {
    EntityPlayer opp = opponent.get();
    if (opp != null && (opp.isDead || opp.worldObj != world)) {
      opp = null;
      opponent.clear();
      haveOpp = false;
      heightCount = 0;
      if (active) {
        uncertain = true;
        DuelLog.line("opponent out of sight");
      }
    }
    if (opp == null && active && !opponentName.isEmpty()) {
      for (Object o : world.playerEntities) {
        if (!(o instanceof EntityPlayer) || o == self) continue;
        EntityPlayer p = (EntityPlayer) o;
        if (!p.isDead && opponentName.equalsIgnoreCase(name(p))) {
          opp = p;
          opponent = new WeakReference<>(p);
          DuelLog.line("opponent in sight");
          break;
        }
      }
    }
    return opp;
  }

  /**
   * Whether a hit may start a fight.
   *
   * <p>This is not the case on Minemen (its matches say when they start), or right after a fight.
   */
  private boolean mayStart() {
    return !openServer() && ticks - endedAt > AFTER_END;
  }

  /**
   * Handles damage to you. This is the opponent's hit, unless it was your own fall, your ender pearl or fire.
   */
  private void ownHurt(EntityPlayer self, EntityPlayer opp) {
    Integer at = hurtAt.remove(self.getEntityId());
    if (at == null) return;
    String cause = null;
    if (ticks - ownLandingTick <= LANDING_WINDOW) cause = "fall";
    else if (ticks - ownTeleportTick <= RECENT) cause = "pearl";
    // burning only hurts without Fire Resistance, and a hurt with the opponent in reach is their hit
    else if (self.isBurning() && !self.isPotionActive(Potion.fireResistance)
        && (opp == null || meleeDistanceSq(self, opp) > MELEE * MELEE)) cause = "fire";
    if (cause != null) {
      DuelLog.line("hurt you (" + cause + ")");
      return;
    }
    if (!active || opp == null && opponentName.isEmpty()) {
      // outside of a match the fight starts with a hit from the player who swung at you
      if (active || !mayStart()) return;
      EntityPlayer by = attacker(self);
      if (by == null) {
        DuelLog.line("hurt you (no attacker)");
        return;
      }
      start(name(by));
      opp = adopt(by);
    } else if (opp == null) {
      DuelLog.line("hurt you (opponent out of sight)");
      return;
    } else if (!fromChat && !onlyNear(self, opp) && !recent(swingAt, opp, RECENT)) {
      // outside of a match with someone else close by, only count hits the opponent visibly swung for
      DuelLog.line("hurt you (someone else nearby)");
      return;
    }
    lastHitTick = ticks;
    them.hits++;
    // their attack
    food.add(0.3f);
    // the crit and the block are decided once your health shows what the hit did
    settleOwn(self, true);
    pendingOwnAt = at;
    pendingOwnDrop = 0;
    pendingOwnBlocking = ownBlockingBefore && self.isBlocking();
    // what they hold can show a tick late after they switch back to their sword, so use the sword they last held
    ItemStack weapon = opp == null ? null : weapon(opp.getHeldItem()) ? opp.getHeldItem() : oppWeapon;
    pendingOwnAttribute = opp == null ? -1 : attribute(weapon);
    pendingOwnSharpness = sharpness(weapon);
  }

  /**
   * Decides the last hit on you, once your health caught up.
   *
   * <p>It is a crit if its sparkles came with it, and blocked if it took less than their weapon does unblocked through
   * your armour. The server decides the block, as what this client shows of your own block can be a tick off. Without a
   * weapon to go by or a health change, what this client showed is used.
   */
  private void settleOwn(EntityPlayer self, boolean now) {
    if (pendingOwnAt < 0 || !now && ticks - pendingOwnAt < OWN_SETTLE) return;
    int at = pendingOwnAt;
    boolean waited = ticks - at >= OWN_SETTLE;
    pendingOwnAt = -1;
    if (!active) return;
    boolean crit = takeCrit(self.getEntityId(), at - 1, at + OWN_SETTLE);
    boolean blocking = pendingOwnBlocking;
    String how = "client";
    if (waited) {
      ownHitsMeasured++;
      if (pendingOwnDrop > 0.05f) ownDamageSeen = true;
    }
    if (pendingOwnAttribute >= 0 && pendingOwnDrop > 0.05f) {
      int points = armourPoints(self), factor = enchantments(self, Enchantment.protection);
      float raw = DuelMath.melee(pendingOwnAttribute, pendingOwnSharpness, 0, crit);
      // natural regeneration (a whole point) can come in the same update as the hit and hide part of it
      boolean regen = self.getFoodStats().getFoodLevel() >= 18 || self.isPotionActive(Potion.regeneration);
      float other = DuelMath.melee(pendingOwnAttribute, pendingOwnSharpness, 0, !crit);
      int fit = DuelMath.blockFit(pendingOwnDrop, raw, points, factor);
      if (fit < 0 && regen) fit = DuelMath.blockFit(pendingOwnDrop + 1, raw, points, factor);
      // sparkles from another moment. use the damage of the hit as it was.
      if (fit < 0) fit = DuelMath.blockFit(pendingOwnDrop, other, points, factor);
      if (fit < 0 && regen) fit = DuelMath.blockFit(pendingOwnDrop + 1, other, points, factor);
      if (fit >= 0) {
        blocking = fit == 1;
        how = "health";
      } else if (pendingOwnDrop >= DuelMath.blockedLeast(Math.min(raw, other), points, factor)) {
        // more than any range of their weapon (Strength), so the cut decides
        blocking = DuelMath.wasBlocked(pendingOwnDrop, raw, points, factor);
        how = "cut";
      } else {
        // less than even a blocked hit of their weapon, so they hit with something else in hand (a potion, a fist). a
        // block changes nothing visible there, so use what this client showed of your block.
        how = "weak hit";
      }
    }
    if (crit) them.crits++;
    if (blocking) you.blocked++;
    DuelLog.line("hit-on-you crit=" + crit + " blocking=" + blocking + " (" + how + ", client " + pendingOwnBlocking + ") took="
        + DuelLog.f(pendingOwnDrop) + " hp=" + DuelLog.f(self.getHealth()));
  }

  /**
   * Consumes a crit on an entity between two ticks.
   *
   * @return Whether there was one.
   */
  private boolean takeCrit(int entityId, int from, int to) {
    boolean found = false;
    for (Iterator<int[]> it = crits.iterator(); it.hasNext(); ) {
      int[] c = it.next();
      if (c[0] == entityId && c[1] >= from && c[1] <= to) {
        it.remove();
        found = true;
      }
    }
    return found;
  }

  /**
   * Counts crits which had no hurt with them.
   *
   * <p>A stronger hit inside the half second a player cannot be hurt again does the difference and still sparkles, but
   * without the hurt animation. This is a crit landed right after a normal hit. Minemen counts it as a crit but not as
   * another hit.
   */
  private void lateCrits(EntityPlayer self, EntityPlayer opp) {
    for (Iterator<int[]> it = crits.iterator(); it.hasNext(); ) {
      int[] c = it.next();
      if (ticks - c[1] <= SETTLE + 1) continue;
      it.remove();
      if (!active || opp == null) continue;
      if (c[0] == opp.getEntityId() && (recent(attackAt, opp, HIT_WINDOW + SETTLE + 2) || meleeDistanceSq(self, opp) <= MELEE * MELEE)) {
        lastHitTick = ticks;
        you.crits++;
        ItemStack weapon = attackHeld.containsKey(opp.getEntityId()) ? attackHeld.get(opp.getEntityId()) : self.getHeldItem();
        boolean blocking = opp.isBlocking();
        float extra = Math.max(0, yourDamage(self, weapon, opp, true, blocking) - yourDamage(self, weapon, opp, false, blocking));
        damage(extra);
        damageTaken += extra;
        DuelLog.line("hit-on-them crit=true (no hurt) est-dmg=" + DuelLog.f(extra) + " est-hp=" + DuelLog.f(health));
      } else if (c[0] == self.getEntityId() && meleeDistanceSq(self, opp) <= MELEE * MELEE) {
        lastHitTick = ticks;
        them.crits++;
        DuelLog.line("hit-on-you crit=true (no hurt) hp=" + DuelLog.f(self.getHealth()));
      }
    }
  }

  /**
   * Handles damage to the opponent.
   *
   * <p>This is noted now and decided a few ticks later, as a pearl or a landing shows after the hurt.
   */
  private EntityPlayer opponentHurt(EntityPlayer self, EntityPlayer opp) {
    if ((!active || opp == null && opponentName.isEmpty()) && (active || mayStart())) {
      // outside of a match the fight starts with a hit you land on a player
      for (Map.Entry<Integer, Integer> attack : attackAt.entrySet()) {
        Integer at = hurtAt.get(attack.getKey());
        if (at == null || at < attack.getValue() || at - attack.getValue() > HIT_WINDOW) continue;
        Entity entity = world.getEntityByID(attack.getKey());
        if (!(entity instanceof EntityPlayer) || entity == self) continue;
        if (!active) start(name((EntityPlayer) entity));
        opp = adopt((EntityPlayer) entity);
        break;
      }
    }
    if (opp == null || !active) return opp;
    Integer at = hurtAt.remove(opp.getEntityId());
    if (at == null) return opp;
    if (pendingHurt >= 0) settle(self, opp, true);
    Integer attack = attackAt.get(opp.getEntityId());
    pendingHurt = at;
    pendingAttackAge = attack == null ? -1 : at - attack;
    pendingYours = attack != null && at >= attack && at - attack <= HIT_WINDOW;
    pendingInRange = meleeDistanceSq(self, opp) <= MELEE * MELEE;
    pendingBlocking = opp.isBlocking();
    pendingBurning = opp.isBurning();
    // use the item you attacked with, as you may have switched since
    pendingWeapon = attack != null && attackHeld.containsKey(opp.getEntityId()) ? attackHeld.get(opp.getEntityId()) : self.getHeldItem();
    return opp;
  }

  /**
   * Decides the last hurt on the opponent, once their position caught up.
   *
   * <p>This is either their pearl, your hit, a fall or fire. It is your hit if you attacked just before or they were in
   * your reach, as nothing else in a duel hurts them there.
   */
  private void settle(EntityPlayer self, EntityPlayer opp, boolean now) {
    if (pendingHurt < 0 || !now && ticks - pendingHurt < SETTLE) return;
    int at = pendingHurt;
    pendingHurt = -1;
    if (!active) return;
    float damage = 0;
    String cause;
    double fall = opp == null ? 0 : fallen(opp);
    // its sparkles can come a tick after the hurt. a crit is always a melee hit.
    boolean crit = opp != null && takeCrit(opp.getEntityId(), at - 1, at + SETTLE);
    if (opp != null && oppTeleportTick >= at - 1 && !crit) {
      cause = "pearl";
      damage = DuelMath.PEARL * DuelMath.protectionKept(enchantments(opp, Enchantment.protection) + feather(opp));
    } else if (crit || pendingYours || pendingInRange && fall <= 3) {
      lastHitTick = ticks;
      you.hits++;
      if (crit) you.crits++;
      if (pendingBlocking) them.blocked++;
      float dealt = opp == null ? 0 : yourDamage(self, pendingWeapon, opp, crit, pendingBlocking);
      damage(dealt);
      damageTaken += dealt;
      // damage taken
      food.add(0.3f);
      DuelLog.line("hit-on-them crit=" + crit + " blocking=" + pendingBlocking + " attack-age=" + pendingAttackAge
          + (pendingYours ? "" : " (in reach)") + " est-dmg=" + DuelLog.f(dealt) + " est-hp=" + DuelLog.f(health) + "+"
          + DuelLog.f(absorption));
      return;
    } else if (opp == null) {
      cause = "out of sight";
    } else if (fall > 3) {
      cause = "fall";
      damage = (float) Math.ceil(fall - 3) * DuelMath.protectionKept(enchantments(opp, Enchantment.protection) + feather(opp));
    } else if ((pendingBurning || opp.isBurning()) && !self.isPotionActive(Potion.fireResistance)) {
      // both have the same kit. without Fire Resistance on you, they have none either.
      cause = "fire";
      damage = DuelMath.protectionKept(enchantments(opp, Enchantment.protection) + fireProtection(opp));
    } else {
      cause = "unknown";
    }
    damage(damage);
    damageTaken += damage;
    DuelLog.line("hurt them (" + cause + ") attack-age=" + pendingAttackAge + " est-dmg=" + DuelLog.f(damage) + " est-hp="
        + DuelLog.f(health));
  }

  /**
   * Returns how far the opponent dropped from their highest point in the last two seconds.
   */
  private double fallen(EntityPlayer opp) {
    int n = Math.min(heightCount, HEIGHTS);
    if (n == 0) return 0;
    double top = Double.NEGATIVE_INFINITY;
    for (int i = 0; i < n; i++) top = Math.max(top, heights[i]);
    return top - sy(opp);
  }

  private EntityPlayer adopt(EntityPlayer player) {
    opponent = new WeakReference<>(player);
    if (opponentName.isEmpty()) opponentName = name(player);
    return player;
  }

  private static String name(EntityPlayer player) {
    return player.getGameProfile() == null || player.getGameProfile().getName() == null ? "" : player.getGameProfile().getName();
  }

  private void start(String name) {
    Minecraft mc = Minecraft.getMinecraft();
    you.clear();
    them.clear();
    kitPots = ownPots = mc.thePlayer == null ? 0 : healingPots(mc.thePlayer);
    active = true;
    fromChat = false;
    uncertain = false;
    generation++;
    opponent.clear();
    opponentName = name == null ? "" : name;
    lastHitTick = ticks;
    oppSeenTick = ticks;
    leftAt = -1;
    health = 20;
    absorption = 0;
    regenTicks = 0;
    eatingSince = -1;
    pendingHurt = -1;
    pendingOwnAt = -1;
    ownHitsMeasured = 0;
    ownDamageSeen = false;
    oppWeapon = null;
    oppStill = 0;
    haveOpp = false;
    heightCount = 0;
    healedByPots = healedNaturally = healedByApples = damageTaken = 0;
    thrown.clear();
    ownHeals.clear();
    // both sides got the same kit, so their hunger starts where yours is
    if (mc.thePlayer != null) food.set(mc.thePlayer.getFoodStats().getFoodLevel(), mc.thePlayer.getFoodStats().getSaturationLevel());
    DuelLog.line("start vs " + opponentName);
  }

  /**
   * Ends the fight and clears its numbers.
   */
  private void end() {
    if (!active) return;
    active = false;
    uncertain = false;
    fromChat = false;
    generation++;
    endedAt = ticks;
    opponent.clear();
    opponentName = "";
    clearEvents();
    you.clear();
    them.clear();
    kitPots = ownPots = 0;
  }

  /**
   * Returns the number of Instant Health splash potions in your inventory, including the one on the cursor.
   */
  private static int healingPots(EntityPlayer self) {
    int count = 0;
    for (ItemStack stack : self.inventory.mainInventory) count += healingPotion(stack);
    return count + healingPotion(self.inventory.getItemStack());
  }

  /**
   * Returns the number of healing potions in a stack, counted like the Potion counter.
   *
   * <p>This goes by the potion's effects, so potions a server made with its own effects count too.
   */
  private static int healingPotion(ItemStack stack) {
    if (stack == null || !(stack.getItem() instanceof ItemPotion) || !ItemPotion.isSplash(stack.getMetadata())) return 0;
    List<PotionEffect> effects = ((ItemPotion) stack.getItem()).getEffects(stack);
    if (effects != null) for (PotionEffect effect : effects) if (effect.getPotionID() == Potion.heal.id) return stack.stackSize;
    return 0;
  }

  private String summary() {
    return "hits=" + you.hits + ":" + them.hits + " crits=" + you.crits + ":" + them.crits + " blocked=" + you.blocked + ":"
        + them.blocked + " pots=" + you.pots + ":" + them.pots + " left=" + ownPots + ":" + theirPotsLeft() + " lead=" + DuelLog.f(lead()) + (uncertain ? " (?)" : "")
        + " them-est=" + DuelLog.f(health) + "+" + DuelLog.f(absorption) + " them-healed pots=" + DuelLog.f(healedByPots)
        + " regen=" + DuelLog.f(healedNaturally) + " apples=" + DuelLog.f(healedByApples) + " damaged=" + DuelLog.f(damageTaken);
  }

  /**
   * Returns the player who swung at you just now from melee range. Used outside of a match.
   */
  private EntityPlayer attacker(EntityPlayer self) {
    EntityPlayer best = null;
    double bestDistance = MELEE * MELEE;
    for (Object o : world.playerEntities) {
      if (!(o instanceof EntityPlayer) || o == self) continue;
      EntityPlayer p = (EntityPlayer) o;
      double d = meleeDistanceSq(self, p);
      if (d < bestDistance && recent(swingAt, p, RECENT)) {
        best = p;
        bestDistance = d;
      }
    }
    return best;
  }

  /**
   * Whether the opponent is the only other player within melee range.
   */
  private boolean onlyNear(EntityPlayer self, EntityPlayer opp) {
    if (meleeDistanceSq(self, opp) > MELEE * MELEE) return false;
    for (Object o : world.playerEntities) {
      if (o == self || o == opp || !(o instanceof EntityPlayer)) continue;
      if (meleeDistanceSq(self, (EntityPlayer) o) < MELEE * MELEE) return false;
    }
    return true;
  }

  /**
   * Returns the squared distance from you to where the server last put another player.
   */
  private static double meleeDistanceSq(EntityPlayer self, EntityPlayer other) {
    return distanceSq(self.posX - sx(other), self.posY - sy(other), self.posZ - sz(other));
  }

  /**
   * Returns where the server last put an entity, as what is drawn lags behind it.
   */
  private static double sx(Entity e) { return e.serverPosX / 32.0; }

  private static double sy(Entity e) { return e.serverPosY / 32.0; }

  private static double sz(Entity e) { return e.serverPosZ / 32.0; }

  private boolean recent(Map<Integer, Integer> map, Entity entity, int window) {
    Integer at = map.get(entity.getEntityId());
    return at != null && ticks - at <= window;
  }

  private void prune(Map<Integer, Integer> map, int window) {
    for (Iterator<Integer> it = map.values().iterator(); it.hasNext(); ) if (ticks - it.next() > window) it.remove();
  }

  private static double distanceSq(double dx, double dy, double dz) {
    return dx * dx + dy * dy + dz * dz;
  }

  private static int floor(double value) {
    int i = (int) value;
    return value < i ? i - 1 : i;
  }

  /**
   * Returns the damage your hit did to the target.
   *
   * <p>This accounts for the weapon, your Strength, the crit, their block, armour and Protection.
   */
  private static float yourDamage(EntityPlayer self, ItemStack held, EntityPlayer target, boolean crit, boolean blocking) {
    int strength = 0;
    PotionEffect boost = self.getActivePotionEffect(Potion.damageBoost);
    if (boost != null) strength += boost.getAmplifier() + 1;
    PotionEffect weak = self.getActivePotionEffect(Potion.weakness);
    if (weak != null) strength -= weak.getAmplifier() + 1;
    float damage = DuelMath.melee(attribute(held), sharpness(held), strength, crit);
    if (blocking) damage = DuelMath.blocked(damage);
    return DuelMath.armour(damage, armourPoints(target)) * DuelMath.protectionKept(enchantments(target, Enchantment.protection));
  }

  private static boolean weapon(ItemStack held) {
    return held != null && (held.getItem() instanceof ItemSword || held.getItem() instanceof ItemTool);
  }

  /**
   * Returns the attack damage of an item, which is the player's 1 plus the weapon.
   */
  private static float attribute(ItemStack held) {
    Item item = held == null ? null : held.getItem();
    if (item instanceof ItemSword) return DuelMath.weapon(DuelMath.SWORD, DuelMath.material(((ItemSword) item).getToolMaterialName()));
    if (item instanceof ItemTool) {
      int kind = item instanceof ItemAxe ? DuelMath.AXE : item instanceof ItemPickaxe ? DuelMath.PICKAXE : item instanceof ItemSpade ? DuelMath.SHOVEL : DuelMath.FIST;
      return DuelMath.weapon(kind, DuelMath.material(((ItemTool) item).getToolMaterialName()));
    }
    return DuelMath.weapon(DuelMath.FIST, 0);
  }

  private static int sharpness(ItemStack held) {
    return held == null ? 0 : EnchantmentHelper.getEnchantmentLevel(Enchantment.sharpness.effectId, held);
  }

  private static int armourPoints(EntityPlayer target) {
    int points = 0;
    for (int slot = 1; slot <= 4; slot++) {
      ItemStack piece = target.getEquipmentInSlot(slot);
      if (piece != null && piece.getItem() instanceof ItemArmor) points += ((ItemArmor) piece.getItem()).damageReduceAmount;
    }
    return points;
  }

  /**
   * Returns the summed protection factor of the target's armour for an enchantment.
   */
  private static int enchantments(EntityPlayer target, Enchantment enchantment) {
    int factor = 0;
    for (int slot = 1; slot <= 4; slot++) {
      ItemStack piece = target.getEquipmentInSlot(slot);
      if (piece != null) factor += DuelMath.protectionFactor(EnchantmentHelper.getEnchantmentLevel(enchantment.effectId, piece));
    }
    return factor;
  }

  private static int feather(EntityPlayer target) {
    ItemStack boots = target.getEquipmentInSlot(1);
    return boots == null ? 0 : DuelMath.featherFactor(EnchantmentHelper.getEnchantmentLevel(Enchantment.featherFalling.effectId, boots));
  }

  private static int fireProtection(EntityPlayer target) {
    int factor = 0;
    for (int slot = 1; slot <= 4; slot++) {
      ItemStack piece = target.getEquipmentInSlot(slot);
      if (piece != null) factor += DuelMath.fireFactor(EnchantmentHelper.getEnchantmentLevel(Enchantment.fireProtection.effectId, piece));
    }
    return factor;
  }

  private void damage(float amount) {
    float soaked = Math.min(absorption, amount);
    absorption -= soaked;
    // they are alive while the fight goes on, so the estimate never reaches 0 on its own
    health = Math.max(0.5f, health - (amount - soaked));
  }

  /**
   * Heals the estimate.
   *
   * @return The health which was actually added, as health is limited to 20.
   */
  private float heal(float amount) {
    float before = health;
    health = Math.min(20, health + amount);
    return health - before;
  }

  /**
   * Tracks who threw each potion and its flight. When one breaks, this decides who it counts for and what it healed the
   * opponent.
   */
  private void potions(EntityPlayer self, EntityPlayer opp) {
    List<?> entities = world.loadedEntityList;
    for (int i = 0, n = entities.size(); i < n; i++) {
      Object o = entities.get(i);
      if (!(o instanceof EntityPotion)) continue;
      EntityPotion potion = (EntityPotion) o;
      if (potion.isDead) continue;
      Thrown t = thrown.get(potion.getEntityId());
      if (t == null) {
        t = new Thrown(thrower(self, potion));
        thrown.put(potion.getEntityId(), t);
        if (DuelLog.ON && active) {
          EntityPlayer by = t.by.get();
          DuelLog.line("potion seen id=" + potion.getEntityId() + " by=" + (by == null ? "?" : by == self ? "you" : name(by)) + " at "
              + DuelLog.f(potion.posX) + " " + DuelLog.f(potion.posY) + " " + DuelLog.f(potion.posZ) + " motion "
              + DuelLog.f(potion.motionX) + " " + DuelLog.f(potion.motionY) + " " + DuelLog.f(potion.motionZ));
        }
      }
      t.seenAt = ticks;
      t.add(potion.posX, potion.posY, potion.posZ);
    }
    for (int[] splash : splashes) broke(splash, self, opp);
    splashes.clear();
    for (Iterator<Thrown> it = thrown.values().iterator(); it.hasNext(); ) if (ticks - it.next().seenAt > POTION_MEMORY) it.remove();
  }

  /**
   * Returns the player a new potion came from. This is the one whose eyes are nearest to it, within three blocks.
   */
  private EntityPlayer thrower(EntityPlayer self, EntityPotion potion) {
    EntityPlayer best = null;
    double bestDistance = 3 * 3;
    for (Object o : world.playerEntities) {
      if (!(o instanceof EntityPlayer)) continue;
      EntityPlayer p = (EntityPlayer) o;
      double x = p == self ? p.posX : sx(p), y = p == self ? p.posY : sy(p), z = p == self ? p.posZ : sz(p);
      double d = distanceSq(x - potion.posX, y + p.getEyeHeight() - potion.posY, z - potion.posZ);
      if (d < bestDistance) {
        best = p;
        bestDistance = d;
      }
    }
    return best;
  }

  /**
   * Handles a broken potion.
   *
   * <p>Its position is the one of its flight inside the block the server named (the tick it hit), or else its last known
   * one inside that block. If it was never seen, it broke at someone's feet and the middle of the block is used.
   */
  private void broke(int[] splash, EntityPlayer self, EntityPlayer opp) {
    int bx = splash[0], by = splash[1], bz = splash[2], data = splash[3];
    double cx = bx + .5, cy = by + .5, cz = bz + .5;
    Integer best = null;
    int bestIndex = -1;
    double bestDistance = 3 * 3;
    for (Map.Entry<Integer, Thrown> e : thrown.entrySet()) {
      Thrown t = e.getValue();
      int inside = t.inside(bx, by, bz);
      int i = inside >= 0 ? inside : t.newest();
      // a potion that flew through the block beats one that is only near it
      double d = inside >= 0 ? -1 : distanceSq(t.path[i] - cx, t.path[i + 1] - cy, t.path[i + 2] - cz);
      if (d < bestDistance) {
        best = e.getKey();
        bestIndex = i;
        bestDistance = d;
        if (inside >= 0) break;
      }
    }
    Thrown t = best == null ? null : thrown.remove(best);
    EntityPlayer thrower;
    double x, y, z;
    String how;
    if (t != null) {
      thrower = t.by.get();
      x = clamp(t.path[bestIndex], bx);
      y = clamp(t.path[bestIndex + 1], by);
      z = clamp(t.path[bestIndex + 2], bz);
      how = bestDistance < 0 ? "path" : "near";
    } else {
      x = cx;
      y = by + 0.25;
      z = cz;
      thrower = nearestFeet(self, cx, by, cz, 2.5);
      how = "unseen";
    }
    if (!active || !DuelMath.healing(data)) return;
    if (thrower == self) you.pots++;
    else if (thrower != null && thrower == opp) them.pots++;
    int amplifier = DuelMath.amplifier(data);
    String who = thrower == null ? "?" : thrower == self ? "you" : name(thrower);
    if (DuelLog.ON) {
      // for diagnostics, store what this method says your own heal is, by how old the position of you it uses is
      StringBuilder own = new StringBuilder();
      for (int k = 0; k < 8; k++) {
        double d = distanceSq(ownPath[3 * k] - x, ownPath[3 * k + 1] - y, ownPath[3 * k + 2] - z);
        own.append(k == 0 ? "" : ",").append(DuelLog.f(Math.sqrt(d))).append('/').append(healAt(amplifier, ownPath[3 * k] - x,
            ownPath[3 * k + 1] - y, ownPath[3 * k + 2] - z));
      }
      ownHeals.add(new OwnHeal(ticks, ownHealthBefore, "by=" + who + " " + how + " you-dist/heal by age " + own));
    }
    if (opp == null) {
      // the opponent is out of sight. this may have been theirs, and what it healed is unknown.
      if (thrower == null) uncertain = true;
      DuelLog.line("potion broke by=" + who + " " + how + " (opponent out of sight)");
      return;
    }
    double dx = sx(opp) - x, dy = sy(opp) - y, dz = sz(opp) - z;
    float healed;
    if (t != null) {
      healed = healAt(amplifier, -dx, -dy, -dz);
    } else {
      // somewhere in that block, so use the average over it
      float sum = 0;
      for (int i = 0; i < 4; i++)
        for (int j = 0; j < 4; j++)
          for (int k = 0; k < 4; k++)
            sum += healAt(amplifier, bx + (i + .5) / 4 - sx(opp), by + (j + .5) / 4 - sy(opp), bz + (k + .5) / 4 - sz(opp));
      healed = sum / 64;
    }
    // Minemen heals whoever threw it fully, wherever it broke near them (4 hearts from Heal II). others are healed by
    // distance.
    if (thrower == opp && openServer() && distanceSq(dx, dy, dz) < 16) healed = DuelMath.splashHeal(amplifier, 0, true);
    healedByPots += heal(healed);
    DuelLog.line("potion broke by=" + who + " " + how + " block " + bx + " " + by + " " + bz + " at " + DuelLog.f(x) + " " + DuelLog.f(y)
        + " " + DuelLog.f(z) + " them " + DuelLog.f(sx(opp)) + " " + DuelLog.f(sy(opp)) + " " + DuelLog.f(sz(opp)) + " dist-them="
        + DuelLog.f(Math.sqrt(distanceSq(dx, dy, dz))) + " est-heal=" + DuelLog.f(healed) + " est-hp=" + DuelLog.f(health));
  }

  /**
   * Logs what your health did after a potion broke, next to what the method says it heals you. Only used for
   * diagnostics.
   */
  private void ownHealCheck(EntityPlayer self) {
    for (Iterator<OwnHeal> it = ownHeals.iterator(); it.hasNext(); ) {
      OwnHeal h = it.next();
      if (ticks - h.at < 4) continue;
      it.remove();
      DuelLog.line("own-heal actual=" + DuelLog.f(self.getHealth() - h.before) + " " + h.predicted);
    }
  }

  /**
   * Returns what a splash heals a player whose feet are at an offset from the potion. The reach is 4 blocks, less
   * upwards.
   */
  private static float healAt(int amplifier, double dx, double dy, double dz) {
    // the potion reaches players whose box is within 2 blocks of its own, up or down
    if (dy > 2.25 || dy < -3.8) return 0;
    return DuelMath.splashHeal(amplifier, distanceSq(dx, dy, dz), false);
  }

  private static double clamp(double value, int block) {
    return Math.max(block, Math.min(block + 0.999, value));
  }

  /**
   * Returns the player whose feet are nearest to a point, within {@code reach} blocks.
   */
  private EntityPlayer nearestFeet(EntityPlayer self, double x, double y, double z, double reach) {
    EntityPlayer best = null;
    double bestDistance = reach * reach;
    for (Object o : world.playerEntities) {
      if (!(o instanceof EntityPlayer)) continue;
      EntityPlayer p = (EntityPlayer) o;
      double px = p == self ? p.posX : sx(p), py = p == self ? p.posY : sy(p), pz = p == self ? p.posZ : sz(p);
      double d = distanceSq(px - x, py - y, pz - z);
      if (d < bestDistance) {
        best = p;
        bestDistance = d;
      }
    }
    return best;
  }

  /**
   * Applies healing over time (golden apples and natural regeneration), and what moving costs the opponent in hunger.
   */
  private void regenerate(EntityPlayer self, EntityPlayer opp) {
    if (!active) return;
    if (opp != null) {
      boolean eating = opp.isEating();
      if (eating && eatingSince < 0) {
        eatingSince = ticks;
        eatingItem = opp.getHeldItem() == null ? null : opp.getHeldItem().copy();
      } else if (!eating && eatingSince >= 0) {
        if (ticks - eatingSince >= 30 && eatingItem != null && eatingItem.getItem() instanceof ItemFood) {
          ItemFood item = (ItemFood) eatingItem.getItem();
          food.eat(item.getHealAmount(eatingItem), item.getSaturationModifier(eatingItem));
          if (item instanceof ItemAppleGold) {
            // the usual golden apple, as enchanted ones are not in duel kits
            absorption = 4;
            regenAmplifier = 1;
            regenTicks = 100;
          }
          DuelLog.line("ate " + item.getClass().getSimpleName() + " est-hp=" + DuelLog.f(health) + " abs=" + DuelLog.f(absorption));
        }
        eatingSince = -1;
      }
      // moving costs hunger as it does for you
      double x = sx(opp), y = sy(opp), z = sz(opp);
      boolean ground = opp.onGround;
      if (haveOpp) {
        double dx = x - oppX, dy = y - oppY, dz = z - oppZ;
        // 1.7 is not told when other players stand on the ground, but their height stays still for a few ticks. their
        // position arrives every other tick, so one still tick is not enough.
        oppStill = dy == 0 ? oppStill + 1 : 0;
        ground |= oppStill >= 2;
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat < 4) {
          if (opp.isInWater()) food.add(0.015f * (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
          else if (ground || oppGround) food.add((opp.isSprinting() ? 0.1f : 0.01f) * (float) flat);
        }
        if (oppGround && !opp.onGround && dy > 0 && !opp.isInWater()) {
          food.add(opp.isSprinting() ? 0.8f : 0.2f);
          ground = false;
          oppStill = 0;
        }
      }
      oppX = x;
      oppY = y;
      oppZ = z;
      oppGround = ground;
      haveOpp = true;
    }
    // Regeneration heals a point every 50 ticks, halved per level.
    if (regenTicks > 0) {
      if (regenTicks % Math.max(1, 50 >> regenAmplifier) == 0) healedByApples += heal(1);
      regenTicks--;
    }
    // natural regeneration heals a point every 4 seconds while their hunger is 18 or more, paid for in saturation
    if (food.tick(health < 20)) healedNaturally += heal(1);
  }

  /**
   * Models the hunger of vanilla 1.8.
   *
   * <p>Exhaustion uses saturation, then food. At 18 food or more one health point comes back every 4 seconds.
   */
  static final class FoodModel {
    int food = 20, timer;
    float saturation = 5, exhaustion;

    void set(int food, float saturation) {
      this.food = food;
      this.saturation = saturation;
      exhaustion = 0;
      timer = 0;
    }

    void add(float amount) { exhaustion = Math.min(exhaustion + amount, 40); }

    void eat(int amount, float modifier) {
      food = Math.min(food + amount, 20);
      saturation = Math.min(saturation + amount * modifier * 2f, food);
    }

    /**
     * Advances by one tick.
     *
     * @return Whether a point was healed.
     */
    boolean tick(boolean hurt) {
      if (exhaustion > 4) {
        exhaustion -= 4;
        if (saturation > 0) saturation = Math.max(saturation - 1, 0);
        else food = Math.max(food - 1, 0);
      }
      if (food >= 18 && hurt) {
        if (++timer >= 80) {
          timer = 0;
          add(3);
          return true;
        }
      } else timer = 0;
      return false;
    }
  }
}
