package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.CameraKey;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.Edits;
import dev.replay.api.PathStyle;
import dev.replay.api.Project;
import dev.replay.api.SoundGroup;
import dev.replay.api.Speed;
import dev.replay.api.Title;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Everything that can be set for the selected clip, title or camera key.
 */
final class Inspector {
  private static final int[] SPEEDS = {25, 50, 100, 200, 400}, BLENDS = {0, 10, 20, 40}, TIMES = {0, 6000, 12000, 18000};
  private static final String[] SPEED_NAMES = {".25x", ".5x", "1x", "2x", "4x"}, BLEND_NAMES = {"Off", "0.5s", "1s", "2s"};
  private static final int[] COLORS = {0xFFFFFF, 0xFFFF55, 0xFFAA00, 0xFF5555, 0x55FF55, 0x55FFFF, 0x5555FF, 0xFF55FF, 0x000000};
  private static final String[] SOUNDS = {"Players", "Hostile", "Neutral", "Blocks", "Weather", "Ambient", "Music", "Note blocks", "Interface", "Microphone"};

  private final EditorScreen screen;
  private final Desk desk;
  private final Form form = new Form();
  private Object shown = "";
  private boolean sounds;

  Inspector(EditorScreen screen, Desk desk) {
    this.screen = screen;
    this.desk = desk;
  }

  void draw(Ui ui, float x, float y, float w, float h) {
    Clip clip = desk.chosenClip();
    Title title = desk.chosenTitle();
    CameraKey key = desk.key();
    Object about = key != null ? "key" : title != null ? Ui.key("title", title.id) : clip != null ? Ui.key("clip", clip.id) : "";
    if (!about.equals(shown)) {
      shown = about;
      form.toTop();
    }
    String name = key != null ? key.playerView ? "Player's view" : "Camera key" : title != null ? "Title"
        : clip == null ? "Nothing selected" : desk.missing(clip) ? "File missing" : Sources.shown(Sources.item(clip.source));
    int many = desk.clips.size() + desk.titles.size();
    if (many > 1) name = T.f("%d selected", many);
    ui.text(ui.trim("§l" + name, w - 44, 11), x + 12, y + 17, 11, Look.TEXT);
    ui.iconButton("inspector x", "x", x + w - 28, y + 7, 20, false, true, screen::hideInspector).tip("Close this panel", "Tab");
    ui.rect(x, y + 33, w, ui.px, Look.LINE);
    form.begin(ui, x, y + 34, w, h - 34);
    if (many > 1) several();
    else if (key != null) key(key);
    else if (title != null) title(title);
    else if (clip != null) clip(clip);
    else form.note("Select a clip, a title or a camera key on the timeline to change it here.");
    form.end();
  }

  private void several() {
    if (!desk.clips.isEmpty()) {
      packs(desk.clips);
      form.gap(6);
    }
    float w = form.cell(2);
    form.ui.button("copy all", "Copy", "copy", form.x, form.y, w, 21, Ui.RAISED, true, desk::copy).tip("Copy", "Ctrl+C");
    form.ui.button("delete all", "Delete", "trash-2", form.third(1, 2), form.y, w, 21, Ui.DANGEROUS, true, desk::delete).tip("Delete", "Del");
    form.row(26);
  }

  /**
   * Change the clip.
   *
   * <p>A drag shows the change at once and becomes one step at its end.
   */
  private void set(Clip next, boolean done) {
    Project p = Edits.update(desk.settled(), next);
    if (done) desk.edit(p);
    else desk.live(p);
  }

  private static int index(int[] values, int value) {
    for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
    return -1;
  }

