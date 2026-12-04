package cn.hanabi.ui;

import cn.hanabi.command.SettingValues;
import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.ModuleSelection;
import cn.hanabi.module.Setting;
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
    private static final String LIST = "module_list";
    private static final int FONT = 10, HEIGHT = 14;
    private final Setting.Mode style = setting(LIST,
            new Setting.Mode("list_style", "text_only", "text_only", "rail", "pills"));
    private final Setting.Mode motion = setting(LIST,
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
    private final Setting.Option stats = setting("text", new Setting.Option("status_text", false));
    private final Setting.Mode statusLayout = setting("text",
            new Setting.Mode("mode", "compact", "compact", "stacked"), stats::get);

    private final List<Row> rows = new ArrayList<>();
    private int catalogSize = -1, labelLimit, rightBottom, rightLimit;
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

    public int rightFpsY(int margin) {
        int y = Math.max(margin, rightBottom);
        return y + 12 <= rightLimit ? y : -1;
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

    public void draw(Minecraft mc, ScaledResolution res, float noticeBottom, int rightLimit, java.awt.Rectangle sidebar) {
        this.rightLimit = rightLimit;
        rightBottom = (int) Math.ceil(noticeBottom);
        screenWidth = res.getScaledWidth();
        screenHeight = res.getScaledHeight();
        lowerLeft = screenWidth;
        lowerTop = screenHeight;
        lowerBottom = 0;
        if (!isEnabled()) return;
        int w = res.getScaledWidth(), h = res.getScaledHeight();
        HanabiUi.image(mc, LOGO, 6, 4, 32, 32, 0, 0, 128, 128, 128, 128);
        if (stats.get()) drawStats(mc, h);

        int edge = margin.get().intValue();
        float top = Math.max(edge, noticeBottom);
        int bottom = h - edge;
        int step = HEIGHT + spacing.get().intValue();
        int enabled = 0;
        for (ClientModule module : mc.getHanabi().modules().all()) if (listed(module)) enabled++;
        int right = w - edge;
        int maxWidth = Math.max(18, (int) (w * .30f) - edge);
        int beside = sidebar == null ? 0 : sidebar.x - edge;
        boolean besideBoard = sidebar != null && beside >= 42 && top + enabled * step > sidebar.y - 3;
        if (besideBoard) {
            right = beside;
            maxWidth = Math.min(maxWidth, beside - edge);
        }
        int padding = style.get().equals("text_only") ? 0 : 14;
        refreshRows(mc, maxWidth - padding);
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
        clip.clip(0, top, besideBoard ? right : w, Math.max(0, bottom - top));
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
                reserveLowerCorner(x, y, width, HEIGHT);
                used = Math.max(used, row.y + HEIGHT);
            }
            if (hidden > 0 && bottom - top >= HEIGHT) {
                String more = "+" + hidden;
                float width = HanabiUi.width(mc, more, FONT);
                ControlStyle.CLASSIC.label(mc, more, right - width,
                        top + visible * step + HEIGHT * .5f, FONT, 0xffd4dbe2, false, true);
                reserveLowerCorner(right - width, top + visible * step, width, HEIGHT);
                used = Math.max(used, visible * step + HEIGHT);
            }
        } finally {
            clip.unclip();
        }
        if (used > 0 && !besideBoard) rightBottom = (int) Math.ceil(Math.min(bottom, top + used) + 3);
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
        String xyz = String.format(Locale.ROOT, "XYZ  %.1f  %.1f  %.1f",
                mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        String hp = "HP " + Math.round(mc.thePlayer.getHealth());
        String food = net.minecraft.client.resources.I18n.format("hanabi.hud.food", mc.thePlayer.getFoodStats().getFoodLevel());
        String[] lines = statusLayout.get().equals("stacked") ? new String[]{xyz, hp, food} :
                new String[]{xyz + "   ·   " + hp + "   ·   " + food};
        int y = height - 22 - 10 * (lines.length - 1);
        for (String line : lines) {
            mc.fontRendererObj.drawStringWithShadow(line, 6, y, -1);
            y += 10;
        }
    }
}
