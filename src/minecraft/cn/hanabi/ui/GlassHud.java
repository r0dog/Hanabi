package cn.hanabi.ui;

import cn.hanabi.features.LocalRules;
import cn.hanabi.module.ClientModule;
import cn.hanabi.module.Setting;
import java.awt.geom.Point2D;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import org.lwjgl.opengl.GL11;

/**
 * The liquid glass HUD: brand and frame rate, the active module list, the scoreboard, a status bar,
 * the target panel, toggle notices, and the smaller pieces other features put on screen: name tags,
 * the item counter, the waypoint, the radar, match notices and banners. Standalone pieces are clear
 * lenses, panels are frosted cards. Each widget can be dragged in the ClickGUI's HUD layout mode;
 * positions are stored as a fraction of the free space so they survive a window resize. Sizes are
 * design units (see Glass).
 */
public final class GlassHud {
    private GlassHud() {}

    static final class Widget {
        final String id;
        float x, y, w, h, u = -1, v = -1;
        boolean shown, loaded, dirty;
        Widget(String id) { this.id = id; }
    }

    private static final Widget BRAND = new Widget("brand"), LIST = new Widget("list"), BOARD = new Widget("board"),
            STATUS = new Widget("status"), TARGET = new Widget("target"), COUNTER = new Widget("counter"),
            WAYPOINT = new Widget("waypoint"), RADAR = new Widget("radar");
    private static final Widget[] WIDGETS = {BRAND, LIST, BOARD, STATUS, TARGET, COUNTER, WAYPOINT, RADAR};
    private static final float MARGIN = 20;
    private static final DecimalFormat ONE = new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.ROOT));

    public static boolean active(Minecraft mc) {
        return mc.getHanabi().hud.glassStyle();
    }

    private static boolean stale = true;
    private static long frames;

    /** Called once per frame when the world has been drawn: the next glass piece takes a new snapshot of it. */
    public static void newFrame() {
        stale = true;
        frames++;
    }

    /** One snapshot of the game view serves every HUD piece of a frame. */
    private static void snapshot() {
        if (!stale) return;
        LiquidGlass.capture();
        stale = false;
    }

    /** Design units per GUI unit, for features that work out their place in the game's GUI units. */
    private static float perGui(Minecraft mc) {
        return new ScaledResolution(mc).getScaleFactor() / Glass.scaleFor(mc);
    }

    // ---------- placement ----------

    private static void place(Minecraft mc, Widget widget, float w, float h, float defaultX, float defaultY) {
        if (!widget.loaded) {
            Point2D.Float saved = mc.getHanabi().config().panelPosition("glass_hud." + widget.id);
            if (saved != null) { widget.u = saved.x; widget.v = saved.y; }
            widget.loaded = true;
        }
        widget.w = w;
        widget.h = h;
        boolean custom = widget.u >= 0 && widget.v >= 0;
        widget.x = custom ? widget.u * Math.max(0, Glass.W - w) : defaultX;
        widget.y = custom ? widget.v * Math.max(0, Glass.H - h) : defaultY;
        widget.shown = true;
    }

    static Object pick(float mx, float my) {
        for (int i = WIDGETS.length - 1; i >= 0; i--) {
            Widget w = WIDGETS[i];
            if (w.shown && mx >= w.x - 5 && mx < w.x + w.w + 5 && my >= w.y - 5 && my < w.y + w.h + 5) return w;
        }
        return null;
    }

    static float[] bounds(Object widget) {
        Widget w = (Widget) widget;
        return new float[]{w.x, w.y, w.w, w.h};
    }

    static void move(Minecraft mc, Object widget, float x, float y) {
        Widget w = (Widget) widget;
        float roomX = Math.max(1, Glass.W - w.w), roomY = Math.max(1, Glass.H - w.h);
        w.u = Math.max(0, Math.min(roomX, x)) / roomX;
        w.v = Math.max(0, Math.min(roomY, y)) / roomY;
        w.dirty = true;
    }

    static void store(Minecraft mc) {
        for (Widget w : WIDGETS) {
            if (!w.dirty) continue;
            mc.getHanabi().config().setPanelPosition("glass_hud." + w.id, w.u, w.v);
            w.dirty = false;
        }
    }

    static void reset(Minecraft mc) {
        for (Widget w : WIDGETS) {
            if (w.u < 0 && w.v < 0) continue;
            w.u = w.v = -1;
            w.dirty = true;
        }
        store(mc);
    }

    // ---------- frame ----------

    /** The in-game pass. top is the first free row under vanilla's own upper-right notices, in GUI units. */
    public static void frame(Minecraft mc, float top) {
        if (mc.currentScreen instanceof GlassClickGui) return;
        snapshot();
        Glass.begin(mc);
        try {
            draw(mc, false, top * new ScaledResolution(mc).getScaleFactor() / Glass.k);
        } finally {
            Glass.end();
        }
    }

    /** Draws every widget in design space. In arrange mode hidden widgets show a stand-in and all get a dashed frame. */
    static void draw(Minecraft mc, boolean arrange, float top) {
        for (Widget w : WIDGETS) w.shown = false;
        HudOverlay hud = mc.getHanabi().hud;
        if (hud.isEnabled() || arrange) {
            brand(mc, hud);
            status(mc, hud, arrange);
            measureBoard(mc, arrange);
            list(mc, hud, arrange, top);
            board(mc);
        }
        pieces(mc);
        if (arrange) {
            if (mc.thePlayer != null) target(mc, mc.thePlayer, 1);
            for (Widget w : WIDGETS) if (w.shown) dashed(w.x - 5, w.y - 5, w.w + 10, w.h + 10);
        }
    }

    private static void dashed(float x, float y, float w, float h) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_LINE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_LINE_STIPPLE);
        GL11.glLineStipple(Math.max(1, Math.round(Glass.k * 2)), (short) 0x3333);
        GL11.glLineWidth(1);
        GL11.glColor4f(1, 1, 1, .6f);
        GL11.glBegin(GL11.GL_LINE_LOOP);
        GL11.glVertex2f(x, y); GL11.glVertex2f(x + w, y); GL11.glVertex2f(x + w, y + h); GL11.glVertex2f(x, y + h);
        GL11.glEnd();
        GL11.glPopAttrib();
        GlStateManager.color(1, 1, 1, 1);
    }

    // ---------- brand, status ----------

    private static void brand(Minecraft mc, HudOverlay hud) {
        String fps = hud.showFps.get() ? Minecraft.getDebugFPS() + " FPS" : "";
        float name = Glass.width(mc, "Hanabi", 15, Glass.BOLD);
        float w = 17 + name + (fps.isEmpty() ? 0 : 11 + Glass.width(mc, fps, 13.5f, Glass.REGULAR)) + 17;
        place(mc, BRAND, w, 38, MARGIN, MARGIN);
        LiquidGlass.lens(BRAND.x, BRAND.y, w, 38, 19, 1, 0, .5f);
        Glass.text(mc, "Hanabi", BRAND.x + 17, BRAND.y + 19, 15, Glass.INK, Glass.BOLD);
        if (!fps.isEmpty()) Glass.text(mc, fps, BRAND.x + 17 + name + 11, BRAND.y + 19, 13.5f, Glass.MUTED, Glass.REGULAR);
    }

    private static void status(Minecraft mc, HudOverlay hud, boolean arrange) {
        boolean coordinates = hud.showCoordinates.get(), speed = hud.showSpeed.get();
        if (!coordinates && !speed && !arrange) return;
        List<String> parts = new ArrayList<>();
        if (coordinates || !speed) {
            boolean in = mc.thePlayer != null;
            parts.add("X"); parts.add(in ? ONE.format(mc.thePlayer.posX) : "—");
            parts.add("Y"); parts.add(in ? ONE.format(mc.thePlayer.posY) : "—");
            parts.add("Z"); parts.add(in ? ONE.format(mc.thePlayer.posZ) : "—");
        }
        String bps = "";
        if (speed) {
            double moved = mc.thePlayer == null || mc.isGamePaused() ? 0
                    : Math.hypot(mc.thePlayer.posX - mc.thePlayer.prevPosX, mc.thePlayer.posZ - mc.thePlayer.prevPosZ);
            bps = ONE.format(moved * 20 * LocalRules.tickRate(mc)) + " BPS";
        }
        float w = 17;
        for (int i = 0; i < parts.size(); i += 2)
            w += Glass.width(mc, parts.get(i), 13.5f, Glass.REGULAR) + 5 + Glass.width(mc, parts.get(i + 1), 13.5f, Glass.REGULAR) + (i + 2 < parts.size() ? 9 : 0);
        if (!bps.isEmpty()) w += (parts.isEmpty() ? 0 : 16) + Glass.width(mc, bps, 13.5f, Glass.REGULAR);
        w += 17;
        place(mc, STATUS, w, 38, MARGIN, Glass.H - MARGIN - 38);
        LiquidGlass.lens(STATUS.x, STATUS.y, w, 38, 19, 1, 0, .5f);
        float x = STATUS.x + 17, cy = STATUS.y + 19;
        for (int i = 0; i < parts.size(); i += 2) {
            x = Glass.text(mc, parts.get(i), x, cy, 13.5f, Glass.MUTED, Glass.REGULAR) + 5;
            x = Glass.text(mc, parts.get(i + 1), x, cy, 13.5f, Glass.INK, Glass.REGULAR) + (i + 2 < parts.size() ? 9 : 0);
        }
        if (!bps.isEmpty()) Glass.text(mc, bps, x + (parts.isEmpty() ? 0 : 16), cy, 13.5f, Glass.INK, Glass.REGULAR);
    }

    // ---------- module list ----------

    private static final class Row {
        final ClientModule module;
        String name, detail;
        float width, progress, y;
        boolean listed;
        Row(ClientModule module) { this.module = module; }
    }

    private static final Map<ClientModule, Row> rows = new LinkedHashMap<>();
    private static long listClock;

    private static String detail(ClientModule module) {
        Setting<?> s = module.hudDetail();
        if (s == null) return "";
        if (s instanceof Setting.Mode) return Glass.choice((Setting.Mode) s, ((Setting.Mode) s).get());
        if (s instanceof Setting.Slider) return ((Setting.Slider) s).formatted();
        if (s instanceof Setting.Option) return ((Setting.Option) s).get() ? "On" : "Off";
        return String.valueOf(s.get());
    }

    private static void list(Minecraft mc, HudOverlay hud, boolean arrange, float top) {
        String style = hud.style.get();
        boolean caps = !style.equals("rail") && !style.equals("text_only"), rail = style.equals("rail");
        float rowH = caps ? 32 : 25, gap = caps ? 5.5f : 2, pad = caps ? 15 : 10, size = caps ? 13.5f : 14;
        long now = System.nanoTime();
        float dt = listClock == 0 ? 0 : Math.min(.1f, (now - listClock) * 1e-9f);
        listClock = now;

        List<Row> order = new ArrayList<>();
        for (Row row : rows.values()) row.listed = false;
        if (hud.isEnabled()) for (ClientModule module : mc.getHanabi().modules().all()) {
            if (!hud.listed(module)) continue;
            Row row = rows.computeIfAbsent(module, Row::new);
            row.listed = true;
            row.name = Glass.moduleName(module);
            row.detail = detail(module);
            row.width = pad * 2 + Glass.width(mc, row.name, size, Glass.MEDIUM)
                    + (row.detail.isEmpty() ? 0 : 7 + Glass.width(mc, row.detail, size, Glass.REGULAR));
            order.add(row);
        }
        Comparator<Row> names = Comparator.comparing(r -> r.name, String.CASE_INSENSITIVE_ORDER);
        order.sort(hud.orderByName() ? names : Comparator.comparingDouble((Row r) -> -r.width).thenComparing(names));

        float widest = 0;
        for (Row row : order) widest = Math.max(widest, row.width);
        float height = order.isEmpty() ? 0 : order.size() * (rowH + gap) - gap;
        if (order.isEmpty() && !arrange) {
            rows.values().removeIf(r -> (r.progress -= dt / .12f) <= 0);
            if (rows.isEmpty()) return;
        }
        if (order.isEmpty()) { widest = Math.max(widest, 120); height = Math.max(height, rowH); }
        place(mc, LIST, widest, height, Glass.W - MARGIN - widest, Math.max(MARGIN, top));
        boolean alignRight = LIST.x + widest * .5f > Glass.W * .5f;
        // At their default places the scoreboard sits under the list: leave it room, then let it move down.
        boolean stacked = boardW > 0 && BOARD.u < 0 && LIST.u < 0;
        float room = Glass.H - LIST.y - 8;
        if (stacked) room = Math.min(room, Glass.H - MARGIN - boardH - 12 - LIST.y);
        int index = 0;
        for (Row row : order) {
            float target = index * (rowH + gap);
            boolean fits = target + rowH <= room;
            row.listed = fits;
            if (fits) {
                row.y = row.progress <= 0 ? target : row.y + (target - row.y) * (float) -Math.expm1(-18 * dt);
                index++;
            }
        }
        if (index > 0) LIST.h = index * (rowH + gap) - gap;
        long colorTime = System.currentTimeMillis();
        for (Iterator<Row> it = rows.values().iterator(); it.hasNext();) {
            Row row = it.next();
            row.progress = Math.max(0, Math.min(1, row.progress + (row.listed ? dt / .18f : -dt / .12f)));
            if (row.progress <= 0) { if (!row.listed) it.remove(); continue; }
            float p = row.progress * (2 - row.progress);
            float x = (alignRight ? LIST.x + widest - row.width : LIST.x) + (1 - p) * (alignRight ? 10 : -10);
            float y = LIST.y + row.y, cy = y + rowH * .5f;
            if (caps) {
                LiquidGlass.lens(x, y, row.width, rowH, rowH * .5f, p, 0, .5f);
                float end = Glass.text(mc, row.name, x + pad, cy, size, Glass.alpha(Glass.INK, p), Glass.MEDIUM);
                if (!row.detail.isEmpty()) Glass.text(mc, row.detail, end + 7, cy, size, Glass.alpha(Glass.MUTED, p), Glass.REGULAR);
            } else {
                int ink = hud.listInk(row.y / Math.max(1, height), colorTime);
                float end = Glass.text(mc, row.name, x + pad, cy, size, Glass.alpha(ink | 0xff000000, p), Glass.MEDIUM, true);
                if (!row.detail.isEmpty()) Glass.text(mc, row.detail, end + 7, cy, size, Glass.alpha(0xffc9ced6, p), Glass.REGULAR, true);
                if (rail) Glass.fill(alignRight ? x + row.width - 2.5f : x, y + 2, 2.5f, rowH - 4, 1.2f, Glass.alpha(Glass.ACCENT, p));
            }
        }
        if (order.isEmpty() && arrange) Glass.text(mc, "Module list", LIST.x + 10, LIST.y + rowH * .5f, 13.5f, Glass.MUTED, Glass.REGULAR, true);
    }

    // ---------- scoreboard ----------

    private static final List<String> boardNames = new ArrayList<>(), boardScores = new ArrayList<>();
    private static String boardTitle = "";

    /** Receives the sidebar vanilla would have drawn; an empty collection hides the card. */
    public static void sidebar(ScoreObjective objective, Collection<Score> scores) {
        boardNames.clear();
        boardScores.clear();
        boardTitle = objective == null ? "" : objective.getDisplayName();
        for (Score score : scores) {
            String name = score.getPlayerName();
            boardNames.add(ScorePlayerTeam.formatPlayerName(objective.getScoreboard().getPlayersTeam(name), name));
            boardScores.add(Integer.toString(score.getScorePoints()));
        }
        Collections.reverse(boardNames);
        Collections.reverse(boardScores);
    }

    private static float boardW, boardH;

    private static void measureBoard(Minecraft mc, boolean arrange) {
        boardW = boardH = 0;
        boolean empty = boardNames.isEmpty() || mc.theWorld == null;
        if (empty && !arrange) return;
        boolean values = mc.getHanabi().features().display.boardScores.get();
        String title = empty ? "Scoreboard" : boardTitle;
        float w = Math.max(190, Glass.width(mc, title, 14, Glass.BOLD) + 32);
        if (!empty) for (int i = 0; i < boardNames.size(); i++)
            w = Math.max(w, 32 + Glass.width(mc, boardNames.get(i), 13, Glass.REGULAR)
                    + (values ? 14 + Glass.width(mc, boardScores.get(i), 13, Glass.REGULAR) : 0));
        w = Math.min(w, Math.min(340, Glass.W - 2 * MARGIN));
        int lines = empty ? 0 : boardNames.size();
        float h = 13 + 18 + (lines == 0 ? 0 : 10 + lines * 23) + 14;
        boardW = w;
        boardH = Math.min(h, Glass.H - 2 * MARGIN);
    }

    private static void board(Minecraft mc) {
        if (boardW <= 0) return;
        boolean empty = boardNames.isEmpty() || mc.theWorld == null;
        boolean values = mc.getHanabi().features().display.boardScores.get();
        String title = empty ? "Scoreboard" : boardTitle;
        int lines = empty ? 0 : boardNames.size();
        float w = boardW, h = boardH;
        float top = Glass.H * .58f - h * .5f;
        if (LIST.shown && LIST.u < 0) top = Math.max(top, LIST.y + LIST.h + 12);
        place(mc, BOARD, w, h, Glass.W - MARGIN - w, Math.max(MARGIN, Math.min(Glass.H - MARGIN - h, top)));
        float x = BOARD.x, y = BOARD.y;
        LiquidGlass.card(x, y, w, h, 19, 1, .62f, 3, .08f);
        Glass.text(mc, Glass.fit(mc, title, 14, Glass.BOLD, w - 32), x + 16, y + 13 + 9, 14, Glass.INK, Glass.BOLD);
        for (int i = 0; i < lines; i++) {
            float cy = y + 13 + 18 + 10 + i * 23 + 11.5f;
            if (cy + 11.5f > y + h - 8) break;
            String score = values ? boardScores.get(i) : "";
            float sw = score.isEmpty() ? 0 : Glass.width(mc, score, 13, Glass.REGULAR);
            Glass.text(mc, Glass.fit(mc, boardNames.get(i), 13, Glass.REGULAR, w - 32 - (sw > 0 ? sw + 14 : 0)), x + 16, cy, 13, Glass.INK, Glass.REGULAR);
            if (sw > 0) Glass.text(mc, score, x + w - 16 - sw, cy, 13, Glass.MUTED, Glass.REGULAR);
        }
    }

    // ---------- target ----------

    private static EntityLivingBase shownTarget;
    private static long targetClock, targetSeen;
    private static float targetFade, healthBar = 1, healthTrail = 1;

    private static String targetStyle = "panel";

    /** Called for the target panel while the glass HUD is active. target may be null. */
    public static void targetFrame(Minecraft mc, EntityLivingBase target, String style) {
        targetStyle = style;
        long now = System.nanoTime();
        float dt = targetClock == 0 ? 0 : Math.min(.1f, (now - targetClock) * 1e-9f);
        targetClock = now;
        if (mc.currentScreen instanceof GlassClickGui) { shownTarget = null; targetFade = 0; return; }
        if (target != null) {
            if (target != shownTarget) {
                float f = Math.max(0, Math.min(1, target.getHealth() / Math.max(1, target.getMaxHealth())));
                healthBar = healthTrail = f;
            }
            shownTarget = target;
            targetSeen = now;
        }
        if (shownTarget != null && (shownTarget.worldObj != mc.theWorld || mc.thePlayer == null)) shownTarget = null;
        boolean keep = shownTarget != null && now - targetSeen < 600_000_000L;
        targetFade = Math.max(0, Math.min(1, targetFade + (keep ? dt / .18f : -dt / .18f)));
        if (shownTarget == null || targetFade <= 0) { if (!keep) shownTarget = null; return; }
        float f = Math.max(0, Math.min(1, shownTarget.getHealth() / Math.max(1, shownTarget.getMaxHealth())));
        healthBar += (f - healthBar) * (float) -Math.expm1(-18 * dt);
        healthTrail = Math.max(healthBar, healthTrail + (f - healthTrail) * (float) -Math.expm1(-4 * dt));
        snapshot();
        Glass.begin(mc);
        try {
            target(mc, shownTarget, targetFade);
        } finally {
            Glass.end();
        }
    }

    /** The target in the chosen style. Every style shows the same facts; they differ in what they lead with. */
    private static void target(Minecraft mc, EntityLivingBase entity, float a) {
        String style = targetStyle;
        boolean text = style.equals("text_only"), prism = style.equals("prism_hud"), dial = style.equals("dial_hud"), armory = style.equals("armory_hud");
        float w = 250, h = text ? 40 : prism ? 64 : armory ? 88 : 72;
        place(mc, TARGET, w, h, Math.min(Glass.W - w - MARGIN, Glass.W * .5f + 46), Math.min(Glass.H - h - MARGIN, Glass.H * .5f + 36));
        float x = TARGET.x, y = TARGET.y;
        boolean preview = entity == mc.thePlayer;
        float health = entity.getHealth(), max = Math.max(1, entity.getMaxHealth());
        float f = preview ? Math.max(0, Math.min(1, health / max)) : healthBar, trail = preview ? f : healthTrail;
        int tint = Glass.alpha(f > .5f ? Glass.GOOD : f > .25f ? Glass.WARN : Glass.BAD, a), ink = Glass.alpha(Glass.INK, a), muted = Glass.alpha(Glass.MUTED, a);
        int absorption = Math.round(entity.getAbsorptionAmount());
        String value = Math.round(health) + " / " + Math.round(max) + (absorption > 0 ? " +" + absorption : "");
        String name = entity.getDisplayName().getFormattedText();
        String detail = "Armor " + entity.getTotalArmorValue() + "  ·  " + ONE.format(mc.thePlayer == null ? 0 : mc.thePlayer.getDistanceToEntity(entity)) + " m";
        if (text) {
            // no panel at all: two lines over the game view
            Glass.text(mc, Glass.fit(mc, name, 14.5f, Glass.MEDIUM, w), x, y + 10, 14.5f, ink, Glass.MEDIUM, true);
            Glass.text(mc, value + " HP  ·  " + detail, x, y + 30, 12.5f, Glass.alpha(0xffd9dce2, a), Glass.REGULAR, true);
            return;
        }
        LiquidGlass.card(x, y, w, h, 20, a, .62f, 3, .08f);
        float vw = Glass.width(mc, value, 12.5f, Glass.REGULAR);
        if (prism) {
            // the bar leads: full width, in the accent colours
            float tx = x + 16, tw = w - 32;
            Glass.text(mc, Glass.fit(mc, name, 14.5f, Glass.MEDIUM, tw - vw - 8), tx, y + 20, 14.5f, ink, Glass.MEDIUM);
            Glass.text(mc, value, tx + tw - vw, y + 20.5f, 12.5f, muted, Glass.REGULAR);
            bar(tx, y + 32, tw, 7, f, trail, a, Glass.alpha(Glass.ACCENT, a), Glass.alpha(0xffb79cff, a));
            Glass.text(mc, detail, tx, y + 51, 12, muted, Glass.REGULAR);
            return;
        }
        if (dial) {
            // health as a ring with the number in it
            float cx = x + 36, cy = y + 36;
            TargetHud.arc(cx, cy, 21, 1, Glass.white(.16f * a), 4 * Glass.k);
            if (trail > 0) TargetHud.arc(cx, cy, 21, trail, Glass.white(.5f * a), 4 * Glass.k);
            if (f > 0) TargetHud.arc(cx, cy, 21, f, tint, 4 * Glass.k);
            GlStateManager.color(1, 1, 1, 1);
            Glass.centered(mc, Integer.toString(Math.round(health)), cx, cy, 15, ink, Glass.BOLD);
            float tx = x + 72, tw = x + w - 16 - tx;
            Glass.text(mc, Glass.fit(mc, name, 14.5f, Glass.MEDIUM, tw), tx, y + 20, 14.5f, ink, Glass.MEDIUM);
            Glass.text(mc, value + " HP", tx, y + 37, 12.5f, tint, Glass.REGULAR);
            Glass.text(mc, detail, tx, y + 54, 12, muted, Glass.REGULAR);
            return;
        }
        if (armory) {
            // what the target wears, then health in ten cells
            float tx = x + 16, tw = w - 32;
            Glass.text(mc, Glass.fit(mc, name, 14.5f, Glass.MEDIUM, tw - vw - 8), tx, y + 20, 14.5f, ink, Glass.MEDIUM);
            Glass.text(mc, value, tx + tw - vw, y + 20.5f, 12.5f, muted, Glass.REGULAR);
            for (int i = 0; i < 4; i++) Glass.fill(tx + i * 31, y + 33, 27, 27, 8, Glass.white(.08f * a));
            TargetHud.armor(mc, entity, tx + 3.5f, y + 36.5f, 20 / 16f, 31);
            Glass.right(mc, detail, tx + tw, y + 46.5f, 12, muted, Glass.REGULAR);
            float cell = (tw - 9 * 3) / 10;
            for (int i = 0; i < 10; i++) {
                float level = Math.max(0, Math.min(1, f * 10 - i));
                Glass.fill(tx + i * (cell + 3), y + 70, cell, 6, 3, Glass.white(.14f * a));
                if (level > 0) Glass.fill(tx + i * (cell + 3), y + 70, Math.max(6, cell * level), 6, 3, tint);
            }
            return;
        }
        float fx = x + 12, fy = y + 12;
        if (entity instanceof AbstractClientPlayer) {
            mc.getTextureManager().bindTexture(((AbstractClientPlayer) entity).getLocationSkin());
            GlStateManager.color(1, 1, 1, 1);
            UiShape.image(fx, fy, 48, 48, 10, 8 / 64f, 8 / 64f, 8 / 64f, 8 / 64f, a);
            UiShape.image(fx, fy, 48, 48, 10, 40 / 64f, 8 / 64f, 8 / 64f, 8 / 64f, a);
        } else {
            Glass.fill(fx, fy, 48, 48, 10, Glass.white(.1f * a));
            Glass.icon(mc, Glass.PERSON, fx + 13, fy + 13, 22, muted);
        }
        float tx = fx + 48 + 13, tw = x + w - 15 - tx;
        Glass.text(mc, Glass.fit(mc, name, 14.5f, Glass.MEDIUM, tw - vw - 8), tx, y + 21, 14.5f, ink, Glass.MEDIUM);
        Glass.text(mc, value, tx + tw - vw, y + 21.5f, 12.5f, muted, Glass.REGULAR);
        bar(tx, y + 33, tw, 7, f, trail, a, tint, tint);
        Glass.text(mc, detail, tx, y + 53, 12, muted, Glass.REGULAR);
    }

    /** A health bar: the track, where health was a moment ago, and where it is. */
    private static void bar(float x, float y, float w, float h, float f, float trail, float a, int from, int to) {
        Glass.fill(x, y, w, h, h * .5f, Glass.white(.14f * a));
        if (trail > 0) Glass.fill(x, y, Math.max(h, w * trail), h, h * .5f, Glass.white(.55f * a));
        if (f > 0) UiShape.draw(x, y, Math.max(h, w * f), h, h * .5f, from, to, 0, 0, UiShape.GRADIENT);
    }

    // ---------- name tags ----------

    /** Name tags are drawn between namesBegin and namesEnd, far ones first. */
    public static void namesBegin(Minecraft mc) {
        snapshot();
        Glass.begin(mc);
    }

    public static void namesEnd() {
        Glass.end();
    }

    /**
     * One name tag as a lens, centred over a point given as a fraction of the window. health and armor
     * are 0..1; style is the name tag style, which decides how the two are shown.
     */
    public static void name(Minecraft mc, String text, float u, float v, float health, float armor, String style) {
        boolean gauges = style.equals("dual_gauge"), badge = style.equals("team_badge"), fill = style.equals("health_glass");
        float size = 12.5f, pad = 11, lead = badge ? 13 : 0;
        float w = pad + lead + Glass.width(mc, text, size, Glass.REGULAR) + pad, h = gauges || badge ? 32 : 24;
        float x = u * Glass.W - w * .5f, y = v * Glass.H - h - 3;
        int tint = health > .5f ? Glass.GOOD : health > .25f ? Glass.WARN : Glass.BAD;
        LiquidGlass.lens(x, y, w, h, 12, 1, 0, .5f);
        if (fill) {
            // the tag itself fills with health
            Glass.clip(x, y, w * health, h);
            Glass.fill(x + 1, y + 1, w - 2, h - 2, 11, Glass.alpha(tint, .36f));
            Glass.unclip();
            if (armor > 0) Glass.fill(x + 12, y + h - 4, (w - 24) * armor, 1.5f, .75f, Glass.ACCENT);
        }
        float cy = y + 12;
        if (badge) Glass.fill(x + pad, cy - 3.5f, 7, 7, 3.5f, tint);
        Glass.text(mc, text, x + pad + lead, cy, size, Glass.INK, Glass.REGULAR);
        float bx = x + pad, bw = w - 2 * pad;
        if (gauges) {
            Glass.fill(bx, y + 21, bw, 3, 1.5f, Glass.white(.16f));
            if (health > 0) Glass.fill(bx, y + 21, Math.max(3, bw * health), 3, 1.5f, tint);
            if (armor > 0) Glass.fill(bx, y + 26, Math.max(1.5f, bw * armor), 1.5f, .75f, Glass.ACCENT);
        }
        if (badge) {
            float cell = (bw - 9 * 2) / 10;
            int worn = (int) Math.ceil(armor * 10);
            for (int i = 0; i < 10; i++) Glass.fill(bx + i * (cell + 2), y + 23, cell, 2.5f, 1.25f, i < worn ? Glass.ACCENT : Glass.white(.16f));
        }
    }

    // ---------- pieces other features hand over ----------

    private static String counterText = "", waypointPlace = "", waypointDistance = "";
    private static int waypointInk;
    private static long counterFrame = -9, waypointFrame = -9, radarFrame = -9, noticeFrame = -9;
    private static float[] radarDots = new float[0];
    private static int radarCount;
    private static float radarSide;
    private static final List<String> notices = new ArrayList<>();

    /** The item counter's text for this frame. */
    public static void counter(String text) {
        counterText = text;
        counterFrame = frames;
    }

    /** The waypoint for this frame: where it is, how far, and its colour. */
    public static void waypoint(String place, String distance, int argb) {
        waypointPlace = place;
        waypointDistance = distance;
        waypointInk = argb | 0xff000000;
        waypointFrame = frames;
    }

    /** The radar for this frame: count dots as x, y in -1..1 from the centre and 1 for a player, 0 for anything else. */
    public static void radar(float radius, float[] dots, int count) {
        radarSide = Math.max(90, radius * 3.4f);
        radarDots = dots;
        radarCount = count;
        radarFrame = frames;
    }

    /** A line for the lower left: match results, lost beds, the respawn countdown. */
    public static void notice(String text) {
        if (noticeFrame != frames) notices.clear();
        noticeFrame = frames;
        notices.add(text);
    }

    private static boolean fresh(long frame) {
        return frames - frame <= 1;
    }

    private static void pieces(Minecraft mc) {
        if (fresh(waypointFrame)) {
            float place = Glass.width(mc, waypointPlace, 13.5f, Glass.REGULAR), far = Glass.width(mc, waypointDistance, 13.5f, Glass.REGULAR);
            float w = 16 + 7 + 9 + place + 10 + far + 17;
            place(mc, WAYPOINT, w, 38, MARGIN + (BRAND.shown && BRAND.u < 0 ? BRAND.w + 10 : 0), MARGIN);
            float x = WAYPOINT.x, cy = WAYPOINT.y + 19;
            LiquidGlass.lens(x, WAYPOINT.y, w, 38, 19, 1, 0, .5f);
            Glass.fill(x + 16, cy - 3.5f, 7, 7, 3.5f, waypointInk);
            Glass.text(mc, waypointPlace, x + 32, cy, 13.5f, Glass.INK, Glass.REGULAR);
            Glass.text(mc, waypointDistance, x + 32 + place + 10, cy, 13.5f, Glass.MUTED, Glass.REGULAR);
        }
        if (fresh(counterFrame)) {
            float w = 17 + Glass.width(mc, counterText, 13.5f, Glass.REGULAR) + 17;
            place(mc, COUNTER, w, 38, MARGIN, MARGIN + 48);
            LiquidGlass.lens(COUNTER.x, COUNTER.y, w, 38, 19, 1, 0, .5f);
            Glass.text(mc, counterText, COUNTER.x + 17, COUNTER.y + 19, 13.5f, Glass.INK, Glass.REGULAR);
        }
        if (fresh(radarFrame)) {
            float side = radarSide, half = side * .5f;
            place(mc, RADAR, side, side, MARGIN, MARGIN + 96);
            float x = RADAR.x, y = RADAR.y;
            LiquidGlass.card(x, y, side, side, 18, 1, .62f, 3, .08f);
            Glass.fill(x + 10, y + half - .5f, side - 20, 1, 0, Glass.white(.1f));
            Glass.fill(x + half - .5f, y + 10, 1, side - 20, 0, Glass.white(.1f));
            float reach = half - 9;
            for (int i = 0; i < radarCount; i++) {
                float px = x + half + radarDots[i * 3] * reach, py = y + half + radarDots[i * 3 + 1] * reach;
                Glass.fill(px - 2.5f, py - 2.5f, 5, 5, 2.5f, radarDots[i * 3 + 2] > 0 ? Glass.ACCENT : Glass.WARN);
            }
            Glass.fill(x + half - 3, y + half - 3, 6, 6, 3, Glass.INK);
        }
        if (fresh(noticeFrame) && !notices.isEmpty() && !(mc.currentScreen instanceof GlassClickGui)) {
            // stacked upward from above the status bar's place
            float bottom = Glass.H - MARGIN - 38 - 10;
            for (String line : notices) {
                String text = Glass.fit(mc, line, 13.5f, Glass.REGULAR, Glass.W * .4f);
                float w = 17 + Glass.width(mc, text, 13.5f, Glass.REGULAR) + 17;
                LiquidGlass.lens(MARGIN, bottom - 34, w, 34, 17, 1, 0, .5f);
                Glass.text(mc, text, MARGIN + 17, bottom - 17, 13.5f, Glass.INK, Glass.REGULAR);
                bottom -= 40;
            }
        }
    }

    /**
     * The banner under the upper right notices: where you are, or what was just asked for. top and
     * limit are the free rows in GUI units; returns the first free row under the banner, also in GUI units.
     */
    public static float banner(Minecraft mc, String name, String caption, float top, float limit, float opacity) {
        float f = perGui(mc);
        float y = Math.max(MARGIN, top * f), room = limit * f - y;
        boolean two = room >= (mc.getHanabi().hud.isEnabled() ? 46 + 32 : 46);
        float h = two ? 46 : 32;
        if (room < h) return top;
        snapshot();
        Glass.begin(mc);
        try {
            float fit = Glass.W * .3f - MARGIN - 56;
            name = Glass.fit(mc, name, 14, Glass.REGULAR, fit);
            caption = Glass.fit(mc, caption, 11.5f, Glass.REGULAR, fit);
            float w = 42 + Math.max(Glass.width(mc, name, 14, Glass.REGULAR), two ? Glass.width(mc, caption, 11.5f, Glass.REGULAR) : 0) + 17;
            float x = Glass.W - MARGIN - w + (1 - opacity) * 12;
            LiquidGlass.lens(x, y, w, h, two ? 17 : 16, opacity, 0, .5f);
            Glass.icon(mc, Glass.GLOBE, x + 14, y + h * .5f - 8.5f, 17, Glass.alpha(Glass.MUTED, opacity));
            if (two) Glass.text(mc, caption, x + 42, y + 15, 11.5f, Glass.alpha(Glass.MUTED, opacity), Glass.REGULAR);
            Glass.text(mc, name, x + 42, y + (two ? 31 : 16), 14, Glass.alpha(Glass.INK, opacity), Glass.REGULAR);
        } finally {
            Glass.end();
        }
        return (y + h + 8) / f;
    }

    /** A warning at the top centre, under whatever already occupies the top in GUI units. */
    public static void warning(Minecraft mc, String text, float top, float opacity) {
        snapshot();
        Glass.begin(mc);
        try {
            text = Glass.fit(mc, text, 14, Glass.REGULAR, Glass.W * .37f - 50);
            float w = 16 + 7 + 10 + Glass.width(mc, text, 14, Glass.REGULAR) + 18, x = (Glass.W - w) * .5f;
            float y = Math.max(top * perGui(mc), Math.min(72, Glass.H * .1f) - 8 * (1 - opacity));
            LiquidGlass.lens(x, y, w, 38, 19, opacity, 0, .5f);
            Glass.fill(x + 16, y + 15.5f, 7, 7, 3.5f, Glass.alpha(Glass.BAD, opacity));
            Glass.text(mc, text, x + 33, y + 19, 14, Glass.alpha(Glass.INK, opacity), Glass.REGULAR);
        } finally {
            Glass.end();
        }
    }

    /** How many GUI rows the achievement notice takes at the top right. */
    public static int achievementRows(Minecraft mc) {
        return (int) Math.ceil(70 / perGui(mc));
    }

    /**
     * Vanilla's achievement notice as a frosted card at the top right. A hint is one text over up to two
     * lines; otherwise title is the small line and detail the achievement. hidden runs from 0, in view,
     * to 1, slid out above the window.
     */
    public static void achievement(Minecraft mc, String title, String detail, boolean hint, net.minecraft.item.ItemStack icon, float hidden) {
        LiquidGlass.capture();
        Glass.begin(mc);
        try {
            String first, second;
            if (hint) {
                String[] lines = Glass.wrap(mc, detail, 13, Glass.REGULAR, 250);
                first = lines.length > 0 ? lines[0] : "";
                second = lines.length > 1 ? lines[1] : "";
                if (lines.length > 2) second = Glass.fit(mc, second + " " + lines[2], 13, Glass.REGULAR, 250);
            } else {
                first = Glass.fit(mc, title, 11.5f, Glass.REGULAR, 250);
                second = Glass.fit(mc, detail, 14, Glass.REGULAR, 250);
            }
            float wide = Math.max(Glass.width(mc, first, hint ? 13 : 11.5f, Glass.REGULAR), Glass.width(mc, second, hint ? 13 : 14, Glass.REGULAR));
            float w = 14 + 24 + 12 + wide + 18, h = 50, x = Glass.W - MARGIN - w, y = 12 - hidden * (h + 16);
            LiquidGlass.card(x, y, w, h, 16, 1, .62f, 3, .08f);
            float tx = x + 50;
            if (hint) {
                Glass.text(mc, first, tx, y + (second.isEmpty() ? 25 : 17), 13, Glass.INK, Glass.REGULAR);
                Glass.text(mc, second, tx, y + 34, 13, Glass.INK, Glass.REGULAR);
            } else {
                Glass.text(mc, first, tx, y + 17, 11.5f, Glass.MUTED, Glass.REGULAR);
                Glass.text(mc, second, tx, y + 33.5f, 14, Glass.INK, Glass.REGULAR);
            }
            if (icon != null) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(x + 14, y + 13, 0);
                GlStateManager.scale(1.5f, 1.5f, 1);
                net.minecraft.client.renderer.RenderHelper.enableGUIStandardItemLighting();
                GlStateManager.disableLighting();
                GlStateManager.enableRescaleNormal();
                GlStateManager.enableColorMaterial();
                GlStateManager.enableLighting();
                mc.getRenderItem().renderItemAndEffectIntoGUI(icon, 0, 0);
                GlStateManager.disableLighting();
                GlStateManager.popMatrix();
            }
        } finally {
            Glass.end();
        }
    }

    /** Text in the HUD's font with a shadow, centred on a point given in GUI units. size is in design units. */
    public static void label(Minecraft mc, String text, float guiX, float guiY, float size, int argb) {
        float f = perGui(mc);
        Glass.begin(mc);
        try {
            Glass.text(mc, text, guiX * f - Glass.width(mc, text, size, Glass.MEDIUM) * .5f, guiY * f, size, argb, Glass.MEDIUM, true);
        } finally {
            Glass.end();
        }
    }

    // ---------- toggle notices ----------

    private static final class Toast {
        final String name; final boolean on; final long start;
        Toast(String name, boolean on) { this.name = name; this.on = on; this.start = System.currentTimeMillis(); }
    }

    private static final Deque<Toast> toasts = new ArrayDeque<>();
    private static final int LIFE = 2200, IN = 180, OUT = 220;

    public static void toast(ClientModule module) {
        toasts.addLast(new Toast(Glass.moduleName(module), module.isEnabled()));
        while (toasts.size() > 3) toasts.removeFirst();
    }

    /** The in-game pass for notices. The ClickGUI draws them itself, on top of its panels. */
    public static void toastFrame(Minecraft mc) {
        long now = System.currentTimeMillis();
        toasts.removeIf(t -> now - t.start > LIFE + OUT);
        if (toasts.isEmpty() || mc.currentScreen instanceof GlassClickGui) return;
        snapshot();
        Glass.begin(mc);
        try {
            toasts(mc);
        } finally {
            Glass.end();
        }
    }

    /** Draws in design space, newest at the bottom right. */
    static void toasts(Minecraft mc) {
        long now = System.currentTimeMillis();
        toasts.removeIf(t -> now - t.start > LIFE + OUT);
        float bottom = Glass.H - MARGIN;
        for (Iterator<Toast> it = toasts.descendingIterator(); it.hasNext();) {
            Toast t = it.next();
            long age = now - t.start;
            float p = age < IN ? age / (float) IN : age > LIFE ? Math.max(0, 1 - (age - LIFE) / (float) OUT) : 1;
            p = p * (2 - p);
            String state = t.on ? "enabled" : "disabled";
            float nw = Glass.width(mc, t.name, 14, Glass.REGULAR), sw = Glass.width(mc, state, 14, Glass.REGULAR);
            float w = 15 + 7 + 10 + nw + 10 + sw + 18, x = Glass.W - MARGIN - w, y = bottom - 42 + (1 - p) * 8;
            LiquidGlass.lens(x, y, w, 42, 21, p, 0, .5f);
            Glass.fill(x + 15, y + 17.5f, 7, 7, 3.5f, Glass.alpha(t.on ? Glass.GOOD : Glass.FAINT, p));
            Glass.text(mc, t.name, x + 32, y + 21, 14, Glass.alpha(Glass.INK, p), Glass.REGULAR);
            Glass.text(mc, state, x + 32 + nw + 10, y + 21, 14, Glass.alpha(Glass.MUTED, p), Glass.REGULAR);
            bottom -= (42 + 8) * Math.min(1, age > LIFE ? p : 1);
        }
    }
}