  private void clip(Clip clip) {
    Project p = desk.now();
    int at = p.clips.indexOf(clip);
    form.note(clip.duration() == clip.end - clip.start ? T.f("%s long", Words.time(clip.duration()))
        : T.f("%s long, %s on the timeline", Words.time(clip.end - clip.start), Words.time(clip.duration())));
    double rate = 100.0 * clip.speed.num / clip.speed.den;
    int speed = -1;
    for (int i = 0; i < SPEEDS.length; i++) if (Math.abs(SPEEDS[i] - rate) < 0.01) speed = i;
    form.number("speed", T.in("clips", "Speed"), rate / 100, 2, 0.05, form.x, form.w,
        (v, done) -> set(clip.withSpeed(Speed.of(Math.max(10, (int) Math.round(v * 100)), 100)), done));
    form.row(24);
    form.choice("speeds", null, SPEED_NAMES, speed, null, i -> set(clip.withSpeed(Speed.of(SPEEDS[i], 100)), true));
    packs(desk.clips);
    form.choice("fade in", "Fade in", BLEND_NAMES, index(BLENDS, clip.fadeIn), null, i -> set(clip.withFadeIn(BLENDS[i]), true));
    form.choice("fade out", "Fade out", BLEND_NAMES, index(BLENDS, clip.fadeOut), null, i -> set(clip.withFadeOut(BLENDS[i]), true));
    if (at < p.clips.size() - 1)
      form.choice("blend", "Blend into the next clip", BLEND_NAMES, index(BLENDS, clip.crossfade), "The preview cuts here. The video blends the two clips",
          i -> set(clip.withCrossfade(BLENDS[i]), true));
    form.head("Sound");
    boolean silent = clip.volume == 0;
    form.slider("volume", "Volume", silent ? T.t("Muted") : T.percent(String.valueOf(Math.round(clip.volume * 100))), clip.volume / 2, "The whole clip, up to 200%",
        (f, done) -> set(clip.withVolume(Math.round(f * 40) / 20F), done));
    form.toggle("mute", "Mute", silent, null, () -> set(clip.withVolume(silent ? 1 : 0), true));
    form.toggle("sounds", "Volume of each kind", sounds, null, () -> sounds = !sounds);
    if (sounds)
      for (SoundGroup group : SoundGroup.values()) {
        float volume = clip.volume(group);
        form.slider(group, SOUNDS[group.ordinal()], Math.round(volume * 100) + "%", volume / 2, null, (f, done) -> {
          Map<SoundGroup, Float> volumes = new EnumMap<>(SoundGroup.class);
          volumes.putAll(clip.volumes);
          float to = Math.round(f * 40) / 20F;
          if (to == 1) volumes.remove(group);
          else volumes.put(group, to);
          set(clip.withVolumes(volumes), done);
        });
      }
    form.head("Camera");
    camera(clip, at);
    form.head("Picture");
    int day = clip.timeOfDay == null ? -1 : clip.timeOfDay;
    String[] names = {"Rec.", "Rise", "Noon", T.in("sun", "Set"), "Night"};
    form.choice("time", "Time of day", names, day < 0 ? 0 : index(TIMES, day) + 1 == 0 ? -1 : index(TIMES, day) + 1,
        "As recorded, sunrise, noon, sunset or midnight", i -> set(clip.withTimeOfDay(i == 0 ? null : TIMES[i - 1]), true));
    form.slider("clock", "Clock", day < 0 ? T.t("As recorded") : clock(day), Math.max(0, day) / 23750F, null,
        (f, done) -> set(clip.withTimeOfDay(Math.round(f * 95) * 250), done));
    if (Prefs.data.export.blur || Prefs.data.export.resamples())
      form.toggle("blur", Prefs.data.export.resamples() ? "Resample" : "Motion blur", !clip.skipBlur, "Only for this clip. The export has it on", () -> set(clip.withSkipBlur(!clip.skipBlur), true));
    form.gap(8);
    float w = form.cell(2);
    form.ui.button("duplicate", "Duplicate", "copy", form.x, form.y, w, 21, Ui.RAISED, true, () -> desk.duplicate(clip.id));
    form.ui.button("delete clip", "Delete", "trash-2", form.third(1, 2), form.y, w, 21, Ui.DANGEROUS, true, desk::delete).tip("Delete", "Del");
    form.row(24);
  }

