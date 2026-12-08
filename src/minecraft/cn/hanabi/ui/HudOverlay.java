package cn.hanabi.ui;

import cn.hanabi.command.SettingValues;
import cn.hanabi.event.RenderEvents;
import cn.hanabi.features.LocalRules;
import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.ModuleSelection;
import cn.hanabi.module.Setting;
import java.awt.Rectangle;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

public final class HudOverlay extends ClientModule {
    private static final ResourceLocation LOGO = new ResourceLocation("hanabi:icons/logo128.png");
    static final String LIST = "module_list";
    private static final int FONT = 10, HEIGHT = 14;
    final Setting.Mode hudStyle = setting(new Setting.Mode("hud_style", "glass", "glass", "modern", "classic"));

    public boolean modernStyle() { return hudStyle.get().equals("modern"); }
    public boolean glassStyle() { return hudStyle.get().equals("glass"); }

    final Setting.Mode style = setting(LIST,
            new Setting.Mode("list_style", "glass", "glass", "text_only", "rail", "pills"));
    final Setting.Mode motion = setting(LIST,
            new Setting.Mode("list_motion", "slide", "slide", "fade", "rise", "instant"));
    private final Setting.Mode order = setting(LIST,
            new Setting.Mode("list_order", "by_width", "by_width", "by_name"));
    private final ColorSetting ink = setting(LIST, new ColorSetting("color", 0xffedf4ff));
    private final ColorSetting detailInk = setting(LIST, new ColorSetting("detail_color", 0xffa5a9ae));
    private final Setting.Slider opacity = setting(LIST, new Setting.Slider("opacity", 0, 90, 48),
            () -> !style.get().equals("text_only"));
    private final Setting.Slider spacing = setting(LIST, new Setting.Slider("list_spacing", 0, 8, 2));
    private final Setting.Slider margin = setting(LIST, new Setting.Slider("margin", 3, 24, 7));
    private final Setting.Mode filter = setting("list_filter",
            new Setting.Mode("list_filter", "blacklist", "blacklist", "whitelist"));
    private final ModuleSelection blacklist = setting("list_filter", new ModuleSelection("blacklist", "hud", "notifications"),
            () -> filter.get().equals("blacklist"));
    private final ModuleSelection whitelist = setting("list_filter", new ModuleSelection("whitelist"),
            () -> filter.get().equals("whitelist"));
    private final EnumMap<Category, Setting.Option> hiddenCategories = new EnumMap<>(Category.class);
    private final Setting.Option stats = setting("text", new Setting.Option("status_text", false), () -> !modernStyle());
    private final Setting.Mode statusLayout = setting("text",
            new Setting.Mode("mode", "compact", "compact", "stacked"), () -> !modernStyle() && stats.get());
    final Setting.Option showFps = setting("glass_hud", new Setting.Option("show_fps", true), this::glassStyle);
    final Setting.Option showCoordinates = setting("glass_hud", new Setting.Option("show_coordinates", true), this::glassStyle);
    final Setting.Option showSpeed = setting("glass_hud", new Setting.Option("show_speed", true), this::glassStyle);
    boolean orderByName() { return order.get().equals("by_name"); }
    int listInk(float position, long millis) { return ink.get().sample(position, millis); }
    private static final String[] AXES = {"X", "Y", "Z"};
    private final DecimalFormat oneDecimal = new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.ROOT));

    private final Rectangle listBounds = new Rectangle();
    private final List<Row> rows = new ArrayList<>();
    private int catalogSize = -1, labelLimit, rightBottom;
    private int screenWidth, screenHeight;
    private float lowerLeft, lowerTop, lowerBottom;
    private long translations, previousFrame;
    private String sortedBy;

    private static final class Row {
        final ClientModule module;
        String name, label, detail = "";
        Setting<?> detailSetting;
        Object detailValue;
        float width, nameWidth, progress, y;
        Row(ClientModule module) { this.module = module; }
    }

    public HudOverlay() {
        super("hud", Category.RENDER, true);
        for (Category category : Category.values())
            hiddenCategories.put(category, setting("hidden_categories",
                    new Setting.Option("hide_" + category.name().toLowerCase(Locale.ROOT), false)));
    }

    boolean listed(ClientModule module) {
        if (!module.isEnabled() || hiddenCategories.get(module.category).get()) return false;
        return filter.get().equals("whitelist") ? whitelist.get().contains(module.id) : !blacklist.get().contains(module.id);
    }

    static int visibleRows(int count, float available, int step) {
        int slots = Math.max(0, (int) Math.floor((available + step - HEIGHT) / step));
        return count <= slots ? count : Math.max(0, slots - 1);
    }

    public int brandRight() { return 38; }

    public void reserveLowerCorner(float x, float y, float width, float height) {
        if (x + width < screenWidth * .5f || y + height < screenHeight - 72) return;
        lowerLeft = Math.min(lowerLeft, x);
        lowerTop = Math.min(lowerTop, y);
        lowerBottom = Math.max(lowerBottom, y + height);
    }

    float feedbackRight(float y) {
        return y < lowerBottom + 3 && y + 18 > lowerTop - 3 ? lowerLeft - 4 : screenWidth - 7;
    }

    @Override
    protected void onDisable() {
        rows.clear();
        catalogSize = -1;
        previousFrame = 0;
    }

    public void draw(RenderEvents.HudPanels panels, float noticeBottom) {
        LakeScene.rest();
        Minecraft mc = panels.client;
        ScaledResolution res = panels.resolution;
        rightBottom = (int) Math.ceil(noticeBottom);
        screenWidth = res.getScaledWidth();
        screenHeight = res.getScaledHeight();
        lowerLeft = screenWidth;
        lowerTop = screenHeight;
        lowerBottom = 0;
        if (!isEnabled()) {
            // the glass pieces of other features do not depend on this module
            if (glassStyle()) GlassHud.frame(mc, rightBottom);
            placeSidebar(panels, rightBottom, false);
            return;
        }
        if (glassStyle()) {
            GlassHud.frame(mc, rightBottom);
            return;
        }
        if (modernStyle()) {
            mc.getHanabi().clickGui().interfaceScreen(mc).renderOverlay(screenWidth, screenHeight, rightBottom);
            return;
        }
        int w = res.getScaledWidth(), h = res.getScaledHeight();
        HanabiUi.image(mc, LOGO, 6, 4, 32, 32, 0, 0, 128, 128, 128, 128);
        if (stats.get()) drawStats(mc, h);
        if (!ModernClickGui.editingHud(mc)) mc.getHanabi().clickGui().interfaceScreen(mc).custom.draw(w, h, false);

        int enabled = measureList(mc, w, listBounds);
        int edge = listMargin();
        listBounds.setLocation(w - edge - listBounds.width, Math.max(edge, rightBottom));
        boolean folded = drawList(mc, w, h, listBounds, Math.min(h - edge, panels.bottomLimit), enabled);
        placeSidebar(panels, listBounds.height > 0 ? listBounds.y + listBounds.height : rightBottom, folded);
    }

    int listMargin() { return margin.get().intValue(); }

    int measureList(Minecraft mc, int screenW, Rectangle bounds) {
        int padding = style.get().equals("text_only") ? 0 : 14;
        refreshRows(mc, Math.max(18, (int)(screenW * .30f) - listMargin()) - padding);
        int enabled = 0, widest = 0;
        for (Row row : rows) {
            boolean active = listed(row.module);
            if (active) enabled++;
            if (active || row.progress > 0) widest = Math.max(widest, (int)Math.ceil(row.width) + padding);
        }
        int gap = spacing.get().intValue();
        bounds.setSize(widest, enabled == 0 ? 0 : enabled * (HEIGHT + gap) - gap);
        return enabled;
    }

    /** Draws at the supplied anchor and returns the occupied height in bounds. */
    boolean drawList(Minecraft mc, int w, int h, Rectangle bounds, int bottom, int enabled) {
        int top = bounds.y, right = bounds.x + bounds.width, edge = listMargin();
        int step = HEIGHT + spacing.get().intValue();
        int padding = style.get().equals("text_only") ? 0 : 14;
        int visible = visibleRows(enabled, bottom - top, step);
        int hidden = Math.max(0, enabled - visible);
        long now = System.nanoTime();
        float dt = previousFrame == 0 ? 0 : Math.min(1, (now - previousFrame) / 1_000_000_000f);
        previousFrame = now;
        boolean animated = !motion.get().equals("instant");
        float follow = animated ? (float) -Math.expm1(-18 * dt) : 1;
        float delta = animated ? dt / .20f : 1;
        int index = 0;
        long colorTime = System.currentTimeMillis();
        float used = 0;
        GuiSpace clip = new GuiSpace(mc, w, h, 1);
        float rowsBottom = hidden > 0 ? top + visible * step : bottom;
        clip.clip(0, top, w, Math.max(0, rowsBottom - top));
        try {
            for (Row row : rows) {
                boolean show = listed(row.module) && index < visible;
                if (show) {
                    float target = index++ * step;
                    row.y = row.progress == 0 ? target : row.y + (target - row.y) * follow;
                }
                row.progress = Math.max(0, Math.min(1, row.progress + (show ? delta : -delta)));
                if (row.progress == 0) continue;
                float p = row.progress * row.progress * (3 - 2 * row.progress);
                float offset = motion.get().equals("rise") ? (1 - p) * 7 : 0;
                float y = top + row.y + offset;
                float width = row.width + padding;
                float x = right - width;
                if (motion.get().equals("slide")) x += (width + edge) * (1 - p);
                drawRow(mc, row, x, y, width, p, colorTime, Math.min(1, row.y / (step * Math.max(1, visible - 1))));
                float visibleHeight = Math.min(HEIGHT, rowsBottom - y);
                if (visibleHeight > 0) {
                    reserveLowerCorner(x, y, width, visibleHeight);
                    used = Math.max(used, y + visibleHeight - top);
                }
            }
        } finally {
            clip.unclip();
        }
        if (hidden > 0 && bottom - top >= HEIGHT) {
            String more = "+" + hidden;
            float width = HanabiUi.width(mc, more, FONT);
            ControlStyle.CLASSIC.label(mc, more, right - width, rowsBottom + HEIGHT * .5f, FONT, 0xffd4dbe2, false, true);
            reserveLowerCorner(right - width, rowsBottom, width, HEIGHT);
            used = visible * step + HEIGHT;
        }
        bounds.height = (int)Math.ceil(used);
        if (used > 0 && right > w / 2) rightBottom = Math.max(rightBottom, top + bounds.height + 3);
        return hidden > 0;
    }

    private void placeSidebar(RenderEvents.HudPanels panels, int contentBottom, boolean folded) {
        panels.placeSidebar(contentBottom, folded);
        if (panels.sidebar != null)
            reserveLowerCorner(panels.sidebar.x, panels.sidebar.y, panels.sidebar.width, panels.sidebar.height);
    }

    private void refreshRows(Minecraft mc, int available) {
        Collection<ClientModule> modules = mc.getHanabi().modules().all();
        boolean changed = catalogSize != modules.size();
        if (changed) {
            rows.clear();
            for (ClientModule module : modules) rows.add(new Row(module));
            catalogSize = modules.size();
        }
        long language = StatCollector.getLastTranslationUpdateTimeInMilliseconds();
        boolean relayout = changed || translations != language || labelLimit != available;
        for (Row row : rows) {
            Setting<?> setting = row.module.hudDetail();
            Object value = setting == null ? null : setting.get();
            if (relayout || row.detailSetting != setting || row.detailValue != value) {
                row.name = ModulePanel.label(row.module);
                row.detailSetting = setting;
                row.detailValue = value;
                String detail = detailText(setting);
                row.detail = HanabiUi.fit(mc, detail, FONT, Math.max(0, available * .5f - 4));
                float suffix = row.detail.isEmpty() ? 0 : 4 + HanabiUi.width(mc, row.detail, FONT);
                row.label = HanabiUi.fit(mc, row.name, FONT, available - suffix);
                row.nameWidth = HanabiUi.width(mc, row.label, FONT);
                row.width = row.nameWidth + suffix;
                sortedBy = null;
            }
        }
        translations = language;
        labelLimit = available;
        if (!order.get().equals(sortedBy)) {
            Comparator<Row> names = Comparator.comparing(row -> row.name, String.CASE_INSENSITIVE_ORDER);
            rows.sort(order.get().equals("by_name") ? names :
                    Comparator.comparingDouble((Row row) -> -row.width).thenComparing(names));
            sortedBy = order.get();
        }
    }

    private static String detailText(Setting<?> setting) {
        if (setting == null) return "";
        if (setting instanceof Setting.Mode)
            return SettingsEditor.choice((Setting.Mode)setting, ((Setting.Mode)setting).get());
        if (setting instanceof Setting.Option)
            return I18n.format(((Setting.Option)setting).get() ? "hanabi.notice.on" : "hanabi.notice.off");
        String value = setting instanceof Setting.Text ? ((Setting.Text)setting).get() : SettingValues.format(setting);
        return net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(value).replace('\n', ' ').replace('\r', ' ');
    }

    private void drawRow(Minecraft mc, Row row, float x, float y, float width, float p, long now, float phase) {
        boolean plain = style.get().equals("text_only"), rail = style.get().equals("rail");
        if (!plain) {
            int back = Math.round(255 * opacity.get().floatValue() * .01f * p) << 24;
            HanabiUi.rounded(x, y, width, HEIGHT, rail ? 2 : 7, back);
        }
        ColorSetting.Paint paint = ink.get();
        int color = HanabiUi.alpha(paint.sample(phase, now), p);
        if (rail) HanabiUi.rounded(x + width - 2, y + 2, 2, HEIGHT - 4, 1, color);
        float middle = y + HEIGHT * .5f;
        float textX = plain ? x : x + 6;
        drawLabel(mc, row.label, textX, middle, color, paint.glow, plain);
        if (!row.detail.isEmpty()) {
            ColorSetting.Paint secondary = detailInk.get();
            drawLabel(mc, row.detail, textX + row.nameWidth + 4, middle,
                    HanabiUi.alpha(secondary.sample(phase, now), p), secondary.glow, plain);
        }
    }

    private void drawLabel(Minecraft mc, String label, float x, float middle, int color, boolean glow, boolean shadow) {
        if ((color >>> 24) < 4) return;
        if (glow && mc.getHarfBuzzFontRenderer().isAvailable()) {
            float textY = middle - mc.getHarfBuzzFontRenderer().getInkCenter(label, FONT);
            mc.getHarfBuzzFontRenderer().drawTinted(label, x, textY, FONT, t -> color, true);
        } else ControlStyle.CLASSIC.label(mc, label, x, middle, FONT, color, false, shadow);
    }

    private void drawStats(Minecraft mc, int height) {
        ControlStyle font = ControlStyle.CLASSIC;
        String[] position = {oneDecimal.format(mc.thePlayer.posX), oneDecimal.format(mc.thePlayer.posY),
                oneDecimal.format(mc.thePlayer.posZ)};
        int valueFont = 8;
        float[] cells = new float[AXES.length];
        float coordWidth = 0;
        for (int i = 0; i < cells.length; i++) {
            cells[i] = Math.max(25, 11 + font.width(mc, position[i], valueFont));
            coordWidth += cells[i];
        }
        double distance = Math.hypot(mc.thePlayer.posX - mc.thePlayer.prevPosX, mc.thePlayer.posZ - mc.thePlayer.prevPosZ);
        String speed = oneDecimal.format(mc.isGamePaused() || mc.thePlayer.ticksExisted == 0
                ? 0 : distance * 20 * LocalRules.tickRate(mc));
        boolean stacked = statusLayout.get().equals("stacked");
        String speedLabel = stacked ? I18n.format("hanabi.hud.speed") : "";
        float unitWidth = font.width(mc, "BPS", 7);
        float speedWidth = font.width(mc, speed, valueFont) + 3 + unitWidth;
        int left = 6, inset = 4;
        float panelWidth = 2 * inset + (stacked ? Math.max(coordWidth, font.width(mc, speedLabel, 7) + 16 + speedWidth)
                : coordWidth + 7 + speedWidth);
        int panelHeight = stacked ? 30 : 16;
        int bottom = height - 6;
        if (left + panelWidth >= screenWidth / 2f - 94) {
            int heartRows = (int)Math.ceil((mc.thePlayer.getMaxHealth() + mc.thePlayer.getAbsorptionAmount()) / 20f);
            bottom = height - 54 - Math.max(0, heartRows - 1) * Math.max(3, 12 - heartRows);
        }
        int top = bottom - panelHeight;
        UiShape.box(left, top, panelWidth, panelHeight, 4, 0xd51a2028, 0x665d6d79, .75f);
        float x = left + inset;
        for (int i = 0; i < cells.length; i++) {
            font.label(mc, AXES[i], x, top + 8, 7, 0xff98c9ce, false);
            font.label(mc, position[i], x + 7, top + 8, valueFont, 0xfff4f6f7, false);
            x += cells[i];
        }
        int speedY = top + (stacked ? 23 : 8);
        if (stacked) {
            float start = left + inset;
            HanabiUi.rounded(start, top + 15, panelWidth - 2 * inset, .75f, 0, 0x448c9aa6);
            UiIcon.GAUGE.draw(mc, start, speedY - 4, 8, 0xff98c9ce);
            font.label(mc, speedLabel, start + 10, speedY, 7, 0xffd1d9df, false);
        } else {
            HanabiUi.rounded(x + 2, top + 4, .75f, 8, 0, 0x558c9aa6);
        }
        float right = left + panelWidth - inset;
        font.label(mc, speed, right - speedWidth, speedY, valueFont, 0xfff4f6f7, false);
        font.label(mc, "BPS", right - unitWidth, speedY, 7, 0xff98c9ce, false);
    }
}