  /**
   * Add the resource packs of the selected clips, with those that lie on top of a pack above it.
   */
  private void packs(Collection<Integer> selected) {
    Ui ui = form.ui;
    Project p = desk.now();
    List<String> now = null;
    boolean first = true, mixed = false;
    for (Clip clip : p.clips) {
      if (!selected.contains(clip.id)) continue;
      mixed |= !first && !Objects.equals(now, clip.packs);
      if (first) now = clip.packs;
      first = false;
    }
    List<String> packs = mixed ? null : now;
    boolean mixedNow = mixed;
    Collection<Integer> ids = new ArrayList<>(selected);
    form.name("Resource pack");
    float size = 21, step = 24;
    boolean stack = packs != null && !packs.isEmpty();
    for (int i = stack ? packs.size() - 1 : 0; i > 0; i--) {
      int at = i;
      String pack = packs.get(i);
      Object row = Ui.key("pack on top", pack);
      boolean gone = PackNames.missing(pack);
      ui.fill(form.x, form.y, form.w, size, 5, 0xFF16191F);
      PackNames.icon(ui, pack, form.x + 4, form.y + 3.5F, 14);
      ui.text(ui.trim(PackNames.shown(pack), form.w - 50), form.x + 24, form.y + size / 2, gone ? Look.MUTED : Look.SOFT);
      if (gone) ui.zone(row, form.x, form.y, form.w - 24, size).tip("Not found");
      ui.iconButton(Ui.key(row, "x"), "x", form.x + form.w - size, form.y, size, false, true, () -> {
        List<String> next = new ArrayList<>(packs);
        next.remove(at);
        packs(ids, next);
      }).tip("Remove");
      form.row(step);
    }
    String main = stack ? packs.get(0) : null;
    float left = form.x, top = form.y, wide = form.w - (stack ? size + 4 : 0);
    String shown = mixed ? T.t("Mixed") : packs == null ? T.t("Your current packs") : stack ? PackNames.shown(main) : T.t("Minecraft default");
    ui.picker("pack", shown, mixed ? 0 : 17, left, top, wide, size, () -> screen.open(new PackMenu(screen, form.w, packs, mixedNow, false,
        Collections.emptyList(), picked -> {
          List<String> next = picked;
          if (picked != null && !picked.isEmpty() && stack) {
            next = new ArrayList<>(picked);
            for (int i = 1; i < packs.size(); i++) if (!packs.get(i).equals(picked.get(0))) next.add(packs.get(i));
          }
          packs(ids, next);
        }).underRight(left + form.w + 3, top, top + size)));
    if (!mixed && packs == null) ui.icon("package", left + 6, top + 4.5F, 12, Look.MUTED);
    else if (!mixed) PackNames.icon(ui, main, left + 4, top + 3.5F, 14);
    if (stack) ui.iconButton("pack plus", "plus", left + form.w - size, top, size, false, true, () -> screen.open(new PackMenu(screen, form.w, null, false, true,
        packs, picked -> {
          List<String> next = new ArrayList<>(packs);
          next.addAll(picked);
          packs(ids, next);
        }).underRight(left + form.w + 3, top, top + size))).tip("Add a pack on top");
    form.row(step);
    if (PackNames.allMissing(packs)) form.note("Not found, using your current packs");
    boolean others = false;
    for (Clip clip : p.clips) others |= !Objects.equals(clip.packs, now);
    if (others && !mixed) {
      ui.button("packs for all", "Use for all clips", null, form.x, form.y, form.w, size, Ui.RAISED, true, () -> {
        List<Integer> all = new ArrayList<>();
        for (Clip clip : desk.now().clips) all.add(clip.id);
        packs(all, packs);
      });
      form.row(step);
    }
    form.gap(4);
  }

  private void packs(Collection<Integer> ids, List<String> packs) {
    desk.edit(Edits.packs(desk.now(), ids, packs));
  }

  private void camera(Clip clip, int at) {
    int keys = 0;
    for (CameraKey key : clip.keys) if (key.tick >= clip.start && key.tick < clip.end) keys++;
    if (keys == 0 && !Edits.activeKeys(desk.now(), at).isEmpty())
      form.note("Goes on with the camera path of the clip beside it. To stop it, add a camera key here and turn on Player's view from here.");
    else if (keys == 0) form.note("Shows what the player saw. Press F to fly, then I to add a camera key.");
    else if (keys == 1) form.note("One camera key: its view is held for the whole clip.");
    else form.note(T.n(keys, "Follows a path through %d key. / Follows a path through %d keys."));
    if (!clip.keys.isEmpty()) {
      String[] styles = {"Smooth", "Momentum", T.in("clips", "Linear")};
      form.choice("path", null, styles, clip.path.ordinal(), null, i -> set(clip.withPath(PathStyle.values()[i]), true));
      form.ui.button("no keys", "Use the player's view", "eye", form.x, form.y, form.w, 21, Ui.RAISED, true, () -> desk.edit(Edits.clearKeys(desk.now(), clip.id)))
          .tip("Removes the camera keys of this clip");
      form.row(24);
    }
  }

  private static String clock(int time) {
    int minutes = Math.floorMod(time + 6000, 24000) * 60 / 1000;
    return minutes / 60 + ":" + (minutes % 60 < 10 ? "0" : "") + minutes % 60;
  }

  private void set(Title next, boolean done) {
    Project p = Edits.update(desk.settled(), next);
    if (done) desk.edit(p);
    else desk.live(p);
  }

  void focusTitle(Ui ui) {
    TextBox box = form.box("text");
    Title title = desk.chosenTitle();
    if (title == null) return;
    box.text(title.text);
    ui.focus(box);
    box.selectAll();
  }

  private void title(Title title) {
    TextBox box = form.line("text", null, title.text, "Text", 200, null, text -> {
      Title now = desk.chosenTitle();
      if (now != null) set(now.withText(text), true);
    });
    box.lines = box.keeps = true;
    box.typing = text -> {
      Title now = desk.chosenTitle();
      if (now != null) set(now.withText(text), false);
    };
    form.note("Shift+Enter starts a new line.");
    form.slider("size", "Size", T.percent(String.valueOf(Math.round(title.size / 0.06F * 100))), (title.size - 0.02F) / 0.23F, null,
        (f, done) -> set(title.withSize(0.02F + Math.round(f * 46) * 0.005F), done));
    form.slider("x", "Across", T.percent(String.valueOf(Math.round(title.x * 100))), title.x, null, (f, done) -> set(title.withX(Math.round(f * 100) / 100F), done));
    form.slider("y", "Down", T.percent(String.valueOf(Math.round(title.y * 100))), title.y, null, (f, done) -> set(title.withY(Math.round(f * 100) / 100F), done));
    form.gap(4);
    String[] backs = {"None", "Box", "Rounded"};
    form.choice("back", "Background", backs, title.back.ordinal(), null, i -> set(title.withBack(Title.Back.values()[i]), true));
    Ui ui = form.ui;
    ui.text("Color", form.x, form.y + 7, Look.MUTED);
    form.row(16);
    float size = 15, step = (form.w - size) / COLORS.length;
    for (int i = 0; i <= COLORS.length; i++) {
      boolean own = i == COLORS.length;
      int rgb = own ? title.argb & 0xFFFFFF : COLORS[i];
      boolean chosen = own ? index(COLORS, title.argb & 0xFFFFFF) < 0 : rgb == (title.argb & 0xFFFFFF);
      Object id = Ui.key("colour", i);
      float x = form.x + i * step, y = form.y, t = ui.hot(id), on = ui.lit(id, chosen);
      if (own && !chosen) {
        ui.fill(x, y, size, size, 5, Look.mix(0xFF1B1E25, 0xFF262A33, t));
        ui.icon("plus", x + 3, y + 3, 9, Look.mix(Look.MUTED, Look.TEXT, t));
      } else ui.fill(x, y, size, size, 5, 0xFF000000 | rgb);
      ui.outline(x, y, size, size, 5, Look.mix(Look.mix(0x38FFFFFF, 0x80FFFFFF, t), Look.ACCENT, on));
      if (on > 0.01F) ui.outline(x - 2, y - 2, size + 4, size + 4, 6.5F, Look.alpha(Look.ACCENT, on));
      ui.zone(id, x, y, size, size).tip(own ? "Any color" : null).click(() -> {
        if (own) screen.open(new Colors(title.argb, (argb, done) -> {
          Title now = desk.chosenTitle();
          if (now != null) set(now.withArgb(argb), done);
        }).underRight(x + size, y, y + size));
        else set(title.withArgb(title.argb & 0xFF000000 | rgb), true);
      });
    }
    form.row(26);
    form.slider("fade", "Fade", title.fade == 0 ? T.t("Off") : Words.seconds(title.fade), title.fade / 40F, "How long it takes to appear and to go",
        (f, done) -> set(title.withFade(Math.round(f * 40)), done));
    form.gap(4);
    form.note(T.f("From %s, %s long. Drag it on the timeline.", Words.time(title.start), Words.time(title.end - title.start)));
    form.ui.button("delete title", "Delete title", "trash-2", form.x, form.y, form.w, 21, Ui.DANGEROUS, true, desk::delete).tip("Delete", "Del");
    form.row(24);
  }

  private void pose(CameraKey key, CameraPose pose, boolean done) {
    Project p = Edits.putKey(desk.settled(), desk.keyClip, key.withPose(pose));
    if (done) desk.edit(p);
    else desk.live(p);
  }

  private void key(CameraKey key) {
    Clip clip = desk.now().clip(desk.keyClip);
    form.note(T.f("At %s", Words.time(desk.now().timelineTick(desk.now().clips.indexOf(clip), key.tick))));
    CameraPose pose = key.pose;
    if (key.playerView) form.note("From here on the video shows what the player saw, until the next key with a view of its own.");
    else {
      float w = form.cell(2), left = form.x, right = form.third(1, 2);
      float turns = Math.max(form.ui.width("Yaw"), Math.max(form.ui.width("Pitch"), form.ui.width("Tilt")));
      form.number("kx", "X", pose.x, 2, 0.1, left, w, (v, done) -> pose(key, pose.withX(v), done));
      form.number("yaw", "Yaw", pose.yaw, 1, 0.5, right, w, turns, (v, done) -> pose(key, pose.withYaw((float) v), done));
      form.row(25);
      form.number("ky", "Y", pose.y, 2, 0.1, left, w, (v, done) -> pose(key, pose.withY(v), done));
      form.number("pitch", "Pitch", pose.pitch, 1, 0.5, right, w, turns, (v, done) -> pose(key, pose.withPitch((float) v), done));
      form.row(25);
      form.number("kz", "Z", pose.z, 2, 0.1, left, w, (v, done) -> pose(key, pose.withZ(v), done));
      form.number("roll", "Tilt", pose.roll, 1, 0.5, right, w, turns, (v, done) -> pose(key, pose.withRoll((float) v), done));
      form.row(25);
      form.number("fov", "FOV", pose.fov, 0, 1, left, w, (v, done) -> pose(key, pose.withFov((float) v), done));
      form.row(28);
    }
    String[] easings = {T.in("clips", "Linear"), "In", "Out", "Both", "Cut"};
    form.choice("easing", "Easing to the next key", easings, key.easing.ordinal(), "Steady, slow start, slow end, both, or hold and jump",
        i -> desk.edit(Edits.putKey(desk.now(), desk.keyClip, key.withEasing(CameraKey.Easing.values()[i]))));
    boolean hard = key.easing == CameraKey.Easing.LINEAR || key.easing == CameraKey.Easing.CUT;
    if (beside(clip, key)) form.note(hard ? "Next to a player's view this switches hard. In, Out and Both glide there." : "Glides to and from the player's view.");
    form.ui.button("take view", "Use the current view", "video", form.x, form.y, form.w, 21, Ui.RAISED, desk.session != null, desk::takeView)
        .tip("Fly somewhere first (F), then press this");
    form.row(26);
    form.toggle("player view", "Player's view from here", key.playerView, null, () -> desk.edit(Edits.putKey(desk.now(), desk.keyClip, key.withPlayerView(!key.playerView))));
    form.gap(4);
    form.ui.button("delete key", "Delete key", "trash-2", form.x, form.y, form.w, 21, Ui.DANGEROUS, true, desk::delete).tip("Delete", "Del");
    form.row(24);
  }

  /**
   * Whether only one of this key and the next is a player's view.
   */
  private static boolean beside(Clip clip, CameraKey key) {
    int i = clip.keys.indexOf(key);
    return i >= 0 && i + 1 < clip.keys.size() && clip.keys.get(i + 1).playerView != key.playerView;
  }
}
